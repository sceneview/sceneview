package io.github.sceneview

import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.TextureView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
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
import io.github.sceneview.environment.Environment
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.testing.HeadlessComposition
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

/** Drive the real Compose loop, including frames requested without presenting anything. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneComposeParentInterceptionTest.PickingCamera::class,
        SceneScopeTransformTest.IdentityTransforms::class,
        SceneRendererResizeTest.WindowEngine::class,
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
    private val scene = Scene.wrap(1L)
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

    private fun newView(id: Long) = View.wrap(id).apply { viewport = Viewport(0, 0, 200, 200) }

    private fun TestScope.compose() {
        clock = HeadlessComposition(this) { root.setParentCompositionContext(rememberCompositionContext()) }
        root.setContent {
            SceneView(
                modifier = Modifier.size(200.dp), surfaceType = SurfaceType.TextureSurface,
                engine = engine, view = view, renderer = renderer, scene = scene,
                environment = Environment(), mainLightNode = null, fillLightNode = null,
                cameraNode = camera, cameraManipulator = null, lifecycle = host.lifecycle,
                onAnimationFrame = { animationFrames++ },
                onFrame = { presented++ },
            ) {
                ModelNode(modelInstance = instance, apply = { nodesCreated++ })
            }
        }
        frames()
    }

    private fun frames(count: Int = 4) = repeat(count) {
        clock.frame()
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
}
