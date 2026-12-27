package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

/** The pixels a cloud will blend, known before the first frame ([SplatViewpoint]). */
class SplatViewpointTest {

    private val identity = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    /** A 90° camera on a 1000 x 1000 viewport: at a distance of 1, one unit is 500 pixels. */
    private fun camera(viewFromModel: FloatArray = identity) = SplatViewpoint(viewFromModel, 1f, 1f, 1000, 1000)

    private fun splat(x: Float, y: Float, z: Float, scale: Float = 0.01f, opacity: Float = 1f) = SplatCloud(
        1, floatArrayOf(x, y, z), floatArrayOf(scale, scale, scale / 10), floatArrayOf(0f, 0f, 0f, 1f),
        FloatArray(3), floatArrayOf(opacity),
    )

    @Test
    fun `a splat takes the square of six sigmas on screen`() {
        // 0.01 is 5 pixels at a distance of 1, 2.5 at 2.
        assertEquals(900.0, camera().blendedPixels(splat(0f, 0f, -1f), null), 0.1)
        assertEquals(225.0, camera().blendedPixels(splat(0f, 0f, -2f), null), 0.1)
        val faint = 4 * 2 * ln(255 * 0.05) * 25
        assertEquals("Its quad stops where it no longer shows", faint, camera().blendedPixels(splat(0f, 0f, -1f, opacity = 0.05f), null), 0.1)
    }

    @Test
    fun `what the frame does not show costs nothing`() {
        assertEquals("behind", 0.0, camera().blendedPixels(splat(0f, 0f, 1f), null), 0.0)
        assertEquals("left of the frame", 0.0, camera().blendedPixels(splat(-1.1f, 0f, -1f), null), 0.0)
        assertTrue("half in the frame", camera().blendedPixels(splat(-1.02f, 0f, -1f), null) > 0)
        assertEquals("invisible", 0.0, camera().blendedPixels(splat(0f, 0f, -1f, opacity = 0f), null), 0.0)
        assertEquals("not shown", 0.0, camera().blendedPixels(splat(0f, 0f, -1f), BooleanArray(1)), 0.0)
        assertEquals("not a number", 0.0, camera().blendedPixels(splat(Float.NaN, 0f, -1f), null), 0.0)
    }

    @Test
    fun `a splat in the face of the camera takes the screen, not more`() {
        assertEquals(1e6, camera().blendedPixels(splat(0f, 0f, -0.01f, scale = 1f), null), 0.1)
    }

    @Test
    fun `the node's transform counts, size included`() {
        // Twice as large, then moved 2 away along the view.
        val placed = FloatArray(16) { if (it % 5 == 0) 2f else 0f }.also { it[15] = 1f; it[14] = -2f }
        assertEquals(900.0, camera(placed).blendedPixels(splat(0f, 0f, 0f), null), 0.1)
    }

    @Test
    fun `an even share keeps that share, and a larger one keeps the same splats and more`() {
        val third = SplatViewpoint.evenly(30_000, 1.0 / 3, null)
        val half = SplatViewpoint.evenly(30_000, 0.5, null)

        assertEquals(10_000.0, third.count { it }.toDouble(), 300.0)
        assertTrue(third.indices.all { !third[it] || half[it] })
        assertEquals("No run of the list is favoured", 3_333.0, (0 until 10_000).count { third[it] }.toDouble(), 200.0)
        val shown = BooleanArray(30_000) { it % 2 == 0 }
        assertTrue(SplatViewpoint.evenly(30_000, 0.5, shown).withIndex().all { !it.value || it.index % 2 == 0 })
    }
}
