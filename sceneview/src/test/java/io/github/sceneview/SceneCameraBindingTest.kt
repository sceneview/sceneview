package io.github.sceneview

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.camera.CameraAnimator
import io.github.sceneview.camera.CameraPath
import io.github.sceneview.camera.CameraShot
import io.github.sceneview.camera.CinematicCameraManipulator
import io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator
import io.github.sceneview.gesture.FovZoomCameraManipulator
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class SceneCameraBindingTest {
    private val stage = StageState()
    private val gate = FrameRateGate()
    private val state = SceneCameraState()

    private fun warnings() = ShadowLog.getLogsForTag("SceneView")
        .filter { it.type == Log.WARN && "recenter()" in it.msg }
        .map { it.msg }

    @Test
    fun unsupportedAndNullCamerasWarnOnceOnUseAndLeaveTheSceneAsleep() = runTest {
        gate.shouldRender(false, 1L)
        for (camera in listOf(FixedCamera, null)) {
            ShadowLog.clear()
            val bound = SceneCameraState()
            val composition = HeadlessComposition(this) {
                BindSceneCameraState(bound, stage, camera, gate)
            }
            assertTrue(warnings().isEmpty())
            repeat(3) { bound.recenter() }
            assertTrue("CameraManipulator.recenter()" in warnings().single())
            assertFalse(gate.isDirty)
            composition.dispose()
        }
    }

    @Test
    fun recenterDuringAPathNamesThePlayerAndLeavesTheOrbitAlone() = runTest {
        val camera = HomeCamera()
        var attached by mutableStateOf(true)
        val composition = HeadlessComposition(this) {
            BindSceneCameraState(state, stage, camera, gate, pathAttached = attached)
        }
        gate.shouldRender(false, 1L)
        repeat(2) { state.recenter() }
        assertTrue("cameraPath = null" in warnings().single())
        assertFalse("cameraManipulator" in warnings().single())
        assertEquals(0, camera.calls)
        assertFalse(gate.isDirty)
        attached = false
        composition.frame()
        state.recenter()
        assertEquals(1, camera.calls)
        assertTrue(gate.isDirty)
        composition.dispose()
    }

    @Test
    fun aCustomCameraBehindBothWrappersReceivesTheRequestAndWakesItsView() = runTest {
        val camera = HomeCamera()
        val home = CameraShot(Position(), 35f, 32f, 3f)
        val animator = CameraAnimator(home)
        val wrapper = CinematicCameraManipulator(
            animator, FovZoomCameraManipulator(camera, CameraNode(FilamentWithoutJni.engine(), 1))
        )
        val composition = HeadlessComposition(this) { BindSceneCameraState(state, stage, wrapper, gate) }
        animator.play(CameraPath.tour(home, durationSeconds = 8f))
        wrapper.update(0.01f)
        gate.shouldRender(false, 1L)
        assertFalse(gate.isDirty)
        state.recenter()
        assertFalse(animator.isPlaying)
        assertEquals(1, camera.calls)
        assertTrue(gate.isDirty)
        assertTrue(warnings().isEmpty())
        composition.dispose()
        repeat(2) { state.recenter() }
        assertEquals(1, camera.calls)
        assertTrue("cameraState" in warnings().single())
    }

    @Test
    fun sharingWarnsAndEitherViewCanLeaveFirstEvenAfterReplacingItsOrbit() = runTest {
        val secondStage = StageState()
        val secondGate = FrameRateGate()
        var first by mutableStateOf(HomeCamera())
        val second = HomeCamera()
        val a = HeadlessComposition(this) { BindSceneCameraState(state, stage, first, gate) }
        fun attachSecond() = HeadlessComposition(this) {
            BindSceneCameraState(state, secondStage, second, secondGate)
        }
        val b = attachSecond()
        assertTrue("once per SceneView" in warnings().single())
        first = HomeCamera()
        a.frame()
        state.recenter()
        assertEquals(0, first.calls)
        assertEquals(1, second.calls)
        b.dispose()
        state.recenter()
        assertEquals(1, first.calls)
        val next = attachSecond()
        a.dispose()
        state.recenter()
        assertEquals(2, second.calls)
        assertEquals(1, warnings().size)
        next.dispose()
    }

    private class HomeCamera : CameraManipulator by FixedCamera {
        var calls = 0
        override fun recenter(): Boolean {
            calls++
            return true
        }
    }

    private object FixedCamera : CameraManipulator {
        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform() = Transform()
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) = Unit
        override fun grabUpdate(x: Int, y: Int) = Unit
        override fun grabEnd() = Unit
        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) = Unit
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
    }
}
