package io.github.sceneview.ar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import com.google.android.filament.Engine
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Follows a placed object on every camera frame, for the two things it cannot know when it is
 * composed ([#5272](https://github.com/sceneview/sceneview/issues/5272)):
 *
 * - **Is there anything to see yet?** [content] can be composed before its model has loaded. Until
 *   something in it draws, its shadow, ring and dimension marks wait
 *   ([AutoPlacementState.isContentPending]). `null` for content that draws at once.
 * - **Is the phone inside it?** See [PlacementProximity].
 *
 * @param corners the object's bounds in the frame of [frame], or `null` when unknown.
 */
@Composable
internal fun PlacementProbe(
    engine: Engine,
    state: AutoPlacementState,
    frame: Node,
    corners: List<Position>?,
    content: Node? = null,
) {
    val currentCorners by rememberUpdatedState(corners)
    DisposableEffect(engine, state, frame, content) {
        val probe: (Position) -> Unit = { camera ->
            // Once it has drawn it is there: content may stop drawing at an opacity of 0.
            if (state.isContentPending && content?.drawsSomething(engine) != false) {
                state.isContentPending = false
            }
            val bounds = currentCorners
            if (bounds != null) {
                val scale = frame.worldScale.x
                val gap = PlacementProximity.gap(frame.getLocalPosition(camera), bounds) * scale
                state.isCameraInside = PlacementProximity.isInside(
                    state.isCameraInside, gap, PlacementProximity.hideDistance(bounds, scale),
                )
            }
        }
        state.contentProbe = probe
        state.isContentPending = content != null && !content.drawsSomething(engine)
        onDispose {
            if (state.contentProbe === probe) {
                state.contentProbe = null
                state.isContentPending = false
                state.isCameraInside = false
            }
        }
    }
}

/** The object's visibility: `1`, down to `0` while the phone is inside it. */
@Composable
internal fun animatePlacementPresence(state: AutoPlacementState): State<Float> = animateFloatAsState(
    targetValue = if (state.isCameraInside && state.hidesWhenInside) 0f else 1f,
    animationSpec = tween(PlacementProximity.FADE_MS, easing = LinearEasing),
    label = "placementPresence",
)

/** A renderable or a light anywhere below: what a loading model does not have yet. */
private fun Node.drawsSomething(engine: Engine): Boolean =
    engine.renderableManager.hasComponent(entity) || engine.lightManager.hasComponent(entity) ||
        childNodes.any { it.drawsSomething(engine) }

/**
 * When the phone walks into the object, its back faces fill the screen: the object gives way, and
 * comes back once the phone has clearly left. Pure, pinned in `PlacementPresenceTest`.
 */
internal object PlacementProximity {
    /** A piece of furniture hides when the camera comes this close to its bounds, metres. */
    const val HIDE_M = 0.15f

    /** A small object may be looked at from closer: this fraction of its longest side. */
    const val HIDE_FRACTION = 0.3f

    /** It returns at this multiple of the distance it hid at, so it never flickers at the limit. */
    const val RETURN_FACTOR = 2f

    const val FADE_MS = 150

    /** A person fits in an object at least this wide, deep and tall, metres: a car, a room. */
    const val WALK_IN_WIDTH_M = 1.5f
    const val WALK_IN_HEIGHT_M = 1.2f

    /** Metres; `0` for an object made to be entered, which never hides. */
    fun hideDistance(corners: List<Position>, scale: Float = 1f): Float {
        val x = corners.extent { it.x } * scale
        val y = corners.extent { it.y } * scale
        val z = corners.extent { it.z } * scale
        if (minOf(x, z) >= WALK_IN_WIDTH_M && y >= WALK_IN_HEIGHT_M) return 0f
        return minOf(HIDE_M, HIDE_FRACTION * maxOf(x, y, z))
    }

    /** Distance from [camera] to the box around [corners]; `0` inside it. */
    fun gap(camera: Position, corners: List<Position>): Float {
        fun axis(value: Float, of: (Position) -> Float): Float =
            max(0f, max(corners.minOf(of) - value, value - corners.maxOf(of)))
        val x = axis(camera.x) { it.x }
        val y = axis(camera.y) { it.y }
        val z = axis(camera.z) { it.z }
        return sqrt(x * x + y * y + z * z)
    }

    fun isInside(wasInside: Boolean, gap: Float, hideDistance: Float): Boolean =
        hideDistance > 0f && gap < if (wasInside) hideDistance * RETURN_FACTOR else hideDistance

    private inline fun List<Position>.extent(of: (Position) -> Float) = maxOf(of) - minOf(of)
}
