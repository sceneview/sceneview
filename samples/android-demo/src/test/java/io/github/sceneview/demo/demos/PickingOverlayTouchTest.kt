package io.github.sceneview.demo.demos

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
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
 * Touch-isolation, child-drag non-cancellation, TalkBack live region, and 200% font-scale tests
 * for the Picking & Collision overlay chrome.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-rFR-w360dp-h800dp-notnight-440dpi")
class PickingOverlayTouchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tappingStatusPillDoesNotLeakToSceneBehindIt() {
        var backgroundClicks by mutableIntStateOf(0)
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                Box(
                    modifier = Modifier.clickable { backgroundClicks++ },
                ) {
                    PickingSingleLineStatusPill(
                        text = "Totem d'atelier · Arche cobalt",
                        spokenDescription = "Totem d'atelier · Arche cobalt",
                    )
                }
            }
        }

        val pill = composeRule.onNodeWithContentDescription("Totem d'atelier · Arche cobalt")
        pill.performTouchInput {
            click(center)
            click(Offset(width * 0.25f, centerY))
        }
        composeRule.waitForIdle()
        assertEquals(
            "Taps on the status pill must never fall through to the 3D view",
            0,
            backgroundClicks,
        )
    }

    @Test
    fun parentTapShieldDoesNotCancelChildDragGesture() {
        var draggedPx by mutableFloatStateOf(0f)
        var dragStartedCount by mutableIntStateOf(0)
        var dragStoppedCount by mutableIntStateOf(0)

        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                // Mirrors Contact shadows regression check: parent uses absorbOverlayTaps()
                // while a child inside receives incremental finger drag events.
                Box(
                    modifier = Modifier
                        .width(320.dp)
                        .absorbOverlayTaps(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("child-slider")
                            .draggable(
                                orientation = Orientation.Horizontal,
                                state = rememberDraggableState { delta -> draggedPx += delta },
                                onDragStarted = { dragStartedCount++ },
                                onDragStopped = { dragStoppedCount++ },
                            ),
                    )
                }
            }
        }

        composeRule.onNodeWithTag("child-slider").performTouchInput {
            down(Offset(width * 0.15f, centerY))
            repeat(18) { moveBy(Offset(width * 0.035f, 0f)) }
            up()
        }
        composeRule.waitForIdle()

        assertEquals("Child drag must start cleanly under absorbOverlayTaps()", 1, dragStartedCount)
        assertEquals("Child drag must complete cleanly without cancellation", 1, dragStoppedCount)
        assertTrue("Child must receive the full horizontal drag delta (got $draggedPx px)", draggedPx > 120f)
    }

    @Test
    fun statusPillStaysLegibleAt200PercentFontScaleAndExposesPoliteLiveRegion() {
        val label = "Totem d'atelier · Coupelle en laiton"
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                    Box(modifier = Modifier.width(328.dp)) {
                        PickingSingleLineStatusPill(text = label, spokenDescription = label)
                    }
                }
            }
        }

        val node = composeRule.onNodeWithContentDescription(label).assertIsDisplayed()
        assertEquals(LiveRegionMode.Polite, node.fetchSemanticsNode().config[SemanticsProperties.LiveRegion])
        val bounds = node.getUnclippedBoundsInRoot()
        val pillWidth = bounds.right - bounds.left
        val pillHeight = bounds.bottom - bounds.top
        assertTrue(
            "Pill must stay non-collapsed at 200% font scale (got $pillWidth x $pillHeight)",
            pillWidth >= 36.dp && pillHeight >= 20.dp,
        )
    }
}
