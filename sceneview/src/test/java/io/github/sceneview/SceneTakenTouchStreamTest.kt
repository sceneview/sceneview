package io.github.sceneview

import android.content.ComponentName
import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.MotionEvent
import android.view.TextureView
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
import io.github.sceneview.environment.Environment
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.GestureDetector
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
 * The touch dispatcher of a composed `SceneView`, when the app's `onTouchEvent` takes the end of a
 * stream the scene's detectors had begun: they are told it is over. A stream they get whole is
 * left exactly as it was. Touches are injected through Compose.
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
    private val manipulator = RecordingManipulator()
    private var takeUp = false

    private fun setScene() {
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
                onTouchEvent = { event, _ -> takeUp && event.actionMasked == MotionEvent.ACTION_UP },
            )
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

    private class RecordingManipulator : CameraGestureDetector.CameraManipulator {
        val calls = mutableListOf<String>()

        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) { calls += "grabBegin" }
        override fun grabUpdate(x: Int, y: Int) { calls += "grabUpdate" }
        override fun grabEnd() { calls += "grabEnd" }
        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) = Unit
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
        override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) { calls += "doubleTapZoom" }
        override fun stopInertia() { calls += "stopInertia" }
    }
}
