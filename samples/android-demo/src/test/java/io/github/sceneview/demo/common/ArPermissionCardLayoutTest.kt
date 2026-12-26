@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.common

import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.LocalDemoChromeTopInset
import io.github.sceneview.demo.demos.DollhousePermissionScreen
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w640dp-h320dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArPermissionCardLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun recordedRoomKeepsSettingsAndThe3DViewTappable() {
        var settings = 0
        var previews = 0
        val denied = ArCameraPermission(
            granted = false,
            shouldShowRationale = false,
            recovery = ARCameraPermissionRecovery.Settings,
            request = { error("Permission is permanently denied") },
            openSettings = { settings++ },
        )
        lateinit var host: View
        rule.setContent {
            host = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                SceneViewDemoTheme {
                    DollhousePermissionScreen(denied, onBack = {}, onViewIn3D = { previews++ })
                }
            }
        }
        rule.showCameraTestBars(host)
        rule.mainClock.advanceTimeBy(1_000)
        val window = rule.onRoot().getUnclippedBoundsInRoot()
        val title = rule.onNodeWithTag(DemoScaffoldTestTags.IDENTITY_ROW).getUnclippedBoundsInRoot()
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        assertTrue(title.top >= window.top + 24.dp && dock.bottom <= window.bottom - 24.dp)
        val button = rule.onNodeWithText("Ouvrir les paramètres").assertIsDisplayed()
        val bounds = button.getUnclippedBoundsInRoot()
        assertTrue("Settings $bounds between $title and $dock", bounds.top >= title.bottom && bounds.bottom <= dock.top)
        assertTrue(bounds.bottom - bounds.top >= 48.dp)
        button.performTouchInput { click() }
        rule.onNodeWithContentDescription("Afficher en 3D").assertIsDisplayed().performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(1, settings)
            assertEquals(1, previews)
        }
    }

    @Test
    fun settingsStaysInReachWhileTheExplanationScrolls() {
        var opened = 0
        val permission = ArCameraPermission(
            granted = false,
            shouldShowRationale = false,
            recovery = ARCameraPermissionRecovery.Settings,
            request = { error("The system dialog is no longer available") },
            openSettings = { opened++ },
        )
        rule.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, 2f),
                LocalDemoChromeTopInset provides 80.dp,
            ) {
                SceneViewDemoTheme {
                    ArCameraStagePermissionGate(permission) { error("Camera permission was denied") }
                }
            }
        }

        val settings = rule.onNodeWithText("Ouvrir les paramètres").assertIsDisplayed()
        val bounds = settings.getUnclippedBoundsInRoot()
        assertTrue("Settings needs a full touch target: $bounds", bounds.bottom - bounds.top >= 48.dp)
        val explanation = rule.onNode(hasScrollAction())
        explanation.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2000f) }
        val range = explanation.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(range.value() > 0f)
        assertEquals(bounds, settings.getUnclippedBoundsInRoot())
        settings.performTouchInput { click() }
        rule.runOnIdle { assertEquals(1, opened) }
    }
}
