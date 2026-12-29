package io.github.sceneview

import android.animation.ValueAnimator
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.utils.Manipulator
import dev.romainguy.kotlin.math.length
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.camera.CameraPose
import io.github.sceneview.camera.CameraPosePath
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.DoubleTapPolicy
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.model.RestPoseBounds
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.LightNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeRenderableFrameWorkTest
import io.github.sceneview.node.Node
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.node.TextNode
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.testing.HeadlessComposition
import io.github.sceneview.testing.ShadowFilamentEngine
import kotlin.math.abs
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Real framing pass, orbit, and Compose binding. Only Filament's native input is simulated. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SplatNodeSizeTest.KeptTransforms::class,
        SceneCameraStateTest.NativeOrbit::class,
        SceneCameraStateTest.CameraEngine::class,
    ],
)
class SceneCameraStateTest {
    private val engine = FilamentWithoutJni.engine()
    private inner class FakeCamera : CameraNode(engine, 1) {
        // Assigned in millimetres, read in metres.
        private var projectedLens = 0.028
        override var focalLength: Double
            get() = projectedLens
            set(value) { super.focalLength = value }
        override var near = 0.01f
        override var far = 1000f
        override var worldPosition = Position()
        override fun updateProjection(focalLength: Double, near: Float, far: Float, aspect: Double) {
            projectedLens = focalLength / 1000.0
            onComponentChanged()
        }

        init {
            setView(View.wrap(1L).apply { viewport = Viewport(0, 0, 800, 600) })
        }
    }
    private var camera = FakeCamera()
    private val subject = object : RenderableNode(engine, 2) {
        override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 1f, 1f, 1f)
    }
    private val stage = StageState()
    private val fit = SceneAutoFitState()
    private val center = SceneAutoCenterState()
    private val swap = stage.swapContinuity
    private val gate = FrameRateGate()
    private lateinit var state: SceneCameraState
    private val orbit get() = checkNotNull(stage.manipulator)

    private fun TestScope.bind(manipulator: CameraGestureDetector.CameraManipulator? = stage.manipulator) =
        HeadlessComposition(this) {
            state = rememberSceneCameraState()
            BindSceneCameraState(state, stage, manipulator, gate)
        }

    private fun frame(
        nodes: List<Node> = listOf(subject),
        centered: Boolean = false,
        gesture: CameraGestureDetector? = null,
    ): Boolean {
        val framed = stage.frame(
            fit, camera, nodes, center.takeIf { centered },
            FramingOptions(DEFAULT_FRAMING_PADDING, FitMode.Corners, null),
            gestureInFlight = gesture != null, gestureDetector = gesture,
        )
        stage.manipulatorOr(null)?.let {
            stage.resumeOrbit(camera, it)
            it.update(1f / 60f)
            camera.moveFor(it, it.getTransform())
            camera.worldPosition = it.getTransform().position
        }
        return framed
    }

    private fun studio() {
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame())
        assertFalse(frame())
        assertTrue(fit.didFit)
    }

    @Test
    fun aSquareCardThatGrowsReframesOnlyWhenItsTurningRoomChanges() {
        subject.axisAlignedBoundingBox = Box(0f, 0f, 0f, 0.05f, 0.05f, 1f)
        stage.density = 2f
        camera.resizeViewport(280, 280)
        studio()
        assertEquals(2.05f, fit.fitDistance, 0.01f)
        camera.resizeViewport(318, 318)
        assertFalse(frame())
        camera.resizeViewport(800, 800)
        assertTrue("140 to 400 dp, still square", frame())
        assertEquals(2.90f, fit.fitDistance, 0.01f)
        assertFalse(frame())
        stage.density = 3f
        assertTrue("same pixels, now below 360 dp", frame())
        assertEquals(2.39f, fit.fitDistance, 0.01f)
    }

    @Test
    fun disablingGesturesMakesRoomForAFullTurnAndEnablingThemHomesANewOrbit() {
        subject.axisAlignedBoundingBox = Box(0f, 0f, 0f, 0.05f, 0.05f, 1f)
        camera.resizeViewport(400, 400)
        studio()
        val first = orbit
        stage.plan = stage.plan.copy(orbit = false)
        assertTrue(frame())
        assertEquals(3.41f, fit.fitDistance, 0.01f)
        assertFalse(frame())
        stage.plan = stage.plan.copy(orbit = true)
        assertTrue(frame())
        assertNotSame(first, orbit)
        assertEquals(2.90f, fit.fitDistance, 0.01f)
    }

    @Test
    fun aNewLensRefitsUntilThePersonTakesTheCamera() {
        studio()
        val distance = fit.fitDistance
        camera.focalLength = 70.0
        assertTrue(frame())
        assertTrue(fit.fitDistance > distance)
        camera.focalLength = 70.0
        assertFalse(frame())
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 150f)
        frame()
        val away = camera.worldPosition
        camera.focalLength = 28.0
        camera.resizeViewport(120, 120)
        assertFalse(frame())
        assertEquals(away, camera.worldPosition)
    }

    @Test
    fun autoFitUsesTheSameInputsOutsideAStage() {
        fun fitWith(padding: Float) = fit.maybeFit(camera, subject, padding, FitMode.Corners)
        assertTrue(fitWith(0.1f))
        assertFalse(fitWith(0.1f))
        val first = fit.fitDistance
        assertTrue(fitWith(0.4f))
        assertEquals(first * 1.4f / 1.1f, fit.fitDistance, 1e-4f)
        assertFalse(fitWith(0.4f))
        camera.focalLength = 70.0
        assertTrue(fitWith(0.4f))
        assertTrue(fit.fitDistance > 2f * first)
        assertFalse(fitWith(0.4f))
        camera.focalLength = Double.POSITIVE_INFINITY
        assertFalse(fitWith(0.4f))
        assertFalse(fit.isFramingPending)
        assertEquals(0f, fit.fitDistance, 0f)
    }

    @Test
    fun aParallelProjectionHasNoFitDistanceAndCanSleepUntilALensReturns() {
        camera.focalLength = Double.POSITIVE_INFINITY
        val old = camera.worldPosition
        assertFalse(fit.maybeFit(camera, subject))
        assertFalse(fit.isFramingPending)
        assertEquals(0f, camera.fitDistanceForContent(subject), 0f)
        assertFalse(camera.frameToContent(subject))
        val bounds = subject.axisAlignedBoundingBox.toAabb()
        assertFalse(camera.frameToBounds(bounds))
        assertNull(camera.fitToBounds(bounds))
        assertEquals(old, camera.worldPosition)
        camera.focalLength = 50.0
        assertTrue(fit.maybeFit(camera, subject))
    }

    @Test
    fun aReplacementUnderTheFingerStartsItsOwnOrbitAtTheNextTouchPosition() {
        val pivot = Node(engine, 3).apply { childNodes = setOf(subject) }
        val root = Node(engine, 4).apply { childNodes = setOf(pivot) }
        val roots = listOf(root)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        repeat(2) {
            center.maybeCenter(root)
            frame(roots, centered = true)
        }
        val first = orbit
        val firstFar = camera.far
        val detector = CameraGestureDetector({ 600 }, first).apply { orbitTouchSlop = 8f }
        fun touch(action: Int, x: Float) {
            val event = MotionEvent.obtain(100L, 150L, action, x, 200f, 0)
            detector.onTouchEvent(event)
            event.recycle()
        }
        stage.onTouch()
        touch(MotionEvent.ACTION_DOWN, 300f)
        touch(MotionEvent.ACTION_MOVE, 420f)
        assertFalse(frame(roots, centered = true, gesture = detector))
        assertTrue(stage.cameraTaken)

        pivot.childNodes = setOf(object : RenderableNode(engine, 5) {
            override var axisAlignedBoundingBox = Box(500f, 0f, 0f, 20f, 20f, 20f)
        })
        assertTrue("before UP", frame(roots, centered = true, gesture = detector))
        assertEquals(-500f, root.position.x, 1e-4f)
        assertEquals(0f, fit.lastFitBounds.center.x, 1e-4f)
        assertTrue(camera.far > firstFar * 10f)
        assertFalse(stage.cameraTaken)
        assertNotSame(first, orbit)
        assertSame(orbit, detector.cameraManipulator)
        assertFalse(first.isCoasting)
        val home = camera.worldPosition
        touch(MotionEvent.ACTION_MOVE, 610f)
        assertFalse(frame(roots, centered = true, gesture = detector))
        assertEquals("no delta from the old grab", home, camera.worldPosition)
        touch(MotionEvent.ACTION_MOVE, 655f)
        assertFalse(frame(roots, centered = true, gesture = detector))
        assertTrue(stage.cameraTaken)
        assertNotEquals(home, camera.worldPosition)
        touch(MotionEvent.ACTION_UP, 655f)
        assertFalse(frame(roots, centered = true))
    }

    @Test
    fun twoPartialSwapsKeepTheOrbitEvenAfterBothOriginalMeshesHaveLeft() {
        fun mesh(id: Int) = object : RenderableNode(engine, id) {
            override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 1f, 1f, 1f)
        }
        val b = mesh(4)
        val c = mesh(5)
        val d = mesh(6)
        val pivot = Node(engine, 3).apply { childNodes = setOf(subject, b) }
        val roots = listOf(pivot)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame(roots))
        val original = orbit
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 150f)
        frame(roots)
        val away = camera.worldPosition
        pivot.childNodes = setOf(c, b)
        assertFalse(frame(roots))
        pivot.childNodes = setOf(c, d)
        assertFalse("C is still in view", frame(roots))
        assertSame(original, orbit)
        assertEquals(away, camera.worldPosition)
        pivot.childNodes = setOf(subject)
        assertTrue("neither C nor D remains", frame(roots))
    }

    @Test
    @Config(shadows = [
        TextNodeTextureUpdateTest.GpuTextures::class,
        TextNodeTextureUpdateTest.GpuUploads::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuSamplers::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
    ])
    fun aLabelCanBeTheSubjectOrFollowTheNextBike() {
        repeat(2) { TextNodeTextureUpdateTest.Gpu.entity() } // The camera and subject use 1 and 2.
        val loader = MaterialLoader(engine, RuntimeEnvironment.getApplication())
        fun label(text: String) = object : TextNode(loader, text) {
            override var axisAlignedBoundingBox: Box
                get() = Box(0f, 0f, 0f, 0.3f, 0.1f, 0f)
                set(_) = Unit
        }
        fun takeCamera(node: Node) {
            stage.onTouch()
            orbit.scrollUpdate(0, 0, 100f, 200f)
            repeat(2) { frame(listOf(node)) }
            assertTrue(stage.cameraTaken)
        }
        val name = label("City bike")
        val next = object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 8f, 8f, 8f)
        }
        name.position = Position(y = 1.2f)
        name.parent = subject
        studio()
        assertEquals(1.3f, fit.lastFitBounds.max.y, 1e-4f)
        takeCamera(subject)

        // Compose keeps the label when a preloaded instance changes in the same slot.
        name.parent = next
        assertTrue("the bike changed", frame(listOf(next)))
        assertFalse(stage.cameraTaken)
        assertEquals(8f, fit.lastFitBounds.halfExtent.x, 1e-4f)

        stage.clear()
        fit.reset()
        name.parent = null
        assertTrue(frame(listOf(name)))
        takeCamera(name)
        assertFalse("a mesh joined the text", frame(listOf(name, subject)))
        assertFalse("the original text remains", frame(listOf(name)))
        assertTrue("the only text changed", frame(listOf(label("Road bike"))))
    }

    @Test
    fun aProductInsertedHiddenIsFramedWhenItShows() {
        val pivot = Node(engine, 3).apply { childNodes = setOf(subject) }
        val roots = listOf(pivot)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame(roots))
        val original = orbit
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 150f)
        frame(roots)
        val next = object : RenderableNode(engine, 4) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 8f, 8f, 8f)
        }.apply { isVisible = false }
        pivot.childNodes = setOf(next)
        assertFalse("nothing to see yet", frame(roots))
        next.isVisible = true
        assertTrue(frame(roots))
        assertNotSame(original, orbit)
        assertEquals(50f, fit.lastFitBounds.center.x, 1e-4f)
    }

    @Test
    fun recenterWakesALatchedStageAndReturnsWithoutReplacingTheOrbitOrSubject() = runTest {
        studio()
        val original = orbit
        val home = original.getTransform()
        val composition = bind()
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame() }
        assertTrue(stage.cameraTaken)
        val away = camera.worldPosition
        gate.shouldRender(false, 1L)
        assertFalse(gate.isDirty)

        state.recenter()
        assertTrue(gate.isDirty)
        assertTrue("a settled fit must run again", frame())
        assertFalse(stage.cameraTaken)
        assertTrue(orbit.isFrameActive)
        assertNotEquals(away, camera.worldPosition)
        assertNotEquals(home.position, camera.worldPosition)
        repeat(60) { frame() }
        assertSame(original, orbit)
        assertEquals(home, orbit.getTransform())
        assertFalse(orbit.isFrameActive)
        assertTrue(fit.didFit)
        assertFalse(fit.isFramingPending)
        composition.dispose()
    }

    @Test
    fun recenterMeasuresTheCurrentContentAndViewportAndTheNextGestureWins() = runTest {
        studio()
        val composition = bind()
        val first = camera.worldPosition
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 150f)
        repeat(2) { frame() }
        val away = camera.worldPosition
        subject.axisAlignedBoundingBox = Box(5f, 0f, 0f, 2f, 1f, 1f)
        camera.resizeViewport(300, 900)
        assertFalse(frame())
        assertEquals("manual framing survives a resize", away, camera.worldPosition)

        state.recenter()
        assertTrue(frame())
        assertEquals(5f, fit.lastFitBounds.center.x, 1e-4f)
        assertTrue(camera.worldPosition.z > away.z)
        repeat(60) { frame() }
        val resizedHome = camera.worldPosition
        assertTrue(resizedHome.z > first.z * 2f)
        assertTrue(resizedHome.x > 5f)
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame() }
        state.recenter()
        frame()
        stage.onTouch()
        orbit.grabBegin(0, 0, false)
        val interrupted = camera.worldPosition
        repeat(60) { frame() }
        assertTrue(stage.cameraTaken)
        assertEquals(interrupted, camera.worldPosition)
        assertNotEquals(resizedHome, interrupted)
        composition.dispose()
    }

    @Test
    fun resizingMidReturnRetargetsTheGlideAndTightensClipPlanesOnlyOnArrival() = runTest {
        studio()
        val composition = bind()
        val original = orbit
        val far = camera.far
        subject.axisAlignedBoundingBox = Box(0f, 0f, 0f, 0.01f, 0.01f, 0.01f)
        state.recenter()
        repeat(5) { frame() }
        assertTrue(orbit.isFrameActive)
        assertEquals(far, camera.far, 0f)
        val firstFit = fit.fitDistance
        val beforeResize = camera.worldPosition
        camera.resizeViewport(300, 900)
        assertTrue(frame())
        assertSame(original, orbit)
        assertTrue(fit.fitDistance > firstFit)
        assertTrue(camera.worldPosition.z > beforeResize.z * 0.9f)
        assertEquals(far, camera.far, 0f)
        repeat(60) { frame() }
        assertFalse(orbit.isFrameActive)
        assertSame(original, orbit)
        val landed = camera.worldPosition
        val settledFar = camera.far
        assertTrue(settledFar < far)
        composition.dispose()

        // The destination is exactly the first framing of this subject in the new viewport.
        stage.clear()
        fit.reset()
        assertTrue(frame())
        assertEquals(camera.worldPosition, landed)
        assertEquals(camera.far, settledFar, 0f)
    }

    @Test
    fun anotherSubjectArrivingMidReturnIsFramedAtOnceSoATouchCannotLoseIt() = runTest {
        studio()
        val composition = bind()
        val home = camera.worldPosition
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame() }
        state.recenter()
        repeat(3) { frame() }
        assertTrue(orbit.isRecentering)

        val next = listOf(object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 1f, 1f, 1f)
        })
        fit.reset()
        assertTrue(frame(next))
        stage.onTouch()
        orbit.stopInertia()
        repeat(30) { frame(next) }
        val off = camera.worldPosition - home - Position(x = 50f)
        assertTrue("the same view, 50 m to the right: $off", maxOf(abs(off.x), abs(off.y), abs(off.z)) < 1e-4f)
        composition.dispose()
    }

    @Test
    fun anotherSubjectOfAnySizeArrivingMidReturnGetsItsOwnFramingAndPlanes() = runTest {
        val light = LightNode(engine, 7)
        val wrong = mutableListOf<String>()
        for ((from, to) in listOf(0.05f to 1f, 1f to 0.05f)) for (kept in listOf(emptyList(), listOf(light))) {
            val case = "$from to $to, ${kept.size} light"
            stage.clear()
            fit.reset()
            subject.axisAlignedBoundingBox = Box(0f, 0f, 0f, from, from, from)
            stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
            assertTrue(frame(listOf(subject) + kept))
            val composition = bind()
            stage.onTouch()
            orbit.scrollUpdate(0, 0, 100f, 200f)
            repeat(2) { frame(listOf(subject) + kept) }
            state.recenter()
            repeat(3) { frame(listOf(subject) + kept) }
            assertTrue(case, orbit.isRecentering)

            val next = listOf(object : RenderableNode(engine, 6) {
                override var axisAlignedBoundingBox = Box(0f, 0f, 0f, to, to, to)
            }) + kept
            fit.reset()
            assertTrue(case, frame(next))
            if (orbit.isRecentering) wrong += "$case: glides"
            repeat(60) { frame(next) }
            val settled = Triple(camera.worldPosition, camera.near, camera.far)
            composition.dispose()

            // Nobody touched the screen: the same as a scene that starts with this subject.
            stage.clear()
            fit.reset()
            assertTrue(case, frame(next))
            val fresh = Triple(camera.worldPosition, camera.near, camera.far)
            if (settled != fresh) wrong += "$case: $settled instead of $fresh"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun aLightThatStaysDoesNotKeepTheCameraFromTheNextSubject() = runTest {
        val light = LightNode(engine, 7)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame(listOf(subject, light)))
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame(listOf(subject, light)) }
        assertTrue(stage.cameraTaken)
        fit.reset()
        assertFalse("the same subject stays where the person put it", frame(listOf(subject, light)))

        val next = object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 1f, 1f, 1f)
        }
        assertTrue(frame(listOf(next, light)))
        assertFalse(stage.cameraTaken)
    }

    @Test
    fun aNewOriginUnderAPivotResetsCenterAndFitEvenWhenTheSizeStaysTheSame() {
        val pivot = Node(engine, 3).apply { childNodes = setOf(subject) }
        val root = Node(engine, 4).apply { childNodes = setOf(pivot) }
        val roots = listOf(root)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        repeat(2) {
            center.maybeCenter(root)
            frame(roots, centered = true)
        }
        assertTrue(center.didCenter && fit.didFit)
        val home = camera.worldPosition
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame(roots, centered = true) }
        assertTrue(stage.cameraTaken)

        pivot.childNodes = setOf(object : RenderableNode(engine, 5) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 1f, 1f, 1f)
        })
        assertTrue(frame(roots, centered = true))
        assertEquals(-50f, root.position.x, 1e-4f)
        assertEquals(0f, fit.lastFitBounds.center.x, 1e-4f)
        assertEquals(home, camera.worldPosition)
        assertFalse(orbit.isRecentering)
    }

    @Test
    fun replacingEveryMeshUnderTheSamePivotReframesAfterAnOrbit() {
        var reads = 0
        val pivot = object : Node(engine, 3) {
            override var isVisible: Boolean
                get() {
                    reads++
                    return super.isVisible
                }
                set(value) { super.isVisible = value }
        }
        val roots = listOf(pivot)
        val second = object : RenderableNode(engine, 4) {
            override var axisAlignedBoundingBox = Box(2f, 0f, 0f, 1f, 1f, 1f)
        }
        val next = object : RenderableNode(engine, 5) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 8f, 8f, 8f)
        }
        pivot.childNodes = setOf(subject, second)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame(roots))
        assertFalse(frame(roots))
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame(roots) }
        assertTrue(stage.cameraTaken)
        val original = orbit
        val away = camera.worldPosition

        pivot.addChildNode(next)
        assertFalse("added a mesh", frame(roots))
        pivot.removeChildNode(subject)
        assertFalse("one original mesh remains", frame(roots))
        assertSame(original, orbit)
        assertEquals(away, camera.worldPosition)
        reads = 0
        repeat(20) { assertFalse(frame(roots)) }
        assertEquals("a settled pivot should cost no walks", 0, reads)

        pivot.removeChildNode(second)
        assertFalse("the mesh that joined earlier is still there", frame(roots))
        assertSame(original, orbit)
        pivot.childNodes = setOf(object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 8f, 8f, 8f)
        })
        assertTrue("only the pivot survived", frame(roots))
        assertFalse(stage.cameraTaken)
        assertNotSame(original, orbit)
        assertEquals(50f, fit.lastFitBounds.center.x, 1e-4f)
        assertEquals(8f, fit.lastFitBounds.halfExtent.x, 1e-4f)
    }

    @Test
    fun hidingTheSubjectThenAddingANodeLeavesTheCameraWithThePerson() {
        val pivot = Node(engine, 3).apply { childNodes = setOf(subject) }
        val roots = listOf(pivot)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame(roots))
        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame(roots) }
        assertTrue(stage.cameraTaken)
        val away = camera.worldPosition

        subject.isVisible = false
        pivot.addChildNode(object : RenderableNode(engine, 5) {
            override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 1f, 1f, 1f)
        })
        assertFalse(frame(roots))
        assertTrue(stage.cameraTaken)
        assertEquals(away, camera.worldPosition)
    }

    @Test
    fun draggingFromTheSecondDownKeepsTheWidePlanesAndOwnsTheCameraAfterResize() = runTest {
        studio()
        val composition = bind()
        val far = camera.far
        subject.axisAlignedBoundingBox = Box(0f, 0f, 0f, 0.01f, 0.01f, 0.01f)
        val detector = CameraGestureDetector({ 600 }, orbit)
        // The app receives the double tap between the detector's zoom and its second DOWN.
        val down = MotionEvent.obtain(100L, 100L, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        stage.onTouch()
        detector.onDoubleTap(down)
        state.recenter()
        detector.onTouchEvent(down)
        down.recycle()
        assertTrue(frame())
        assertTrue(orbit.isRecentering)
        val beforeDrag = camera.worldPosition
        for (action in listOf(MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(100L, 150L, action, 120f, 0f, 0)
            detector.onTouchEvent(event)
            event.recycle()
        }
        assertFalse(orbit.isRecentering)
        frame()
        assertNotEquals(beforeDrag, camera.worldPosition)
        assertEquals("the destination's far plane would hide the subject", far, camera.far, 0f)
        assertTrue(stage.cameraTaken)
        val released = camera.worldPosition
        camera.resizeViewport(300, 900)
        fit.reset()
        assertFalse(frame(listOf(subject, Node(engine, 3))))
        assertEquals(released, camera.worldPosition)

        // Gone and back, it still sees that far.
        stage.detach(camera)
        assertEquals("given back", 1000f, camera.far, 0f)
        stage.attach(camera, camera.transform)
        assertFalse(frame())
        assertEquals(released, camera.worldPosition)
        assertEquals("the camera came back blind to its subject", far, camera.far, 0f)
        composition.dispose()
    }

    @Test
    fun pressingRecenterDuringAnOrbitYieldsToTheSameFinger() = runTest {
        studio()
        val composition = bind()
        var clock = 0L
        orbit.nanoTime = { clock }
        stage.onTouch()
        orbit.grabBegin(0, 0, false)
        orbit.grabUpdate(80, 0)
        frame()
        state.recenter()
        assertTrue(frame())
        val returning = camera.worldPosition
        clock += 16_000_000L
        orbit.grabUpdate(80, 0)
        assertTrue("a stationary sample leaves the return alone", orbit.isRecentering)
        clock += 16_000_000L
        orbit.grabUpdate(110, 0)
        assertFalse("a drag does not need another DOWN", orbit.isRecentering)
        val released = orbit.getTransform().position
        assertNotEquals(returning, released)
        // Hold still before lifting. A flick would rightly keep moving under its own inertia.
        clock += 200_000_000L
        orbit.grabEnd()
        assertFalse(orbit.isCoasting)
        repeat(30) { frame() }
        assertTrue(stage.cameraTaken)
        assertEquals(released, camera.worldPosition)
        composition.dispose()
    }

    @Test
    fun aPinchCanCancelAQueuedReturnBeforeTheNextFrame() = runTest {
        studio()
        val composition = bind()
        stage.onTouch()
        orbit.scrollBegin(0, 0, 100f)
        orbit.scrollUpdate(0, 0, 100f, 110f)
        state.recenter()
        orbit.scrollUpdate(0, 0, 110f, 140f)
        orbit.scrollEnd()
        val released = orbit.getTransform().position
        assertFalse(stage.recenterPending)
        repeat(30) { frame() }
        assertTrue(stage.cameraTaken)
        assertEquals(released, camera.worldPosition)
        composition.dispose()
    }

    @Test
    fun aPinchCanInterruptAnOrbitReturnButLiftingAloneDoesNotRestartItsFling() {
        val camera = createDefaultCameraManipulator(eyePosition = Position(z = 4f))
        val home = camera.getTransform()
        var clock = 0L
        camera.nanoTime = { clock }
        camera.scrollBegin(0, 0, 100f)
        camera.scrollUpdate(0, 0, 100f, 130f)
        clock += 16_000_000L
        camera.scrollUpdate(0, 0, 130f, 160f)
        assertTrue(camera.recenter())
        camera.update(0.05f)
        camera.scrollUpdate(0, 0, 160f, 180f)
        assertFalse(camera.isRecentering)
        clock += 16_000_000L
        camera.scrollUpdate(0, 0, 180f, 210f)
        assertTrue(camera.recenter())
        camera.scrollEnd()
        assertFalse(camera.isCoasting)
        camera.update(1f)
        assertEquals(home, camera.getTransform())
        assertTrue("already home still counts as handled", camera.recenter())
        assertFalse(camera.isFrameActive)
    }

    @Test
    fun aSecondRequestDuringTheGlideKeepsTheSameTrajectory() = runTest {
        studio()
        val composition = bind()
        fun trajectory(repeatRequest: Boolean) = buildList {
            orbit.scrollUpdate(0, 0, 100f, 200f)
            state.recenter()
            repeat(40) {
                if (repeatRequest && it == 8) state.recenter()
                frame()
                add(camera.worldPosition)
            }
        }
        val once = trajectory(false)
        val twice = trajectory(true)
        once.indices.forEach { assertEquals("frame $it", once[it], twice[it]) }
        composition.dispose()
    }

    @Test
    fun doubleTapRecenterCancelsTheCloseUpAndRefitsAnAutoCenteredGroup() = runTest {
        val group = Node(engine, 3).apply { childNodes = setOf(subject) }
        val roots = listOf(group)
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        assertTrue(frame(roots, centered = true))
        assertFalse(frame(roots, centered = true))
        val composition = bind()
        val home = camera.worldPosition
        // The camera detector gets the second DOWN before the app's onDoubleTap callback.
        stage.onTouch()
        orbit.doubleTapZoom(20, 20, true)
        assertTrue(orbit.isFrameActive)
        state.recenter()
        repeat(30) { frame(roots, centered = true) }
        assertEquals(home, camera.worldPosition)
        assertFalse(orbit.isFrameActive)
        assertFalse(stage.cameraTaken)

        stage.onTouch()
        orbit.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame(roots, centered = true) }
        val second = object : RenderableNode(engine, 4) {
            override var axisAlignedBoundingBox = Box(5f, 0f, 0f, 1f, 1f, 1f)
        }
        second.parent = group
        fit.reset()
        assertFalse(frame(roots, centered = true))
        state.recenter()
        state.recenter()
        repeat(60) { frame(roots, centered = true) }
        assertEquals(6f, fit.lastFitBounds.max.x, 1e-4f)
        assertTrue(camera.worldPosition.z > home.z)
        assertSame(group, subject.parent)
        assertSame(group, second.parent)
        composition.dispose()
    }

    @Test
    fun recenterWithNoContentCanSleepAndFirstContentStillCuts() = runTest {
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        val composition = bind()
        state.recenter()
        assertFalse(frame(emptyList()))
        assertFalse(fit.isFramingPending)
        assertFalse(stage.recenterPending)
        fit.reset()
        assertTrue(frame())
        assertFalse(orbit.isFrameActive)
        assertFalse(swap.isBlending)
        composition.dispose()
    }

    @Test
    fun recenterHonorsDisabledAnimationsAndTheMostRecentResetHome() = runTest {
        val custom = createDefaultCameraManipulator(eyePosition = Position(z = 4f))
        val composition = bind(custom)
        custom.scrollUpdate(0, 0, 100f, 150f)
        custom.resetHome()
        val newHome = custom.getTransform()
        custom.scrollUpdate(0, 0, 100f, 150f)
        val setScale = ValueAnimator::class.java.getMethod("setDurationScale", Float::class.javaPrimitiveType)
        try {
            setScale.invoke(null, 0f)
            state.recenter()
            assertEquals(newHome, custom.getTransform())
            assertFalse(custom.isFrameActive)
        } finally {
            setScale.invoke(null, 1f)
            composition.dispose()
        }
    }

    @Test
    fun anAppOrbitReturnsFromPanRotationAndZoomEvenWithTapZoomDisabled() = runTest {
        val custom = createDefaultCameraManipulator(eyePosition = Position(z = 4f))
        custom.isDoubleTapZoomEnabled = false
        custom.doubleTapPolicy = DoubleTapPolicy.ZoomByFactor
        val home = custom.getTransform()
        var current by mutableStateOf<CameraGestureDetector.CameraManipulator?>(null)
        val composition = HeadlessComposition(this) {
            state = rememberSceneCameraState()
            BindSceneCameraState(state, stage, current, gate)
        }
        state.recenter()
        current = custom
        composition.frame()
        // A native input changed both the orbit and its target.
        NativeOrbit.eye = Position(2f, 1f, -4f)
        NativeOrbit.target = Position(2f, 1f, 0f)
        custom.scrollUpdate(0, 0, 100f, 200f)
        val away = custom.getTransform()
        assertNotEquals(home, away)
        state.recenter()
        assertEquals("no jump", away, custom.getTransform())
        custom.update(0.05f)
        assertNotEquals(away, custom.getTransform())
        assertNotEquals(home, custom.getTransform())
        repeat(60) { custom.update(1f / 60f) }
        assertEquals(home, custom.getTransform())
        assertFalse(custom.isFrameActive)
        composition.dispose()
        custom.scrollUpdate(0, 0, 100f, 200f)
        state.recenter()
        assertFalse("a disposed scene cannot be controlled", custom.isFrameActive)
    }

    /** The scene with `cameraManipulator = null`: framed, with nothing to turn it. */
    private fun still(pose: Transform = camera.transform) {
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true, orbit = false)
        stage.attach(camera, pose)
    }

    @Test
    @Config(shadows = [
        ModelNodeRenderableFrameWorkTest.OneEntityInstance::class,
        ModelNodeRenderableFrameWorkTest.Renderables::class,
    ])
    fun autoFitAndCameraHelpersReadTheSameMeshAndRespectTheBoxOverride() {
        ModelNodeRenderableFrameWorkTest.Renderables.reset()
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false)
        val box = Aabb(halfExtent = Position(1f))
        val shape = FramingShape(box)
        for (side in listOf(-1f, 1f)) {
            shape.add(side, 0f, 0f)
            shape.add(0f, side, 0f)
            shape.add(0f, 0f, side)
        }
        RestPoseBounds.record(model.model, null, mapOf(box to shape))
        camera.resizeViewport(450, 1000)
        val distance = camera.fitDistanceForContent(model)
        assertTrue(camera.frameToContent(model))
        assertEquals(distance, camera.worldPosition.z, 1e-5f)
        assertTrue(fit.maybeFit(camera, model))
        assertEquals(distance, fit.fitDistance, 1e-5f)
        // A sibling without mesh data still gets its full share of the frame.
        subject.axisAlignedBoundingBox = Box(4f, 0f, 0f, 1f, 1f, 1f)
        assertTrue(fit.maybeFit(camera, listOf(model, subject)))
        assertEquals(2f, camera.worldPosition.x, 1e-5f)
        assertTrue(fit.fitDistance > 2f * distance)
        assertTrue(fit.maybeFit(camera, model, fitMode = FitMode.Corners))
        assertTrue(fit.fitDistance > 1.3f * distance)
        RestPoseBounds.forget(model.model)
        assertEquals(fit.fitDistance, camera.fitDistanceForContent(model), 1e-5f)
    }

    @Test
    fun aSceneWithoutAManipulatorIsFramedWithoutAnOrbit() = runTest {
        studio()
        val orbited = camera.worldPosition
        stage.detach(camera)
        still()
        assertTrue(frame())
        assertNull(stage.manipulator)
        assertNull(stage.manipulatorOr(null))
        val off = camera.worldPosition - orbited
        assertTrue("the same view as with an orbit: $off", maxOf(abs(off.x), abs(off.y), abs(off.z)) < 1e-4f)
        // It settles, and a new size still frames it.
        assertFalse(frame())
        assertFalse(fit.isFramingPending)
        camera.resizeViewport(300, 900)
        assertTrue(frame())
        // So does another subject.
        fit.reset()
        assertTrue(frame(listOf(object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 1f, 1f, 1f)
        })))
    }

    @Test
    fun aCameraTheAppMovesIsTheAppsUntilItAsksForAReturn() = runTest {
        still()
        assertTrue(frame())
        assertFalse(frame())
        val framed = camera.worldPosition
        assertTrue("a small scene has close clip planes", camera.far < 1000f)

        val pose = Transform(Position(z = 9f))
        camera.transform = pose
        assertFalse(frame())
        assertFalse(stage.wantsFraming)
        assertEquals("the planes were for the framed pose", 1000f, camera.far, 0f)
        assertEquals("the lens too", 0.028, camera.focalLength, 1e-9)
        camera.resizeViewport(300, 900)
        fit.reset()
        assertFalse("another subject is the script's too", frame(listOf(object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 1f, 1f, 1f)
        })))
        assertEquals(pose, camera.transform)

        camera.resizeViewport(800, 600)
        val composition = bind()
        state.recenter()
        assertTrue(frame())
        assertEquals(framed, camera.worldPosition)
        assertEquals("the stage's own again", 0.037, camera.focalLength, 1e-9)
        composition.dispose()
    }

    @Test
    fun anotherCameraIsFramedOnContentThatDoesNotChange() = runTest {
        studio()
        val framed = camera.worldPosition
        stage.detach(camera)
        camera = FakeCamera()
        stage.attach(camera, camera.transform)
        assertTrue(frame())
        assertEquals(framed, camera.worldPosition)
        assertEquals(0.037, camera.focalLength, 1e-9)
    }

    @Test
    fun aCameraThatComesBackIsAsThePersonLeftIt() = runTest {
        studio()
        val composition = bind(null)
        val home = camera.worldPosition
        val far = camera.far
        val first = camera
        val own = orbit
        stage.onTouch()
        own.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame() }
        assertTrue(stage.cameraTaken)
        val away = camera.worldPosition
        stage.detach(first)
        assertEquals("given back", 1000f, first.far, 0f)

        camera = FakeCamera()
        stage.attach(camera, camera.transform)
        assertTrue(frame())
        assertFalse("the other camera is nobody's", stage.cameraTaken)
        assertNotSame(own, orbit)
        stage.detach(camera)

        camera = first
        stage.attach(camera, camera.transform)
        assertFalse(frame())
        assertSame(own, orbit)
        assertEquals(away, camera.worldPosition)
        assertEquals(far, camera.far, 0f)
        assertEquals(0.037, camera.focalLength, 1e-9)
        assertFalse(stage.wantsFraming)

        state.recenter()
        assertTrue(frame())
        repeat(60) { frame() }
        assertEquals(home, camera.worldPosition)
        composition.dispose()
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun anIntroGlidesToTheFirstFramingAndTightensTheClipPlanesOnArrival() {
        stage.plan = resolveStage(SceneStage.Studio, null, null, leavesCamera = true)
        val player = CameraPathPlayer(CameraPosePath.travelling(CameraPose(Position(z = 100f)), 1f, 1f))
        camera.moveFor(player, player.pose.transform())
        camera.worldPosition = player.pose.position
        swap.cutTo(player)
        stage.attach(camera, camera.transform)
        assertTrue(frame())
        assertTrue(orbit.isRecentering)
        assertFalse(swap.isBlending)
        assertTrue("the first frame still sees the subject", camera.far > camera.worldPosition.z)
        assertTrue(camera.worldPosition.z in 10f..99.99f)
        repeat(60) { frame() }
        assertFalse(orbit.isFrameActive)
        assertFalse(stage.cameraTaken)
        assertTrue(camera.far < 100f)
        assertTrue(camera.worldPosition.z in 0f..10f)
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun oppositeSidesOfAnOrbitWithoutAStageNeverCrossTheSubject() {
        val orbit = createDefaultCameraManipulator(eyePosition = Position(z = 3f))
        val home = orbit.getTransform()
        val start = CameraPose.lookingAt(Position(z = -3f), Position())
        val player = CameraPathPlayer(CameraPosePath.travelling(start, 1f, 1f))
        camera.moveFor(player, start.transform())
        swap.cutTo(player)
        stage.resumeOrbit(camera, orbit)
        assertEquals(-3f, orbit.getTransform().position.z, 1e-4f)
        assertTrue(orbit.isFrameActive)
        repeat(60) {
            orbit.update(1f / 60f)
            assertEquals(3f, length(orbit.getTransform().position), 1e-4f)
        }
        assertEquals(home, orbit.getTransform())
        assertFalse(orbit.isFrameActive)
    }

    @Test
    fun returningFromFarAwayKeepsTheViewingDirection() {
        val orbit = createDefaultCameraManipulator(eyePosition = Position(z = 3f))
        val eye = Position(z = 100_000_000f)
        assertTrue(orbit.resumeFromPath(Transform(position = eye)))
        assertEquals(eye, orbit.getTransform().position)
        orbit.update(1f / 60f)
        assertTrue(orbit.getTransform().position.z in 3f..eye.z)
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun aVerticalShotKeepsItsOrientationAtTheStartOfTheReturn() {
        val orbit = createDefaultCameraManipulator(eyePosition = Position(z = 3f))
        val shot = CameraPose.lookingAt(Position(y = 3f), Position())
        val player = CameraPathPlayer(CameraPosePath.travelling(shot, 1f, 1f))
        val shown = shot.transform()
        camera.moveFor(player, shown)
        swap.cutTo(player)
        stage.resumeOrbit(camera, orbit)
        val first = swap.resolve(orbit, orbit.getTransform(), 0.016f, canBlend = true) { shown }
        assertTrue(swap.isBlending)
        assertEquals(3f, first.position.y, 1e-4f)
        assertEquals(1f, first.z.y, 1e-4f)
        assertEquals(shown.y.z, first.y.z, 1e-4f)
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun removingAPathGlidesBackToTheOrbitThePersonLeft() {
        studio()
        val original = orbit
        stage.onTouch()
        original.scrollUpdate(0, 0, 100f, 200f)
        repeat(2) { frame() }
        val away = camera.worldPosition
        val clip = camera.far
        stage.detach(camera)
        val player = CameraPathPlayer(CameraPosePath.travelling(CameraPose(Position(z = 20f)), 1f, 1f))
        camera.moveFor(player, player.pose.transform())
        camera.worldPosition = player.pose.position
        swap.cutTo(player)
        stage.attach(camera, camera.transform)
        assertFalse("a path must not reset the person's orbit", frame())
        assertSame(original, orbit)
        assertTrue(stage.cameraTaken)
        assertNotEquals(away, camera.worldPosition)
        assertTrue(orbit.isFrameActive)
        repeat(60) { frame() }
        assertEquals(away, camera.worldPosition)
        assertEquals(clip, camera.far, 0f)
        assertFalse(orbit.isFrameActive)
    }

    @Test
    fun aCameraThatComesBackIsFramedAnewOnAnotherSubjectOrFromAnotherPlace() = runTest {
        val other = object : RenderableNode(engine, 6) {
            override var axisAlignedBoundingBox = Box(50f, 0f, 0f, 1f, 1f, 1f)
        }
        for (meanwhile in listOf("another subject", "another place")) {
            studio()
            stage.onTouch()
            orbit.scrollUpdate(0, 0, 100f, 200f)
            repeat(2) { frame() }
            assertTrue(stage.cameraTaken)
            stage.detach(camera)
            val moved = meanwhile == "another place"
            if (moved) camera.transform = Transform(Position(z = 9f))
            stage.attach(camera, camera.transform)
            assertTrue(meanwhile, frame(listOf(if (moved) subject else other)))
            assertFalse(meanwhile, stage.cameraTaken)
            stage.detach(camera)
            fit.reset()
            camera = FakeCamera()
        }
    }

    @Test
    fun explicitlyChoosingTheDefaultLensWinsOnEveryAttachment() {
        camera.focalLength = 28.0
        studio()
        assertEquals(0.028, camera.focalLength, 1e-9)
        stage.detach(camera)
        stage.attach(camera, camera.transform)
        assertTrue(frame())
        assertEquals(0.028, camera.focalLength, 1e-9)
    }

    @Test
    fun explicitlyChoosingTheStudioLensKeepsItAfterDetach() {
        studio()
        camera.focalLength = 37.0
        stage.detach(camera)
        assertEquals(0.037, camera.focalLength, 1e-9)
    }

    @Test
    fun aLensChosenAfterTheFramingIsKept() = runTest {
        studio()
        camera.focalLength = 50.0
        stage.detach(camera)
        assertEquals(0.05, camera.focalLength, 1e-9)
    }

    @Test
    fun aCameraMovedBeforeThereIsAnythingToFrameKeepsItsLensAndPose() = runTest {
        still()
        val pose = Transform(Position(z = 9f))
        camera.transform = pose
        assertFalse(frame(emptyList()))
        assertFalse(frame())
        assertEquals(pose, camera.transform)
        assertEquals(0.028, camera.focalLength, 1e-9)
        assertEquals(1000f, camera.far, 0f)
    }

    @Test
    fun theStageSetsItsLensOnlyOnACameraWithoutOneAndGivesItBack() = runTest {
        studio()
        assertEquals(0.037, camera.focalLength, 1e-9)
        stage.detach(camera)
        assertEquals(0.028, camera.focalLength, 1e-9)
        assertEquals(0.01f, camera.near, 0f)
        assertEquals(1000f, camera.far, 0f)

        camera = FakeCamera().apply { focalLength = 85.0 }
        stage.attach(camera, camera.transform)
        assertTrue(frame())
        assertEquals(0.085, camera.focalLength, 1e-9)
    }

    @Test
    fun aCameraIsUnplacedUntilTheAppPlacesIt() {
        assertTrue(createCameraNode(engine).isUnplaced)
        assertTrue(createCameraNode(engine).apply { focalLength = 85.0 }.isUnplaced)
        assertFalse(createCameraNode(engine).apply { position = Position(z = 4f) }.isUnplaced)
        assertFalse(createCameraNode(engine).apply { lookAt(Position(x = 1f)) }.isUnplaced)
        // Wherever the person left it, a camera the stage framed is still the stage's.
        val seen = createCameraNode(engine)
        seen.position = Position(z = 4f)
        seen.isFramedByStage = true
        assertTrue(seen.isUnplaced)
    }

    /** An engine that hands out cameras. */
    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric matches the native signatures.
    @Implements(Engine::class)
    class CameraEngine : ShadowFilamentEngine() {
        companion object {
            @JvmStatic
            @Implementation
            fun nCreateCamera(engine: Long, entity: Int): Long = 1L

            @JvmStatic
            @Implementation
            fun nGetCameraComponent(engine: Long, entity: Int): Long = 1L
        }
    }

    /** Simulates the native orbit's initial look-at and changes to it between frames. */
    @Suppress("UnusedParameter") // Robolectric matches the native signatures.
    @Implements(Manipulator::class)
    class NativeOrbit {
        private var startX = 0

        @Implementation
        fun grabBegin(x: Int, y: Int, strafe: Boolean) {
            startX = x
        }

        @Implementation
        fun grabUpdate(x: Int, y: Int) {
            eye = eye + Position(x = (x - startX) * 0.01f)
        }

        companion object {
            var eye = Position(z = 1f)
            var target = Position()

            @JvmStatic @Implementation
            fun nCreateBuilder(): Long {
                target = Position()
                return 1L
            }

            @JvmStatic @Implementation
            fun nBuilderOrbitHomePosition(builder: Long, x: Float, y: Float, z: Float) {
                eye = Position(x, y, z)
            }

            @JvmStatic @Implementation
            fun nBuilderTargetPosition(builder: Long, x: Float, y: Float, z: Float) {
                target = Position(x, y, z)
            }

            @Suppress("FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
            @JvmStatic @Implementation
            fun nBuilderBuild(builder: Long, mode: Int) = 1L
        }

        @Implementation
        fun getLookAt(outEye: FloatArray, outTarget: FloatArray, up: FloatArray) {
            eye.toFloatArray().copyInto(outEye)
            target.toFloatArray().copyInto(outTarget)
            floatArrayOf(0f, 1f, 0f).copyInto(up)
        }
    }
}
