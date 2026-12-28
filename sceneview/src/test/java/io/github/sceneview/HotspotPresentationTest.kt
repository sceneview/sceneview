package io.github.sceneview

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.os.Looper
import android.view.Display
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeResetTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/** Drive the real renderer and button state with a manually advanced Android surface. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneRendererResizeTest.WindowEngine::class, SplatNodeSizeTest.KeptTransforms::class,
        ModelNodeResetTest.AssetBounds::class, HotspotPresentationTest.Lens::class,
        HotspotPresentationTest.Frames::class,
    ],
)
class HotspotPresentationTest {
    private val engine = FilamentWithoutJni.engine()
    private val renderer = Renderer.wrap(1L, engine)
    private val frames = Shadow.extract<Frames>(renderer)
    private val view = View.wrap(1L).apply { camera = Camera.wrap(1L) }
    private val layer = HotspotLayer(CameraNode(engine, 1), null)
    private val scene = SceneRenderer(engine, view, renderer).apply { hotspots = layer }
    private val model = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false).apply {
        attachedScene = Scene.wrap(1L)
    }
    private val button = HotspotState(layer.selection, 48)
    private val anchor = HotspotAnchor(model, model, Position(), button)
    private val context = RuntimeEnvironment.getApplication()
    private val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    private val texture = TextureView(context)
    private val buffer = object : SurfaceTexture(0) {
        var stamp = 0L
        override fun getTimestamp() = stamp
    }
    private var window: Surface? = null
    private val listener get() = checkNotNull(texture.surfaceTextureListener)

    private fun attachTexture() {
        scene.attachToTextureView(texture, true, context, display)
        texture.setSurfaceTexture(buffer)
        listener.onSurfaceTextureAvailable(buffer, 800, 400)
    }

    private fun attachSurface() {
        val nativeWindow = Surface(buffer).also { window = it }
        val view = object : SurfaceView(context) {
            private val stub = object : SurfaceHolder by super.getHolder() {
                override fun getSurface() = nativeWindow
                override fun getSurfaceFrame() = Rect(0, 0, 800, 400)
            }
            override fun getHolder() = stub
        }
        scene.attachToSurfaceView(view, true, context, display)
        layer.add(anchor)
    }

    @After
    fun release() {
        scene.destroy()
        window?.release()
        buffer.release()
    }

    private fun submit(time: Long, x: Float) {
        assertTrue(scene.renderFrame(time) { model.position = Position(x = x) })
    }

    private fun show(time: Long) {
        buffer.stamp = time
        listener.onSurfaceTextureUpdated(buffer)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun twoFramesInFlightKeepTheirOwnPoseAndVisibility() {
        attachTexture()
        layer.add(anchor)
        submit(10, -0.5f)
        assertNull("The surface is still blank", button.point)
        submit(20, 0.5f)
        show(10)
        assertEquals(IntOffset(200, 200), button.point)
        button.toggle()
        submit(30, 2f)
        show(20)
        assertEquals(IntOffset(600, 200), button.point)
        assertTrue(button.expanded)
        show(30)
        assertNull(button.point)
        assertTrue(button.expanded)
        assertEquals(listOf(10L, 20L, 30L), frames.stamps)
    }

    @Test
    fun noteOpensAwayFromTheModelCenterInTheDisplayedBuffer() {
        attachTexture()
        layer.add(HotspotAnchor(model, model, Position(y = 0.25f), button))
        assertTrue(scene.renderFrame(10) { model.position = Position(y = -0.5f) })
        assertTrue(scene.renderFrame(20) { model.position = Position(y = 0.5f) })
        show(10)
        // The point is below the screen center (200) and the next model center (100),
        // but above the displayed model center (300).
        val point = checkNotNull(button.point)
        assertEquals(IntOffset(400, 250), point)
        button.toggle()
        val size = IntSize(160, 60)
        assertEquals(226, button.noteRoom(point, button.bounds, size, size)?.bottom)
    }

    @Test
    fun aButtonAddedAfterParkingIsImmediatelyTappable() {
        attachTexture()
        submit(10, 0.25f)
        show(10)
        scene.onPark()
        layer.add(anchor)
        assertEquals(IntOffset(500, 200), button.point)
        button.toggle()
        assertTrue(button.expanded)
        assertEquals(1, frames.submissions)
        assertTrue(frames.stamps.isEmpty())
    }

    @Test
    fun trackingLossAndRecoveryFollowTheRenderedModel() {
        attachTexture()
        var tracking = true
        scene.hotspots = HotspotLayer(CameraNode(engine, 2)) { if (tracking) Unit else null }.apply {
            add(anchor)
        }
        submit(10, 0f)
        tracking = false
        submit(20, 0f)
        show(10)
        assertEquals(IntOffset(400, 200), button.point)
        tracking = true
        submit(30, 0.25f)
        show(20)
        assertNull(button.point)
        show(30)
        assertEquals(IntOffset(500, 200), button.point)
        listener.onSurfaceTextureDestroyed(buffer)
        assertNull(button.point)
    }

    @Test
    fun droppedBuffersAndLateNotificationsCannotRewindOrResurrectAnAnchor() {
        attachTexture()
        layer.add(anchor)
        submit(10, -0.5f)
        frames.accept = false
        assertFalse(scene.renderFrame(15) { model.position = Position() })
        frames.accept = true
        submit(20, 0.5f)
        scene.onPark()
        assertNull(button.point)
        show(20)
        show(10)
        assertEquals(IntOffset(600, 200), button.point)
        assertEquals(listOf(10L, 20L), frames.stamps)
        submit(30, 0f)
        layer.remove(anchor)
        show(30)
        assertNull(button.point)
    }

    @Test
    fun successiveResizesKeepTheOpenNoteUntilTheNewBufferArrives() {
        attachTexture()
        layer.add(anchor)
        submit(10, -0.5f)
        show(10)
        button.toggle()
        val originalBounds = button.bounds

        for (step in 1..4) {
            val time = 10L + step
            submit(time, 2f) // This buffer would hide the button.
            listener.onSurfaceTextureUpdated(buffer)
            listener.onSurfaceTextureSizeChanged(buffer, 800 - step * 100, 400 + step * 100)
            assertFalse(layer.waiting)
            show(time)
            assertEquals(IntOffset(200, 200), button.point)
            assertEquals(originalBounds, button.bounds)
            assertTrue(button.expanded)
        }

        submit(20, 0.5f)
        show(14)
        assertEquals(IntOffset(200, 200), button.point)
        show(20)
        assertEquals(IntOffset(300, 400), button.point)
        assertTrue(button.expanded)
        listener.onSurfaceTextureDestroyed(buffer)
        assertNull(button.point)
    }

    @Test
    fun aReplacementCameraInvalidatesQueuedWork() {
        attachTexture()
        layer.add(anchor)
        submit(10, 0f)
        show(10)
        submit(20, 0.5f)
        listener.onSurfaceTextureUpdated(buffer)
        scene.hotspots = HotspotLayer(CameraNode(engine, 2), null)
        show(20)
        assertNull(button.point)
    }

    @Test
    @Config(sdk = [33, 34])
    fun anOnTimeSurfaceViewUsesTheCurrentPoseFromTheFirstFrame() {
        attachSurface()
        submit(10, -0.5f)
        assertEquals(IntOffset(200, 200), button.point)
        // AR skips a duplicate camera image. The button must already be in place.
        assertFalse(scene.renderFrame(15, shouldPresent = { false }) {})
        assertEquals(IntOffset(200, 200), button.point)
        submit(20, 0.5f)
        assertEquals(IntOffset(600, 200), button.point)
        submit(30, 2f)
        assertNull(button.point)
        assertFalse(layer.waiting)
        assertTrue(frames.stamps.isEmpty())
    }

    @Test
    fun aLateSurfaceViewAdvancesOnlyOnAcceptedFramesAndCatchesUpAtOnce() {
        attachSurface()
        frames.behind = true
        submit(10, -0.5f)
        assertNull(button.point)
        // The GPU reaches the buttons after the previous frame, so they go with that one.
        submit(20, 0f)
        assertEquals(IntOffset(200, 200), button.point)
        frames.accept = false
        assertFalse(scene.renderFrame(30) {})
        assertEquals(IntOffset(200, 200), button.point)

        frames.accept = true
        submit(40, 0.5f)
        assertEquals(IntOffset(400, 200), button.point)
        submit(50, 2f)
        assertEquals(IntOffset(600, 200), button.point)
        frames.behind = false
        submit(60, 0.75f)
        assertEquals(IntOffset(700, 200), button.point)
        assertFalse(layer.waiting)
    }

    @Test
    fun parkingAVisibleSurfaceViewAppliesTheLastSubmissionWithoutAnotherFrame() {
        attachSurface()
        frames.behind = true
        submit(10, -0.5f)
        submit(20, 0.5f)
        frames.accept = false
        assertFalse(scene.renderFrame(30) { model.position = Position() })
        assertEquals(IntOffset(200, 200), button.point)
        scene.onPark()
        assertEquals(IntOffset(600, 200), button.point)
        assertFalse(layer.waiting)
        assertEquals(2, frames.submissions)
        scene.destroy()
        assertNull(button.point)
    }

    @Implements(Camera::class)
    class Lens {
        @Implementation fun getScaling(out: DoubleArray) = out.apply { fill(1.0) }
        @Implementation fun getViewMatrix(out: DoubleArray) = identity(out)
        @Implementation fun getCullingProjectionMatrix(out: DoubleArray) = identity(out)
        private fun identity(out: DoubleArray) = out.apply { for (i in 0..3) this[i * 5] = 1.0 }
    }

    @Suppress("UnusedParameter")
    @Implements(Renderer::class)
    class Frames {
        val stamps = mutableListOf<Long>()
        var submissions = 0
        var accept = true
        var behind = false
        @Implementation fun shouldRenderFrame() = accept
        @Implementation fun hasGpuFallenBehind() = behind
        @Implementation fun setPresentationTime(time: Long) { stamps += time }
        @Implementation fun beginFrame(chain: SwapChain, time: Long) = accept
        @Implementation fun endFrame() { submissions++ }
    }
}
