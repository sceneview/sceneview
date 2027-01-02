package io.github.sceneview.demo.ui.explore

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.sceneview.demo.sources.GalleryAttribution
import io.github.sceneview.demo.sources.GalleryModel
import io.github.sceneview.demo.sources.ModelSourceId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The viewer credits the author of the model it shows, with the licence and the catalogue. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class ModelCaptionTest {

    @get:Rule
    val rule = createComposeRule()

    private fun show(source: ModelSourceId, attribution: GalleryAttribution) = rule.setContent {
        SceneViewDemoTheme {
            ModelCaption(GalleryModel(sourceId = source, id = "chair", name = "Chair", attribution = attribution))
        }
    }

    @Test
    fun `the author, the licence and the catalogue are named under the model`() {
        show(ModelSourceId.ICOSA, GalleryAttribution(authorName = "Ada", license = "CC BY 3.0"))
        rule.onNodeWithText("Chair").assertIsDisplayed()
        rule.onNodeWithText("by Ada · CC BY 3.0 · via Icosa Gallery").assertIsDisplayed()
        rule.onNodeWithText("Drag to orbit · Pinch to zoom").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fr-rFR")
    fun `the credit is written in French too`() {
        show(ModelSourceId.SKETCHFAB, GalleryAttribution(authorName = "Ada", license = "CC Attribution"))
        rule.onNodeWithText("par Ada · CC Attribution · via Sketchfab").assertIsDisplayed()
    }

    @Test
    fun `a model without author or licence still names its catalogue`() {
        show(ModelSourceId.POLY_HAVEN, GalleryAttribution(authorName = " ", license = null))
        rule.onNodeWithText("via Poly Haven").assertIsDisplayed()
    }
}
