package io.github.sceneview

import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Looper
import android.view.Display
import android.view.Surface
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.ui.unit.IntOffset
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
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import java.util.concurrent.Executor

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
    private val listener get() = checkNotNull(texture.surfaceTextureListener)

    private fun attachTexture() {
        scene.attachToTextureView(texture, true, context, display)
        texture.setSurfaceTexture(buffer)
        listener.onSurfaceTextureAvailable(buffer, 800, 400)
    }

    @After
    fun release() {
        scene.destroy()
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
    fun aRebuiltSwapChainOrReplacementCameraInvalidatesQueuedWork() {
        attachTexture()
        layer.add(anchor)
        submit(10, -0.5f)
        show(10)
        submit(20, 0f)
        listener.onSurfaceTextureUpdated(buffer)
        listener.onSurfaceTextureSizeChanged(buffer, 400, 800)
        submit(30, 0.5f)
        show(20)
        assertNull(button.point)
        show(30)
        assertEquals(IntOffset(300, 400), button.point)
        submit(40, 0f)
        listener.onSurfaceTextureUpdated(buffer)
        scene.hotspots = HotspotLayer(CameraNode(engine, 2), null)
        show(40)
        assertNull(button.point)
    }

    @Test
    @Config(sdk = [33, 34], shadows = [Commit::class])
    fun surfaceViewFollowsTheGpuAndParksOnTheLastPose() {
        val window = Surface(buffer)
        val commits = mutableListOf<SurfaceControl.TransactionCommittedListener>()
        val view = object : SurfaceView(context) {
            private val stub = object : SurfaceHolder by super.getHolder() {
                override fun getSurface() = window
                override fun getSurfaceFrame() = Rect(0, 0, 800, 400)
            }
            override fun getHolder() = stub
            override fun applyTransactionToFrame(transaction: SurfaceControl.Transaction) {
                commits += Shadow.extract<Commit>(transaction).listener
                transaction.close()
            }
        }
        try {
            scene.attachToSurfaceView(view, true, context, display)
            layer.add(anchor)
            frames.behind = true
            submit(10, -0.5f)
            submit(20, 0f)
            assertNull(button.point)
            if (Build.VERSION.SDK_INT >= 34) {
                // Only the first frame after a pause has an unambiguous transaction.
                commits.single().onTransactionCommitted()
                assertEquals(IntOffset(200, 200), button.point)
            }
            frames.accept = false
            assertFalse(scene.renderFrame(30) {})
            if (commits.isEmpty()) assertNull(button.point)
            // Filament will only accept a third frame when the first GPU fence has signaled.
            frames.accept = true
            submit(40, 0.5f)
            assertEquals(IntOffset(200, 200), button.point)
            frames.behind = false
            submit(50, 0.75f)
            assertEquals(IntOffset(600, 200), button.point)
            scene.onPark()
            assertEquals(IntOffset(700, 200), button.point)
            assertEquals(4, frames.submissions)
            assertTrue(frames.stamps.isEmpty())
            scene.destroy()
            assertNull(button.point)
        } finally {
            window.release()
        }
    }

    @Implements(SurfaceControl.Transaction::class, minSdk = 34)
    class Commit {
        @RealObject lateinit var transaction: SurfaceControl.Transaction
        lateinit var listener: SurfaceControl.TransactionCommittedListener
        @Implementation
        fun addTransactionCommittedListener(
            executor: Executor,
            callback: SurfaceControl.TransactionCommittedListener,
        ): SurfaceControl.Transaction {
            listener = callback
            return transaction
        }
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
