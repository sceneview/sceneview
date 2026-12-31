package io.github.sceneview.demo.demos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Accessibility, touch-isolation, and large-font layout tests for [LiftScrubberBar].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-rFR-w360dp-h800dp-notnight-440dpi")
class ContactShadowLabelsVisibleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en-rUS-w412dp-h430dp-port-xhdpi")
    fun shortSplitWindowKeepsLiftAndSurfaceChoicesOnOneLine() {
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                ContactShadowControls({ 0.07f }, {}, ContactShadowSurfaceMode.Floor, {})
            }
        }
        val lift = composeRule.onNodeWithContentDescription("Lift").assertIsDisplayed().getUnclippedBoundsInRoot()
        val first = composeRule.onNodeWithText("Floor").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(lift.right <= first.left)
        assertTrue(lift.top < first.bottom && lift.bottom > first.top)
    }

    @Test
    fun liftScrubberExposesLabelAndFormattedValueToTalkBack() {
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(modifier = Modifier.width(328.dp)) {
                    LiftScrubberBar(gapMeters = { 0.07f }, onGapChange = {})
                }
            }
        }

        val slider = composeRule.onNodeWithContentDescription("Hauteur").assertIsDisplayed()
        val stateDesc = slider.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertEquals("7 cm", stateDesc)
        val textNodes = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
        assertEquals(0, textNodes.size)
    }

    @Test
    fun tappingOutsideSliderTrackInsideLiftBarDoesNotLeakToBackground() {
        var backgroundClicks = 0
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(
                    modifier = Modifier
                        .width(328.dp)
                        .clickable { backgroundClicks++ },
                ) {
                    LiftScrubberBar(gapMeters = { 0.10f }, onGapChange = {})
                }
            }
        }

        // Tap on the leading "Hauteur" label area (x = 16 px) and trailing value area.
        composeRule.onRoot().performTouchInput {
            click(Offset(16f, centerY))
            click(Offset(width - 16f, centerY))
        }
        composeRule.waitForIdle()
        assertEquals("Taps on Lift bar edges must not leak to the 3D scene behind it", 0, backgroundClicks)
    }

    @Test
    fun aFingerThatSlidesAlongTheTrackLiftsTheObject() {
        var gap by mutableFloatStateOf(0f)
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(modifier = Modifier.width(328.dp)) {
                    LiftScrubberBar(gapMeters = { gap }, onGapChange = { gap = it })
                }
            }
        }

        // Small steps, as a finger sends them: whatever sits around the slider sees each move first
        // or last, and one that consumes it cancels the drag.
        composeRule.onNodeWithContentDescription("Hauteur").performTouchInput {
            // Well inside: the slider's semantics reach 10 dp past what a finger can take on each side.
            down(Offset(width * 0.2f, centerY))
            repeat(20) { moveBy(Offset(width * 0.025f, 0f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue("The object must follow the finger (got $gap m)", gap > CONTACT_MAX_MANUAL_GAP_METERS * 0.4f)
    }

    @Test
    fun arrowKeysLiftTheObjectFromTheSurfaceAndPutItBack() {
        var gap by mutableFloatStateOf(0f)
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(modifier = Modifier.width(328.dp)) {
                    LiftScrubberBar(gapMeters = { gap }, onGapChange = { gap = liftHeight(requested = it, shown = gap) })
                }
            }
        }

        val slider = composeRule.onNodeWithContentDescription("Hauteur").requestFocus()
        repeat(5) { slider.performKeyInput { pressKey(Key.DirectionRight) } }
        composeRule.waitForIdle()
        assertEquals("Five presses lift by 5 % of the track", CONTACT_MAX_MANUAL_GAP_METERS * 0.05f, gap, 1e-5f)

        repeat(5) { slider.performKeyInput { pressKey(Key.DirectionLeft) } }
        composeRule.waitForIdle()
        assertEquals("The last millimeters down are a touchdown", 0f, gap, 0f)
    }

    @Test
    fun liftScrubberStacksAboveTrackAt200PercentFontScaleOnNarrowPhone() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                    Box(modifier = Modifier.width(328.dp)) {
                        LiftScrubberBar(gapMeters = { CONTACT_MAX_MANUAL_GAP_METERS }, onGapChange = {})
                    }
                }
            }
        }

        val slider = composeRule.onNodeWithContentDescription("Hauteur").assertIsDisplayed()
        val bounds = slider.getUnclippedBoundsInRoot()
        val trackWidth = bounds.right - bounds.left
        assertTrue(
            "At 200% font scale in French on a 360 dp phone, the stacked slider track must stay wide (got $trackWidth)",
            trackWidth >= 240.dp,
        )
    }
}
