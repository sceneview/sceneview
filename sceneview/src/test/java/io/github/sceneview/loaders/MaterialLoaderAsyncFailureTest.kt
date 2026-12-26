package io.github.sceneview.loaders

import android.os.Looper
import com.google.android.filament.Material
import io.github.sceneview.node.FilamentWithoutJni
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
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

/**
 * A failed [MaterialLoader.loadMaterialAsync] reports `null` and leaves the loader working.
 *
 * A real [MaterialLoader] with its default scope, over a Filament whose native methods return
 * zero (Robolectric instruments `com.google.android.filament`). [Materials] decides whether the
 * native build hands back a material: Filament's `Material.Builder.build` throws
 * `IllegalStateException("Couldn't create Material")` on a zero handle, which is what a `.filamat`
 * compiled for another Filament version gets on a device.
 */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [MaterialLoaderAsyncFailureTest.Materials::class],
)
class MaterialLoaderAsyncFailureTest {

    private lateinit var loader: MaterialLoader

    @get:Rule
    val uncaught = UncaughtExceptions()

    @Before
    fun setUp() {
        NativeBuild.succeeds = true
        loader = MaterialLoader(FilamentWithoutJni.engine(), RuntimeEnvironment.getApplication())
    }

    @Test
    fun `a missing asset reports null and never reaches the uncaught handler`() {
        val result = await { loader.loadMaterialAsync("materials/absent.filamat", it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertTrue("onResult must run on the main thread", result.onMainThread)
        assertTrue(warnings().any { it == "Could not load materials/absent.filamat: FileNotFoundException" })
        uncaught.assertNone()
    }

    @Test
    fun `an unreachable URL reports null and never reaches the uncaught handler`() {
        // Port 1 on loopback: refused at once, no real network involved.
        val result = await { loader.loadMaterialAsync("http://127.0.0.1:1/absent.filamat", it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        uncaught.assertNone()
    }

    @Test
    fun `a filamat Filament refuses reports null and never reaches the uncaught handler`() {
        NativeBuild.succeeds = false
        val uri = filamat()

        val result = await { loader.loadMaterialAsync(uri, it) }

        assertTrue("onResult must be called for a failed load", result.called)
        assertNull(result.value)
        assertTrue("onResult must run on the main thread", result.onMainThread)
        assertTrue(warnings().any { it == "Could not load $uri: IllegalStateException" })
        uncaught.assertNone()
    }

    @Test
    fun `a readable filamat is handed to onResult on the main thread`() {
        val result = await { loader.loadMaterialAsync(filamat(), it) }

        assertTrue(result.called)
        assertNotNull(result.value)
        assertTrue("onResult must run on the main thread", result.onMainThread)
        assertEquals(emptyList<String>(), warnings())
        uncaught.assertNone()
    }

    @Test
    fun `the loader still loads after a failed read and a failed creation`() {
        assertNull(await { loader.loadMaterialAsync("materials/absent.filamat", it) }.value)
        NativeBuild.succeeds = false
        assertNull(await { loader.loadMaterialAsync(filamat(), it) }.value)
        NativeBuild.succeeds = true

        val third = await { loader.loadMaterialAsync(filamat(), it) }

        assertTrue("A load after a failed one must still report its result", third.called)
        assertNotNull("A load after a failed one must still succeed", third.value)
        uncaught.assertNone()
    }

    // The read is done and the creation is queued on the paused main looper when the job is
    // cancelled: the load ends on a `CancellationException`, which must leave the `launch` as
    // one, not be logged and turned into an `onResult(null)` like an unreadable file.
    @Test
    fun `a cancelled load does not call onResult and is not logged as a failure`() {
        var called = false
        val job = loadUntilMainIsNext { called = true }

        job.cancel()
        pumpMainLooperUntil { job.isCompleted }

        assertTrue("The load did not end within 5 s", job.isCompleted)
        assertTrue(job.isCancelled)
        assertFalse("A cancelled load must not call onResult", called)
        assertEquals(emptyList<String>(), warnings())
        uncaught.assertNone()

        // Cancelling one load is not a failure of the loader either.
        assertNotNull(await { loader.loadMaterialAsync(filamat(), it) }.value)
    }

    @Test
    fun `destroy cancels the load in flight, whose onResult never comes (#933)`() {
        var called = false
        val job = loadUntilMainIsNext { called = true }

        loader.destroy()
        pumpMainLooperUntil { job.isCompleted }

        assertTrue(job.isCancelled)
        assertFalse("A destroyed loader must hand nothing to the app", called)
        uncaught.assertNone()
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

    private fun await(start: ((Material?) -> Unit) -> Job) = awaitLoad(start)

    /** Starts a load and returns once its creation is queued on the paused main looper. */
    private fun loadUntilMainIsNext(onResult: (Material?) -> Unit): Job {
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        return loader.loadMaterialAsync(filamat(), onResult).also {
            val deadline = System.currentTimeMillis() + 5_000
            while (main.isIdle && System.currentTimeMillis() < deadline) Thread.sleep(10)
            assertFalse("The load never reached the main thread", main.isIdle)
        }
    }

    private fun warnings(): List<String> = ShadowLog.getLogsForTag("MaterialLoader").map { it.msg }

    /** A file that exists: its bytes never reach a real Filament, [Materials] answers for them. */
    private fun filamat(): String = tempFile(".filamat").uri
}
