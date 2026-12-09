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
    private class FakeCamera(var eye: Position, var target: Position) : CameraGestureDetector.CameraManipulator, ViewerCanonicalPose {
        override fun canonicalPose() = ViewerDoubleTapCamera.Pose(eye, target)
        private val fit = dev.romainguy.kotlin.math.length(eye - target)
        var began = false
        var updates = 0
        override fun setViewport(width: Int, height: Int) = Unit
        override fun getTransform(): Transform = Transform(lookAt(eye, target, Float3(0f, 1f, 0f)))
        override fun grabBegin(x: Int, y: Int, strafe: Boolean) { began = true }
        override fun grabUpdate(x: Int, y: Int) {
            check(began) { "The first update must have a matching begin" }
            updates++
            eye = Position(1f, 0f, 0f)
        }
        override fun grabEnd() { began = false }
        override fun scrollBegin(x: Int, y: Int, separation: Float) = Unit
        override fun scrollUpdate(x: Int, y: Int, prevSeparation: Float, currSeparation: Float) {
            val d = dev.romainguy.kotlin.math.length(eye - target)
            val next = io.github.sceneview.gesture.zoomedDistanceForPinch(d, prevSeparation, currSeparation, 0.15f, 8f)
            eye = target + (eye - target) * (next / d)
        }
        override fun scrollEnd() = Unit
        override fun update(deltaTime: Float) = Unit
    }

    private val home = Position(0f, 0f, 4f)
    private var target = Position(0f)
    private val source = FakeCamera(home, target)
    private var user: FakeCamera? = null
    private var homeEye = home
    private var externalDistance: Float? = null
    private var interactions = 0
    private val decisions = mutableListOf<Boolean>()
    private var creations = 0
    private val distances = mutableListOf<Float?>()
    private fun camera(animated: Boolean = true, clamp: Boolean = false) = ViewerDoubleTapCamera(
        source = { source }, homeEye = { homeEye }, homeTarget = { target },
        constrainEye = { eye, pivot -> if (clamp) io.github.sceneview.demo.clampOrbitEyePitch(eye, pivot) else eye }, animationsEnabled = { animated },
        distanceOverride = { externalDistance },
        onDistanceChange = { distances += it; externalDistance = it },
        onInteraction = { interactions++ },
        onDecision = { close, _, _, _ -> decisions += close },
        userFactory = { eye, pivot, _ -> FakeCamera(eye, pivot).also { user = it; creations++ } },
    )
    private fun tap(camera: ViewerDoubleTapCamera, hit: Position? = null) {
        val previous = camera.state
        camera.down(hit)
        assertEquals("DOWN preserves the sealed state", previous, camera.state)
        camera.doubleTapZoom(50, 50, true)
        // SceneView dispatches this after doubleTapZoom on the same second DOWN.
        val flight = camera.state
        camera.stopInertia()
        camera.up()
        assertEquals("stop inertia and UP preserve the sealed state", flight, camera.state)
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

    @Test fun `second off center close up keeps its eye and pivot after returning home`() {
        for (animated in listOf(true, false)) {
            externalDistance = null
            val camera = camera(animated = animated)
            camera.getTransform()
            tap(camera)
            land(camera)
            tap(camera)
            land(camera)
            assertEye(home, camera)
            val detail = Position(0.8f, 0.3f, 0.2f)
            tap(camera, detail)
            while (camera.isFlying) {
                camera.update(0.05f)
                camera.getTransform()
            }
            val expectedEye = (home + detail) * 0.5f
            repeat(3) {
                assertEye(expectedEye, camera)
                val pivot = camera.currentTarget()
                assertEquals(detail.x, pivot.x, 1e-4f)
                assertEquals(detail.y, pivot.y, 1e-4f)
                assertEquals(detail.z, pivot.z, 1e-4f)
                camera.update(1f / 60f)
            }
        }
    }

    @Test fun `Hero resumes from held home without revisiting the real continuity last picture`() {
        var now = 0L
        val hero = FakeCamera(Position(4f, 0f, 0f), target)
        val continuity = io.github.sceneview.demo.ContinuousCameraManipulator(
            pivot = { target }, nanoTime = { now },
        )
        continuity.drive(hero)
        val camera = ViewerDoubleTapCamera(
            source = { continuity }, homeEye = { homeEye }, homeTarget = { target },
            animationsEnabled = { true },
            userFactory = { eye, pivot, _ -> FakeCamera(eye, pivot) },
        )
        camera.getTransform()
        tap(camera)
        land(camera)
        tap(camera)
        land(camera)
        // The script reaches Hero's start while the visible camera holds home unread.
        hero.eye = home
        repeat(120) {
            now += 16_666_667L
            camera.update(1f / 60f)
            assertEye(home, camera)
        }
        camera.resumeSource()
        repeat(120) {
            now += 16_666_667L
            camera.update(1f / 60f)
            assertEye(home, camera)
        }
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
        // The new subject is joined from the picture on screen, then lands on its own home.
        assertEye(home, camera)
        land(camera)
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
        val created = creations
        for (distance in listOf(3f, 2.5f, 2f)) {
            externalDistance = distance
            assertEye(Position(distance, 0f, 0f), camera)
            assertFalse(camera.isFlying)
            assertEquals(target, camera.currentTarget())
            assertEquals(created, creations)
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

    @Test fun `a gesture then live framing change translates both user eye and pivot`() {
        val camera = camera()
        camera.getTransform()
        camera.grabBegin(0, 0, false)
        camera.grabUpdate(50, 0)
        camera.grabEnd()
        val eye = camera.getTransform().position
        val pivot = camera.currentTarget()
        val offset = Position(0f, 0.6f, -0.2f)
        target += offset
        homeEye += offset
        source.eye += offset
        source.target += offset
        land(camera)
        assertEye(eye + offset, camera)
        assertEquals(pivot + offset, camera.currentTarget())
    }

    @Test fun `recenter releases user follows source framing and leaves distance override null`() {
        val camera = camera()
        camera.getTransform()
        tap(camera)
        land(camera)
        camera.up()
        assertEquals(2f, externalDistance)
        camera.recenter()
        land(camera)
        assertEquals(null, externalDistance)
        assertEquals(null, distances.last())
        target = Position(0f, 1f, 0f)
        source.target = target
        source.eye = Position(0f, 1f, 6f)
        homeEye = source.eye
        land(camera)
        assertEquals(source.getTransform(), camera.getTransform())
        assertEquals(target, camera.currentTarget())
        assertEquals(null, externalDistance)
    }

    @Test fun `double tap round trip follows later source framing with no zoom override`() {
        val camera = camera()
        camera.getTransform()
        tap(camera)
        land(camera)
        tap(camera)
        land(camera)
        camera.up()
        assertEquals(null, externalDistance)
        target = Position(0f, 1f, 0f)
        source.target = target
        source.eye = Position(0f, 1f, 6f)
        homeEye = source.eye
        land(camera)
        assertEye(source.eye, camera)
        assertEquals(target, camera.currentTarget())
    }

    @Test fun `restored user pose keeps following live framing`() {
        val camera = camera()
        camera.restorePose(Position(4f, 0f, 0f), target)
        camera.getTransform()
        target = Position(0f, 0.5f, 0f)
        homeEye += target
        land(camera)
        assertEye(Position(4f, 0.5f, 0f), camera)
        assertEquals(target, camera.currentTarget())
    }

    @Test fun `pinch at the lower pitch limit publishes raw dolly without moving the pivot`() {
        val camera = camera(clamp = true)
        camera.getTransform()
        camera.grabBegin(0, 0, false)
        camera.grabEnd()
        // Orbit below the 8 degree displayed limit. Native pose remains below the clamp.
        user!!.eye = Position(0f, -0.5f, kotlin.math.sqrt(12f) / 4f)
        camera.getTransform()
        assertEquals(target, camera.currentTarget())
        // Pinch twice as close on the unchanged native view ray.
        camera.scrollBegin(0, 0, 100f)
        user!!.eye *= 0.5f
        camera.scrollEnd()
        camera.getTransform()
        assertEquals(2f, externalDistance!!, 1e-4f)
        val pivot = camera.currentTarget()
        assertEquals(0f, pivot.x, 1e-4f)
        assertEquals(0f, pivot.y, 1e-4f)
        assertEquals(0f, pivot.z, 1e-4f)
        tap(camera)
        land(camera)
        assertEye(home, camera)
        assertEquals(listOf(false), decisions)
    }

    @Test fun `slider then pinch preserves pivot and publishes scaled native distance`() {
        val camera = camera()
        camera.getTransform()
        camera.grabBegin(0, 0, false)
        camera.grabEnd()
        externalDistance = 3f
        assertEye(Position(0f, 0f, 3f), camera)
        val created = creations
        camera.scrollBegin(0, 0, 100f)
        user!!.eye *= 0.5f
        camera.scrollEnd()
        assertEye(Position(0f, 0f, 1.5f), camera)
        assertEquals(1.5f, externalDistance!!, 1e-4f)
        assertEquals(target, camera.currentTarget())
        assertEquals(created, creations)
    }

    @Test fun `first loaded subject keeps the resting source without a wrapper entrance`() {
        val camera = camera()
        camera.getTransform()
        camera.contentChanged(null)
        assertEquals(ViewerDoubleTapCamera.State.Presenting, camera.state)
        assertFalse(camera.isFlying)
        assertEye(home, camera)
    }

    @Test fun `distance edited during source flight remains user owned on landing`() {
        val camera = camera()
        camera.getTransform()
        externalDistance = 2f
        camera.getTransform()
        camera.resumeSource()
        repeat(5) { camera.update(1f / 60f); camera.getTransform() }
        externalDistance = 3.2f
        camera.getTransform()
        land(camera)
        assertTrue(camera.state is ViewerDoubleTapCamera.State.Free)
        assertEye(Position(0f, 0f, 3.2f), camera)
        assertEquals(3.2f, externalDistance!!, 1e-4f)
        repeat(5) { camera.update(1f / 60f); assertEye(Position(0f, 0f, 3.2f), camera) }
    }

    @Test fun `return home restores starting radius even when script stopped at another radius`() {
        source.eye = Position(8f, 0f, 0f)
        val camera = camera()
        camera.getTransform()
        tap(camera)
        land(camera)
        assertEquals(listOf(false), decisions)
        assertEye(home, camera)
    }

    @Test fun `simple touch leaves scripted mode until a real gesture starts`() {
        var gestures = 0
        val camera = ViewerDoubleTapCamera(
            source = { source }, homeEye = { homeEye }, homeTarget = { target },
            onGesture = { gestures++ },
            userFactory = { eye, pivot, _ -> FakeCamera(eye, pivot) },
        )
        camera.getTransform()
        camera.down()
        camera.stopInertia()
        camera.up()
        assertEquals(0, gestures)
        camera.grabBegin(0, 0, false)
        assertEquals(1, gestures)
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
    @Test fun `Tracking return holds live home despite a stale real continuity source`() {
        var now = 0L
        val tracking = FakeCamera(Position(4f, 1f, 0f), target)
        val continuity = io.github.sceneview.demo.ContinuousCameraManipulator(
            pivot = { target }, nanoTime = { now },
        )
        continuity.drive(tracking)
        val camera = ViewerDoubleTapCamera(
            source = { continuity }, homeEye = { homeEye }, homeTarget = { target },
            onGesture = { tracking.eye = homeEye },
            animationsEnabled = { true },
            userFactory = { eye, pivot, _ -> FakeCamera(eye, pivot) },
        )
        camera.getTransform()
        camera.doubleTapZoom(0, 0, false)
        // Tracking turns off; the real source sees no getTransform during the 450 ms return.
        repeat(30) { now += 16_666_667L; camera.update(1f / 60f) }
        assertFalse(camera.isFlying)
        assertTrue(dev.romainguy.kotlin.math.length(continuity.getTransform().position - homeEye) > 1f)
        repeat(120) {
            now += 16_666_667L
            continuity.getTransform()
            camera.update(1f / 60f)
            assertEye(homeEye, camera)
        }
        assertFalse(camera.isFrameActive)
        target = Position(0f, 0.6f, 0f)
        homeEye += target
        land(camera)
        assertEye(homeEye, camera)
        assertEquals(target, camera.currentTarget())
    }

    @Test fun `roof close up constrains destination before the last flight frame`() {
        val camera = ViewerDoubleTapCamera(
            source = { source }, homeEye = { homeEye }, homeTarget = { target },
            animationsEnabled = { true },
            constrainEye = { eye, pivot -> io.github.sceneview.demo.clampOrbitEyeHeight(
                io.github.sceneview.demo.clampOrbitEyePitch(eye, pivot), pivot, 0f, 1f,
            ) },
            userFactory = { eye, pivot, _ -> FakeCamera(eye, pivot) },
        )
        camera.getTransform()
        val roof = Position(0f, 2f, 0f)
        camera.down(roof)
        camera.doubleTapZoom(0, 0, true)
        repeat(8) { camera.update(0.05f); camera.getTransform() }
        camera.update(0.049f)
        val before = camera.getTransform().position
        camera.update(0.002f)
        val after = camera.getTransform().position
        assertTrue(dev.romainguy.kotlin.math.length(after - before) < 0.001f)
        assertTrue(after.y > roof.y)
    }

    @Test fun `new animation subject eases from the displayed gesture to the new fit at the user angle`() {
        val camera = camera()
        camera.getTransform()
        camera.grabBegin(0, 0, false)
        camera.grabUpdate(50, 0)
        camera.grabEnd()
        val before = camera.getTransform()
        homeEye = Position(0f, 1f, 6f)
        source.eye = homeEye
        camera.modelChanged(ViewerModelPolicy.KeepAngle)
        assertEye(before.position, camera)
        land(camera)
        // Main kept the free camera where the user left it: the user's angle survives, only the fit changes.
        val ray = before.position - target
        assertEye(target + ray / dev.romainguy.kotlin.math.length(ray) * dev.romainguy.kotlin.math.length(homeEye - target), camera)
    }

    @Test fun `Explore first touch stops the real spin with no residual rotation`() {
        val spin = io.github.sceneview.demo.OrbitSpin()
        var touched = false
        val orbit = io.github.sceneview.demo.HeroOrbitCameraManipulator(
            yawProvider = { spin.yawDegrees }, radius = 4f, yHeight = 1f,
            target = target, spin = spin, spinDegreesPerSecond = { if (touched) 0f else 18f },
        )
        val camera = ViewerDoubleTapCamera(
            source = { orbit }, homeEye = { homeEye }, homeTarget = { target },
            onInteraction = { touched = true; spin.reset(spin.yawDegrees) },
        )
        repeat(60) { orbit.update(1f / 60f) }
        assertTrue(spin.degreesPerSecond > 0f)
        camera.getTransform()
        camera.down()
        val yaw = spin.yawDegrees
        repeat(120) { camera.update(1f / 60f); camera.getTransform() }
        assertEquals(yaw, spin.yawDegrees, 0f)
        assertEquals(0f, spin.degreesPerSecond, 0f)
    }

    @Test fun `slider still applies immediately after a return to the live home`() {
        val camera = camera(animated = false)
        camera.getTransform()
        tap(camera)
        tap(camera)
        camera.up()
        externalDistance = 3f
        assertEye(Position(0f, 0f, 3f), camera)
        val count = creations
        externalDistance = 2.5f
        assertEye(Position(0f, 0f, 2.5f), camera)
        assertEquals(count, creations)
    }

}
