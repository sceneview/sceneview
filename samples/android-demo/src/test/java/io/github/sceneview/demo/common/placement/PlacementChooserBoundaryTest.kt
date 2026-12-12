package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.theme.DesignTokens
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import org.junit.Assert.assertEquals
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
        composeRule.onNodeWithText("Floor").assertIsSelected()
        composeRule.onNodeWithText("Wall").performClick().assertIsSelected()
        composeRule.onNodeWithTag(PlacementChooserTestTags.CATALOGUE).assertIsDisplayed()
        composeRule.onNodeWithText("Place Air Jordan 1 in AR").assertIsDisplayed()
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
    fun selectingATileUpdatesTitleAndPlaceButton() {
        renderChooser()
        val next = BUNDLED_PLACEMENT_MODELS.first { it.displayName == "Mavic 3" }

        composeRule.onNodeWithText("Mavic 3").assertIsNotSelected().performClick()
        composeRule.onNodeWithTag(PlacementChooserTestTags.MODEL_TITLE).assertTextEquals("Mavic 3 · 35 cm")
        composeRule.onNodeWithText("Place Mavic 3 in AR").assertIsDisplayed()
        composeRule.onNodeWithText("Air Jordan 1").assertIsNotSelected()
        composeRule.runOnIdle { assertEquals(next.id, picker.selectedId) }
    }

    @Test
    fun armedTileIsVisibleOnEntryAndExposesItsSelection() {
        renderChooser(models = BUNDLED_PLACEMENT_MODELS + streamedModel, initialId = streamedModel.id)

        composeRule.onNodeWithText(streamedModel.displayName)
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
        initialId: String = models.first().id,
        darkTheme: Boolean = false,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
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
                        title = "Place a model",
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
