package io.github.sceneview.gesture

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.math.atan2

@RunWith(RobolectricTestRunner::class)
class RotateGestureDetectorTest {
    private val turns = mutableListOf<Float>()
    private val detector = RotateGestureDetector(
        RuntimeEnvironment.getApplication(), object : RotateGestureDetector.SimpleOnRotateListener {
            override fun onRotate(detector: RotateGestureDetector, e: MotionEvent): Boolean {
                turns += detector.currentAngle - detector.lastAngle
                return true
            }
        }
    )

    private fun move(x: Float, y: Float, action: Int = MotionEvent.ACTION_MOVE) {
        val pointers = Array(2) { MotionEvent.PointerProperties().apply { id = it } }
        val coords = arrayOf(MotionEvent.PointerCoords(), MotionEvent.PointerCoords().also {
            it.x = x
            it.y = y
        })
        val event = MotionEvent.obtain(
            0, 1, action, 2, pointers, coords.onEach { it.pressure = 1f }, 0, 0, 1f, 1f, 0, 0, 0, 0
        )
        detector.onTouchEvent(event)
        event.recycle()
    }

    @Test
    fun `a single move turns from the angle where the second finger landed`() {
        move(100f, 100f, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
        move(0f, 141f)
        assertEquals(Math.PI.toFloat() / 4f, turns.single(), 0.001f)
    }

    @Test
    fun `previous measurements use both previous coordinates`() {
        move(3f, 4f)
        move(8f, 1f)
        assertEquals(5f, detector.previousSpan, 0.001f)
        assertEquals(atan2(4f, 3f), detector.previousAngle, 0.001f)
    }

    @Test
    fun `crossing the half turn reports a small signed rotation`() {
        move(-100f, 1f)
        move(-100f, -1f)
        assertEquals(1.146f, detector.rotation, 0.01f)
    }
}
