package io.github.sceneview.demo

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.lookAt
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The idle orbit gets the camera back **on the pose it shows** (#3642, #3640).
 *
 * [HeroOrbitCameraManipulator] used to drop its user-control manipulator once the user had been
 * idle for three seconds, which put the camera back on the authored pose within one frame — on
 * every demo sharing it. These tests drive the manipulator with a hand-cranked clock and a
 * stand-in for the stock user-control manipulator (the real one owns a native Filament object),
 * and compare the frame before each hand-over with the frame after it.
 */
class HeroOrbitResumeTest {

    /** What the user drives: an eye looking at a pivot, moved by the test as a drag would. */
    private class FakeUserControl(var eye: Position, var pivot: Position) :
        CameraGestureDetector.CameraManipulator {
        val calls = mutableListOf<String>()

        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = lookAt(eye, pivot, Float3(0f, 1f, 0f))
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            calls += "grabBegin"
        }

        override fun grabUpdate(x: Int, y: Int) = Unit
        override fun grabEnd() {
            calls += "grabEnd"
        }

        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) = Unit
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
        override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
            calls += "doubleTapZoom($x,$y,$zoomIn)"
        }
    }

    // Never 0: inside the manipulator a zero timestamp means "no gesture has ended yet".
    private var now = 1_000_000_000L
    private var yaw = AUTHORED_YAW
    private var userControl: FakeUserControl? = null

    private fun manipulator() = HeroOrbitCameraManipulator(
        yawProvider = { yaw },
        radius = RADIUS,
        yHeight = Y_HEIGHT,
        target = ORIGIN,
        nanoTime = { now },
        userControlFactory = { eye, pivot -> FakeUserControl(eye, pivot).also { userControl = it } },
    )

    /** One frame, [millis] later. */
    private fun HeroOrbitCameraManipulator.advance(millis: Long) {
        now += millis * 1_000_000L
        update(millis / 1_000f)
    }

    /** A drag that leaves the camera at [eye], looking at [pivot]. */
    private fun HeroOrbitCameraManipulator.dragTo(eye: Position, pivot: Position = ORIGIN) {
        grabBegin(500, 900, false)
        val control = checkNotNull(userControl)
        control.eye = eye
        control.pivot = pivot
        grabUpdate(560, 940)
        grabEnd()
    }

    private fun assertSamePicture(expected: Transform, actual: Transform, tolerance: Float = 1e-4f) {
        assertEquals("eye x", expected.position.x, actual.position.x, tolerance)
        assertEquals("eye y", expected.position.y, actual.position.y, tolerance)
        assertEquals("eye z", expected.position.z, actual.position.z, tolerance)
        // The camera looks down its own -Z: same Z column, same view direction.
        assertEquals("view x", expected.z.x, actual.z.x, tolerance)
        assertEquals("view y", expected.z.y, actual.z.y, tolerance)
        assertEquals("view z", expected.z.z, actual.z.z, tolerance)
    }

    // ── Taking the camera ────────────────────────────────────────────────────────────────────────

    @Test
    fun `the first drag starts from the pose the idle orbit shows`() {
        val manipulator = manipulator()
        val idle = manipulator.getTransform()

        manipulator.grabBegin(500, 900, false)

        assertTrue(manipulator.isPaused())
        assertSamePicture(idle, manipulator.getTransform())
    }

    @Test
    fun `a tap on the idle orbit does not take the camera`() {
        val manipulator = manipulator()

        // All the detector sends for a tap is the closing grabEnd.
        manipulator.grabEnd()
        manipulator.advance(16)

        assertFalse(manipulator.isPaused())
        assertNull(userControl)
    }

    // ── Giving it back ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the frame after the idle resume shows the frame before it`() {
        val manipulator = manipulator()
        manipulator.dragTo(USER_EYE)
        manipulator.advance(RESUME_AFTER_MILLIS - 10)
        assertTrue("still the user's camera just before the deadline", manipulator.isPaused())
        val before = manipulator.getTransform()

        manipulator.advance(20)

        assertFalse("the idle orbit has the camera back", manipulator.isPaused())
        assertSamePicture(before, manipulator.getTransform())
    }

    @Test
    fun `the turntable carries on from the user's azimuth, at the user's distance and height`() {
        val manipulator = manipulator()
        manipulator.dragTo(USER_EYE)
        manipulator.advance(RESUME_AFTER_MILLIS + 10)

        // A quarter turn later, a minute on.
        yaw += 90f
        manipulator.advance(60_000)

        // Yaw swings around +Y from +Z: a quarter turn takes (x, y, z) to (z, y, -x).
        val eye = manipulator.getTransform().position
        assertEquals(USER_EYE.z, eye.x, 1e-4f)
        assertEquals(USER_EYE.y, eye.y, 1e-4f)
        assertEquals(-USER_EYE.x, eye.z, 1e-4f)
    }

    @Test
    fun `a panned camera is handed back without moving either`() {
        val manipulator = manipulator()
        manipulator.dragTo(eye = Position(-0.7f, 1.6f, 0.9f), pivot = Position(0.5f, 0.2f, 0f))
        manipulator.advance(RESUME_AFTER_MILLIS - 10)
        val before = manipulator.getTransform()

        manipulator.advance(20)

        assertFalse(manipulator.isPaused())
        assertSamePicture(before, manipulator.getTransform())
    }

    // ── Double-tap to zoom (#3641) ───────────────────────────────────────────────────────────────

    @Test
    fun `a double-tap zooms through the user-control manipulator, from the pose on screen`() {
        val manipulator = manipulator()
        val idle = manipulator.getTransform()

        manipulator.doubleTapZoom(540, 1_200, true)

        assertEquals(listOf("doubleTapZoom(540,1200,true)"), checkNotNull(userControl).calls)
        assertSamePicture(idle, manipulator.getTransform())
    }

    @Test
    fun `the idle orbit resumes after a double-tap like after any other gesture`() {
        val manipulator = manipulator()
        manipulator.doubleTapZoom(540, 1_200, true)
        // The second tap's finger lifting.
        manipulator.grabEnd()

        manipulator.advance(RESUME_AFTER_MILLIS + 10)

        assertFalse(manipulator.isPaused())
    }

    // ── Keeping the render loop alive across the countdown (#3108) ───────────────────────────────

    @Test
    fun `the countdown keeps the frame loop awake until the hand-back`() {
        val manipulator = manipulator()
        assertFalse("nothing pending before the first gesture", manipulator.isFrameActive)

        manipulator.dragTo(USER_EYE)

        // Under OnDemand the loop parks half a second after the camera stops moving — a sixth of
        // the way to the deadline. `isFrameActive` is the only thing holding it open.
        assertTrue("the countdown has to hold the loop open", manipulator.isFrameActive)
        manipulator.advance(RESUME_AFTER_MILLIS / 2)
        assertTrue("still waiting, half-way through", manipulator.isFrameActive)

        manipulator.advance(RESUME_AFTER_MILLIS / 2 + 10)

        assertFalse("the hand-back happened", manipulator.isPaused())
        assertFalse("and nothing is pending any more, so the scene may park", manipulator.isFrameActive)
    }

    private companion object {
        const val RADIUS = 2f
        const val Y_HEIGHT = 0.5f
        const val AUTHORED_YAW = 30f
        const val RESUME_AFTER_MILLIS = 3_000L
        val ORIGIN = Position(0f, 0f, 0f)

        /** Round the other side, higher, and a touch further out than the authored pose. */
        val USER_EYE = Position(-1.2f, 1.4f, 0.9f)
    }
}
