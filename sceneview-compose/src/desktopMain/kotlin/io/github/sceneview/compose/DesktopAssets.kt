package io.github.sceneview.compose

import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.Base64

internal fun loadDesktopAsset(
    path: String,
    loader: ClassLoader = desktopAssetLoader(),
): ByteArray {
    val bytes = desktopAssetBytes(path, loader)
    val folder = path.removePrefix("/").substringBeforeLast('/', missingDelimiterValue = "")
    return prepareDesktopModel(bytes) { uri -> desktopAssetBytes(resolveSibling(folder, uri), loader) }
}

/** Embeds relative buffer and image URIs in bundled glTF JSON. GLB bytes pass straight through. */
internal fun prepareDesktopModel(bytes: ByteArray, readSibling: (String) -> ByteArray): ByteArray {
    if (bytes.matches(0, 0x67, 0x6c, 0x54, 0x46)) return bytes // "glTF", the GLB magic
    var copied = 0
    val output = ByteArrayOutputStream()
    // Visit the arrays in document order so only the URI values need to be spliced.
    for ((name, array) in JsonValue(bytes, 0, bytes.size).fields()) {
        if (name != "images" && name != "buffers") continue
        for (entry in array.elements()) {
            val fields = entry.fields()
            val value = fields["uri"] ?: continue
            val path = value.relativePath() ?: continue
            val data = readSibling(path)
            val type = if (name == "buffers") {
                BINARY_MIME
            } else {
                fields["mimeType"]?.string()?.baseMimeType() ?: imageType(path, data)
            }
            output.write(bytes, copied, value.start + 1 - copied)
            output.write(URI("data", "$type;base64,", null).toASCIIString().encodeToByteArray())
            Base64.getEncoder().wrap(output).use { it.write(data) }
            copied = value.end - 1
        }
    }
    if (copied == 0) return bytes
    output.write(bytes, copied, bytes.size - copied)
    return output.toByteArray()
}

private fun String.baseMimeType(): String? =
    substringBefore(';').trim(' ', '\t').takeIf(BASE_MIME_TYPE::matches)?.lowercase()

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

/** A slice of the original UTF-8 JSON. Children are scanned only for the glTF tables we inspect. */
private class JsonValue(val bytes: ByteArray, val start: Int, val end: Int) {
    fun fields(): Map<String, JsonValue> = children('{').toMap()
    fun elements(): List<JsonValue> = children('[').map { it.second }.toList()
    fun string(limit: Int = end - start): String? =
        if (end > start + 1 && charAt(start) == '"') {
            unescapeJson(bytes.decodeToString(start + 1, start + 1 + minOf(limit, end - start - 2)))
        } else null

    fun relativePath(): String? {
        // Skip embedded data without copying its payload. Each character can be a six-byte JSON escape.
        if (string(limit = "data:".length * 6)?.startsWith("data:", ignoreCase = true) == true) return null
        val uri = string() ?: return null
        if (uri.isEmpty() || URI_SCHEME.containsMatchIn(uri)) return null
        return percentDecode(uri)
    }

    private fun charAt(index: Int) = bytes[index].toInt().toChar()

    private fun skipWhitespace(from: Int): Int {
        var index = from
        while (index < end && charAt(index).isWhitespace()) index++
        return index
    }

    private fun children(open: Char): Sequence<Pair<String, JsonValue>> = sequence {
        var at = skipWhitespace(start)
        if (at >= end || charAt(at) != open) return@sequence
        at = skipWhitespace(at + 1)
        while (at < end && charAt(at) != '}' && charAt(at) != ']') {
            var name = ""
            if (open == '{') {
                if (charAt(at) != '"') return@sequence
                val quote = stringEnd(at)
                name = unescapeJson(bytes.decodeToString(at + 1, quote))
                at = skipWhitespace(quote + 1)
                if (at >= end || charAt(at) != ':') return@sequence
                at = skipWhitespace(at + 1)
            }
            val next = valueEnd(at)
            yield(name to JsonValue(bytes, at, next))
            at = skipWhitespace(next)
            if (at >= end || charAt(at) != ',') return@sequence
            at = skipWhitespace(at + 1)
        }
    }

    private fun stringEnd(open: Int): Int {
        var at = open + 1
        while (at < end) {
            when (charAt(at)) {
                '\\' -> at += 2
                '"' -> return at
                else -> at++
            }
        }
        throw IllegalArgumentException("Unterminated glTF JSON string")
    }

    private fun valueEnd(start: Int): Int {
        var at = start
        var depth = 0
        while (at < end) {
            when (charAt(at)) {
                '"' -> at = stringEnd(at)
                '{', '[' -> depth++
                '}', ']' -> {
                    if (depth == 0) return at
                    depth--
                }
                ',' -> if (depth == 0) return at
                else -> if (depth == 0 && charAt(at).isWhitespace()) return at
            }
            at++
        }
        return at
    }
}

private fun unescapeJson(raw: String): String {
    if ('\\' !in raw) return raw
    val out = StringBuilder(raw.length)
    var index = 0
    while (index < raw.length) {
        val char = raw[index++]
        if (char != '\\' || index >= raw.length) {
            out.append(char)
            continue
        }
        when (val escaped = raw[index++]) {
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'b' -> out.append('\b')
            'f' -> out.append('\u000C')
            'u' -> {
                val code = raw.substring(index, minOf(index + UNICODE_ESCAPE_DIGITS, raw.length))
                    .toIntOrNull(HEX_RADIX)
                if (code != null) out.append(code.toChar())
                index += UNICODE_ESCAPE_DIGITS
            }
            else -> out.append(escaped)
        }
    }
    return out.toString()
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

private fun desktopAssetLoader(): ClassLoader =
    Thread.currentThread().contextClassLoader ?: ModelSource::class.java.classLoader

/** Bytes of the classpath resource at [path], with or without its leading `/`. */
internal fun desktopAssetBytes(path: String, loader: ClassLoader = desktopAssetLoader()): ByteArray {
    val normalized = path.removePrefix("/")
    val stream = loader.getResourceAsStream(normalized)
        ?: loader.getResourceAsStream("/$normalized")
        ?: throw IllegalArgumentException("Classpath asset not found: $path")
    return stream.use { it.readBytes() }
}

private const val BINARY_MIME = "application/octet-stream"
// RFC 6838 section 4.2, restricted-name syntax for both halves of a media type.
private const val MIME_NAME = "[a-zA-Z0-9][a-zA-Z0-9!#$&^_.+-]{0,126}"
private val BASE_MIME_TYPE = Regex("$MIME_NAME/$MIME_NAME")
private const val HEX_RADIX = 16
private const val UNICODE_ESCAPE_DIGITS = 4
private const val PERCENT_ESCAPE_LENGTH = 3
