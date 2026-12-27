package io.github.sceneview.gesture

import android.view.MotionEvent
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The camera goes as far as the fingers, however few events they come in: a busy screen gets a
 * whole swipe in one or two moves. What it takes to tell a gesture from a tap is all that is lost.
 */
@RunWith(RobolectricTestRunner::class)
class CameraGestureStartTest {

    private val gestures = mutableListOf<String>()
    private var from = 0
    private var to = 0
    private var zoom = 1f

    private val detector = CameraGestureDetector({ 2_000 }, object : CameraGestureDetector.CameraManipulator {
        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            gestures += if (strafe) "pan" else "orbit"
            from = x
        }
        override fun grabUpdate(x: Int, y: Int) { to = x }
        override fun grabEnd() = Unit
        override fun scrollBegin(x: Int, y: Int, separation: Float) { gestures += "pinch" }
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
            zoom *= currSeparation / prevSeparation
        }
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
    }).apply { orbitTouchSlop = 20f }

    /** The fingers where [xs] puts them at the start and after each of [moves] equal parts of [millis]. */
    private fun play(moves: Int, millis: Long = 160L, xs: (Long) -> List<Float>) {
        gestures.clear()
        zoom = 1f
        fun send(action: Int, time: Long, points: List<Float>) {
            val event = MotionEvent.obtain(
                1_000L, 1_000L + time, action, points.size,
                Array(points.size) { MotionEvent.PointerProperties().apply { id = it } },
                Array(points.size) {
                    MotionEvent.PointerCoords().apply { x = points[it]; y = 500f; pressure = 1f }
                },
                0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            detector.onTouchEvent(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, 0L, xs(0L).take(1))
        if (xs(0L).size == 2) {
            send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 0L, xs(0L))
        }
        for (move in 1..moves) (millis * move / moves).let { send(MotionEvent.ACTION_MOVE, it, xs(it)) }
        send(MotionEvent.ACTION_CANCEL, millis, xs(millis))
    }

    @Test
    fun `a swipe turns the camera as far in one move as in twenty`() {
        for (moves in listOf(1, 2, 3, 5, 20)) {
            play(moves) { time -> listOf(500f + 2.5f * time) }

            assertEquals("$moves moves", listOf("orbit"), gestures)
            assertEquals("$moves moves: 400 px, less the 20 px of a tap", 380, to - from)
        }
    }

    @Test
    fun `two fingers pan or pinch as far in one move as in twenty`() {
        for (moves in listOf(1, 2, 3, 5, 20)) {
            play(moves) { time -> listOf(300f + 1.25f * time, 600f + 1.25f * time) }
            assertEquals("$moves moves", listOf("pan"), gestures)
            assertEquals("$moves moves: 200 px, less the 10 px of a tap", 190, to - from)

            play(moves) { time -> listOf(300f, 600f + 1.875f * time) }
            assertEquals("$moves moves", listOf("pinch"), gestures)
            assertEquals("$moves moves: from 300 px to 600 px", 2f, zoom, 0.001f)
        }
    }

    @Test
    fun `a pinch around a finger that stays still or drifts is a pinch`() {
        for (drift in listOf(-0.4f, 0f, 0.4f)) for (moves in listOf(5, 20)) {
            play(moves) { time -> listOf(300f + drift * time, 600f + 1.5f * time) }
            assertEquals("the first finger at $drift px/ms, $moves moves", listOf("pinch"), gestures)
        }
    }

    @Test
    fun `a second finger that sets off late does not make a pinch of a pan`() {
        // At 1.5 px/ms. The late finger catches up with the first, or stays behind it.
        for (catchUp in listOf(3f, 1.5f)) for (late in listOf(4L, 8L, 12L)) for (moves in listOf(5, 10, 20)) {
            play(moves) { time ->
                val first = 1.5f * time
                listOf(400f + first, 700f + (catchUp * (time - late)).coerceIn(0f, first))
            }
            assertEquals("$late ms late, at $catchUp px/ms, $moves moves", listOf("pan"), gestures)
        }
    }
}
