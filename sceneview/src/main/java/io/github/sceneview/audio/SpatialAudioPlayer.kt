package io.github.sceneview.audio

import android.content.res.AssetFileDescriptor
import android.media.MediaPlayer
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import dev.romainguy.kotlin.math.distance
import io.github.sceneview.math.Position

/**
 * The player behind one [SpatialAudioNode]: its own [MediaPlayer] on a shared [AudioSource], whose left and
 * right volumes follow the listener pose pushed by [SpatialAudioEngine].
 *
 * Build it on the main thread: the callbacks of a `MediaPlayer` arrive on the `Looper` of the thread that
 * created it, and never arrive without one. `prepare()` parses the clip and sets the decoder up, long enough
 * to drop the frame that also starts the sound: preparation is asynchronous, and [PreparePlayGate] holds a
 * `play()` until it is done.
 */
internal class SpatialAudioPlayer
@MainThread constructor(
    val source: AudioSource,
    initialFalloff: AudioFalloff,
    initialLoop: Boolean,
    initialVolume: Float,
    initialPitch: Float,
    val mixWithOthers: Boolean = false,
    // Overridable only so a JVM test can hand the player a plain file descriptor instead of
    // an `assets` entry; production always opens the source's own asset.
    openFd: () -> AssetFileDescriptor = source::openFd,
) : AudioListenerTarget, AudioController {
    /** Distance-attenuation curve. Read/written directly — re-applies on next listener push. */
    var falloff: AudioFalloff = initialFalloff
    private var loop: Boolean = initialLoop
    private var baseVolume: Float = initialVolume
    private var pitch: Float = initialPitch
    var sourcePosition: Position = Position(x = 0f)
        set(value) {
            field = value
            refreshFromLastListener()
        }

    private val isPlayingState = mutableStateOf(false)
    override val isPlaying: State<Boolean> get() = isPlayingState

    private var destroyed = false

    private val prepareGate = PreparePlayGate()

    /** `null` when the asset cannot be opened: every call is then a no-op. */
    private val mediaPlayer: MediaPlayer? = runCatching {
        val afd: AssetFileDescriptor = openFd()
        MediaPlayer().apply {
            setAudioAttributes(spatialAudioAttributes)
            afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            setOnPreparedListener {
                if (!destroyed) {
                    applyLoop()
                    if (prepareGate.markPrepared()) play()
                }
            }
            setOnCompletionListener { mp ->
                // A previous run's completion can arrive after start() has replayed the clip.
                // Refresh the displayed state. Native pause() remains valid in Started and
                // PlaybackCompleted, even when isPlaying lags behind the most recent start().
                if (prepareGate.playRequested) {
                    val playing = mp.isPlaying
                    isPlayingState.value = playing
                    if (!playing) SpatialAudioEngine.endPlayback(this@SpatialAudioPlayer)
                }
            }
            setOnErrorListener { _, what, extra ->
                clearPlayRequest()
                Log.w(TAG, "MediaPlayer error for ${source.assetPath}: what=$what extra=$extra")
                true
            }
            prepareAsync()
        }
    }.onFailure {
        Log.w(TAG, "Failed to create MediaPlayer for ${source.assetPath}: ${it.message}")
    }.getOrNull()

    @MainThread
    override fun play() {
        if (destroyed || SpatialAudioEngine.interrupted) return
        val mp = mediaPlayer ?: return
        if (!prepareGate.requestPlay()) return
        runCatching {
            // Even setting a nonzero speed can start the player. Get focus and apply the
            // current spatial gain (including any ducking) before touching playbackParams.
            if (!SpatialAudioEngine.beginPlayback(this)) {
                if (mp.isPlaying) pause() else clearPlayRequest()
                return
            }
            refreshFromLastListener()
            if (!isPlayingState.value) applyPitch()
            // start() is idempotent while playing and replays a natively completed clip.
            mp.start()
            isPlayingState.value = true
        }.onFailure {
            // A speed change may have started playback before start() failed.
            pause()
            Log.w(TAG, "play() failed: ${it.message}")
        }
    }

    @MainThread
    override fun pause() = pause(resumeOnGain = false)

    @MainThread
    fun pause(resumeOnGain: Boolean) {
        if (destroyed) return
        if (prepareGate.isPrepared && prepareGate.playRequested) {
            runCatching { mediaPlayer?.pause() }
        }
        clearPlayRequest(resumeOnGain)
    }

    @MainThread
    override fun stop() {
        // Pausing and rewinding keeps the player prepared for the next play().
        pause()
        seekTo(0)
    }

    private fun clearPlayRequest(resumeOnGain: Boolean = false) {
        prepareGate.cancelPlay()
        isPlayingState.value = false
        if (!resumeOnGain) SpatialAudioEngine.endPlayback(this)
    }

    @MainThread
    override fun seekTo(positionMs: Long) {
        if (destroyed || !prepareGate.isPrepared) return
        runCatching {
            val limit = source.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
            mediaPlayer?.seekTo(positionMs.coerceIn(0L, minOf(limit, Int.MAX_VALUE.toLong())).toInt())
        }
    }

    @MainThread
    fun setBaseVolume(value: Float) {
        if (baseVolume == value) return
        baseVolume = value
        refreshFromLastListener()
    }

    @MainThread
    fun setPitch(value: Float) {
        if (pitch == value) return
        pitch = value
        if (!prepareGate.isPrepared || !prepareGate.playRequested) return
        if (isPlayingState.value) {
            applyPitch()
        } else if (mediaPlayer?.isPlaying == true) {
            // A late completion sampled isPlaying before the replay became audible and
            // returned focus. Recover the request before applying a nonzero speed again.
            play()
        }
    }

    @MainThread
    fun setLoop(value: Boolean) {
        if (loop == value) return
        loop = value
        applyLoop()
    }

    private fun applyLoop() {
        runCatching { mediaPlayer?.isLooping = loop }
    }

    private fun applyPitch() {
        runCatching {
            val mp = mediaPlayer ?: return
            val params = mp.playbackParams
            // Clamp to MediaPlayer's accepted range — outside [0.5, 2.0] some devices crash.
            val clampedPitch = pitch.coerceIn(0.5f, 2f)
            params.speed = clampedPitch
            params.pitch = clampedPitch
            mp.playbackParams = params
        }
    }

    /** Re-applies gain/pan for this player using the engine's last listener pose. */
    private fun refreshFromLastListener() {
        if (destroyed) return
        SpatialAudioEngine.refreshPlayer(this)
    }

    @MainThread
    override fun updateFromListener(
        listenerPosition: Position,
        listenerRight: Position
    ) {
        if (destroyed) return
        val falloffGain = AudioFalloff.gainFor(falloff, distance(sourcePosition, listenerPosition))
        val totalGain = (baseVolume * falloffGain).coerceIn(0f, 1f) * SpatialAudioEngine.volumeMultiplier
        val (panL, panR) = panLR(sourcePosition, listenerPosition, listenerRight)
        runCatching {
            mediaPlayer?.setVolume(totalGain * panL, totalGain * panR)
        }
    }

    /** Silences the clip and releases the [MediaPlayer]. Idempotent. */
    @MainThread
    fun destroy() {
        if (destroyed) return
        destroyed = true
        SpatialAudioEngine.unregister(this)
        clearPlayRequest()
        runCatching { mediaPlayer?.release() }
    }
}

/**
 * Holds a `play()` of [SpatialAudioPlayer] until its `MediaPlayer` is prepared, as `autoPlay` always needs.
 * Once prepared, the request also records that a native pause is valid, including after natural completion.
 */
internal class PreparePlayGate {
    var isPrepared: Boolean = false
        private set
    var playRequested: Boolean = false
        private set

    /** Records a `play()`. Returns `true` to start now, `false` when [markPrepared] will say so. */
    fun requestPlay(): Boolean {
        playRequested = true
        return isPrepared
    }

    /** Clears the request, on pause, stop, failure or release. */
    fun cancelPlay() {
        playRequested = false
    }

    /** Call from `onPrepared`. Returns `true` when a [requestPlay] is pending: start now. */
    fun markPrepared(): Boolean {
        if (isPrepared) return false
        isPrepared = true
        return playRequested
    }
}
