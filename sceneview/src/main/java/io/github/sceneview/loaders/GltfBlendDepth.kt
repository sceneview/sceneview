package io.github.sceneview.loaders

import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Some exporters put a whole object and its small window in one BLEND draw (#6243).
 * Filament sorts whole draws. Let MASK write the body first and draw only the
 * glass in front of it with BLEND (see [RecordingMaterialProvider]).
 */
internal class GltfBlendDepth(private val gltf: GltfLimits.Parsed) {
    private enum class Alpha { OPAQUE, MIXED, KEEP }

    // Shared by materials using one image and by the second parse for uncut data URIs.
    private val images = mutableMapOf<Int, Alpha>()
    private var pixelsLeft = 4 * 1024 * 1024

    fun prepare(json: JSONObject): Boolean {
        val materials = json.optJSONArray("materials") ?: return false
        val candidates = mutableSetOf<Int>()
        for (i in 0 until materials.length()) {
            val material = materials.optJSONObject(i) ?: continue
            if (material.optString("name").startsWith(PREFIX)) return false
            if (candidate(material)) candidates += i
        }
        if (candidates.isEmpty()) return false
        val used = json.optJSONArray("extensionsUsed")
        for (i in 0 until (used?.length() ?: 0)) {
            when (used?.optString(i)) {
                "KHR_materials_variants", "KHR_animation_pointer" -> return false
            }
        }

        val meshes = json.optJSONArray("meshes") ?: return false
        val accessors = json.optJSONArray("accessors") ?: return false
        val draws = mutableMapOf<Int, MutableList<Draw>>()
        val budget = Budget(accessors, json.optJSONArray("bufferViews"))
        var canSplit = true
        for (i in GltfLimits.referencedMeshes(json)) {
            val primitives = meshes.optJSONObject(i)?.optJSONArray("primitives") ?: continue
            for (p in 0 until primitives.length()) {
                val primitive = primitives.optJSONObject(p) ?: continue
                val index = primitive.optInt("material", -1)
                val attributes = primitive.optJSONObject("attributes") ?: return false
                val extensions = primitive.optJSONObject("extensions")
                if (extensions?.has("KHR_materials_variants") == true) return false
                // gltfio lists coloured instances and the default material last. Appending
                // a plain instance would shift their indices in FilamentInstance.materialInstances.
                if (index < 0) canSplit = false
                for (key in attributes.keys()) {
                    if (key.substringBefore('_') != "COLOR") continue
                    canSplit = false
                    val colour = accessors.optJSONObject(attributes.optInt(key, -1))
                    if (colour?.optString("type") != "VEC3") candidates.remove(index)
                }
                if (index !in candidates) continue
                // Never double Draco decoding or a morph target buffer. One unsafe use
                // disqualifies the shared material, including primitives visited earlier.
                if (extensions != null || primitive.has("targets") || primitive.optInt("mode", 4) != 4) {
                    candidates.remove(index)
                    continue
                }
                val uses = draws.getOrPut(index) { mutableListOf() }
                if (canSplit && !budget.fits(attributes, primitive)) canSplit = false
                if (canSplit) uses += Draw(primitives, primitive)
            }
        }

        var changed = false
        for ((index, uses) in draws) {
            if (index !in candidates) continue
            val material = materials.getJSONObject(index)
            when (alpha(json, material)) {
                Alpha.OPAQUE -> material.put("alphaMode", "OPAQUE")
                Alpha.MIXED -> {
                    if (!canSplit) continue
                    // Keep the original material and primitive indices for the body.
                    val glass = JSONObject()
                    for (key in material.keys()) glass.put(key, material.get(key))
                    val pass = materials.length()
                    materials.put(glass.put("name", "$PREFIX$index").put("extras", JSONObject(MARKER)))
                    material.put("alphaMode", "MASK").put("alphaCutoff", 0.998)
                    for (draw in uses) {
                        draw.primitives.put(JSONObject(draw.primitive, arrayOf("attributes", "indices", "mode"))
                            .put("material", pass))
                    }
                }
                Alpha.KEEP -> continue
            }
            changed = true
        }
        return changed
    }

    private fun candidate(material: JSONObject): Boolean {
        if (material.optString("alphaMode") != "BLEND") return false
        // Transmission, specular-glossiness (its own diffuse alpha), sheen, etc.
        val extensions = material.optJSONObject("extensions")
        if (extensions != null && extensions.keys().asSequence().any { it != "KHR_materials_unlit" }) return false
        val pbr = material.optJSONObject("pbrMetallicRoughness") ?: return true
        return !pbr.has("baseColorFactor") || pbr.optJSONArray("baseColorFactor")?.optDouble(3) == 1.0
    }

    private class Draw(val primitives: JSONArray, val primitive: JSONObject)

    /** gltfio builds buffers per primitive, even with identical accessors. Count strides
     * per binding too, since an interleaved buffer can be uploaded several times. */
    private class Budget(val accessors: JSONArray, val views: JSONArray?) {
        private var draws = 128
        private var bytes = 8L * 1024 * 1024

        fun fits(attributes: JSONObject, primitive: JSONObject): Boolean {
            if (--draws < 0) return false
            fun count(index: Int) = accessors.optJSONObject(index)?.optLong("count") ?: 0L
            val vertices = count(attributes.optInt("POSITION", -1))
            val indices = if (primitive.has("indices")) count(primitive.optInt("indices", -1)) else vertices
            if (vertices !in 1..65_536L || indices !in 1..196_608L) return false
            bytes -= indices * 4 + vertices * 16 // Indices, generated frame and dummy attributes.
            for (name in attributes.keys()) {
                val accessor = accessors.optJSONObject(attributes.optInt(name, -1)) ?: return false
                val view = views?.optJSONObject(accessor.optInt("bufferView", -1))
                val stride = view?.optInt("byteStride") ?: 0
                bytes -= vertices * maxOf(16, stride)
            }
            return bytes >= 0
        }
    }

    private fun alpha(json: JSONObject, material: JSONObject): Alpha {
        val pbr = material.optJSONObject("pbrMetallicRoughness")
        if (pbr?.has("baseColorTexture") != true) return Alpha.OPAQUE
        val info = pbr.optJSONObject("baseColorTexture") ?: return Alpha.KEEP
        val texture = json.optJSONArray("textures")?.optJSONObject(info.optInt("index", -1)) ?: return Alpha.KEEP
        // A Basis or WebP source can override the fallback.
        if (texture.has("extensions")) return Alpha.KEEP
        val image = texture.optInt("source", -1)
        return images.getOrPut(image) {
            if (images.size >= 16) return Alpha.KEEP
            try {
                gltf.imageBytes(image)?.let(::measure) ?: Alpha.KEEP
            } catch (_: OutOfMemoryError) {
                pixelsLeft = 0
                Alpha.KEEP
            } catch (_: IllegalArgumentException) {
                Alpha.KEEP
            }
        }
    }

    private fun measure(bytes: ByteBuffer): Alpha {
        val (width, height) = GltfLimits.imageSize(bytes) ?: return Alpha.KEEP
        if (bytes.get(bytes.position()) == 0xff.toByte()) return Alpha.OPAQUE // JPEG
        // Complete PNGs only. The limits pass keeps just the head of long data URIs.
        bytes.order(ByteOrder.BIG_ENDIAN)
        if (bytes.remaining() < 45 || bytes.getInt(bytes.position()) != 0x89504e47.toInt() ||
            bytes.getInt(bytes.limit() - 8) != 0x49454e44 || width !in 1..4096 || height !in 1..4096 ||
            width * height > pixelsLeft
        ) return Alpha.KEEP
        pixelsLeft -= width * height
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(width, height) > 256 * inSampleSize) inSampleSize *= 2
        }
        // Decode from the BIN view without copying the compressed image.
        val stream = object : InputStream() {
            override fun read() = if (bytes.hasRemaining()) bytes.get().toInt() and 255 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = minOf(len, bytes.remaining())
                if (n == 0 && len > 0) return -1
                bytes.get(b, off, n)
                return n
            }
        }
        val bitmap = BitmapFactory.decodeStream(stream, null, options) ?: return Alpha.KEEP
        try {
            // Sampling can miss the only transparent texel. Only a format without alpha
            // or an exhaustive scan of an opaque texture allows dropping BLEND entirely.
            if (!bitmap.hasAlpha()) return Alpha.OPAQUE
            val row = IntArray(bitmap.width)
            var opaque = 0
            var holes = 0
            for (y in 0 until bitmap.height) {
                bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
                for (pixel in row) when (pixel ushr 24) {
                    255 -> opaque++
                    0 -> holes++
                }
            }
            val count = bitmap.width * bitmap.height
            return when {
                opaque == count && count == width * height -> Alpha.OPAQUE
                // Phoenix feathers have up to 85% solid texels, with many holes. A tinted
                // window can cover almost a fifth of the atlas without any holes.
                opaque * 100 >= count * 95 || holes == 0 && opaque * 100 >= count * 80 -> Alpha.MIXED
                else -> Alpha.KEEP
            }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        const val PREFIX = "__sceneview_blend_"
        const val MARKER = """{"sceneviewBlendPass":true}"""

        /** Omit the second draw from bounds and picking, just as when reading the original file. */
        fun isPass(json: JSONObject, primitive: JSONObject): Boolean {
            val index = primitive.optInt("material", -1)
            val material = json.optJSONArray("materials")?.optJSONObject(index) ?: return false
            return material.optJSONObject("extras")?.optBoolean("sceneviewBlendPass") == true &&
                material.optString("name").startsWith(PREFIX)
        }
    }
}
