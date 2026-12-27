package io.github.sceneview.loaders

import org.json.JSONObject
import java.nio.ByteBuffer

/**
 * Filament 1.77.3's VertexBuffer::Builder checks the number of slots and the stride of each
 * attribute. Fix the input to gltfio, including for a caller-supplied Engine (#6007).
 */
internal class GltfVertexCompatibility(private val json: JSONObject, private val bytes: ByteBuffer) {
    private companion object {
        const val COPY_BLOCK_BYTES = 16 * 1024
    }

    private val views = json.optJSONArray("bufferViews")
    private val accessors = json.optJSONArray("accessors")
    private val copies = mutableListOf<Copy>()
    private val binHeader by lazy {
        // GltfBufferUris.jsonRange has already bounded the JSON chunk.
        if (bytes.remaining() >= 28 && bytes.getInt(bytes.position()) == 0x46546C67) {
            bytes.position() + 20 + bytes.getInt(bytes.position() + 12)
        } else -1
    }
    var extraBytes = 0
        private set

    fun prepare(): Boolean {
        val meshes = json.optJSONArray("meshes") ?: return false
        var changed = false
        for (i in 0 until meshes.length()) {
            val primitives = meshes.optJSONObject(i)?.optJSONArray("primitives") ?: continue
            for (p in 0 until primitives.length()) {
                val primitive = primitives.optJSONObject(p) ?: continue
                val attributes = primitive.optJSONObject("attributes") ?: continue
                val draco = primitive.optJSONObject("extensions")
                    ?.optJSONObject("KHR_draco_mesh_compression")?.optJSONObject("attributes")
                val slots = bindings(attributes)
                if (trimColours(primitive, attributes, draco, slots.keys)) changed = true
                for ((slot, semantic) in slots) {
                    if (slot == "NORMAL") continue // gltfio generates a SHORT4 frame.
                    val index = attributes.optInt(semantic, -1)
                    val accessor = accessors?.optJSONObject(index) ?: continue
                    val layout = layout(accessor)
                    // BONE_INDICES must stay integral, including after conversion or zero filling.
                    if (slot == "JOINTS" && (layout == null || accessor.optInt("componentType") == 5126 ||
                        !accessor.has("bufferView") && !layout.fits)) {
                        throw GltfLimitException(listOf("joint accessor $index would use floating-point indices"))
                    }
                    if (layout == null || layout.fits || !isUploaded(slot, primitive, slots.keys)) continue
                    align(index, accessor, layout, draco?.has(semantic) == true)
                    changed = true
                }
            }
        }
        if (copies.isNotEmpty()) {
            // Check the original ranges too. Growing buffer 0 must not turn a truncated
            // sibling view into a valid view of the bytes we are about to append.
            GltfLimits.check(bytes, maxTextureSize = 0)
            json.getJSONArray("buffers").getJSONObject(0).put("byteLength", bytes.getInt(binHeader) + extraBytes)
        }
        return changed
    }

    /**
     * Filament 1.77.3's cgltf_parse_attribute_type splits at the first underscore and defaults
     * to set zero. Keep the original keys for Draco and the JSON order for untextured UVs.
     * Two names for one binding leave an unused buffer, which VertexBuffer::Builder rejects.
     */
    private fun bindings(attributes: JSONObject): Map<String, String> {
        val slots = mutableMapOf<String, String>()
        for (name in attributes.keys()) {
            val slot = when (val type = name.substringBefore('_')) {
                "POSITION", "NORMAL" -> type
                "COLOR" -> name // Each colour gets its own slot, even across gaps.
                "JOINTS", "WEIGHTS" -> if (setIndex(name) == 0) type else continue
                "TEXCOORD" -> {
                    val set = setIndex(name)
                    if (set >= GltfLimits.MAX_UV_SETS) continue
                    "TEXCOORD_$set"
                }
                else -> continue
            }
            if (slots.put(slot, name) != null) {
                throw GltfLimitException(listOf("a primitive declares $slot more than once"))
            }
        }
        return slots
    }

    // Refuse ambiguous suffixes instead of guessing which set C's atoi would select.
    private fun setIndex(name: String): Int {
        val suffix = name.substringAfter('_', "0")
        return suffix.takeIf { it.all { c -> c in '0'..'9' } }?.toIntOrNull()
            ?: throw GltfLimitException(listOf("a vertex attribute has an invalid set number"))
    }

