package io.github.sceneview.demo.ui.explore

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.R
import io.github.sceneview.demo.sources.FeedKind
import io.github.sceneview.demo.sources.GalleryModel
import io.github.sceneview.demo.sources.IcosaGalleryService
import io.github.sceneview.demo.sources.ModelSource
import io.github.sceneview.demo.sources.ModelSourceId
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import java.io.File
import java.io.InvalidObjectException
import java.util.concurrent.atomic.AtomicInteger
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A downloaded file the model loader refuses ends on the error card instead of the viewer's
 * spinner. Retry keeps the cached model after a memory failure and replaces unreadable files.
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
    fun `Retry after a transport failure reuses the completed Icosa buffer`() {
        assertBundleRetry(firstRoot = MockResponse.Builder().code(503).build(), expectedBufferRequests = 1)
    }

    @Test
    fun `Retry after the viewer rejects the root downloads the entire Icosa bundle again`() {
        assertBundleRetry(firstRoot = MockResponse.Builder().body("corrupt").build(), expectedBufferRequests = 2)
    }

    private fun assertBundleRetry(firstRoot: MockResponse, expectedBufferRequests: Int) {
        MockWebServer().use { server ->
            server.start()
            val rootRequests = AtomicInteger()
            val bufferRequests = AtomicInteger()
            val model = GalleryModel(sourceId = ModelSourceId.ICOSA, id = cache.root.name, name = "Bundle")
            val detail = """
                {"formats":[{"formatType":"GLTF2","root":{"url":"${server.url("/model.gltf")}"},
                 "resources":[{"relativePath":"mesh.bin","url":"${server.url("/mesh.bin")}"}]}]}
            """.trimIndent()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                    "/v1/assets/${model.id}" -> MockResponse.Builder().body(detail).build()
                    "/mesh.bin" -> MockResponse.Builder().body("mesh-${bufferRequests.incrementAndGet()}").build()
                    "/model.gltf" -> if (rootRequests.incrementAndGet() == 1) {
                        firstRoot
                    } else {
                        MockResponse.Builder().body(VALID).build()
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
            val source = IcosaGalleryService(
                ApplicationProvider.getApplicationContext<Context>(), baseUrl = server.url("/v1/").toString(),
            )
            rule.setContent {
                SceneViewDemoTheme {
                    GalleryModelViewerStages(model, source, onDismiss = {}) { file, _, _, _, onLoadFailed ->
                        if (remember(file) { file.readText() == VALID }) {
                            Text(remember(file) { File(file.parentFile, "mesh.bin").readText() })
                        } else {
                            LaunchedEffect(file) { onLoadFailed(InvalidObjectException("invalid glTF")) }
                        }
                    }
                }
            }
            rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1, bufferRequests.get())
            rule.onNodeWithText("Retry").performClick()
            rule.waitUntil(TIMEOUT_MS) {
                rule.onAllNodesWithText("mesh-$expectedBufferRequests").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(2, rootRequests.get())
            assertEquals(expectedBufferRequests, bufferRequests.get())
        }
    }

    @Test
    fun `an unreadable download ends on Retry, and the retry downloads and renders a valid model`() {
        val source = CachingSource(cache.newFile("model.glb").apply { writeText("corrupt") })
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
        assertEquals(0, source.downloads.get())
        assertEquals("the error card keeps the original bytes", "corrupt", source.file.readText())

        rule.onNodeWithText("Retry").performClick()

        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithTag(SCENE).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Retry").assertDoesNotExist()
        rule.onNodeWithTag(SPINNER).assertDoesNotExist()
        assertEquals(1, source.downloads.get())
        assertTrue("the neighbouring model stays cached", neighbour.exists())
    }

    @Test
    fun `reopening a rejected model downloads its replacement without pressing Retry`() {
        val source = CachingSource(cache.newFile("corrupt.glb").apply { writeText("corrupt") })
        val open = mutableStateOf(true)
        rule.setContent {
            SceneViewDemoTheme {
                if (open.value) {
                    GalleryModelViewerStages(MODEL, source, onDismiss = { open.value = false }) { file, _, _, _, failed ->
                        if (remember(file) { file.readText() == VALID }) {
                            Text("scene", Modifier.testTag(SCENE))
                        } else {
                            LaunchedEffect(file) { failed(InvalidObjectException("invalid glTF")) }
                        }
                    }
                }
            }
        }
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        val close = ApplicationProvider.getApplicationContext<Context>().getString(R.string.feedback_cd_close)
        rule.onNodeWithContentDescription(close).performClick()
        rule.onNodeWithText("Retry").assertDoesNotExist()
        rule.runOnIdle { open.value = true }
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithTag(SCENE).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, source.requests.get())
        assertEquals(1, source.downloads.get())
    }

    @Test
    fun `Retry reopens the cached model offline after an out of memory error`() {
        assertMemoryRetry(OutOfMemoryError("external buffer"))
    }

    @Test
    fun `Retry reopens the cached model when a nested cause is an out of memory error`() {
        assertMemoryRetry(IllegalArgumentException("decode", IllegalStateException(OutOfMemoryError())))
    }

    @Test
    fun `Retry downloads again if the cache was cleared after a memory error`() {
        assertMemoryRetry(OutOfMemoryError(), removeFile = true)
    }

    private fun assertMemoryRetry(failure: Throwable, removeFile: Boolean = false) {
        val source = CachingSource(cache.newFile("cached.glb").apply { writeText("original bytes") })
        val loads = AtomicInteger()
        rule.setContent {
            SceneViewDemoTheme {
                GalleryModelViewerStages(MODEL, source, onDismiss = {}) { file, _, _, _, onLoadFailed ->
                    if (remember(file) { loads.incrementAndGet() } == 1) {
                        LaunchedEffect(file) { onLoadFailed(failure) }
                    } else {
                        Text(remember(file) { file.readText() }, Modifier.testTag(SCENE))
                    }
                }
            }
        }

        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("Retry").fetchSemanticsNodes().isNotEmpty() }
        if (removeFile) assertTrue(source.file.delete()) else source.offline = true
        rule.onNodeWithText("Retry").performClick()
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithTag(SCENE).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(if (removeFile) VALID else "original bytes").assertIsDisplayed()
        assertEquals(if (removeFile) 2 else 1, source.requests.get())
        assertEquals(if (removeFile) 1 else 0, source.downloads.get())
    }

    @Test
    fun `Retry during the error fade opens the replacement at the same path in a fresh viewer`() {
        val source = CachingSource(File(cache.root, "large.glb"))
        val loads = AtomicInteger()
        lateinit var reportFailure: (Throwable) -> Unit
        rule.setContent {
            SceneViewDemoTheme {
                GalleryModelViewerStages(MODEL, source, onDismiss = {}) { file, _, _, _, onLoadFailed ->
                    val load = remember(file) { loads.incrementAndGet() }
                    Text("load $load")
                    SideEffect { reportFailure = onLoadFailed }
                }
            }
        }
        rule.waitUntil(TIMEOUT_MS) { rule.onAllNodesWithText("load 1").fetchSemanticsNodes().isNotEmpty() }

        rule.mainClock.autoAdvance = false
        fun advanceFramesUntil(condition: () -> Boolean) {
            rule.waitUntil(TIMEOUT_MS) {
                rule.mainClock.advanceTimeByFrame()
                condition()
            }
        }

        val fadeStart = rule.mainClock.currentTime
        rule.runOnIdle { reportFailure(IllegalArgumentException("texture exceeds GPU limit")) }
        val retry = rule.onNodeWithText("Retry")
        advanceFramesUntil { retry.isDisplayed() }
        rule.onNodeWithText("load 1").assertExists()
        retry.performClick()

        // Hold the fade clock once the download is on screen so CI disk latency can't finish the fade.
        val loadingText = ApplicationProvider.getApplicationContext<Context>()
            .getString(R.string.sketchfab_loading_model, MODEL.name)
        val downloading = rule.onNodeWithText(loadingText)
        advanceFramesUntil { source.requests.get() == 2 || downloading.isDisplayed() }
        rule.waitUntil(TIMEOUT_MS) { source.requests.get() == 2 }
        advanceFramesUntil { rule.onNodeWithText("load 2").isDisplayed() }
        assertTrue("the first error is still fading", rule.mainClock.currentTime - fadeStart < 300)
        assertEquals("retry fetched new bytes", 2, source.downloads.get())
    }

    @Test
    fun `a required extension is explained and Back to gallery dismisses without downloading again`() {
        val source = CachingSource(File(cache.root, "extension.glb"))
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
     * "downloads" a valid copy.
     */
    private class CachingSource(val file: File) : ModelSource {
        val downloads = AtomicInteger()
        val requests = AtomicInteger()
        @Volatile var offline = false

        override val id = ModelSourceId.SKETCHFAB
        override val isAvailable = true
        override val feedKinds = emptyList<FeedKind>()

        override suspend fun feed(kind: FeedKind, animatedOnly: Boolean, limit: Int) = emptyList<GalleryModel>()

        override suspend fun search(query: String, limit: Int) = emptyList<GalleryModel>()

        override fun invalidateDownload(model: GalleryModel) {
            file.delete()
        }

        override suspend fun download(model: GalleryModel, onProgress: ((Long, Long) -> Unit)?): File {
            check(!offline) { "Catalog unavailable" }
            if (!file.exists()) {
                file.writeText(VALID)
                downloads.incrementAndGet()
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
