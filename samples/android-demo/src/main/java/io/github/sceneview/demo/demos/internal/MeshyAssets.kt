package io.github.sceneview.demo.demos.internal

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.coroutines.executeAsync
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Keyless release assets, streamed atomically into cacheDir; no API credential in the demo. */
internal object MeshyAssets {
    private const val RELEASE = "https://github.com/sceneview/sceneview-meshy-ar/releases/download/guide-media-2026-12"
    val names = listOf("meshy-voyage-explorer-animated.glb", "meshy-voyage-beacon.glb", "meshy-voyage-rover.glb")
    private const val MAX_BYTES = 100L * 1024 * 1024
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    sealed interface State
    data class Downloading(val model: Int, val total: Int) : State
    data class Ready(val files: List<File>) : State
    data object Failed : State

    fun load(context: Context): Flow<State> = load({ context.cacheDir }, ::download)

    fun load(cacheDir: () -> File, fetch: suspend (String, File) -> Unit): Flow<State> = flow<State> {
        val directory = File(cacheDir(), "meshy-voyage/guide-media-2026-12").also { it.mkdirs() }
        val files = names.mapIndexed { index, name ->
            val destination = File(directory, name)
            if (!validGlb(destination)) {
                emit(Downloading(index + 1, names.size))
                fetch("$RELEASE/$name", destination)
            }
            destination
        }
        emit(Ready(files))
    }.catch { error ->
        if (error is CancellationException || error !is Exception) throw error
        emit(Failed)
    }.flowOn(Dispatchers.IO)

    private suspend fun download(url: String, destination: File) = coroutineScope {
        val call = client.newCall(Request.Builder().url(url).build())
        // Keep cancellation attached through the entire body read, like NetworkModelDownloader.
        val tie = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        val temp = File.createTempFile("meshy-", ".part", destination.parentFile)
        try {
            call.executeAsync().use { response ->
                if (!response.isSuccessful) throw IOException("Meshy asset HTTP ${response.code}")
                val body = response.body
                if (body.contentLength() > MAX_BYTES) throw IOException("Meshy asset exceeds cache limit")
                var total = 0L
                temp.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_BYTES) throw IOException("Meshy asset exceeds cache limit")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (!validGlb(temp)) throw IOException("Incomplete Meshy GLB")
                if (!temp.renameTo(destination)) throw IOException("Could not cache Meshy asset")
            }
        } catch (error: IOException) {
            coroutineContext.ensureActive()
            throw error
        } finally {
            tie.cancel()
            temp.delete()
        }
    }

    /** Header length catches interrupted transfers, including servers without Content-Length. */
    private fun validGlb(file: File): Boolean {
        if (!file.isFile || file.length() !in 20..MAX_BYTES) return false
        return file.inputStream().use { input ->
            val header = ByteArray(12)
            if (input.read(header) != header.size) return@use false
            fun uint(offset: Int): Long = (0..3).fold(0L) { value, i ->
                value or ((header[offset + i].toLong() and 255L) shl (i * 8))
            }
            uint(0) == 0x46546C67L && uint(4) == 2L && uint(8) == file.length()
        }
    }
}
