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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.collision.Sphere
import io.github.sceneview.collision.Vector3
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.DoubleTapPolicy
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.gesture.MoveGestureDetector
import io.github.sceneview.gesture.RotateGestureDetector
import io.github.sceneview.gesture.ScaleGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import java.time.Duration
import kotlin.math.abs

/**
 * The touch dispatcher of a composed `SceneView`, when something takes a part of the stream the
 * scene's detectors had begun. When the app's `onTouchEvent` takes its end, they are told it is
 * over. An editable node that a finger lands on has the whole stream; one it only crosses, at any
 * speed, takes nothing from the camera. A stream they get whole is left exactly as it was. Touches
 * are injected through Compose.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneCameraStateTest.NativeOrbit::class,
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
    private var takeDown = false
    private var takeUp = false
    private var takePointerUp = false
    private var takePairs = false
    private var takeSingles = false

    /** The names of the nodes that began a twist, and how many times one was turned. */
    private val edited = mutableSetOf<String?>()
    private var turns = 0
    private var shown by mutableStateOf(true)
    private var heldLong by mutableStateOf(false)
    private var stage by mutableStateOf(SceneStage.None)

    /**
     * @param editable whether a node to edit stands in the middle, 60 px wide.
     * @param camera whether the scene has a camera manipulator.
     * @param recenterOnDoubleTap use this orbit and recenter it in the app's double-tap listener.
     */
    private fun setScene(
        editable: Boolean = false,
        camera: Boolean = true,
        recenterOnDoubleTap: CameraGestureDetector.DefaultCameraManipulator? = null,
        controller: @Composable () -> CameraGestureDetector.CameraManipulator? = {
            recenterOnDoubleTap ?: manipulator.takeIf { camera }
        },
        content: @Composable SceneScope.() -> Unit = { if (editable && shown) EditableNode() },
    ) {
        val engine = FilamentWithoutJni.engine()
        val view = View.wrap(1L).apply { viewport = Viewport(0, 0, 200, 200) }
        val renderer = Renderer.wrap(1L, engine)
        val scene = Scene.wrap(1L)
        val collisions = CollisionSystem(view)
        val cameraNode = object : CameraNode(engine, 1) {
            override val camera = Camera.wrap(1L)
        }
        val paused = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        var cameraState: SceneCameraState? = null
        val listener = object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent, node: Node?) {
                gestures += "longPress"
                heldLong = true
            }
            override fun onSingleTapConfirmed(e: MotionEvent, node: Node?) { gestures += "tap" }
            override fun onDoubleTap(e: MotionEvent, node: Node?) {
                gestures += "doubleTap"
                cameraState?.recenter()
            }
            override fun onMoveBegin(detector: MoveGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) edits += "move"
            }
            override fun onScaleBegin(detector: ScaleGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) edits += "scale"
            }
            override fun onRotateBegin(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {
                if (node != null) {
                    edits += "rotate"
                    edited += node.name
                }
            }
            override fun onRotate(detector: RotateGestureDetector, e: MotionEvent, node: Node?) {
                turns++
            }
        }
        composeRule.setContent {
            if (recenterOnDoubleTap != null) cameraState = rememberSceneCameraState()
            SceneView(
                modifier = Modifier.size(200.dp).testTag("scene"),
                surfaceType = SurfaceType.TextureSurface,
                stage = stage, engine = engine, view = view, renderer = renderer,
                scene = scene, environment = Environment(), mainLightNode = null,
                fillLightNode = null, cameraNode = cameraNode,
                cameraManipulator = controller(),
                cameraState = cameraState,
                collisionSystem = collisions, lifecycle = paused.lifecycle,
                onGestureListener = listener,
                onTouchEvent = { event, _ ->
                    takeDown && event.actionMasked == MotionEvent.ACTION_DOWN ||
                        takeUp && event.actionMasked == MotionEvent.ACTION_UP ||
                        takePointerUp && event.actionMasked == MotionEvent.ACTION_POINTER_UP ||
                        takePairs && event.pointerCount > 1 ||
                        takeSingles && event.pointerCount == 1
                },
                content = content,
            )
            root = LocalView.current.rootView
        }
        // Robolectric never hands the TextureView a surface, and the camera detector is built
        // when one arrives: hand it one.
        composeRule.runOnIdle {
            val texture = checkNotNull(findTextureView(root))
            // The view must own it so SceneRenderer can release its Surface on disposal.
            val surface = SurfaceTexture(0)
            texture.setSurfaceTexture(surface)
            texture.surfaceTextureListener!!.onSurfaceTextureAvailable(surface, 200, 200)
        }
        composeRule.waitForIdle()
    }

    /**
     * A node to touch 30 px around [x]. The camera of the test looks along -Z without perspective
     * and nodes have no transform here: the shape is what stands there, and 1 is 100 px.
     */
    private fun Node.standAt(x: Float) {
        collisionShape = Sphere(0.3f, Vector3((x - 100f) / 100f, 0f, 0f))
    }

    @Composable
    private fun SceneScope.EditableNode(x: Float = 100f, name: String? = null) =
        Node(isEditable = true, apply = { this.name = name; standAt(x) })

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

    private var radius by mutableStateOf(3f)
    private lateinit var orbit: CameraGestureDetector.DefaultCameraManipulator

    private fun setOrbit() = setScene(controller = {
        orbit = rememberCameraManipulator(orbitRadius = radius) as CameraGestureDetector.DefaultCameraManipulator
        orbit
    })

    private fun resizeOrbit() {
        val first = orbit
        composeRule.runOnIdle { radius = 4f }
        composeRule.waitForIdle()
        assertNotSame(first, orbit)
    }

    @Test
    fun `a rebuilt orbit takes a drag from the finger on the same camera`() {
        setOrbit()
        touch { dragFrom(Offset(40f, 100f)) }
        resizeOrbit()
        val home = orbit.getTransform()
        touch { moveBy(Offset(2f, 0f)) }
        assertEquals("the first move cannot turn from the corner", home, orbit.getTransform())
        touch {
            repeat(5) { moveBy(Offset(10f, 0f)) }
            up()
        }
        assertTrue("the same finger can keep turning", home != orbit.getTransform())
    }

    @Test
    fun `a rebuilt orbit takes a pinch from the current span`() {
        setOrbit()
        touch {
            down(0, Offset(60f, 100f))
            down(1, Offset(140f, 100f))
            pinchTo(Offset(30f, 100f), Offset(170f, 100f))
        }
        resizeOrbit()
        val home = orbit.getTransform()
        touch { pinchTo(Offset(29f, 100f), Offset(171f, 100f), steps = 1) }
        assertEquals(home, orbit.getTransform())
        touch {
            pinchTo(Offset(10f, 100f), Offset(190f, 100f))
            liftBoth()
        }
        assertTrue(home != orbit.getTransform())
    }

    @Test
    fun `a fling stops when its orbit is replaced on the same camera`() {
        setOrbit()
        touch {
            dragFrom(Offset(40f, 100f))
            up()
        }
        val first = orbit
        assertTrue(first.isCoasting)
        resizeOrbit()
        assertFalse(first.isCoasting)
        assertFalse(orbit.isCoasting)
    }

    @Test
    fun `a new wrapper around the same orbit keeps every move`() {
        var version by mutableStateOf(0)
        setScene(controller = {
            remember(version) { object : CameraGestureDetector.CameraManipulator by manipulator {} }
        })
        touch { dragFrom(Offset(40f, 100f)) }
        repeat(3) {
            composeRule.runOnIdle { version++ }
            touch { moveBy(Offset(2f, 0f)) }
        }
        touch { up() }
        assertEquals(listOf(122, 124, 126), manipulator.grabs.takeLast(3))
        assertEquals(1, manipulator.calls.count { it == "grabBegin" })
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

    @Test
    fun changingStageUpdatesTheTextureAndSwapChainWithoutRecreatingContent() {
        var created = 0
        lateinit var backend: SceneRendererResizeTest.WindowEngine
        setScene {
            Node(apply = {
                created++
                backend = Shadow.extract(engine)
            })
        }
        val texture = checkNotNull(findTextureView(root))
        fun checkOpacity(opaque: Boolean, connections: Int) = composeRule.runOnIdle {
            assertSame(texture, findTextureView(root))
            assertEquals(opaque, texture.isOpaque)
            assertEquals(!opaque, backend.swapChainFlags and SwapChain.CONFIG_TRANSPARENT != 0L)
            assertEquals(connections, backend.connections)
            assertEquals(1, created)
        }
        checkOpacity(true, 1)
        // The shadow needs a GPU. The stage still resolves the same background as Studio.
        stage = SceneStage(groundShadow = false)
        checkOpacity(false, 2)
        stage = SceneStage.None
        checkOpacity(true, 3)
    }

    @Test
    fun doubleTapCanReturnToTheStartingOrbitWithoutRecreatingNodes() {
        val orbit = createDefaultCameraManipulator(eyePosition = Position(z = 4f))
        // The built-in tap would zoom further in, even after the initial pinch.
        orbit.doubleTapPolicy = DoubleTapPolicy.ZoomByFactor
        val home = orbit.getTransform()
        var created = 0
        setScene(recenterOnDoubleTap = orbit) { Node(apply = { created++ }) }
        val surface = checkNotNull(findTextureView(root)?.surfaceTexture)
        orbit.scrollUpdate(0, 0, 100f, 200f)
        val away = orbit.getTransform()
        assertTrue(away != home)

        touch { doubleClick() }
        assertEquals(listOf("doubleTap"), gestures)
        assertEquals(away, orbit.getTransform())
        assertTrue(orbit.isFrameActive)
        // This fixture pauses the renderer. Step the camera just as SceneView would.
        repeat(60) { orbit.update(1f / 60f) }
        assertEquals(home, orbit.getTransform())
        assertEquals(1, created)
        assertSame(surface, findTextureView(root)?.surfaceTexture)
    }

    @Test
    fun `a double tap on an editable node can return to the starting orbit too`() {
        val orbit = createDefaultCameraManipulator(eyePosition = Position(z = 4f))
        val home = orbit.getTransform()
        setScene(editable = true, recenterOnDoubleTap = orbit)
        orbit.scrollUpdate(0, 0, 100f, 200f)

        touch { doubleClick() }
        assertEquals(listOf("doubleTap"), gestures)
        repeat(60) { orbit.update(1f / 60f) }
        assertEquals(home, orbit.getTransform())
    }

    @Test
    fun `a touch the app gives up at the second finger is a pinch from there`() {
        setScene()
        takeSingles = true

        touch {
            down(0, Offset(20f, 100f))
            repeat(4) { moveBy(0, Offset(10f, 0f)) }
            down(1, Offset(160f, 100f))
            pinchTo(Offset(60f, 100f), Offset(260f, 100f))
            liftBoth()
        }

        assertEquals("from where the second finger landed", 100f, manipulator.pinches.first().first, 0.5f)
        assertEquals(200f, manipulator.pinches.last().second, 0.5f)
        assertEquals("the way of the first finger alone is not the camera's", emptyList<Int>(), manipulator.grabs)
    }

    @Test
    fun `a touch whose DOWN the app took does not move the camera from the node tapped before`() {
        setScene(editable = true)
        touch { click() }
        manipulator.calls.clear()
        takeDown = true

        touch {
            down(Offset(180f, 100f))
            repeat(2) { moveBy(Offset(1f, 0f)) }
        }

        assertEquals(emptyList<String>(), manipulator.calls)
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

    @Test
    fun `a node in an editable group leaves the pinch to the group, not to the camera`() {
        setScene { Node(isEditable = true) { Node(apply = { standAt(100f) }) } }

        touch {
            down(0, center)
            down(1, Offset(100f, 160f))
            pinchTo(Offset(20f, 100f), Offset(180f, 100f))
            liftBoth()
        }

        assertEquals(listOf("stopInertia"), manipulator.calls)
        assertEquals(listOf("rotate"), edits)
    }

    @Test
    fun `a single batch reaches a node within slop and leaves it before the drag starts`() {
        setScene(editable = true)
        send(MotionEvent.ACTION_DOWN, Offset(67f, 100f))
        composeRule.runOnIdle {
            eventTime += 16L
            val move = MotionEvent.obtain(0L, eventTime, MotionEvent.ACTION_MOVE, 73f, 100f, 0)
            eventTime += 16L
            move.addBatch(eventTime, 160f, 100f, 1f, 1f, 0)
            checkNotNull(findTextureView(root)).dispatchTouchEvent(move)
            move.recycle()
        }
        send(MotionEvent.ACTION_UP, Offset(160f, 100f))

        assertEquals(listOf("move"), edits)
        assertEquals(listOf("stopInertia"), manipulator.calls)
    }

    // ── One owner for the whole stream ──────────────────────────────────────────────────────────

    /** The middle of the scene, outside of a [touch]. */
    private val middle = Offset(100f, 100f)

    /** Along its height to [x], one event every [step] px. */
    private fun TouchInjectionScope.sweepTo(x: Float, step: Int, pointer: Int = 0) {
        val from = checkNotNull(currentPosition(pointer)).x
        val by = if (x > from) step else -step
        repeat((abs(x - from) / step).toInt()) { moveBy(pointer, Offset(by.toFloat(), 0f)) }
    }

    /** Forgets what the camera and the nodes were told so far. */
    private fun forget() {
        manipulator.calls.clear()
        manipulator.grabs.clear()
        manipulator.pinches.clear()
        manipulator.longestGrabStep = 0
        edits.clear()
    }

    @Test
    fun `a sweep across an editable node orbits at any speed`() {
        setScene(editable = true)

        // From 50 px before the node: the fast ones reach it, or fly over it, with their first move.
        val slop = ViewConfiguration.get(RuntimeEnvironment.getApplication()).scaledTouchSlop
        for (step in listOf(5, 10, 20, 25, 50, 60, 150, 300)) {
            forget()
            touch {
                down(Offset(20f, 100f))
                sweepTo(320f, step)
                up()
            }

            // Before, from 20 px per event on: nothing at all, neither the camera nor the node.
            val from = manipulator.grabs.firstOrNull() ?: 0
            assertTrue("$step px per event, from $from", from in 21 + slop..20 + slop + step)
            assertEquals("$step px per event", (from..320 step step).toList(), manipulator.grabs)
            assertEquals("$step px per event", emptyList<String>(), edits)
        }
    }

    @Test
    fun `one finger goes on from a pinch to an orbit, across an editable node or from it`() {
        setScene(editable = true)

        val left = Offset(20f, 100f)
        val corner = Offset(180f, 180f)
        for (step in listOf(5, 10, 20, 40)) {
            // The finger that stays: the first, beside the node; the first, on it; the second.
            for ((first, second, stays) in listOf(
                Triple(left, corner, 0), Triple(middle, corner, 0), Triple(corner, left, 1),
            )) {
                val case = "$step px per event, finger $stays from ${if (stays == 0) first else second}"
                forget()
                touch {
                    down(0, first + (second - first) * 0.45f)
                    down(1, first + (second - first) * 0.55f)
                    pinchTo(first, second)
                    up(1 - stays)
                    sweepTo(300f, step, stays)
                    up(stays)
                }

                // Before: the node under the finger left took the stream, and nothing moved.
                assertEquals(case, 1, manipulator.calls.count { it == "scrollEnd" })
                assertEquals(case, 300, manipulator.grabs.lastOrNull())
                assertEquals(case, step, manipulator.longestGrabStep)
                assertEquals(case, emptyList<String>(), edits)
            }
        }
    }

    @Test
    fun `a second finger turns an orbit into a pinch over an editable node`() {
        setScene(editable = true)

        for (steps in listOf(4, 10, 20)) {
            forget()
            touch {
                down(0, Offset(20f, 100f))
                sweepTo(100f, step = 10)
                down(1, Offset(100f, 140f))
                pinchTo(center, Offset(100f, 200f), steps)
                liftBoth()
            }

            assertEquals("$steps events", 100, manipulator.grabs.last())
            assertEquals("from where the second finger landed", 100f / 40f, manipulator.zoom, 0.01f)
            assertEquals("$steps events", emptyList<String>(), edits)
        }
    }

    @Test
    fun `a finger lifted and put back elsewhere does not throw the camera`() {
        setScene()

        for (steps in listOf(5, 10, 20)) {
            forget()
            touch {
                down(0, Offset(20f, 100f))
                down(1, Offset(100f, 100f))
                pinchTo(Offset(20f, 100f), Offset(180f, 100f), steps)
                up(1)
                down(1, Offset(100f, 100f))
                pinchTo(Offset(20f, 100f), Offset(180f, 100f), steps)
                liftBoth()
            }
            // Twice from 80 px to 160 px. Before: the second pinch began by undoing the first.
            assertEquals("$steps events", 4f, manipulator.zoom, 0.01f)
            assertTrue("the fingers only spread", manipulator.pinches.all { (from, to) -> to >= from })

            forget()
            touch {
                down(0, Offset(20f, 60f))
                down(1, Offset(60f, 60f))
                pinchTo(Offset(60f, 60f), Offset(100f, 60f), steps)
                up(1)
                down(1, Offset(180f, 60f))
                pinchTo(Offset(100f, 60f), Offset(220f, 60f), steps)
                liftBoth()
            }
            // Before: a step of 40 px more, half the way the second finger was put back at.
            assertEquals("$steps events", 40 / steps, manipulator.longestGrabStep)
        }
    }

    @Test
    fun `an orbit that never got its end leaves the next touch to the node it lands on`() {
        setScene(editable = true)
        // Sent by hand: Compose does not inject a touch that is never over.
        send(MotionEvent.ACTION_DOWN, Offset(20f, 180f))
        for (x in listOf(40f, 60f, 80f, 100f)) send(MotionEvent.ACTION_MOVE, Offset(x, 180f))
        assertTrue("the orbit is under way", "grabUpdate" in manipulator.calls)
        forget()

        send(MotionEvent.ACTION_DOWN, middle)
        send(secondDown, middle, Offset(100f, 160f))
        for (x in listOf(120f, 140f, 160f)) send(MotionEvent.ACTION_MOVE, middle, Offset(x, 160f))
        send(MotionEvent.ACTION_CANCEL, middle, Offset(160f, 160f))

        assertEquals("the node is what the fingers turn", listOf("rotate"), edits)
        assertEquals("the camera ends its orbit", listOf("grabEnd", "stopInertia"), manipulator.calls)
    }

    @Test
    fun `a finger that takes over while the app keeps the pairs does not throw the camera`() {
        setScene(editable = true)
        takePairs = true

        for (step in listOf(2, 10, 20)) {
            forget()
            touch {
                down(0, Offset(20f, 180f))
                sweepTo(80f, step)
                // The app keeps all of it: a second finger lands on the node, the first one lifts.
                down(1, center)
                up(0)
                sweepTo(300f, step, pointer = 1)
                up(1)
            }

            assertEquals("$step px per event", 300, manipulator.grabs.last())
            assertEquals("$step px per event", step, manipulator.longestGrabStep)
            assertEquals("$step px per event", emptyList<String>(), edits)
        }
    }

    @Test
    fun `a pan or a pinch ends once, with its last finger`() {
        setScene()

        for (pinch in listOf(false, true)) {
            forget()
            touch {
                down(0, Offset(20f, 60f))
                down(1, Offset(80f, 60f))
                pinchTo(Offset(if (pinch) 20f else 80f, 60f), Offset(140f, 60f))
                up(1)
            }
            // One that ends here coasts, and the camera slides under the finger left.
            assertEquals(0, manipulator.calls.count { it == "grabEnd" || it == "scrollEnd" })

            touch { up(0) }
            assertEquals(if (pinch) 1 else 0, manipulator.calls.count { it == "scrollEnd" })
            assertEquals(1, manipulator.calls.count { it == "grabEnd" })
        }
    }

    @Test
    fun `a finger put back for a moment after a pinch is no two-finger tap`() {
        setScene()

        for (still in listOf(true, false)) touch {
            down(0, Offset(20f, 100f))
            down(1, Offset(100f, 100f))
            pinchTo(Offset(20f, 100f), Offset(180f, 100f))
            up(1)
            if (!still) moveBy(0, Offset(1f, 0f))
            down(1, Offset(180f, 100f))
            liftBoth()
        }
        assertEquals(0, manipulator.calls.count { it == "doubleTapZoom" })

        touch {
            down(0, Offset(20f, 100f))
            down(1, Offset(100f, 100f))
            liftBoth()
        }
        assertEquals("a real one still is", 1, manipulator.calls.count { it == "doubleTapZoom" })
    }

    @Test
    fun `a node that a long press makes editable is dragged at any speed`() {
        setScene { Node(isEditable = heldLong, apply = { standAt(100f) }) }

        for (step in listOf(5, 20, 40, 100)) {
            forget()
            touch { down(center) }
            letTimersRun(3_000L)
            assertTrue("$step px per event: held long enough", heldLong)
            touch {
                sweepTo(300f, step)
                up()
            }

            assertEquals("$step px per event", listOf("move"), edits)
            assertEquals("$step px per event", listOf("stopInertia"), manipulator.calls)
            composeRule.runOnIdle { heldLong = false }
        }
    }

    @Test
    fun `the first finger says which of two editable nodes is edited`() {
        setScene { EditableNode(x = 50f, name = "A"); EditableNode(x = 150f, name = "B") }

        touch {
            down(0, Offset(50f, 100f))
            down(1, Offset(150f, 100f))
            pinchTo(Offset(50f, 100f), Offset(150f, 160f))
            pinchTo(Offset(50f, 100f), Offset(150f, 100f))
            up(0)
            // The finger left is on B: it neither edits it nor moves the camera.
            sweepTo(300f, step = 10, pointer = 1)
            up(1)
        }

        assertEquals(setOf<String?>("A"), edited)
        assertEquals(listOf("stopInertia"), manipulator.calls)
    }

    @Test
    fun `without a camera manipulator a node the finger drifts onto is still edited`() {
        setScene(editable = true, camera = false)

        touch {
            down(0, Offset(20f, 100f))
            down(1, Offset(20f, 180f))
            pinchTo(center, Offset(100f, 180f))
            pinchTo(center, Offset(180f, 100f))
            liftBoth()
        }

        assertEquals(listOf("rotate"), edits)
    }

    @Test
    fun `a drag handed back by a node that had kept it begins where it is handed back`() {
        // What a ViewNode does with a drag (#4033), on the left; a node to edit on the right.
        setScene {
            Node(apply = { addChildNode(KeepingNode(engine).apply { standAt(50f) }) })
            EditableNode(x = 150f)
        }

        for (step in listOf(5, 10, 20)) {
            forget()
            touch {
                down(Offset(50f, 100f))
                sweepTo(290f, step)
                up()
            }
            assertEquals("$step px per event", 290, manipulator.grabs.lastOrNull())
            assertEquals("$step px per event", emptyList<String>(), edits)
        }
    }

    @Test
    fun `a drag handed back by an editable node edits it`() {
        setScene {
            Node(apply = {
                addChildNode(KeepingNode(engine).apply { standAt(50f); isEditable = true })
            })
        }

        touch {
            down(Offset(30f, 100f))
            sweepTo(290f, step = 10)
            up()
        }

        assertEquals(listOf("move"), edits)
        assertEquals("the camera saw nothing of it", emptyList<String>(), manipulator.calls)
    }

    @Test
    fun `a twist whose POINTER_UP the app took ends with the finger left`() {
        setScene(editable = true)
        takePointerUp = true

        touch {
            down(0, center)
            down(1, Offset(100f, 160f))
            pinchTo(center, Offset(160f, 100f))
            up(1)
            // Before: a crash, on the second pointer this event does not have.
            sweepTo(160f, step = 10)
            up(0)
        }

        assertEquals(listOf("rotate"), edits)
    }

    @Test
    fun `a node that leaves the scene during a twist is turned no more`() {
        setScene(editable = true)
        // Compose injects touches without pressure, which a twist waits for: sent by hand.
        send(MotionEvent.ACTION_DOWN, middle)
        send(secondDown, middle, Offset(100f, 160f))
        for (x in listOf(105f, 110f, 115f, 120f)) send(MotionEvent.ACTION_MOVE, middle, Offset(x, 160f))
        assertEquals(listOf("rotate"), edits)
        assertTrue("the twist turns the node", turns > 0)
        turns = 0

        composeRule.runOnIdle { shown = false }
        composeRule.waitForIdle()
        for (x in listOf(125f, 130f, 135f, 140f)) send(MotionEvent.ACTION_MOVE, middle, Offset(x, 160f))

        assertEquals("a destroyed node", 0, turns)
        assertEquals("nor does the camera take over", listOf("stopInertia"), manipulator.calls)
    }

    /** Hands the scene's view an event with a finger at [first] and, if any, one at [second]. */
    private fun send(action: Int, first: Offset, second: Offset? = null) = composeRule.runOnIdle {
        eventTime += 16L
        val fingers = listOfNotNull(first, second)
        val event = MotionEvent.obtain(
            0L, eventTime, action, fingers.size,
            Array(fingers.size) { MotionEvent.PointerProperties().apply { id = it } },
            Array(fingers.size) {
                MotionEvent.PointerCoords().apply { x = fingers[it].x; y = fingers[it].y; pressure = 1f }
            },
            0, 0, 1f, 1f, 0, 0, 0, 0,
        )
        checkNotNull(findTextureView(root)).dispatchTouchEvent(event)
        event.recycle()
    }

    private var eventTime = 0L
    private val secondDown =
        MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

    /** Keeps the first two moves of a touch, then hands the rest back, as an interactive ViewNode. */
    private class KeepingNode(engine: Engine) : Node(engine) {
        private var moves = 0
        private var handsBack = false

        override fun onTouchEvent(e: MotionEvent, hitResult: HitResult) = onCapturedTouchEvent(e)

        override fun onCapturedTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> moves = 0
                MotionEvent.ACTION_MOVE -> if (++moves == 3) handsBack = true
            }
            return moves < 3
        }

        override fun takeTouchStreamHandBack() = handsBack.also { handsBack = false }
    }

    private class RecordingManipulator : CameraGestureDetector.CameraManipulator {
        val calls = mutableListOf<String>()

        /** Where each orbit or pan update was, and the two separations of each pinch update. */
        val grabs = mutableListOf<Int>()
        val pinches = mutableListOf<Pair<Float, Float>>()

        /** What the pinches make together: 2 when the fingers doubled their separation. */
        val zoom get() = pinches.fold(1f) { zoom, (from, to) -> zoom * to / from }

        /** The longest way between two points of the same grab, in pixels. */
        var longestGrabStep = 0
        private var grabX = 0

        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            calls += "grabBegin"
            grabX = x
        }
        override fun grabUpdate(x: Int, y: Int) {
            calls += "grabUpdate"
            grabs += x
            longestGrabStep = maxOf(longestGrabStep, abs(x - grabX))
            grabX = x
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
