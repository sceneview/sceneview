package io.github.sceneview.audio

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Opaque, *shareable* handle to an audio asset that can be played by one or more
 * [SpatialAudioNode]s.
 *
 * It describes the asset, its path and duration, and owns no native resource: each node plays it through
 * its own [android.media.MediaPlayer], so two nodes on the same source play independently. WAV, MP3, OGG
 * and FLAC are supported.
 *
 * Obtain one with [rememberAudioSource].
 *
 * @property durationMs Total duration of the asset in milliseconds. `0` if unknown.
 */
class AudioSource internal constructor(
    internal val context: Context,
    internal val assetPath: String,
    internal val durationMs: Long,
) {
    /** Opens the asset. The caller closes the descriptor. */
    internal fun openFd(): AssetFileDescriptor = context.assets.openFd(assetPath)
}

/**
 * Asynchronously prepares an audio asset and remembers it for the lifetime of the
 * composition.
 *
 * Returns `null` while the duration is read, on [Dispatchers.IO], and recomposes once ready, as
 * [io.github.sceneview.rememberModelInstance] does.
 *
 * ```kotlin
 * SceneView {
 *     rememberAudioSource("audio/bell.wav")?.let { source ->
 *         SpatialAudioNode(source = source, position = Position(z = -2f))
 *     }
 * }
 * ```
 *
 * @param assetPath Path to the audio file relative to the `assets` folder
 *                  (e.g. `"audio/bell.wav"`).
 * @return The prepared [AudioSource], or `null` while probing / on failure.
 */
@Composable
fun rememberAudioSource(assetPath: String): AudioSource? = key(assetPath) {
    // Reset the remembered value as well as the producer, even on a quick A → B → A switch.
    val context = LocalContext.current
    produceState<AudioSource?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val durationMs = probeDurationMs(context, assetPath)
                AudioSource(
                    context = context.applicationContext,
                    assetPath = assetPath,
                    durationMs = durationMs,
                )
            }.onFailure {
                Log.w(TAG, "Failed to load audio source $assetPath: ${it.message}")
            }.getOrNull()
        }
    }.value
}

/** A readable clip can lack duration metadata. Let failures to open it reach the caller. */
private fun probeDurationMs(context: Context, assetPath: String): Long {
    val retriever = MediaMetadataRetriever()
    return try {
        context.assets.openFd(assetPath).use { afd ->
            retriever.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        }
        retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull() ?: 0L
    } finally {
        runCatching { retriever.release() }
    }
}

internal const val TAG = "SpatialAudio"
