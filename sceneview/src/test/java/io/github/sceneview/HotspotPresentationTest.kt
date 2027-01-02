package io.github.sceneview

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.os.Looper
import android.view.Display
import android.view.MotionEvent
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
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.Sphere
import io.github.sceneview.gesture.SceneTapTest
import io.github.sceneview.loaders.GltfPickGeometry
import io.github.sceneview.math.Position
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeResetTest
import io.github.sceneview.node.Node
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    private val scene = SceneRenderer(engine, view, renderer)
    private val layer = HotspotLayer(scene, CameraNode(engine, 1), null)
    private val model = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false).apply {
        attachedScene = Scene.wrap(1L)
    }
    private val button = HotspotState(layer.selection, 48)
    private val anchor = HotspotAnchor(model, model, Position(), button)
    private val context = RuntimeEnvironment.getApplication()
    private val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    private lateinit var texture: TextureView
    private val buffer = object : SurfaceTexture(0) {
        var stamp = 0L
        override fun getTimestamp() = stamp
    }
    private var window: Surface? = null
    private val listener get() = checkNotNull(texture.surfaceTextureListener)

    private fun attachTexture(texture: TextureView = SceneTextureView(context)) {
        this.texture = texture
        texture.layout(0, 0, 800, 400)
        scene.attachToTextureView(texture, true, context, display)
        texture.setSurfaceTexture(buffer)
        listener.onSurfaceTextureAvailable(buffer, 800, 400)
        texture.draw(Canvas())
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

    private fun gate() = FrameRateGate().also {
        view.scene = Scene.wrap(2L)
        SceneRenderInvalidators.register(checkNotNull(view.scene), RenderInvalidator().apply { attach(it) })
        it.shouldRender(active = false, frameTimeNanos = 0)
    }

    private fun submit(time: Long, x: Float) {
        assertTrue(scene.renderFrame(time) { model.position = Position(x = x) })
    }

    private fun draw(time: Long) {
        // A software draw clears isDirty. Drive the hardware-only notification and latch by hand.
        texture.draw(Canvas())
        listener.onSurfaceTextureUpdated(buffer)
        buffer.stamp = time
    }

    private fun show(time: Long) {
        draw(time)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Implements(FilamentInstance::class)
    class TwoParts {
        var rootEntity = 1
        var meshes = intArrayOf(2, 3)
        @Implementation fun getRoot() = rootEntity
        @Implementation fun getEntities() = meshes
    }

    private fun prop(root: Int, pos: Position) = ModelNode(
        FilamentWithoutJni.modelInstance(engine).also {
            Shadow.extract<TwoParts>(it).apply {
                rootEntity = root
                meshes = intArrayOf(root + 1)
            }
        },
        autoAnimate = false,
    ).apply {
        collisionSystem = scene.collisionSystem
        position = pos
    }

    private fun listenForParts() {
        val collisions = CollisionSystem(view)
        scene.collisionSystem = collisions
        model.collisionSystem = collisions
        model.onPartTap = {}
        model.renderableNodes[1].position = Position(x = 0.5f)
    }

    private fun ModelNode.loadTriangle(topX: Float, topY: Float) {
        Shadow.extract<SceneTapTest.Asset>(model).primary = modelInstance
        val roots = renderableNodes.indices.joinToString()
        val nodes = renderableNodes.joinToString { """{"mesh":0}""" }
        PickGeometries.read(model) {
            GltfPickGeometry.read(JSONObject("""
                {"scenes":[{"nodes":[$roots]}],"nodes":[$nodes],"accessors":[{"count":3}],
                "meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}
            """)) { floatArrayOf(-0.1f, -0.1f, 0f, 0.1f, -0.1f, 0f, topX, topY, 0f) }
        }
        assertTrue(checkNotNull(PickGeometries[model]).byteCount > 0)
    }

    private fun partAtCenter(): Int? {
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 400f, 200f, 0)
        var entity: Int? = null
        scene.collisionSystem!!.tappedPart(down)?.whenKnown { entity = it.part.renderableNode.entity }
        down.recycle()
        return entity
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun partPosesReuseTheFilamentBoxAndKeepTheirOwnCoordinates() {
        val renderables = Shadow.extract<SceneTapTest.OnePart>(engine.renderableManager)
        val pose = model.partPose()
        val scratch = checkNotNull(renderables.lastBox)
        scratch.setCenter(1f, 2f, 3f)
        assertEquals(-0.1, pose.visible.getValue(2).box[0], 1e-6)
        model.partPose()
        assertSame(scratch, renderables.lastBox)
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun aSkippedOrRejectedFrameCannotSwapThePartsUnderTheFinger() {
        attachSurface()
        layer.remove(anchor)
        listenForParts()
        submit(10, 0f)
        assertEquals(2, partAtCenter())
        assertFalse(scene.renderFrame(20, shouldPresent = { false }) {
            model.renderableNodes[0].position = Position(x = 0.5f)
            model.renderableNodes[1].position = Position()
        })
        assertEquals(2, partAtCenter())
        frames.accept = false
        assertFalse(scene.renderFrame(30) {})
        assertEquals(2, partAtCenter())
        frames.accept = true
        submit(40, 0f)
        assertEquals(3, partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun aBlockerKeepsCoveringThePartUntilTheNextImage() {
        attachTexture()
        listenForParts()
        val blocker = Node(engine, 4).apply {
            collisionShape = Sphere(0.25f)
            collisionSystem = scene.collisionSystem
        }
        submit(10, 0f)
        show(10)
        blocker.position = Position(x = 0.75f)
        submit(20, 0f)
        assertNull(partAtCenter())
        show(20)
        assertEquals(2, partAtCenter())
        model.onPartTap = null
        submit(30, 0f)
        assertEquals(listOf(10L, 20L), frames.stamps)
        model.onPartTap = {}
        assertNull(partAtCenter())
        submit(40, 0f)
        show(40)
        assertEquals(2, partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun aNewlyTouchableBlockerStopsTheFirstTapAtItsDisplayedPosition() {
        attachTexture()
        listenForParts()
        val blocker = Node(engine, 4).apply {
            collisionShape = Sphere(0.25f)
            collisionSystem = scene.collisionSystem
            isTouchable = false
        }
        submit(10, 0f)
        show(10)
        assertEquals(2, partAtCenter())
        blocker.isTouchable = true
        assertNull(partAtCenter())

        blocker.position = Position(x = 0.75f)
        submit(20, 0f)
        assertNull(partAtCenter())
        blocker.isHittable = false
        assertEquals(2, partAtCenter())
        blocker.isHittable = true
        assertNull(partAtCenter())
        show(20)
        assertEquals(2, partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun aNewlyHittableModelUsesItsDisplayedPoseOnTheFirstTap() {
        attachSurface()
        layer.remove(anchor)
        listenForParts()
        val front = prop(10, Position(z = -0.5f)).apply {
            onPartTap = {}
            isHittable = false
        }
        submit(10, 0f)
        front.position = Position(x = 2f)
        assertEquals(2, partAtCenter())
        front.isHittable = true
        assertEquals(11, partAtCenter())
        front.isTouchable = false
        assertEquals(2, partAtCenter())
        front.destroy()
        assertEquals(2, partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun partTapsUseTheCameraOfTheDisplayedTextureEvenWithoutButtons() {
        attachTexture()
        listenForParts()
        submit(10, 0f)
        assertNull(partAtCenter())
        show(10)
        assertEquals(2, partAtCenter())
        Shadow.extract<Lens>(view.camera).x = -0.5
        submit(20, 0f)
        assertEquals(2, partAtCenter())
        show(20)
        assertEquals(3, partAtCenter())
        assertFalse(scene.renderFrame(30, shouldPresent = { false }) {
            Shadow.extract<Lens>(view.camera).x = 0.0
        })
        assertEquals(3, partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun anUnrelatedDestroyedModelDoesNotDropPartTapsWhileADestroyedOccluderStillBlocks() {
        attachTexture()
        listenForParts()
        val aside = prop(10, Position(x = 2f))
        val disposedAsset = prop(14, Position(x = -2f))
        val behind = prop(12, Position(z = 0.5f))
        submit(10, 0f)
        show(10)
        aside.collisionSystem = null
        aside.destroy()
        FilamentAsset::class.java.getDeclaredMethod("clearNativeObject")
            .apply { isAccessible = true }.invoke(disposedAsset.model)
        behind.collisionSystem = null
        behind.destroy()
        assertEquals(2, partAtCenter())

        val inFront = prop(20, Position(z = -0.5f))
        submit(20, 0f)
        show(20)
        inFront.collisionSystem = null
        inFront.destroy()
        assertNull(partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class, SceneTapTest.Asset::class])
    fun aMissingModelCanCancelATapButCannotChangeThePart() {
        attachTexture()
        listenForParts()
        // Part 2 is a triangle behind an opening. Part 3 only has a box near the camera.
        model.loadTriangle(0f, 0.1f)
        model.renderableNodes[1].apply {
            onGeometryApplied()
            position = Position(z = -0.6f)
        }
        val frame = prop(10, Position(z = -0.3f))
        submit(10, 0f)
        show(10)
        assertEquals(2, partAtCenter())
        frame.destroy()
        assertNull(partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class, SceneTapTest.Asset::class])
    fun cachedTrianglesStillLeaveAnOpeningAfterTheNodeIsDestroyed() {
        attachTexture()
        listenForParts()
        val front = prop(10, Position(z = -0.5f))
        front.loadTriangle(-0.1f, 0.05f)
        submit(10, 0f)
        show(10)
        front.destroy()
        assertEquals(2, partAtCenter())

        val solid = prop(12, Position(z = -0.5f))
        solid.loadTriangle(0f, 0.1f)
        submit(20, 0f)
        show(20)
        solid.destroy()
        assertNull(partAtCenter())
    }

    @Test
    @Config(shadows = [TwoParts::class, SceneTapTest.OnePart::class])
    fun anEmptyBoxCannotProveThatADestroyedMeshWasOutOfTheWay() {
        attachTexture()
        listenForParts()
        val front = prop(10, Position(z = -0.5f))
        submit(10, 0f)
        show(10)
        val pose = scene.collisionSystem!!.partFrames!!.displayed!!.poses.getValue(front)
        pose.visible.getValue(11).box.fill(0.05)
        front.destroy()
        assertNull(partAtCenter())
    }

    @Test
    fun splatsCountOnlyFilamentRefusalsAndShareTheModelArrivalFrame() {
        val timing = checkNotNull(RenderedFrames.of(view))
        assertFalse(scene.renderFrame(1) { error("No surface") })
        attachTexture()
        layer.add(anchor)
        assertFalse(scene.renderFrame(2, shouldPresent = { false }) {})
        assertEquals(0L, timing.refused)

        frames.accept = false
        assertFalse(scene.renderFrame(3) {})
        assertEquals(1L, timing.refused)
        assertEquals(0L, timing.submitted)
        assertNull(scene.submittedView)
        assertTrue(frames.stamps.isEmpty())
        assertTrue(scene.modelArrivals.isEmpty())

        frames.accept = true
        submit(4, 0f)
        assertEquals(listOf(4L), frames.stamps)
        assertEquals(1L, timing.submitted)
        assertEquals(timing.submitted, scene.modelArrivals[model])
        assertSame(view, scene.submittedView)
        assertNull(button.point)
        show(4)
        assertEquals(IntOffset(400, 200), button.point)
        scene.destroy()
        assertNull(RenderedFrames.of(view))
    }

    @Test
    fun layoutGetsTheAnnouncedPoseBeforeDrawEvenWhenTheNextPoseIsSubmitted() {
        attachTexture()
        layer.add(anchor)
        submit(10, -0.5f)
        show(10)

        submit(20, 0f)
        assertEquals(IntOffset(200, 200), button.point)
        texture.invalidate() // onFrameAvailable, before the next animation callbacks
        submit(30, 0.5f)
        assertEquals("Placement precedes TextureView.draw", IntOffset(400, 200), button.point)
        assertTrue(layer.waiting)
        show(20)
        assertEquals(IntOffset(400, 200), button.point)
        texture.invalidate()
        assertEquals(IntOffset(600, 200), button.point)
        show(30)
        assertFalse(layer.waiting)
    }

    @Test
    fun anUnrelatedInvalidationCannotConsumeASecondBufferOrMakeTheButtonJumpBack() {
        attachTexture()
        layer.add(anchor)
        submit(5, 0f)
        show(5)
        submit(10, -0.5f)
        submit(20, 0.5f)
        texture.invalidate()
        texture.invalidate() // Another caller, still the same traversal.
        assertEquals(IntOffset(200, 200), button.point)
        show(10)
        assertEquals(IntOffset(200, 200), button.point)
        assertTrue(layer.waiting)
        texture.invalidate()
        show(10) // No newer timestamp yet.
        assertEquals(IntOffset(600, 200), button.point)
        assertTrue(layer.waiting)
        show(20)
        assertFalse(layer.waiting)
    }

    @Test
    fun theLastCameraMoveReachesLayoutWithTheRenderLoopParked() {
        attachTexture()
        layer.add(anchor)
        submit(10, 0f)
        show(10)
        val lens = Shadow.extract<Lens>(view.camera)
        lens.x = 0.5
        submit(20, 0f)
        lens.x = 0.0
        assertEquals(IntOffset(400, 200), button.point)
        texture.invalidate()
        assertEquals(IntOffset(600, 200), button.point)
        show(20)
        assertFalse(layer.waiting)
        assertEquals(2, frames.submissions)
    }

    @Test
    fun theNextHintCanBeatThePostedTimestampOfThePreviousDraw() {
        attachTexture()
        layer.add(anchor)
        submit(10, -0.5f)
        texture.invalidate()
        submit(20, 0.5f)
        draw(10)
        texture.invalidate()
        assertTrue(texture.isDirty)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(IntOffset(600, 200), button.point)
        assertTrue(layer.waiting)
        show(20)
        assertFalse(layer.waiting)
    }

    @Test
    fun replacingTheTextureListenerAlsoWithholdsEarlyHints() {
        attachTexture()
        layer.add(anchor)
        submit(10, 0f)
        val original = listener
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener by original {}
        texture.invalidate()
        submit(20, 0.5f)
        assertNull(button.point)
        texture.surfaceTextureListener = original
        show(20)
        assertEquals(IntOffset(600, 200), button.point)
    }

    @Test
    fun anAppTextureCanSignalOnASkippedTickAndIsNeverPolledWithoutHotspots() {
        var reads = 0
        attachTexture(object : TextureView(context) {
            override fun isDirty(): Boolean {
                reads++
                return super.isDirty()
            }
        })
        reads = 0
        submit(10, 0f)
        assertEquals(0, reads)
        assertTrue(frames.stamps.isEmpty())
        layer.add(anchor)
        submit(20, 0f)
        show(20)
        submit(30, 0.5f)
        assertFalse(scene.renderFrame(40, shouldPresent = { false }) {})
        assertEquals(IntOffset(400, 200), button.point)
        texture.invalidate()
        assertFalse(scene.renderFrame(50, shouldPresent = { false }) {})
        assertEquals(IntOffset(600, 200), button.point)
        show(30)
        assertFalse(layer.waiting)
        assertEquals(3, frames.submissions)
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
    fun aTextureButtonNeverComesBeforeItsModel() {
        attachTexture()
        submit(10, 0.25f) // Still without the model.
        layer.add(anchor)
        assertNull("The last image has no model", button.point)
        submit(20, 0.25f)
        texture.invalidate() // The image without the model.
        assertNull(button.point)
        show(10)
        assertNull(button.point)
        show(20)
        assertEquals(IntOffset(500, 200), button.point)
    }

    @Test
    fun aButtonAddedAfterParkingAsksForAFrameAndItsReplacementDoesNot() {
        val gate = gate()
        attachTexture()
        submit(10, 0.25f)
        show(10)
        assertNull(scene.hotspots)
        layer.add(anchor)
        assertSame(layer, scene.hotspots)
        assertTrue(gate.isDirty)
        gate.shouldRender(active = false, frameTimeNanos = 20)
        submit(20, 0.25f)
        show(20)
        assertEquals(IntOffset(500, 200), button.point)
        button.toggle()
        assertTrue(button.expanded)
        assertEquals(listOf(20L), frames.stamps)

        // The app changed the position of its Hotspot.
        layer.remove(anchor)
        assertNull(scene.hotspots)
        val moved = HotspotState(layer.selection, 48)
        layer.add(HotspotAnchor(model, model, Position(x = 0.25f), moved))
        assertEquals(IntOffset(600, 200), moved.point)
        assertFalse(gate.isDirty)
        assertEquals(2, frames.submissions)
    }

    @Test
    fun trackingLossAndRecoveryFollowTheRenderedModel() {
        attachTexture()
        var tracking = true
        HotspotLayer(scene, CameraNode(engine, 2)) { if (tracking) Unit else null }.add(anchor)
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
        submit(5, 0f)
        show(5)
        submit(10, -0.5f)
        frames.accept = false
        assertFalse(scene.renderFrame(15) { model.position = Position() })
        frames.accept = true
        submit(20, 0.5f)
        assertEquals(IntOffset(400, 200), button.point)
        texture.invalidate()
        assertEquals(IntOffset(200, 200), button.point)
        show(20) // The newer buffer won between layout and the latch.
        show(10)
        assertEquals(IntOffset(600, 200), button.point)
        assertFalse(layer.waiting)
        assertEquals(listOf(5L, 10L, 20L), frames.stamps)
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
        val replacement = HotspotLayer(scene, CameraNode(engine, 2), null)
        replacement.add(HotspotAnchor(model, model, Position(), HotspotState(replacement.selection, 48)))
        layer.remove(anchor)
        assertSame(replacement, scene.hotspots)
        show(20)
        assertNull(button.point)
    }

    @Test
    @Config(sdk = [33, 34])
    fun anOnTimeSurfaceViewUsesTheCurrentPose() {
        attachSurface()
        submit(5, 0f)
        submit(10, -0.5f)
        assertEquals(IntOffset(200, 200), button.point)
        // AR skips a duplicate camera image. The button must already be in place.
        assertFalse(scene.renderFrame(15, shouldPresent = { false }) {})
        assertEquals(IntOffset(200, 200), button.point)
        submit(20, 0.5f)
        assertEquals(IntOffset(600, 200), button.point)
        submit(30, 2f)
        assertNull(button.point)
        submit(40, 0f) // Back in sight of a model that never left.
        assertEquals(IntOffset(400, 200), button.point)
        assertFalse(layer.waiting)
        assertTrue(frames.stamps.isEmpty())
    }

    /** Filmed on a Galaxy A05s at 8 to 10 images per second: the pose of N-1 arrived with image N. */
    @Test
    fun aLateSurfaceViewKeepsTheButtonOnTheImageJustSubmitted() {
        attachSurface()
        submit(10, 0f)
        submit(20, 0f)
        frames.behind = true
        submit(30, -0.5f)
        assertEquals(IntOffset(200, 200), button.point)
        frames.accept = false
        assertFalse(scene.renderFrame(40) { model.position = Position() })
        assertEquals(IntOffset(200, 200), button.point)
        frames.accept = true
        submit(50, 0.5f)
        assertEquals(IntOffset(600, 200), button.point)
        submit(60, 2f)
        assertNull(button.point)
        frames.behind = false
        submit(70, 0.75f)
        assertEquals(IntOffset(700, 200), button.point)
    }

    @Test
    fun aButtonThatLeftWithItsModelWaitsForItAgain() {
        attachTexture()
        layer.add(anchor)
        submit(10, 0f)
        show(10)
        assertEquals(IntOffset(400, 200), button.point)

        // ModelNode(isVisible = visible) { if (visible) Hotspot(...) }
        layer.remove(anchor)
        model.isVisible = false
        submit(20, 0f)
        show(20)
        model.isVisible = true
        layer.add(anchor)
        assertNull("The last image has no model", button.point)
        submit(30, 0f)
        assertNull(button.point)
        show(30)
        assertEquals(IntOffset(400, 200), button.point)
    }

    @Test
    fun aSurfaceButtonWaitsUntilTheFirstImageOfItsModelIsFinished() {
        val gate = gate()
        attachSurface()
        layer.remove(anchor)
        submit(10, 0f) // Still without the model.
        layer.add(anchor)
        assertNull("The last image has no model", button.point)
        for (time in listOf(20L, 30L)) {
            assertTrue("Nothing else would draw image $time", gate.isDirty)
            gate.shouldRender(active = false, frameTimeNanos = time)
            frames.behind = time == 30L
            submit(time, 0f)
            assertNull("Image 20 can still be in progress", button.point)
        }
        submit(40, 0.5f) // beginFrame waited for image 20.
        assertEquals(IntOffset(600, 200), button.point)

        // A model shown again can have new materials to compile.
        frames.behind = false
        model.isVisible = false
        submit(50, 0f)
        assertNull(button.point)
        model.isVisible = true
        submit(60, 0f)
        assertNull(button.point)
        submit(70, 0f)
        assertEquals(IntOffset(400, 200), button.point)
        assertFalse(layer.waiting)
        scene.destroy()
        assertNull(button.point)
    }

    @Implements(Camera::class)
    class Lens {
        var x = 0.0
        @Implementation fun getScaling(out: DoubleArray) = out.apply { fill(1.0) }
        @Implementation fun getViewMatrix(out: DoubleArray) = identity(out).apply { this[12] = x }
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
