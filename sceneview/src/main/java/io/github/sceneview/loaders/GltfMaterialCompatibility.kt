package io.github.sceneview.loaders

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Workaround for Filament 1.77.3's incomplete Java MaterialKey / MaterialKeyHelper bridge.
 * It omits hasVolume, hasSpecular (and its textures) and hasDispersion. The Java ubershader
 * delegate therefore selects a material without those uniforms, but AssetLoader retains the
 * original flags and sets the missing parameters, aborting the process.
 *
 * Even with a complete key, an unsupported combination selects the default lit opaque shader.
 * UbershaderProvider still sets the requested uniforms on it, which also aborts (#6007).
 */
internal object GltfMaterialCompatibility {
    private const val SHEEN = "KHR_materials_sheen"
    private const val IOR = "KHR_materials_ior"
    private const val TRANSMISSION = "KHR_materials_transmission"
    private val conditional = setOf(SHEEN, IOR, TRANSMISSION)
    private val unsupported = setOf(
        "KHR_materials_volume", "KHR_materials_specular", "KHR_materials_dispersion",
    )

    /**
     * Filament v1.77.3, libs/gltfio: UbershaderProvider::prepareConfig, ArchiveCache::getMaterial
     * and the .spec.in files in materials. Missing feature flags mean unsupported. Clearcoat switches off
     * all three flags natively. Transmission switches off sheen but leaves its texture flags
     * set, which no transmission shader accepts. Only lit opaque has a sheen shader, without IOR.
     * The volume spec matches any shading model for IOR/transmission but lacks the uniforms
     * AssetLoader writes for specular-glossiness.
     */
    private fun incompatible(material: JSONObject, extensions: JSONObject): Set<String> {
        if (extensions.has("KHR_materials_clearcoat")) return emptySet()
        if (extensions.has("KHR_materials_pbrSpecularGlossiness")) return conditional
        val sheen = extensions.optJSONObject(SHEEN) ?: return emptySet()
        if (extensions.has(TRANSMISSION)) {
            return if (sheen.has("sheenColorTexture") || sheen.has("sheenRoughnessTexture")) {
                setOf(SHEEN)
            } else emptySet()
        }
        return if (extensions.has("KHR_materials_unlit") || material.optString("alphaMode", "OPAQUE") != "OPAQUE") {
            setOf(SHEEN)
        } else setOf(IOR)
    }

    /** Strict loading must know about a loss on *any* material, even if another keeps the feature. */
    fun strippedIfRequired(required: List<String>, readJson: () -> String): Set<String> {
        if (required.none { it in conditional }) return emptySet()
        return strip(parse(readJson) ?: return emptySet())
    }

    /** Applies the loader fixes to [json], or returns `null` when it needs none. */
    private fun fix(json: JSONObject, bytes: ByteBuffer, blend: GltfBlendDepth): GltfVertexCompatibility? {
        // The materials first: they decide how many vertex buffers a primitive takes.
        // A growing JSON chunk needs a copy of the entire GLB. Leave large scans alone.
        val depth = bytes.remaining() <= 24 * 1024 * 1024 && blend.prepare(json)
        val removed = strip(json)
        val vertices = GltfVertexCompatibility(json, bytes)
        return vertices.takeIf { it.prepare() || removed.isNotEmpty() || depth }
    }

    private inline fun parse(readJson: () -> String): JSONObject? = try {
        JSONObject(readJson())
    } catch (_: JSONException) {
        null
    } catch (_: StackOverflowError) {
        throw GltfLimitException(listOf("its glTF JSON nests too deeply to be checked"))
    }

    private fun strip(json: JSONObject): Set<String> {
        val materials = json.optJSONArray("materials") ?: return emptySet()
        val removed = mutableSetOf<String>()
        val retained = mutableSetOf<String>()
        for (i in 0 until materials.length()) {
            val material = materials.optJSONObject(i) ?: continue
            val extensions = material.optJSONObject("extensions") ?: continue
            for (name in unsupported) if (extensions.remove(name) != null) removed += name
            for (name in incompatible(material, extensions)) if (extensions.remove(name) != null) removed += name
            for (name in conditional) if (extensions.has(name)) retained += name
        }
        if (removed.isEmpty()) return emptySet()
        val unused = removed - retained
        for (key in listOf("extensionsUsed", "extensionsRequired")) {
            json.optJSONArray(key)?.let { names ->
                val kept = JSONArray()
                for (i in 0 until names.length()) {
                    if (names.optString(i) !in unused) kept.put(names.get(i))
                }
                if (kept.length() == 0) json.remove(key) else json.put(key, kept)
            }
        }
        return removed
    }

    // cgltf does not unescape mimeType; Android JSONObject escapes its slash otherwise.
    private fun unescapeSlashes(text: String): String = buildString(text.length) {
        var i = 0
        while (i < text.length) {
            val c = text[i++]
            if (c == '\\' && i < text.length) {
                val next = text[i++]
                if (next == '/') append('/') else append(c).append(next)
            } else append(c)
        }
    }

    /**
     * [source] with unsupported extensions removed. [GltfBlendDepth] and [GltfVertexCompatibility]
     * share this pass so a model needing several fixes only has its BIN chunk copied once.
     *
     * The fixes are decided on [gltf], the parse of [source] that [GltfLimits] needs anyway: a
     * model that needs none (nearly all of them) is neither read nor parsed a second time, whatever
     * its component types, and comes back as is. Otherwise they are applied to [gltf] too, which
     * stays the parse of the result: [GltfLimits.Parsed.movedTo] points it at a copy.
     *
     * When [ownsSource] is `true` (the loader read the file itself), the BIN needs no more space
     * and the rewritten JSON fits in the old one, the JSON is rewritten in place and padded with
     * spaces. A 5.8 MB GLB no longer needs
     * a second 5.8 MB copy right after it was read. On Android a direct buffer is a Java-heap
     * array, so that copy doubled the heap a load needed and ran a 16 MiB heap out of memory on a
     * rotation (#5271). Dropping extensions shrinks the JSON, but `org.json` rewrites numbers
     * (`1e9` becomes `1000000000`), so a minified file can grow: it then gets the copy. A buffer
     * the caller owns is never written to, and gets the copy as before.
     */
    fun prepare(
        source: Buffer,
        ownsSource: Boolean = false,
        gltf: GltfLimits.Parsed = GltfLimits.parse(source),
    ): Buffer {
        val bytes = (source as? ByteBuffer)?.duplicate()?.order(ByteOrder.LITTLE_ENDIAN) ?: return source
        var json = gltf.json ?: return source
        val blend = GltfBlendDepth(gltf)
        var vertices = fix(json, bytes, blend) ?: return source
        // The shared parse now describes a repaired model. Never hand gltfio the original bytes.
        fun unreadable(): Nothing = throw GltfLimitException(listOf("its glTF JSON could not be rewritten"))
        val text = GltfBufferUris.jsonText(bytes) ?: unreadable()
        if ("\"data:" in text) {
            // [GltfLimits.parse] cut these strings: write the JSON that still has them whole.
            json = parse { text } ?: unreadable()
            vertices = fix(json, bytes, blend) ?: unreadable()
        }
        // Android JSONArray accepts infinite numbers, but JSONObject.toString() then returns null.
        val serialized: String? = json.toString()
        val encoded = unescapeSlashes(serialized ?: unreadable()).toByteArray(Charsets.UTF_8)
        val start = bytes.position()
        val writable = ownsSource && !bytes.isReadOnly
        if (bytes.remaining() < 20 || bytes.getInt(start) != 0x46546C67) {
            // A .gltf: the JSON is the whole buffer. Trailing spaces are valid JSON.
            if (writable && encoded.size <= bytes.remaining()) {
                return source.also { overwrite(bytes, start, encoded, bytes.remaining()) }
            }
            return ByteBuffer.allocateDirect(encoded.size).put(encoded).apply { flip() }
        }
        val oldJsonLength = bytes.getInt(start + 12)
        // Same JSON chunk length: the header, the BIN chunk and every offset stay as they are.
        if (writable && vertices.extraBytes == 0 && encoded.size <= oldJsonLength) {
            return source.also { overwrite(bytes, start + 20, encoded, oldJsonLength) }
        }
        val tail = bytes.duplicate().apply { position(start + 20 + oldJsonLength) }
        val paddedLength = (encoded.size + 3) and -4
        val size = 20L + paddedLength + tail.remaining() + vertices.extraBytes
        if (size > Int.MAX_VALUE) throw GltfLimitException(listOf("the realigned GLB is too large"))
        return ByteBuffer.allocateDirect(size.toInt())
            .order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(0x46546C67)
                putInt(bytes.getInt(start + 4))
                putInt(capacity())
                putInt(paddedLength)
                putInt(0x4E4F534A)
                put(encoded)
                repeat(paddedLength - encoded.size) { put(0x20.toByte()) }
                vertices.writeTail(tail, this)
                flip()
            }
    }

    /** Writes [encoded] at [at] and pads it with spaces up to [length] bytes, without moving [bytes]. */
    private fun overwrite(bytes: ByteBuffer, at: Int, encoded: ByteArray, length: Int) {
        bytes.duplicate().apply {
            position(at)
            put(encoded)
            repeat(length - encoded.size) { put(0x20.toByte()) }
        }
    }
}
