package io.github.sceneview.compose

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Downloads a remote model with the guards a raw `URL.openStream()` does not have.
 *
 * Restricted to http/https (`java.net.URL` would happily open `file://` and turn a
 * forwarded deep link into a local-file read), with connect/read timeouts so a silent
 * server cannot hang the IO coroutine forever, and a size cap so a hostile or simply
 * huge response cannot exhaust the heap.
 *
 * Cancellable: a blocking socket read does not see coroutine cancellation by itself, so
 * replacing the model or leaving the viewer used to let the old download run to its end,
 * holding network and up to [MAX_MODEL_BYTES] of heap for a result nobody would read.
 * Cancelling the OkHttp call aborts a blocked transport read even after headers arrive.
 * The loop also checks for cancellation before every chunk.
 *
 * Shared by the Android and desktop actuals — one implementation, one cap.
 */
internal suspend fun fetchModelBytes(url: String): ByteArray {
    val uri = URI(url)
    require(uri.scheme?.lowercase() in setOf("http", "https")) {
        "ModelSource.Url only accepts http and https, got '${uri.scheme}'"
    }

    val call = modelHttpClient.newCall(Request.Builder().url(url).build())
    return closingOnCancellation(close = call::cancel) {
        call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} downloading $url")
            // Refuse an oversized body before reading a single byte, when the server
            // announces one. The streaming check in readModelBytes is the real guard
            // (Content-Length is a hint a hostile server can omit or lie about), but
            // honouring it costs nothing and turns the common case into an instant,
            // allocation-free refusal.
            val announced = response.body.contentLength()
            require(announced <= MAX_MODEL_BYTES) {
                "Model at $url declares $announced bytes, over the ${MAX_MODEL_BYTES shr 20} MB limit"
            }

            readModelBytes(response.body.byteStream(), url)
        }
    }
}

private val modelHttpClient = OkHttpClient.Builder()
    .connectTimeout(CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
    .readTimeout(READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
    .followSslRedirects(false)
    .build()

/**
 * Reads [stream] to its end under the [MAX_MODEL_BYTES] cap, checking for cancellation
 * before every chunk: a server that keeps sending cannot keep a cancelled download alive
 * for longer than one read.
 */
internal suspend fun readModelBytes(stream: InputStream, url: String): ByteArray {
    val buffer = ByteArray(DOWNLOAD_CHUNK_BYTES)
    val out = ByteArrayOutputStream()
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = stream.read(buffer)
        if (read < 0) break
        require(out.size() + read <= MAX_MODEL_BYTES) {
            "Model at $url exceeds the ${MAX_MODEL_BYTES shr 20} MB limit"
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/**
 * Runs the blocking [block] and calls [close] as soon as the calling coroutine is
 * cancelled, from another thread, so that a read blocked inside [block] fails at once
 * instead of waiting for the next byte or the read timeout.
 *
 * The `IOException` that closing provokes is reported as the cancellation it is, never
 * as a network error. [close] is not called when [block] ends by itself.
 */
internal suspend fun <T> closingOnCancellation(close: () -> Unit, block: suspend () -> T): T =
    coroutineScope {
        val finished = AtomicBoolean(false)
        // Dispatchers.IO, explicitly: the caller's thread is the one blocked in the read,
        // so the watcher must resume on another one. UNDISPATCHED so that it is already
        // waiting for the cancellation when the block starts.
        val watcher = launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                if (!finished.get()) close()
            }
        }
        try {
            block()
        } catch (e: IOException) {
            ensureActive()
            throw e
        } finally {
            finished.set(true)
            watcher.cancel()
        }
    }

internal const val CONNECT_TIMEOUT_MS = 15_000
internal const val READ_TIMEOUT_MS = 30_000
internal const val DOWNLOAD_CHUNK_BYTES = 64 * 1024

/**
 * Ceiling on a downloaded model, in bytes.
 *
 * Sized against the heap, not against what a model "could" be. The bytes accumulate in
 * a `ByteArrayOutputStream`, whose growth-by-doubling plus the final `toByteArray()`
 * copy peaks near twice this value — so a cap set at a nominally generous 256 MB would
 * OOM the app long before it ever tripped, protecting nothing. 64 MB peaks around
 * 128 MB, which a typical heap survives, so the limit actually fires.
 */
internal const val MAX_MODEL_BYTES = 64L * 1024 * 1024
