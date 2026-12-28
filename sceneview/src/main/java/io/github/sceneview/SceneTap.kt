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
 * finger landed. [node] is the first touchable collider there, or null on empty space.
 *
 * [worldPosition] is the point on that collision shape in world coordinates. A model's shape is
 * usually a box. For the mesh surface use [SceneScope.ModelNode] with `onPartTap`. In AR, a tap
 * beside a node can also have a world position on a detected plane. A miss has no position.
 * A node destroyed before the tap is confirmed, about 300 ms later, cancels it.
 */
open class SceneTap @RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX) constructor(
    val x: Float,
    val y: Float,
    val node: Node?,
    val worldPosition: Position?,
) {
    override fun toString() = "${javaClass.simpleName}(x=$x, y=$y, node=${node?.name ?: node}, worldPosition=$worldPosition)"
}

/** Keep the detector and pending taps across callback changes, but never across a pause. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun SceneTapEffect(
    detector: GestureDetector,
    lifecycle: Lifecycle,
    onTap: (MotionEvent, HitResult?) -> Unit,
) {
    val currentTap by rememberUpdatedState(onTap)
    DisposableEffect(detector, lifecycle) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                val resumedAt = SystemClock.uptimeMillis()
                detector.onSceneTap = { down, hit ->
                    if (down.downTime >= resumedAt) currentTap(down, hit)
                }
            }

            override fun onPause(owner: LifecycleOwner) {
                detector.onSceneTap = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            detector.onSceneTap = null
        }
    }
}
