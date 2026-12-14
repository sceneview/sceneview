package io.github.sceneview.demo.sponsors

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import io.github.sceneview.demo.theme.SceneViewTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.coroutines.executeAsync
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private const val MAX_LOGO_BYTES = 512L * 1024
private val logoCache = LruCache<Pair<String, Int>, Bitmap>(32)

@Composable
internal fun SponsorLogo(url: String) {
    val size = SceneViewTokens.About.appIcon
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val key = url to sizePx
    var bitmap by remember(key) { mutableStateOf(logoCache.get(key)) }
    LaunchedEffect(key) {
        if (bitmap == null) {
            bitmap = fetchSponsorLogo(url, sizePx)?.also { logoCache.put(key, it) }
        }
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(size),
            contentScale = ContentScale.Fit,
        )
    }
}

internal suspend fun fetchSponsorLogo(url: String, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
    val logoUrl = url.toHttpUrlOrNull() ?: return@withContext null
    val request = Request.Builder().url(logoUrl).build()
    val call = sponsorsHttpClient.newCall(request)
    try {
        call.executeAsync().use { response ->
            val source = response.body.source()
            // Chunked and gzip responses may have no declared length.
            if (!response.isSuccessful ||
                response.body.contentLength() > MAX_LOGO_BYTES ||
                source.request(MAX_LOGO_BYTES + 1)
            ) {
                call.cancel() // Closing alone can drain the body to reuse an HTTP/1 connection.
                return@use null
            }
            if (source.exhausted()) return@use null
            val image = ImageDecoder.createSource(ByteBuffer.wrap(source.readByteArray()))
            ImageDecoder.decodeBitmap(image) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > sizePx) {
                    val scale = sizePx.toDouble() / longest
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
    } catch (_: IOException) {
        // Includes ImageDecoder.DecodeException for unsupported or corrupt logos.
        null
    } catch (_: OutOfMemoryError) {
        // A codec may still need more working memory than the final bitmap.
        null
    }
}
