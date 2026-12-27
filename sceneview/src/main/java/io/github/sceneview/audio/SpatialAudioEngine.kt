package io.github.sceneview.audio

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
 * Process-wide registry that keeps every live [SpatialAudioPlayer] in sync with the listener pose.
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

    /** Test hook: back to no player and the initial listener pose. */
    internal fun resetForTest() {
        players.clear()
        listenerPosition = Position(x = 0f)
        listenerRight = Position(x = 1f)
    }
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
