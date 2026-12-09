package io.github.sceneview.demo.ui.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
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
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import java.io.File
import java.io.InvalidObjectException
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
        val neighbour = cache.newFile("neighbour.glb")
        rule.setContent {
            SceneViewDemoTheme {
                GalleryModelViewerStages(model = MODEL, source = source, onDismiss = {}) { file, _, _, _, onLoadFailed ->
                    val readable = remember(file) { file.readText() == VALID }
                    if (readable) {
                        Text("scene", Modifier.testTag(SCENE))
                    } else {
                        // What RenderContent shows for `Loading` and `Failed` alike.
                        Box(Modifier.testTag(SPINNER))
                        LaunchedEffect(file) {
                            onLoadFailed(IllegalArgumentException("parse failed", InvalidObjectException("not a glTF")))
                        }
                    }
                }
            }
        }

        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Couldn't open this model").assertIsDisplayed()
        rule.onNodeWithTag(SPINNER).assertDoesNotExist()
        assertEquals(1, source.downloads.get())
        assertFalse("the unreadable file left the cache", source.file.exists())
        assertTrue("the neighbouring model stays cached", neighbour.exists())

        rule.onNodeWithText("Retry").performClick()

        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithTag(SCENE).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Retry").assertDoesNotExist()
        rule.onNodeWithTag(SPINNER).assertDoesNotExist()
        assertEquals(2, source.downloads.get())
    }

    @Test
    fun `Retry during the error fade loads the retained file in a fresh viewer`() {
        val source = CachingSource(File(cache.root, "large.glb"), firstPayload = VALID)
        val loads = AtomicInteger()
        val fail = mutableStateOf(false)
        rule.setContent {
            SceneViewDemoTheme {
                GalleryModelViewerStages(MODEL, source, onDismiss = {}) { file, _, _, _, onLoadFailed ->
                    val load = remember(file) { loads.incrementAndGet() }
                    Text("load $load")
                    LaunchedEffect(load, fail.value) {
                        if (load == 1 && fail.value) {
                            // A device-limit refusal from awaitModelInstance has no invalid-data cause.
                            onLoadFailed(IllegalArgumentException("texture exceeds GPU limit"))
                        }
                    }
                }
            }
        }
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("load 1").fetchSemanticsNodes().isNotEmpty() }

        rule.mainClock.autoAdvance = false
        val fadeStart = rule.mainClock.currentTime
        rule.runOnIdle { fail.value = true }
        rule.mainClock.advanceTimeBy(64)
        rule.onNodeWithText("load 1").assertExists()
        rule.onNodeWithText("Retry").performClick()
        rule.mainClock.advanceTimeBy(32)
        // Let the cache hit return on Dispatchers.IO without running out the 300 ms fade.
        rule.waitUntil(TIMEOUT_MS) { source.requests.get() == 2 }
        rule.waitUntil(TIMEOUT_MS) {
            rule.mainClock.advanceTimeByFrame()
            loads.get() == 2
        }
        assertTrue("the first error is still fading", rule.mainClock.currentTime - fadeStart < 300)

        rule.onNodeWithText("load 2").assertExists()
        assertTrue("a GPU limit keeps the file", source.file.exists())
        assertEquals("retry used the cached bytes", 1, source.downloads.get())
    }

    @Test
    fun `a required extension is explained and Back to gallery dismisses without downloading again`() {
        val source = CachingSource(File(cache.root, "extension.glb"), firstPayload = VALID)
        var dismissed = false
        rule.setContent {
            SceneViewDemoTheme {
                GalleryModelViewerStages(MODEL, source, onDismiss = { dismissed = true }) { file, _, _, _, onLoadFailed ->
                    LaunchedEffect(file) { onLoadFailed(UnsupportedGltfExtensionException(listOf("EXT_texture_avif"))) }
                }
            }
        }
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("Back to gallery").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("This model requires an unsupported glTF extension (EXT_texture_avif).").assertIsDisplayed()
        rule.onNodeWithText("Retry").assertDoesNotExist()
        rule.onNodeWithText("Back to gallery").performClick()

        assertTrue(dismissed)
        assertTrue(source.file.exists())
        assertEquals(1, source.requests.get())
    }

    /**
     * Serves [file] from its cache when it exists, as every real source does, and otherwise
     * "downloads" it with the requested payload. A fresh copy is valid.
     */
    private class CachingSource(val file: File, private val firstPayload: String = "corrupt") : ModelSource {
        val downloads = AtomicInteger()
        val requests = AtomicInteger()

        override val id = ModelSourceId.SKETCHFAB
        override val isAvailable = true
        override val feedKinds = emptyList<FeedKind>()

        override suspend fun feed(kind: FeedKind, animatedOnly: Boolean, limit: Int) = emptyList<GalleryModel>()

        override suspend fun search(query: String, limit: Int) = emptyList<GalleryModel>()

        override suspend fun download(model: GalleryModel, onProgress: ((Long, Long) -> Unit)?): File {
            if (!file.exists()) {
                file.writeText(if (downloads.incrementAndGet() == 1) firstPayload else VALID)
            }
            requests.incrementAndGet()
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
