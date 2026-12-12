package io.github.sceneview.demo.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w360dp-h780dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeViewerDockTest {
    @get:Rule val rule = createComposeRule()

    private fun setDock() {
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false, dynamicColor = false) {
                HomeViewerDock(
                    items = listOf(
                        DockItem(Icons.Outlined.Category, stringResource(R.string.demo_model_picker_title), {}),
                        DockItem(Icons.Outlined.WbSunny, stringResource(R.string.home_scene_light), {}),
                        DockItem(Icons.Outlined.PlayCircle, stringResource(R.string.viewer_dock_animate), {},
                            caption = homeAnimateCaption()),
                        DockItem(Icons.Outlined.RestartAlt, stringResource(R.string.viewer_dock_recenter), {}),
                    ),
                    accent = DockItem(Icons.Filled.ViewInAr, stringResource(R.string.scan_result_view_ar), {},
                        inlineLabel = true),
                )
            }
        }
    }

    @Test fun `English at 360 dp keeps all four tools and the complete AR button inside the dock`() {
        setDock()
        assertToolsAndArFit(listOf("Models", "Light", "Animate", "Reset"), "Anim", "View in AR")
    }

    @Test
    @Config(qualifiers = "fr-w360dp-h780dp-notnight-440dpi")
    fun `French at 360 dp keeps the complete Reset caption clear of the AR pill`() {
        setDock()
        assertToolsAndArFit(listOf("Modèles", "Lumière", "Animer", "Réinitialiser"), "Anim.", "Voir en AR")
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-notnight-xhdpi")
    fun `a wider phone retains the Animate caption`() {
        setDock()
        assertToolsAndArFit(listOf("Models", "Light", "Animate", "Reset"), "Animate", "View in AR")
    }

    private fun assertToolsAndArFit(tools: List<String>, animateCaption: String, arCaption: String) {
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        val accent = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK_ACCENT).getUnclippedBoundsInRoot()
        val tolerance = 0.01.dp // Allow rounding when pixel positions and sizes are converted to dp.
        var previousRight = dock.left
        for ((index, label) in tools.withIndex()) {
            val tool = rule.onNodeWithContentDescription(label).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$label must not overlap $arCaption", tool.right <= accent.left + tolerance)
            assertTrue("$label must fit after the preceding tool or dock edge", previousRight <= tool.left + tolerance)
            val caption = assertCaptionFits(if (index == 2) animateCaption else label)
            assertTrue(
                "$label caption must fit inside its button",
                tool.left <= caption.left + tolerance && caption.right <= tool.right + tolerance,
            )
            previousRight = tool.right
        }
        val label = assertCaptionFits(arCaption)
        assertTrue(
            "the AR caption must fit inside its button",
            accent.left <= label.left + tolerance && label.right <= accent.right + tolerance,
        )
        assertTrue("the AR button must fit inside the dock", accent.right <= dock.right + tolerance)
    }

    private fun assertCaptionFits(caption: String): DpRect {
        val node = rule.onNodeWithText(caption, useUnmergedTree = true).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue("$caption must be fully visible", !layout.hasVisualOverflow && !layout.isLineEllipsized(0))
        return node.getUnclippedBoundsInRoot()
    }
}
