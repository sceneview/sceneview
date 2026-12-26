package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.OrbitPose
import io.github.sceneview.demo.demos.internal.StudioCameraManipulator
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowResetRenderWiringTest {

    @Test
    fun recenterMovesRigToSurfaceHomePoseAndRequestsRender() {
        val start = OrbitPose(
            target = Position(0.2f, 0.1f, -0.1f),
            azimuthDegrees = 48f,
            elevationDegrees = 52f,
            distance = 2.4f,
        )
        val rig = StudioCameraManipulator(
            initialPose = start,
            fitDistance = { 1.40f },
        )
        var renderRequests = 0

        contactShadowRecenter(
            rig = rig,
            mode = ContactShadowSurfaceMode.Table,
            strip = false,
            durationMillis = 0,
            requestRender = { renderRequests++ },
        )

        assertTrue("Recenter must wake render-on-demand loop", renderRequests > 0)
        val expected = contactShadowHomePose(ContactShadowSurfaceMode.Table, strip = false)
        assertEquals(expected.target.x, rig.pose.target.x, 1e-4f)
        assertEquals(expected.target.y, rig.pose.target.y, 1e-4f)
        assertEquals(expected.target.z, rig.pose.target.z, 1e-4f)
        assertEquals(expected.azimuthDegrees, rig.pose.azimuthDegrees, 1e-3f)
        assertEquals(expected.elevationDegrees, rig.pose.elevationDegrees, 1e-3f)
        assertEquals(expected.distance, rig.pose.distance, 1e-4f)
    }
}
