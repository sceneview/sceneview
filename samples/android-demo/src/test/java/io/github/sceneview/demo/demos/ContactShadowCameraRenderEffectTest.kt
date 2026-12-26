package io.github.sceneview.demo.demos

import androidx.compose.ui.test.junit4.createComposeRule
import io.github.sceneview.demo.demos.internal.StudioCameraManipulator
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric regression test verifying [ContactShadowCameraSyncEffect] updates the camera rig and
 * wakes the render-on-demand loop on initial mount, mode switch, recenter, and reset (#4346).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ContactShadowCameraRenderEffectTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun modeSwitchRecenterAndResetWakeRenderLoopAndTargetRequestedPose() {
        val state = ContactShadowDemoState()
        val rig = StudioCameraManipulator(
            initialPose = contactShadowHomePose(ContactShadowSurfaceMode.Floor, strip = false),
            fitDistance = { 1.75f },
        )
        var renderRequests = 0

        composeRule.setContent {
            ContactShadowCameraSyncEffect(
                rig = rig,
                mode = state.surfaceMode,
                cameraHomeGeneration = state.cameraHomeGeneration,
                strip = false,
                viewportAspect = 0.45f,
                durationMillis = 0,
                requestRender = { renderRequests++ },
            )
        }
        composeRule.runOnIdle { assertEquals(1, renderRequests) }

        composeRule.runOnIdle { state.surfaceMode = ContactShadowSurfaceMode.Table }
        composeRule.runOnIdle {
            assertEquals(2, renderRequests)
            val tablePose = contactShadowHomePose(ContactShadowSurfaceMode.Table, strip = false, viewportAspect = 0.45f)
            assertEquals(tablePose.elevationDegrees, rig.pose.elevationDegrees, 1e-3f)
            assertEquals(tablePose.distance, rig.pose.distance, 1e-3f)
        }

        composeRule.runOnIdle { state.recenter() }
        composeRule.runOnIdle { assertEquals(3, renderRequests) }

        composeRule.runOnIdle { state.reset() }
        composeRule.runOnIdle {
            assertEquals(4, renderRequests)
            val floorPose = contactShadowHomePose(ContactShadowSurfaceMode.Floor, strip = false, viewportAspect = 0.45f)
            assertEquals(floorPose.elevationDegrees, rig.pose.elevationDegrees, 1e-3f)
            assertEquals(floorPose.distance, rig.pose.distance, 1e-3f)
        }
    }
}
