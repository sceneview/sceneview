package io.github.sceneview.demo.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-notnight-xhdpi")
class HomeViewerDockTest {
    @get:Rule val rule = createComposeRule()

    @Test
    @Config(qualifiers = "w851dp-h393dp-land-notnight-xhdpi")
    fun `the Home dock exposes selected tools and switch state like the demo dock`() {
        var spinning by mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                HomeViewerDock(
                    items = listOf(
                        DockItem(Icons.Outlined.Category, "Models", {}, selected = true),
                        DockItem(Icons.Outlined.PlayCircle, "Spin", { spinning = !spinning },
                            selected = spinning, toggle = true),
                    ),
                    accent = DockItem(Icons.Filled.ViewInAr, "View in AR", {}, inlineLabel = true),
                )
            }
        }
        rule.onNodeWithContentDescription("Models").assertIsSelected()
        rule.onNodeWithContentDescription("Spin").assertIsOn().performClick().assertIsOff()
    }

    private fun setDock() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                HomeViewerDock(
                    items = listOf(
                        DockItem(Icons.Outlined.Category, "Models", {}),
                        DockItem(Icons.Outlined.WbSunny, "Light", {}),
                        DockItem(Icons.Outlined.PlayCircle, "Animate", {}, caption = homeAnimateCaption()),
                        DockItem(Icons.Outlined.RestartAlt, "Reset", {}),
                    ),
                    accent = DockItem(Icons.Filled.ViewInAr, "View in AR", {}, inlineLabel = true),
                )
            }
        }
    }

    @Test fun `360 dp keeps all four tools and the complete AR button inside the dock`() {
        setDock()
        rule.onNodeWithText("Anim").assertIsDisplayed()
        assertToolsAndArFit()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-notnight-xhdpi")
    fun `a wider phone retains the Animate caption`() {
        setDock()
        rule.onNodeWithText("Animate").assertIsDisplayed()
        assertToolsAndArFit()
    }

    private fun assertToolsAndArFit() {
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        val accent = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK_ACCENT).getUnclippedBoundsInRoot()
        for (label in listOf("Models", "Light", "Animate", "Reset")) {
            val tool = rule.onNodeWithContentDescription(label).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$label must not overlap View in AR", tool.right <= accent.left)
            assertTrue("$label must be inside the dock", tool.left >= dock.left)
        }
        val label = rule.onNodeWithText("View in AR", useUnmergedTree = true)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the AR caption must fit inside its button", label.left >= accent.left && label.right <= accent.right)
        assertTrue("the AR button must fit inside the dock", accent.right <= dock.right)
    }
}
