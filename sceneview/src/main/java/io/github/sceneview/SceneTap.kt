package io.github.sceneview

import android.os.SystemClock
import android.view.MotionEvent
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
 * Pausing the scene or destroying the picked node before confirmation cancels the tap.
 */
open class SceneTap @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX) constructor(
    val x: Float,
    val y: Float,
    val node: Node?,
    val worldPosition: Position?,
) {
    override fun toString() = "${javaClass.simpleName}(x=$x, y=$y, node=${node?.name ?: node}, worldPosition=$worldPosition)"
}

/** Also tracks part taps in scenes that have no scene tap callback. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun SceneTapEffect(
    detector: GestureDetector,
    lifecycle: Lifecycle,
    onTap: ((MotionEvent, HitResult?) -> Unit)?,
) {
    DisposableEffect(detector, lifecycle) {
        detector.tapSession = null
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                detector.tapSession = GestureDetector.TapSession(SystemClock.uptimeMillis())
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

    // Keep a registration across callback updates. Enabling scene taps must not claim a past tap.
    if (onTap != null) {
        val currentTap by rememberUpdatedState(onTap)
        DisposableEffect(detector) {
            detector.onSceneTap = { down, hit -> currentTap(down, hit) }
            onDispose { detector.onSceneTap = null }
        }
    }
}
