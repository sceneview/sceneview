@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.common

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoModeHost
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.fragments.ArCloudAnchorFragment
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.ui.ArCatalogueHint
import io.github.sceneview.demo.ui.home.HomeScreen
import io.github.sceneview.demo.ui.home.SamplesFilter
import io.github.sceneview.demo.ui.AR_CATALOGUE_HINT_TAG
import io.github.sceneview.demo.ui.home.HomeTestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The gate as composed (#4139): what it holds back is not in the composition at all — an
 * `ARScene` mounted behind a card would still start its session and its own permission
 * request — and a grant read on resume is enough to mount it, with no tap.
 *
 * What it is **not**: proof of the system dialog or of the round trip through the real
 * settings page. Those are covered by the owner's Pixel 4a checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArDemoPermissionGateComposeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `content is not composed while the camera is refused`() {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        setGate()

        composeRule.onNodeWithTag(CONTENT_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_required_title)).assertIsDisplayed()
        // Asking is still possible, so the way out is a button that asks — not settings.
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_allow)).assertIsDisplayed()
    }

    @Test
    fun `refusing the camera in Cloud Anchors keeps Collaborative visible and reachable`() {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        composeRule.setContent {
            SceneViewDemoTheme {
                DemoModeHost(ArCloudAnchorFragment.modes, tabToMode = emptyMap()) { mode ->
                    if (mode == 0) {
                        ArDemoPermissionGate("Cloud Anchors", onBack = {}) { error("Camera denied") }
                    } else {
                        // Keep the real mode switch, without starting Filament on the JVM.
                        DemoScaffold("Collaborative", onBack = {}) {
                            Box(Modifier.fillMaxSize().testTag(CONTENT_TAG))
                        }
                    }
                }
            }
        }

        fun openCollaborative() {
            composeRule.onNodeWithText(app.getString(R.string.ar_permission_required_title)).assertIsDisplayed()
            composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).assertDoesNotExist()
            val option = composeRule.onNodeWithTag("demo_mode_collaborative").assertIsDisplayed()
            // A fully transparent bottom band still has bounds and accepts clicks.
            val pixels = option.captureToImage().toPixelMap()
            assertTrue("The label must be visible on the dark stage", (0 until pixels.height).any { y ->
                (0 until pixels.width).any { x -> pixels[x, y].luminance() > 0.5f }
            })
            option.performClick()
            composeRule.onNodeWithTag(CONTENT_TAG).assertIsDisplayed()
        }
        openCollaborative()
        composeRule.onNodeWithTag("demo_mode_cloud-anchors").performClick()
        openCollaborative()
    }

    @Test
    fun `a grant read on resume mounts the content with no tap`() {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        setGate()
        composeRule.onNodeWithTag(CONTENT_TAG).assertDoesNotExist()

        // What the user does in system settings, then comes back.
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.onNodeWithTag(CONTENT_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_required_title)).assertDoesNotExist()
    }

    @Test
    fun `a granted camera composes the content at once`() {
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        setGate()

        composeRule.onNodeWithTag(CONTENT_TAG).assertIsDisplayed()
    }

    /** A debug QA state stages a camera screen without a camera, so without the gate. */
    @Test
    fun `a disabled gate lets the content through`() {
        shadowOf(app).denyPermissions(Manifest.permission.CAMERA)
        setGate(enabled = false)

        composeRule.onNodeWithTag(CONTENT_TAG).assertIsDisplayed()
    }

    @Test
    fun `an ambiguous answer keeps both recovery actions and neutral copy`() {
        var requests = 0
        var settingsOpened = 0
        composeRule.setContent {
            SceneViewDemoTheme {
                ArCameraPermissionGate(
                    permission = ArCameraPermission(
                        granted = false,
                        shouldShowRationale = false,
                        recovery = ARCameraPermissionRecovery.SettingsWithRequest,
                        request = { requests++ },
                        openSettings = { settingsOpened++ },
                    ),
                    blocked = { detail, action, onAction, onRequestAgain ->
                        ArPermissionCard("AR", detail, action, onAction, onRequestAgain)
                    },
                    content = { Box(Modifier.testTag(CONTENT_TAG)) },
                )
            }
        }
        composeRule.onNodeWithTag(CONTENT_TAG).assertDoesNotExist()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_fallback_subtitle)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_blocked_subtitle)).assertDoesNotExist()
        val settingsButton = composeRule.onNodeWithText(app.getString(R.string.ar_permission_open_settings))
        val requestButton = composeRule.onNodeWithText(app.getString(R.string.ar_permission_allow))
        assertTrue(settingsButton.getUnclippedBoundsInRoot().bottom <= requestButton.getUnclippedBoundsInRoot().top)
        assertEquals("ambiguous recovery must not prompt automatically", 0, requests)
        settingsButton.performClick()
        assertEquals(1, settingsOpened)
        assertEquals(0, requests)
        requestButton.performClick()
        assertEquals(1, requests)
    }

    @Test
    fun `launcher waits for a demo tap after an ambiguous permission answer`() {
        var opened: String? = null
        var settingsOpened = 0
        composeRule.setContent {
            SceneViewDemoTheme {
                ArCatalogue(
                    availability = ArCoreApk.Availability.SUPPORTED_INSTALLED,
                    cameraGranted = false,
                    cameraRecovery = ARCameraPermissionRecovery.SettingsWithRequest,
                    onOpenSettings = { settingsOpened++ },
                    onArDemoClick = { opened = it },
                )
            }
        }
        composeRule.onNodeWithText(app.getString(R.string.ar_tab_camera_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_open_settings)).assertDoesNotExist()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_allow)).assertDoesNotExist()
        composeRule.onNodeWithTag(HomeTestTags.GRID).performScrollToNode(hasTestTag(HomeTestTags.row("ar-placement")))
        composeRule.onNodeWithTag(HomeTestTags.row("ar-placement")).performClick()
        assertEquals("ar-placement", opened)
        assertEquals(0, settingsOpened)
    }

    @Test
    fun `permanently denied camera offers an inline settings link`() {
        var settingsOpened = 0
        composeRule.setContent {
            SceneViewDemoTheme {
                ArCatalogue(
                    availability = ArCoreApk.Availability.SUPPORTED_INSTALLED,
                    cameraGranted = false,
                    cameraRecovery = ARCameraPermissionRecovery.Settings,
                    onOpenSettings = { settingsOpened++ },
                    onArDemoClick = {},
                )
            }
        }
        composeRule.onNodeWithText(app.getString(R.string.ar_tab_camera_hint), substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(app.getString(R.string.ar_permission_required_title)).assertDoesNotExist()
        clickStatusLink(app.getString(R.string.ar_permission_open_settings))
        assertEquals(1, settingsOpened)
    }

    @Test
    fun `a failed ARCore lookup offers to check again, not a dead camera button`() {
        var checks = 0
        composeRule.setContent {
            SceneViewDemoTheme {
                ArCatalogue(
                    availability = ArCoreApk.Availability.UNKNOWN_ERROR,
                    cameraGranted = false,
                    cameraRecovery = ARCameraPermissionRecovery.Request,
                    onOpenSettings = {},
                    onArDemoClick = {},
                    onCheckAgain = { checks++ },
                )
            }
        }
        composeRule.onNodeWithText(app.getString(R.string.ar_status_unknown_error), substring = true).assertIsDisplayed()
        clickStatusLink(app.getString(R.string.ar_check_again))
        assertEquals(1, checks)
    }

    @Composable
    private fun ArCatalogue(
        availability: ArCoreApk.Availability,
        cameraGranted: Boolean,
        cameraRecovery: ARCameraPermissionRecovery,
        onOpenSettings: () -> Unit,
        onArDemoClick: (String) -> Unit,
        onCheckAgain: () -> Unit = {},
    ) {
        HomeScreen(
            demos = listedDemos(ALL_DEMOS, xrDevice = false), query = "", onQueryChange = {},
            onDemoClick = onArDemoClick, onBrowseOnlineClick = {}, filter = SamplesFilter.Ar,
            arHint = {
                ArCatalogueHint(availability, cameraGranted, cameraRecovery, onOpenSettings, onCheckAgain)
            },
        )
    }

    /** Tap the inline annotation, rather than treating the entire hint as a button. */
    private fun clickStatusLink(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        val hint = composeRule.onNodeWithTag(AR_CATALOGUE_HINT_TAG)
        hint.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val offset = layout.layoutInput.text.text.indexOf(label)
        assertTrue("Inline link is absent: $label", offset >= 0)
        val point = layout.getBoundingBox(offset).center
        hint.performTouchInput { click(point) }
    }

    private fun setGate(enabled: Boolean = true) {
        composeRule.setContent {
            SceneViewDemoTheme {
                ArDemoPermissionGate(title = "AR", onBack = {}, enabled = enabled) {
                    Box(Modifier.fillMaxSize().testTag(CONTENT_TAG))
                }
            }
        }
        composeRule.waitForIdle()
    }

    private companion object {
        const val CONTENT_TAG = "gated-content"
    }
}
