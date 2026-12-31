package io.github.sceneview.loaders

import android.os.Looper
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.Collections

/** What a `load*Async` handed to its `onResult`. */
internal class LoadResult<T> {
    @Volatile var called = false
    @Volatile var value: T? = null
    @Volatile var onMainThread = false
}

/** Starts a load and pumps the main looper, where `onResult` is delivered, for up to 5 seconds. */
internal fun <T> awaitLoad(start: ((T?) -> Unit) -> Job): LoadResult<T> {
    val result = LoadResult<T>()
    val job = start { value ->
        result.value = value
        result.onMainThread = Looper.myLooper() == Looper.getMainLooper()
        result.called = true
    }
    pumpMainLooperUntil { result.called }
    if (result.called) pumpMainLooperUntil { job.isCompleted }
    return result
}

/** Runs a `suspend` load off the main thread while pumping the main looper it hops to. */
@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
internal fun <T> awaitSuspend(load: suspend () -> T): Result<T> {
    val job = GlobalScope.async(Dispatchers.IO) { runCatching { load() } }
    pumpMainLooperUntil { job.isCompleted }
    assertTrue("The load did not finish within 5 s", job.isCompleted)
    return job.getCompleted()
}

/** Runs what is posted on the main looper until [done], or for 5 seconds. */
internal fun pumpMainLooperUntil(done: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!done() && System.currentTimeMillis() < deadline) {
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(10)
    }
}

internal fun tempFile(suffix: String, bytes: ByteArray = ByteArray(64)): File =
    File.createTempFile("load", suffix).apply {
        writeBytes(bytes)
        deleteOnExit()
    }

internal val File.uri: String get() = "file://$absolutePath"

/** Records what a test lets reach the app's uncaught-exception handler: on Android, a crash. */
class UncaughtExceptions : ExternalResource() {
    private val caught = Collections.synchronizedList(mutableListOf<Throwable>())
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    override fun before() {
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> caught += error }
    }

    override fun after() = Thread.setDefaultUncaughtExceptionHandler(previousHandler)

    fun assertNone() =
        assertEquals("A load must not reach the app's uncaught handler", emptyList<Throwable>(), caught.toList())
}
