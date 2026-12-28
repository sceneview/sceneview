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
import org.robolectric.RuntimeEnvironment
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

    private val distance: Float
        get() = manipulator.javaClass.getDeclaredField("orbitDistance")
            .apply { isAccessible = true }.getFloat(manipulator)

    /** Sends [action] at [timeMs], the pointers of [xs] side by side at the same height. */
    private fun CameraGestureDetector.send(action: Int, timeMs: Long, vararg xs: Float, index: Int = 0) {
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

    /**
     * [xs] are the fingers, one position every [stepMs]. They reach the scene [perEvent] at a time,
     * all handled at once, as after a frame that took long, and lift [restMs] after the last one.
     * Returns the speed the camera leaves with.
     */
    private fun releaseSpeed(xs: List<FloatArray>, stepMs: Long, perEvent: Int, restMs: Long): Float {
        // What an app may put around the manipulator: it does not know the time of the touch.
        val wrapper = object : CameraGestureDetector.CameraManipulator by manipulator {}
        val camera = CameraGestureDetector({ 1920 }, wrapper).apply { orbitTouchSlop = 21f }
        val dispatch = SceneTouchDispatcher(
            GestureDetector(RuntimeEnvironment.getApplication(), null), { emptyList() }, { _, _ -> false }, { camera },
        )
        fun coords(at: FloatArray) = Array(at.size) {
            MotionEvent.PointerCoords().apply { x = at[it]; y = 900f; pressure = 1f }
        }
        fun event(timeMs: Long, action: Int, at: FloatArray) = MotionEvent.obtain(
            0L, timeMs, action, at.size, Array(at.size) { MotionEvent.PointerProperties().apply { id = it } },
            coords(at), 0, 0, 1f, 1f, 0, 0, 0, 0,
        )
        fun send(event: MotionEvent) = try { dispatch(event) } finally { event.recycle() }

        send(event(0L, MotionEvent.ACTION_DOWN, xs[0].copyOf(1)))
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        if (xs[0].size > 1) send(event(0L, MotionEvent.ACTION_POINTER_DOWN or second, xs[0]))
        xs.withIndex().drop(1).chunked(perEvent).forEach { batch ->
            val move = event(batch[0].index * stepMs, MotionEvent.ACTION_MOVE, batch[0].value)
            batch.drop(1).forEach { move.addBatch(it.index * stepMs, coords(it.value), 0) }
            send(move)
        }
        val lift = (xs.size - 1) * stepMs + restMs
        if (xs[0].size > 1) send(event(lift, MotionEvent.ACTION_POINTER_UP or second, xs.last()))
        send(event(lift, MotionEvent.ACTION_UP, xs.last().copyOf(1)))
        return listOf("grabInertia", "zoomInertia").maxOf { name ->
            val tracker = CameraGestureDetector.DefaultCameraManipulator::class.java.getDeclaredField(name)
                .apply { isAccessible = true }.get(manipulator) as InertiaTracker
            tracker.speed
        }.also { wrapper.stopInertia() }
    }

    @Test
    fun `the camera leaves at the speed of the finger, however its positions are delivered`() {
        val slow = List(41) { floatArrayOf(100f + it) } // 1 px every 10 ms: under the 150 px/s of a flick.
        val flick = List(21) { floatArrayOf(100f + 12f * it) } // 12 px every 10 ms.
        for (perEvent in listOf(1, 3, 40)) {
            assertEquals("$perEvent per event, slow", 0f, releaseSpeed(slow, 10L, perEvent, restMs = 4L), 0f)
            assertEquals("$perEvent per event, flick", 1200f, releaseSpeed(flick, 10L, perEvent, restMs = 4L), 1f)
            assertEquals("$perEvent per event, rested", 0f, releaseSpeed(flick, 10L, perEvent, restMs = 200L), 0f)
        }
    }

    @Test
    fun `a pinch leaves at the speed of the fingers, however their positions are delivered`() {
        // The spread grows by 1 % then by 0.1 % every 10 ms: 1 and 0.1 per second, in log of the ratio.
        fun pinch(step: Double, moves: Int) = List(moves + 1) {
            val half = (150 * exp(step * it)).toFloat()
            floatArrayOf(540f - half, 540f + half)
        }
        for (perEvent in listOf(1, 3, 200)) {
            val fast = releaseSpeed(pinch(0.01, 40), 10L, perEvent, restMs = 4L)
            assertEquals("$perEvent per event, fast", 1f, fast, 0.01f)
            val slow = releaseSpeed(pinch(0.001, 150), 10L, perEvent, restMs = 4L)
            assertEquals("$perEvent per event, slow", 0f, slow, 0f)
            val rested = releaseSpeed(pinch(0.01, 40), 10L, perEvent, restMs = 200L)
            assertEquals("$perEvent per event, rested", 0f, rested, 0f)
        }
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
