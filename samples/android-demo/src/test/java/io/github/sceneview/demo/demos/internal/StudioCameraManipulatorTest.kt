package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the render-on-demand contract of the `camera-gestures` rig (#4064).
 *
 * `SceneView` parks its frame loop once the camera stops moving, and the rig integrates every
 * motion from `update()`, which only a running loop calls. A preset chip tapped on a parked scene
 * therefore started a flight that never took its first step: the HUD printed "Flying" and the
 * camera stayed put. The rig has to supply both halves itself — a wake-up when a motion starts from
 * outside the scene, and `isFrameActive` for as long as the motion lasts.
 */
class StudioCameraManipulatorTest {

    private var renderRequests = 0

    private fun rig() = StudioCameraManipulator(
        initialPose = OrbitPose(azimuthDegrees = 0f, elevationDegrees = 10f, distance = 2f),
        fitDistance = { 2f },
        requestRender = { renderRequests++ },
    )

    @Test
    fun `double tap close up really halves the home radius and returns after stop inertia`() {
        val home = CameraRig.poseFor(CameraView.Hero, io.github.sceneview.math.Position(y = rigSceneHeight() * CameraRig.AIM_HEIGHT), 4.97f)
        val rig = StudioCameraManipulator(home, fitDistance = { home.distance })
        assertTrue(rig.doubleTap(home, null, durationMillis = 0))
        rig.flyTo(home, durationMillis = 0)
        rig.grabBegin(0, 0, false)
        rig.grabUpdate(120, 0)
        rig.grabEnd()
        rig.stopInertia()
        assertTrue(rig.doubleTap(home, null, durationMillis = 450))
        assertEquals(home.distance * 0.5f, rig.flightDestination!!.distance, 1e-4f)
        rig.stopInertia()
        repeat(30) { rig.update(0.02f) }
        assertEquals(home.distance * 0.5f, rig.pose.distance, 1e-4f)
        assertFalse(rig.doubleTap(home, null, durationMillis = 450))
        rig.stopInertia()
        repeat(30) { rig.update(0.02f) }
        assertEquals(home, rig.pose)
        assertFalse(rig.isFrameActive)
        // Recenter and preset chips use flyTo; the next decision reads their actual pose.
        assertTrue(rig.doubleTap(home, null, durationMillis = 0))
        rig.flyTo(home, durationMillis = 0)
        assertTrue(rig.doubleTap(home, null, durationMillis = 0))
        assertEquals(home.distance * 0.5f, rig.pose.distance, 1e-4f)
        rig.setDistance(home.distance)
        assertTrue(rig.doubleTap(home, null, durationMillis = 0))
    }

    @Test
    fun `two finger tap requests the screen home while double tap uses its listener`() {
        var requests = 0
        val home = CameraRig.poseFor(CameraView.Hero, io.github.sceneview.math.Position(y = rigSceneHeight() * CameraRig.AIM_HEIGHT), 2f)
        val rig = StudioCameraManipulator(home.copy(distance = 1f), { 2f }, onHomeRequested = {
            requests++
            it.flyTo(home, durationMillis = 0)
        })
        rig.doubleTapZoom(0, 0, true)
        assertEquals(0, requests)
        rig.doubleTapZoom(0, 0, false)
        assertEquals(1, requests)
        assertEquals(home, rig.pose)
    }

    @Test
    fun `touch down stops inertia without cancelling the double tap flight`() {
        val rig = rig()
        val destination = OrbitPose(azimuthDegrees = 90f, elevationDegrees = 20f, distance = 1.5f)
        rig.flyTo(destination, durationMillis = 100)
        rig.stopInertia()
        assertTrue(rig.isFrameActive)
        repeat(10) { rig.update(0.02f) }
        assertEquals(destination, rig.pose)
        assertFalse(rig.isFrameActive)
    }

    @Test
    fun `an idle rig lets the scene park`() {
        val rig = rig()
        assertFalse(rig.isFrameActive)
        assertEquals(0, renderRequests)
    }

    @Test
    fun `a flight wakes the loop and keeps it awake until it lands`() {
        val rig = rig()
        val destination = OrbitPose(azimuthDegrees = 90f, elevationDegrees = 20f, distance = 1.5f)

        rig.flyTo(destination, durationMillis = 100)

        assertEquals(1, renderRequests)
        assertTrue(rig.isFrameActive)
        assertEquals(RigGesture.Fly, rig.gesture)

        rig.update(0.05f)
        assertTrue("half-way through the flight", rig.isFrameActive)
        assertTrue(rig.pose.azimuthDegrees > 0f && rig.pose.azimuthDegrees < 90f)

        rig.update(0.06f)
        assertFalse("landed", rig.isFrameActive)
        assertNull(rig.gesture)
        assertEquals(90f, rig.pose.azimuthDegrees, 1e-3f)
    }

    @Test
    fun `the turntable wakes the loop and owes frames while it runs`() {
        val rig = rig()

        rig.cinematic = true
        assertEquals(1, renderRequests)
        assertTrue(rig.isFrameActive)

        rig.cinematic = false
        assertFalse(rig.isFrameActive)
    }

    @Test
    fun `a distance change from the slider repaints a parked scene`() {
        val rig = rig()

        rig.setDistance(2.5f)

        assertEquals(1, renderRequests)
        assertEquals(2.5f, rig.pose.distance, 1e-3f)
    }
    @Test fun `selected moved subject focus and recenter both define the double tap home`() {
        val subject = RigSubject.entries.first()
        val originalSpot = io.github.sceneview.math.Position(subject.groundX, 0f, subject.groundZ)
        val movedSpot = originalSpot + io.github.sceneview.math.Position(0.6f, 0f, -0.5f)
        val target = CameraRig.focusTarget(subject, movedSpot, rigSceneHeight())
        val home = CameraRig.poseFor(CameraView.Hero, target, 4.97f * 0.82f / 0.92f)
        val rig = StudioCameraManipulator(home, { home.distance },
            onHomeRequested = { it.flyTo(home, durationMillis = 0) })
        assertTrue(rig.doubleTap(home, null, durationMillis = 0))
        assertEquals(home.distance * 0.5f, rig.pose.distance, 1e-4f)
        assertEquals(target, rig.pose.target)
        // A second double tap must return to the supplied home, including its angles and pivot.
        assertFalse(rig.doubleTap(home, null, durationMillis = 0))
        assertEquals(home, rig.pose)
        // Recenter from a different shot, then repeat. A wrong home can no longer pass this test.
        rig.flyTo(home.copy(azimuthDegrees = home.azimuthDegrees + 90f), durationMillis = 0)
        rig.doubleTapZoom(0, 0, false)
        assertEquals(home, rig.pose)
        assertTrue(rig.doubleTap(home, null, durationMillis = 0))
        assertEquals(target, rig.pose.target)
        assertFalse(rig.doubleTap(home, null, durationMillis = 0))
        assertEquals(home, rig.pose)
    }

}
