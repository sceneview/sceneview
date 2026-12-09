package io.github.sceneview.demo.sponsors

import android.util.AtomicFile
import androidx.core.util.writeText
import io.github.sceneview.demo.sources.readBoundedBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.coroutines.executeAsync
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class SponsorsRepository(
    cacheDir: File,
    private val feedUrl: String = "https://sceneview.dev/assets/data/sponsors.json",
) {
    private val file = AtomicFile(File(cacheDir, "sponsors-v1.json"))

    /** Serve the last good response immediately, including while refreshing an expired copy. */
    fun load(): Flow<SponsorsFeed> = flow {
        refreshLock.withLock {
            val cached = try {
                file.openRead().use { input ->
                    if (input.channel.size() in 1..MAX_FEED_BYTES) {
                        parseSponsorsFeed(input.bufferedReader().readText())
                    } else null
                }
            } catch (_: IOException) {
                null
            }
            if (cached != null) {
                emit(cached)
                val age = System.currentTimeMillis() - file.baseFile.lastModified()
                if (age in 0 until CACHE_TTL_MILLIS) return@withLock
            }

            val body = try {
                fetch()
            } catch (_: IOException) {
                null
            }
            val refreshed = body?.let(::parseSponsorsFeed)
            if (body != null && refreshed != null) {
                try {
                    file.writeText(body)
                } catch (_: IOException) {
                    // Still display the fresh response if storage is full or unavailable.
                }
                emit(refreshed)
            } else if (cached == null) {
                emit(SponsorsFeed())
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun fetch(): String? {
        val request = Request.Builder().url(feedUrl).build()
        return client.newCall(request).executeAsync().use { response ->
            if (response.isSuccessful) response.readBoundedBody(MAX_FEED_BYTES) else null
        }
    }

    private companion object {
        val refreshLock = Mutex()
        val CACHE_TTL_MILLIS = TimeUnit.MINUTES.toMillis(15)
    }
}

private const val MAX_FEED_BYTES = 256L * 1024
private val client by lazy {
    OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).followSslRedirects(false).build()
}
