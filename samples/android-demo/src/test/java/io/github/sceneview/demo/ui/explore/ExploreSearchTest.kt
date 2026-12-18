package io.github.sceneview.demo.ui.explore

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.R
import io.github.sceneview.demo.sources.FeedKind
import io.github.sceneview.demo.sources.GalleryModel
import io.github.sceneview.demo.sources.ModelSource
import io.github.sceneview.demo.sources.ModelSourceId
import io.github.sceneview.demo.sources.ModelSourceRegistry
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp")
class ExploreSearchTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `deleting back to one letter drops the previous results and allows the same search again`() {
        val source = SearchSource()
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Supply the real gallery with one offline catalogue for its initial composition.
        val previous = ModelSourceRegistry.peek()
        try {
            ReflectionHelpers.setStaticField(ModelSourceRegistry::class.java, "cached", listOf(source))
            rule.setContent {
                SceneViewDemoTheme {
                    ExploreTabScreen(curatedSamples = emptyList(), onSampleClick = {})
                }
            }
        } finally {
            ReflectionHelpers.setStaticField(ModelSourceRegistry::class.java, "cached", previous)
        }

        rule.onNodeWithText(context.getString(R.string.explore_search_placeholder, source.id.displayName))
            .performClick()
        val field = rule.onNode(hasSetTextAction())
        val card = rule.onNodeWithText("City car")
        val heading = rule.onNodeWithText(context.getString(R.string.explore_search_results))
        field.performTextReplacement("car")
        rule.mainClock.advanceTimeBy(400) // Past the 350 ms live-search delay.
        card.assertIsDisplayed()

        field.performTextReplacement("c")
        card.assertDoesNotExist()
        heading.assertDoesNotExist()
        rule.mainClock.advanceTimeBy(400)
        assertEquals(listOf("car"), source.queries)

        field.performTextReplacement("car")
        rule.mainClock.advanceTimeBy(400)
        card.assertIsDisplayed()
        assertEquals(listOf("car", "car"), source.queries)
        rule.onNodeWithContentDescription(context.getString(R.string.explore_clear_search)).performClick()
        card.assertDoesNotExist()
        heading.assertDoesNotExist()
    }

    private class SearchSource : ModelSource {
        val queries = mutableListOf<String>()
        override val id = ModelSourceId.ICOSA
        override val isAvailable = true
        override val feedKinds = emptyList<FeedKind>()

        override suspend fun search(query: String, limit: Int): List<GalleryModel> {
            queries += query
            return listOf(GalleryModel(id, "car", "City car"))
        }

        override suspend fun feed(kind: FeedKind, animatedOnly: Boolean, limit: Int) = emptyList<GalleryModel>()
        override suspend fun download(model: GalleryModel, onProgress: ((Long, Long) -> Unit)?): File =
            error("Unexpected download")
        override fun invalidateDownload(model: GalleryModel) = Unit
    }
}
