package io.github.sceneview.loaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

/**
 * What is not a KTX1 file is refused before Filament reads it.
 *
 * Filament's `Ktx1Bundle` checks the size of the header and its identifier with a precondition,
 * and on Android a failed precondition ends the process ("KTX buffer is too small", "KTX has
 * unexpected identifier"). A server that answers 200 with an error page did exactly that to
 * `loadKTX1Environment(url)`, and again at each launch, because the page was in the file cache.
 */
class Ktx1HeaderTest {

    private val identifier = byteArrayOf(
        0xAB.toByte(), 0x4B, 0x54, 0x58, 0x20, 0x31, 0x31, 0xBB.toByte(), 0x0D, 0x0A, 0x1A, 0x0A
    )

    private fun ktx(size: Int = 64): ByteBuffer = ByteBuffer.allocate(size).apply {
        put(identifier)
        rewind()
    }

    @Test
    fun `a KTX1 header is accepted and the buffer is left where it was`() {
        val buffer = ktx(size = 256)

        assertTrue(buffer.isKtx1())
        requireKtx1(buffer, "indirect light")

        assertEquals(0, buffer.position())
        assertEquals(256, buffer.remaining())
    }

    @Test
    fun `the header is read from the position of the buffer`() {
        val buffer = ByteBuffer.allocate(8 + 64).apply {
            position(8)
            put(identifier)
            position(8)
        }

        assertTrue(buffer.isKtx1())
    }

    @Test
    fun `an error page is refused with an exception`() {
        val page = ByteBuffer.wrap("<!DOCTYPE html><html><body>Service unavailable</body></html>".padEnd(200).toByteArray())

        assertFalse(page.isKtx1())
        val refusal = assertThrows(IllegalArgumentException::class.java) { requireKtx1(page, "skybox") }
        assertTrue(refusal.message!!.contains("skybox"))
    }

    @Test
    fun `a Git LFS pointer and a truncated file are refused`() {
        val pointer = ByteBuffer.wrap("version https://git-lfs.github.com/spec/v1\noid sha256:0\nsize 1\n".toByteArray())
        assertFalse(pointer.isKtx1())
        // The identifier alone: Filament would read the 13 fields after it.
        assertFalse(ktx(size = 12).isKtx1())
        assertFalse(ByteBuffer.allocate(0).isKtx1())
    }

    @Test
    fun `a KTX2 file is refused`() {
        val ktx2 = ByteBuffer.allocate(128).apply {
            put(byteArrayOf(0xAB.toByte(), 0x4B, 0x54, 0x58, 0x20, 0x32, 0x30, 0xBB.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
            rewind()
        }
        assertFalse(ktx2.isKtx1())
    }
}
