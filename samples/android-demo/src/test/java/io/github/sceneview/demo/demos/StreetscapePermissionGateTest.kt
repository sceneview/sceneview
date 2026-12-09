package io.github.sceneview.demo.demos

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.app.Application
import android.content.pm.PackageManager.PERMISSION_DENIED
import android.content.pm.PackageManager.PERMISSION_GRANTED
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
class StreetscapePermissionGateTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `upgrading approximate access in Settings opens Streetscape on resume`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
        composeRule.setContent {
            SceneViewDemoTheme {
                GeospatialPermissionGate(
                    title = "Streetscape",
                    deniedReason = "Denied",
                    approximateReason = "Approximate",
                    onBack = {},
                ) {
                    Text("Scene content")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.activityRule.scenario.onActivity { activity ->
            val request = checkNotNull(shadowOf(activity).lastRequestedPermission) {
                "Streetscape should request location on entry"
            }
            shadowOf(app).grantPermissions(ACCESS_COARSE_LOCATION)
            activity.onRequestPermissionsResult(
                request.requestCode,
                arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION),
                intArrayOf(PERMISSION_GRANTED, PERMISSION_DENIED),
            )
        }
        composeRule.onNodeWithText("Approximate").assertIsDisplayed()
        composeRule.onNodeWithText("Scene content").assertDoesNotExist()

        composeRule.onNodeWithText(app.getString(R.string.ar_permission_open_settings)).performClick()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(app).grantPermissions(ACCESS_FINE_LOCATION)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.onNodeWithText("Scene content").assertIsDisplayed()
        composeRule.onNodeWithText("Approximate").assertDoesNotExist()
    }
}
