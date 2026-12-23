package io.github.sceneview.node

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.roundToInt

class ContactShadowHeightMapTest {
    private val n = ContactShadowHeightMap.SIZE
    private val m = ContactShadowHeightMap.MASK_SIZE

    private fun maskAt(mask: ContactShadowHeightMap.Mask, x: Float, z: Float): Int {
        val u = ((x / mask.width + 0.5f) * m).toInt().coerceIn(0, m - 1)
        val v = ((-z / mask.depth + 0.5f) * m).toInt().coerceIn(0, m - 1)
        return mask.pixels[v * m + u].toInt() and 255
    }

    @Test fun fourFeetAreDarkAndSeatIsPale() {
        val heights = FloatArray(n * n) { i ->
            val x = i % n
            val z = i / n
            if (x in 7..15 || x in 80..88) {
                if (z in 7..15 || z in 80..88) 0f else 0.45f
            } else 0.45f
        }
        val mask = ContactShadowHeightMap(0.8f, 0.8f, heights).mask(1f)!!
        for (x in listOf(-0.3f, 0.3f)) for (z in listOf(-0.3f, 0.3f)) {
            assertTrue(maskAt(mask, x, z) > 230)
        }
        assertTrue(maskAt(mask, 0f, 0f) in 30..70)
        assertEquals(0, maskAt(mask, 1f, 1f))
    }

    @Test fun solidBaseStaysDarkAndFadeRemainsInMetres() {
        val map = ContactShadowHeightMap(1f, 0.6f, FloatArray(n * n))
        for (scale in listOf(0.5f, 1f, 2f, 4f)) {
            val mask = map.mask(scale)!!
            assertTrue(maskAt(mask, 0f, 0f) > 245)
            assertTrue(maskAt(mask, 0.5f + 0.06f / scale, 0f) in 40..205)
            assertEquals(0, maskAt(mask, 0.5f + 0.15f / scale, 0f))
        }
    }

    @Test fun twoSolesStaySeparatedAndHeightFadeTracksPhysicalScale() {
        val heights = FloatArray(n * n) { i ->
            val x = i % n
            val z = i / n
            if ((x in 8..27 || x in 68..87) && z in 12..83) 0f else Float.POSITIVE_INFINITY
        }
        val mask = ContactShadowHeightMap(0.65f, 0.3f, heights).mask(1f)!!
        assertTrue(maskAt(mask, -0.2f, 0f) > 230)
        assertTrue(maskAt(mask, 0.2f, 0f) > 230)
        assertEquals(0, maskAt(mask, 0f, 0f))

        val seat = ContactShadowHeightMap(0.8f, 0.8f, FloatArray(n * n) { 0.15f })
        val small = maskAt(seat.mask(0.5f)!!, 0f, 0f)
        val large = maskAt(seat.mask(2f)!!, 0f, 0f)
        assertTrue(small > 200)
        assertTrue(large in 30..70)
    }

    @Test fun backgroundAndFailedReadbackKeepFallback() {
        val data = ByteBuffer.allocate(n * n * 4)
        assertNull(ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f))
        for (i in 0 until n * n) {
            data.put(i * 4 + 2, 64.toByte())
            data.put(i * 4 + 3, 255.toByte())
        }
        assertNull(ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f))
        // Encode one asymmetric foot, with a second surface higher above the floor.
        fun set(x: Int, z: Int, h: Float) {
            val depth = ((1.01f - h) / 1.02f * 65535).roundToInt()
            val offset = (z * n + x) * 4
            data.put(offset, (depth / 256).toByte())
            data.put(offset + 1, (depth % 256).toByte())
        }
        for (x in 10..14) for (z in 20..24) set(x, z, 0f)
        set(45, 50, 0.25f)
        val map = ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f)!!
        assertEquals(0f, map.heights[22 * n + 12], 0.001f)
        assertEquals(0.25f, map.heights[50 * n + 45], 0.001f)
        assertTrue(map.heights[0].isInfinite())
        assertNull(map.mask(Float.NaN))
    }
}
