package io.github.sceneview.ar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.android.filament.Engine
import io.github.sceneview.managers.getAllChildren
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Follows a placed object on every camera frame, for the two things it cannot know when it is
 * composed ([#5272](https://github.com/sceneview/sceneview/issues/5272)):
 *
 * - **Is there anything to see yet?** [content] can be composed before its model has loaded. Until
 *   something in it draws ([drawsSomething]), its entrance, shadow, ring and dimension marks wait
 *   ([AutoPlacementState.isContentPending]). `null` for content that draws at once.
 * - **Is the phone too close to it, or inside?** See [PlacementProximity].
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
    val bounds by rememberUpdatedState(remember(corners) { corners?.let(::PlacementBounds) })
    DisposableEffect(engine, state, frame, content) {
        val probe: (Position) -> Unit = { camera ->
            // Once it has drawn it is there: content may stop drawing at an opacity of 0.
            if (state.isContentPending && content?.drawsSomething(engine) != false) {
                state.isContentPending = false
            }
            bounds?.let { box ->
                val scale = frame.worldScale.x
                val hideDistance = PlacementProximity.hideDistance(box, scale)
                state.isCameraTooClose = hideDistance > 0f && PlacementProximity.isTooClose(
                    state.isCameraTooClose, box.gap(frame.getLocalPosition(camera)) * scale, hideDistance,
                )
            }
        }
        state.contentProbe = probe
        state.isContentPending = content != null && !content.drawsSomething(engine)
        onDispose {
            if (state.contentProbe === probe) {
                state.contentProbe = null
                state.isContentPending = false
                state.isCameraTooClose = false
            }
        }
    }
}

/**
 * The object's visibility: `1`, down to `0` while the phone is too close. An object in the hand
 * stays: dragged towards the phone, it must not vanish from under the finger.
 */
@Composable
internal fun animatePlacementPresence(state: AutoPlacementState): State<Float> = animateFloatAsState(
    targetValue = if (state.isCameraTooClose && state.hidesWhenTooClose && !state.isAdjusting) 0f else 1f,
    animationSpec = tween(PlacementProximity.FADE_MS, easing = LinearEasing),
    label = "placementPresence",
)

/**
 * `false` only while this content is known to be empty: nothing but plain [Node]s, which group
 * others, without a renderable or a light on them or on an entity the app attached to one.
 *
 * Any other node class counts from the start. It may draw with entities of its own that no one
 * else can see, as `SplatNode` does with its batches, and an object taken for a loading one stays
 * small and without its shadow for good.
 */
internal fun Node.drawsSomething(engine: Engine): Boolean =
    isMoreThanAGroup() || (engine.transformManager.getAllChildren(transformInstance) + entity).any {
        engine.renderableManager.hasComponent(it) || engine.lightManager.hasComponent(it)
    }

private fun Node.isMoreThanAGroup(): Boolean =
    javaClass != Node::class.java || childNodes.any { it.isMoreThanAGroup() }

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
    fun hideDistance(bounds: PlacementBounds, scale: Float = 1f): Float {
        val (x, y, z) = (bounds.max - bounds.min) * scale
        if (minOf(x, z) >= WALK_IN_WIDTH_M && y >= WALK_IN_HEIGHT_M) return 0f
        return minOf(HIDE_M, HIDE_FRACTION * maxOf(x, y, z))
    }

    fun isTooClose(wasTooClose: Boolean, gap: Float, hideDistance: Float): Boolean =
        hideDistance > 0f && gap < if (wasTooClose) hideDistance * RETURN_FACTOR else hideDistance
}

/** The box around a placed object's corners, computed once per object. */
internal class PlacementBounds(corners: List<Position>) {
    val min = Position(corners.minOf { it.x }, corners.minOf { it.y }, corners.minOf { it.z })
    val max = Position(corners.maxOf { it.x }, corners.maxOf { it.y }, corners.maxOf { it.z })

    /** Distance from [point] to the box; `0` inside it. */
    fun gap(point: Position): Float {
        val x = max(0f, max(min.x - point.x, point.x - max.x))
        val y = max(0f, max(min.y - point.y, point.y - max.y))
        val z = max(0f, max(min.z - point.z, point.z - max.z))
        return sqrt(x * x + y * y + z * z)
    }
}
