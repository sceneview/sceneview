package io.github.sceneview.loaders

import androidx.annotation.RequiresApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Adler32
import java.util.zip.CRC32

/**
 * One non-interlaced RGBA8 PNG with one IDAT. Each stored DEFLATE block holds as many
 * whole scanlines as fit in its 16-bit length. No compression, filtering or pixel conversion.
 */
internal object StoredPng {
    private const val BLOCK_MAX = 65535
    private const val BLOCK_HEADER = 5 // BFINAL/BTYPE, LEN, NLEN
    private const val PNG_OVERHEAD = 8 + 25 + 12 + 12 // signature, IHDR, IDAT framing, IEND
    private const val ZLIB_OVERHEAD = 2 + 4 // CMF/FLG, Adler32

    fun size(width: Int, height: Int): Int {
        val max = WebPTextureTranscoder.MAX_TEXTURE_EDGE
        require(width in 1..max && height in 1..max)
        val line = width * 4 + 1
        val rows = BLOCK_MAX / line
        return PNG_OVERHEAD + ZLIB_OVERHEAD + height * line + ((height + rows - 1) / rows) * BLOCK_HEADER
    }

    /**
     * Copy the tightly packed [pixels] directly into the tail of the output. Moving forward,
     * each block's output ends before the next block's input, since all the framing and filter
     * bytes still to write fit in the gap. Only one block of scratch space is needed.
     */
    @RequiresApi(26) // CRC32.update(ByteBuffer)
    fun write(out: ByteBuffer, width: Int, height: Int, pixels: (ByteBuffer) -> Unit): ByteBuffer {
        val size = size(width, height)
        require(out.remaining() == size && out.position() == 0)
        val rowBytes = width * 4
        val line = rowBytes + 1
        val rows = minOf(height, BLOCK_MAX / line)
        val block = ByteArray(rows * line)
        val raw = out.duplicate().apply { position(size - rowBytes * height) }.slice()
        pixels(raw)
        raw.rewind()

        out.order(ByteOrder.BIG_ENDIAN)
        fun finishChunk(typeOffset: Int) {
            val crc = CRC32()
            crc.update(out.duplicate().apply {
                limit(out.position())
                position(typeOffset)
            })
            out.putInt(crc.value.toInt())
        }

        out.putLong(0x89504E470D0A1A0AuL.toLong())
        out.putInt(13)
        val ihdr = out.position()
        out.putInt(0x49484452) // IHDR
        out.putInt(width).putInt(height)
        out.put(8).put(6).put(0).put(0).put(0)
        finishChunk(ihdr)

        out.putInt(size - PNG_OVERHEAD)
        val idat = out.position()
        out.putInt(0x49444154) // IDAT
        out.put(0x78).put(0x01) // zlib, 32 KiB window, fastest, no dictionary
        val adler = Adler32()
        var left = height
        while (left > 0) {
            val count = minOf(left, rows)
            val length = count * line
            // Leave the first byte of every scanline at zero (PNG filter None).
            repeat(count) { raw.get(block, it * line + 1, rowBytes) }
            left -= count
            out.put(if (left == 0) 1.toByte() else 0.toByte())
            out.order(ByteOrder.LITTLE_ENDIAN)
            out.putShort(length.toShort()).putShort(length.inv().toShort())
            out.put(block, 0, length)
            adler.update(block, 0, length)
        }
        out.order(ByteOrder.BIG_ENDIAN)
        out.putInt(adler.value.toInt())
        finishChunk(idat)
        out.putInt(0)
        val iend = out.position()
        out.putInt(0x49454E44) // IEND
        finishChunk(iend)
        check(out.position() == size)
        out.flip()
        return out
    }

    private const val MODEL_BYTES = 33 * 1024 * 1024
    private val processAvailable = AtomicInteger(2 * MODEL_BYTES)

    /** One serial load, sharing the process allowance with concurrent loads. */
    class Budget(
        private val limit: Int = MODEL_BYTES,
        private val available: AtomicInteger = processAvailable,
        private val unmap: (ByteBuffer) -> Unit,
    ) {
        private val mappings = mutableListOf<ByteBuffer>()
        var used = 0
            private set

        private fun reserve(size: Int): Boolean {
            if (size !in 1..(limit - used)) return false
            while (true) {
                val free = available.get()
                if (size > free) return false
                if (available.compareAndSet(free, free - size)) return true
            }
        }

        fun encode(
            size: Int,
            stored: () -> ByteBuffer,
            compressed: () -> ByteBuffer?,
        ): ByteBuffer? {
            if (!reserve(size)) return compressed()
            var png: ByteBuffer? = null
            try {
                png = stored()
                mappings.add(png)
                used += size
                return png
            } catch (_: Throwable) {
                // Even registering a successful mapping can fail on an exhausted Java heap.
                try {
                    if (png != null) unmap(png)
                } finally {
                    available.addAndGet(size)
                }
                return compressed()
            }
        }

        /** Return the whole attempt's reservations after its mappings have been released. */
        fun reset() {
            try {
                for (i in mappings.indices) unmap(mappings[i])
            } finally {
                mappings.clear()
                if (used != 0) available.addAndGet(used)
                used = 0
            }
        }
    }
}
