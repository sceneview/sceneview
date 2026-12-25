@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.common

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.LocalDemoChromeTopInset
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
