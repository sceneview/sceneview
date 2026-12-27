package io.github.sceneview.gesture

import android.view.MotionEvent
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The same pinch gives the same zoom on every phone: spreading the fingers by 1.4 brings the
 * camera 1.4 times closer, whatever the pixels of the screen and the rate of its touch events.
 *
 * The gestures are real `MotionEvent`s through [CameraGestureDetector]. The manipulator applies
 * [zoomedDistanceForPinch] with its defaults, the step the default manipulator applies too.
 */
@RunWith(RobolectricTestRunner::class)
class PinchFollowsTheFingersTest {

    /** Screens 360, 1080 and 1440 px wide: one hand, three densities. */
    private val widths = listOf(360, 1080, 1440)
    private val rates = listOf(2, 8, 20, 30, 60, 120)

    /**
     * How many times closer the camera ends after the fingers went from 35 % of [width] to
     * [spread] times that, in 600 ms, on a screen sending [rate] events a second.
     */
    private fun zoomOf(spread: Float, width: Int, rate: Int): Float {
        val manipulator = PinchedDistance()
        val detector = CameraGestureDetector({ 2 * width }, manipulator)
        val from = 0.35f * width
        val steps = rate * 600 / 1000
        var time = 1_000L

        fun send(action: Int, separation: Float, fingers: Int = 2) {
            val properties = Array(fingers) { MotionEvent.PointerProperties().apply { id = it } }
            val coords = Array(fingers) { finger ->
                MotionEvent.PointerCoords().apply {
                    x = width / 2f + (if (finger == 0) -0.5f else 0.5f) * separation
                    y = width.toFloat()
                    pressure = 1f
                }
            }
            val event = MotionEvent.obtain(
                1_000L, time, action, fingers, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            detector.onTouchEvent(event)
            event.recycle()
        }

        val secondFingerDown =
            MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val secondFingerUp =
            MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        send(MotionEvent.ACTION_DOWN, from, fingers = 1)
        send(secondFingerDown, from)
        for (step in 1..steps) {
            time = 1_000L + step * 1_000L / rate
            send(MotionEvent.ACTION_MOVE, from * (1f + (spread - 1f) * step / steps))
        }
        send(secondFingerUp, from * spread)
        send(MotionEvent.ACTION_UP, from * spread, fingers = 1)
        return HOME / manipulator.distance
    }

    @Test
    fun `spreading the fingers by 1,4 zooms by 1,4 on every screen`() {
        val zooms = widths.flatMap { width -> rates.map { rate -> zoomOf(1.4f, width, rate) } }
        zooms.forEach { assertEquals("$zooms", 1.4f, it, 0.01f) }
    }

    @Test
    fun `closing the fingers to 0,7 zooms out by as much on every screen`() {
        val zooms = widths.flatMap { width -> rates.map { rate -> zoomOf(0.7f, width, rate) } }
        zooms.forEach { assertEquals("$zooms", 0.7f, it, 0.01f) }
    }

    @Test
    @Suppress("DEPRECATION")
    fun `a speed written for the pixel gain of 4,84 is ignored, not read as a ratio`() {
        // `1f / 30f` meant "twice the default". Read as an exponent it would leave the pinch dead.
        val followed = zoomedDistanceForPinch(HOME, 100f, 140f, HOME / 100f, HOME * 100f)
        val legacy = zoomedDistanceForPinch(HOME, 100f, 140f, HOME / 100f, HOME * 100f, speed = 1f / 30f)
        val damped = zoomedDistanceForPinch(HOME, 100f, 140f, HOME / 100f, HOME * 100f, 1f / 30f, 0.5f)
        assertEquals(HOME / 1.4f, followed, 1e-4f)
        assertEquals(followed, legacy, 0f)
        assertEquals(followed, damped, 0f)
    }

    /** Keeps the distance a pinch leaves, between limits no gesture of these tests can reach. */
    private class PinchedDistance : CameraGestureDetector.CameraManipulator {
        var distance = HOME

        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
            distance =
                zoomedDistanceForPinch(distance, prevSeparation, currSeparation, HOME / 100f, HOME * 100f)
        }

        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) = Unit
        override fun grabUpdate(x: Int, y: Int) = Unit
        override fun grabEnd() = Unit
        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
    }

    private companion object {
        const val HOME = 3f
    }
}
