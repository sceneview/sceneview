package io.github.sceneview.compose

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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
    val json = prepareGltfJson(bytes.decodeToString(GLB_JSON_OFFSET, end), null) ?: return bytes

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
    if (readSibling != null) {
        for (key in listOf("buffers", "images")) {
            val entries = original[key] as? JsonArray ?: continue
            model[key] = JsonArray(entries.map { embed(it.jsonObject, key == "images", readSibling) })
        }
    }

    val prepared = selectDesktopTextures(JsonObject(model))
    return if (prepared == original) null else prepared.toString().encodeToByteArray()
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
    when (path.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "ktx2" -> "image/ktx2"
        "webp" -> "image/webp"
        else -> when {
            data.matches(0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/png"
            data.matches(0, 0xff, 0xd8, 0xff) -> "image/jpeg"
            data.matches(0, 0xab, 0x4b, 0x54, 0x58, 0x20, 0x32, 0x30, 0xbb, 0x0d, 0x0a, 0x1a, 0x0a) -> "image/ktx2"
            data.matches(0, 0x52, 0x49, 0x46, 0x46) && data.matches(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp"
            else -> BINARY_MIME
        }
    }

private fun ByteArray.matches(offset: Int, vararg signature: Int): Boolean =
    size >= offset + signature.size && signature.indices.all { this[offset + it] == signature[it].toByte() }

private fun selectDesktopTextures(model: JsonObject): JsonObject {
    val textures = model["textures"] as? JsonArray ?: return model
    val images = model["images"] as? JsonArray ?: return model
    val selected = textures.mapIndexed { index, element ->
        val texture = element.jsonObject
        val extensions = texture["extensions"] as? JsonObject
        val webp = extensions?.get(WEBP_EXTENSION)
        val basis = extensions?.get("KHR_texture_basisu") as? JsonObject
        val source = ((basis ?: texture)["source"] as? JsonPrimitive)?.intOrNull
        val image = source?.let { images.getOrNull(it) as? JsonObject }
        if ((webp != null && image == null) || image?.isWebp() == true) {
            throw IllegalArgumentException("Desktop texture $index requires WebP. Export the texture as PNG, JPEG or KTX2.")
        }
        if (webp == null) return@mapIndexed texture
        // gltfio prefers EXT_texture_webp even when the texture has a core fallback.
        val remaining = extensions - WEBP_EXTENSION
        if (remaining.isEmpty()) JsonObject(texture - "extensions")
        else JsonObject(texture + ("extensions" to JsonObject(remaining)))
    }
    if (selected == textures) return model
    val result = model.toMutableMap()
    result["textures"] = JsonArray(selected)
    for (key in listOf("extensionsUsed", "extensionsRequired")) {
        val extensions = model[key] as? JsonArray ?: continue
        val remaining = extensions.filter { it != JsonPrimitive(WEBP_EXTENSION) }
        if (remaining.isEmpty()) result.remove(key) else result[key] = JsonArray(remaining)
    }
    return JsonObject(result)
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
private const val GLB_JSON_OFFSET = 20
private const val GLB_JSON_CHUNK = 0x4e4f534a

// RFC 3986 scheme: `data:` (already embedded) and `https:` and the like, which are not files
// next to the asset.
private val RESOURCE_URI_SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")

// "glTF" — the first four bytes of every GLB.
private val GLB_MAGIC = byteArrayOf(0x67, 0x6C, 0x54, 0x46)
