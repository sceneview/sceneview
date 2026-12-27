package io.github.sceneview

import android.content.ComponentName
import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.MotionEvent
import android.view.TextureView
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.Sphere
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.RotateGestureDetector
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.math.Transform
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * The touch dispatcher of a composed `SceneView`, when something takes a part of the stream the
 * scene's detectors had begun. When the app's `onTouchEvent` takes its end, they are told it is
 * over. When the finger crosses an editable node, the camera keeps the gesture it has under way
 * and gets nothing of a touch the node has taken. A stream they get whole is left exactly as it
 * was. Touches are injected through Compose.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneComposeParentInterceptionTest.PickingCamera::class,
        SceneScopeTransformTest.IdentityTransforms::class,
        SceneRendererResizeTest.WindowEngine::class,
        SceneRendererResizeTest.FrameRenderer::class,
    ],
)
class SceneTakenTouchStreamTest {
    @get:Rule(order = 0)
    val registerActivity = object : ExternalResource() {
        override fun before() {
            val context = RuntimeEnvironment.getApplication()
            shadowOf(context.packageManager).addActivityIfNotPresent(
                ComponentName(context.packageName, ComponentActivity::class.java.name),
            )
        }
    }

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val gestures = mutableListOf<String>()
    private val edits = mutableListOf<String>()
    private val manipulator = RecordingManipulator()
    private var takeUp = false
    private var rawMoves = 0
    private var scale = 1f
    private var downTime = 0L

