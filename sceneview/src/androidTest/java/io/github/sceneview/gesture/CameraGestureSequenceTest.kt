package io.github.sceneview.gesture

import android.util.Log
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.utils.Manipulator
import com.google.android.filament.utils.Utils
import dev.romainguy.kotlin.math.distance
import dev.romainguy.kotlin.math.length
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * The default camera through a whole hand sequence, on the real Filament manipulator (#5694):
 * orbit, pan, pinch, fling, then double taps. The JVM tests pin the arithmetic; this one pins that
 * the pose the arithmetic produces and the native input it is measured from never disagree on
 * screen. It reads the camera transform, so it needs no GPU readback.
 */
@RunWith(AndroidJUnit4::class)
class CameraGestureSequenceTest {
    private val home = Position(0f, 1f, 3f)
    private val homeRadius = length(home)
    private var clockNanos = 0L

    private fun camera() = CameraGestureDetector.DefaultCameraManipulator(
        eyePosition = home, targetPosition = Position(0f),
    ).apply {
        nanoTime = { clockNanos }
        setViewport(WIDTH, HEIGHT)
    }

    private fun CameraGestureDetector.CameraManipulator.eye() = getTransform().position

    /** One rendered frame: returns how far the eye went. */
    private fun CameraGestureDetector.CameraManipulator.frame(input: () -> Unit = {}): Float {
        val before = eye()
        clockNanos += FRAME_NANOS
        input()
        update(FRAME_NANOS / 1e9f)
        return distance(before, eye())
    }

    /** Drags in [frames] frames; returns the longest and the mean step of the eye. */
    private fun CameraGestureDetector.CameraManipulator.drag(
        dx: Int, dy: Int, strafe: Boolean = false, frames: Int = 30, hold: Boolean = true,
    ): Pair<Float, Float> {
        val steps = ArrayList<Float>()
        grabBegin(WIDTH / 2, HEIGHT / 2, strafe)
        for (i in 1..frames) {
            steps += frame { grabUpdate(WIDTH / 2 + dx * i / frames, HEIGHT / 2 + dy * i / frames) }
        }
        // A finger that rests before lifting does not fling.
        if (hold) repeat(20) { frame { grabUpdate(WIDTH / 2 + dx, HEIGHT / 2 + dy) } }
        grabEnd()
        return steps.max() to steps.average().toFloat()
    }

    private fun CameraGestureDetector.CameraManipulator.settle(): Int {
        var frames = 0
        while (isFrameActive && frames < 600) {
            frame()
            frames++
        }
        assertTrue("the camera must come to rest", frames < 600)
        return frames
    }

    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun log(step: String, eye: Position) = Log.i("CameraSequence", "$step eye=$eye")

    @Test
    fun orbitAndCoastEndAtTheSamePoseForEveryBatchSize() = onMain {
        fun orbit(rate: Int): Pair<Position, Position> {
            val camera = camera()
            val detector = CameraGestureDetector({ HEIGHT }, camera).apply { orbitTouchSlop = 20f }
            fun time(i: Int) = 1_000L + i * 1_000L / 120
            fun x(i: Int) = 200f + 3f * i
            fun send(action: Int, first: Int, last: Int = first) {
                val event = MotionEvent.obtain(time(0), time(first), action, x(first), 900f, 0)
                try {
                    for (i in first + 1..last) event.addBatch(time(i), x(i), 900f, 1f, 1f, 0)
                    clockNanos = time(last) * 1_000_000L
                    detector.onTouchEvent(event)
                } finally {
                    event.recycle()
                }
            }
            send(MotionEvent.ACTION_DOWN, 0)
            val batch = 120 / rate
            for (i in 1..120 step batch) send(MotionEvent.ACTION_MOVE, i, i + batch - 1)
            send(MotionEvent.ACTION_UP, 120)
            val released = camera.eye()
            camera.settle()
            return released to camera.eye()
        }

        val (released, settled) = orbit(120)
        assertTrue("the drag turns the eye", distance(home, released) > 0.5f)
        assertTrue("a moving finger coasts", distance(released, settled) > 0.1f)
        for (rate in listOf(60, 20, 8, 2, 1)) {
            val (up, rest) = orbit(rate)
            assertEquals("at release at $rate Hz", 0f, distance(released, up), 1e-4f)
            assertEquals("at rest at $rate Hz", 0f, distance(settled, rest), 1e-4f)
        }
    }

    @Test
    fun orbitKeepsTheRadiusMovesSmoothlyAndStaysAboveTheFloor() = onMain {
        val camera = camera()
        assertEquals("starts verbatim at home", 0f, distance(home, camera.eye()), 1e-3f)

        val (longest, mean) = camera.drag(dx = 400, dy = 0)
        log("orbit", camera.eye())
        assertTrue("a 400 px drag turns the camera", distance(home, camera.eye()) > 0.5f)
        assertTrue("no jump: longest step $longest, mean $mean", longest < 2f * mean)
        assertEquals("orbit keeps the radius", homeRadius, length(camera.eye()), 1e-2f)

        for (dy in listOf(3000, -3000)) {
            camera.drag(dx = 0, dy = dy)
            val elevation = Math.toDegrees(asin(camera.eye().y / length(camera.eye())).toDouble())
            log("pitch dy=$dy elevation=$elevation", camera.eye())
            assertTrue("elevation $elevation stays above the floor", elevation in 4.9..85.1)
            assertEquals(homeRadius, length(camera.eye()), 1e-2f)
        }
    }

    @Test
    fun doubleTapComesBackHomeFromAnywhereThenToggles() = onMain {
        val camera = camera()
        camera.drag(dx = 300, dy = 80)
        camera.drag(dx = 150, dy = -60, strafe = true)
        val panned = camera.eye()
        assertTrue("panned off the origin's sphere", distance(home, panned) > 0.1f)
        camera.scrollBegin(WIDTH / 2, HEIGHT / 2, 200f)
        for (i in 1..20) camera.frame { camera.scrollUpdate(WIDTH / 2, HEIGHT / 2, 190f + 10f * i, 200f + 10f * i) }
        camera.scrollEnd()
        camera.settle()
        log("orbit+pan+pinch", camera.eye())
        assertTrue("the pinch dollied", distance(panned, camera.eye()) > 0.05f)

        camera.doubleTapZoom(WIDTH / 2, HEIGHT / 2, zoomIn = true)
        camera.settle()
        log("double tap 1", camera.eye())
        assertEquals("back home exactly", 0f, distance(home, camera.eye()), 1e-3f)

        camera.doubleTapZoom(WIDTH / 2, HEIGHT / 2, zoomIn = true)
        camera.settle()
        log("double tap 2", camera.eye())
        assertTrue("then a close-up", length(camera.eye()) < 0.9f * homeRadius)

        camera.doubleTapZoom(WIDTH / 2, HEIGHT / 2, zoomIn = true)
        camera.settle()
        assertEquals("and home again", 0f, distance(home, camera.eye()), 1e-3f)

        // The next drag starts from the pose on screen, not from the one Filament remembers.
        val (longest, mean) = camera.drag(dx = 200, dy = 0)
        assertTrue("no jump after a double tap: longest $longest, mean $mean", longest < 2f * mean)
    }

    @Test
    fun resetHomeKeepsTheViewAndDoubleTapComesBackToIt() = onMain {
        val camera = camera()
        camera.drag(dx = 300, dy = 80)
        camera.scrollBegin(WIDTH / 2, HEIGHT / 2, 200f)
        for (i in 1..10) camera.frame { camera.scrollUpdate(WIDTH / 2, HEIGHT / 2, 190f + 10f * i, 200f + 10f * i) }
        camera.scrollEnd()
        camera.settle()
        val chosen = camera.eye()
        assertTrue("away from the first home", distance(home, chosen) > 0.1f)
        camera.resetHome()
        assertEquals("the camera does not move", 0f, distance(chosen, camera.eye()), 1e-4f)

        camera.drag(dx = -200, dy = 0)
        camera.doubleTapZoom(WIDTH / 2, HEIGHT / 2, zoomIn = true)
        camera.settle()
        assertEquals("back to the chosen view", 0f, distance(chosen, camera.eye()), 1e-3f)
    }

    @Test
    fun aFlingCoastsToAStopAndATouchHoldsIt() = onMain {
        val camera = camera()
        camera.drag(dx = 300, dy = 0, frames = 10, hold = false)
        assertTrue("a flick coasts", camera.isFrameActive)
        var previous = Float.MAX_VALUE
        var fastest = 0f
        repeat(10) {
            val step = camera.frame()
            assertTrue("slows down: $step after $previous", step <= previous * 1.05f)
            previous = step
            fastest = max(fastest, step)
        }
        assertTrue("the coast moves", fastest > 0f)
        val held = camera.eye()
        camera.stopInertia()
        repeat(5) { camera.frame() }
        assertEquals("a touch holds the camera", 0f, distance(held, camera.eye()), 1e-4f)
        assertEquals("at rest, no frame is owed", false, camera.isFrameActive)
    }

    @Test
    fun aViewFromAboveIsUprightAndStaysSo() = onMain {
        for (offset in listOf(0.0001f, 0.001f, 0.01f)) {
            val camera = cameraFromAbove(offset)
            assertEquals("offset $offset: right is right", 1f, camera.getTransform().right.x, 1e-3f)
            camera.drag(dx = 0, dy = 400)
            assertEquals("offset $offset: no flip once tilted", 1f, camera.getTransform().right.x, 1e-3f)
        }
    }

    @Test
    fun aViewStraightDownHasAnImage() = onMain {
        for (target in listOf(Position(0f), Position(-20f, 7f, 13f), Position(1000f, 0f, -1000f))) {
            val camera = cameraFromAbove(offset = 0f, target)
            assertEquals("target $target: right is right", 1f, camera.getTransform().right.x, 1e-3f)
            assertEquals("target $target: in place", 0f, distance(target + Position(0f, 5f, 0f), camera.eye()), 1e-3f)
            camera.drag(dx = 0, dy = 400)
            assertEquals("target $target: tilted", 21f, camera.elevation(), 2f)
            assertEquals("target $target: no flip once tilted", 1f, camera.getTransform().right.x, 1e-3f)
        }
    }

    @Test
    fun aViewFromAboveTiltsAndComesBackUp() = onMain {
        for (offset in listOf(0.001f, 0.01f, 0.1f)) for (frames in listOf(7, 30, 100)) {
            val camera = cameraFromAbove(offset)
            val start = camera.elevation()
            camera.drag(dx = 0, dy = 400, frames = frames)
            assertEquals("offset $offset: tilted", 21f, camera.elevation(), 2f)
            camera.drag(dx = 0, dy = -400, frames = frames)
            log("from above offset=$offset frames=$frames elevation=${camera.elevation()}", camera.eye())
            assertEquals("offset $offset, $frames frames: back up", start, camera.elevation(), 0.5f)
        }
    }

    @Test
    fun aViewFromAbovePansOnceTilted() = onMain {
        // Filament pans 0.43 m here. A target away from the origin leaves less precision to measure with.
        for (target in listOf(Position(0f), Position(3f, 0f, 4f))) for (offset in listOf(0.001f, 0.01f, 1f)) {
            val camera = cameraFromAbove(offset, target)
            camera.drag(dx = 0, dy = 400)
            val tilted = camera.eye()
            camera.drag(dx = 300, dy = 0, strafe = true)
            val panned = distance(tilted, camera.eye())
            log("pan target=$target offset=$offset: $panned", camera.eye())
            assertTrue("target $target, offset $offset: panned by $panned", panned > 0.4f)
            if (target == Position(0f)) assertTrue("offset $offset: panned by $panned", panned < 0.5f)
        }
    }

    /**
     * Two fingers on a manipulator built with `panning([option])`: they pan or orbit exactly when
     * Filament does on its own. Returns whether they orbited.
     */
    private fun twoFingersOrbit(start: Position, option: Boolean?): Boolean {
        val manipulator = Manipulator.Builder().orbitHomePosition(start).orbitSpeed(0.003f, 0.003f)
            .panning(option).build(Manipulator.Mode.ORBIT)
        val camera = CameraGestureDetector.DefaultCameraManipulator(manipulator)
            .apply { setViewport(WIDTH, HEIGHT) }
        val right = camera.getTransform().right
        camera.drag(dx = 300, dy = 100, strafe = true)
        val turned = distance(right, camera.getTransform().right)
        val pivot = length(camera.eye() - camera.back() * length(start))

        manipulator.jumpToBookmark(manipulator.homeBookmark)
        val nativeRight = manipulator.transform.right
        manipulator.grabBegin(0, 0, true)
        manipulator.grabUpdate(300, 100)
        manipulator.grabEnd()
        val nativeOrbits = distance(nativeRight, manipulator.transform.right) > 0.1f
        log("panning($option) from $start: orbits=$nativeOrbits turned=$turned pivot=$pivot", camera.eye())
        if (nativeOrbits) {
            assertTrue("turned by $turned", turned > 0.5f)
            assertEquals("still around the target", 0f, pivot, 1e-2f)
        } else {
            assertEquals("not turned", 0f, turned, 1e-3f)
        }
        return nativeOrbits
    }

    @Test
    fun twoFingersOrbitWhenFilamentCannotPan() = onMain {
        // `null` is how the option reaches Filament 1.77.3: its JNI reads the reference to the
        // `Boolean` as a C boolean, so `false`, which is an object, may well arrive as true.
        for (start in listOf(home, Position(0f, 5f, 0.01f))) {
            assertTrue("Filament orbits", twoFingersOrbit(start, option = null))
        }
    }

    @Test
    fun panningFalseIsKeptWhenFilamentReceivesIt() = onMain {
        val orbits = listOf(home, Position(0f, 5f, 0.01f)).map { twoFingersOrbit(it, option = false) }
        assumeTrue("Filament lost panning(false) between Java and C++", orbits.all { it })
    }

    private fun cameraFromAbove(offset: Float, target: Position = Position(0f)) =
        CameraGestureDetector.DefaultCameraManipulator(
            eyePosition = target + Position(0f, 5f, offset), targetPosition = target,
        ).apply {
            nanoTime = { clockNanos }
            setViewport(WIDTH, HEIGHT)
        }

    /** From the target to the camera: kotlin-math's `forward` is the +Z column, behind the camera. */
    private fun CameraGestureDetector.CameraManipulator.back() = getTransform().forward

    /** Degrees above the horizon. */
    private fun CameraGestureDetector.CameraManipulator.elevation(): Float =
        with(back()) { Math.toDegrees(atan2(y, hypot(x, z)).toDouble()).toFloat() }

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 1920
        const val FRAME_NANOS = 16_666_667L

        /** The manipulator is JNI: load the library the way `SceneView` does. */
        @JvmStatic
        @BeforeClass
        fun loadNatives() = Utils.init()
    }
}
