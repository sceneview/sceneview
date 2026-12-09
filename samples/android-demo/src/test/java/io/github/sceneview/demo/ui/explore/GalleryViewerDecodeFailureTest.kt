package io.github.sceneview.demo.ui.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.sources.FeedKind
import io.github.sceneview.demo.sources.GalleryModel
import io.github.sceneview.demo.sources.ModelSource
import io.github.sceneview.demo.sources.ModelSourceId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A downloaded file the model loader refuses ends on the error card instead of the viewer's
 * spinner, and leaves the cache, so that Retry downloads the model again.
 *
 * The Filament scene needs a device, so a stand-in fills the viewer slot of
 * [GalleryModelViewerStages]: it "decodes" the file by reading its text and reports a failure
 * the way `RenderContent` reports `ModelLoadState.Failed`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GalleryViewerDecodeFailureTest {

    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val cache = TemporaryFolder()

    @Test
    fun `an unreadable download ends on Retry, and the retry downloads and renders a valid model`() {
        val source = CachingSource(File(cache.root, "model.glb"))
        rule.setContent {
            SceneViewDemoTheme {
                GalleryModelViewerStages(model = MODEL, source = source, onDismiss = {}) { file, _, _, _, onLoadFailed ->
                    val readable = remember(file) { file.readText() == VALID }
                    if (readable) {
                        Text("scene", Modifier.testTag(SCENE))
                    } else {
                        // What RenderContent shows for `Loading` and `Failed` alike.
                        Box(Modifier.testTag(SPINNER))
                        LaunchedEffect(file) { onLoadFailed(IllegalArgumentException("not a glTF")) }
                    }
                }
            }
        }

        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Couldn't open this model").assertIsDisplayed()
        rule.onNodeWithTag(SPINNER).assertDoesNotExist()
        assertEquals(1, source.downloads.get())
        assertFalse("the unreadable file left the cache", source.file.exists())

        rule.onNodeWithText("Retry").performClick()

        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithTag(SCENE).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Retry").assertDoesNotExist()
        rule.onNodeWithTag(SPINNER).assertDoesNotExist()
        assertEquals(2, source.downloads.get())
    }

    @Test
    fun `a glb is removed alone, a multi-file glTF with its directory`() {
        val glb = cache.newFile("a.glb")
        val neighbour = cache.newFile("b.glb")
        val bundle = cache.newFolder("bundle")
        val gltf = File(bundle, "model.gltf").apply { writeText("{") }
        File(bundle, "model.bin").writeText("buffer")

        invalidateCachedModel(glb)
        invalidateCachedModel(gltf)

        assertFalse(glb.exists())
        assertTrue("other models of the source stay cached", neighbour.exists())
        assertFalse("the bundle's resources go with its root", bundle.exists())
    }

    /**
     * Serves [file] from its cache when it exists, as every real source does, and otherwise
     * "downloads" it: unreadable the first time, valid afterwards.
     */
    private class CachingSource(val file: File) : ModelSource {
        val downloads = AtomicInteger()

        override val id = ModelSourceId.SKETCHFAB
        override val isAvailable = true
        override val feedKinds = emptyList<FeedKind>()

        override suspend fun feed(kind: FeedKind, animatedOnly: Boolean, limit: Int) = emptyList<GalleryModel>()

        override suspend fun search(query: String, limit: Int) = emptyList<GalleryModel>()

        override suspend fun download(model: GalleryModel, onProgress: ((Long, Long) -> Unit)?): File {
            if (!file.exists()) {
                file.writeText(if (downloads.incrementAndGet() == 1) "corrupt" else VALID)
            }
            return file
        }
    }

    private companion object {
        const val VALID = "valid"
        const val SCENE = "test-scene"
        const val SPINNER = "test-spinner"
        const val TIMEOUT_MS = 10_000L
        val MODEL = GalleryModel(sourceId = ModelSourceId.SKETCHFAB, id = "decode-failure", name = "Decode failure")
    }
}
