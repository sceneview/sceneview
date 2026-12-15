package io.github.sceneview.demo.ui.home

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr-w393dp-h851dp-notnight-440dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTextLayoutTest {
    @get:Rule val rule = createComposeRule()

    @Test fun frenchDockAtLargeText() = checkDock(fontScale = 1.3f)

    @Test
    @Config(qualifiers = "fr-w393dp-h851dp-night-440dpi")
    fun frenchDockAtMaximumText() = checkDock(fontScale = 2f)

    private fun checkDock(fontScale: Float) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SceneViewDemoTheme(dynamicColor = false) {
                    HomeViewerDock(
                        items = listOf(
                            DockItem(Icons.Outlined.Category, stringResource(R.string.demo_model_picker_title), {}),
                            DockItem(Icons.Outlined.WbSunny, stringResource(R.string.home_scene_light), {}),
                            DockItem(Icons.Outlined.PlayCircle, stringResource(R.string.viewer_dock_animate), {},
                                caption = homeAnimateCaption()),
                            DockItem(Icons.Outlined.RestartAlt, stringResource(R.string.viewer_dock_recenter), {}),
                        ),
                        accent = DockItem(Icons.Filled.ViewInAr, stringResource(R.string.scan_result_view_ar), {}),
                    )
                }
            }
        }
        val labels = listOf("Modèles", "Lumière", "Animer", "Centrer", "AR")
        val bounds = labels.map { assertTextFits(it).getUnclippedBoundsInRoot() }
        bounds.forEachIndexed { index, a ->
            for (b in bounds.drop(index + 1)) {
                assertTrue("Dock labels must be separated at $fontScale: $a and $b",
                    a.right < b.left || a.left > b.right || a.bottom < b.top || a.top > b.bottom)
            }
        }
        rule.onNodeWithContentDescription("Voir en AR").assertIsDisplayed()
    }

    @Test fun frenchRailTitlesFitInPortrait() = checkRail()

    @Test
    @Config(qualifiers = "en-w851dp-h393dp-land-notnight-440dpi")
    fun englishRailTitlesFitInLandscape() = checkRail()

    private fun checkRail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalogue = homeDemoCatalogue(listedDemos(ALL_DEMOS, xrDevice = false))
        var fontScale by mutableFloatStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SceneViewDemoTheme(dynamicColor = false) {
                    HomeDemoRail(catalogue, onDemoClick = {}, onSamples = {})
                }
            }
        }
        for (scale in listOf(1f, 1.3f)) {
            rule.runOnIdle { fontScale = scale }
            for (demo in catalogue.demos) {
                rule.onNode(hasScrollToIndexAction()).performScrollToKey(demo.id)
                assertTextFits(context.getString(demo.titleRes))
            }
        }
    }

    private fun assertTextFits(text: String) = rule.onNodeWithText(text, useUnmergedTree = true)
        .assertIsDisplayed().apply {
            val layouts = mutableListOf<TextLayoutResult>()
            performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertFalse("$text overflows", layout.hasVisualOverflow)
            repeat(layout.lineCount) { line ->
                assertFalse("$text is ellipsized", layout.isLineEllipsized(line))
            }
        }
}
