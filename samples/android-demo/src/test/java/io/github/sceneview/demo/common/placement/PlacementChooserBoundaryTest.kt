package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.R
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.theme.DesignTokens
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlacementChooserBoundaryTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun inScenePickerAnnouncesTheSelectedModel() {
        val chair = PlacementModel(id = "chair", displayName = "Chair", assetLocation = "chair.glb")
        var selected by mutableStateOf(false)
        composeRule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                PlacementModelCard(chair, selected) { selected = true }
            }
        }
        composeRule.onNodeWithText("Chair").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("Chair").assertIsSelected()
    }

    @Test
    fun codeSheetFollowsTheSelectedSurface() {
        renderChooser()
        composeRule.onNodeWithText("Wall").performClick()
        composeRule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).performClick()
        composeRule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET)
            .assertTextContains("PlacementSurface.WALL", substring = true)
        composeRule.onNodeWithTag(DemoScaffoldTestTags.CODE_CLOSE).performClick()
        composeRule.onNodeWithText("Floor").performClick()
        composeRule.onNodeWithTag(DemoScaffoldTestTags.CODE_BUTTON).performClick()
        composeRule.onNodeWithTag(DemoScaffoldTestTags.CODE_SNIPPET)
            .assertTextContains("fun ARPlacement(", substring = true)
    }

    @Test
    @Config(qualifiers = "en-rUS-w952dp-h426dp-land-xhdpi")
    fun showroomKeepsTheHeightBesideThePickerAndItsAction() {
        renderChooser()
        val window = composeRule.onRoot().getUnclippedBoundsInRoot()
        val stage = composeRule.onNodeWithTag(PlacementChooserTestTags.STAGE)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val picker = composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE)
            .performScrollTo().assertIsDisplayed().getUnclippedBoundsInRoot()
        val action = composeRule.onNodeWithTag(PlacementChooserTestTags.CTA_BAR_EDGE)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(stage.height >= window.height / 2)
        assertTrue(stage.right <= picker.left && picker.left >= window.width / 2)
        assertEquals(picker.left, action.left)
        assertTrue(picker.bottom <= action.top)
    }

    @Test
    fun barsDrawFullWidthBoundaries() {
        renderChooser(darkTheme = true)

        val window = composeRule.onRoot().getUnclippedBoundsInRoot()
        for (tag in listOf(PlacementChooserTestTags.TOP_BAR_EDGE, PlacementChooserTestTags.CTA_BAR_EDGE)) {
            val edge = composeRule.onNodeWithTag(tag)
                .assertIsDisplayed()
                .assertHeightIsEqualTo(SceneViewTokens.Layout.hairlineWidth)
                .getUnclippedBoundsInRoot()
            assertEquals(window.left, edge.left)
            assertEquals(window.right, edge.right)
        }
    }

    @Test
    fun floorAndWallControlSitsBetweenModelTitleAndCarousel() {
        renderChooser()
        val title = composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val controls = composeRule.onNodeWithTag(PlacementChooserTestTags.SURFACE_MODES)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val catalogue = composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE)
            .assertIsDisplayed().getUnclippedBoundsInRoot()
        val ctaEdge = composeRule.onNodeWithTag(PlacementChooserTestTags.CTA_BAR_EDGE)
            .getUnclippedBoundsInRoot()

        assertTrue(title.bottom <= controls.top)
        assertTrue(controls.bottom <= catalogue.top)
        val gap = ctaEdge.top - catalogue.bottom
        assertTrue(gap in (SceneViewTokens.Space.md - 1.dp)..(SceneViewTokens.Space.md + 1.dp))
        composeRule.onNodeWithText("Floor").assertIsSelected().assertContentDescriptionEquals("Place on the floor")
        composeRule.onNodeWithText("Wall").assertContentDescriptionEquals("Place on a wall")
            .performClick().assertIsSelected()
        composeRule.onNodeWithText("Lantern").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithText("Place Lantern in AR").assertIsDisplayed()
            .assertContentDescriptionEquals("Place Lantern in augmented reality")
        composeRule.onNodeWithText("Floor").performClick()
        composeRule.onNodeWithText("Air Jordan 1").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithText("Place Air Jordan 1 in AR").assertIsDisplayed()
    }

    @Test
    fun tappingTheDefaultTileMakesItAnExplicitChoice() {
        renderChooser()
        composeRule.onNodeWithText("Air Jordan 1").assertIsSelected().performClick()
        composeRule.onNodeWithText("Wall").performClick()
        composeRule.onNodeWithText("Air Jordan 1").assertIsSelected()
        composeRule.onNodeWithText("Place Air Jordan 1 in AR").assertIsDisplayed()
    }

    @Test
    fun longNamesUseTwoCentredLinesAndShortTilesReserveTheSameHeight() {
        renderChooser()
        val shortTile = composeRule.onNodeWithText("Mavic 3").getUnclippedBoundsInRoot()
        for (name in listOf("Chronograph Watch", "Iridescent Dish")) {
            val model = BUNDLED_PLACEMENT_MODELS.single { it.displayName == name }
            composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE).performScrollToKey(model.id)
            val tile = composeRule.onNodeWithText(name).assertIsDisplayed().assertContentDescriptionEquals(name)
            assertEquals(shortTile.height, tile.getUnclippedBoundsInRoot().height)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(name, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(TextAlign.Center, layout.layoutInput.style.textAlign)
            // Two lines at most: whether a name wraps depends on the test screen's width.
            assertTrue(layout.lineCount in 1..2)
            assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
        }
    }

    @Test
    fun modelNamesKeepWholeWordsAt130PercentText() = assertModelNamesReadable(fontScale = 1.3f)

    @Test
    fun modelNamesKeepWholeWordsAt200PercentText() = assertModelNamesReadable(fontScale = 2f)

    /**
     * #5802: at 130 % text the 112 dp tiles hyphenated and truncated "Chronograph Watch" to
     * "Chrono- / graph Wat…" and left the "1" of "Air Jordan 1" alone on a second line.
     */
    private fun assertModelNamesReadable(fontScale: Float) {
        renderChooser(fontScale = fontScale)
        for (name in listOf("Air Jordan 1", "Chronograph Watch")) {
            val model = BUNDLED_PLACEMENT_MODELS.single { it.displayName == name }
            composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE).performScrollToKey(model.id)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(name, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            val lines = (0 until layout.lineCount).map { name.substring(layout.getLineStart(it), layout.getLineEnd(it)) }
            val where = "\"$name\" at ${fontScale}x laid out as $lines"
            assertTrue(where, layout.lineCount in 1..2)
            assertFalse(where, layout.isLineEllipsized(layout.lineCount - 1))
            // A line may only end on a space: no hyphenated or cut word.
            for (line in 0 until layout.lineCount - 1) {
                assertTrue(where, name[layout.getLineEnd(line) - 1].isWhitespace())
            }
            if (name == "Air Jordan 1") assertEquals(where, 1, layout.lineCount)
        }
    }

    @Test
    @Config(qualifiers = "fr-rFR-w360dp-h640dp-xhdpi")
    fun compactFrenchChooserKeepsLargeTextAndTouchTargetsAboveTheNavigationBar() {
        val plant = BUNDLED_PLACEMENT_MODELS.single { it.displayName == "Diffuse Transmission Plant" }
        renderChooser(initialId = plant.id, darkTheme = true, fontScale = 1.3f)

        val label = "Placer Diffuse Transmission Plant en AR"
        for (text in listOf("Sol", "Mur", plant.displayName, label)) {
            composeRule.onNodeWithText(text).assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        composeRule.onNodeWithText("Mur").assertContentDescriptionEquals("Placer sur un mur")
        val cta = composeRule.onNodeWithText(label)
            .assertContentDescriptionEquals("Placer Diffuse Transmission Plant en réalité augmentée")
            .getUnclippedBoundsInRoot()
        val edge = composeRule.onNodeWithTag(PlacementChooserTestTags.CTA_BAR_EDGE).getUnclippedBoundsInRoot()
        val catalogue = composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE).getUnclippedBoundsInRoot()
        assertTrue(catalogue.bottom <= edge.top)
        assertTrue(edge.bottom <= cta.top)
        assertTrue(cta.bottom <= composeRule.onRoot().getUnclippedBoundsInRoot().bottom)
    }

    @Test
    fun everyBundledAndStreamedModelIsReachableInTheCarousel() {
        val models = BUNDLED_PLACEMENT_MODELS + streamedModel
        renderChooser(models = models)
        val carousel = composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE)
        models.forEach { model ->
            carousel.performScrollToKey(model.id)
            composeRule.onNodeWithText(model.displayName).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h800dp-xhdpi")
    fun carouselShowsThreeWholeTilesAndAPeekOnANarrowPhone() {
        renderChooser()
        val carousel = composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE)
            .getUnclippedBoundsInRoot()
        val (third, fourth) = BUNDLED_PLACEMENT_MODELS.subList(2, 4).map { model ->
            composeRule.onNodeWithText(model.displayName).getUnclippedBoundsInRoot()
        }

        assertTrue(third.right <= carousel.right)
        assertTrue(fourth.left < carousel.right)
        assertTrue(fourth.right > carousel.right)
    }

    @Test
    @Config(qualifiers = "en-rGB-w411dp-h891dp-xhdpi")
    fun britishModelTitlesUseCentimetres() {
        renderChooser()
        composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE).assertTextEquals("Air Jordan 1 · 30 cm")
        composeRule.onNodeWithText("Mavic 3").performClick()
        composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE).assertTextEquals("Mavic 3 · 35 cm")
    }

    @Test
    fun selectingATileUpdatesTitleAndPlaceButton() {
        renderChooser()
        composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE).assertTextEquals("Air Jordan 1 · 1 ft")
        val next = BUNDLED_PLACEMENT_MODELS.first { it.displayName == "Mavic 3" }

        composeRule.onNodeWithText("Mavic 3").assertIsNotSelected().performClick()
        composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE).assertTextEquals("Mavic 3 · 1 ft 2 in")
        composeRule.onNodeWithText("Place Mavic 3 in AR").assertIsDisplayed()
        composeRule.onNodeWithText("Air Jordan 1").assertIsNotSelected()
        composeRule.onNodeWithText("Wall").performClick()
        composeRule.onNodeWithText("Mavic 3").assertIsSelected()
        composeRule.onNodeWithText("Place Mavic 3 in AR").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(next.id, picker.selectedId) }
    }

    @Test
    fun armedTileIsVisibleOnEntryAndExposesItsSelection() {
        renderChooser(models = BUNDLED_PLACEMENT_MODELS + streamedModel, initialId = streamedModel.id)

        composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE).assertTextEquals(streamedModel.displayName)
        composeRule.onNodeWithContentDescription(streamedModel.displayName)
            .assertIsDisplayed()
            .assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
    }

    @Test
    fun selectedTileAndPlacementRingUseTheThemeAccent() {
        renderChooser(darkTheme = true)

        val tile = composeRule.onNodeWithText("Air Jordan 1").assertIsSelected()
            .captureToImage().asAndroidBitmap()
        assertEquals(DesignTokens.Dark.accent.toArgb(), tile.getPixel(1, tile.height / 2))

        // Robolectric skips the live Filament surface. Check the ring's material binding here.
        val floor = File("src/main/java/io/github/sceneview/demo/common/placement/PlacementShowroom.kt")
            .readText().substringAfter("private fun SceneScope.ShowroomFloor")
            .substringBefore("private fun showroomCameraDistance")
        assertTrue(floor.contains("val accent = MaterialTheme.demoAccent"))
        assertTrue(floor.contains("materialLoader.createUnlitColorInstance(accent)"))
        assertTrue(floor.contains("materialInstance = ring"))
    }

    private lateinit var picker: PlacementPickerState

    private fun renderChooser(
        models: List<PlacementModel> = BUNDLED_PLACEMENT_MODELS,
        initialId: String? = null,
        darkTheme: Boolean = false,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalInspectionMode provides true,
                LocalSampleId provides "ar-placement",
                LocalDensity provides Density(LocalDensity.current.density, fontScale),
            ) {
                SceneViewDemoTheme(darkTheme = darkTheme) {
                    var wallMode by remember { mutableStateOf(false) }
                    val state = rememberPlacementPickerState(initialSelectedId = initialId)
                    SideEffect { picker = state }
                    PlacementChooserScreen(
                        models = models,
                        picker = state,
                        flow = rememberPlacementFlowState(),
                        arSupported = true,
                        onBack = {},
                        title = stringResource(R.string.demo_ar_placement_title),
                        teaches = "Anchors, hit tests and one placed model.",
                        wallMode = wallMode,
                        onWallModeChange = { wallMode = it },
                    )
                }
            }
        }
    }

    private val streamedModel = PlacementModel(
        id = "streamed:planter",
        displayName = "Planter",
        assetLocation = "file:///test/planter.glb",
        source = PlacementModelSource.Streamed,
    )
}
