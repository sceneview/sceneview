package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.StudioCameraManipulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowCameraRenderEffectTest {

    @Test
    fun modeSwitchRecenterRequestsRenderAndTargetsRequestedContext() {
        val rig = StudioCameraManipulator(
            initialPose = contactShadowHomePose(ContactShadowSurfaceMode.Floor, strip = false),
            fitDistance = { 1.40f },
        )
        var renderRequests = 0

        ContactShadowSurfaceMode.entries.forEach { mode ->
            contactShadowRecenter(
                rig = rig,
                mode = mode,
                strip = false,
                durationMillis = 0,
                requestRender = { renderRequests++ },
            )
            val expected = contactShadowHomePose(mode, strip = false)
            assertEquals(expected.azimuthDegrees, rig.pose.azimuthDegrees, 1e-4f)
            assertEquals(expected.elevationDegrees, rig.pose.elevationDegrees, 1e-4f)
            assertEquals(expected.distance, rig.pose.distance, 1e-4f)
        }

        assertEquals(ContactShadowSurfaceMode.entries.size, renderRequests)
        assertTrue(rig.pose.distance > 0f)
    }
}
