package io.github.sceneview.demo.common.placement

import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.common.ForcedTrackingFailure
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlacementHandoffOverlaysTest {
    @get:Rule val composeRule = createComposeRule()
    private val state = TapToPlaceState()
    private var restarts = 0
    private var viewerReturns = 0

    @Before
    fun setUp() {
        ForcedTrackingFailure.override = null
        state.cameraReady = true
        state.isTracking = true
        state.offerAsset(state.controller.selectModel(), PlacementModel("car", "Car Concept", "models/car.glb"))
        state.controller.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        state.controller.onFrame(FrameInput(10_000L, true, surfaceAvailable = false))
        state.phase = state.controller.phase
        state.searchStartedAtMillis = SystemClock.uptimeMillis()
        composeRule.mainClock.autoAdvance = false
    }

    @After
    fun tearDown() {
        ForcedTrackingFailure.override = null
    }

    @Test
    fun handoff_keepsGuidanceUntilTwentySeconds_thenShowsTheCalmCard() {
        show(modelHandoff = true)
        advance(19_000L)
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD).assertDoesNotExist()
        composeRule.onNodeWithText("Move your phone slowly · Point it at the floor").assertIsDisplayed()

        advance(2_000L)
        assertCalmCard()
        composeRule.onNodeWithText("Move your phone slowly · Point it at the floor").assertDoesNotExist()
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD_SECONDARY).performClick()
        assertEquals(1, viewerReturns)
        assertEquals(0, restarts)
    }

    @Test
    fun keepScanning_dismissesTheCardWithoutRestarting_andWaitsAnotherTwentySeconds() {
        show(modelHandoff = true)
        advance(21_000L)
        assertCalmCard()
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD_PRIMARY).performClick()
        advance(800L)
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD).assertDoesNotExist()
        composeRule.onNodeWithText("Move your phone slowly · Point it at the floor").assertIsDisplayed()
        assertEquals(PlacementPhase.SCANNING, state.phase)
        assertEquals(0, restarts)
        assertEquals(0, viewerReturns)

        // The SDK reaches its ten-second phase again while the demo continues coaching.
        composeRule.runOnIdle { state.phase = PlacementPhase.NO_SURFACE }
        advance(18_000L)
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD).assertDoesNotExist()
        advance(2_000L)
        assertCalmCard()
    }

    @Test
    fun catalogue_stillShowsItsOriginalCardAtTheSdkTimeout() {
        show(modelHandoff = false)
        advance(800L)
        composeRule.onNodeWithText("No surface found.").assertIsDisplayed()
        composeRule.onNodeWithText("Still looking for the floor").assertDoesNotExist()
    }

    private fun assertCalmCard() {
        composeRule.onNodeWithText("Still looking for the floor").assertIsDisplayed()
        composeRule.onNodeWithText("Aim at a patch of floor with some texture, and keep moving slowly.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD_PRIMARY)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Keep scanning").assertIsDisplayed()
        composeRule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD_SECONDARY)
            .assertIsDisplayed()
        composeRule.onNodeWithText("View in 3D").assertIsDisplayed()
    }

    @Test
    fun handoff_keepsTheColourwayBelowTheGuidanceDuringDragAndPinch() {
        show(modelHandoff = true, model = PlacementModel(
            id = "shoe", displayName = "Shoe", assetLocation = "models/shoe.glb", materialVariant = "street",
        ))
        advance(800L)
        val live = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        composeRule.onNodeWithTag(PlacementTestTags.COACHING_LINE).assertIsDisplayed().assert(live)
        composeRule.onNodeWithText("Move your phone slowly · Point it at the floor").assertIsDisplayed()
        composeRule.onNodeWithText("Showing a substitute model").assertDoesNotExist()
        val identity = composeRule.onNodeWithText("Shoe · Street")
        identity.assertIsDisplayed().assert(!live).assert(!hasAnyAncestor(live))
        val bounds = identity.getUnclippedBoundsInRoot()

        composeRule.runOnIdle {
            state.phase = PlacementPhase.ADJUSTING
            state.activeGesture = PlacementGesture.MOVING
            state.dragOffSurface = true
        }
        advance(800L)
        assertEquals(bounds, identity.assertIsDisplayed().getUnclippedBoundsInRoot())

        composeRule.runOnIdle {
            state.dragOffSurface = false
            state.activeGesture = PlacementGesture.SCALING
            state.scalePercent = 120
        }
        advance(800L)
        composeRule.onNodeWithTag(PlacementTestTags.SCALE_READOUT).assertIsDisplayed()
        assertEquals(bounds, identity.assertIsDisplayed().getUnclippedBoundsInRoot())
    }

    @Test
    fun handoff_disclosesTheSubstituteInTheSameSlot() {
        show(modelHandoff = true, model = BUNDLED_PLACEMENT_MODELS.first().copy(usesStandIn = true))
        advance(800L)
        composeRule.onNodeWithText("Showing a substitute model").assertIsDisplayed()
        advance(21_000L)
        assertCalmCard()
        composeRule.onNodeWithText("Showing a substitute model").assertDoesNotExist()
    }

    private fun show(modelHandoff: Boolean, model: PlacementModel? = null) {
        composeRule.setContent {
            SceneViewDemoTheme {
                Box(Modifier.fillMaxSize()) {
                    TapToPlaceStatusOverlays(
                        state = state,
                        modelHandoff = modelHandoff,
                        armedModel = model,
                        onViewIn3D = { viewerReturns++ },
                        onRestartSession = { restarts++ },
                    )
                }
            }
        }
        advance(16L)
    }

    private fun advance(millis: Long) {
        composeRule.mainClock.advanceTimeBy(millis + 16L)
        composeRule.waitForIdle()
    }
}
