package io.github.sceneview.gesture

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.ViewportCoordinates
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class NodeEditingOverlayRingTest {
    @Test
    fun `orthographic circle keeps its width and height through a half turn`() {
        val pitch = Math.toRadians(65.0)
        for (yaw in 0..180 step 15) {
            val (radiusX, radiusY) = radii(yaw, pitch, perspective = false)

            assertEquals("width at yaw $yaw", SCREEN_SCALE, radiusX, SCREEN_SCALE * 0.05f)
            val expectedY = SCREEN_SCALE * sin(pitch).toFloat()
            assertEquals("height at yaw $yaw", expectedY, radiusY, expectedY * 0.05f)
        }
    }

    @Test
    fun `Hero camera ring never falls below half its rest width`() {
        val pitch = Math.toRadians(25.0)
        val restWidth = radii(-22, pitch, perspective = true).first * 2f
        for (yaw in 0..180 step 15) {
            val width = radii(yaw, pitch, perspective = true).first * 2f

            assertTrue("width $width at yaw $yaw, rest $restWidth", width >= restWidth * 0.5f)
        }
    }

    @Test
    fun `a tilted plane seen edge-on stays a diagonal even in a clipped viewport`() {
        val ring = checkNotNull(projectRing(
            Float4(0f, 0f, 0f, 1f),
            Float4(0.6f, 0.6f, 0f, 0f),
            Float4(0.8f, 0.8f, 0f, 0f),
            ViewportCoordinates(600, 800, 100, 200, 200, 200),
        )?.inCanvas(Size(300f, 400f)))
        val end = ring.point(0.6f, 0.8f)
        assertEquals(150f, end.x, 0.001f)
        assertEquals(200f, end.y, 0.001f)
        val collapsed = ring.point(-0.8f, 0.6f)
        assertEquals(ring.center.x, collapsed.x, 0.001f)
        assertEquals(ring.center.y, collapsed.y, 0.001f)
    }

    @Test
    fun `perspective keeps the near edge larger than the far edge and the badge below both`() {
        val ring = checkNotNull(projectRing(
            Float4(0.2f, 0f, 0f, 1f),
            Float4(0.3f, 0f, 0f, 0f),
            Float4(0f, -0.3f, 0f, -0.5f),
            viewport,
        )?.inCanvas(canvas))
        assertEquals(140f, ring.point(0f, 1f).x, 0.001f)
        assertEquals(160f, ring.point(0f, 1f).y, 0.001f)
        assertEquals(80f, ring.point(0f, -1f).y, 0.001f)
        assertEquals(160f, ring.bottom, 0.001f)
    }

    @Test
    fun `the arrow follows the projected tangent in both directions`() {
        val ring = checkNotNull(projectRing(
            Float4(0f, 0f, 0f, 1f),
            Float4(0.5f, 0f, 0f, 0.5f),
            Float4(0f, -0.5f, 0f, 0f),
            viewport,
        )?.inCanvas(canvas))
        val positive = checkNotNull(ring.sweepDirection(45f))
        assertTrue(positive.x < 0f)
        assertEquals(0.5f, positive.y / positive.x, 0.001f)
        assertEquals(-positive, ring.sweepDirection(-45f))
    }

    @Test
    fun `an eye plane crossing between two visible diameters hides the ring`() {
        assertNull(projectRing(
            Float4(0f, 0f, 0f, 1f),
            Float4(1f, 0f, 0f, 0.8f),
            Float4(0f, 1f, 0f, 0.8f),
            viewport,
        ))
    }

    @Test
    fun `the sweep and track both contrast with white and black and keep an edge over a matching color`() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance() + 0.05f
            val y = b.luminance() + 0.05f
            return maxOf(x, y) / minOf(x, y)
        }
        val accent = NodeEditingOverlayColors().accent
        for (background in listOf(Color.White, Color.Black)) {
            val edge = accent.ringEdge().compositeOver(background)
            val track = accent.copy(alpha = TRACK_ALPHA).compositeOver(edge)
            assertTrue(contrast(accent, background) >= 3f)
            assertTrue(contrast(track, background) >= 3f)
        }
        for (tint in listOf(accent, Color.White, Color.Black)) {
            assertTrue(contrast(tint, tint.ringEdge().compositeOver(tint)) >= 3f)
        }
        assertEquals(0f, accent.copy(alpha = 0f).ringEdge().alpha, 0f)
    }

    private fun radii(yaw: Int, pitch: Double, perspective: Boolean): Pair<Float, Float> {
        val a = Math.toRadians(32.0 - yaw)
        fun axis(horizontal: Double, depth: Double) = Float4(
            horizontal.toFloat(), (-sin(pitch) * depth).toFloat(), 0f,
            if (perspective) (-cos(pitch) * depth / 4).toFloat() else 0f,
        )
        val ring = checkNotNull(projectRing(
            Float4(0f, 0f, 0f, 1f), axis(cos(a), sin(a)), axis(-sin(a), cos(a)), viewport,
        )?.inCanvas(canvas))
        val points = (0 until 360 step 3).map {
            val angle = Math.toRadians(it.toDouble())
            ring.point(cos(angle).toFloat(), sin(angle).toFloat())
        }
        return (points.maxOf { it.x } - points.minOf { it.x }) / 2f to
            (points.maxOf { it.y } - points.minOf { it.y }) / 2f
    }

    private companion object {
        const val SCREEN_SCALE = 100f
        val canvas = Size(2 * SCREEN_SCALE, 2 * SCREEN_SCALE)
        val viewport = ViewportCoordinates(200, 200, 0, 0, 200, 200)
    }
}
