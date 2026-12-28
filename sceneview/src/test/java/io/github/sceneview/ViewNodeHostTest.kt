package io.github.sceneview

import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.Space
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.doOnDetach
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.distance
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.NodeMaterialTest
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.node.ViewNode
import io.github.sceneview.testing.HeadlessComposition
import java.time.Duration
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Real Compose windows and DSL nodes. Only Filament's native side is replaced. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SplatNodeSizeTest.KeptTransforms::class,
        TextNodeTextureUpdateTest.GpuTextures::class,
        TextNodeTextureUpdateTest.GpuUploads::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuSamplers::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
        NodeMaterialTest.Streams::class,
    ],
)
class ViewNodeHostTest {
    private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    private val activity = controller.get()
    private val root = ComposeView(activity).also(activity::setContentView)
    private val engine = FilamentWithoutJni.engine()
    private val loader = MaterialLoader(engine, activity).also(FilamentWithoutJni::installFallbackMaterial)
    private val scene = Scene.wrap(1L)
    private val scope = SceneScope(
        engine, allocateWithoutJni(ModelLoader::class.java), loader,
        allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf(),
    )
    private val camera = object : CameraNode(engine, TextNodeTextureUpdateTest.Gpu.entity()) {
        override val camera = Camera.wrap(1L)
    }.apply { worldPosition = Position(z = 2f) }
    private var tracking = false
    private var session = Any()
    private val owner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }
    private val lifecycle = owner.lifecycle.apply { currentState = Lifecycle.State.RESUMED }
    private lateinit var clock: HeadlessComposition

    private fun frame() {
        // Drive the caller, then the panel it updates. Android traversals measure each window.
        repeat(2) {
            clock.frame()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        }
    }

    @After
    fun dispose() {
        root.disposeComposition()
        if (::clock.isInitialized) clock.dispose()
        EngineDestroyQueue.of(engine).drainAll()
        controller.pause().stop().destroy()
    }

    private fun TestScope.compose(content: @Composable () -> Unit) {
        // Keep real Android UI and windows, but give each test its own Compose frame clock.
        clock = HeadlessComposition(this) {
            root.setParentCompositionContext(rememberCompositionContext())
        }
        root.setContent(content)
        frame()
    }

    private fun TestScope.panels(
        manager: ViewNode.WindowManager? = null,
        ar: Boolean = false,
        content: @Composable SceneScope.() -> Unit,
    ) = compose {
        val trackedSession: (() -> Any?)? = if (ar) ({ session.takeIf { tracking } }) else null
        ProvideViewNodeHost(manager, lifecycle, camera, trackedSession) { scope.content() }
    }

    @Test
    fun `a late first panel opens a window that stays until pause even when empty`() = runTest {
        var count by mutableStateOf(0)
        lateinit var first: ViewNode
        lateinit var second: ViewNode
        panels(ar = true) {
            if (count > 0) ViewNode(apply = { first = this }) {}
            if (count > 1) Node { ViewNode(apply = { second = this }) {} }
        }
        assertEquals(0, lifecycle.observerCount)
        count = 2
        frame()
        val manager = first.windowManager
        assertSame(manager, second.windowManager)
        assertEquals(1, lifecycle.observerCount)
        assertTrue(manager.layout.isAttachedToWindow)
        assertFalse(first.isVisible)
        assertTrue(second.isVisible)
        assertEquals(Position(0f), second.position)
        assertEquals(camera.worldPosition, second.cameraPositionProvider?.invoke())
        camera.worldPosition = Position(x = 3f)
        assertEquals(camera.worldPosition, first.cameraPositionProvider?.invoke())

        lifecycle.currentState = Lifecycle.State.STARTED
        frame()
        assertFalse(manager.layout.isAttachedToWindow)
        lifecycle.currentState = Lifecycle.State.RESUMED
        frame()
        assertTrue(manager.layout.isAttachedToWindow)
        count = 1
        frame()
        assertTrue(second.isDestroyed)
        assertTrue(manager.layout.isAttachedToWindow)
        count = 0
        frame()
        assertTrue(first.isDestroyed)
        assertTrue(manager.layout.isAttachedToWindow)
        // The stream can still be sampling these surfaces until the engine queue drains (#3734).
        assertTrue(first.surface.isValid)
        EngineDestroyQueue.of(engine).drainAll()
        assertFalse(first.surface.isValid)
        assertFalse(second.surface.isValid)

        lifecycle.currentState = Lifecycle.State.STARTED
        frame()
        assertFalse(manager.layout.isAttachedToWindow)
        lifecycle.currentState = Lifecycle.State.RESUMED
        frame()
        assertFalse(manager.layout.isAttachedToWindow)
        count = 1
        frame()
        assertTrue(manager.layout.isAttachedToWindow)

        // Navigate away. Disposing an attached ComposeView alone lets it recompose on measure.
        root.setContent {}
        frame()
        assertTrue(first.isDestroyed)
        assertFalse(manager.layout.isAttachedToWindow)
        assertEquals(0, lifecycle.observerCount)
    }

    @Test
    fun `replacing the only panel keeps the same attached window`() = runTest {
        var showFirst by mutableStateOf(true)
        panels {
            if (showFirst) ViewNode { Text("First") } else ViewNode { Text("Second") }
        }
        val first = scope._nodes.single() as ViewNode
        val window = first.windowManager.layout
        assertTrue(window.isAttachedToWindow)
        var detached = false
        window.doOnDetach { detached = true }
        showFirst = false
        frame()
        assertTrue(first.isDestroyed)
        assertSame(window, (scope._nodes.single() as ViewNode).windowManager.layout)
        assertTrue(window.isAttachedToWindow)
        assertFalse(detached)
    }

    @Test
    fun `SceneView attaches its panel and a picked tap reaches the Compose button`() = runTest {
        val view = View.wrap(1L).apply { viewport = Viewport(0, 0, 200, 200) }
        val renderer = Renderer.wrap(1L, engine)
        val collisions = CollisionSystem(view)
        var clicks = 0
        lateinit var panel: ViewNode
        compose {
            SceneView(
                modifier = Modifier.size(200.dp),
                surfaceType = SurfaceType.TextureSurface,
                engine = engine, view = view, renderer = renderer,
                scene = scene, environment = Environment(), materialLoader = loader,
                mainLightNode = null, fillLightNode = null,
                cameraNode = camera, cameraManipulator = null, collisionSystem = collisions,
                lifecycle = lifecycle,
            ) {
                ViewNode(apply = { panel = this }) {
                    Button(onClick = { clicks++ }) { Text("Use gold") }
                }
            }
        }
        assertTrue(panel.layout.isAttachedToWindow)
        assertTrue(panel.isVisible)
        assertEquals(Position(0f), panel.position)
        assertEquals(camera.worldPosition, panel.cameraPositionProvider?.invoke())
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            assertTrue(panel.sendTouch(action, downTime))
            frame()
        }
        assertEquals(1, clicks)
    }

    private fun ViewNode.sendTouch(action: Int, downTime: Long, outside: Boolean = false): Boolean {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 0f, 0f, 0)
        return try {
            // Hit the center of the quad looking down -Z, or move off it after a press.
            if (outside) onCapturedTouchEvent(event) else onTouchEvent(event, HitResult(this))
        } finally {
            event.recycle()
        }
    }

    @Test
    fun `a press and its release refresh the panel without child invalidations then stop`() = runTest {
        var copies = 0
        panels {
            ViewNode { Box(Modifier.size(48.dp).drawBehind { copies++ }) }
        }
        val panel = scope._nodes.single() as ViewNode
        // Consume touches without scheduling any redraws, as with a render-thread animation.
        panel.layout.setOnTouchListener { _, _ -> true }
        panel.onAddedToScene(scene)
        frame()

        // Robolectric measures the off-screen window but skips its draw traversals.
        // Draw only when the panel actually asks for another copy.
        val looper = shadowOf(Looper.getMainLooper())
        val layout = shadowOf(panel.layout)
        layout.clearWasInvalidated()
        val canvas = Canvas()
        fun copiedAfter(ms: Long): Boolean {
            val before = copies
            looper.idleFor(Duration.ofMillis(ms))
            if (layout.wasInvalidated()) {
                layout.clearWasInvalidated()
                panel.layout.draw(canvas)
            }
            return copies > before
        }

        var downTime = 0L
        fun expectFeedback(action: Int, outside: Boolean = false) {
            if (action == MotionEvent.ACTION_DOWN) downTime = SystemClock.uptimeMillis()
            assertTrue(panel.sendTouch(action, downTime, outside))
            assertTrue("Start copying within two frames", copiedAfter(32))
            assertTrue("Follow the animation without child invalidations", copiedAfter(500))
            assertTrue("Copy the settled state even on a slow frame", copiedAfter(200))
            assertFalse("Stop drawing at rest", copiedAfter(300))
        }

        expectFeedback(MotionEvent.ACTION_DOWN)
        assertTrue(panel.sendTouch(MotionEvent.ACTION_MOVE, downTime))
        assertFalse("A move alone does not restart the ripple", copiedAfter(32))
        expectFeedback(MotionEvent.ACTION_UP)
        expectFeedback(MotionEvent.ACTION_DOWN)
        expectFeedback(MotionEvent.ACTION_MOVE, outside = true) // The forwarder sends ACTION_CANCEL.
    }

    @Test
    fun `a panel observes live theme and local changes and keeps its size next to a larger panel`() = runTest {
        val label = compositionLocalOf { "fallback" }
        var color by mutableStateOf(Color.Red)
        var density by mutableStateOf(2f)
        var direction by mutableStateOf(LayoutDirection.Rtl)
        var observedDirection: LayoutDirection? = null
        var title by mutableStateOf("Gold")
        var observed = ""
        var disposed = 0
        lateinit var card: ViewNode
        lateinit var sibling: ViewNode
        panels {
            MaterialTheme(colorScheme = lightColorScheme(primary = color)) {
                CompositionLocalProvider(
                    label provides title,
                    LocalDensity provides Density(density),
                    LocalLayoutDirection provides direction,
                ) {
                    val text = title
                    ViewNode(scale = Scale(0.5f), apply = { card = this }) {
                        observedDirection = LocalLayoutDirection.current
                        observed = "$text ${label.current} ${MaterialTheme.colorScheme.primary}"
                        DisposableEffect(Unit) { onDispose { disposed++ } }
                        Box(Modifier.size(80.dp, 40.dp))
                    }
                    ViewNode(apply = { sibling = this }) { Box(Modifier.size(100.dp, 60.dp)) }
                }
            }
        }
        val original = card
        card.onAddedToScene(scene)
        sibling.onAddedToScene(scene)
        frame()
        assertEquals("Gold Gold ${Color.Red}", observed)
        assertEquals(LayoutDirection.Rtl, observedDirection)
        assertEquals(160, card.layout.width)
        assertEquals(200, sibling.layout.width)
        assertEquals(0.32f, card.geometry.size.x, 0.001f)
        assertEquals(0.5f, card.scale.x, 0.001f)

        color = Color.Blue
        title = "Blue"
        direction = LayoutDirection.Ltr
        density = 3f
        frame()
        assertSame(original, card)
        assertEquals("Blue Blue ${Color.Blue}", observed)
        assertEquals(LayoutDirection.Ltr, observedDirection)
        assertEquals(240, card.layout.width)
        assertEquals(0.32f, card.geometry.size.x, 0.001f)
        assertEquals(0, disposed)
        root.disposeComposition()
        assertEquals(1, disposed)
    }

    @Test
    fun `a pixel scale set in apply survives density changes`() = runTest {
        var density by mutableStateOf(2f)
        panels {
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                ViewNode(apply = { pxPerUnits = 500f }) {}
                ViewNode(apply = { pxPerUnits = 250f }) {}
            }
        }
        val cards = scope._nodes.map { it as ViewNode }
        assertEquals(listOf(500f, 250f), cards.map { it.pxPerUnits })
        density = 3f
        frame()
        assertEquals(listOf(500f, 250f), cards.map { it.pxPerUnits })
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun `AR measures root and child panels at 600 dp per meter even before tracking`() = runTest {
        var density by mutableStateOf(2f)
        lateinit var rootPanel: ViewNode
        lateinit var child: ViewNode
        lateinit var custom: ViewNode
        var initialPixelsPerMeter = 0f
        panels(ar = true) {
            CompositionLocalProvider(LocalDensity provides Density(density)) {
                ViewNode(apply = {
                    rootPanel = this
                    initialPixelsPerMeter = pxPerUnits
                }) { Box(Modifier.size(300.dp, 48.dp)) }
                Node {
                    ViewNode(apply = { child = this }) { Box(Modifier.size(48.dp)) }
                    ViewNode(apply = {
                        custom = this
                        pxPerUnits = 1200f
                    }) {}
                }
            }
        }
        rootPanel.onAddedToScene(scene)
        child.onAddedToScene(scene)
        frame()
        assertEquals(0.5f, rootPanel.geometry.size.x, 0.001f)
        assertEquals(0.08f, child.geometry.size.x, 0.001f)
        assertEquals(1200f, initialPixelsPerMeter, 0f)
        density = 3f
        frame()
        assertEquals(0.5f, rootPanel.geometry.size.x, 0.001f)
        assertEquals(0.08f, child.geometry.size.x, 0.001f)
        assertEquals(1200f, custom.pxPerUnits, 0f)
    }

    @Test
    fun `rotation alone fixes the panel even as the camera moves`() = runTest {
        panels { ViewNode(rotation = Rotation(y = 30f)) {} }
        val panel = scope._nodes.single() as ViewNode
        assertNull(panel.cameraPositionProvider)
        camera.worldPosition = Position(x = 3f)
        panel.onFrame(1L)
        assertEquals(30f, panel.rotation.y, 0.001f)
    }

    @Test
    fun `clearing a fixed rotation lets the same panel follow its custom target again`() = runTest {
        val target = Position(x = 3f)
        var fixed by mutableStateOf<Rotation?>(null)
        panels { ViewNode(rotation = fixed, cameraPositionProvider = { target }) {} }
        val panel = scope._nodes.single() as ViewNode
        assertSame(target, panel.cameraPositionProvider?.invoke())
        fixed = Rotation(y = 30f)
        frame()
        assertNull(panel.cameraPositionProvider)
        assertEquals(30f, panel.rotation.y, 0.001f)
        fixed = Rotation(x = 0f)
        frame()
        assertNull(panel.cameraPositionProvider)
        assertEquals(0f, panel.rotation.y, 0.001f)
        fixed = null
        frame()
        assertSame(panel, scope._nodes.single())
        assertSame(target, panel.cameraPositionProvider?.invoke())
    }

    @Test
    fun `an AR root panel appears where the camera points and keeps its position across tracking loss`() = runTest {
        panels(ar = true) { ViewNode {} }
        val panel = scope._nodes.single() as ViewNode
        val dispatch = SceneFrameDispatch()
        val nodes = scope._nodes.toList()
        assertFalse(panel.isVisible)
        dispatch.dispatch(nodes, 1L)
        assertFalse(panel.isVisible)

        camera.worldPosition = Position(2f, 1.5f, 3f)
        camera.worldQuaternion = Quaternion.fromEuler(Rotation(x = -41f))
        tracking = true
        dispatch.dispatch(nodes, 2L)
        assertTrue(panel.isVisible)
        // The camera looks along -Z and the panel faces along +Z, already on this frame.
        val panelInCamera = camera.getLocalPosition(panel.worldPosition)
        val cameraInPanel = panel.getLocalPosition(camera.worldPosition)
        assertEquals(0f, distance(Position(z = -1f), panelInCamera), 1e-4f)
        assertEquals(0f, distance(Position(z = 1f), cameraInPanel), 1e-4f)
        val placed = panel.position.copy()

        camera.worldPosition = Position(x = 4f)
        camera.worldQuaternion = Quaternion()
        dispatch.dispatch(nodes, 3L)
        assertEquals(placed, panel.position)
        tracking = false
        dispatch.dispatch(nodes, 4L)
        assertFalse(panel.isVisible)
        tracking = true
        dispatch.dispatch(nodes, 5L)
        assertTrue(panel.isVisible)
        assertEquals(placed, panel.position)
    }

    @Test
    fun `an AR root panel is placed again in the world of a new session`() = runTest {
        panels(ar = true) {
            ViewNode {}
            ViewNode(position = Position(z = -2f)) {}
        }
        val nodes = scope._nodes.toList()
        val dispatch = SceneFrameDispatch()
        tracking = true
        dispatch.dispatch(nodes, 1L)
        assertEquals(Position(z = 1f), nodes[0].position)

        // A fatal error closes the session. The retry opens one with its own world origin.
        tracking = false
        session = Any()
        camera.worldPosition = Position(x = 4f)
        dispatch.dispatch(nodes, 2L)
        assertFalse(nodes[0].isVisible)
        assertEquals(Position(z = 1f), nodes[0].position)
        tracking = true
        dispatch.dispatch(nodes, 3L)
        assertTrue(nodes[0].isVisible)
        assertEquals(Position(x = 4f, z = -1f), nodes[0].position)
        camera.worldPosition = Position(x = 5f)
        dispatch.dispatch(nodes, 4L)
        assertEquals(Position(x = 4f, z = -1f), nodes[0].position)
        assertEquals(Position(z = -2f), nodes[1].position)
    }

    @Test
    fun `late and returning AR panels each use their own first visible frame`() = runTest {
        var show by mutableStateOf(false)
        var visible by mutableStateOf(false)
        tracking = true
        panels(ar = true) {
            ViewNode {}
            if (show) ViewNode(isVisible = visible, rotation = Rotation(y = 30f)) {}
        }
        val first = scope._nodes.single() as ViewNode
        first.onFrame(1L)
        assertEquals(Position(z = 1f), first.position)
        show = true
        frame()
        val late = scope._nodes.last() as ViewNode
        late.onFrame(2L)
        assertFalse(late.isVisible)
        camera.worldPosition = Position(x = 3f)
        visible = true
        frame()
        late.onFrame(3L)
        assertTrue(late.isVisible)
        assertEquals(Position(x = 3f, z = -1f), late.position)
        assertEquals(30f, late.rotation.y, 0.001f)
        show = false
        frame()
        assertTrue(late.isDestroyed)
        camera.worldPosition = Position(x = 5f)
        show = true
        frame()
        val returned = scope._nodes.last() as ViewNode
        returned.onFrame(4L)
        first.onFrame(4L)
        assertEquals(Position(x = 5f, z = -1f), returned.position)
        assertEquals(Position(z = 1f), first.position)
    }

    @Test
    fun `an explicit position cancels pending AR placement even for the old default coordinates`() = runTest {
        var position by mutableStateOf<Position?>(null)
        panels(ar = true) { ViewNode(position = position) {} }
        val panel = scope._nodes.single() as ViewNode
        assertFalse(panel.isVisible)
        position = Position(z = -1f)
        frame()
        assertSame(panel, scope._nodes.single())
        assertTrue(panel.isVisible)
        tracking = true
        panel.onFrame(1L)
        assertEquals(Position(z = -1f), panel.position)
        position = Position(0f)
        frame()
        panel.onFrame(2L)
        assertEquals(Position(0f), panel.position)
    }

    @Test
    fun `a supplied AR position is absolute at the root and local under a node`() = runTest {
        panels(ar = true) {
            ViewNode(position = Position(y = 0.2f, z = -1f)) {}
            ViewNode(position = Position(y = 0.2f, z = 0f)) {}
            Node { ViewNode(position = Position(y = 0.2f)) {} }
        }
        assertEquals(Position(y = 0.2f, z = -1f), scope._nodes[0].position)
        assertEquals(Position(y = 0.2f), scope._nodes[1].position)
        assertEquals(Position(y = 0.2f), scope._nodes[2].childNodes.single().position)
    }

    @Test
    fun `a window shared by two scenes stays until the last one pauses or leaves`() = runTest {
        val shared = ViewNode.WindowManager(activity)
        val other = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        other.lifecycle.currentState = Lifecycle.State.RESUMED
        var showFirst by mutableStateOf(true)
        var showSecond by mutableStateOf(true)
        try {
            compose {
                if (showFirst) {
                    ProvideViewNodeHost(shared, lifecycle, camera) { scope.ViewNode {} }
                }
                if (showSecond) {
                    ProvideViewNodeHost(shared, other.lifecycle, camera) { scope.ViewNode {} }
                }
            }
            assertTrue(shared.layout.isAttachedToWindow)
            var detached = false
            shared.layout.doOnDetach { detached = true }

            lifecycle.currentState = Lifecycle.State.STARTED
            frame()
            assertFalse("The second scene still draws its panel", detached)
            lifecycle.currentState = Lifecycle.State.RESUMED
            frame()
            showSecond = false
            frame()
            assertFalse("The first scene still draws its panel", detached)
            assertTrue(shared.layout.isAttachedToWindow)

            showSecond = true
            frame()
            lifecycle.currentState = Lifecycle.State.STARTED
            other.lifecycle.currentState = Lifecycle.State.STARTED
            frame()
            assertTrue("Every scene is paused", detached)
            assertFalse(shared.layout.isAttachedToWindow)
            other.lifecycle.currentState = Lifecycle.State.RESUMED
            frame()
            assertTrue(shared.layout.isAttachedToWindow)
            // The first scene is still paused. It must not take the window with it.
            showFirst = false
            frame()
            assertTrue(shared.layout.isAttachedToWindow)
            showSecond = false
            frame()
            assertFalse(shared.layout.isAttachedToWindow)
        } finally {
            shared.destroy()
        }
    }

    @Test
    fun `a scene whose view attaches late does not take the shared window away when it leaves`() = runTest {
        val shared = ViewNode.WindowManager(activity)
        val window = FrameLayout(activity).also(activity::setContentView)
        val first = Space(activity).also(window::addView)
        val late = Space(activity)
        val looper = shadowOf(Looper.getMainLooper())
        try {
            shared.resume(owner = "first", first)
            looper.idle()
            assertTrue(shared.layout.isAttachedToWindow)
            shared.resume(owner = "late", late)
            window.addView(late)
            looper.idle()
            window.removeView(late)
            looper.idle()
            assertTrue(shared.layout.isAttachedToWindow)
            shared.pause(owner = "late")
            looper.idle()
            assertTrue(shared.layout.isAttachedToWindow)
            shared.pause(owner = "first")
            looper.idle()
            assertFalse(shared.layout.isAttachedToWindow)

            // A view that is ready attaches the window, even if a later one never does.
            shared.resume(owner = "first", first)
            shared.resume(owner = "late", late)
            looper.idle()
            assertTrue(shared.layout.isAttachedToWindow)
            shared.pause()

            // None is ready: the first one in a window attaches it, whichever scene came last.
            window.removeView(first)
            looper.idle()
            shared.resume(owner = "first", first)
            shared.resume(owner = "late", late)
            looper.idle()
            assertFalse(shared.layout.isAttachedToWindow)
            window.addView(first)
            looper.idle()
            assertTrue(shared.layout.isAttachedToWindow)
        } finally {
            shared.destroy()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun `closing an AR scene leaves the old panels of a 3D scene their window`() = runTest {
        // An app that moves to 4.87 one scene at a time: only the AR scene is given the manager.
        lateinit var manager: ViewNode.WindowManager
        var showAR by mutableStateOf(true)
        var copies = 0
        compose {
            manager = rememberViewNodeManager()
            ProvideViewNodeHost(null, lifecycle, camera) {
                scope.ViewNode(windowManager = manager) {
                    Box(Modifier.size(48.dp).drawBehind { copies++ })
                }
            }
            if (showAR) ProvideViewNodeHost(manager, lifecycle, camera, { session }) {}
        }
        val panel = scope._nodes.single() as ViewNode
        panel.onAddedToScene(scene)
        frame()
        assertTrue(manager.layout.isAttachedToWindow)
        var detached = false
        manager.layout.doOnDetach { detached = true }
        showAR = false
        frame()
        panel.layout.draw(Canvas())
        assertTrue("The 3D panel still copies its UI", copies > 0)
        assertFalse(detached)

        // The activity stops: the manager detaches its window, as it always did.
        controller.pause()
        frame()
        assertFalse(detached)
        controller.stop()
        frame()
        assertTrue(detached)
        controller.start().resume()
        frame()
        assertTrue(manager.layout.isAttachedToWindow)
    }

    @Test
    fun `a pause by the app detaches the window until the next resume`() = runTest {
        val shared = ViewNode.WindowManager(activity)
        var showFirst by mutableStateOf(true)
        try {
            compose {
                if (showFirst) ProvideViewNodeHost(shared, lifecycle, camera) { scope.ViewNode {} }
                ProvideViewNodeHost(shared, lifecycle, camera) { scope.ViewNode {} }
            }
            assertTrue(shared.layout.isAttachedToWindow)
            shared.pause()
            frame()
            assertFalse(shared.layout.isAttachedToWindow)
            // A scene that leaves meanwhile must not bring the window back.
            showFirst = false
            frame()
            assertFalse(shared.layout.isAttachedToWindow)
            shared.resume(root)
            frame()
            assertTrue(shared.layout.isAttachedToWindow)
        } finally {
            shared.destroy()
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun `the scene lends a manager and an explicit node keeps its own defaults`() = runTest {
        val shared = ViewNode.WindowManager(activity)
        val separate = ViewNode.WindowManager(activity)
        lateinit var automatic: ViewNode
        lateinit var manual: ViewNode
        var facing by mutableStateOf(true)
        try {
            panels(shared, ar = true) {
                CompositionLocalProvider(LocalDensity provides Density(3f)) {
                    ViewNode(apply = { automatic = this }) {}
                    ViewNode(separate, apply = { manual = this }) {}
                    ViewNode(
                        windowManager = separate,
                        rotation = Rotation(y = 30f),
                        cameraPositionProvider = if (facing) ({ camera.worldPosition }) else null,
                    ) {}
                }
            }
            assertSame(shared, automatic.windowManager)
            assertSame(separate, manual.windowManager)
            assertTrue(shared.layout.isAttachedToWindow)
            assertFalse(separate.layout.isAttachedToWindow)
            assertEquals(1800f, automatic.pxPerUnits, 0f)
            assertEquals(250f, manual.pxPerUnits, 0f)
            assertEquals(0f, manual.position.z, 0f)
            assertNull(manual.cameraPositionProvider)
            val unlit = loader.createViewInstance(automatic.texture, unlit = true)
            val lit = loader.createViewInstance(manual.texture, unlit = false)
            assertSame(unlit.materialOrNull, automatic.materialInstance.materialOrNull)
            assertSame(lit.materialOrNull, manual.materialInstance.materialOrNull)
            loader.destroyMaterialInstance(unlit)
            loader.destroyMaterialInstance(lit)

            val turning = scope._nodes.last() as ViewNode
            assertEquals(camera.worldPosition, turning.cameraPositionProvider?.invoke())
            facing = false
            frame()
            assertSame(turning, scope._nodes.last())
            assertNull(turning.cameraPositionProvider)
            assertEquals(30f, turning.rotation.y, 0.001f)
            // Navigate away from the scene while the caller's ComposeView stays attached.
            root.setContent {}
            frame()
            assertEquals(0, lifecycle.observerCount)
            assertTrue(automatic.isDestroyed)
            assertTrue(manual.isDestroyed)
            assertFalse(shared.layout.isAttachedToWindow)
            shared.resume(root)
            frame()
            assertTrue("the caller can reuse its window", shared.layout.isAttachedToWindow)
        } finally {
            separate.destroy()
            shared.destroy()
        }
    }
}
