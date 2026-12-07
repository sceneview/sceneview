package io.github.sceneview.demo.demos

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.AssetSourceState
import io.github.sceneview.demo.DEMO_MODE_PILL_TAG
import io.github.sceneview.demo.common.placement.BUNDLED_PLACEMENT_MODELS
import io.github.sceneview.demo.theme.SceneViewDemoTheme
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
    private val car = BUNDLED_PLACEMENT_MODELS.first().copy(displayName = "Car Concept")

    @Test
    fun handoff_namesTheModel_andHidesSourceModesAndResetBeforePlacement() {
        show(modelHandoff = true)
        composeRule.onNodeWithText("Car Concept").assertIsDisplayed()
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
    fun catalogue_keepsDemoTitleSourceAndDisabledReset_withNoModePill() {
        show(modelHandoff = false)
        composeRule.onNodeWithText("Place a model").assertExists()
        composeRule.onNodeWithText("Car Concept").assertDoesNotExist()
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
                    model = car,
                    hasPlacement = hasPlacement,
                    onBack = {},
                    assetSource = AssetSourceState.Bundled,
                    onModels = {},
                    onReset = { hasPlacement = false },
                    controls = {},
                    scene = {},
                )
            }
        }
    }
}
