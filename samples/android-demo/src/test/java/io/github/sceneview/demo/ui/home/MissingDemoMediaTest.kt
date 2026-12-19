package io.github.sceneview.demo.ui.home

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.whatsnew.WhatsNewCategory
import io.github.sceneview.demo.whatsnew.WhatsNewFeatureCard
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Missing is a finished text card on every discovery surface, including future pager entries. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-xhdpi")
class MissingDemoMediaTest {
    @get:Rule val rule = createComposeRule()

    @Test fun missingCardsInLightTheme() = checkSurfaces(false)

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun missingCardsInDarkTheme() = checkSurfaces(true)

    @Test fun missingCardSharesAnIllustratedPeersHeightWithoutReservingMedia() {
        val missing = syntheticMissingDemo()
        assertNull("synthetic fixture must have no preview", DemoPreviews.previews[missing.id])
        val illustrated = ALL_DEMOS.first { it.id == "ar-orbital" }
        assertTrue(DemoPreviews.previews[illustrated.id] is DemoPreviews.Preview.Image)
        val peers = listOf(missing, illustrated)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                Row(Modifier.width(360.dp)) {
                    DemoMediaCard(missing, {}, Modifier.weight(1f).testTag("missing"), rowPeers = { peers })
                    DemoMediaCard(illustrated, {}, Modifier.weight(1f).testTag("illustrated"), rowPeers = { peers })
                }
            }
        }
        rule.onAllNodesWithTag("demo-media", useUnmergedTree = true).assertCountEquals(1)
        val missingBounds = rule.onNodeWithTag("missing").fetchSemanticsNode().boundsInRoot
        val illustratedBounds = rule.onNodeWithTag("illustrated").fetchSemanticsNode().boundsInRoot
        assertEquals(illustratedBounds.height, missingBounds.height, 2f)
        val title = ApplicationProvider.getApplicationContext<Context>().getString(missing.titleRes)
        val titleBounds = rule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("missing title starts in the text card, not below a media hole",
            titleBounds.top - missingBounds.top < missingBounds.height / 3)
    }

    private fun checkSurfaces(dark: Boolean) {
        val demo = syntheticMissingDemo()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val title = context.getString(demo.titleRes)
        var surface by mutableStateOf(SurfaceKind.Row)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = dark) {
                Box(Modifier.width(320.dp).testTag("card")) {
                    when (surface) {
                        SurfaceKind.Row -> DemoListRow(demo, {})
                        SurfaceKind.Banner -> DemoListRow(demo, {}, style = HomeRowStyle.Banner)
                        SurfaceKind.Grid -> DemoMediaCard(demo, {}, rowPeers = { listOf(demo) })
                        SurfaceKind.News -> WhatsNewFeatureCard("$title: See the changes",
                            WhatsNewCategory.Changed, listOf(demo to title), {})
                        SurfaceKind.Browse -> BrowseOnlineRow({})
                    }
                }
            }
        }
        assertTrue(DemoPreviews.resourceFor(demo.id, dark) == null)
        for (kind in SurfaceKind.entries) {
            rule.runOnIdle { surface = kind }
            rule.onAllNodesWithTag("demo-media", useUnmergedTree = true).assertCountEquals(0)
            run {
                val bounds = rule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot
                // A fixed image-height hole would make these short text cards at least 250 dp tall.
                assertTrue("$kind reserves a media-height hole", bounds.height < 500f)
            }
            if (kind == SurfaceKind.Row) {
                val card = rule.onNodeWithTag("card").fetchSemanticsNode().boundsInRoot
                val text = rule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue("text must use the former media half", text.left - card.left < card.width / 4)
            }
        }
    }

    private fun syntheticMissingDemo() =
        ALL_DEMOS.first { it.id == "point-and-ask" }.copy(id = "synthetic-missing-demo")

    private enum class SurfaceKind { Row, Banner, Grid, News, Browse }
}
