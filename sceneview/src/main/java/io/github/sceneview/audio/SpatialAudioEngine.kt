package io.github.sceneview.audio

import androidx.annotation.MainThread
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.node.Node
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

/** One listener per scene. A camera move never changes the mix in a neighboring view. */
internal class SpatialAudioEngine {
    private val players = mutableListOf<AudioListenerTarget>()
    private var listenerPosition = Position()
    private var listenerRight = Position(x = 1f)
    private var lastTransform: Transform? = null
    private var manual = false
    private var anchor: Node? = null
    private var fixedPosition: Position? = null
    var camera: Node? = null
        set(value) {
            field = value
            // A manual pose may arrive while the scene's first asset is still loading.
            if (value != null) live.add(this) else if (players.isEmpty()) live.remove(this)
            updateListener()
        }

    internal val registeredPlayerCount: Int get() = players.size

    @MainThread
    fun register(player: AudioListenerTarget) {
        if (player in players) return
        // The first sample can play before the first frame, even in a parked scene.
        sampleListener()
        players.add(player)
        live.add(this)
        refreshPlayer(player)
    }

    @MainThread
    fun unregister(player: AudioListenerTarget) {
        players.remove(player)
        if (players.isEmpty() && camera == null) live.remove(this)
    }

    @MainThread
    fun follow(anchor: Node? = null, position: Position? = null) {
        this.anchor = anchor
        fixedPosition = position
        manual = false
        lastTransform = null
        updateListener()
    }

    /** After the orbit, flight or AR camera has moved. No transform read for a silent scene. */
    @MainThread
    fun updateListener() {
        if (players.isNotEmpty()) sampleListener()
    }

    private fun sampleListener() {
        if (manual) return
        val node = anchor?.takeUnless { it.isDestroyed } ?: camera ?: return
        if (node.isDestroyed) return
        val transform = node.worldTransform
        if (transform === lastTransform) return
        lastTransform = transform
        val right = rightFromForwardUp(-transform.z.xyz, transform.y.xyz)
        setListenerPose(fixedPosition ?: node.worldPosition, right)
    }

    @MainThread
    fun setListenerPose(position: Position, right: Position) {
        listenerPosition = position
        listenerRight = right
        for (i in players.indices) refreshPlayer(players[i])
    }

    @MainThread
    fun refreshPlayer(player: AudioListenerTarget) {
        player.updateFromListener(listenerPosition, listenerRight)
    }

    companion object {
        // Only the original, process-wide setter needs to reach other scenes.
        private val live = mutableSetOf<SpatialAudioEngine>()

        fun setManualPose(position: Position, right: Position) {
            for (scene in live) {
                scene.manual = true
                scene.setListenerPose(position, right)
            }
        }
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
