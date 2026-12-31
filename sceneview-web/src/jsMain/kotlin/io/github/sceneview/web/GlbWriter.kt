package io.github.sceneview.web

import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.DataView
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set

internal const val GLB_MAGIC = 0x46546C67 // "glTF"
internal const val GLB_CHUNK_JSON = 0x4E4F534A // "JSON"
internal const val GLB_CHUNK_BIN = 0x004E4942 // "BIN\0"
internal const val GLB_HEADER_SIZE = 12
internal const val GLB_CHUNK_HEADER_SIZE = 8

/** A growable byte buffer. Chunks are referenced, not copied, until [copyTo]. */
internal class ByteSink {
    private val chunks = mutableListOf<Uint8Array>()

    var size: Int = 0
        private set

    fun write(bytes: Uint8Array) {
        if (bytes.length > 0) {
            chunks += bytes
            size += bytes.length
        }
    }

    /** Writes [count] zero bytes. */
    fun pad(count: Int) {
        if (count > 0) write(Uint8Array(count))
    }

    fun copyTo(out: Uint8Array, start: Int) {
        var offset = start
        chunks.forEach {
            out.set(it, offset)
            offset += it.length
        }
    }
}

internal fun encodeUtf8(text: String): Uint8Array =
    js("new TextEncoder()").encode(text).unsafeCast<Uint8Array>()

/** Binary glTF: the [gltf] JSON chunk, then the [bin] chunk unless it is empty. */
internal fun buildGlb(gltf: dynamic, bin: ByteSink): ArrayBuffer {
    val json = encodeUtf8(JSON.stringify(gltf))
    val jsonPadding = (4 - json.length % 4) % 4
    val binPadding = (4 - bin.size % 4) % 4
    val total = GLB_HEADER_SIZE +
        GLB_CHUNK_HEADER_SIZE + json.length + jsonPadding +
        if (bin.size == 0) 0 else GLB_CHUNK_HEADER_SIZE + bin.size + binPadding
    val out = ArrayBuffer(total)
    val view = DataView(out)
    val bytes = Uint8Array(out)
    view.setInt32(0, GLB_MAGIC, littleEndian = true)
    view.setInt32(4, 2, littleEndian = true)
    view.setInt32(8, total, littleEndian = true)
    view.setInt32(12, json.length + jsonPadding, littleEndian = true)
    view.setInt32(16, GLB_CHUNK_JSON, littleEndian = true)
    bytes.set(json, GLB_HEADER_SIZE + GLB_CHUNK_HEADER_SIZE)
    // The JSON chunk pads with SPACES, the BIN chunk with zeros (glTF 2.0 §3.3). A fresh
    // ArrayBuffer is already zero-filled, so only the spaces have to be written.
    val jsonEnd = GLB_HEADER_SIZE + GLB_CHUNK_HEADER_SIZE + json.length
    for (i in 0 until jsonPadding) bytes[jsonEnd + i] = 0x20.toByte()
    if (bin.size > 0) {
        val binHeader = jsonEnd + jsonPadding
        view.setInt32(binHeader, bin.size + binPadding, littleEndian = true)
        view.setInt32(binHeader + 4, GLB_CHUNK_BIN, littleEndian = true)
        bin.copyTo(bytes, binHeader + GLB_CHUNK_HEADER_SIZE)
    }
    return out
}
