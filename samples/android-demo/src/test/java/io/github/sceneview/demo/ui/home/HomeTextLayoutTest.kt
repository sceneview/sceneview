package io.github.sceneview.demo.ui.home

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.viewerModelBand
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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

    @Test
    @Config(qualifiers = "fr-w360dp-h780dp-notnight-440dpi")
    fun frenchDockAt360dp() = checkDock(1f, "Voir en AR")

    @Test fun frenchDockAtIncreasedText() = checkDock(1.15f, "Voir en AR")

    @Test fun frenchDockAtLargeText() = checkDock(1.3f, "AR")

    @Test fun frenchDockOnTwoRows() = checkDock(1.5f, "Voir en AR", rows = 2)

    @Test
    @Config(qualifiers = "fr-w393dp-h851dp-night-440dpi")
    fun frenchDockAtMaximumText() = checkDock(2f, "AR", rows = 2)

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-notnight-440dpi")
    fun englishDockAt411dp() = checkDock(1.15f, "View in AR")

    @Test
    @Config(qualifiers = "en-w851dp-h393dp-land-notnight-440dpi")
    fun englishDockInLandscape() = checkDock(1.5f, "View in AR")

    /** Without AR the accent is "Surprise", which has no short form: only its icon stays. */
    @Test
    @Config(qualifiers = "en-w320dp-h640dp-notnight-440dpi")
    fun englishDockWithoutArAtMaximumTextIn320dp() {
        checkDockWithoutAr(2f)
        rule.onNodeWithText("Surprise", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-notnight-440dpi")
    fun englishDockWithoutArAtMaximumText() {
        checkDockWithoutAr(2f)
        rule.onNodeWithText("Surprise", useUnmergedTree = true).assertTextFits()
    }

    private fun checkDockWithoutAr(fontScale: Float) {
        val captions = listOf("Models", "Light", "Anim", "Reset")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SceneViewDemoTheme(dynamicColor = false) {
                    HomeViewerDock(
                        items = captions.map { DockItem(Icons.Outlined.Category, it, {}) },
                        accent = DockItem(Icons.Filled.ViewInAr, "Surprise", {}),
                    )
                }
            }
        }
        rule.onNodeWithContentDescription("Surprise").assertIsDisplayed()
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        captions.forEach { caption ->
            val text = rule.onNodeWithText(caption, useUnmergedTree = true).assertTextFits()
            val tool = rule.onNodeWithContentDescription(caption).getUnclippedBoundsInRoot()
            val bounds = text.getUnclippedBoundsInRoot()
            assertTrue("$caption is wider than its slot", bounds.left >= tool.left && bounds.right <= tool.right)
            // Two rows of tools keep off the rounded edge of the dock.
            assertTrue("$caption touches the edge of the dock",
                tool.top - dock.top >= 7.dp && dock.bottom - tool.bottom >= 7.dp)
        }
    }

    private fun checkDock(fontScale: Float, expectedAction: String, rows: Int = 1) {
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
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tools = listOf(
            R.string.demo_model_picker_title,
            R.string.home_scene_light,
            R.string.viewer_dock_animate,
            R.string.viewer_dock_recenter,
        )
        val accent = rule.onNodeWithContentDescription(context.getString(R.string.scan_result_view_ar))
            .assertIsDisplayed().fetchSemanticsNode()
        val compact = compactHomeDock(context.resources.configuration.screenWidthDp)
        val captions = tools.map { id ->
            val tool = context.getString(id)
            val button = rule.onNodeWithContentDescription(tool).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("AR must be at least as wide as $tool", accent.size.width >= button.size.width)
            val caption = if (id == R.string.viewer_dock_animate && compact) {
                context.getString(R.string.home_dock_anim)
            } else tool
            rule.onNodeWithText(caption, useUnmergedTree = true).assertTextFits().getUnclippedBoundsInRoot()
        }
        assertEquals(rows, captions.map { it.top }.distinct().size)
        val bounds = captions + rule.onNodeWithText(expectedAction, useUnmergedTree = true)
            .assertTextFits().getUnclippedBoundsInRoot()
        bounds.forEachIndexed { index, a ->
            for (b in bounds.drop(index + 1)) {
                assertTrue("Dock labels need 3 dp at $fontScale: $a and $b",
                    b.left - a.right >= 3.dp || a.left - b.right >= 3.dp ||
                        b.top - a.bottom >= 3.dp || a.top - b.bottom >= 3.dp)
            }
        }
    }

    @Test
    @Config(qualifiers = "fr-w393dp-h851dp-night-440dpi")
    fun railWaitsForTheStudioThemeEvenWhenAndroidIsAlreadyDark() {
        val catalogue = homeDemoCatalogue(listedDemos(ALL_DEMOS, xrDevice = false))
        var presentedDark by mutableStateOf(false)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                SceneViewDemoTheme(darkTheme = presentedDark) {
                    HomeDemoRail(catalogue, onDemoClick = {}, onSamples = {})
                }
            }
        }
        // Sample the empty left inset, away from previews, labels and the divider.
        fun railLuminance(): Float {
            val pixels = rule.onNodeWithTag("home-demo-rail").captureToImage().toPixelMap()
            return pixels[2, pixels.height / 2].luminance()
        }
        assertTrue(railLuminance() > 0.5f)
        rule.runOnIdle { presentedDark = true }
        assertTrue(railLuminance() < 0.5f)
    }

    /** The rail's rounded top is drawn over the scene, above the rail's own bounds. */
    @Test
    @Config(qualifiers = "en-w411dp-h891dp-notnight-440dpi")
    fun theRailLeavesTheWholeDockVisible() {
        val catalogue = homeDemoCatalogue(listedDemos(ALL_DEMOS, xrDevice = false))
        rule.setContent {
            SceneViewDemoTheme(dynamicColor = false) {
                Column {
                    Box(Modifier.weight(1f)) {
                        DemoScaffold(
                            title = "Home",
                            onBack = {},
                            hasScene = false,
                            dock = listOf(DockItem(Icons.Outlined.Category, "Models", {})),
                            dockAccent = DockItem(Icons.Filled.ViewInAr, "Surprise", {}, inlineLabel = true),
                        ) { Box(Modifier.fillMaxSize()) }
                    }
                    HomeDemoRail(catalogue, onDemoClick = {}, onSamples = {})
                }
            }
        }
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        val rail = rule.onNodeWithTag("home-demo-rail").getUnclippedBoundsInRoot()
        assertTrue("The rail covers the dock: $dock, $rail", dock.bottom + 8.dp <= rail.top - 24.dp)
    }

    @Test
    @Config(qualifiers = "en-w320dp-h640dp-notnight-xhdpi")
    fun theModelStandsAboveADockOfTwoRows() {
        var covered = 0.dp
        rule.setContent {
            SceneViewDemoTheme(dynamicColor = false) {
                DemoScaffold(
                    title = "Home",
                    onBack = {},
                    hasScene = false,
                    dock = listOf("Models", "Light", "Anim", "Reset").map { DockItem(Icons.Outlined.Category, it, {}) },
                    dockAccent = DockItem(Icons.Filled.ViewInAr, "Surprise", {}, inlineLabel = true),
                ) {
                    val band = viewerModelBand(home = true).bottom
                    SideEffect { covered = band }
                    Box(Modifier.fillMaxSize().testTag("scene"))
                }
            }
        }
        val dock = rule.onNodeWithTag(DemoScaffoldTestTags.DOCK).getUnclippedBoundsInRoot()
        val scene = rule.onNodeWithTag("scene").getUnclippedBoundsInRoot()
        assertTrue("The tools fit on one row: $dock", dock.bottom - dock.top > 90.dp)
        assertTrue("The dock covers the model: $dock, $covered of $scene", scene.bottom - covered <= dock.top)
    }

    @Test fun frenchRailLabelsFitInPortrait() = checkRail()

    @Test
    @Config(qualifiers = "en-w1280dp-h800dp-land-notnight-xhdpi")
    fun englishRailLabelsFitOnATabletInLandscape() = checkRail()

    @Test
    fun frenchRailGradientStartsAboveTwoLineTitle() {
        setRail { 1.3f }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("camera-path")
        val gradient = railGradient("camera-path")
        val title = railLabels("camera-path")[0].assertTextEquals("Trajectoires de caméra")
        assertEquals(2, title.textLayout().lineCount)
        assertTrue("The fade must start above the first line",
            gradient.getUnclippedBoundsInRoot().top < title.getUnclippedBoundsInRoot().top)
    }

    @Test
    fun frenchRailShowsWholeTitlesWithoutSubtitlesAtMaximumText() = checkLargeFrenchRail()

    @Test
    @Config(qualifiers = "fr-w320dp-h640dp-notnight-440dpi")
    fun smallFrenchRailAtMaximumTextInLightTheme() = checkLargeFrenchRail()

    @Test
    @Config(qualifiers = "fr-w320dp-h640dp-night-440dpi")
    fun smallFrenchRailAtMaximumTextInDarkTheme() = checkLargeFrenchRail()

    private fun checkLargeFrenchRail() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val catalogue = homeDemoCatalogue(listedDemos(ALL_DEMOS, xrDevice = false))
        // Contrast needs the final pictures. A cache entry can appear before the card
        // receives it, and PixelCopy redraws the whole row, including its neighbours.
        runBlocking {
            for (demo in catalogue.demos) {
                DemoPreviews.bitmap(resources, checkNotNull(DemoPreviews.resourceFor(demo.id, dark)))
            }
        }
        setRail(catalogue) { 2f }
        val explore = resources.getQuantityString(R.plurals.home_rail_explore, catalogue.totalCount, catalogue.totalCount)
        val exploreLayout = rule.onNodeWithText(explore, useUnmergedTree = true).textLayout()
        assertEquals(1, exploreLayout.lineCount)
        assertTrue("$explore must fit vertically", exploreLayout.getLineBottom(0) <= exploreLayout.size.height)
        for (demo in catalogue.demos) {
            rule.onNode(hasScrollToIndexAction()).performScrollToKey(demo.id)
            val card = rule.onNodeWithTag("home-rail-${demo.id}", useUnmergedTree = true)
            assertEquals(with(rule.density) { 84.dp.roundToPx() }, card.fetchSemanticsNode().size.height)
            val title = railLabels(demo.id).assertCountEquals(1)[0]
                .assertTextEquals(resources.getString(demo.titleRes)).assertTextFits(maxLines = 2)
            if (demo.id == "product-page" || demo.id == "rolling-balls") {
                // Sample the background at the top of the first line, above the glyphs.
                val pixels = card.captureToImage().toPixelMap()
                val y = (title.fetchSemanticsNode().boundsInRoot.top -
                    card.fetchSemanticsNode().boundsInRoot.top).roundToInt()
                val inset = with(rule.density) { 16.dp.roundToPx() }
                val brightest = (inset until pixels.width - inset).maxOf { pixels[it, y].luminance() }
                assertTrue("White title over ${demo.id}", 1.05f / (brightest + 0.05f) >= 4.5f)
            }
        }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("more")
        val more = rule.onNodeWithTag("home-rail-more", useUnmergedTree = true)
            .onChildren().filter(hasLayout).assertCountEquals(1)[0].assertTextFits(maxLines = 2).textLayout()
        assertEquals(2, more.layoutInput.maxLines)
        assertEquals(TextOverflow.Ellipsis, more.layoutInput.overflow)
    }

    private val hasLayout = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

    private fun railGradient(id: String) =
        rule.onNodeWithTag("home-rail-$id-gradient", useUnmergedTree = true)

    private fun railLabels(id: String) = rule.onAllNodes(
        hasLayout and hasAnyAncestor(hasTestTag("home-rail-$id-gradient")),
        useUnmergedTree = true,
    )

    private fun setRail(
        catalogue: HomeDemoCatalogue = homeDemoCatalogue(listedDemos(ALL_DEMOS, xrDevice = false)),
        scale: () -> Float,
    ): HomeDemoCatalogue {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale())) {
                SceneViewDemoTheme(dynamicColor = false) {
                    HomeDemoRail(catalogue, onDemoClick = {}, onSamples = {})
                }
            }
        }
        return catalogue
    }

    private fun checkRail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var fontScale by mutableFloatStateOf(1f)
        val catalogue = setRail { fontScale }
        val rail = rule.onNodeWithTag("home-demo-rail").fetchSemanticsNode()
        assertEquals(with(rule.density) { 114.dp.roundToPx() }, rail.size.height)
        for (scale in listOf(1f, 1.3f)) {
            rule.runOnIdle { fontScale = scale }
            rule.onNode(hasScrollToIndexAction()).performScrollToKey(catalogue.demos.first().id)
            val third = rule.onNodeWithTag("home-rail-${catalogue.demos[2].id}", useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("At least 24 dp of the third card must be visible at $scale: $third",
                third.width >= with(rule.density) { 24.dp.toPx() })
            val widths = catalogue.demos.map { demo ->
                rule.onNode(hasScrollToIndexAction()).performScrollToKey(demo.id)
                val card = rule.onNodeWithTag("home-rail-${demo.id}", useUnmergedTree = true)
                val labels = railLabels(demo.id).assertCountEquals(2)
                labels[0].assertTextEquals(context.getString(demo.titleRes)).assertTextFits(maxLines = 2)
                labels[1].assertTextFits()
                card.fetchSemanticsNode().size.width
            }
            rule.onNode(hasScrollToIndexAction()).performScrollToKey("more")
            val more = rule.onNodeWithTag("home-rail-more", useUnmergedTree = true)
            more.onChildren().filter(hasLayout).assertCountEquals(1)[0].assertTextFits()
            val moreWidth = more.fetchSemanticsNode().size.width
            assertTrue("All rail cards must have the same width at $scale", widths.all { it == moreWidth })
        }
    }

    private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun SemanticsNodeInteraction.assertTextFits(maxLines: Int = Int.MAX_VALUE) = apply {
        val layout = textLayout()
        assertTrue(layout.lineCount in 1..maxLines)
        val text = layout.layoutInput.text.text
        // The semantics paragraph can span the whole slot even for a shorter text node.
        repeat(layout.lineCount) { line ->
            assertFalse("$text is ellipsized", layout.isLineEllipsized(line))
            assertTrue("$text overflows horizontally",
                layout.getLineLeft(line) >= 0f && layout.getLineRight(line) <= layout.size.width)
        }
        assertFalse("$text overflows vertically", layout.didOverflowHeight)
    }
}
