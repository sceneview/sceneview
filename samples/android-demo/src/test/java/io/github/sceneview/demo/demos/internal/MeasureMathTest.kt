package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests for [MeasureMath][measureDistanceMeters] — the arithmetic behind the
 * `ar-measure` demo's on-screen numbers.
 *
 * A wrong distance formula produces a plausible-looking centimetre figure that no
 * screenshot, emulator run or device QA pass would flag: the label renders, the app does
 * not crash, and the number is simply false. These tests are the only place that failure
 * mode is caught, so they pin the value, not merely the shape.
 */
class MeasureMathTest {

    private fun p(x: Float, y: Float, z: Float) = Position(x = x, y = y, z = z)

    // ── measureDistanceMeters ───────────────────────────────────────────────

    @Test
    fun `distance is euclidean across all three axes`() {
        // 3-4-5 in the XZ plane, lifted 12 on Y: sqrt(25 + 144) = 13.
        assertEquals(13f, measureDistanceMeters(p(0f, 0f, 0f), p(3f, 12f, 4f)), 1e-4f)
    }

    @Test
    fun `distance is symmetric and zero for a degenerate segment`() {
        val a = p(0.3f, -1.2f, 2f)
        val b = p(-0.7f, 0.5f, 1f)
        assertEquals(measureDistanceMeters(a, b), measureDistanceMeters(b, a), 1e-6f)
        assertEquals(0f, measureDistanceMeters(a, a), 0f)
    }

    @Test
    fun `distance ignores sign of the offset`() {
        // A point behind the origin must read the same as one in front of it — a bug that
        // dropped the sign would still render a positive-looking centimetre label.
        assertEquals(2f, measureDistanceMeters(p(0f, 0f, 0f), p(0f, 0f, -2f)), 1e-6f)
    }

    // ── measureMidpoint ─────────────────────────────────────────────────────

    @Test
    fun `midpoint is the average of both ends`() {
        val mid = measureMidpoint(p(0f, 0f, 0f), p(1f, 3f, -5f))
        assertEquals(0.5f, mid.x, 1e-6f)
        assertEquals(1.5f, mid.y, 1e-6f)
        assertEquals(-2.5f, mid.z, 1e-6f)
    }

    // ── measurePointsMoved ──────────────────────────────────────────────────

    @Test
    fun `a resized point list always counts as moved`() {
        assertTrue(measurePointsMoved(emptyList(), listOf(p(0f, 0f, 0f))))
        assertTrue(measurePointsMoved(listOf(p(0f, 0f, 0f)), emptyList()))
    }

    @Test
    fun `sub-millimetre anchor jitter does not count as movement`() {
        val before = listOf(p(0f, 0f, 0f), p(1f, 0f, 0f))
        val after = listOf(p(0.0002f, 0f, 0f), p(1f, 0.0003f, 0f))
        assertFalse(measurePointsMoved(before, after))
    }

    @Test
    fun `a real anchor correction counts as movement`() {
        val before = listOf(p(0f, 0f, 0f), p(1f, 0f, 0f))
        val after = listOf(p(0f, 0f, 0f), p(1.01f, 0f, 0f))
        assertTrue(measurePointsMoved(before, after))
    }
}