    /** @param editable whether a node to edit stands in the middle, 60 px wide. */
    private fun setScene(editable: Boolean = false) {
        val engine = FilamentWithoutJni.engine()
        val view = View.wrap(1L).apply { viewport = Viewport(0, 0, 200, 200) }
        val cameraNode = object : CameraNode(engine, 1) {
            override val camera = Camera.wrap(1L)
        }
        val paused = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val listener = object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent, node: Node?) { gestures += "longPress" }
            override fun onSingleTapConfirmed(e: MotionEvent, node: Node?) { gestures += "tap" }
            override fun onDoubleTap(e: MotionEvent, node: Node?) { gestures += "doubleTap" }
            override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) edits += "move"
            }
            override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) edits += "scale"
            }
            override fun onScale(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) scale *= detector.scaleFactor
            }
            override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) edits += "rotate"
            }
        }
        composeRule.setContent {
            SceneView(
                modifier = Modifier.size(200.dp).testTag("scene"),
                surfaceType = SurfaceType.TextureSurface,
                engine = engine, view = view, renderer = Renderer.wrap(1L, engine),
                scene = Scene.wrap(1L), environment = Environment(), mainLightNode = null,
                fillLightNode = null, cameraNode = cameraNode, cameraManipulator = manipulator,
                collisionSystem = CollisionSystem(view), lifecycle = paused.lifecycle,
                onGestureListener = listener,
                onTouchEvent = { event, _ ->
                    if (event.actionMasked == MotionEvent.ACTION_MOVE) rawMoves++
                    takeUp && event.actionMasked == MotionEvent.ACTION_UP
                },
            ) {
                // The camera of the test looks along -Z without perspective: 1 is 100 px.
                if (editable) Node(isEditable = true, apply = { collisionShape = Sphere(0.3f) })
            }
            root = LocalView.current.rootView
        }
        // Robolectric never hands the TextureView a surface, and the camera detector is built
        // when one arrives: hand it one.
        composeRule.runOnIdle {
            val texture = checkNotNull(findTextureView(root))
            texture.surfaceTextureListener!!.onSurfaceTextureAvailable(SurfaceTexture(0), 200, 200)
        }
        composeRule.waitForIdle()
    }

    private lateinit var root: android.view.View

    private fun findTextureView(view: android.view.View): TextureView? = when (view) {
        is TextureView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findTextureView(view.getChildAt(it)) }
        else -> null
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        composeRule.onNodeWithTag("scene").performTouchInput(block)
        composeRule.waitForIdle()
    }

    /** Lets the platform's tap and long-press timers run out. */
    private fun letTimersRun(millis: Long) {
        composeRule.mainClock.advanceTimeBy(millis)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    /** One finger down at [from], dragged 80 px to the right, well past the touch slop. */
    private fun TouchInjectionScope.dragFrom(from: Offset) {
        down(from)
        repeat(8) { moveBy(Offset(10f, 0f)) }
    }

    /** One second at 120 samples/s, delivered in [rate] MOVE events. */
    private fun swipe(rate: Int, xs: (Int) -> List<Float>, dispatch: (MotionEvent) -> Unit) {
        downTime += 2_000L
        val fingers = xs(0).size
        val properties = Array(fingers) { index ->
            MotionEvent.PointerProperties().apply {
                id = index
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        fun coords(step: Int) = xs(step).map {
            MotionEvent.PointerCoords().apply { x = it; y = 100f; pressure = 1f }
        }.toTypedArray()
        fun time(step: Int) = downTime + step * 1_000L / 120
        fun send(action: Int, step: Int, count: Int, last: Int = step) {
            val event = MotionEvent.obtain(
                downTime, time(step), action, count, properties, coords(step),
                0, 0, 1f, 1f, 0, 0, 0, 0,
            )
            try {
                for (i in step + 1..last) event.addBatch(time(i), coords(i), 0)
                assertEquals(last - step, event.historySize)
                dispatch(event)
            } finally {
                event.recycle()
            }
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, 0, 1)
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_DOWN or second, 0, 2)
        val batch = 120 / rate
        for (i in 1..120 step batch) send(MotionEvent.ACTION_MOVE, i, fingers, i + batch - 1)
        if (fingers == 2) send(MotionEvent.ACTION_POINTER_UP or second, 120, 2)
        send(MotionEvent.ACTION_UP, 120, 1)
    }

    @Test
    fun `one unbatched two finger move pans by the distance past slop`() {
        setScene()
        touch {
            down(0, Offset(20f, 100f))
            down(1, Offset(60f, 100f))
            pinchTo(Offset(140f, 100f), Offset(180f, 100f), steps = 1)
            liftBoth()
        }
        manipulator.assertDrag(1, true, 110)
    }

    @Test
    fun `a pinch on an editable node counts each change of span once`() {
        setScene(editable = true)
        composeRule.runOnIdle {
            val surface = checkNotNull(findTextureView(root))
            // Start above Android's minimum scaling span.
            for (rate in listOf(120, 2, 1)) {
                scale = 1f
                swipe(rate, { listOf(100f, 460f + it) }) { surface.dispatchTouchEvent(it) }
                assertEquals("node pinch at $rate Hz", 480f / 360f, scale, 0.001f)
            }
        }
        assertEquals(List(3) { "stopInertia" }, manipulator.calls)
    }

    @Test
    fun `the camera travels as far in two batches as in 120 through the detector and the scene`() {
        setScene(editable = true)
        composeRule.runOnIdle {
            val surface = checkNotNull(findTextureView(root))
            val slop = ViewConfiguration.get(surface.context).scaledTouchSlop
            val direct = RecordingManipulator()
            val detector = CameraGestureDetector({ 200 }, direct).apply { orbitTouchSlop = slop.toFloat() }
            for (rate in listOf(120, 60, 20, 8, 2, 1)) {
                fun play(path: (Int) -> List<Float>) {
                    rawMoves = 0
                    swipe(rate, path) {
                        detector.onTouchEvent(it)
                        surface.dispatchTouchEvent(it)
                    }
                    assertEquals("raw events at $rate Hz", rate, rawMoves)
                }
                // At 2 Hz the first batch ends ON the editable node, well into the drag.
                play { listOf(20f + it) }
                for (camera in listOf(direct, manipulator)) camera.assertDrag(rate, false, 120 - slop)
                play { listOf(20f + it, 60f + it) }
                for (camera in listOf(direct, manipulator)) camera.assertDrag(rate, true, 110)
                play { listOf(20f, 60f + it) }
                for (camera in listOf(direct, manipulator)) {
                    val zoom = camera.pinches.fold(1f) { ratio, (from, to) -> ratio * to / from }
                    assertEquals("pinch at $rate Hz", 4f, zoom, 0.001f)
                    camera.pinches.clear()
                }
            }
            assertEquals("the camera crossed the node without editing it", emptyList<String>(), edits)
        }
    }

    @Test
    fun `a node reached inside the slop keeps a drag that ends outside in the same batch`() {
        setScene(editable = true)
        composeRule.runOnIdle {
            val surface = checkNotNull(findTextureView(root))
            swipe(1, { listOf(67f + it) }) { surface.dispatchTouchEvent(it) }
        }
        assertEquals(listOf("stopInertia"), manipulator.calls)
        assertEquals(listOf("move"), edits)
    }

    @Test
    fun `a short touch whose UP the app took does not end in a long press`() {
        setScene()
        takeUp = true

        touch {
            down(center)
            up()
        }
        letTimersRun(2_000L)

        assertEquals(emptyList<String>(), gestures)
    }

    @Test
    fun `an orbit whose UP the app took is over before the next touch, which starts its own`() {
        setScene()
        takeUp = true

        touch {
            dragFrom(Offset(20f, 100f))
            up()
        }
        assertEquals(
            "the camera gesture ends, as a cancelled one, with the UP the app took",
            listOf("grabEnd", "stopInertia"), manipulator.calls.takeLast(2),
        )
        manipulator.calls.clear()

        touch { dragFrom(Offset(20f, 20f)) }

        assertEquals("the next touch starts its own orbit", "grabBegin", manipulator.calls[1])
        assertEquals(emptyList<String>(), gestures)
    }

    @Test
    fun `a stream the detectors get whole is not cancelled`() {
        setScene()

        touch {
            dragFrom(Offset(20f, 100f))
            up()
        }
        // A cancel would add a stopInertia after the release, and kill its coast.
        assertEquals("grabEnd", manipulator.calls.last())
        assertEquals(1, manipulator.calls.count { it == "grabEnd" })

        touch { click() }
        letTimersRun(1_000L)
        assertEquals(listOf("tap"), gestures)
    }

    @Test
    fun `a double tap is still recognised`() {
        setScene()

        touch { doubleClick() }
        letTimersRun(1_000L)

        assertEquals(listOf("doubleTap"), gestures)
        assertEquals(1, manipulator.calls.count { it == "doubleTapZoom" })
    }

    // ── An editable node in the way ──────────────────────────────────────────────────────────────

    /** Moves both fingers in [steps] equal steps, one event each. */
    private fun TouchInjectionScope.pinchTo(first: Offset, second: Offset, steps: Int = 10) {
        val from = listOf(checkNotNull(currentPosition(0)), checkNotNull(currentPosition(1)))
        for (step in 1..steps) {
            val part = step / steps.toFloat()
            updatePointerTo(0, from[0] + (first - from[0]) * part)
            updatePointerTo(1, from[1] + (second - from[1]) * part)
            move()
        }
    }

    private fun TouchInjectionScope.liftBoth() {
        up(1)
        up(0)
    }

    @Test
    fun `a pinch that ends on an editable node leaves nothing to the next one`() {
        setScene(editable = true)

        touch {
            down(0, Offset(20f, 100f))
            down(1, Offset(60f, 180f))
            pinchTo(Offset(20f, 20f), Offset(180f, 180f))
            pinchTo(center, Offset(180f, 180f))
            liftBoth()
        }
        assertEquals(1, manipulator.calls.count { it == "scrollBegin" })
        assertEquals("the camera is told the pinch is over", 1, manipulator.calls.count { it == "scrollEnd" })
        assertEquals("the node was only on the way", emptyList<String>(), edits)
        manipulator.calls.clear()
        manipulator.pinches.clear()

        // From the node, and out of its box while the pinch goes on.
        touch {
            down(0, center)
            down(1, Offset(100f, 160f))
            pinchTo(Offset(20f, 100f), Offset(120f, 100f))
            pinchTo(Offset(20f, 100f), Offset(180f, 100f))
            liftBoth()
        }

        // Before: a first step of 226 px to 100 px or so, between two unrelated pinches.
        assertEquals("the node's pinch never zooms the camera", emptyList<Pair<Float, Float>>(), manipulator.pinches)
        assertEquals(listOf("stopInertia"), manipulator.calls)
        assertEquals("the node is what the two fingers edit", listOf("rotate"), edits)
    }

    @Test
    fun `a second finger can turn an orbit into a pinch over an editable node`() {
        setScene(editable = true)
        touch {
            dragFrom(Offset(20f, 100f))
            down(1, Offset(160f, 100f))
            pinchTo(Offset(100f, 100f), Offset(100f, 180f), steps = 1)
            liftBoth()
        }
        assertEquals(listOf(60f to 80f), manipulator.pinches)
        assertEquals(emptyList<String>(), edits)
    }

    @Test
    fun `an orbit goes on across an editable node`() {
        setScene(editable = true)

        touch {
            down(Offset(20f, 100f))
            repeat(16) { moveBy(Offset(10f, 0f)) }
            up()
        }

        // Before: nothing between x = 70 and x = 130, then a jump over the whole node.
        assertEquals((60..180 step 10).toList(), manipulator.grabs.takeLast(13))
        assertEquals("grabEnd", manipulator.calls.last())
        assertEquals("the node was only on the way", emptyList<String>(), edits)
    }

    @Test
    fun `a drag that leaves the editable node it began on does not move the camera`() {
        setScene(editable = true)

        touch {
            down(center)
            repeat(9) { moveBy(Offset(10f, 0f)) }
            up()
        }

        // Before: an orbit began where the finger left the node.
        assertEquals(listOf("stopInertia"), manipulator.calls)
        assertEquals("the drag begins outside, on the node it came from", listOf("move"), edits)
    }

    @Test
    fun `a finger that lands just beside an editable node still drags it`() {
        setScene(editable = true)

        touch {
            down(Offset(67f, 100f))
            repeat(11) { moveBy(Offset(6f, 0f)) }
            up()
        }

        assertEquals(listOf("stopInertia"), manipulator.calls)
        assertEquals(listOf("move"), edits)
    }

    private class RecordingManipulator : CameraGestureDetector.CameraManipulator {
        val calls = mutableListOf<String>()

        /** Where each orbit or pan update was, and the two separations of each pinch update. */
        val grabs = mutableListOf<Int>()
        val pinches = mutableListOf<Pair<Float, Float>>()
        private var start = 0
        private var pan = false

        fun assertDrag(rate: Int, strafe: Boolean, pixels: Int) {
            assertEquals("pan at $rate Hz", strafe, pan)
            assertEquals("travel at $rate Hz", pixels, (grabs.lastOrNull() ?: start) - start)
            grabs.clear()
        }

        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            calls += "grabBegin"
            start = x
            pan = strafe
        }
        override fun grabUpdate(x: Int, y: Int) {
            calls += "grabUpdate"
            grabs += x
        }
        override fun grabEnd() { calls += "grabEnd" }
        override fun scrollBegin(x: Int, y: Int, separation: Float) { calls += "scrollBegin" }
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
            calls += "scrollUpdate"
            pinches += prevSeparation to currSeparation
        }
        override fun scrollEnd() { calls += "scrollEnd" }
        override fun update(deltaTime: Float) = Unit
        override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) { calls += "doubleTapZoom" }
        override fun stopInertia() { calls += "stopInertia" }
    }
}
