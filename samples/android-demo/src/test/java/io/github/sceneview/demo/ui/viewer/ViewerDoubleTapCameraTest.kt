package io.github.sceneview.demo.ui.viewer

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.lookAt
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** No native Filament camera or Android animation clock: exercise the real flight controller. */
class ViewerDoubleTapCameraTest {
    private class FakeCamera(var eye: Position, var target: Position) : CameraGestureDetector.CameraManipulator {
        var began = false
        var updates = 0
        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform(lookAt(eye, target, Float3(0f, 1f, 0f)))
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) { began = true }
        override fun grabUpdate(x: Int, y: Int) {
            check(began) { "The first update must have a matching begin" }
            updates++
            eye = Position(4f, 0f, 0f)
        }
        override fun grabEnd() { began = false }
        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) = Unit
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
    }

    private val home = Position(0f, 0f, 4f)
    private val target = Position(0f)
    private val source = FakeCamera(home, target)
    private var user: FakeCamera? = null
    private var homeEye = home
    private var externalDistance: Float? = null
    private var interactions = 0
    private val decisions = mutableListOf<Boolean>()
    private fun camera(animated: Boolean = true) = ViewerDoubleTapCamera(
        source = { source }, homeEye = { homeEye }, homeTarget = { target },
        constrainEye = { eye, _ -> eye }, animationsEnabled = { animated },
        distanceOverride = { externalDistance },
        onInteraction = { interactions++ },
        onDecision = { close, _, _, _ -> decisions += close },
        userFactory = { eye, pivot, _ -> FakeCamera(eye, pivot).also { user = it } },
    )
    private fun tap(camera: ViewerDoubleTapCamera) {
        camera.down()
        camera.doubleTapZoom(50, 50, true)
        // SceneView dispatches this after doubleTapZoom on the same second DOWN.
        camera.stopInertia()
    }
    private fun land(camera: ViewerDoubleTapCamera) {
        repeat(12) { camera.update(0.05f); camera.getTransform() }
        assertFalse(camera.isFlying)
    }
    private fun assertEye(expected: Position, camera: ViewerDoubleTapCamera) {
        val actual = camera.getTransform().position
        assertEquals(expected.x, actual.x, 1e-4f)
        assertEquals(expected.y, actual.y, 1e-4f)
        assertEquals(expected.z, actual.z, 1e-4f)
    }

    @Test fun `DOWN double tap stop inertia preserves flight and makes a complete round trip`() {
        val camera = camera()
        camera.getTransform()
        tap(camera)
        assertTrue(camera.isFlying)
        assertEye(home, camera)
        land(camera)
        assertEye(Position(0f, 0f, 2f), camera)
        tap(camera)
        assertTrue(camera.isFlying)
        land(camera)
        assertEye(home, camera)
    }

    @Test fun `manual orbit then model close up home empty close up home`() {
        val camera = camera()
        camera.getTransform()
        camera.down()
        camera.grabBegin(0, 0, false)
        camera.grabUpdate(50, 0)
        assertEquals(1, user!!.updates)
        camera.grabEnd()
        assertEye(Position(4f, 0f, 0f), camera)
        // Hit a model point away from the home pivot, then return to the original angle.
        camera.down(Position(1f, 0f, 0f))
        camera.doubleTapZoom(50, 50, true)
        camera.stopInertia()
        land(camera)
        assertEye(Position(2.5f, 0f, 0f), camera)
        tap(camera)
        land(camera)
        assertEye(home, camera)
        // Empty space uses the model centre, rather than the previous hit.
        tap(camera)
        land(camera)
        assertEye(Position(0f, 0f, 2f), camera)
        tap(camera)
        land(camera)
        assertEye(home, camera)
        assertEquals(listOf(true, false, true, false), decisions)
        assertTrue(interactions > 0)
    }

    @Test fun `automatic orbit at home radius still closes in`() {
        source.eye = Position(4f, 0f, 0f)
        val camera = camera()
        camera.getTransform()
        tap(camera)
        land(camera)
        assertEye(Position(2f, 0f, 0f), camera)
        tap(camera)
        land(camera)
        assertEye(home, camera)
    }

    @Test fun `a real drag interrupts flight while a DOWN preserves it`() {
        val camera = camera()
        camera.getTransform()
        tap(camera)
        camera.update(0.1f)
        val mid = camera.getTransform().position
        camera.down()
        assertTrue(camera.isFlying)
        camera.grabBegin(0, 0, false)
        assertFalse(camera.isFlying)
        assertEye(mid, camera)
    }

    @Test fun `recenter starts from the displayed orbit and content reset keeps the instance`() {
        val camera = camera()
        camera.getTransform()
        camera.down()
        camera.grabBegin(0, 0, false)
        camera.grabUpdate(50, 0)
        camera.grabEnd()
        val mid = camera.getTransform().position
        camera.recenter()
        assertEye(mid, camera)
        land(camera)
        assertEye(home, camera)
        homeEye = Position(0f, 0f, 8f)
        source.eye = homeEye
        camera.resetContent()
        assertEye(homeEye, camera)
        tap(camera)
        land(camera)
        assertEye(Position(0f, 0f, 4f), camera)
    }

    @Test fun `explicit scripted shot resumes through an ease from the user picture`() {
        val camera = camera()
        camera.getTransform()
        camera.down()
        camera.grabBegin(0, 0, false)
        camera.grabUpdate(50, 0)
        camera.grabEnd()
        val mid = camera.getTransform().position
        camera.resumeSource()
        assertEye(mid, camera)
        land(camera)
        assertEye(source.eye, camera)
    }

    @Test fun `DOWN UP without movement keeps following live framing`() {
        val camera = camera()
        camera.getTransform()
        camera.down()
        camera.stopInertia()
        camera.up()
        assertEquals(null, user)
        source.eye = Position(0f, 1f, 6f)
        source.target = Position(0f, 1f, 0f)
        assertEquals(source.getTransform(), camera.getTransform())
    }

    @Test fun `slider distance applies immediately and retains orbit and target`() {
        val camera = camera()
        camera.getTransform()
        camera.grabBegin(0, 0, false)
        camera.grabUpdate(50, 0)
        camera.grabEnd()
        camera.getTransform()
        for (distance in listOf(3f, 2.5f, 2f)) {
            externalDistance = distance
            assertEye(Position(distance, 0f, 0f), camera)
            assertFalse(camera.isFlying)
            assertEquals(target, camera.currentTarget())
        }
    }

    @Test fun `off center close up restores the exact eye and pivot after releasing the scene`() {
        val camera = camera(animated = false)
        camera.getTransform()
        camera.down(Position(1f, 0f, 0f))
        camera.doubleTapZoom(50, 50, true)
        camera.up()
        val picture = camera.getTransform()
        val pivot = camera.currentTarget()
        camera.resetContent()
        camera.restorePose(picture.position, pivot)
        assertEquals(picture, camera.getTransform())
        assertEquals(Position(1f, 0f, 0f), camera.currentTarget())
        tap(camera)
        assertEye(home, camera)
    }

    @Test fun `close up recenter then double tap closes in again`() {
        val camera = camera(animated = false)
        camera.getTransform()
        tap(camera)
        assertEye(Position(0f, 0f, 2f), camera)
        camera.recenter()
        assertEye(home, camera)
        tap(camera)
        assertEye(Position(0f, 0f, 2f), camera)
        assertEquals(listOf(true, true), decisions)
    }

    @Test fun `two finger tap returns to the starting view`() {
        val camera = camera(animated = false)
        camera.getTransform()
        tap(camera)
        camera.doubleTapZoom(50, 50, false)
        assertEye(home, camera)
        assertEquals(listOf(true, false), decisions)
    }

    @Test fun `reduced motion also makes a repeated round trip`() {
        val camera = camera(animated = false)
        camera.getTransform()
        tap(camera)
        assertFalse(camera.isFlying)
        assertEye(Position(0f, 0f, 2f), camera)
        tap(camera)
        assertEye(home, camera)
    }
}
