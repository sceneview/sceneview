package io.github.sceneview.demo.sponsors

import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.util.writeText
import io.github.sceneview.demo.sources.readBoundedBody
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.coroutines.executeAsync
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** About and Sponsors share a refresh while either destination is visible. */
@Composable
internal fun rememberSponsorsFeed(): StateFlow<SponsorsFeed> {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    return remember(context, scope) {
        SponsorsRepository(cacheDir = { context.cacheDir }).load()
            .stateIn(scope, SharingStarted.WhileSubscribed(), SponsorsFeed())
    }
}

internal class SponsorsRepository(
    private val cacheDir: () -> File,
    private val feedUrl: String = "https://sceneview.dev/assets/data/sponsors.json",
) {
    /** Serve the last good response immediately, including while refreshing an expired copy. */
    fun load(): Flow<SponsorsFeed> = flow {
        refreshLock.withLock {
            val file = AtomicFile(File(cacheDir(), "sponsors-v1.json"))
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
