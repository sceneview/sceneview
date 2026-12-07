package io.github.sceneview.demo.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-440dpi")
class ArLauncherFirstPageTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `four complete Featured cards form two aligned rows above navigation on Pixel 4a`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val featured = FEATURED_AR_IDS.map { id -> ALL_DEMOS.first { it.id == id } }
        assertEquals(4, featured.size)
        val pixel4aDensity = 440f / 160f
        rule.setContent {
            SceneViewDemoTheme(darkTheme = true, dynamicColor = false) {
                // 1080 x 2340 / 440 dpi, conservatively reserving 151 dp for system
                // bars and app navigation. No scrolling before checking the whole grid.
                Box(Modifier.size((1080 / pixel4aDensity).dp, (2340 / pixel4aDensity - 151).dp)
                    .testTag("launcher-viewport")) {
                    ArLauncherScreen(
                        availability = ArCoreApk.Availability.SUPPORTED_INSTALLED,
                        cameraGranted = false,
                        cameraRecovery = ARCameraPermissionRecovery.Request,
                        onRequestCamera = {}, onOpenSettings = {},
                        onStartArSession = {}, onArDemoClick = {},
                    )
                }
            }
        }
        assertEquals(pixel4aDensity, rule.density.density, 0.001f)
        rule.onAllNodes(hasScrollAction()).assertCountEquals(1)
        val viewport = rule.onNodeWithTag("launcher-viewport").getUnclippedBoundsInRoot()
        val cards = featured.map { demo ->
            // Merged button semantics give the entire card, including its bottom padding,
            // rather than merely the visible portion of a clipped subtitle.
            val card = rule.onNodeWithText(context.getString(demo.titleRes)).assertIsDisplayed()
                .getUnclippedBoundsInRoot()
            assertTrue("${demo.id} is clipped: $card in $viewport",
                card.left >= viewport.left && card.right <= viewport.right &&
                    card.top >= viewport.top && card.bottom <= viewport.bottom)
            rule.onNodeWithText(context.getString(demo.subtitleRes)).assertIsDisplayed()
            val textLayouts = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(context.getString(demo.subtitleRes), useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
            val layout = textLayouts.single()
            assertTrue("${demo.id} subtitle exceeds three lines", layout.lineCount <= 3)
            card
        }
        cards.chunked(2).forEach { (left, right) ->
            assertEquals(left.top.value, right.top.value, 0.5f)
            assertEquals(left.bottom.value, right.bottom.value, 0.5f)
            assertTrue(left.right < right.left)
        }
        assertEquals(cards[0].left.value, cards[2].left.value, 0.5f)
        assertEquals(cards[1].right.value, cards[3].right.value, 0.5f)
        assertTrue("second row must be below the first", cards[2].top > cards[0].bottom)
        println("Pixel 4a Featured card heights (dp): ${cards.map { card -> (card.bottom - card.top).value }}; " +
            "clearance above navigation (dp): ${(viewport.bottom - cards.last().bottom).value}")
    }
}
