package io.github.sceneview.ar.depth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DepthOcclusionFilterTest {

    private fun image(vararg mm: Int, padding: Int = 0): ByteBuffer {
        val buffer = ByteBuffer.allocate(mm.size * 2 + padding).order(ByteOrder.LITTLE_ENDIAN)
        mm.forEach { buffer.putShort(it.toShort()) }
        buffer.rewind()
        return buffer
    }

    private fun DepthOcclusionFilter.feed(t: Long, vararg mm: Int): Boolean =
        update(t, image(*mm), width = mm.size, height = 1, rowStrideBytes = mm.size * 2)

    private fun DepthOcclusionFilter.out(i: Int = 0): Int = output.getShort(i * 2).toInt() and 0xFFFF

    /** One camera frame. Return the depth the model sees, or null for a cleared mask. */
    private fun DepthOcclusionFilter.frame(
        now: Long, depth: Long? = null, mm: Int = 400, raw: Boolean = false,
    ): Int? {
        onCameraFrame(now)
        if (depth != null) update(if (raw) now else depth, image(mm), 1, 1, 2, depth)
        return if (width == 0) null else out()
    }

    @Test
    fun `steady depth 150 ms behind the camera keeps updating the mask`() {
        val filter = DepthOcclusionFilter()
        for (t in 0L..1_000_000_000L step 33_000_000L) {
            assertEquals(400, filter.frame(t + 150_000_000L, t))
            assertEquals(t, filter.lastTimestampNs)
        }
    }

    @Test
    fun `an image every 130 ms keeps the mask between images but starts new history`() {
        val filter = DepthOcclusionFilter()
        repeat(8) { i ->
            val now = i * 130_000_000L
            val mm = if (i % 2 == 0) 400 else 3000
            assertEquals(mm, filter.frame(now, now, mm))
            assertEquals(mm, filter.frame(now + 120_000_000L, now))
            assertEquals(mm, filter.frame(now + 129_000_000L))
        }
    }

    @Test
    fun `missing or repeated depth clears the mask once after 300 ms of silence`() {
        val received = 1_000_000_000L
        val captured = received - 50_000_000L
        val limit = received + 300_000_000L
        for (missingOrRepeated in listOf(null, captured)) {
            val filter = DepthOcclusionFilter()
            assertEquals(400, filter.frame(received, captured))
            repeat(120) { assertEquals(400, filter.frame(limit, missingOrRepeated)) }
            assertNull(filter.frame(limit + 1, missingOrRepeated))
            assertNull(filter.frame(limit + 2, captured))
            // Only 1 ns between measurements. The expired chair must still be gone.
            assertEquals(3000, filter.frame(limit + 3, captured + 1, 3000))
        }
    }

    @Test
    fun `raw reprojections keep the mask but cannot confirm their own jump`() {
        val filter = DepthOcclusionFilter()
        val step = 33_000_000L
        assertEquals(400, filter.frame(step, step, raw = true))
        for (i in 2L..8L) {
            assertEquals(400, filter.frame(i * step, 2 * step, 3000, raw = true))
        }
        assertEquals(400, filter.frame(17 * step))
        assertNull(filter.frame(18 * step))
        assertEquals(3000, filter.frame(19 * step, 2 * step, 3000, raw = true))
    }

    @Test
    fun `depth stamped just ahead of the camera still hides`() {
        val filter = DepthOcclusionFilter()
        for (t in 0L..1_000_000_000L step 33_000_000L) {
            assertEquals(400, filter.frame(t, t + 20_000_000L))
            assertEquals(t + 20_000_000L, filter.lastTimestampNs)
        }
    }

    @Test
    fun `a replay rewind or a resume cannot inherit the last view`() {
        val filter = DepthOcclusionFilter()
        val ms = 1_000_000L
        assertEquals(400, filter.frame(2000 * ms, 1950 * ms))
        assertEquals(400, filter.frame(2050 * ms))
        assertNull(filter.frame(2020 * ms)) // Rewound but still ahead of the last arrival.
        assertNull(filter.frame(10 * ms, 1950 * ms)) // Image from the previous playback.
        assertEquals(3000, filter.frame(11 * ms, 11 * ms, 3000))
        filter.discardHistory() // Resume at the same playback time.
        assertNull(filter.frame(11 * ms, 11 * ms))
        assertEquals(400, filter.frame(12 * ms, 12 * ms))
    }

    @Test
    fun `the first image is taken as is`() {
        val filter = DepthOcclusionFilter()
        assertTrue(filter.feed(1, 1000, 0, 2500))
        assertEquals(1000, filter.out(0))
        assertEquals(DepthOcclusionFilter.NO_DEPTH_MM, filter.out(1))
        assertEquals(2500, filter.out(2))
    }

    @Test
    fun `the same timestamp is not uploaded again and keeps the last depth`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 1000)
        assertFalse(filter.feed(1, 0))
        assertEquals(1000, filter.out())
    }

    @Test
    fun `small changes are averaged`() {
        val filter = DepthOcclusionFilter(alpha = 0.5f)
        filter.feed(1, 1000)
        filter.feed(2, 1100)
        assertEquals(1050, filter.out())
    }

    @Test
    fun `a single swing to the background is ignored`() {
        // The white mullion of O1: 400 mm, one image at 5 m, back to 400 mm.
        val filter = DepthOcclusionFilter()
        filter.feed(1, 400)
        filter.feed(2, 5000)
        assertEquals(400, filter.out())
        filter.feed(3, 400)
        assertEquals(400, filter.out())
    }

    @Test
    fun `a swing that alternates every image never reaches the output`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 400)
        for (t in 2L..20L) {
            filter.feed(t, if (t % 2 == 0L) 5000 else 400)
            assertEquals("image $t", 400, filter.out())
        }
    }

    @Test
    fun `a confirmed jump lands one image later, in both directions`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 3000)
        filter.feed(2, 500)
        assertEquals(3000, filter.out())
        filter.feed(3, 500)
        assertEquals(500, filter.out())
        filter.feed(4, 3000)
        filter.feed(5, 3000)
        assertEquals(3000, filter.out())
    }

    @Test
    fun `a jump first seen on a reprojection also needs a second measurement`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 400)
        filter.update(2, image(5000), 1, 1, 2, measurementTimestampNs = 1)
        filter.update(3, image(5000), 1, 1, 2, measurementTimestampNs = 1)
        assertEquals(400, filter.out())
        filter.update(4, image(4900), 1, 1, 2, measurementTimestampNs = 2)
        assertEquals(4900, filter.out())
    }

    @Test
    fun `a hole keeps the last depth for holdFrames images, then is released`() {
        val filter = DepthOcclusionFilter(holdFrames = 2)
        filter.feed(1, 1200)
        filter.feed(2, 0)
        assertEquals(1200, filter.out())
        filter.feed(3, 0)
        assertEquals(1200, filter.out())
        filter.feed(4, 0)
        assertEquals(DepthOcclusionFilter.NO_DEPTH_MM, filter.out())
        assertEquals(1f, filter.holeFraction, 0f)
    }

    @Test
    fun `depth after a hole is taken as is`() {
        val filter = DepthOcclusionFilter(holdFrames = 0)
        filter.feed(1, 1200)
        filter.feed(2, 0)
        filter.feed(3, 4000)
        assertEquals(4000, filter.out())
    }

    @Test
    fun `row padding is skipped`() {
        val filter = DepthOcclusionFilter()
        // 2x2 image, 6-byte rows (2 bytes of padding per row).
        val buffer = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putShort(0, 100).putShort(2, 200).putShort(4, 9999)
        buffer.putShort(6, 300).putShort(8, 400).putShort(10, 9999)
        filter.update(1, buffer, width = 2, height = 2, rowStrideBytes = 6)
        assertEquals(listOf(100, 200, 300, 400), (0..3).map { filter.out(it) })
        assertEquals(0, buffer.position())
    }

    @Test
    fun `depths above 32 m survive the unsigned round trip`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 40000)
        assertEquals(40000, filter.out())
    }

    @Test
    fun `a measured 65535 mm stays distinct from no depth only through holeFraction`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 65535, 0)
        assertEquals(65534, filter.out(0))
        assertEquals(0.5f, filter.holeFraction, 0f)
    }

    @Test
    fun `a resolution change starts over`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1, 1000)
        filter.feed(2, 3000, 3000)
        assertEquals(3000, filter.out(0))
        assertEquals(2, filter.width)
    }

    @Test
    fun `after a long gap the held depth belongs to another view and is dropped`() {
        val gap = DepthOcclusionFilter.DEFAULT_MAX_GAP_NS
        val filter = DepthOcclusionFilter()
        // A chair 1.5 m away covers both texels, then the camera turns to a floor at 2.8 m.
        filter.feed(1, 1500, 1500)
        filter.feed(1 + gap, 2800, 0)
        assertEquals("within the gap a jump still waits", 1500, filter.out(0))
        filter.feed(2 + 2 * gap, 2800, 0)
        assertEquals(2800, filter.out(0))
        assertEquals(DepthOcclusionFilter.NO_DEPTH_MM, filter.out(1))
    }

    @Test
    fun `two missed images at 30 Hz still ignore a single swing`() {
        val filter = DepthOcclusionFilter()
        filter.feed(0, 400)
        filter.feed(100_000_000, 5000)
        assertEquals(400, filter.out())
    }

    @Test
    fun `raw depth measured at 10 Hz and reprojected to each camera image keeps its history`() {
        val filter = DepthOcclusionFilter()
        for (frame in 0L..12L) {
            // One swing to the background, in the measurement of the frames 6 to 8.
            val measurement = frame / 3
            filter.update(
                frame * 33_000_000, image(if (measurement == 2L) 5000 else 400), 1, 1, 2,
                measurementTimestampNs = measurement * 100_000_000,
            )
            assertEquals("frame $frame", 400, filter.out())
        }
    }

    @Test
    fun `a clock that goes back starts over`() {
        val filter = DepthOcclusionFilter()
        filter.feed(1_000, 1500)
        filter.feed(10, 2800)
        assertEquals(2800, filter.out())
    }
}
