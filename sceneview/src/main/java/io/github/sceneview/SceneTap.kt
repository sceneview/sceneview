package io.github.sceneview

import android.view.MotionEvent
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import io.github.sceneview.collision.HitResult
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node

/**
 * One confirmed single tap. [x] and [y] are pixels from the top left of the view where the
 * finger landed. [node] is the nearest visible, touchable node with a collider there, or null
 * on empty space. Hiding a parent hides its children from this pick too. For a larger target,
 * give a plain [Node] a collision shape and leave it visible. It draws no geometry of its own.
 *
 * [worldPosition] is the point on that collision shape in world coordinates. A model's shape is
 * usually a box. For the mesh surface use [SceneScope.ModelNode] with `onPartTap`. In AR, a tap
 * beside a node can also have a world position on a detected plane. A miss has no position.
 * The tap is canceled if the scene pauses or the picked node disappears before confirmation.
 * A callback enabled after finger down starts with the next tap.
 */
open class SceneTap @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX) constructor(
    val x: Float,
    val y: Float,
    val node: Node?,
    val worldPosition: Position?,
) {
    override fun toString() = "${javaClass.simpleName}(x=$x, y=$y, node=${node?.name ?: node}, worldPosition=$worldPosition)"
}

/** A new lambda updates an active action. A new registration cannot claim a pending tap. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun <T : Any> rememberTapAction(callback: T?): State<T?>? {
    if (callback == null) return null
    val action = remember { mutableStateOf<T?>(callback) }
    SideEffect { action.value = callback }
    DisposableEffect(action) { onDispose { action.value = null } }
    return action
}

@Composable
internal fun SceneTapEffect(
    detector: GestureDetector,
    lifecycle: Lifecycle,
    onTap: ((MotionEvent, HitResult?) -> Unit)?,
) {
    val tap = rememberTapAction(onTap)
    SceneTapEffect(detector, lifecycle, { Unit }, if (tap == null) null else { down ->
        { hit, _ -> tap.value?.invoke(down, hit) }
    })
}

/**
 * Register the actions to capture on DOWN. [session] identifies one uninterrupted camera run,
 * or null while paused. Check it even for a scene that only listens for part taps.
 * [onTap] runs on DOWN and returns what to do once the tap is confirmed.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun SceneTapEffect(
    detector: GestureDetector,
    lifecycle: Lifecycle,
    session: () -> Any?,
    onTap: ((down: MotionEvent) -> (HitResult?, isCurrent: () -> Boolean) -> Unit)?,
) {
    val currentSession by rememberUpdatedState(session)
    DisposableEffect(detector, lifecycle) {
        detector.tapSession = null
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                detector.tapSession = GestureDetector.TapSession { currentSession() }
            }

            override fun onPause(owner: LifecycleOwner) {
                detector.tapSession = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            detector.tapSession = null
        }
    }

    // Keep a registration across callback updates. Each pending tap holds its original actions.
    if (onTap != null) {
        SideEffect { detector.onSceneTap = onTap }
        DisposableEffect(detector) {
            onDispose { detector.onSceneTap = null }
        }
    }
}
