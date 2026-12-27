package io.github.sceneview

import android.animation.ValueAnimator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.Box
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.utils.Manipulator
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.gesture.DoubleTapPolicy
import io.github.sceneview.math.Position
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import io.github.sceneview.node.RenderableNode
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/** Real framing pass, orbit, and Compose binding. Only Filament's native input is simulated. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [SceneScopeTransformTest.IdentityTransforms::class, SceneCameraStateTest.NativeOrbit::class],
)
class SceneCameraStateTest {
    private val engine = FilamentWithoutJni.engine()
    private val camera = object : CameraNode(engine, 1) {
        override var focalLength = 0.037
        override var near = 0.01f
        override var far = 1000f
        override var worldPosition = Position()
        override fun updateProjection(focalLength: Double, near: Float, far: Float, aspect: Double) = Unit
    }.apply { setView(View.wrap(1L).apply { viewport = Viewport(0, 0, 800, 600) }) }
    private val subject = object : RenderableNode(engine, 2) {
        override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 1f, 1f, 1f)
    }
    private val stage = StageState()
    private val fit = SceneAutoFitState()
    private val swap = CameraSwapContinuity()
    private val gate = FrameRateGate()
    private lateinit var state: SceneCameraState
    private val orbit get() = checkNotNull(stage.manipulator)

    private fun TestScope.bind(manipulator: CameraGestureDetector.CameraManipulator? = stage.manipulator) =
        HeadlessComposition(this) {
            state = rememberSceneCameraState()
            BindSceneCameraState(state, stage, manipulator, gate)
        }

    private fun frame(nodes: List<Node> = listOf(subject), centered: Boolean = false): Boolean {
        val viewport = checkNotNull(camera.viewport)
        val framed = stage.frame(
            fit, camera, nodes, centered, DEFAULT_FRAMING_PADDING, FitMode.Corners, null,
            swap, viewport.width, viewport.height,
        )
        stage.manipulator?.let {
            it.update(1f / 60f)
            camera.worldPosition = it.getTransform().position
        }
        return framed
    }

    private fun studio() {
        stage.plan = resolveStage(SceneStage.Studio, null, null, true, true, true)
        assertTrue(frame())
        assertFalse(frame())
        assertTrue(fit.didFit)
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
    fun doubleTapRecenterCancelsTheCloseUpAndRefitsAnAutoCenteredGroup() = runTest {
        val group = Node(engine, 3).apply { childNodes = setOf(subject) }
        val roots = listOf(group)
        stage.plan = resolveStage(SceneStage.Studio, null, null, true, true, true)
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
        stage.plan = resolveStage(SceneStage.Studio, null, null, true, true, true)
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

    /** Simulates the native orbit's initial look-at and changes to it between frames. */
    @Suppress("UnusedParameter") // Robolectric matches the native signatures.
    @Implements(Manipulator::class)
    class NativeOrbit {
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
