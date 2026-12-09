package io.github.sceneview.compose

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

internal fun loadDesktopAsset(
    path: String,
    loader: ClassLoader = DesktopAssets.classLoader(),
): ByteArray {
    val bytes = DesktopAssets.bytes(path, loader)
    val folder = path.removePrefix("/").substringBeforeLast('/', missingDelimiterValue = "")
    return prepareDesktopModel(bytes) { uri -> DesktopAssets.bytes(resolveSibling(folder, uri), loader) }
}

/**
 * filament-kmp takes a single byte array. Only classpath glTF assets have a resolver for
 * sibling files. All desktop sources use the same texture providers (PNG, JPEG and KTX2).
 */
internal fun prepareDesktopModel(bytes: ByteArray, readSibling: ((String) -> ByteArray)? = null): ByteArray {
    if (!bytes.isGlb()) return prepareGltfJson(bytes.decodeToString(), readSibling) ?: bytes

    // Inspect only the first (JSON) chunk of a GLB 2.0. Leave invalid containers to gltfio.
    val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    if (bytes.size < GLB_JSON_OFFSET || header.getInt(4) != 2 || header.getInt(8) != bytes.size ||
        header.getInt(16) != GLB_JSON_CHUNK
    ) return bytes
    val jsonLength = header.getInt(12)
    if (jsonLength !in 0..(bytes.size - GLB_JSON_OFFSET)) return bytes
    val end = GLB_JSON_OFFSET + jsonLength
    val json = prepareGltfJson(bytes.decodeToString(GLB_JSON_OFFSET, end), readSibling) ?: return bytes

    // Selecting a fallback only changes JSON. Preserve every following chunk and its offsets
    // within the BIN payload, and space-pad the JSON chunk to its four-byte boundary.
    val padding = (4 - json.size % 4) % 4
    val size = bytes.size - jsonLength + json.size + padding
    return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
        put(bytes, 0, GLB_JSON_OFFSET)
        putInt(8, size)
        putInt(12, json.size + padding)
        put(json)
        repeat(padding) { put(0x20.toByte()) }
        put(bytes, end, bytes.size - end)
    }.array()
}

private fun prepareGltfJson(json: String, readSibling: ((String) -> ByteArray)?): ByteArray? {
    // Avoid parsing large embedded textures to inspect a self-contained model. A slash,
    // dot or underscore precedes "webp" in a MIME type, filename or extension name.
    // None occurs in standard base64 except slash. JSON escapes may encode those names.
    if (readSibling == null && '\\' !in json &&
        !json.contains("image/webp", ignoreCase = true) && !json.contains(".webp", ignoreCase = true) &&
        !json.contains(WEBP_EXTENSION, ignoreCase = true)
    ) return null
    val original = Json.parseToJsonElement(json) as? JsonObject ?: return null
    val model = original.toMutableMap()
    prepareDesktopTextures(model, readSibling)
    val buffers = model["buffers"] as? JsonArray
    if (readSibling != null && buffers != null) {
        model["buffers"] = JsonArray(buffers.map { embed(it.jsonObject, isImage = false, readSibling) })
    }
    return if (model == original) null else JsonObject(model).toString().encodeToByteArray()
}

