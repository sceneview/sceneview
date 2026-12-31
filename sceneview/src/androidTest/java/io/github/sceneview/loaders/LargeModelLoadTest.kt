package io.github.sceneview.loaders

import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.loaders.ModelLoadProgress.Stage
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.render.RenderTestHarness
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import com.google.android.filament.Engine
import com.google.android.filament.gltfio.ResourceLoader
import java.io.File
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Loading the large, texture-heavy GLBs generation services hand back: a required extension gltfio
 * lacks is refused before any Filament call, and [ModelLoader.awaitModelInstance]
 * reports its progress on the main thread and returns once the textures are final.
 */
@RunWith(AndroidJUnit4::class)
class LargeModelLoadTest {

    companion object {
        private lateinit var harness: RenderTestHarness

        @JvmStatic
        @BeforeClass
        fun setupClass() {
            harness = RenderTestHarness(width = 64, height = 64)
        }

        @JvmStatic
        @AfterClass
        fun teardownClass() {
            harness.destroy()
        }
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    // This harness never renders a frame, so queued texture uploads retain their decoded pixels.
    // The bound only stops a stuck backend: the software GPU of a CI emulator runs these tests up
    // to eight times slower from one machine to the next, and 5 s was not enough (#5935's CI).
    @After
    fun flushUploads() {
        var flushed = false
        harness.runOnMain { flushed = harness.engine.flushAndWait(TimeUnit.SECONDS.toNanos(30)) }
        assertTrue("Texture upload flush timed out after 30 s", flushed)
    }

    private fun file(name: String, glb: ByteArray): String =
        Uri.fromFile(File(context.cacheDir, name).apply { writeBytes(glb) }).toString()

    @Test
    fun a_required_extension_gltfio_lacks_is_logged_by_the_existing_loads_and_refused_by_awaitModelInstance() {
        val glb = texturedGlb(textures = 1, size = 64, extensionsRequired = listOf("EXT_texture_avif"))
        val location = file("requires_avif.glb", glb)
        val modelLoader = ModelLoader(harness.engine, context)
        val logged = "requires EXT_texture_avif"
        try {
            // awaitModelInstance throws the typed error, before any Filament call…
            val awaitError = runCatching { runBlocking { modelLoader.awaitModelInstance(location) } }.exceptionOrNull()
            assertTrue("awaitModelInstance threw $awaitError", awaitError is UnsupportedGltfExtensionException)
            assertEquals(listOf("EXT_texture_avif"), (awaitError as UnsupportedGltfExtensionException).extensions)
            harness.runOnMain { assertFalse(modelLoader.isLoading) }
            assertEquals(0, modelLoader.registeredModels())

            // …while the existing loads log it and return the model, as they always did: each one,
            // checked on its own.
            loggedBy("createModelInstance", logged) {
                harness.runOnMain {
                    val buffer = ByteBuffer.allocateDirect(glb.size).order(ByteOrder.nativeOrder()).put(glb).apply { rewind() }
                    val instance = modelLoader.createModelInstance(buffer)
                    assertEquals(1, modelLoader.registeredModels())
                    modelLoader.destroyModel(instance.model)
                }
            }
            mapOf<String, () -> io.github.sceneview.model.Model?>(
                "loadModel" to { runBlocking { modelLoader.loadModel(location) } },
                "loadModelInstance" to { runBlocking { modelLoader.loadModelInstance(location)?.model } },
                "loadInstancedModel" to { runBlocking { modelLoader.loadInstancedModel(location, count = 2).firstOrNull()?.model } },
            ).forEach { (load, model) ->
                loggedBy(load, logged) {
                    val loaded = model()
                    assertNotNull("$load returned no model", loaded)
                    harness.runOnMain { modelLoader.destroyModel(loaded!!) }
                }
            }
            assertEquals(0, modelLoader.registeredModels())
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun awaitModelInstance_reports_progress_on_main_and_returns_with_its_textures_final() {
        val location = file("textured.glb", texturedGlb(textures = 4, size = 1024))
        val modelLoader = ModelLoader(harness.engine, context)
        val reports = CopyOnWriteArrayList<ModelLoadProgress>()
        var offMain = 0
        try {
            val instance = runBlocking {
                modelLoader.awaitModelInstance(location) {
                    if (Looper.myLooper() != Looper.getMainLooper()) offMain++
                    reports += it
                }
            }
            assertNotNull(instance)
            harness.runOnMain {
                assertFalse("textures still loading", modelLoader.isLoading)
                assertEquals(1f, modelLoader.progress, 0.0001f)
            }
            assertEquals("progress reported off the main thread", 0, offMain)
            assertEquals(ModelLoadProgress(Stage.Textures, 1f), reports.lastOrNull())
            val fractions = reports.map { it.fraction }
            assertEquals("progress went back: $reports", fractions.sorted(), fractions)
            val stages = reports.map { it.stage.ordinal }
            assertEquals("stages out of order: $reports", stages.sorted(), stages)
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun cancelling_awaitModelInstance_at_any_step_leaves_no_model_in_the_loader() {
        val location = file("cancelled.glb", texturedGlb(textures = 4, size = 1024))
        val modelLoader = ModelLoader(harness.engine, context)
        try {
            val steps = CopyOnWriteArrayList<ModelLoadProgress>()
            val startedAt = SystemClock.elapsedRealtime()
            val first = runBlocking { modelLoader.awaitModelInstance(location) { steps += it } }
            val loadMs = SystemClock.elapsedRealtime() - startedAt
            harness.runOnMain { modelLoader.destroyModel(first.model) }
            assertEquals(0, modelLoader.registeredModels())
            assertTrue("no texture step to cancel at: $steps", steps.any { it.stage == Stage.Textures })

            // Cancelled from the progress callback, at each step (the Textures ones included)…
            steps.indices.forEach { step ->
                var seen = 0
                assertNothingLeaks(modelLoader, "cancelled at step $step of $steps") { scope ->
                    modelLoader.awaitModelInstance(location) { if (seen++ == step) scope.cancel() }
                }
            }
            // …and from another thread, anywhere in the load, between the steps too.
            (0..10).forEach { tenth ->
                assertNothingLeaks(modelLoader, "cancelled after ${tenth * loadMs / 10} ms", cancelAfterMs = tenth * loadMs / 10) {
                    modelLoader.awaitModelInstance(location)
                }
            }
            // Force cancellation after handoff but before async can publish its result (#5832).
            assertNothingLeaks(modelLoader, "cancelled after return") { scope ->
                modelLoader.awaitModelInstance(location).also { scope.cancel() }
            }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    /**
     * Two calls on one loader both return their own model with its textures final, each reporting
     * its own progress as [ModelLoader.awaitModelInstance] documents it, and leave the loader idle.
     * The second one is started once the first one decodes. The per-model rule this relies on is
     * gltfio's: `asyncBeginLoad` drains the previous load's decoders (on the main thread, until
     * they are done).
     *
     * Whether the second load actually begins before the first one's textures are final is not
     * the loader's to guarantee: it has to read its file and hop to the main thread first, and on
     * a fast runner the first load's textures are final by then (#4874). Both orders must give the
     * same outcome, which is what this asserts; which order this run took is logged.
     */
    @Test
    fun concurrent_awaitModelInstance_calls_both_return_with_their_own_textures_final() {
        // Keep the first decode long enough to trigger the second. Only the first needs 2K images.
        val first = file("concurrent_first.glb", texturedGlb(textures = 8, size = 2048))
        val second = file("concurrent_second.glb", texturedGlb(textures = 8, size = 1024))
        val modelLoader = ModelLoader(harness.engine, context)
        val firstReports = CopyOnWriteArrayList<ModelLoadProgress>()
        val secondReports = CopyOnWriteArrayList<ModelLoadProgress>()
        val firstDecoding = CompletableDeferred<Unit>()
        var firstWhenSecondCreated: ModelLoadProgress? = null
        var offMain = 0
        try {
            val (a, b) = runBlocking(Dispatchers.Default) {
                withTimeout(60_000) {
                    val a = async {
                        modelLoader.awaitModelInstance(first) {
                            if (Looper.myLooper() != Looper.getMainLooper()) offMain++
                            firstReports += it
                            if (it.stage == Stage.Textures && it.fraction < 1f) firstDecoding.complete(Unit)
                        }.also { flushUploads() }
                    }
                    val b = async {
                        firstDecoding.await()
                        modelLoader.awaitModelInstance(second) {
                            if (Looper.myLooper() != Looper.getMainLooper()) offMain++
                            if (it.stage == Stage.Creating) firstWhenSecondCreated = firstReports.last()
                            secondReports += it
                        }.also { flushUploads() }
                    }
                    a.await() to b.await()
                }
            }
            val overlap = firstWhenSecondCreated
            val overlapped = overlap != null && overlap.stage == Stage.Textures && overlap.fraction < 1f
            Log.i(
                "LargeModelLoadTest",
                "the second load began ${if (overlapped) "while the first decoded" else "after the first was final"} " +
                    "(first at $overlap)\nfirst: $firstReports\nsecond: $secondReports",
            )
            assertEquals("progress reported off the main thread", 0, offMain)
            listOf("first" to firstReports, "second" to secondReports).forEach { (which, reports) ->
                assertEquals("$which: $reports", ModelLoadProgress(Stage.Textures, 1f), reports.lastOrNull())
                assertEquals("$which: a step was reported twice: $reports", reports.distinct(), reports)
                val fractions = reports.map { it.fraction }
                assertEquals("$which: progress went back: $reports", fractions.sorted(), fractions)
                val stages = reports.map { it.stage.ordinal }
                assertEquals("$which: stages out of order: $reports", stages.sorted(), stages)
            }
            // The second load started once the first one decoded: it never reached `Creating`
            // before the first one's textures did.
            assertTrue("the second load began before the first decoded: $overlap", overlap?.stage == Stage.Textures)
            assertTrue("one model for both calls", a.model !== b.model)
            harness.runOnMain { assertFalse("textures still loading", modelLoader.isLoading) }
            assertEquals(2, modelLoader.registeredModels())
            harness.runOnMain {
                modelLoader.destroyModel(a.model)
                modelLoader.destroyModel(b.model)
            }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun clear_during_awaitModelInstance_fails_it_and_leaves_no_model() {
        val location = file("cleared.glb", texturedGlb(textures = 4, size = 1024))
        val modelLoader = ModelLoader(harness.engine, context)
        try {
            val steps = CopyOnWriteArrayList<ModelLoadProgress>()
            val first = runBlocking { modelLoader.awaitModelInstance(location) { steps += it } }
            harness.runOnMain { modelLoader.destroyModel(first.model) }
            // Textures steps spread over the decode, the first and the last one (`Textures 1`,
            // which ends the wait) included.
            val textureSteps = steps.indices.filter { steps[it].stage == Stage.Textures }
            assertTrue("no texture step to clear at: $steps", textureSteps.isNotEmpty())
            assertEquals(ModelLoadProgress(Stage.Textures, 1f), steps.last())
            val sampled = (0..4).map { it * (textureSteps.size - 1) / 4 }.distinct()

            sampled.forEach { k ->
                val step = textureSteps[k]
                var seen = 0
                var cleared = false
                // `clear()` from the progress callback, on the main thread, at the k-th texture
                // step (a faster run may not reach the later ones below 1: it then just loads).
                val outcome = runBlocking(Dispatchers.Default) {
                    withTimeout(30_000) {
                        runCatching {
                            modelLoader.awaitModelInstance(location) {
                                if (it.stage == Stage.Textures && seen++ == k) {
                                    modelLoader.clear()
                                    cleared = true
                                }
                            }
                        }
                    }
                }
                if (!cleared) {
                    assertTrue("never cleared, even at the first texture step: $outcome", k > 0)
                    harness.runOnMain { modelLoader.destroyModel(outcome.getOrThrow().model) }
                    return@forEach
                }
                val error = outcome.exceptionOrNull()
                assertTrue("cleared at step $step of $steps: $outcome", error is IllegalStateException)
                assertEquals("cleared at step $step: the model leaked", 0, modelLoader.registeredModels())
                // Mid-decode, the model is destroyed once its decoders are done (destroyModel never
                // blocks), pumped from the main looper: the loader goes idle then, not at once.
                assertTrue("cleared at step $step: still loading after 5 s", settles(modelLoader))
            }

            // The loader stays usable after a clear.
            val again = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(location) } }
            harness.runOnMain { modelLoader.destroyModel(again.model) }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun a_gltf_whose_external_image_is_missing_still_completes() {
        val location = Uri.fromFile(File(context.cacheDir, "missing_image.gltf").apply { writeText(gltfWithMissingImage()) })
            .toString()
        File(context.cacheDir, "missing.png").delete()
        val modelLoader = ModelLoader(harness.engine, context)
        val reports = CopyOnWriteArrayList<ModelLoadProgress>()
        try {
            val instance = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(location) { reports += it } } }
            // `Textures 1`, not the stall guard's degraded result (which stays below 1).
            assertEquals(ModelLoadProgress(Stage.Textures, 1f), reports.last())
            harness.runOnMain {
                assertFalse("textures still loading", modelLoader.isLoading)
                modelLoader.destroyModel(instance.model)
            }

            // The loads that return before the textures are final settle too.
            val loaded = runBlocking { modelLoader.loadModelInstance(location) }
            assertNotNull(loaded)
            assertTrue("isLoading never dropped", settles(modelLoader))
            harness.runOnMain { modelLoader.destroyModel(loaded!!.model) }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun the_synchronous_createModel_with_a_resolver_settles_without_a_missing_image() {
        val gltf = gltfWithMissingImage().toByteArray()
        val modelLoader = ModelLoader(harness.engine, context)
        try {
            lateinit var model: io.github.sceneview.model.Model
            harness.runOnMain {
                val buffer = ByteBuffer.allocateDirect(gltf.size).put(gltf).apply { rewind() }
                model = modelLoader.createModel(buffer) { null }
            }
            assertTrue("isLoading never dropped", settles(modelLoader))
            harness.runOnMain { modelLoader.destroyModel(model) }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun an_external_webp_image_of_a_gltf_is_converted_and_a_corrupt_one_is_logged_by_name() {
        File(context.cacheDir, "albedo.webp").writeBytes(redWebP())
        // A RIFF/WEBP header with nothing decodable behind it.
        File(context.cacheDir, "corrupt.webp").writeBytes("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1))
        val good = Uri.fromFile(File(context.cacheDir, "webp.gltf").apply { writeText(gltfWithMissingImage("albedo.webp")) })
            .toString()
        val corrupt = Uri.fromFile(File(context.cacheDir, "corrupt_webp.gltf").apply { writeText(gltfWithMissingImage("corrupt.webp")) })
            .toString()
        val modelLoader = ModelLoader(harness.engine, context)
        val noProvider = "Missing texture provider"
        val namedFailure = "The WebP texture corrupt.webp could not be decoded"
        // gltfio's own line when its PNG decoder cannot read what it was fed.
        val goodRejected = "Unable to create texture albedo.webp"
        val corruptRejected = "Unable to create texture corrupt.webp"
        try {
            var since = logcatMark()
            val recorder = recordFeeds(modelLoader)
            val reports = CopyOnWriteArrayList<ModelLoadProgress>()
            val instance = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(good) { reports += it } } }
            assertEquals(ModelLoadProgress(Stage.Textures, 1f), reports.last())
            harness.runOnMain { modelLoader.destroyModel(instance.model) }
            // gltfio was handed a PNG, and its PNG decoder accepted it.
            assertTrue("not converted to PNG", recorder.fed.getValue("albedo.webp").startsWith(PNG_SIGNATURE))
            SystemClock.sleep(500)
            assertEquals("gltfio could not decode the converted texture", 0, logcatCount(goodRejected, since))
            // Before the conversion, gltfio skipped this texture with that line and nothing else.
            assertEquals("gltfio found no provider for the WebP", 0, logcatCount(noProvider, since))

            // One that cannot be converted is named in logcat, gltfio is handed it as it was (and
            // rejects it), and the load still completes.
            since = logcatMark()
            val degraded = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(corrupt) } }
            harness.runOnMain { modelLoader.destroyModel(degraded.model) }
            awaitLogcat(namedFailure, 1, since)
            awaitLogcat(corruptRejected, 1, since)
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun an_external_webp_image_is_converted_by_the_synchronous_createModel_too() {
        val gltf = gltfWithMissingImage("albedo.webp").toByteArray()
        val webP = redWebP()
        val modelLoader = ModelLoader(harness.engine, context)
        val rejected = "Unable to create texture albedo.webp"
        try {
            val since = logcatMark()
            val recorder = recordFeeds(modelLoader)
            lateinit var model: io.github.sceneview.model.Model
            harness.runOnMain {
                model = modelLoader.createModel(gltf.direct()) { uri -> webP.takeIf { uri == "albedo.webp" }?.direct() }
            }
            assertTrue("isLoading never dropped", settles(modelLoader))
            harness.runOnMain { modelLoader.destroyModel(model) }
            assertTrue("not converted to PNG", recorder.fed.getValue("albedo.webp").startsWith(PNG_SIGNATURE))
            SystemClock.sleep(500)
            assertEquals("gltfio could not decode the converted texture", 0, logcatCount(rejected, since))
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    /**
     * Only declared images are converted: an external `.bin` whose first bytes happen to be a WebP
     * (a `bufferView` holding one) must reach gltfio byte for byte, or its geometry is replaced by
     * a PNG. The model also has an external WebP image, so the conversion is active.
     */
    @Test
    fun an_external_buffer_starting_with_a_webp_reaches_gltfio_unchanged() {
        val webP = redWebP()
        val (json, bin) = gltfWithExternalBuffer(binUri = "webp_prefixed.bin", prefix = webP, imageUri = "albedo.webp")
        File(context.cacheDir, "albedo.webp").writeBytes(webP)
        File(context.cacheDir, "webp_prefixed.bin").writeBytes(bin)
        val location = Uri.fromFile(File(context.cacheDir, "webp_prefixed.gltf").apply { writeText(json) }).toString()
        val modelLoader = ModelLoader(harness.engine, context)
        try {
            // The suspend loads…
            var recorder = recordFeeds(modelLoader)
            val instance = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(location) } }
            harness.runOnMain { modelLoader.destroyModel(instance.model) }
            assertTrue("the buffer was altered", recorder.fed.getValue("webp_prefixed.bin").contentEquals(bin))
            assertTrue("the image was not converted", recorder.fed.getValue("albedo.webp").startsWith(PNG_SIGNATURE))

            // …and the synchronous one.
            recorder = recordFeeds(modelLoader)
            lateinit var model: io.github.sceneview.model.Model
            harness.runOnMain {
                model = modelLoader.createModel(json.toByteArray().direct()) { uri ->
                    when (uri) {
                        "webp_prefixed.bin" -> bin.direct()
                        "albedo.webp" -> webP.direct()
                        else -> null
                    }
                }
            }
            assertTrue("isLoading never dropped", settles(modelLoader))
            harness.runOnMain { modelLoader.destroyModel(model) }
            assertTrue("the buffer was altered", recorder.fed.getValue("webp_prefixed.bin").contentEquals(bin))
            assertTrue("the image was not converted", recorder.fed.getValue("albedo.webp").startsWith(PNG_SIGNATURE))
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    /**
     * cgltf does not unescape a `uri`'s JSON string, so gltfio asks for `textures\/a.png` while
     * the JSON declares `textures/a.png`: the missing image must still be recognised as one, fed
     * its stand-in and skipped, rather than leaving the load unfinished.
     */
    @Test
    fun a_missing_image_with_an_escaped_uri_still_completes() {
        val raw = "textures\\/a.png"
        val location = Uri.fromFile(File(context.cacheDir, "escaped_uri.gltf").apply { writeText(gltfWithMissingImage(raw)) })
            .toString()
        val modelLoader = ModelLoader(harness.engine, context)
        val reports = CopyOnWriteArrayList<ModelLoadProgress>()
        try {
            val recorder = recordFeeds(modelLoader)
            val instance = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(location) { reports += it } } }
            // `Textures 1`, not the stall guard's degraded result.
            assertEquals(ModelLoadProgress(Stage.Textures, 1f), reports.last())
            assertEquals("no stand-in was fed", 1, recorder.fed[raw]?.size)
            harness.runOnMain {
                assertFalse("textures still loading", modelLoader.isLoading)
                modelLoader.destroyModel(instance.model)
            }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    @Test
    fun awaitModelInstance_returns_for_a_model_with_no_texture() {
        val location = file("untextured.glb", untexturedGlb())
        val modelLoader = ModelLoader(harness.engine, context)
        val reports = CopyOnWriteArrayList<ModelLoadProgress>()
        try {
            val instance = runBlocking { withTimeout(30_000) { modelLoader.awaitModelInstance(location) { reports += it } } }
            assertNotNull(instance)
            assertEquals(ModelLoadProgress(Stage.Textures, 1f), reports.last())
            assertEquals("a step was reported twice: $reports", reports.distinct(), reports)
            harness.runOnMain { assertFalse(modelLoader.isLoading) }
        } finally {
            harness.runOnMain { modelLoader.destroy() }
        }
    }

    /**
     * Runs [load] in a scope that is cancelled by [load] itself or after [cancelAfterMs], then
     * checks the loader holds nothing it did not hand out.
     */
    private fun assertNothingLeaks(
        modelLoader: ModelLoader,
        what: String,
        cancelAfterMs: Long? = null,
        load: suspend (scope: CoroutineScope) -> ModelInstance,
    ) {
        val scope = CoroutineScope(Dispatchers.Default + Job())
        val handedOut = AtomicReference<ModelInstance?>()
        val result = scope.async { load(scope).also(handedOut::set) }
        if (cancelAfterMs != null) {
            SystemClock.sleep(cancelAfterMs)
            scope.cancel()
        }
        val outcome = runBlocking { runCatching { result.await() } }
        outcome.exceptionOrNull()?.let { assertTrue("$what: $it", it is CancellationException) }
        // Cancellation can discard the Deferred's result after load has transferred ownership.
        val instance = outcome.getOrNull() ?: handedOut.get()
        if (instance != null) {
            assertEquals(what, 1, modelLoader.registeredModels())
            harness.runOnMain { modelLoader.destroyModel(instance.model) }
        }
        assertEquals("$what: the model leaked", 0, modelLoader.registeredModels())
    }

    /** Pumps [ModelLoader.updateLoad] like a frame loop would; `true` once nothing is loading. */
    private fun settles(modelLoader: ModelLoader): Boolean {
        val deadline = SystemClock.uptimeMillis() + 5_000
        var loading = true
        while (loading && SystemClock.uptimeMillis() < deadline) {
            harness.runOnMain {
                modelLoader.updateLoad()
                loading = modelLoader.isLoading
            }
            SystemClock.sleep(16)
        }
        return !loading
    }

    /** A wall-clock time to count logcat lines from, in [logcatCount]'s `-T` format. */
    private fun logcatMark(): String = System.currentTimeMillis().let { "%d.%03d".format(it / 1000, it % 1000) }

    /**
     * Lines of this process's logcat containing [marker], logged at or after [since].
     *
     * Counted from a time, not as a difference between two dumps of the whole buffer: the suite
     * logs enough to rotate logcat's ring buffer mid-test, and a line evicted between the two
     * dumps made `before + n` unreachable (#4823, #4860).
     */
    private fun logcatCount(marker: String, since: String): Int =
        ProcessBuilder("logcat", "-d", "--pid=${android.os.Process.myPid()}", "-T", since)
            .redirectErrorStream(true).start()
            .inputStream.bufferedReader().useLines { lines -> lines.count { marker in it } }

    /** Waits for logcat, which lags the `Log` call, to hold [count] lines containing [marker] since [since]. */
    private fun awaitLogcat(marker: String, count: Int, since: String, what: String = "") {
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (logcatCount(marker, since) < count && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
        assertTrue("${what.ifEmpty { "logcat" }} never showed \"$marker\" $count times", logcatCount(marker, since) >= count)
    }

    /**
     * Runs [block], the [load] named, and waits for it to log a line containing [marker].
     *
     * A distinct line goes to the main log buffer first. API 30's logd (its "chatty" buffer) holds
     * back a line identical to the one just before it in that buffer, from the same thread, and
     * collapses a run of them into one `chatty … identical N lines` entry: the suspend loads log
     * the same warning from a `Dispatchers.Default` worker, often the same one, so three of them in
     * a row, with nothing logged in between, showed it twice and stopped there (#4874). After
     * that line, the load's own one is never a repeat, and logd writes it as it comes.
     */
    private fun loggedBy(load: String, marker: String, block: () -> Unit) {
        val since = logcatMark()
        Log.i("LargeModelLoadTest", "${SystemClock.elapsedRealtimeNanos()}: loading through $load")
        block()
        awaitLogcat(marker, 1, since, load)
    }

    private fun ModelLoader.registeredModels(): Int =
        (ModelLoader::class.java.getDeclaredField("models").apply { isAccessible = true }.get(this) as List<*>).size

    /**
     * Swaps [modelLoader]'s idle gltfio loader for one that records every resource it is fed, as
     * gltfio receives it. Good for one load: the loader moves on to a fresh one once it ends.
     */
    private fun recordFeeds(modelLoader: ModelLoader): RecordingResourceLoader {
        lateinit var recorder: RecordingResourceLoader
        harness.runOnMain {
            recorder = RecordingResourceLoader(harness.engine)
            modelLoader.resourceLoader.destroy()
            modelLoader.resourceLoader = recorder
        }
        return recorder
    }
}

/** Keeps a copy of the first bytes fed under each name: a converted image is replaced once decoded. */
private class RecordingResourceLoader(engine: Engine) : ResourceLoader(engine, true) {
    val fed = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    override fun addResourceData(uri: String, buffer: Buffer): ResourceLoader {
        (buffer as? ByteBuffer)?.duplicate()?.let { bytes -> fed.getOrPut(uri) { ByteArray(bytes.remaining()).also { bytes.get(it) } } }
        return super.addResourceData(uri, buffer)
    }
}

private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private fun ByteArray.direct(): ByteBuffer = ByteBuffer.allocateDirect(size).put(this).apply { rewind() }

/** A real 4×4 red WebP, as Android encodes it. */
private fun redWebP(): ByteArray = java.io.ByteArrayOutputStream().also { out ->
    @Suppress("DEPRECATION") // WEBP_LOSSLESS needs API 30; this is lossless at 100 too.
    android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888)
        .apply { eraseColor(android.graphics.Color.RED) }
        .compress(android.graphics.Bitmap.CompressFormat.WEBP, 100, out)
}.toByteArray()

/** A GLB holding one triangle and no material, so no texture at all. */
private fun untexturedGlb(): ByteArray {
    val bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
        .apply { floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach { putFloat(it) } }.array()
    val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],""" +
        """"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}],""" +
        """"accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3","min":[0,0,0],"max":[1,1,0]}],""" +
        """"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36,"target":34962}],"buffers":[{"byteLength":36}]}"""
    val jsonBytes = json.toByteArray().let { it + ByteArray((4 - it.size % 4) % 4) { ' '.code.toByte() } }
    val total = 12 + 8 + jsonBytes.size + 8 + bin.size
    return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        .putInt(0x46546C67).putInt(2).putInt(total)
        .putInt(jsonBytes.size).putInt(0x4E4F534A).put(jsonBytes)
        .putInt(bin.size).putInt(0x004E4942).put(bin)
        .array()
}

/**
 * A text glTF: one textured quad whose buffer is an embedded `data:` URI and whose only image is
 * the external [imageUri], with no `mimeType` (by default a `missing.png` that does not exist).
 */
private fun gltfWithMissingImage(imageUri: String = "missing.png"): String {
    val bin = quadGeometry()
    val data = "data:application/octet-stream;base64," + Base64.encodeToString(bin, Base64.NO_WRAP)
    return quadGltf(imageUri, bufferUri = data, byteLength = bin.size)
}

/**
 * The same quad, its geometry in the external [binUri] after [prefix] (padded to 4 bytes, and
 * described by a `bufferView` of its own no image uses): the glTF JSON and the `.bin` bytes.
 */
private fun gltfWithExternalBuffer(binUri: String, prefix: ByteArray, imageUri: String): Pair<String, ByteArray> {
    val offset = prefix.size + (4 - prefix.size % 4) % 4
    val geometry = quadGeometry()
    val bin = ByteArray(offset + geometry.size).also {
        prefix.copyInto(it)
        geometry.copyInto(it, offset)
    }
    val prefixView = """{"buffer":0,"byteOffset":0,"byteLength":${prefix.size}}"""
    return quadGltf(imageUri, bufferUri = binUri, byteLength = bin.size, offset = offset, extraView = prefixView) to bin
}

/** Positions, UVs and indices of a unit quad, 92 bytes. */
private fun quadGeometry(): ByteArray = ByteBuffer.allocate(12 * 4 + 8 * 4 + 6 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
    floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 1f, 0f, 0f, 1f, 0f).forEach { putFloat(it) }
    floatArrayOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f).forEach { putFloat(it) }
    shortArrayOf(0, 1, 2, 0, 2, 3).forEach { putShort(it) }
}.array()

private fun quadGltf(imageUri: String, bufferUri: String, byteLength: Int, offset: Int = 0, extraView: String? = null): String =
    """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],""" +
        """"meshes":[{"primitives":[{"attributes":{"POSITION":0,"TEXCOORD_0":1},"indices":2,"material":0}]}],""" +
        """"materials":[{"pbrMetallicRoughness":{"baseColorTexture":{"index":0}}}],""" +
        """"textures":[{"source":0}],"images":[{"uri":"$imageUri"}],""" +
        """"accessors":[""" +
        """{"bufferView":0,"componentType":5126,"count":4,"type":"VEC3","min":[0,0,0],"max":[1,1,0]},""" +
        """{"bufferView":1,"componentType":5126,"count":4,"type":"VEC2"},""" +
        """{"bufferView":2,"componentType":5123,"count":6,"type":"SCALAR"}],""" +
        """"bufferViews":[{"buffer":0,"byteOffset":$offset,"byteLength":48,"target":34962},""" +
        """{"buffer":0,"byteOffset":${offset + 48},"byteLength":32,"target":34962},""" +
        """{"buffer":0,"byteOffset":${offset + 80},"byteLength":12,"target":34963}""" +
        (extraView?.let { ",$it" } ?: "") + "]," +
        """"buffers":[{"byteLength":$byteLength,"uri":"$bufferUri"}]}"""
