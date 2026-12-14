package io.github.sceneview.loaders

import android.os.Looper
import com.google.android.filament.Material
import io.github.sceneview.node.FilamentWithoutJni
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.util.Collections

/**
 * A failed [MaterialLoader.loadMaterialAsync] reports `null` and leaves the loader working.
 *
 * A real [MaterialLoader] with its default scope, over a Filament whose native methods return
 * zero (Robolectric instruments `com.google.android.filament`). [Materials] decides whether the
 * native build hands back a material: Filament's `Material.Builder.build` throws
 * `IllegalStateException("Couldn't create Material")` on a zero handle, which is what a `.filamat`
 * compiled for another Filament version gets on a device.
 *
 * Before the fix, a missing asset, an unreachable URL or a refused `.filamat` threw out of the
 * `launch`, reached the thread's uncaught-exception handler (a process crash on Android),
 * cancelled the loader's plain `CoroutineScope(Dispatchers.IO)`, and `onResult` was never called:
 * not for that load, and not for any later one.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [MaterialLoaderAsyncFailureTest.Materials::class],
)
class MaterialLoaderAsyncFailureTest {

    private lateinit var loader: MaterialLoader
    private val uncaught = Collections.synchronizedList(mutableListOf<Throwable>())
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        NativeBuild.succeeds = true
        loader = MaterialLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }

    @Test
    fun `a missing asset reports null and never reaches the uncaught handler`() {
        val result = await { loader.loadMaterialAsync("materials/absent.filamat", it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertTrue("onResult must run on the main thread", result.onMainThread)
        assertTrue(warnings().any { it == "Could not load materials/absent.filamat" })
        assertNoUncaught()
    }

    @Test
    fun `an unreachable URL reports null and never reaches the uncaught handler`() {
        // Port 1 on loopback: refused at once, no real network involved.
        val result = await { loader.loadMaterialAsync("http://127.0.0.1:1/absent.filamat", it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertNoUncaught()
    }

    @Test
    fun `a filamat Filament refuses reports null and never reaches the uncaught handler`() {
        NativeBuild.succeeds = false
        val uri = existingFileUri()

        val result = await { loader.loadMaterialAsync(uri, it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertTrue("onResult must run on the main thread", result.onMainThread)
        assertTrue(warnings().any { it == "Could not load $uri" })
        assertNoUncaught()
    }

    @Test
    fun `a readable filamat is handed to onResult on the main thread`() {
        val result = await { loader.loadMaterialAsync(existingFileUri(), it) }

        assertTrue(result.called)
        assertNotNull(result.value)
        assertTrue("onResult must run on the main thread", result.onMainThread)
        assertEquals(emptyList<String>(), warnings())
        assertNoUncaught()
    }

    @Test
    fun `the loader still loads after a failed read and a failed creation`() {
        assertNull(await { loader.loadMaterialAsync("materials/absent.filamat", it) }.value)
        NativeBuild.succeeds = false
        assertNull(await { loader.loadMaterialAsync(existingFileUri(), it) }.value)
        NativeBuild.succeeds = true

        val third = await { loader.loadMaterialAsync(existingFileUri(), it) }

        assertTrue("A load after a failed one must still report its result", third.called)
        assertNotNull("A load after a failed one must still succeed", third.value)
        assertNoUncaught()
    }

    // The read is done and the creation is queued on the paused main looper when the job is
    // cancelled: the load ends on a `CancellationException`, which must leave the `launch` as
    // one, not be logged and turned into an `onResult(null)` like an unreadable file.
    @Test
    fun `a cancelled load does not call onResult and is not logged as a failure`() {
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        var called = false
        val job: Job = loader.loadMaterialAsync(existingFileUri()) { called = true }
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (main.isIdle && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertFalse("The load never reached the main thread", main.isIdle)

        job.cancel()
        pumpUntil { job.isCompleted }

        assertTrue("The load did not end within 5 s", job.isCompleted)
        assertTrue(job.isCancelled)
        assertFalse("A cancelled load must not call onResult", called)
        assertEquals(emptyList<String>(), warnings())
        assertNoUncaught()

        // Cancelling one load is not a failure of the loader either.
        assertNotNull(await { loader.loadMaterialAsync(existingFileUri(), it) }.value)
    }

    /** The native material build: a handle, or zero — which Filament's Java side throws on. */
    @Implements(Material::class)
    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant") // Robolectric shadows mirror native signatures
    class Materials {
        companion object {
            @JvmStatic
            @Implementation
            fun nCreateBuilder(): Long = 1L

            @JvmStatic
            @Implementation
            fun nBuilderBuild(builder: Long, engine: Long): Long = if (NativeBuild.succeeds) 1L else 0L
        }
    }

    /** Whether [Materials] hands back a material; outside the shadow, which only mirrors natives. */
    private object NativeBuild {
        @Volatile
        var succeeds = true
    }

    // ── Helpers ───────────────────────────────────────────────────────────────────────────────

    private class Result(
        @Volatile var called: Boolean = false,
        @Volatile var value: Material? = null,
        @Volatile var onMainThread: Boolean = false,
    )

    /** Starts a load and pumps the main looper (where `onResult` is delivered) for up to 5 s. */
    private fun await(start: ((Material?) -> Unit) -> Job): Result {
        val result = Result()
        val job = start { value ->
            result.value = value
            result.onMainThread = Looper.myLooper() == Looper.getMainLooper()
            result.called = true
        }
        pumpUntil { result.called }
        if (result.called) pumpUntil { job.isCompleted }
        return result
    }

    private fun pumpUntil(done: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (!done() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun assertNoUncaught() {
        assertEquals("A load must not reach the app's uncaught handler", emptyList<Throwable>(), uncaught.toList())
    }

    private fun warnings(): List<String> = ShadowLog.getLogsForTag("MaterialLoader").map { it.msg }

    /** A file that exists: its bytes never reach a real Filament, [Materials] answers for them. */
    private fun existingFileUri(): String {
        val file = File.createTempFile("material", ".filamat").apply {
            writeBytes(ByteArray(64))
            deleteOnExit()
        }
        return "file://${file.absolutePath}"
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