private fun embed(resource: JsonObject, isImage: Boolean, readSibling: (String) -> ByteArray): JsonObject {
    val uri = resource.string("uri")
    if (uri.isNullOrEmpty() || RESOURCE_URI_SCHEME.containsMatchIn(uri)) return resource
    val path = percentDecode(uri)
    val data = readSibling(path)
    val type = if (isImage) resource.string("mimeType") ?: imageType(path, data) else BINARY_MIME
    val embedded = "data:$type;base64,${Base64.getEncoder().encodeToString(data)}"
    return JsonObject(resource + ("uri" to JsonPrimitive(embedded)))
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun imageType(path: String, data: ByteArray): String =
    when {
        data.matches(0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
        data.matches(0, 0xff, 0xd8, 0xff) -> "image/jpeg"
        data.matches(0, 0xab, 0x4b, 0x54, 0x58, 0x20, 0x32, 0x30, 0xbb, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/ktx2"
        data.matches(0, 0x52, 0x49, 0x46, 0x46) && data.matches(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
        else -> when (path.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "ktx2" -> "image/ktx2"
            "webp" -> "image/webp"
            else -> BINARY_MIME
        }
    }

private fun ByteArray.matches(offset: Int, vararg signature: Int): Boolean =
    size >= offset + signature.size && signature.indices.all { this[offset + it] == signature[it].toByte() }

private fun prepareDesktopTextures(
    model: MutableMap<String, JsonElement>,
    readSibling: ((String) -> ByteArray)?,
) {
    val images = model["images"] as? JsonArray ?: return
    val textures = model["textures"] as? JsonArray
    val discarded = mutableSetOf<Int>()
    val firstTextureByImage = mutableMapOf<Int, Int>()
    val selected = textures?.mapIndexed { index, element ->
        val texture = element.jsonObject
        val extensions = texture["extensions"] as? JsonObject
        val webp = extensions?.get(WEBP_EXTENSION) as? JsonObject
        val basis = extensions?.get(BASIS_EXTENSION) as? JsonObject
        val source = (basis ?: texture).index("source")
        if (source != null) firstTextureByImage.putIfAbsent(source, index)
        if (basis != null) texture.index("source")?.let(discarded::add)
        if (webp == null) return@mapIndexed texture
        if (source == null || source !in images.indices) unsupportedWebp(index)
        webp.index("source")?.let(discarded::add)
        // gltfio prefers EXT_texture_webp even when the texture has a core fallback.
        val remaining = extensions - WEBP_EXTENSION
        if (remaining.isEmpty()) JsonObject(texture - "extensions")
        else JsonObject(texture + ("extensions" to JsonObject(remaining)))
    }
    // An alternative for one texture can still be selected by another.
    discarded.removeAll(firstTextureByImage.keys)
    model["images"] = JsonArray(images.mapIndexed { index, element ->
        val texture = firstTextureByImage[index]
        if (index in discarded) return@mapIndexed element
        val image = element.jsonObject
        val prepared = if (readSibling == null) image else embed(image, isImage = true, readSibling)
        if (texture != null && prepared.isWebp()) unsupportedWebp(texture)
        prepared
    })
    if (selected != null && selected != textures) {
        model["textures"] = JsonArray(selected)
        for (key in listOf("extensionsUsed", "extensionsRequired")) {
            val extensions = model[key] as? JsonArray ?: continue
            val remaining = extensions.filter { it != JsonPrimitive(WEBP_EXTENSION) }
            if (remaining.isEmpty()) model.remove(key) else model[key] = JsonArray(remaining)
        }
    }
    if (discarded.isNotEmpty()) discardExternalImageBuffers(model, discarded)
}

private fun unsupportedWebp(index: Int): Nothing =
    throw IllegalArgumentException("Desktop texture $index requires WebP. Export the texture as PNG, JPEG or KTX2.")

// gltfio opens every declared buffer, even if its only image was an optional alternative.
// Remove those external buffers together with their views and images. A buffer shared
// with geometry or another image must still be resolved in full.
private fun discardExternalImageBuffers(model: MutableMap<String, JsonElement>, discarded: Set<Int>) {
    val images = model["images"] as JsonArray
    val views = model["bufferViews"] as? JsonArray ?: return
    val buffers = model["buffers"] as? JsonArray ?: return
    val unusedViews = discarded.mapNotNullTo(mutableSetOf()) { images.getOrNull(it)?.jsonObject?.index("bufferView") }
    val unusedBuffers = unusedViews.mapNotNullTo(mutableSetOf()) { views.getOrNull(it)?.jsonObject?.index("buffer") }
    unusedBuffers.removeAll { buffers.getOrNull(it)?.jsonObject?.string("uri") == null }
    if (unusedBuffers.isEmpty()) return

    // Extension payloads can use other names for buffer, view or image indices. Compact
    // only tables whose references we can account for.
    val extensions = model["extensionsUsed"] as? JsonArray
    if (extensions.orEmpty().any { !usesCoreResourceIndices((it as JsonPrimitive).content) }) return
    for ((index, image) in images.withIndex()) {
        if (index !in discarded) image.jsonObject.index("bufferView")?.let(unusedViews::remove)
    }
    val accessors = model["accessors"] as? JsonArray
    accessors?.mapBufferViews { index ->
        unusedViews.remove(index)
        index
    }
    for ((index, view) in views.withIndex()) {
        if (index !in unusedViews) view.jsonObject.index("buffer")?.let(unusedBuffers::remove)
    }
    if (unusedBuffers.isEmpty()) return

    fun compact(key: String, keep: (Int, JsonObject) -> JsonObject?): Map<Int, Int> {
        val entries = mutableListOf<JsonObject>()
        val indices = mutableMapOf<Int, Int>()
        for ((index, element) in (model.getValue(key) as JsonArray).withIndex()) {
            val retained = keep(index, element.jsonObject) ?: continue
            indices[index] = entries.size
            entries += retained
        }
        if (entries.isEmpty()) model.remove(key) else model[key] = JsonArray(entries)
        return indices
    }
    val bufferMap = compact("buffers") { index, buffer -> buffer.takeUnless { index in unusedBuffers } }
    val viewMap = compact("bufferViews") { _, view ->
        view.takeIf { it.index("buffer") in bufferMap }?.remapIndex("buffer", bufferMap)
    }
    val imageMap = compact("images") { _, image ->
        val view = image.index("bufferView")
        image.takeIf { view == null || view in viewMap }?.remapIndex("bufferView", viewMap)
    }
    if (accessors != null) model["accessors"] = accessors.mapBufferViews(viewMap::getValue)
    val textures = model.getValue("textures") as JsonArray
    var requiresBasis = false
    model["textures"] = JsonArray(textures.map { element ->
        val texture = element.jsonObject.remapIndex("source", imageMap)
        val extensions = texture["extensions"] as? JsonObject ?: return@map texture
        val basis = extensions[BASIS_EXTENSION] as? JsonObject ?: return@map texture
        if ("source" !in texture) requiresBasis = true
        val updated = JsonObject(extensions + (BASIS_EXTENSION to basis.remapIndex("source", imageMap)))
        JsonObject(texture + ("extensions" to updated))
    })
    if (requiresBasis) {
        val required = (model["extensionsRequired"] as? JsonArray).orEmpty()
        model["extensionsRequired"] = JsonArray((required + JsonPrimitive(BASIS_EXTENSION)).distinct())
    }
}

// These extensions use texture, material, accessor or node indices. None adds a
// buffer/image reference outside the core tables and KHR_texture_basisu.source.
private fun usesCoreResourceIndices(extension: String): Boolean =
    extension == BASIS_EXTENSION || extension.startsWith("KHR_materials_") ||
        extension in setOf("KHR_texture_transform", "KHR_mesh_quantization", "KHR_lights_punctual", "EXT_mesh_gpu_instancing")

private fun JsonObject.index(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

private fun JsonObject.remapIndex(key: String, indices: Map<Int, Int>): JsonObject {
    val old = index(key) ?: return this
    val updated = indices[old] ?: return JsonObject(this - key)
    return if (updated == old) this else JsonObject(this + (key to JsonPrimitive(updated)))
}

private fun JsonElement.mapBufferViews(map: (Int) -> Int): JsonElement = when (this) {
    is JsonArray -> JsonArray(this.map { it.mapBufferViews(map) })
    is JsonObject -> JsonObject(mapValues { (key, value) ->
        when (key) {
            "bufferView" -> (value as? JsonPrimitive)?.intOrNull?.let { JsonPrimitive(map(it)) } ?: value
            "extras", "extensions" -> value
            else -> value.mapBufferViews(map)
        }
    })
    else -> this
}

private fun JsonObject.isWebp(): Boolean {
    string("mimeType")?.let { return it.equals("image/webp", ignoreCase = true) }
    val uri = string("uri") ?: return false
    if (uri.startsWith("data:", ignoreCase = true)) {
        return uri.startsWith("data:image/webp;", ignoreCase = true) || uri.startsWith("data:image/webp,", ignoreCase = true)
    }
    return percentDecode(uri).endsWith(".webp", ignoreCase = true)
}

/** Decodes `%XX` escapes as UTF-8; a `%` that is not followed by two hex digits is kept. */
private fun percentDecode(uri: String): String {
    if ('%' !in uri) return uri
    val source = uri.encodeToByteArray()
    val out = ByteArrayOutputStream(source.size)
    var index = 0
    while (index < source.size) {
        val high = if (index + 2 < source.size) hexDigit(source[index + 1]) else -1
        val low = if (index + 2 < source.size) hexDigit(source[index + 2]) else -1
        if (source[index] == '%'.code.toByte() && high >= 0 && low >= 0) {
            out.write(high * HEX_RADIX + low)
            index += PERCENT_ESCAPE_LENGTH
        } else {
            out.write(source[index].toInt())
            index++
        }
    }
    return out.toByteArray().decodeToString()
}

private fun hexDigit(byte: Byte): Int = Character.digit(byte.toInt().toChar(), HEX_RADIX)

/**
 * Classpath path of the file [uri] names from [folder], with `.` and `..` resolved. A
 * leading `/` starts from the classpath root.
 */
private fun resolveSibling(folder: String, uri: String): String {
    val segments = ArrayList<String>()
    val full = if (uri.startsWith("/")) uri else "$folder/$uri"
    for (segment in full.split('/')) {
        when (segment) {
            "", "." -> Unit
            ".." -> {
                require(segments.isNotEmpty()) {
                    "glTF resource '$uri' points outside the bundled assets"
                }
                segments.removeAt(segments.lastIndex)
            }
            else -> segments.add(segment)
        }
    }
    return segments.joinToString("/")
}

private fun ByteArray.isGlb(): Boolean =
    size >= GLB_MAGIC.size && GLB_MAGIC.indices.all { this[it] == GLB_MAGIC[it] }

internal object DesktopAssets {
    fun classLoader(): ClassLoader =
        Thread.currentThread().contextClassLoader ?: DesktopAssets::class.java.classLoader

    fun bytes(path: String, loader: ClassLoader = classLoader()): ByteArray {
        val normalized = path.removePrefix("/")
        val stream = loader.getResourceAsStream(normalized)
            ?: loader.getResourceAsStream("/$normalized")
            ?: throw IllegalArgumentException("Classpath asset not found: $path")
        return stream.use { it.readBytes() }
    }
}

private const val HEX_RADIX = 16
private const val PERCENT_ESCAPE_LENGTH = 3
private const val BINARY_MIME = "application/octet-stream"
private const val WEBP_EXTENSION = "EXT_texture_webp"
private const val BASIS_EXTENSION = "KHR_texture_basisu"
private const val GLB_JSON_OFFSET = 20
private const val GLB_JSON_CHUNK = 0x4e4f534a

// RFC 3986 scheme: `data:` (already embedded) and `https:` and the like, which are not files
// next to the asset.
private val RESOURCE_URI_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

// "glTF" — the first four bytes of every GLB.
private val GLB_MAGIC = byteArrayOf(0x67, 0x6C, 0x54, 0x46)
