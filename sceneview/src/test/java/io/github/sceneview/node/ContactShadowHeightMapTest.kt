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
            if (x in 12..20 || x in 108..116) {
                if (z in 12..20 || z in 108..116) 0f else 0.45f
            } else 0.45f
        }
        val mask = ContactShadowHeightMap(0.8f, 0.8f, heights).mask(1f)!!
        for (x in listOf(-0.3f, 0.3f)) for (z in listOf(-0.3f, 0.3f)) {
            assertTrue(maskAt(mask, x, z) > 230)
        }
        assertTrue(maskAt(mask, 0f, 0f) in 15..70)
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
            if ((x in 12..36 || x in 91..115) && z in 16..111) 0f else Float.POSITIVE_INFINITY
        }
        val mask = ContactShadowHeightMap(0.65f, 0.3f, heights).mask(1f)!!
        assertTrue(maskAt(mask, -0.2f, 0f) > 230)
        assertTrue(maskAt(mask, 0.2f, 0f) > 230)
        assertEquals(0, maskAt(mask, 0f, 0f))

        val seat = ContactShadowHeightMap(0.8f, 0.8f, FloatArray(n * n) { 0.15f })
        val small = maskAt(seat.mask(0.5f)!!, 0f, 0f)
        val large = maskAt(seat.mask(2f)!!, 0f, 0f)
        assertTrue(small > 200)
        assertTrue(large in 15..70)
    }

    @Test fun elevatedSurfacesFadeToZeroAndPinchUsesBuckets() {
        val map = ContactShadowHeightMap(1f, 1f, FloatArray(n * n) { 1f })
        assertEquals(0, maskAt(map.mask(1f)!!, 0f, 0f))
        assertEquals(0, maskAt(map.mask(3f)!!, 0f, 0f))
        assertEquals(ContactShadowHeightMap.quantizedScale(1f), ContactShadowHeightMap.quantizedScale(1.01f))
        assertNotEquals(ContactShadowHeightMap.quantizedScale(1f), ContactShadowHeightMap.quantizedScale(1.1f))
        val first = map.mask(1f)!!.pixels
        assertSame(first, map.mask(2f)!!.pixels)
    }

    @Test fun backgroundAndFailedReadbackKeepFallback() {
        val capture = ContactShadowHeightMap.CAPTURE_SIZE
        val data = ByteBuffer.allocate(capture * capture * 4)
        assertNull(ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f))
        for (i in 0 until capture * capture) {
            data.put(i * 4 + 2, 64.toByte())
            data.put(i * 4 + 3, 255.toByte())
        }
        assertNull(ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f))
        // Encode one asymmetric foot, with a second surface higher above the floor.
        fun set(x: Int, z: Int, h: Float) {
            val depth = ((1.01f - h) / 1.02f * 65535).roundToInt()
            val offset = (z * capture + x) * 4
            data.put(offset, (depth / 256).toByte())
            data.put(offset + 1, (depth % 256).toByte())
        }
        set(30, 60, 0f)
        assertNull(ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f))
        // The worst-angle 12 mm feet in a 1.6 m table can cover only four raw samples each.
        for (x in listOf(30, 330)) for (z in listOf(60, 300)) {
            for (dx in 0..1) for (dz in 0..1) set(x + dx, z + dz, 0f)
        }
        assertNotNull(ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f))
        for (x in 30..44) for (z in 60..74) set(x, z, 0f)
        set(31, 61, 0.25f)
        set(135, 150, 0.25f)
        val map = ContactShadowHeightMap.decode(data, 1f, 1f, -0.01f, 1.01f)!!
        assertEquals(0f, map.heights[20 * n + 10], 0.001f)
        assertEquals(0.25f, map.heights[50 * n + 45], 0.001f)
        assertTrue(map.heights[0].isInfinite())
        assertNull(map.mask(Float.NaN))
    }
}