    /**
     * gltfio allocates one slot per colour, even when interleaved. Reserve POSITION, the normal
     * frame (possibly generated), one skin pair if present, and the UVs: with any set, whatever its
     * number, two slots, the second one dummy if need be; with none, one dummy slot for both UV
     * attributes. Only COLOR_0 reaches getColor() in the bundled shaders. The remaining colours are
     * CUSTOM attributes, so trim only the excess and never drop a joint or UV set.
     */
    private fun trimColours(
        primitive: JSONObject, attributes: JSONObject, draco: JSONObject?, slots: Set<String>,
    ): Boolean {
        val colours = slots.filter { it.startsWith("COLOR") }
        if (colours.size <= 2) return false
        val extensions = material(primitive)?.optJSONObject("extensions")
        // The unlit shader alone needs no generated frame. IOR and transmission can instead
        // select a lit volume shader even with KHR_materials_unlit.
        val unlit = extensions?.has("KHR_materials_unlit") == true && !extensions.has("KHR_materials_ior") &&
            !extensions.has("KHR_materials_transmission") && !extensions.has("KHR_materials_sheen")
        var budget = 8 - 1 // POSITION
        if (!unlit || "NORMAL" in slots) budget--
        budget -= if (slots.any { it.startsWith("TEXCOORD_") }) 2 else 1
        if ("JOINTS" in slots) budget--
        if ("WEIGHTS" in slots) budget--
        if (colours.size <= budget) return false
        // gltfio binds the first colour in JSON order to COLOR, irrespective of its suffix.
        for ((i, name) in colours.sortedBy(::setIndex).withIndex()) {
            val accessor = attributes.remove(name)
            if (i < budget) attributes.put(name, accessor) else draco?.remove(name)
        }
        return true
    }

    private fun material(primitive: JSONObject): JSONObject? =
        json.optJSONArray("materials")?.optJSONObject(primitive.optInt("material", -1))

    /**
     * Whether gltfio puts [semantic] in the vertex buffer. AssetLoader::createPrimitive skips a UV
     * set that no texture of the material reads, except the first one of an untextured material. The
     * stride of a skipped set is harmless: its data needs neither a copy nor a refusal.
     */
    private fun isUploaded(semantic: String, primitive: JSONObject, slots: Set<String>): Boolean {
        if (!semantic.startsWith("TEXCOORD_")) return true
        val set = setIndex(semantic)
        val material = material(primitive)
        val read = material?.let { with(GltfLimits) { it.textureInfos() } }.orEmpty()
        if (read.any { it.optInt("texCoord") == set }) return true
        // The textures gltfio always reads. Next to specular-glossiness, it ignores others.
        val core = listOf(
            material?.optJSONObject("pbrMetallicRoughness")?.optJSONObject("baseColorTexture"),
            material?.optJSONObject("normalTexture"),
            material?.optJSONObject("occlusionTexture"),
            material?.optJSONObject("emissiveTexture"),
        )
        return core.none { it?.has("index") == true } &&
            semantic == slots.firstOrNull { it.startsWith("TEXCOORD_") }
    }

    private class Copy(val offset: Int, val count: Int, val layout: Layout)

    /** The bytes of one element of a vertex attribute, and from one element to the next. */
    private class Layout(val size: Int, val stride: Int) {
        // Builder::attribute takes uint8_t. A stride of 256 becomes zero, i.e. tightly packed.
        val fits get() = stride <= 255 && stride % 4 == 0
        val aligned get() = (size + 3) and -4
    }

