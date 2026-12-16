package io.github.sceneview.demo.demos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.AssetSourceState
import io.github.sceneview.demo.DEMO_MODE_PILL_TAG
import io.github.sceneview.demo.common.placement.BUNDLED_PLACEMENT_MODELS
import io.github.sceneview.demo.common.placement.PlacementPhase
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real camera chrome, with an empty scene slot: no ARCore session or Filament engine. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ARPlacementDemoTest {
    @get:Rule val composeRule = createComposeRule()
    private var hasPlacement by mutableStateOf(false)
    private var phase by mutableStateOf(PlacementPhase.TRACKING_LOST)
    private var recenterRequests = 0
    private val subject = BUNDLED_PLACEMENT_MODELS.first()

    @Test
    fun handoff_namesTheModel_andHidesSourceModesAndResetBeforePlacement() {
        show(modelHandoff = true)
        composeRule.onNodeWithText(subject.displayName).assertIsDisplayed()
        composeRule.onNodeWithText("Built-in model").assertDoesNotExist()
        composeRule.onNodeWithTag(DEMO_MODE_PILL_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("Reset").assertDoesNotExist()
        composeRule.onNodeWithText("Models").assertIsDisplayed()
    }

    @Test
    fun handoff_addsResetWhenPlaced_andRemovesItWhenReset() {
        show(modelHandoff = true)
        composeRule.runOnIdle { hasPlacement = true }
        composeRule.onNodeWithText("Reset").assertIsDisplayed().assertIsEnabled().performClick()
        composeRule.onNodeWithText("Reset").assertDoesNotExist()
    }

    @Test
    fun recenter_onlyEnablesWhenPlacedOrAdjusting_andKeepsResetAvailable() {
        show(modelHandoff = false)
        composeRule.onNodeWithText("Recenter").assertDoesNotExist()
        composeRule.runOnIdle { hasPlacement = true }
        val recenter = composeRule.onNodeWithContentDescription("Recenter the model in front of you")
        for (current in PlacementPhase.entries) {
            composeRule.runOnIdle { phase = current }
            when (current) {
                PlacementPhase.PLACED, PlacementPhase.ADJUSTING -> recenter.assertIsEnabled()
                else -> recenter.assertIsNotEnabled()
            }
        }
        composeRule.runOnIdle { phase = PlacementPhase.PLACED }
        composeRule.onNodeWithText("Recenter").assertIsDisplayed().assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(1, recenterRequests) }
        composeRule.onNodeWithText("Reset").assertIsEnabled().performClick()
        composeRule.onNodeWithText("Recenter").assertDoesNotExist()
    }

    @Test
    fun catalogue_keepsDemoTitleSourceAndDisabledReset_withNoModePill() {
        show(modelHandoff = false)
        composeRule.onNodeWithText("Place a model").assertExists()
        composeRule.onNodeWithText(subject.displayName).assertDoesNotExist()
        composeRule.onNodeWithText("Built-in model").assertIsDisplayed()
        // One screen, no mode switch (#5262): Floor | Wall lives on the chooser.
        composeRule.onNodeWithTag(DEMO_MODE_PILL_TAG).assertDoesNotExist()
        composeRule.onNodeWithText("Reset").assertIsDisplayed().assertIsNotEnabled()
    }

    private fun show(modelHandoff: Boolean) {
        composeRule.setContent {
            SceneViewDemoTheme {
                ARPlacementScaffold(
                    modelHandoff = modelHandoff,
                    model = subject,
                    hasPlacement = hasPlacement,
                    onBack = {},
                    assetSource = AssetSourceState.Bundled,
                    onModels = {},
                    onReset = { hasPlacement = false },
                    canRecenter = phase.canRecenter,
                    onRecenter = { recenterRequests++ },
                    controls = {},
                    scene = {},
                )
            }
        }
    }
}
