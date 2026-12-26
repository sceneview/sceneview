package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
 * Accessibility and large-font layout tests for [LiftScrubberBar] and [ContactShadowSurfaceMode].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-rFR-w360dp-h800dp-notnight-440dpi")
class ContactShadowLabelsVisibleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun eachSurfaceModeHasDistinctLocalizedLabel() {
        val labels = ContactShadowSurfaceMode.entries.map { it.labelRes }.toSet()
        assertEquals(ContactShadowSurfaceMode.entries.size, labels.size)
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
        // Visual label and value text are merged away so TalkBack lands on a single slider stop.
        val textNodes = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            .fetchSemanticsNodes()
        assertEquals(0, textNodes.size)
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
