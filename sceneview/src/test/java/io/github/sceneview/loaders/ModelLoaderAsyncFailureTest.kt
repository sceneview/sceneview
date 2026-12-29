package io.github.sceneview.loaders

import android.content.res.Resources
import android.os.Looper
import com.google.android.filament.Engine
import com.google.android.filament.gltfio.AssetLoader
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.snapshot.ModelSnapshotOptions
import io.github.sceneview.snapshot.ModelThumbnailState
import io.github.sceneview.snapshot.SnapshotKey
import io.github.sceneview.snapshot.SnapshotQueue
import io.github.sceneview.snapshot.SnapshotResult
import io.github.sceneview.snapshot.toThumbnailState
import io.github.sceneview.utils.FileLoader
import io.github.sceneview.utils.LoopbackServer
import io.github.sceneview.utils.respond
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.LooperMode
import io.github.sceneview.core.model.ModelConverter
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.core.model.UnsupportedModelFormat
import java.nio.ByteBuffer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import io.github.sceneview.core.stl.StlParseException
import java.io.File
import java.io.IOException
import java.net.UnknownHostException
import java.util.Collections
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.withContext
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ThreadContextElement

/**
 * A failed `load*Async` reports `null` and leaves the loader working; `clear()` does not end it.
 *
 * A real [ModelLoader] with its default scope, over a Filament whose native methods return zero
 * (Robolectric instruments `com.google.android.filament`; only `AssetLoader`'s constructor needs a
 * non-zero handle, see [LiveAssetLoader]). A file that does exist therefore
 * "parses" to `null` without throwing, which isolates [ModelLoader.clear] from the failure path.
 *
 * Before the fix, the loader's scope was a plain `CoroutineScope(Dispatchers.IO)`: a missing asset
 * or an unreachable URL threw out of the `launch`, reached the thread's uncaught-exception handler
 * (a process crash on Android), cancelled the scope, and every later `load*Async` on that loader
 * was a silent no-op. `clear()` cancelled the scope itself, with the same result.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [ModelLoaderAsyncFailureTest.LiveAssetLoader::class],
)
class ModelLoaderAsyncFailureTest {

    private lateinit var engine: Engine
    private lateinit var loader: ModelLoader
    private val uncaught = Collections.synchronizedList(mutableListOf<Throwable>())
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val originalFetcher = FileLoader.httpFetcher
    private val unreadable = listOf("http://127.0.0.1:1/model.glb", "models/does-not-exist.glb")

    @Before
    fun setUp() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        engine = FilamentWithoutJni.engine()
        loader = ModelLoader(engine, RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        FileLoader.httpFetcher = originalFetcher
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }

    @Test
    fun `a missing asset reports null and never reaches the uncaught handler`() {
        val result = awaitModel { loader.loadModelAsync("models/does-not-exist.glb", onResult = it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertEquals("A failed load must not reach the app's uncaught handler", emptyList<Throwable>(), uncaught.toList())
    }

    @Test
    fun `an unreachable URL reports null and never reaches the uncaught handler`() {
        // Port 1 on loopback: refused at once, no real network involved.
        val result = awaitInstance {
            loader.loadModelInstanceAsync("http://127.0.0.1:1/model.glb", onResult = it)
        }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertEquals("A failed load must not reach the app's uncaught handler", emptyList<Throwable>(), uncaught.toList())
    }

    // An IOException escaping a LaunchedEffect would close the app in airplane mode.
    @Test
    fun `loadModel returns null when the file cannot be read`() {
        for (location in unreadable) {
            assertNull(location, awaitSuspend { loader.loadModel(location) }.getOrThrow())
            assertTrue(warnings().any { it.startsWith("Could not read $location") })
        }
    }

    @Test
    fun `loadModelInstance returns null when the file cannot be read`() {
        for (location in unreadable) {
            assertNull(location, awaitSuspend { loader.loadModelInstance(location) }.getOrThrow())
        }
    }

    @Test
    fun `loadInstancedModel returns an empty list when the file cannot be read`() {
        for (location in unreadable) {
            assertEquals(location, emptyList<Any>(), awaitSuspend { loader.loadInstancedModel(location, 2) }.getOrThrow())
        }
    }

    @Test
    fun `loadInstancedModel returns an empty list when gltfio refuses the bytes`() {
        val uri = fileUri(".gltf", """{"asset":{"version":"2.0"}}""".encodeToByteArray())
        assertEquals(emptyList<Any>(), awaitSuspend { loader.loadInstancedModel(uri, 2) }.getOrThrow())
    }

    @Test
    fun `awaitModelInstance still throws the read failure`() {
        for (location in unreadable) {
            val failure = awaitSuspend { loader.awaitModelInstance(location) }.exceptionOrNull()
            assertTrue("$location returned $failure", failure is IOException)
        }
    }

    @Test
    fun `a rejected download logs the HTTP status without the signature`() {
        LoopbackServer { respond("403 Forbidden") }.use { server ->
            val path = "${server.baseUrl}/chair.glb"
            assertNull(awaitSuspend { loader.loadModelInstance("$path?signature=DEMO#mesh") }.getOrThrow())
            assertEquals("Could not read $path: HTTP 403 downloading from 127.0.0.1", warnings().single())
        }
    }

    @Test
    fun `a signed URL and the fetcher's message reach the caller but stay out of Logcat`() {
        val path = "https://example.invalid/chair.glb"
        val url = "$path?session=DEMO&lang=fr#part"
        FileLoader.httpFetcher = FileLoader.HttpFetcher { request, _ ->
            throw UnknownHostException("Offline at $request")
        }

        assertNull(awaitSuspend { loader.loadModelInstance(url) }.getOrThrow())
        val failure = awaitSuspend { loader.awaitModelInstance(url) }.exceptionOrNull()
        assertTrue(failure is UnknownHostException)
        assertEquals("Offline at $url", failure?.message)
        val warnings = ShadowLog.getLogsForTag("ModelLoader")
        assertEquals(2, warnings.size)
        warnings.forEach {
            assertEquals("Could not read $path: UnknownHostException", it.msg)
            assertNull(it.throwable)
        }
    }

    @Test
    fun `a denied read is nullable but awaitModelInstance keeps the exception`() {
        val url = "https://example.invalid/denied.glb"
        val denied = SecurityException("Missing INTERNET permission")
        FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ -> throw denied }

        assertUnreadable(url)
        // Coroutine stack trace recovery may copy the exception across dispatchers.
        val failure = awaitSuspend { loader.awaitModelInstance(url) }.exceptionOrNull()
        assertTrue("$failure", failure is SecurityException)
        assertEquals(denied.message, failure?.message)
    }

    @Test
    fun `a stale resource is nullable but awaitModelInstance keeps the exception`() {
        val uri = "android.resource://io.github.sceneview/2147483647"

        assertUnreadable(uri)
        val failure = awaitSuspend { loader.awaitModelInstance(uri) }.exceptionOrNull()
        assertTrue("$failure", failure is Resources.NotFoundException)
    }

    private fun assertUnreadable(location: String) {
        assertNull(awaitSuspend { loader.loadModel(location) }.getOrThrow())
        assertNull(awaitSuspend { loader.loadModelInstance(location) }.getOrThrow())
        assertEquals(emptyList<Any>(), awaitSuspend { loader.loadInstancedModel(location, 2) }.getOrThrow())
        assertTrue(warnings().any { it.startsWith("Could not read $location") })
    }

    @Test
    fun `a fetcher cancelling a read does not report a failed model`() {
        val url = "https://example.invalid/cancelled.glb"
        val cancelled = CancellationException("Read cancelled")
        FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ -> throw cancelled }

        val failure = awaitSuspend { loader.loadModelInstance(url) }.exceptionOrNull()
        assertTrue("$failure", failure is CancellationException)
        assertEquals(cancelled.message, failure?.message)
        assertFalse(warnings().any { it.startsWith("Could not read $url") })
    }

    @Test
    fun `a cancelled read whose socket throws is still a cancellation`() {
        val job = Job()
        val url = "https://example.invalid/closed.glb"
        FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ ->
            job.cancel()
            throw IOException("Socket closed")
        }
        var failure: Throwable? = null
        awaitSuspend {
            withContext(job) { failure = runCatching { loader.loadModel(url) }.exceptionOrNull() }
        }

        assertTrue("$failure", failure is CancellationException)
        assertFalse(warnings().any { it.startsWith("Could not read $url") })
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun `a thumbnail keeps the original read error without retrying the download`() {
        val url = "https://example.invalid/thumbnail.glb?session=DEMO#part"
        val offline = UnknownHostException("offline at $url")
        var reads = 0
        FileLoader.httpFetcher = FileLoader.HttpFetcher { _, _ ->
            reads++
            throw offline
        }
        val queue = SnapshotQueue(null, { true }, Dispatchers.Main) { key ->
            loader.loadModelForSnapshot(key.fileLocation)
                ?: return@SnapshotQueue SnapshotResult.Failed("could not load the model")
            error("Unexpected successful load")
        }
        val key = SnapshotKey(url, 64, 64, ModelSnapshotOptions())
        val result = awaitSuspend { queue.request(key) }.getOrThrow().toThumbnailState()

        assertEquals("render failed: $offline", (result as ModelThumbnailState.Failed).reason)
        assertEquals(1, reads)
        val warning = ShadowLog.getLogsForTag("ModelSnapshot").single()
        assertEquals("No thumbnail for https://example.invalid/thumbnail.glb: UnknownHostException", warning.msg)
        assertNull(warning.throwable)
    }

    @Test
    fun `the loader still loads after a failed load`() {
        awaitModel { loader.loadModelAsync("models/does-not-exist.glb", onResult = it) }

        val second = awaitModel { loader.loadModelAsync(existingFileUri(), onResult = it) }

        assertTrue("A load after a failed one must still report its result", second.called)
    }

    @Test
    fun `the loader still loads after clear`() {
        loader.clear()

        val result = awaitModel { loader.loadModelAsync(existingFileUri(), onResult = it) }

        assertTrue("clear() must not end the loader: a later load must report its result", result.called)
    }

    @Test
    fun `supported formats match the shared mesh converter`() {
        assertEquals(ModelConverter.supportedFormats, loader.supportedFormats)
    }

    @Test
    fun `unknown formats fail with a typed error before gltfio is allocated`() {
        assertThrows(UnsupportedModelFormat::class.java) {
            loader.createModelInstance(ByteBuffer.wrap("unknown model".encodeToByteArray()), unit = ModelUnit.Inches)
        }
        assertFalse(loader.hasGltfLoaders)
        val file = File.createTempFile("unsupported-model", ".STEP").apply { deleteOnExit() }
        val error = assertThrows(UnsupportedModelFormat::class.java) { loader.createModel(file) }
        assertEquals("step", error.extension)
        assertFalse(loader.hasGltfLoaders)
    }

    @Test
    fun `unknown formats from an async load report null without invoking native parsing`() {
        val file = File.createTempFile("unsupported-model", ".fbx").apply { deleteOnExit() }
        val result = awaitInstance {
            loader.loadModelInstanceAsync("file://${file.absolutePath}", unit = ModelUnit.Meters, onResult = it)
        }
        assertTrue(result.called)
        assertNull(result.value)
        assertFalse(loader.hasGltfLoaders)
        assertTrue(uncaught.isEmpty())
    }

    // Major version 4 is frozen: the `suspend` loads documented `@return null` before the typed
    // error existed, so `loadModelInstance(uri) ?: showError()` must not start throwing.
    @Test
    fun `the null-returning suspend loads log an unsupported format and return null`() {
        val uri = fileUri(".fbx", "Kaydara FBX Binary  \u0000\u001a\u0000".encodeToByteArray())

        assertNull(awaitSuspend { loader.loadModel(uri) }.getOrThrow())
        assertNull(awaitSuspend { loader.loadModelInstance(uri, ModelUnit.Meters) }.getOrThrow())
        assertEquals(emptyList<Any>(), awaitSuspend { loader.loadInstancedModel(uri, 2) }.getOrThrow())
        assertTrue(warnings().any { "Unsupported model format: fbx" in it })
        assertFalse(loader.hasGltfLoaders)
    }

    @Test
    fun `an HTML page saved as stl returns null from the null-returning loads`() {
        val uri = fileUri(".stl", "<!DOCTYPE html><html><body>404 Not Found</body></html>".encodeToByteArray())

        assertNull(awaitSuspend { loader.loadModelInstance(uri) }.getOrThrow())
        assertNull(awaitSuspend { loader.loadModel(uri, ModelUnit.Inches) }.getOrThrow())
        assertTrue(warnings().any { "Could not load $uri: Truncated STL binary header" in it })
        assertFalse(loader.hasGltfLoaders)
    }

    @Test
    fun `a parser quoting invalid input keeps the reason but drops a signed URL suffix`() {
        val ascii = "solid chair\nfacet https://example.invalid/x?signature=DEMO#mesh"
        val uri = fileUri(".stl", ascii.encodeToByteArray())

        assertNull(awaitSuspend { loader.loadModelInstance(uri) }.getOrThrow())
        val warning = warnings().single()
        assertTrue(warning, "Expected STL 'outer'" in warning)
        assertFalse(warning, "DEMO" in warning || "?" in warning || "#" in warning)
    }

    @Test
    fun `awaitModelInstance keeps the typed refusal and the converter error`() {
        val fbx = fileUri(".fbx", "Kaydara FBX Binary  \u0000\u001a\u0000".encodeToByteArray())
        val unsupported = awaitSuspend { loader.awaitModelInstance(fbx) }.exceptionOrNull()
        assertTrue("$unsupported", unsupported is UnsupportedModelFormat)
        assertEquals("fbx", (unsupported as UnsupportedModelFormat).extension)

        val html = fileUri(".stl", "<html>404</html>".encodeToByteArray())
        val unparsed = awaitSuspend { loader.awaitModelInstance(html) }.exceptionOrNull()
        assertTrue("$unparsed", unparsed is StlParseException)
        assertFalse(loader.hasGltfLoaders)
    }

    @Test
    fun `awaitModelInstance rejects required material dispersion before Filament`() {
        assertRequiredMaterialExtensionIsRejected("KHR_materials_dispersion", """{"dispersion":0.5}""")
    }

    @Test
    fun `awaitModelInstance rejects required material specular before Filament`() {
        assertRequiredMaterialExtensionIsRejected("KHR_materials_specular", """{"specularFactor":0.5}""")
    }

    @Test
    fun `awaitModelInstance rejects required material volume before Filament`() {
        assertRequiredMaterialExtensionIsRejected("KHR_materials_volume", """{"thicknessFactor":1}""")
    }

    @Test
    fun `awaitModelInstance refuses required sheen on a blended material before Filament`() {
        val uri = fileUri(".gltf", """{"asset":{"version":"2.0"},
            "extensionsUsed":["KHR_materials_sheen"],"extensionsRequired":["KHR_materials_sheen"],
            "materials":[{"alphaMode":"BLEND","extensions":{"KHR_materials_sheen":{}}}]}""".encodeToByteArray())

        val failure = awaitSuspend { loader.awaitModelInstance(uri) }.exceptionOrNull()
        assertTrue("$failure", failure is UnsupportedGltfExtensionException)
        assertEquals(listOf("KHR_materials_sheen"), (failure as UnsupportedGltfExtensionException).extensions)
        assertTrue("KHR_materials_sheen" in ModelLoader.SUPPORTED_GLTF_EXTENSIONS)
        assertFalse(loader.hasGltfLoaders)
    }

    @Test
    fun `unavailable vertex data cannot be realigned and follows the usual load failure contract`() {
        val uri = fileUri(".gltf", """{"asset":{"version":"2.0"},
            "buffers":[{"uri":"mesh.bin","byteLength":18}],"bufferViews":[{"buffer":0,"byteLength":18}],
            "accessors":[{"bufferView":0,"componentType":5122,"type":"VEC3","count":3}],
            "nodes":[{"mesh":0}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}""".encodeToByteArray())

        assertNull(awaitSuspend { loader.loadModel(uri) }.getOrThrow())
        assertTrue(warnings().single().contains("vertex accessor 0 has a 6-byte stride that cannot be realigned"))
        assertEquals(emptyList<Any>(), awaitSuspend { loader.loadInstancedModel(uri, 2) }.getOrThrow())
        val failure = awaitSuspend { loader.awaitModelInstance(uri) }.exceptionOrNull()
        assertTrue("$failure", failure is GltfLimitException)
        assertTrue(failure!!.message!!, "6-byte stride" in failure.message!!)
        assertFalse(loader.hasGltfLoaders)
    }

    // `loadModelThen` catches every `RuntimeException` around the conversion, and a cancellation
    // is one: it must be rethrown, not logged and turned into `null` like an unreadable file.
    @Test
    fun `a cancellation during the conversion is rethrown rather than turned into null`() {
        val uri = fileUri(".obj", "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".encodeToByteArray())
        var outcome: kotlin.Result<io.github.sceneview.model.Model?>? = null
        awaitSuspend {
            val job = Job()
            // The cancelled `withContext` throws too: only what the load itself did is checked.
            withContext(job + CancelOnDefaultDispatch(job)) { outcome = runCatching { loader.loadModel(uri) } }
        }

        assertTrue("$outcome", outcome?.exceptionOrNull() is CancellationException)
        assertFalse(warnings().any { it.startsWith("Could not load $uri") })
    }

    /**
     * Cancels [job] the moment one of its coroutines first runs on [Dispatchers.Default]: inside
     * the conversion's `withContext`, which then ends by throwing a `CancellationException`.
     */
    private class CancelOnDefaultDispatch(private val job: Job) : ThreadContextElement<Unit> {
        private val cancelled = AtomicBoolean()
        override val key = Key

        override fun updateThreadContext(context: CoroutineContext) {
            if (context[ContinuationInterceptor] === Dispatchers.Default && cancelled.compareAndSet(false, true)) job.cancel()
        }

        override fun restoreThreadContext(context: CoroutineContext, oldState: Unit) = Unit

        companion object Key : CoroutineContext.Key<CancelOnDefaultDispatch>
    }

    /** gltfio's `AssetLoader` refuses a zero native handle; give it one. Nothing else differs. */
    @Implements(AssetLoader::class)
    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
    class LiveAssetLoader {
        companion object {
            @JvmStatic
            @Implementation
            fun nCreateAssetLoader(nativeEngine: Long, provider: Any?, nativeEntities: Long): Long = 1L
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────────────────

    private class Result<T>(var called: Boolean = false, var value: T? = null)

    private fun awaitModel(start: ((io.github.sceneview.model.Model?) -> Unit) -> Unit) =
        await<io.github.sceneview.model.Model>(start)

    private fun awaitInstance(start: ((io.github.sceneview.model.ModelInstance?) -> Unit) -> Unit) =
        await<io.github.sceneview.model.ModelInstance>(start)

    /** Starts a load and pumps the main looper (where `onResult` is delivered) for up to 5 s. */
    private fun <T> await(start: ((T?) -> Unit) -> Unit): Result<T> {
        val result = Result<T>()
        start { value ->
            result.called = true
            result.value = value
        }
        val deadline = System.currentTimeMillis() + 5_000
        while (!result.called && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        return result
    }

    private fun warnings(): List<String> = ShadowLog.getLogsForTag("ModelLoader").map { it.msg }

    private fun assertRequiredMaterialExtensionIsRejected(extension: String, parameters: String) {
        val gltf = """
            {
                "asset": {"version": "2.0"},
                "extensionsUsed": ["KHR_materials_transmission", "$extension"],
                "extensionsRequired": ["KHR_materials_transmission", "$extension"],
                "materials": [{
                    "extensions": {
                        "KHR_materials_transmission": {"transmissionFactor": 1},
                        "$extension": $parameters
                    }
                }]
            }
        """.trimIndent()
        val uri = fileUri(".gltf", gltf.encodeToByteArray())

        val failure = awaitSuspend { loader.awaitModelInstance(uri) }.exceptionOrNull()

        assertTrue(
            "Expected UnsupportedGltfExtensionException, got $failure",
            failure is UnsupportedGltfExtensionException,
        )
        assertEquals(listOf(extension), (failure as UnsupportedGltfExtensionException).extensions)
        assertTrue(failure.message.orEmpty().contains(extension))
        assertFalse(loader.hasGltfLoaders)
        assertFalse(extension in ModelLoader.SUPPORTED_GLTF_EXTENSIONS)
    }

    private fun fileUri(suffix: String, bytes: ByteArray): String {
        val file = File.createTempFile("model", suffix).apply {
            writeBytes(bytes)
            deleteOnExit()
        }
        return "file://${file.absolutePath}"
    }

    /**
     * Runs a `suspend` load off the main thread, pumping the paused main looper it may hop to,
     * for up to 5 s; its result, or what it threw.
     */
    @OptIn(DelicateCoroutinesApi::class)
    private fun <T> awaitSuspend(load: suspend () -> T): kotlin.Result<T> {
        val job: Deferred<kotlin.Result<T>> = GlobalScope.async(Dispatchers.IO) { runCatching { load() } }
        val deadline = System.currentTimeMillis() + 5_000
        while (!job.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("The load did not finish within 5 s", job.isCompleted)
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        return job.getCompleted()
    }

    /** A file that exists: with no native Filament it parses to `null`, without an exception. */
    private fun existingFileUri(): String {
        val file = File.createTempFile("model", ".glb").apply {
            writeBytes(ByteArray(64))
            deleteOnExit()
        }
        return "file://${file.absolutePath}"
    }
}
