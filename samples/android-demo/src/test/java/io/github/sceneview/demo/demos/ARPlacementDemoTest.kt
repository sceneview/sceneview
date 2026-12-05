package io.github.sceneview.demo.demos

import androidx.compose.runtime.CompositionLocalProvider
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
import io.github.sceneview.demo.DemoModeSwitch
import io.github.sceneview.demo.LocalDemoModeSwitch
import io.github.sceneview.demo.common.placement.BUNDLED_PLACEMENT_MODELS
import io.github.sceneview.demo.fragments.ArPlacementFragment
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
    private var selectedMode = 0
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
    fun handoff_keepsWallAndQuickPlaceInsideSettings() {
        show(modelHandoff = true)
        composeRule.onNodeWithContentDescription("Demo settings").performClick()
        composeRule.onNodeWithTag(DEMO_MODE_PILL_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Wall").assertIsDisplayed().performClick()
        assertEquals(1, selectedMode)
        composeRule.onNodeWithText("Quick place").assertIsDisplayed().performClick()
        assertEquals(2, selectedMode)
    }

    @Test
    fun catalogue_keepsDemoTitleSourceModeBarAndDisabledReset() {
        show(modelHandoff = false)
        composeRule.onNodeWithText("Place a model").assertExists()
        composeRule.onNodeWithText("Car Concept").assertDoesNotExist()
        composeRule.onNodeWithText("Built-in model").assertIsDisplayed()
        composeRule.onNodeWithTag(DEMO_MODE_PILL_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Reset").assertIsDisplayed().assertIsNotEnabled()
    }

    private fun show(modelHandoff: Boolean) {
        composeRule.setContent {
            SceneViewDemoTheme {
                CompositionLocalProvider(
                    LocalDemoModeSwitch provides DemoModeSwitch(
                        modes = ArPlacementFragment.modes,
                        selected = 0,
                        onSelect = { selectedMode = it },
                    ),
                ) {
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
}
