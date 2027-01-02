package io.github.sceneview

import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.MotionEvent
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.ResourceLoader
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.testing.HeadlessComposition
import io.github.sceneview.utils.GlRenderer
import io.github.sceneview.utils.OpenGL
import java.time.Duration
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowTrace

/** Drive the real Compose loop, including frames requested without presenting anything. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneComposeParentInterceptionTest.PickingCamera::class,
        SceneScopeTransformTest.IdentityTransforms::class,
        SceneRendererResizeTest.WindowEngine::class,
        SceneRenderLoopTest.TextureLoader::class,
        HotspotPresentationTest.Frames::class,
    ],
)
class SceneRenderLoopTest {
    private class Host(state: Lifecycle.State) : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = state }
    }

    private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    private val root = ComposeView(controller.get()).also(controller.get()::setContentView)
    private val engine = FilamentWithoutJni.engine()
    private val queue = EngineDestroyQueue.of(engine)
    private var scene by mutableStateOf(Scene.wrap(1L))
    private val instance = FilamentWithoutJni.modelInstance(engine)
    private val camera = object : CameraNode(engine, 1) { override val camera = Camera.wrap(1L) }
    private var view by mutableStateOf(newView(1L))
    private var renderer by mutableStateOf(Renderer.wrap(1L, engine))
    private var host by mutableStateOf(Host(Lifecycle.State.RESUMED))
    private var nodesCreated = 0
    private var presented = 0
    private var animationFrames = 0
    private lateinit var clock: HeadlessComposition
    private val buffers = mutableListOf<SurfaceTexture>()
    private val texture get() = root.descendants.filterIsInstance<TextureView>().single()

    private var keepsAwake by mutableStateOf(true)
    private var showsSecond by mutableStateOf(false)
    private var modelLoader by mutableStateOf<ModelLoader?>(null)
    private var frameRatePolicy by mutableStateOf<FrameRatePolicy>(FrameRatePolicy.OnDemand())
    private var adaptiveSavings by mutableStateOf<AdaptiveSavings?>(AdaptiveSavings(0.5f))
    private val second by lazy { FilamentWithoutJni.modelInstance(engine) }

    private fun newView(id: Long) = View.wrap(id).apply { viewport = Viewport(0, 0, 200, 200) }

    private fun TestScope.installClock(quality: RenderQuality) {
        clock = HeadlessComposition(this) {
            CompositionLocalProvider(
                LocalRenderQuality provides quality,
                LocalAdaptiveSavings provides adaptiveSavings,
            ) {
                root.setParentCompositionContext(rememberCompositionContext())
            }
        }
    }

    @OptIn(ExperimentalSceneViewApi::class)
    private fun TestScope.compose(quality: RenderQuality = RenderQuality.Default) {
        installClock(quality)
        root.setContent {
            SceneView(
                modifier = Modifier.size(200.dp), surfaceType = SurfaceType.TextureSurface,
                engine = engine, view = view, renderer = renderer, scene = scene,
                environment = Environment(), mainLightNode = null, fillLightNode = null,
                cameraNode = camera, cameraManipulator = null, lifecycle = host.lifecycle,
                frameRatePolicy = frameRatePolicy,
                modelLoader = modelLoader ?: rememberModelLoader(engine),
                autoCenterContent = keepsAwake,
                onAnimationFrame = if (keepsAwake) ({ animationFrames++ }) else null,
                onFrame = { presented++ },
            ) {
                ModelNode(modelInstance = instance, apply = { nodesCreated++ })
                if (showsSecond) ModelNode(modelInstance = second)
            }
        }
        frames()
    }

    @Test
    @Config(shadows = [
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
    ])
    fun anImmediateSurfaceGetsTheCubeEvenWhenTwoFramesQueueBeforeTheFirstFinishes() = runTest {
        val backend = Shadow.extract<HotspotPresentationTest.Frames>(renderer)
        lateinit var cube: CubeNode
        installClock(RenderQuality.Default)
        root.setContent {
            SceneView(
                modifier = Modifier.size(200.dp), surfaceType = SurfaceType.TextureSurface,
                engine = engine, view = view, renderer = renderer, scene = scene,
                environment = Environment(), mainLightNode = null, fillLightNode = null,
                cameraNode = camera, cameraManipulator = null, lifecycle = host.lifecycle,
                onFrame = {
                    assertTrue(view.scene === scene && cube.attachedScene === scene)
                    if (++presented == 2) {
                        // Filament checks the fence of frame N-2 before accepting frame N.
                        backend.behind = true
                        backend.accept = false
                    }
                },
            ) {
                CubeNode(apply = { cube = this })
            }
        }
        // No intervening clock tick to give the node collector a head start.
        attach()
        frames(5, nanos = 1_000_000_000L)
        assertEquals(2, presented)
        assertTrue(RenderedFrames.of(view)!!.isGpuBehind)
        assertTrue(RenderedFrames.isAnyGpuBehind())
        assertTrue(clock.hasFrameAwaiters)

        backend.behind = false
        backend.accept = true
        frames()
        assertFalse(RenderedFrames.isAnyGpuBehind())
        assertTrue(presented > 2)
        assertFalse(clock.hasFrameAwaiters)
    }

    private fun frames(count: Int = 4, nanos: Long = 1L) = repeat(count) {
        clock.frame(nanos)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }

    private fun attach() {
        val surface = SurfaceTexture(0).also { buffers += it }
        texture.setSurfaceTexture(surface)
        texture.surfaceTextureListener!!.onSurfaceTextureAvailable(surface, 200, 200)
        frames()
    }

    @After
    fun dispose() {
        root.disposeComposition()
        if (::clock.isInitialized) clock.dispose()
        queue.drainAll()
        controller.pause().stop().destroy()
        buffers.forEach { it.release() }
    }

    @Test
    fun startupTraceWaitsForAnAcceptedFrameAndStopsAfterTheFirstSubmission() = runTest {
        val backend = Shadow.extract<HotspotPresentationTest.Frames>(renderer)
        backend.accept = false
        compose()
        attach()
        assertEquals(0, presented)
        assertFalse("SceneView.firstSubmit" in ShadowTrace.getPreviousSections())

        backend.accept = true
        frames()
        showsSecond = true
        frames()
        assertTrue(presented > 1)
        val sections = ShadowTrace.getPreviousSections()
        val expected = listOf(
            "modelLoader", "materialProvider", "materialLoader",
            "createSwapChain", "resizeFence", "firstSubmit"
        )
        for (name in expected) {
            assertEquals(name, 1, sections.count { it == "SceneView.$name" })
        }
        // No model was loaded: a scene without glTF never pays for the texture loader.
        assertEquals(0, sections.count { it == "SceneView.resourceLoader" })
        // The baseline trace must include the provider's cost even with no glTF requests.
        assertTrue(sections.indexOf("SceneView.materialProvider") < sections.indexOf("SceneView.materialLoader"))
        assertTrue(sections.indexOf("SceneView.materialLoader") < sections.indexOf("SceneView.firstSubmit"))
        assertTrue(ShadowTrace.getCurrentSections().none { it.startsWith("SceneView.") })
    }

    @Test
    fun aMissingSurfaceParksEvenWithDirtyOrOwedFramesAndStillDrainsDestroys() = runTest {
        compose()
        assertFalse(clock.hasFrameAwaiters)
        attach()
        assertTrue(presented > 0)
        val count = presented
        val updates = animationFrames
        val surface = texture.surfaceTexture!!
        texture.surfaceTextureListener!!.onSurfaceTextureDestroyed(surface)
        frames()
        assertFalse(clock.hasFrameAwaiters)
        var destroyed = false
        queue.enqueueAction { destroyed = true }
        frames(EngineDestroyQueue.GRACE_FRAMES + 2)
        assertTrue(destroyed)
        assertFalse(clock.hasFrameAwaiters)
        assertEquals(count, presented)
        assertEquals(updates, animationFrames)
        texture.surfaceTextureListener!!.onSurfaceTextureAvailable(surface, 200, 200)
        frames()
        assertTrue(presented > count)
        assertTrue(animationFrames > updates)
    }

    @Test
    fun aStartedOwnerCannotInheritThePreviousOwnersResume() = runTest {
        compose()
        attach()
        assertTrue(presented > 0)
        host = Host(Lifecycle.State.STARTED)
        frames()
        val count = presented
        frames()
        assertEquals(count, presented)
        assertFalse(clock.hasFrameAwaiters)
        host.lifecycle.currentState = Lifecycle.State.RESUMED
        frames()
        assertTrue(presented > count)
    }

    @Implements(OpenGL::class, isInAndroidSdk = false)
    class Hardware {
        @Implementation fun queryRenderer() = GlRenderer("Qualcomm", "Adreno", "ES 3.2")
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    @Config(shadows = [Hardware::class])
    fun pausingDuringADragWithoutAnUpEventLeavesASharpParkedSceneOnResume() = runTest {
        keepsAwake = false
        compose(RenderQuality.Adaptive)
        attach()
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 100f, 0)
        texture.dispatchTouchEvent(down)
        down.recycle()
        // The probe runs on Dispatchers.Default, outside the test clock.
        clock.settleUntil {
            frames(1, nanos = 16_000_000L)
            view.dynamicResolutionOptions.enabled
        }
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)

        host.lifecycle.currentState = Lifecycle.State.STARTED
        frames()
        host.lifecycle.currentState = Lifecycle.State.RESUMED
        frames(60, nanos = 16_000_000L)
        assertFalse("The interrupted drag lowered resolution again", view.dynamicResolutionOptions.enabled)
        assertFalse(clock.hasFrameAwaiters)
    }

    private fun dispatchPointer(action: Int, pointers: Int = 1, x: Float = 100f, y: Float = 100f) {
        val props = Array(pointers) { i -> MotionEvent.PointerProperties().apply { id = i } }
        val coords = Array(pointers) { i ->
            MotionEvent.PointerCoords().apply { this.x = x + i * 20f; this.y = y }
        }
        val event = MotionEvent.obtain(0, 0, action, pointers, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        try {
            texture.dispatchTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    @Config(shadows = [Hardware::class])
    fun cancelledAndTwoFingerGesturesReturnToSharpAndPark() = runTest {
        keepsAwake = false
        compose(RenderQuality.Adaptive)
        attach()

        dispatchPointer(MotionEvent.ACTION_DOWN)
        clock.settleUntil {
            frames(1, nanos = 16_000_000L)
            view.dynamicResolutionOptions.enabled
        }
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        dispatchPointer(MotionEvent.ACTION_CANCEL)
        frames(60, nanos = 16_000_000L)
        assertFalse("Cancelled drag stayed blurry", view.dynamicResolutionOptions.enabled)
        assertFalse(clock.hasFrameAwaiters)

        dispatchPointer(MotionEvent.ACTION_DOWN)
        frames(2, nanos = 16_000_000L)
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        dispatchPointer(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), pointers = 2)
        frames(2, nanos = 16_000_000L)
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        dispatchPointer(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), pointers = 2)
        frames(4, nanos = 16_000_000L)
        assertEquals("Lifting one of two fingers restored early", 0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        dispatchPointer(MotionEvent.ACTION_UP)
        frames(60, nanos = 16_000_000L)
        assertFalse("Two-finger drag stayed blurry after release", view.dynamicResolutionOptions.enabled)
        assertFalse(clock.hasFrameAwaiters)
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    @Config(shadows = [Hardware::class])
    fun replacingTheSceneMidDragRestoresTheViewAndResetsLearnedQuality() = runTest {
        keepsAwake = false
        adaptiveSavings = null
        compose(RenderQuality.Adaptive)
        attach()

        // First wait for the hardware probe and learn reduced resolution (600ms > 500ms settle tail).
        clock.settleUntil {
            dispatchPointer(MotionEvent.ACTION_DOWN)
            frames(3, nanos = 600_000_000L)
            val adapted = view.dynamicResolutionOptions.enabled
            if (!adapted) {
                dispatchPointer(MotionEvent.ACTION_UP)
                frames(60, nanos = 16_000_000L)
            }
            adapted
        }
        assertEquals(0.67f, view.dynamicResolutionOptions.maxScale, 0f)
        scene = Scene.wrap(2L)
        frames()
        assertFalse("Replacing the scene kept the old lowered resolution", view.dynamicResolutionOptions.enabled)
        dispatchPointer(MotionEvent.ACTION_UP)
        frames(60, nanos = 16_000_000L)
        assertFalse(view.dynamicResolutionOptions.enabled)
        assertFalse(clock.hasFrameAwaiters)

        // The replacement scene has no learned savings until it misses frames of its own.
        dispatchPointer(MotionEvent.ACTION_DOWN)
        frames(3, nanos = 16_000_000L)
        assertFalse("Learned savings survived a scene replacement", view.dynamicResolutionOptions.enabled)
        dispatchPointer(MotionEvent.ACTION_UP)
        frames(60, nanos = 16_000_000L)
        assertFalse(clock.hasFrameAwaiters)
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    @Config(shadows = [Hardware::class])
    fun cappedFrameRateAndContinuousSwitchReturnToSharpAndPark() = runTest {
        keepsAwake = false
        frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 15)
        compose(RenderQuality.Adaptive)
        attach()

        dispatchPointer(MotionEvent.ACTION_DOWN)
        clock.settleUntil {
            frames(1, nanos = 16_000_000L)
            view.dynamicResolutionOptions.enabled
        }
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        dispatchPointer(MotionEvent.ACTION_UP)
        frames(60, nanos = 16_000_000L)
        assertFalse("Capped OnDemand stayed blurry", view.dynamicResolutionOptions.enabled)
        assertFalse(clock.hasFrameAwaiters)

        frameRatePolicy = FrameRatePolicy.Continuous(maxFps = 15)
        frames(6, nanos = 16_000_000L)
        dispatchPointer(MotionEvent.ACTION_DOWN)
        frames(6, nanos = 16_000_000L)
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        dispatchPointer(MotionEvent.ACTION_UP)
        frames(4, nanos = 16_000_000L) // Advance once through cap into release.
        frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 15)
        frames(60, nanos = 16_000_000L)
        assertFalse("Switching Continuous -> OnDemand left scene blurry", view.dynamicResolutionOptions.enabled)
        assertFalse(clock.hasFrameAwaiters)
    }

    @Test
    fun replacingEitherFilamentObjectReconnectsOnlyTheSurface() = runTest {
        compose()
        attach()
        val first = texture
        view = newView(2L)
        frames()
        assertNotSame(first, texture)
        val count = presented
        attach()
        assertTrue(presented > count)
        val second = texture
        renderer = Renderer.wrap(2L, engine)
        frames()
        assertNotSame(second, texture)
        val next = presented
        attach()
        assertTrue(presented > next)
        assertEquals(1, nodesCreated)
    }

    @Test
    fun aModelAddedAfterTheRendererChangedWakesTheParkedLoop() = runTest {
        keepsAwake = false
        compose()
        attach()
        renderer = Renderer.wrap(2L, engine)
        frames()
        attach()
        frames(60, nanos = 16_000_000L)
        assertFalse(clock.hasFrameAwaiters)
        val count = presented
        showsSecond = true
        frames()
        assertTrue(presented > count)
    }

    @Test
    fun aReplacedModelLoaderFinishesItsTextures() = runTest {
        val context = controller.get()
        val loaders = List(2) { ModelLoader(engine, context) }
        // Each one creates its texture loader on first use, as a first model would.
        loaders.forEach { it.resourceLoader }
        modelLoader = loaders[0]
        compose()
        attach()
        assertTrue(TextureLoader.updated.isNotEmpty())
        val before = TextureLoader.updated.toSet()
        modelLoader = loaders[1]
        frames()
        TextureLoader.updated.clear()
        TextureLoader.queried.clear()
        frames()
        assertEquals(1, TextureLoader.updated.toSet().size)
        assertTrue("The old loader is still the one updated", before.none { it in TextureLoader.updated })
        assertEquals("Frame timing must use the active loader", TextureLoader.updated.toSet(), TextureLoader.queried)
    }

    @Implements(ResourceLoader::class)
    class TextureLoader {
        @RealObject private lateinit var loader: ResourceLoader
        @Implementation fun asyncUpdateLoad() { updated += loader }
        @Implementation fun asyncGetLoadProgress(): Float {
            queried += loader
            return 0f
        }
        companion object {
            val updated = mutableListOf<ResourceLoader>()
            val queried = mutableSetOf<ResourceLoader>()
        }
    }
}
