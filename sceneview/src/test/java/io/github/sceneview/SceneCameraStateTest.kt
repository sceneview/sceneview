package io.github.sceneview

import android.animation.ValueAnimator
import android.view.MotionEvent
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
