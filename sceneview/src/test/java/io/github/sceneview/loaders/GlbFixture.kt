package io.github.sceneview.loaders

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A GLB of [json] and [bin], each padded to 4 bytes the way glTF asks (spaces, zeros), and without
 * a BIN chunk when [bin] is `null`. Little-endian, at position 0.
 */
internal fun glb(json: String, bin: ByteArray? = null): ByteBuffer {
    val jsonChunk = json.toByteArray().let { it + ByteArray((4 - it.size % 4) % 4) { ' '.code.toByte() } }
    val binChunk = bin?.let { it + ByteArray((4 - it.size % 4) % 4) }
    val size = 12 + 8 + jsonChunk.size + (binChunk?.let { 8 + it.size } ?: 0)
    return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(0x46546C67).putInt(2).putInt(size) // "glTF", version 2
        putInt(jsonChunk.size).putInt(0x4E4F534A).put(jsonChunk) // "JSON"
        if (binChunk != null) putInt(binChunk.size).putInt(0x004E4942).put(binChunk) // "BIN\0"
        flip()
    }
}
