package io.github.sceneview.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.annotation.MainThread
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What [SpatialAudioEngine] pushes the listener pose to: a [SpatialAudioPlayer], or a fake in the JVM
 * tests, where a real `MediaPlayer` cannot run.
 */
internal interface AudioListenerTarget {
    @MainThread
    fun updateFromListener(
        listenerPosition: Position,
        listenerRight: Position
    )
}

/**
 * All scenes in the process share a listener pose, one focus request and one headset receiver.
 *
 * Android's `MediaPlayer`s share no listener: the gain and L/R pan of each source are recomputed and pushed
 * every time the listener moves. One pose is kept for all the `SceneView`s of the process, the last one set.
 */
internal object SpatialAudioEngine {

    private val players = mutableListOf<AudioListenerTarget>()
    private var listenerPosition: Position = Position(x = 0f)
    private var listenerRight: Position = Position(x = 1f)

    /** Test hook: number of registered players. */
    internal val registeredPlayerCount: Int get() = players.size

    @MainThread
    fun register(player: AudioListenerTarget) {
        if (player !in players) players.add(player)
        // Otherwise the player starts at full volume, until the listener moves.
        refreshPlayer(player)
    }

    @MainThread
    fun unregister(player: AudioListenerTarget) {
        players.remove(player)
    }

    /**
     * Moves the listener. Called by [setSpatialAudioListenerPose].
     *
     * @param position World-space position of the virtual ears.
     * @param right    Unit vector pointing to the listener's right (used for L/R pan).
     */
    @MainThread
    fun setListenerPose(position: Position, right: Position) {
        listenerPosition = position
        listenerRight = right
        for (i in players.indices) refreshPlayer(players[i])
    }

    /** Pushes the last listener pose to [player] alone, for when its own position or volume changed. */
    @MainThread
    fun refreshPlayer(player: AudioListenerTarget) {
        player.updateFromListener(listenerPosition, listenerRight)
    }

    // Only started players, including those waiting out a transient loss. A scene can have
    // many more nodes registered for pose updates than it has sounds to resume.
    private val active = mutableSetOf<SpatialAudioPlayer>()
    private var focus: Focus? = null
    private var noisyReceiver: BroadcastReceiver? = null
    var interrupted = false
        private set
    var volumeMultiplier = 1f
        private set

    @MainThread
    fun beginPlayback(player: SpatialAudioPlayer): Boolean {
        val context = player.source.context
        if (!player.mixWithOthers && focus == null) {
            val request = Focus(context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            if (!request.acquire()) {
                // AudioManager registers the listener before the system grants or denies focus.
                request.abandon()
                return false
            }
            focus = request
        }
        active.add(player)
        if (noisyReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (this === noisyReceiver && intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                        pauseAll()
                    }
                }
            }
            context.registerReceiver(receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            noisyReceiver = receiver
        }
        return true
    }

    @MainThread
    fun endPlayback(player: SpatialAudioPlayer) {
        if (!active.remove(player)) return
        val previous = focus
        if (previous != null && active.all { it.mixWithOthers }) {
            focus = null
            previous.abandon()
            // An interrupted ambience has no focus callback left to resume it.
            if (interrupted) active.clear()
            interrupted = false
            setGain(1f)
        }
        if (active.isEmpty()) {
            noisyReceiver?.let { player.source.context.unregisterReceiver(it) }
            noisyReceiver = null
        }
    }

    private fun pauseAll(temporary: Boolean = false) {
        // Cancel autoPlay on a node still preparing. It must not start on the speaker
        // after an unplug or join a later resume of the already playing sounds.
        for (player in players) {
            if (player is SpatialAudioPlayer && player !in active) player.pause()
        }
        if (temporary) interrupted = true
        active.toList().forEach { it.pause(resumeOnGain = temporary) }
    }

    private fun setGain(gain: Float) {
        if (volumeMultiplier == gain) return
        volumeMultiplier = gain
        active.forEach { refreshPlayer(it) }
    }

    // One listener per grant. A callback queued before abandon must not affect a later play().
    @Suppress("DEPRECATION")
    private class Focus(private val manager: AudioManager) : AudioManager.OnAudioFocusChangeListener {
        private val request = if (Build.VERSION.SDK_INT >= 26) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(spatialAudioAttributes)
                .setOnAudioFocusChangeListener(this)
                .build()
        } else null

        fun acquire(): Boolean {
            val result = if (Build.VERSION.SDK_INT >= 26) {
                manager.requestAudioFocus(checkNotNull(request))
            } else {
                manager.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
            return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        fun abandon() {
            if (Build.VERSION.SDK_INT >= 26) manager.abandonAudioFocusRequest(checkNotNull(request))
            else manager.abandonAudioFocus(this)
        }

        override fun onAudioFocusChange(change: Int) {
            if (focus !== this) return
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> pauseAll()
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pauseAll(temporary = true)
                // Android 8+ usually ducks automatically. Only scale the channels on a callback.
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setGain(0.2f)
                AudioManager.AUDIOFOCUS_GAIN -> {
                    setGain(1f)
                    if (interrupted) {
                        interrupted = false
                        active.toList().forEach { it.play() }
                    }
                }
            }
        }
    }

    /** Test hook: back to no player and the initial listener pose. */
    internal fun resetForTest() {
        pauseAll()
        players.clear()
        listenerPosition = Position(x = 0f)
        listenerRight = Position(x = 1f)
    }
}

internal val spatialAudioAttributes: AudioAttributes by lazy {
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
}

/**
 * Left and right gain, in 0..1, of a source heard from the listener pose. The equal-power law keeps the
 * loudness constant as the source sweeps across the stereo field.
 */
internal fun panLR(
    sourcePosition: Position,
    listenerPosition: Position,
    listenerRight: Position
): Pair<Float, Float> {
    val toSource = sourcePosition - listenerPosition
    if (length(toSource) < 1e-4f) return 0.5f to 0.5f  // source on top of listener
    // -1 = full left, 1 = full right.
    val pan = dot(normalize(toSource), listenerRight).coerceIn(-1f, 1f)
    val angle = (pan + 1f) * PI.toFloat() / 4f  // [-1, 1] → [0, π/2]
    return cos(angle) to sin(angle)
}

/**
 * The listener's right vector, `normalize(forward × up)`, or `+X` when [forward] and [up] are parallel. The
 * input need not be unit-length.
 */
internal fun rightFromForwardUp(forward: Position, up: Position): Position {
    val right = cross(forward, up)
    return if (length(right) < 1e-4f) Position(x = 1f) else normalize(right)
}
