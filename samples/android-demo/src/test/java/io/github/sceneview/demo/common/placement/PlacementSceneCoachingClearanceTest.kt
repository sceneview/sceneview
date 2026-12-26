package io.github.sceneview.demo.common.placement

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARCoachingOverlay
import io.github.sceneview.ar.ArGuidanceCue
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * `PlacementScene(coachingBottomClearance = …)` tells the SDK's coaching about chrome it cannot see
 * ([#3735](https://github.com/sceneview/sceneview/issues/3735)): the card and its "Surface found"
 * pill stay out of the band the host names, and the clearance is paid once.
 *
 * `PlacementScene` needs Filament and an ARCore session, so this composes [ARCoachingOverlay] with
 * the padding `PlacementScene` computes for it ([COACHING_PADDING]). Robolectric reports no
 * window inset, and the card renders in inspection mode, its resting pose.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlacementSceneCoachingClearanceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var cue by mutableStateOf(ArGuidanceCue.SCAN)

    private fun show() {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = true) {
                    Box(Modifier.fillMaxSize()) {
                        ARCoachingOverlay(cue = cue, contentPadding = COACHING_PADDING)
                    }
                }
            }
        }
        settle()
    }

    @Test
    fun hostClearance_keepsTheCardAndThePill_outOfTheBandItNames() {
        show()
        assertAboveBand("card", cardBounds())

        cue = ArGuidanceCue.SURFACE_FOUND
        settle()
        assertAboveBand("\"Surface found\" pill", pillBounds())
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    fun shortLandscapeWindow_thePillRestsOnTheBand_insteadOfDroppingOntoTheDock() {
        cue = ArGuidanceCue.SURFACE_FOUND
        show()
        val pill = pillBounds()
        val bandBottom = windowHeight() - DOCK_CLEARANCE

        // 360 dp - 16 dp gutter - 96 dp clearance leaves a 248 dp band: the full 120 dp drop
        // would put the pill's bottom 16 dp past it, on the dock. Clamped, it rests on the edge.
        assertDp(
            "in a short band the pill must rest exactly on the band's bottom edge. It is " +
                "${bandBottom - pill.bottom} above it: negative means it reached into the dock, " +
                "a full clearance means the clearance was paid twice.",
            expected = 0.dp,
            actual = bandBottom - pill.bottom,
        )
    }

    private fun settle() {
        composeRule.waitForIdle()
        // Past every enter transition.
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()
    }

    private fun assertAboveBand(what: String, bounds: DpRect) {
        val bandTop = windowHeight() - DOCK_CLEARANCE
        assertTrue(
            "the $what must end above the ${DOCK_CLEARANCE.value.toInt()} dp the host names; its " +
                "bottom is ${bounds.bottom - bandTop} into that band.",
            bounds.bottom <= bandTop + TOLERANCE,
        )
    }

    private fun cardBounds(): DpRect = composeRule
        .onNodeWithContentDescription(CARD_WORDS, substring = true)
        .getUnclippedBoundsInRoot()
        .let { DpRect(it.left, it.top, it.right, it.bottom) }

    private fun pillBounds(): DpRect = composeRule
        .onNodeWithContentDescription(FOUND_WORDS)
        .getUnclippedBoundsInRoot()
        .let { DpRect(it.left, it.top, it.right, it.bottom) }

    private fun windowHeight(): Dp = composeRule.onRoot().getUnclippedBoundsInRoot().bottom

    private fun assertDp(message: String, expected: Dp, actual: Dp) {
        // Sub-pixel tolerance: dp rounded through px at xhdpi; a real defect is a gutter or more.
        assertEquals(message, expected.value.toDouble(), actual.value.toDouble(), TOLERANCE.value.toDouble())
    }

    private companion object {
        /** What a host with this app's dock passes: the dock band plus one gutter. */
        val DOCK_CLEARANCE = 80.dp + SceneViewTokens.Space.md

        val TOLERANCE = 0.75.dp

        /** `sceneview_coaching_scan_surface`, the headline of the scan card. */
        const val CARD_WORDS = "Move your phone slowly"

        /** `sceneview_coaching_found_surface`. */
        const val FOUND_WORDS = "Surface found"

        /** What `PlacementScene` hands the card: the clearance less the card's own 16 dp gutter. */
        val COACHING_PADDING = PaddingValues(bottom = DOCK_CLEARANCE - 16.dp)
    }
}
