package io.github.sceneview.loaders

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream

class StoredPngTest {
    @Test
    fun `stored blocks preserve every byte across short full and final scanlines`() {
        // 64 x 255 gives a single block of exactly 65535 bytes. A maximum-width row
        // leaves room for no second row in the same block.
        for ((width, height) in listOf(1 to 1, 64 to 255, 64 to 256, 511 to 131, 8192 to 3)) {
            val pixels = ByteArray(width * height * 4) { (it * 163 + it / 7).toByte() }
            val size = StoredPng.size(width, height)
            val out = ByteBuffer.allocateDirect(size).order(ByteOrder.LITTLE_ENDIAN)
            val png = StoredPng.write(out, width, height) { it.put(pixels) }
            assertSame(out, png)
            assertEquals(size, png.remaining())
            assertEquals(0x89504E470D0A1A0AuL.toLong(), png.long)

            fun chunk(type: String): ByteArray {
                val length = png.int
                val name = ByteArray(4).also { png.get(it) }
                assertEquals(type, String(name, Charsets.US_ASCII))
                val bytes = ByteArray(length).also { png.get(it) }
                val crc = CRC32().apply {
                    update(name)
                    update(bytes)
                }
                assertEquals(crc.value.toInt(), png.int)
                return bytes
            }

            val header = ByteBuffer.wrap(chunk("IHDR"))
            assertEquals(13, header.remaining())
            assertEquals(width, header.int)
            assertEquals(height, header.int)
            assertArrayEquals(byteArrayOf(8, 6, 0, 0, 0), ByteArray(5).also { header.get(it) })
            val idat = chunk("IDAT")
            assertEquals(0, chunk("IEND").size)
            assertFalse(png.hasRemaining())

            val zlib = ByteBuffer.wrap(idat).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(0x78, zlib.get().toInt())
            assertEquals(1, zlib.get().toInt())
            do {
                val flags = zlib.get().toInt()
                assertTrue(flags == 0 || flags == 1)
                val length = zlib.short.toInt() and 0xffff
                assertEquals(length xor 0xffff, zlib.short.toInt() and 0xffff)
                zlib.position(zlib.position() + length)
            } while (flags == 0)
            assertEquals(4, zlib.remaining()) // Adler32 is checked by the inflater.
            val raw = InflaterInputStream(idat.inputStream()).use { it.readBytes() }
            val row = width * 4
            val expected = ByteArray((row + 1) * height)
            repeat(height) { pixels.copyInto(expected, it * (row + 1) + 1, it * row, (it + 1) * row) }
            assertArrayEquals(expected, raw)
        }
    }

    @Test
    fun `budget includes framing and falls back without allocating an oversized PNG`() {
        val budget = StoredPng.Budget(available = AtomicInteger(Int.MAX_VALUE)) {}
        val fast = ByteBuffer.allocate(1)
        val compressed = ByteBuffer.allocate(1)
        val size = StoredPng.size(2048, 2048)
        repeat(2) { assertSame(fast, budget.encode(size, { fast }, { error("fits") })) }
        assertSame(compressed, budget.encode(size, { error("must not allocate") }, { compressed }))
        assertSame(compressed, budget.encode(StoredPng.size(4096, 4096), { error("4K") }, { compressed }))

        val exact = StoredPng.Budget(size, AtomicInteger(size)) {}
        assertSame(compressed, exact.encode(size, { throw OutOfMemoryError() }, { compressed }))
        assertSame(fast, exact.encode(size, { fast }, { error("failed allocations cost nothing") }))
        assertNull(exact.encode(1, { error("framing counts") }, { null }))
    }

    @Test
    fun `early reset lets a third load reuse the bytes and final cleanup cannot refund them twice`() {
        val available = AtomicInteger(66 * 1024 * 1024)
        val size = StoredPng.size(2048, 2048)
        var unmapped = 0
        val first = StoredPng.Budget(available = available) { unmapped++ }
        val second = StoredPng.Budget(available = available) {}
        val third = StoredPng.Budget(available = available) {}
        fun reserve(budget: StoredPng.Budget) = budget.encode(size, { ByteBuffer.allocate(1) }, { null })

        repeat(2) {
            assertTrue(reserve(first) != null)
            assertTrue(reserve(second) != null)
        }
        assertNull(reserve(third))
        first.reset()
        repeat(2) { assertTrue(reserve(third) != null) }
        first.reset()
        assertEquals(2, unmapped)
        assertEquals(66 * 1024 * 1024 - 4 * size, available.get())
    }

    @Test
    fun `retry after OOM restores both allowances on the same budget`() {
        val available = AtomicInteger(10)
        val released = mutableListOf<ByteBuffer>()
        val budget = StoredPng.Budget(10, available) { released.add(it) }
        fun prepare(png: ByteBuffer) {
            budget.reset()
            assertEquals(10, available.get())
            assertSame(png, budget.encode(10, { png }, { error("unexpected fallback") }))
            assertEquals(0, available.get())
        }
        val first = ByteBuffer.allocate(10)
        val second = ByteBuffer.allocate(10)
        assertThrows(OutOfMemoryError::class.java) {
            prepare(first)
            throw OutOfMemoryError("GLB preparation")
        }
        prepare(second)
        assertSame(first, released.single())
        budget.reset()
        budget.reset()
        assertEquals(2, released.size)
        assertSame(second, released.last())
        assertEquals(10, available.get())
    }

    @Test
    fun `overlapping loads reserve before mapping and return bytes on failure and cancellation`() {
        val available = AtomicInteger(10)
        val first = StoredPng.Budget(10, available) {}
        val other = StoredPng.Budget(10, available) {}
        val png = ByteBuffer.allocate(10)
        val compressed = ByteBuffer.allocate(1)
        var overlapping: ByteBuffer? = null
        assertSame(png, first.encode(7, {
            overlapping = other.encode(4, { png }, { compressed })
            png
        }, { error("fits") }))
        assertSame(compressed, overlapping)
        assertNull(other.encode(3, { throw OutOfMemoryError() }, { null }))
        assertNull(other.encode(3, { throw CancellationException() }, { null }))
        assertEquals(3, available.get())
        assertSame(png, other.encode(3, { png }, { error("fits") }))
        first.reset()
        assertEquals(7, available.get())
        other.reset()
        assertEquals(10, available.get())
    }
}
