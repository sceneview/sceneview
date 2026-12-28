package io.github.sceneview.gesture

import android.view.MotionEvent
import com.google.android.filament.utils.Manipulator
import io.github.sceneview.SleepingSceneWakesTest
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.exp
import kotlin.math.pow

/**
 * What a pinch leaves behind once the fingers lift, on the default manipulator with its default
 * inertia: only the speed the fingers really had. Real `MotionEvent`s through
 * [CameraGestureDetector], over a Filament without JNI whose camera starts [HOME] away.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [SleepingSceneWakesTest.OrbitHome::class],
)
class PinchReleaseTest {

    private val manipulator = CameraGestureDetector.DefaultCameraManipulator(
        Manipulator::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
    ).apply { setViewport(1080, 1920) }

    /**
     * The manipulator's clock. Every reading comes 2 µs after the one before, as two calls in
     * the same touch event do on a phone.
     */
    private var nanos = 0L

    init {
        manipulator.nanoTime = { nanos += 2_000L; nanos }
    }

    private val distance: Float
        get() = manipulator.javaClass.getDeclaredField("orbitDistance")
            .apply { isAccessible = true }.getFloat(manipulator)

    /** Sends [action] at [timeMs], the pointers of [xs] side by side at the same height. */
    private fun CameraGestureDetector.send(action: Int, timeMs: Long, vararg xs: Float, index: Int = 0) {
        nanos = timeMs * 1_000_000L
        val properties = Array(xs.size) { MotionEvent.PointerProperties().apply { id = it } }
        val coords = Array(xs.size) {
            MotionEvent.PointerCoords().apply { x = xs[it]; y = 900f; pressure = 1f }
        }
        val event = MotionEvent.obtain(
            0L, timeMs, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            xs.size, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0,
        )
        onTouchEvent(event)
        event.recycle()
    }

    /** One second of frames after the release. */
    private fun coast() = repeat(60) { manipulator.update(1f / 60f) }

    @Test
    fun `two fingers that barely spread and lift at once leave no glide`() {
        val detector = CameraGestureDetector({ 1920 }, manipulator)
        // Down, 16 px wider in 24 ms (recognized then), up 8 ms later.
        detector.send(MotionEvent.ACTION_DOWN, 0L, 400f)
        detector.send(MotionEvent.ACTION_POINTER_DOWN, 5L, 400f, 700f, index = 1)
        detector.send(MotionEvent.ACTION_MOVE, 13L, 398f, 702f)
        detector.send(MotionEvent.ACTION_MOVE, 21L, 396f, 704f)
        detector.send(MotionEvent.ACTION_MOVE, 29L, 392f, 708f)
        detector.send(MotionEvent.ACTION_POINTER_UP, 35L, 392f, 708f, index = 1)
        detector.send(MotionEvent.ACTION_UP, 37L, 392f)

        val released = distance
        assertEquals("the pinch itself follows the fingers", HOME * 300f / 316f, released, 1e-3f)
        coast()
        assertEquals("nothing glides after 16 px in 24 ms", released, distance, 1e-4f)
        assertTrue(!manipulator.isCoasting)
    }

    @Test
    fun `a pinch released in motion still glides on`() {
        val detector = CameraGestureDetector({ 1920 }, manipulator)
        detector.send(MotionEvent.ACTION_DOWN, 0L, 400f)
        detector.send(MotionEvent.ACTION_POINTER_DOWN, 5L, 400f, 700f, index = 1)
        // 300 px to 540 px apart in 200 ms, lifted without stopping.
        for (step in 1..12) {
            detector.send(MotionEvent.ACTION_MOVE, 5L + step * 16L, 400f - step * 10f, 700f + step * 10f)
        }
        detector.send(MotionEvent.ACTION_POINTER_UP, 200L, 280f, 820f, index = 1)
        detector.send(MotionEvent.ACTION_UP, 202L, 280f)

        val released = distance
        assertEquals(HOME * 300f / 540f, released, 1e-3f)
        coast()
        assertTrue("the release speed carries on: $released then $distance", distance < released * 0.9f)
    }

    /** 160 px in 80 ms, delivered in [moves] events, then lifted. */
    private fun swipe(moves: Int) {
        val detector = CameraGestureDetector({ 1920 }, manipulator).apply { orbitTouchSlop = 21f }
        detector.send(MotionEvent.ACTION_DOWN, 0L, 100f)
        for (move in 1..moves) detector.send(MotionEvent.ACTION_MOVE, 80L * move / moves, 100f + 160f * move / moves)
        detector.send(MotionEvent.ACTION_UP, 82L, 260f)
    }

    @Test
    fun `a short swipe glides on, in two moves as in ten`() {
        for (moves in listOf(2, 3, 5, 10)) {
            swipe(moves)
            assertTrue("$moves moves", manipulator.isCoasting)
        }
    }

    @Test
    fun `the way to the first position of a drag is not a speed`() {
        swipe(moves = 1)

        assertTrue("one position does not say how fast the finger was", !manipulator.isCoasting)
    }

    @Test
    fun `a pinch released in motion does not glide under the finger left`() {
        val detector = CameraGestureDetector({ 1920 }, manipulator)
        detector.send(MotionEvent.ACTION_DOWN, 0L, 400f)
        detector.send(MotionEvent.ACTION_POINTER_DOWN, 5L, 400f, 700f, index = 1)
        for (step in 1..12) {
            detector.send(MotionEvent.ACTION_MOVE, 5L + step * 16L, 400f - step * 10f, 700f + step * 10f)
        }
        detector.send(MotionEvent.ACTION_POINTER_UP, 200L, 280f, 820f, index = 1)

        val released = distance
        coast()
        assertEquals("one finger still holds the camera", released, distance, 1e-4f)

        detector.send(MotionEvent.ACTION_UP, 1200L, 280f)
        coast()
        assertEquals("it rested before it lifted", released, distance, 1e-4f)
    }

    @Test
    fun `a zoom button written in pixels keeps the step it had`() {
        // The "Zoom in" button of the 4.83 migration notes: no ratio in a separation of 0.
        manipulator.scrollUpdate(0, 0, prevSeparation = 0f, currSeparation = 100f)

        assertEquals(HOME * exp(-(100f.pow(0.7f)) / 60f), distance, 1e-3f)
    }

    @Test
    fun `a third finger does not lend its distance to the pinch`() {
        val scrolls = mutableListOf<Pair<Float, Float>>()
        val detector = CameraGestureDetector({ 1920 }, object : CameraGestureDetector.CameraManipulator {
            override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
                scrolls += prevSeparation to currSeparation
            }

            override fun setViewport(width: Int, height: Int) = Unit
            override fun getTransform(): Transform = Transform()
            override fun grabBegin(x: Int, y: Int, strafe: Boolean) = Unit
            override fun grabUpdate(x: Int, y: Int) = Unit
            override fun grabEnd() = Unit
            override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
            override fun scrollEnd() = Unit
            override fun update(deltaTime: Float) = Unit
        })
        // Two fingers 200 px apart that hardly move, a third lands far away, the first lifts:
        // the two left are 600 px apart and hardly move either.
        detector.send(MotionEvent.ACTION_DOWN, 0L, 100f)
        detector.send(MotionEvent.ACTION_POINTER_DOWN, 10L, 100f, 300f, index = 1)
        detector.send(MotionEvent.ACTION_MOVE, 26L, 100f, 302f)
        detector.send(MotionEvent.ACTION_MOVE, 42L, 100f, 304f)
        detector.send(MotionEvent.ACTION_POINTER_DOWN, 58L, 100f, 304f, 904f, index = 2)
        detector.send(MotionEvent.ACTION_POINTER_UP, 74L, 100f, 304f, 904f, index = 0)
        detector.send(MotionEvent.ACTION_MOVE, 90L, 304f, 906f)
        detector.send(MotionEvent.ACTION_MOVE, 106L, 304f, 907f)
        detector.send(MotionEvent.ACTION_MOVE, 122L, 304f, 908f)

        assertEquals("4 px of drift is no pinch", emptyList<Pair<Float, Float>>(), scrolls)
    }

    private companion object {
        /** [SleepingSceneWakesTest.OrbitHome]: three metres from the origin. */
        const val HOME = 3f
    }
}
