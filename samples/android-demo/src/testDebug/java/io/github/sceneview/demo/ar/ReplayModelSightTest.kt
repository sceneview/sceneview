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

    private fun sight(realMeters: Float? = null, rect: ScreenRect? = bounds, person: Int = 0) = ReplayModelSight(
        model = null, rect = rect, nearMeters = 2.2f, farMeters = 2.5f,
        realMeters = realMeters?.let { d -> FloatArray(64) { d } } ?: FloatArray(0),
        person = BooleanArray(64) { it < person },
    )

    private fun grade(with: IntArray) = ReplayModelDrawn.grade(sight(), with, floor, width, height)!!

    @Test
    fun aModelOnScreenPasses() {
        val drawn = grade(picture(0xFF707070.toInt()))
        assertTrue(drawn.graded)
        assertFalse(drawn.measured, drawn.failed)
    }

    @Test
    fun aMissingOrBlackModelFails() {
        assertTrue(grade(floor).failed)
        assertTrue(grade(picture(0xFF000000.toInt())).failed)
    }

    @Test
    fun aCameraImageThatMovedProvesNothing() {
        fun planks(offset: Int) = IntArray(width * height) { i ->
            if ((i / width + offset) % 20 < 10) 0xFFB08060.toInt() else 0xFF604020.toInt()
        }
        assertNull(ReplayModelDrawn.grade(sight(), planks(0), planks(3), width, height))
        assertTrue(ReplayModelDrawn.grade(sight(), planks(0), planks(0), width, height)!!.failed)
    }

    @Test
    fun aRoomInFrontOfTheModelExcusesItInAnOcclusionDemoOnly() {
        val excuse = sight(realMeters = 1.1f).excuse(occludes = true)!!
        assertTrue(excuse, "1.10 m" in excuse && "2.20 m" in excuse)
        assertNull(sight(realMeters = 1.1f).excuse(occludes = false))
        assertNull("the room is behind the model", sight(realMeters = 2.6f).excuse(occludes = true))
        assertNull("no depth hides nothing", sight(realMeters = 0f).excuse(occludes = true))
        assertNull("no depth image", sight().excuse(occludes = true))
        assertTrue("person" in sight(realMeters = 2.6f, person = 40).excuse(occludes = true)!!)
        assertTrue("ARCore's depth" in sight(realMeters = 1.1f, person = 1).excuse(occludes = true)!!)
        assertNull("a few labels on a chair", sight(realMeters = 2.6f, person = 4).excuse(occludes = true))
    }

    @Test
    fun aModelOffScreenOrUnderTheBarsIsExcused() {
        assertTrue(sight(rect = null).excuse(occludes = false) != null)
        assertNull(ReplayModelSight.clearOfBars(ScreenRect(0.4f, 0.1f, 0.6f, 0.25f)))
        assertNull("cut by the side of the screen", ReplayModelSight.clearOfBars(ScreenRect(0f, 0.4f, 0.2f, 0.6f)))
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
