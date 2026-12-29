package io.github.sceneview.node

import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.Aabb
import io.github.sceneview.DEFAULT_FRAMING_PADDING
import io.github.sceneview.FitMode
import io.github.sceneview.FramingOptions
import io.github.sceneview.SceneAutoFitState
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.SceneStage
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.StageState
import io.github.sceneview.ViewportPadding
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.frameToBounds
import io.github.sceneview.managers.getWorldTransform
import io.github.sceneview.managers.setTransform
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.renderUnscaled
import io.github.sceneview.resolveStage
import io.github.sceneview.testing.ShadowFilamentEngine
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.worldToScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import kotlin.math.tan

/** Exercise the real node and viewport paths with the matrices gltfio gives us. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [ModelCameraTest.Instance::class, ModelCameraTest.Cameras::class, ModelCameraTest.Lens::class],
)
class ModelCameraTest {
    private val engine = FilamentWithoutJni.engine()
    private val camera = engine.getCameraComponent(7)!!
    private val lens = Shadow.extract<Lens>(camera)
    private val view = View.wrap(1L).also {
        it.camera = camera
        it.viewport = Viewport(0, 0, 800, 400)
    }

    private fun model() = ModelNode(FilamentWithoutJni.modelInstance(engine))

    @Test
    fun onlyTheActiveCameraKeepsItsHiddenModelAnimating() {
        val model = model()
        model.isVisible = false
        model.playingAnimations[0] = ModelNode.PlayingAnimation(loop = false)
        assertFalse(model.isFrameActive)
        model.cameraNodes.single().setView(view)
        assertTrue(model.isFrameActive)
        model.onFrame(System.nanoTime())
        assertTrue(model.playingAnimations.isEmpty())
        view.camera = null
        model.playingAnimations[0] = ModelNode.PlayingAnimation()
        assertFalse(model.isFrameActive)
    }

    @Test
    fun aWideShotKeepsBothEdgesInPortraitAndRecoversItsVerticalFieldOnReturn() {
        lens.scaleX = 0.5 // 2:1, vertical field of view 90 degrees
        val node = model().cameraNodes.single()
        node.setView(view)
        assertEquals(1.0, lens.scaleX, 0.0)
        assertEquals(0.012, node.focalLength, 1e-6)
        assertEquals(0.25f, node.near, 0f)
        assertEquals(40f, node.far, 0f)
        view.viewport = Viewport(0, 0, 400, 800)
        node.updateProjection()
        assertEquals(0.5, lens.x, 1e-6)
        assertEquals(0.25, lens.y, 1e-6)
        assertEquals(0.003, node.focalLength, 1e-6)
        node.far = 80f
        view.viewport = Viewport(0, 0, 800, 400)
        node.updateProjection()
        assertEquals(1.0, lens.y, 1e-6)
        assertEquals(80f, node.far, 0f)
    }

    @Test
    fun orthographicMagnitudesAreHalfExtentsAndChangingNearKeepsTheLens() {
        lens.ortho = true
        lens.x = 0.5 // gltfio: xmag 4, ymag 2
        val node = model().cameraNodes.single()
        node.near = 0.5f
        node.setView(view)
        assertEquals(Camera.Projection.ORTHO, lens.type)
        assertEquals(0.25, lens.x, 1e-6)
        assertEquals(0.5, lens.y, 1e-6)
        assertEquals(0.5f, node.near, 0f)
        assertEquals(40f, node.far, 0f)
        assertEquals(Double.POSITIVE_INFINITY, node.focalLength, 0.0)
        assertNull(node.framingFovDegrees)
        node.focalLength = 50.0
        node.updateProjection()
        assertEquals(0.050, node.focalLength, 1e-6)
        assertEquals(26.99, node.framingFovDegrees!!, 0.01)
        assertEquals(0.5f, node.near, 0f)
    }

    @Test
    @Config(shadows = [SplatNodeSizeTest.KeptTransforms::class])
    fun aStageRespectsAnExplicitProjectionAndItsPlanesWhenTheLensChanges() {
        val node = CameraNode(engine, 7)
        node.setView(view)
        val subject = object : RenderableNode(engine, 8) {
            override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 1f, 1f, 1f)
        }
        val state = SceneAutoFitState()
        val stage = StageState()
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true, orbit = false)
        fun frame() = stage.frame(
            state, node, listOf(subject), null, FramingOptions(DEFAULT_FRAMING_PADDING, FitMode.Corners, null),
            gestureInFlight = false, gestureDetector = null,
        )
        assertTrue(frame())
        assertFalse(frame())
        node.setProjection(Camera.Projection.ORTHO, -1.0, 1.0, -1.0, 1.0, 0.0, 40.0)
        assertFalse(frame())
        assertFalse(state.isFramingPending)
        assertEquals(Camera.Projection.ORTHO, lens.type)
        node.setProjection(fovInDegrees = 60.0, near = 0.1f, far = 80f)
        assertTrue(frame())
        assertEquals(60.0, node.framingFovDegrees!!, 1e-5)
        assertFalse(frame())
        stage.detach(node)
        assertEquals(80f, node.far, 0f)
    }

    @Test
    @Config(shadows = [SplatNodeSizeTest.KeptTransforms::class])
    fun anAppStillStandsItsOwnOrthographicCameraInFrontOfTheContent() {
        val node = CameraNode(engine, 7)
        node.setView(view)
        node.setProjection(Camera.Projection.ORTHO, -1.0, 1.0, -1.0, 1.0, 0.0, 40.0)
        assertTrue(node.frameToBounds(Aabb(Position(3f, 0f, 0f), Position(1f, 1f, 1f))))
        assertEquals(3f, node.worldPosition.x, 1e-3f)
        assertEquals(Camera.Projection.ORTHO, lens.type)
    }

    @Test
    fun changingNearPreservesTheAnglesOfAnOffCenterPerspectiveFrustum() {
        val node = model().cameraNodes.single()
        node.setView(view)
        node.setProjection(Camera.Projection.PERSPECTIVE, -0.1, 0.3, -0.2, 0.1, 0.25, 40.0)
        node.near = 1f
        node.far = 80f
        node.updateProjection()
        assertEquals(1.25, lens.x, 1e-6)
        assertEquals(0.5 / 0.3, lens.y, 1e-6)
        assertEquals(0.5, lens.offsetX, 1e-6)
        node.setProjection(Camera.Projection.ORTHO, -0.1, 0.3, -0.2, 0.1, 0.0, 40.0)
        node.near = 1f
        assertEquals(5.0, lens.x, 1e-6)
    }

    @Test
    fun anAppFieldOfViewBeforeAttachmentSurvivesPaddingAndReattachment() {
        val node = model().cameraNodes.single()
        node.setProjection(fovInDegrees = 60.0)
        node.setView(view)
        node.contentPadding = ViewportPadding(left = 400f)
        assertEquals(1.732, lens.x, 0.001)
        node.contentPadding = ViewportPadding.Zero
        node.near = 0.2f
        view.viewport = Viewport(0, 0, 400, 800)
        node.setView(view)
        assertEquals(1.732, lens.y, 0.001)
        assertEquals(3.464, lens.x, 0.001)
        assertEquals(0.2f, node.near, 0f)
        assertEquals(40f, node.far, 0f)
    }

    @Test
    fun aReusedInstanceStartsWithTheFileLensAgain() {
        val instance = FilamentWithoutJni.modelInstance(engine)
        val first = ModelNode(instance)
        first.cameraNodes.single().apply {
            setView(this@ModelCameraTest.view)
            focalLength = 50.0
            near = 0.1f
            far = 80f
        }
        first.destroy()
        val next = ModelNode(instance).cameraNodes.single()
        assertEquals(0.012, next.focalLength, 1e-6)
        assertEquals(0.25f, next.near, 0f)
        assertEquals(40f, next.far, 0f)
        next.setView(view)
        assertEquals(0.012, next.focalLength, 1e-6)
    }

    @Test
    fun aStageThatTakesThePoseLeavesTheFileLens() {
        val node = model().cameraNodes.single()
        node.setView(view)
        node.stageFocalLength = 50.0
        node.updateProjection()
        assertEquals(0.012, node.focalLength, 1e-6)
        node.stageFocalLength = null
        assertEquals(0.012, node.focalLength, 1e-6)
    }

    @Test
    @Config(shadows = [SplatNodeSizeTest.KeptTransforms::class, Draw::class])
    fun removingCameraScaleKeepsTheWholeBranchInPlaceDuringRender() {
        val renderer = Renderer.wrap(1L, engine)
        val transforms = engine.transformManager
        // Match Lens.getModelMatrix: scale x by two above the camera at (1, 0, 2).
        transforms.setTransform(6, Transform(Position(1f, 0f, 2f), scale = Scale(2f, 1f, 1f)))
        transforms.setParent(7, 6)
        transforms.setParent(8, 7)
        transforms.setParent(9, 8)
        transforms.setTransform(8, Transform(Position(x = 1f)))
        transforms.setTransform(9, Transform(Position(x = 2f, z = -2f)))
        val cameraPose = transforms.getWorldTransform(7)
        val meshPose = transforms.getWorldTransform(9)
        Shadow.extract<Draw>(renderer).duringRender = {
            assertEquals(Transform(Position(1f, 0f, 2f)), transforms.getWorldTransform(7))
            assertEquals(meshPose, transforms.getWorldTransform(9))
            error("render failed")
        }
        assertThrows(IllegalStateException::class.java) { renderer.renderUnscaled(view) }
        assertEquals(cameraPose, transforms.getWorldTransform(7))
        assertEquals(meshPose, transforms.getWorldTransform(9))
    }

    @Test
    @Config(shadows = [SplatNodeSizeTest.KeptTransforms::class, Draw::class])
    fun removingCameraScaleWorksWithoutChildren() {
        val renderer = Renderer.wrap(1L, engine)
        val transforms = engine.transformManager
        transforms.setTransform(6, Transform(Position(1f, 0f, 2f), scale = Scale(2f, 1f, 1f)))
        transforms.setParent(7, 6)
        val cameraPose = transforms.getWorldTransform(7)
        Shadow.extract<Draw>(renderer).duringRender = {
            assertEquals(Transform(Position(1f, 0f, 2f)), transforms.getWorldTransform(7))
        }
        renderer.renderUnscaled(view)
        assertEquals(cameraPose, transforms.getWorldTransform(7))
        val kept = Shadow.extract<SplatNodeSizeTest.KeptTransforms>(transforms)
        assertNull(kept.childBuffer)
    }

    @Test
    @Config(shadows = [SplatNodeSizeTest.KeptTransforms::class, Draw::class])
    fun removingCameraScaleReusesStorageWhenAChildLeaves() {
        val renderer = Renderer.wrap(1L, engine)
        val transforms = engine.transformManager
        val kept = Shadow.extract<SplatNodeSizeTest.KeptTransforms>(transforms)
        transforms.setTransform(7, Transform(Position(1f, 0f, 2f), scale = Scale(2f, 1f, 1f)))
        transforms.setParent(8, 7)
        transforms.setParent(9, 7)
        transforms.setTransform(9, Transform(Position(x = 2f)))
        Shadow.extract<Draw>(renderer).duringRender = {
            assertEquals(Transform(Position(1f, 0f, 2f)), transforms.getWorldTransform(7))
            assertEquals(Transform(Position(1f, 0f, 2f), scale = Scale(2f, 1f, 1f)), transforms.getWorldTransform(8))
        }
        renderer.renderUnscaled(view)
        val buffer = checkNotNull(kept.childBuffer)
        transforms.setParent(9, 0)
        transforms.setTransform(9, Transform(Position(x = 4f)))
        renderer.renderUnscaled(view)
        assertSame(buffer, kept.childBuffer)
        assertEquals(Transform(Position(x = 4f)), transforms.getWorldTransform(9))
    }

    @Implements(Renderer::class)
    class Draw {
        lateinit var duringRender: () -> Unit
        @Implementation fun render(view: View) = duringRender()
    }

    @Test
    fun aPixelAndItsRayIgnoreTheScaleInTheRestoredCameraTransform() {
        // A 90 degree vertical field on an 800 x 400 view. The camera is at (1, 0, 2).
        lens.x = 0.5
        val point = Position(2f, 0.5f, 0f)
        val pixel = checkNotNull(view.worldToScreen(point))
        assertEquals(500f, pixel.x, 0.001f)
        assertEquals(150f, pixel.y, 0.001f)
        val ray = checkNotNull(view.screenToRay(500f, 150f))
        val hit = ray.origin + ray.direction * (-ray.origin.z / ray.direction.z)
        assertEquals(point.x, hit.x, 1e-4f)
        assertEquals(point.y, hit.y, 1e-4f)
    }

    @Test
    fun pickingStillWorksWhenTheFileOmitsTheFarPlane() {
        // gltfio uses 100 million meters. In a float matrix that puts the far plane at infinity.
        lens.f = 1e8
        val node = model().cameraNodes.single()
        node.setView(view)
        val ray = checkNotNull(view.screenToRay(500f, 150f))
        val hit = ray.origin + ray.direction * (-ray.origin.z / ray.direction.z)
        assertEquals(2f, hit.x, 1e-4f)
        assertEquals(0.5f, hit.y, 1e-4f)
        @Suppress("DEPRECATION")
        val legacy = node.screenPointToRay(500f, 150f)
        val legacyHit = legacy.getPoint(-legacy.getOrigin().z / legacy.getDirection().z)
        assertEquals(2f, legacyHit.x, 1e-4f)
    }

    @Test
    fun switchingAwayKeepsTheModelsChildUntilTheModelLeaves() {
        val model = model()
        val embedded = model.cameraNodes.single()
        val child = Node(engine, 8).apply { parent = embedded }
        val manager = SceneNodeManager(Scene.wrap(1L), CollisionSystem(view))
        manager.addNode(embedded)
        manager.addNode(model)
        manager.removeNode(embedded)
        assertSame(manager.scene, child.attachedScene)
        assertSame(manager.collisionSystem, child.collisionSystem)
        manager.removeNode(model)
        assertNull(child.attachedScene)
        assertNull(child.collisionSystem)
    }

    @Implements(FilamentInstance::class)
    class Instance {
        @Suppress("FunctionOnlyReturningConstant") // Robolectric calls it in place of the real one.
        @Implementation fun getRoot() = 100
        @Implementation fun getEntities() = intArrayOf(7)
    }

    @Implements(Engine::class)
    class Cameras : ShadowFilamentEngine() {
        private val camera = Camera.wrap(7L)
        @Implementation fun getCameraComponent(entity: Int) = camera.takeIf { entity == 7 }
    }

    @Implements(Camera::class)
    class Lens {
        @Suppress("FunctionOnlyReturningConstant")
        @Implementation fun getEntity() = 7
        var scaleX = 1.0
        var x = 1.0
        var y = 1.0
        var offsetX = 0.0
        var ortho = false
        val type get() = if (ortho) Camera.Projection.ORTHO else Camera.Projection.PERSPECTIVE
        private var n = 0.25
        var f = 40.0
        @Implementation fun getNear() = n
        @Implementation fun getCullingFar() = f
        @Implementation fun getFocalLength() = 0.012 * y
        @Implementation fun getScaling(out: DoubleArray) = out.apply { fill(1.0); this[0] = scaleX }
        @Implementation fun setScaling(sx: Double, sy: Double) { scaleX = sx }
        @Implementation fun getModelMatrix(out: DoubleArray) = doubleArrayOf(
            2.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 1.0, 0.0, 2.0, 1.0,
        ).copyInto(out)
        @Implementation fun getViewMatrix(out: DoubleArray) = getModelMatrix(out).apply {
            this[0] = 0.5
            this[12] = -0.5
            this[14] = -2.0
        }
        @Implementation fun getProjectionMatrix(out: DoubleArray?) = (out ?: DoubleArray(16)).apply {
            this[0] = x
            this[5] = y
            this[15] = if (ortho) 1.0 else 0.0
        }
        @Implementation fun getCullingProjectionMatrix(out: DoubleArray) = getProjectionMatrix(out).apply {
            this[10] = (f + n) / (n - f)
            this[11] = -1.0
            this[14] = 2 * f * n / (n - f)
        }
        @Implementation fun setProjection(
            projection: Camera.Projection, left: Double, right: Double, bottom: Double, top: Double,
            near: Double, far: Double,
        ) {
            ortho = projection == Camera.Projection.ORTHO
            n = near
            f = far
            x = (if (ortho) 2.0 else 2 * n) / (right - left)
            y = (if (ortho) 2.0 else 2 * n) / (top - bottom)
            offsetX = (right + left) / (right - left)
        }
        @Implementation fun setLensProjection(mm: Double, aspect: Double, near: Double, far: Double) {
            ortho = false
            n = near
            f = far
            y = mm / 12
            x = y / aspect
        }
        @Implementation fun setProjection(
            degrees: Double, aspect: Double, near: Double, far: Double, direction: Camera.Fov,
        ) {
            assertEquals(Camera.Fov.VERTICAL, direction)
            setLensProjection(12 / tan(Math.toRadians(degrees / 2)), aspect, near, far)
        }
    }
}
