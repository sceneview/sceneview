package io.github.sceneview.animation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.addInternalFrameStep

/**
 * Observable animation state for a [ModelNode], created by [rememberModelAnimationState].
 *
 * ```kotlin
 * val animState = rememberModelAnimationState(modelNode)
 *
 * Text("Animation: ${animState.currentAnimationName ?: "None"}")
 * Text("Progress: ${(animState.progress * 100).toInt()}%")
 * LinearProgressIndicator(progress = animState.progress)
 * ```
 */
@ExperimentalSceneViewApi
class ModelAnimationState internal constructor(
    private val modelNode: ModelNode
) {
    /** Number of animations currently playing. */
    var playingAnimationCount: Int by mutableIntStateOf(0)
        private set

    /** Index of the first currently playing animation, or -1 if none. */
    var currentAnimationIndex: Int by mutableIntStateOf(-1)
        private set

    /** Name of the first currently playing animation, or null. */
    var currentAnimationName: String? by mutableStateOf(null)
        private set

    /** Position in the first clip [0, 1]. Decreases during reverse playback. */
    var progress: Float by mutableFloatStateOf(0f)
        private set

    /** Whether any animation is currently playing. */
    var isPlaying: Boolean by mutableStateOf(false)
        private set

    private var previousAnimation: ModelNode.PlayingAnimation? = null

    /** Reads the state of the [ModelNode]. [rememberModelAnimationState] calls it every frame. */
    internal fun update(frameTimeNanos: Long) {
        // The animator of a destroyed model points at freed memory: reading from it is a native crash,
        // which `runCatching` does not catch. Nothing plays any more.
        val playing = if (modelNode.isModelDestroyed) emptyMap() else modelNode.playback
        val current = playing.entries.firstOrNull()
        playingAnimationCount = playing.size
        isPlaying = current != null
        currentAnimationIndex = current?.key ?: -1
        currentAnimationName = current?.let { (index, _) ->
            runCatching { modelNode.animator.getAnimationName(index) }.getOrNull()
        }
        // A paused clip keeps its last frame. A fresh play at the same index starts at zero.
        if (current == null) {
            progress = 0f
        } else if (current.value !== previousAnimation || current.value.speed != 0f) {
            progress = progressOf(current.key, current.value, frameTimeNanos)
        }
        previousAnimation = current?.value
    }

    private fun progressOf(index: Int, animation: ModelNode.PlayingAnimation, frameTimeNanos: Long): Float {
        val duration = modelNode.animator.getAnimationDuration(index)
        if (duration <= 0f) return 0f
        return (animation.timeAt(frameTimeNanos, duration) / duration).toFloat()
    }
}

/**
 * Creates and remembers a [ModelAnimationState] that follows the animations of [modelNode], every frame.
 */
@ExperimentalSceneViewApi
@Composable
fun rememberModelAnimationState(modelNode: ModelNode): ModelAnimationState {
    val state = remember(modelNode) { ModelAnimationState(modelNode) }

    // `internalOnFrame`: the public `onFrame` belongs to the caller, and would keep the scene rendering.
    DisposableEffect(modelNode) {
        // A paused scene may have no next frame on which to show the held pose.
        state.update(System.nanoTime())
        // Added beside whatever else steps this node (a `PhysicsNode`), in either leaving order.
        val removeStep = modelNode.addInternalFrameStep { frameTimeNanos -> state.update(frameTimeNanos) }
        onDispose { removeStep() }
    }

    return state
}