    /** How gltfio uploads [accessor], or `null` when it converts it to floats, or cannot read it. */
    private fun layout(accessor: JSONObject): Layout? {
        val component = accessor.optInt("componentType")
        val width = when (component) {
            5120, 5121 -> 1
            5122, 5123 -> 2
            else -> 4
        }
        val components = when (accessor.optString("type")) {
            "SCALAR" -> 1
            "VEC2" -> 2
            // GltfEnums.h::getElementType converts BYTE3, UBYTE3 and USHORT3 to FLOAT3.
            "VEC3" -> {
                if (width == 1 || component == 5123) return null
                3
            }
            "VEC4" -> 4
            else -> return null
        }
        val size = width * components
        val view = views?.optJSONObject(accessor.optInt("bufferView", -1))
        val stride = view?.optLong("byteStride")?.takeIf { it > 0 } ?: size.toLong()
        return Layout(size, stride.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    /** Stage a separate, padded view. The original view may also serve other accessors. */
    private fun align(index: Int, accessor: JSONObject, layout: Layout, draco: Boolean) {
        val size = layout.size
        val stride = layout.stride
        fun refuse(): Nothing = throw GltfLimitException(listOf(
            "vertex accessor $index has a $stride-byte stride that cannot be realigned to 4 bytes",
        ))
        if (draco || accessor.has("sparse")) refuse()
        if (!accessor.has("bufferView")) {
            // glTF zero-initializes this entire attribute. FLOAT has the same zeros.
            accessor.put("componentType", 5126).remove("normalized")
            return
        }
        val view = views?.optJSONObject(accessor.optInt("bufferView", -1))
        // Meshopt is decoded later. Changing just the stride would misread vertices.
        val buffer = json.optJSONArray("buffers")?.optJSONObject(0) ?: refuse()
        if (view == null || view.optInt("buffer", -1) != 0 ||
            view.optJSONObject("extensions")?.has("EXT_meshopt_compression") == true ||
            buffer.has("uri") || binHeader < 0 || bytes.limit() - binHeader < 8 ||
            bytes.getInt(binHeader + 4) != 0x004E4942
        ) refuse()
        val binLength = bytes.getInt(binHeader)
        val length = buffer.optLong("byteLength", -1)
        val start = view.optLong("byteOffset", 0)
        val offset = accessor.optLong("byteOffset", 0)
        val count = accessor.optLong("count")
        val viewLength = view.optLong("byteLength", -1)
        // This runs before GltfLimits. Check ranges before using them or growing buffer 0.
        if (binLength !in 0..(bytes.limit() - binHeader - 8) || binLength % 4 != 0 ||
            length !in 0..binLength.toLong() || start !in 0..length || viewLength !in 0..(length - start) ||
            offset !in 0..viewLength || count !in 1..Int.MAX_VALUE.toLong() || stride < size ||
            (count - 1) * stride + size > viewLength - offset
        ) refuse()
        val added = count * layout.aligned
        // Overlapping accessors must not amplify a small BIN into an unbounded allocation.
        if (extraBytes + added > minOf(2L * binLength, Int.MAX_VALUE - bytes.remaining().toLong())) refuse()
        copies += Copy(binHeader + 8 + (start + offset).toInt(), count.toInt(), layout)
        accessor.put("bufferView", views.length()).remove("byteOffset")
        views.put(JSONObject().put("buffer", 0).put("byteOffset", binLength + extraBytes)
            .put("byteLength", added).put("byteStride", layout.aligned).put("target", 34962))
        extraBytes += added.toInt()
    }

    /** Append once per accessor, retaining the old BIN offsets, padding and any later chunks. */
    fun writeTail(tail: ByteBuffer, output: ByteBuffer) {
        if (copies.isNotEmpty()) {
            val length = tail.order(bytes.order()).int
            output.putInt(length + extraBytes)
            val end = tail.position() + 4 + length
            output.put(tail.duplicate().apply { limit(end) })
            tail.position(end)
            for (copy in copies) writePadded(copy, output)
        }
        output.put(tail)
    }

    /** A block of vertices at a time: a buffer read byte by byte is slow on Android. */
    private fun writePadded(copy: Copy, output: ByteBuffer) {
        val size = copy.layout.size
        val stride = copy.layout.stride
        val aligned = copy.layout.aligned
        val block = minOf(copy.count, maxOf(1, COPY_BLOCK_BYTES / stride))
        // The last vertex stops at its own size: the data may end there.
        val packed = ByteArray((block - 1) * stride + size)
        val padded = ByteArray(block * aligned)
        val input = bytes.duplicate()
        var done = 0
        while (done < copy.count) {
            val vertices = minOf(block, copy.count - done)
            input.position(copy.offset + done * stride)
            input.get(packed, 0, (vertices - 1) * stride + size)
            for (i in 0 until vertices) packed.copyInto(padded, i * aligned, i * stride, i * stride + size)
            output.put(padded, 0, vertices * aligned)
            done += vertices
        }
    }
}
