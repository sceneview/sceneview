package io.github.sceneview

import android.graphics.SurfaceTexture
import android.util.Size
import android.view.Surface
import com.google.android.filament.Engine
import com.google.android.filament.Fence
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.android.UiHelper
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.testing.ShadowFilamentEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [SceneRendererResizeTest.WindowEngine::class, SceneRendererResizeTest.FrameRenderer::class],
)
class SceneRendererResizeTest {
    @Test
    fun firstFrameAfterRotationUsesTheResizedBufferAndViewport() {
        val engine = FilamentWithoutJni.engine()
        val backend = Shadow.extract<WindowEngine>(engine)
        val renderer = Renderer.wrap(1L, engine)
        val frames = Shadow.extract<FrameRenderer>(renderer)
        val view = View.wrap(1L)
        val scene = SceneRenderer(engine, view, renderer)
        val callback = SceneRenderer::class.java.getDeclaredMethod(
            "makeRendererCallback", Function0::class.java, Boolean::class.javaPrimitiveType,
        ).apply { isAccessible = true }.invoke(scene, { 1 }, true) as UiHelper.RendererCallback

        var projectionSize: Size? = null
        scene.onSurfaceResized = { w, h -> projectionSize = Size(w, h) }
        frames.onBegin = { chain ->
            assertSame(backend.connected, chain)
            assertEquals(backend.surfaceSize, backend.bufferSize)
            assertEquals(backend.surfaceSize, Size(view.viewport.width, view.viewport.height))
            assertEquals(backend.surfaceSize, projectionSize)
        }

        val texture = SurfaceTexture(0)
        val surface = Surface(texture)
        try {
            callback.onNativeWindowChanged(surface)
            callback.onResized(800, 400)
            assertTrue(scene.renderFrame(0L) {})

            backend.surfaceSize = Size(400, 800)
            callback.onResized(400, 800)
            assertTrue(scene.renderFrame(16_000_000L) {})
            callback.onResized(400, 800)
            assertEquals("Only the rotation needs a replacement", 2, backend.connections)
        } finally {
            scene.destroy()
            surface.release()
            texture.release()
        }
    }

    // Model an EGL producer holding a buffer dequeued before the window changed size.
    @Implements(Engine::class)
    @Suppress("UnusedParameter")
    class WindowEngine : ShadowFilamentEngine() {
        var surfaceSize = Size(800, 400)
        lateinit var bufferSize: Size
        var connected: SwapChain? = null
        var connections = 0
        var swapChainFlags = 0L

        @Implementation
        fun createSwapChain(window: Any, flags: Long): SwapChain {
            check(connected == null)
            bufferSize = surfaceSize
            swapChainFlags = flags
            connections++
            return SwapChain.wrap(connections.toLong(), window).also { connected = it }
        }

        @Implementation
        fun destroySwapChain(chain: SwapChain) {
            assertSame(connected, chain)
            connected = null
        }

        @Implementation fun createFence(): Fence = Fence.wrap(1L)
        @Implementation fun destroyFence(fence: Fence) = check(fence.nativeObject == 1L)
    }

    @Implements(Renderer::class)
    @Suppress("UnusedParameter")
    class FrameRenderer {
        lateinit var onBegin: (SwapChain) -> Unit

        @Implementation
        fun beginFrame(chain: SwapChain, frameTimeNanos: Long): Boolean {
            onBegin(chain)
            return true
        }
    }
}
