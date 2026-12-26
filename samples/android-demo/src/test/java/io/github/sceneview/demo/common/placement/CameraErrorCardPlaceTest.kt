package io.github.sceneview.demo.common.placement

import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.FrameInput
import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.demo.AR_CAMERA_INIT_SCRIM_TIMEOUT_MS
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.common.showCameraTestBars
import io.github.sceneview.demo.demos.internal.PeopleOcclusionStatus
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real first-frame timer, scaffold and card, without a native camera or renderer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w640dp-h360dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CameraErrorCardPlaceTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf(AutoPlacementState())
    private var availability by mutableStateOf<ARCoreAvailability?>(null)
    private var restarts = 0
    private lateinit var host: View

    private fun showCamera() {
        val depth = FeatureComparisonControl(initiallyEnabled = true).apply { confirmSupport(true) }
        rule.setContent {
            host = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                SceneViewDemoTheme {
                    DemoScaffold(
                        title = "Occlusion par profondeur",
                        onBack = {},
                        chromeToggleOnTap = false,
                        topOverlay = {
                            FeatureComparisonStatus(
                                PlacementFeature.DEPTH, depth, state,
                                cameraFailed = state.hasCameraError(availability),
                                peopleStatus = PeopleOcclusionStatus.Starting,
                            )
                        },
                    ) {
                        PlacementCameraStartup(state, availability, replaying = false) {
                            restarts++
                            state = AutoPlacementState()
                        }
                    }
                }
            }
        }
    }

    @Test
    fun fullScreenTimeoutLeavesATappableRetry() {
        showCamera()
        rule.mainClock.advanceTimeBy(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS / 2)
        rule.onNodeWithTag(DemoScaffoldTestTags.FULL_SCREEN).performClick()
        rule.onNodeWithTag(DemoScaffoldTestTags.FULL_SCREEN_EXIT).assertIsDisplayed()
        rule.onNodeWithText("Réessayez").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS / 2 + 500)
        rule.onNodeWithTag(DemoScaffoldTestTags.FULL_SCREEN_EXIT).assertIsDisplayed()
        rule.onNodeWithText("La caméra n'a pas pu démarrer.").assertIsDisplayed()
        rule.onNodeWithText("Réessayez").assertIsDisplayed().performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(1, restarts)
            assertEquals(PlacementPhase.INITIALIZING, state.phase)
        }
        rule.onNodeWithText("Réessayez").assertDoesNotExist()
    }

    @Test
    fun cardClearsTitleAndDockAndYieldsToALateSdkVerdict() {
        showCamera()
        rule.mainClock.advanceTimeBy(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS + 500)
        rule.onNodeWithText("Occlusion activée", substring = true).assertDoesNotExist()
        val card = rule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD).getUnclippedBoundsInRoot()
        val title = rule.onNodeWithTag(DemoScaffoldTestTags.IDENTITY_ROW).getUnclippedBoundsInRoot()
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        assertTrue("Card $card between $title and $dock", card.top >= title.bottom && card.bottom <= dock.top)
        rule.onNodeWithText("Réessayez").assertIsDisplayed()
        rule.runOnIdle { availability = ARCoreAvailability.SessionFailed }
        rule.onNodeWithText("Réessayez").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "fr-w640dp-h320dp-land-xhdpi")
    fun shortLandscapeShowsALineAndAFullRetryTargetBetweenSystemBars() {
        showCamera()
        rule.showCameraTestBars(host)
        rule.mainClock.advanceTimeBy(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS + 500)

        val window = rule.onRoot().getUnclippedBoundsInRoot()
        val title = rule.onNodeWithTag(DemoScaffoldTestTags.IDENTITY_ROW).getUnclippedBoundsInRoot()
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        assertTrue(title.top >= window.top + 24.dp && dock.bottom <= window.bottom - 24.dp)
        val message = rule.onNodeWithText("La caméra n'a pas pu démarrer.").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        message.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val visibleHeight = message.fetchSemanticsNode().boundsInRoot.height
        assertTrue("A whole line must be visible", visibleHeight >= layouts.single().getLineBottom(0))
        val card = rule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD).getUnclippedBoundsInRoot()
        assertTrue("Card $card between $title and $dock", card.top >= title.bottom && card.bottom <= dock.top)
        val retry = rule.onNodeWithTag(PlacementTestTags.PLACEMENT_CARD_PRIMARY).assertIsDisplayed()
        val action = retry.getUnclippedBoundsInRoot()
        assertTrue(action.bottom - action.top >= 48.dp && action.right - action.left >= 48.dp)
        retry.performTouchInput { click() }
        rule.runOnIdle { assertEquals(1, restarts) }
    }

    @Test
    fun evenAnUntrackedFrameCancelsTheDeadline() {
        showCamera()
        rule.onNodeWithText("Occlusion activée", substring = true).assertDoesNotExist()
        rule.runOnIdle { state.onFrame(FrameInput(1000L, tracking = false, surfaceAvailable = false)) }
        rule.mainClock.advanceTimeBy(AR_CAMERA_INIT_SCRIM_TIMEOUT_MS + 500)
        rule.onNodeWithText("Occlusion activée", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Réessayez").assertDoesNotExist()
    }
}
