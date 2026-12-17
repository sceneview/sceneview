package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.HeroOrbitCameraManipulator
import io.github.sceneview.demo.HeroOrbitResumeTest.FakeUserControl
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialsCameraTest {
    @Test
    fun `a fast pinch takes over before cancellation and stops on release`() {
        var radius = 3f
        lateinit var control: FakeUserControl
        val orbit = HeroOrbitCameraManipulator(
            yawProvider = { 0f },
            radius = radius,
            radiusProvider = { radius },
            yHeight = 0f,
            target = Position(0f),
            resumeAfterMillis = 0L,
            userControlFactory = { eye, pivot -> FakeUserControl(eye, pivot).also { control = it } },
        )
        val camera = MaterialsCamera(orbit) { radius = 6f }
        camera.scrollBegin(500, 900, 100f)
        assertEquals(6f, radius, 0f)
        assertEquals(3f, camera.getTransform().position.z, 1e-5f)

        // Multiple samples and a long stall in one frame must not multiply the zoom.
        camera.scrollUpdate(500, 900, 100f, 130f)
        camera.scrollUpdate(500, 900, 130f, 320f)
        camera.update(0.016f)
        val closer = camera.getTransform().position.z
        assertTrue(closer < 3f && closer > 2.7f)

        // Reverse and lift between frames. No queued travel or coast should follow.
        camera.scrollUpdate(500, 900, 320f, 290f)
        camera.scrollEnd()
        val released = camera.getTransform().position.z
        assertTrue(released > closer && released < closer * 1.1f)
        assertEquals(listOf("scrollEnd", "stopInertia"), control.calls)
        camera.grabEnd()
        camera.update(0.016f)
        assertEquals(released, camera.getTransform().position.z, 0f)
    }
}
