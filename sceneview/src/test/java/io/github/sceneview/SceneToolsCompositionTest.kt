package io.github.sceneview

import android.content.ComponentName
import android.graphics.Bitmap
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.Node
import io.github.sceneview.snapshot.ModelSnapshot
import io.github.sceneview.snapshot.ModelSnapshotOptions
import io.github.sceneview.snapshot.ModelThumbnail
import io.github.sceneview.snapshot.ModelThumbnailState
import io.github.sceneview.snapshot.SnapshotKey
import io.github.sceneview.snapshot.SnapshotQueue
import io.github.sceneview.snapshot.SnapshotResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Real Compose measurement, semantics and disposal. Only native Filament work is replaced. */
@OptIn(ExperimentalSceneViewApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.google.android.filament"])
class SceneToolsCompositionTest {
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
    val compose = createComposeRule()

    @Test
    fun `preview and zero size never start a renderer`() {
        compose.setContent {
            Column {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    ModelThumbnail("a.glb", "Chair")
                    ModelThumbnail("b.glb", null, loading = { BasicText("Preview") })
                }
                ModelThumbnail("c.glb", null, Modifier.size(0.dp), onState = { error("zero-sized request") })
            }
        }
        compose.onNodeWithContentDescription("Loading preview").assertExists()
        compose.onNodeWithText("Preview").assertExists()
    }

    @Test
    fun `a reused cell cancels, measures in pixels, reports failure and draws a cache hit`() {
        val renders = mutableListOf<SnapshotKey>()
        val states = mutableListOf<ModelThumbnailState>()
        val image = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888)
        val cache = LruCache<SnapshotKey, Bitmap>(10)
        var cancelled = false
        val queue = SnapshotQueue(cache, { true }, Dispatchers.Main.immediate) { key ->
            renders += key
            when (key.fileLocation) {
                "slow" -> try {
                    awaitCancellation()
                } finally {
                    cancelled = true
                }
                "bad" -> SnapshotResult.Failed("missing file")
                else -> SnapshotResult.Rendered(image, complete = true)
            }
        }
        val renderer = allocateWithoutJni(ModelSnapshot::class.java)
        ReflectionHelpers.setField(renderer, "cache", cache)
        ReflectionHelpers.setField(renderer, "queue", queue)
        var path by mutableStateOf("slow")
        var width by mutableStateOf(80.dp)
        var visible by mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                if (visible) ModelThumbnail(
                    path, "Chair", Modifier.size(width, 40.dp), snapshot = renderer,
                    onState = { states += it },
                    loading = { BasicText("Waiting") },
                    error = { BasicText("Try again") },
                )
            }
        }
        compose.onNodeWithText("Waiting").assertExists()
        assertEquals(SnapshotKey("slow", 160, 80, ModelSnapshotOptions()), renders.single())
        compose.runOnIdle { path = "chair" }
        compose.onNodeWithContentDescription("Chair").assertExists()
        assertTrue(cancelled)
        assertTrue(states.last() is ModelThumbnailState.Ready)
        compose.runOnIdle { path = "bad" }
        compose.onNodeWithContentDescription("Chair").assertDoesNotExist()
        compose.onNodeWithText("Try again").assertExists()
        assertTrue(states.last() is ModelThumbnailState.Failed)
        compose.runOnIdle { path = "chair" }
        compose.onNodeWithContentDescription("Chair").assertExists()
        assertEquals(3, renders.size)
        compose.runOnIdle { width = 90.dp }
        compose.waitForIdle()
        assertEquals(180, renders.last().width)
        compose.runOnIdle { visible = false }
        compose.waitForIdle()
        // The borrowed renderer still belongs to the caller.
        assertEquals(image, cache.get(renders.last()))
    }

    @Test
    @Config(shadows = [SceneComposeParentInterceptionTest.PickingCamera::class, SceneScopeTransformTest.IdentityTransforms::class])
    fun `the overlay stays inside a sized SceneView and sees an already parked graph`() {
        val engine = FilamentWithoutJni.engine()
        val view = View.wrap(1L).apply { viewport = Viewport(0, 0, 200, 200) }
        val renderer = Renderer.wrap(1L, engine)
        val scene = Scene.wrap(1L)
        val camera = object : CameraNode(engine, 1) {
            override val camera = Camera.wrap(1L)
        }
        val paused = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        var show by mutableStateOf(false)
        compose.setContent {
            Column {
                BasicText("Above the scene")
                SceneView(
                    modifier = Modifier.size(200.dp).testTag("scene"),
                    surfaceType = SurfaceType.TextureSurface,
                    engine = engine, view = view, renderer = renderer,
                    scene = scene, environment = Environment(), mainLightNode = null, fillLightNode = null,
                    cameraNode = camera, cameraManipulator = null, lifecycle = paused.lifecycle,
                ) {
                    Node { Node() }
                    if (show) DebugOverlay()
                }
            }
        }
        compose.runOnIdle { show = true }
        val viewport = compose.onNodeWithTag("scene").fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("Nodes: 2").fetchSemanticsNode().boundsInRoot
        assertTrue(viewport.contains(label.center))
        compose.onNodeWithText("FPS: idle").assertExists()
    }

    @Test
    fun `the scope overlay counts descendants, ignores unpresented ticks and unregisters`() {
        val gate = FrameRateGate()
        val activity = SceneFrameActivity()
        val engine = FilamentWithoutJni.engine()
        val scope = SceneScope(
            engine, allocateWithoutJni(ModelLoader::class.java), allocateWithoutJni(MaterialLoader::class.java),
            allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf(),
        )
        val parent = Node(engine)
        activity.setRoots(listOf(parent))
        var show by mutableStateOf(true)
        compose.setContent {
            ProvideSceneStats(gate, activity) {
                if (show) scope.DebugOverlay()
            }
        }
        compose.onNodeWithText("Nodes: 1").assertExists()
        compose.runOnIdle {
            gate.shouldRender(false, 1L)
            parent.addChildNode(Node(engine))
        }
        compose.onNodeWithText("FPS: idle").assertExists()
        compose.runOnIdle { gate.didRender(1L) }
        compose.onNodeWithText("Nodes: 2").assertExists()
        compose.onNodeWithText("FPS: idle").assertDoesNotExist()
        assertFalse(gate.isDirty)
        compose.runOnIdle { show = false }
        compose.waitForIdle()
        assertNull(gate.debugMeter)
        activity.clear()
    }
}
