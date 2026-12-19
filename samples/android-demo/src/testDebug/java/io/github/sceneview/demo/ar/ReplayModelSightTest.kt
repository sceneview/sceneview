package io.github.sceneview.demo.ar

import io.github.sceneview.ar.replay.ScreenRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayModelSightTest {
    private val width = 100
    private val height = 200
    private val bounds = ScreenRect(0.4f, 0.4f, 0.6f, 0.6f)
    private val floor = IntArray(width * height) { 0xFFB08060.toInt() }

    /** The floor, with a model in the middle of [bounds] when [color] is given. */
    private fun picture(color: Int) = floor.copyOf().also {
        for (y in 90 until 110) for (x in 45 until 55) it[y * width + x] = color
    }

    private fun sight(realMeters: Float? = null, rect: ScreenRect? = bounds, person: Float = 0f) = ReplayModelSight(
        rect, nearMeters = 2.2f, farMeters = 2.5f,
        realMeters = realMeters?.let { d -> FloatArray(64) { d } } ?: FloatArray(0),
        personFraction = person,
    )

    private fun grade(sight: ReplayModelSight, with: IntArray, occludes: Boolean = true) =
        ReplayModelDrawn.grade(sight, occludes, with, floor, width, height)

    @Test
    fun aModelOnScreenPasses() {
        val drawn = grade(sight(realMeters = 2.6f), picture(0xFF707070.toInt()))
        assertTrue(drawn.graded)
        assertFalse(drawn.measured, drawn.failed)
        // Drawn is drawn, whatever the depth says.
        assertFalse(grade(sight(realMeters = 1f), picture(0xFF707070.toInt())).failed)
    }

    @Test
    fun aMissingModelFailsWhenNothingHidesIt() {
        assertTrue(grade(sight(realMeters = 2.6f), floor).failed)
        assertTrue("no depth hides nothing", grade(sight(realMeters = 0f), floor).failed)
        assertTrue(grade(sight(), floor).failed)
    }

    @Test
    fun aBlackModelFails() {
        assertTrue(grade(sight(), picture(0xFF000000.toInt())).failed)
    }

    @Test
    fun aModelTheDepthPutsBehindTheRoomIsNotGradedInAnOcclusionDemoOnly() {
        val hidden = grade(sight(realMeters = 1.1f), floor)
        assertFalse(hidden.graded)
        assertFalse(hidden.failed)
        assertTrue(hidden.measured, "1.10 m" in hidden.measured && "2.20 m" in hidden.measured)
        assertTrue(grade(sight(realMeters = 1.1f), floor, occludes = false).failed)
        assertFalse(grade(sight(realMeters = 2.6f, person = 0.1f), floor).graded)
    }

    @Test
    fun aModelOffScreenOrUnderTheBarsIsNotGraded() {
        assertFalse(grade(sight(rect = null), floor).graded)
        assertNull(ReplayModelSight.clearOfBars(ScreenRect(0.4f, 0.1f, 0.6f, 0.25f)))
        assertEquals(bounds, ReplayModelSight.clearOfBars(bounds))
    }

    @Test
    fun theOccluderKeepsTheShaderTolerance() {
        // camera_stream_depth.mat: 6 cm at 1 m, 11 cm at 2 m, 27 cm at 4 m, nothing beyond 8 m.
        assertEquals(1.06f, ReplayModelSight.occluderMeters(1f), 1e-3f)
        assertEquals(2.11f, ReplayModelSight.occluderMeters(2f), 1e-3f)
        assertEquals(4.27f, ReplayModelSight.occluderMeters(4f), 1e-3f)
        assertEquals(Float.MAX_VALUE, ReplayModelSight.occluderMeters(8f), 0f)
    }
}
