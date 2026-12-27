package io.github.sceneview

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Scene
import io.github.sceneview.collision.HitResult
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
        SceneScopeTransformTest.IdentityTransforms::class,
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
    private val camera = object : CameraNode(engine, 1) {
        override var worldPosition = Position(z = 2f)
    }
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

    private fun TestScope.panels(
        manager: ViewNode.WindowManager? = null,
        rootZ: Float = 0f,
        content: @Composable SceneScope.() -> Unit,
    ) {
        // Keep real Android UI and windows, but give each test its own Compose frame clock.
        clock = HeadlessComposition(this) {
            root.setParentCompositionContext(rememberCompositionContext())
        }
        root.setContent {
            ProvideViewNodeHost(manager, lifecycle, camera, rootZ) { scope.content() }
        }
        frame()
    }

    @Test
    fun `a late first panel starts one window and the last panel releases it`() = runTest {
        var count by mutableStateOf(0)
        lateinit var first: ViewNode
        lateinit var second: ViewNode
        panels(rootZ = -1f) {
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
        assertEquals(-1f, first.position.z, 0f)
        assertEquals(0f, second.position.z, 0f)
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
        assertFalse(manager.layout.isAttachedToWindow)
        assertEquals(0, lifecycle.observerCount)
        // The stream can still be sampling these surfaces until the engine queue drains (#3734).
        assertTrue(first.surface.isValid)
        EngineDestroyQueue.of(engine).drainAll()
        assertFalse(first.surface.isValid)
        assertFalse(second.surface.isValid)
    }

    @Test
    fun `a picked tap on the panel reaches the Compose button`() = runTest {
        var clicks = 0
        panels {
            ViewNode { Button(onClick = { clicks++ }) { Text("Use gold") } }
        }
        val panel = scope._nodes.single() as ViewNode
        panel.onAddedToScene(scene)
        frame()
        val hit = HitResult(panel) // Center of the quad, looking down -Z.
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, 0f, 0f, 0)
            try {
                assertTrue(panel.onTouchEvent(event, hit))
            } finally {
                event.recycle()
            }
            frame()
        }
        assertEquals(1, clicks)
    }

    @Test
    fun `a panel observes live theme and local changes and keeps its size next to a larger panel`() = runTest {
        val label = compositionLocalOf { "fallback" }
        var color by mutableStateOf(Color.Red)
        var density by mutableStateOf(2f)
        var title by mutableStateOf("Gold")
        var observed = ""
        var disposed = 0
        lateinit var card: ViewNode
        lateinit var sibling: ViewNode
        panels {
            MaterialTheme(colorScheme = lightColorScheme(primary = color)) {
                CompositionLocalProvider(label provides title, LocalDensity provides Density(density)) {
                    val text = title
                    ViewNode(scale = Scale(0.5f), apply = { card = this }) {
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
        assertEquals(160, card.layout.width)
        assertEquals(200, sibling.layout.width)
        assertEquals(0.32f, card.geometry.size.x, 0.001f)
        assertEquals(0.5f, card.scale.x, 0.001f)

        color = Color.Blue
        title = "Blue"
        density = 3f
        frame()
        assertSame(original, card)
        assertEquals("Blue Blue ${Color.Blue}", observed)
        assertEquals(240, card.layout.width)
        assertEquals(0.32f, card.geometry.size.x, 0.001f)
        assertEquals(0, disposed)
        root.disposeComposition()
        assertEquals(1, disposed)
    }

    @Test
    fun `the scene lends a manager and an explicit node keeps its own defaults`() = runTest {
        val shared = ViewNode.WindowManager(activity)
        val separate = ViewNode.WindowManager(activity)
        lateinit var automatic: ViewNode
        lateinit var manual: ViewNode
        var facing by mutableStateOf(true)
        try {
            panels(shared, rootZ = -1f) {
                CompositionLocalProvider(LocalDensity provides Density(3f)) {
                    ViewNode(apply = { automatic = this }) {}
                    ViewNode(separate, apply = { manual = this }) {}
                    ViewNode(
                        rotation = Rotation(y = 30f),
                        cameraPositionProvider = if (facing) ({ camera.worldPosition }) else null,
                    ) {}
                }
            }
            assertSame(shared, automatic.windowManager)
            assertSame(separate, manual.windowManager)
            assertTrue(shared.layout.isAttachedToWindow)
            assertFalse(separate.layout.isAttachedToWindow)
            assertEquals(750f, automatic.pxPerUnits, 0f)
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
