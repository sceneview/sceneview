package io.github.sceneview.material

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A successful binding alone cannot catch a vsm variant filter on the fallback (#5822). */
class FallbackMaterialContractTest {
    @Test
    fun `opaque unlit grey ships both mobile shaders for the DPCF moments pass`() {
        val glsl = glslChunk(File("src/main/assets/materials/opaque_unlit_colored.filamat"))
        // MAT_GLSL has an 8-byte header, then a uint64 count and seven bytes per entry:
        // shader model, variant, stage and a uint32 offset relative to the chunk payload.
        glsl.position(8)
        val count = glsl.long
        require(count in 1..(glsl.remaining() / 7).toLong()) { "Invalid GLSL shader count $count" }
        val tableEnd = glsl.position() + count.toInt() * 7
        val stages = mutableSetOf<Int>()
        repeat(count.toInt()) {
            val model = glsl.get().toInt()
            val variant = glsl.get().toInt()
            val stage = glsl.get().toInt()
            val offset = glsl.int
            if (model == 1 && variant == 0x50 && offset in tableEnd until glsl.limit()) {
                stages += stage
            }
        }
        assertTrue("Missing mobile MNT | DEP (0x50) vertex shader", 0 in stages)
        assertTrue("Missing mobile MNT | DEP (0x50) fragment shader", 1 in stages)
    }

    private fun glslChunk(file: File): ByteBuffer {
        val blob = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        // Chunk tags are eight ASCII characters packed into a little-endian uint64.
        val tag = ByteArray(8)
        while (blob.remaining() >= 12) {
            blob.get(tag)
            val size = blob.int
            require(size in 0..blob.remaining()) { "Invalid chunk size in $file" }
            if (String(tag, Charsets.US_ASCII).reversed() == "MAT_GLSL") {
                return blob.slice().order(ByteOrder.LITTLE_ENDIAN).apply { limit(size) }
            }
            blob.position(blob.position() + size)
        }
        error("Missing MAT_GLSL in $file")
    }
}
