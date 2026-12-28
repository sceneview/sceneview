package io.github.sceneview.ar

import android.view.MotionEvent
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.HitResult as ARHitResult
import com.google.ar.core.Plane
import io.github.sceneview.SceneTap
import io.github.sceneview.SceneTapEffect
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.collision.HitResult as NodeHit
import io.github.sceneview.gesture.GestureDetector
import io.github.sceneview.rememberTapAction

/**
 * A confirmed tap in [ARSceneView]. Only a visible, touchable virtual [node] at finger down blocks
 * the plane behind it. Otherwise [planeHit] is the nearest tracked plane inside its polygon within
 * five meters, if any.
 * A feature point, depth point or instant placement estimate never counts as a plane.
 *
 * `hit.plane?.type == Plane.Type.HORIZONTAL_UPWARD_FACING` is a floor or a table. An object
 * anchored on a wall lies along it: to offer no wall at all, set
 * `planeFindingMode = Config.PlaneFindingMode.HORIZONTAL`.
 *
 * Use [planeHit] and [plane] during the callback only. Keep an anchor or [worldPosition] afterwards.
 */
class ARTap internal constructor(
    x: Float,
    y: Float,
    hit: NodeHit?,
    val planeHit: ARHitResult?,
    val plane: Plane?,
) : SceneTap(x, y, hit?.node, hit?.getWorldPosition() ?: planeHit?.hitPose?.position) {
    /**
     * Anchor the plane under the finger. Returns null on a virtual node, a miss, or if ARCore
     * cannot create the anchor. Call once during `onTap`. Give the result to `AnchorNode` or
     * detach it yourself.
     */
    fun createAnchorOrNull(): Anchor? = planeHit?.createAnchorOrNull()
}

@Composable
internal fun ARTapEffect(
    detector: GestureDetector,
    lifecycle: Lifecycle,
    session: () -> ARSession?,
    onTap: ((ARTap) -> Unit)?,
    onPlaneTap: ((ARHitResult, Plane) -> Unit)?,
) {
    val tap = rememberTapAction(onTap)
    val planeTap = rememberTapAction(onPlaneTap)
    SceneTapEffect(
        detector, lifecycle,
        session = { session()?.takeUnless { it.isClosed }?.tapSession },
        onTap = if (tap == null && planeTap == null) null else { down, hit, isCurrent ->
            if (tap?.value != null || planeTap?.value != null) {
                dispatchARTap(down, hit, session()?.frame, tap?.value) { result, plane ->
                    // onTap itself can pause the scene or remove the placement action.
                    if (isCurrent()) planeTap?.value?.invoke(result, plane)
                }
            }
        },
    )
}

/** One hit test at confirmation, shared by both callbacks. Never retain a frame across updates. */
internal fun dispatchARTap(
    down: MotionEvent,
    hit: NodeHit?,
    frame: Frame?,
    onTap: ((ARTap) -> Unit)?,
    onPlaneTap: ((ARHitResult, Plane) -> Unit)?,
) = arSessionGuarded("onTap", Unit) {
    val planeHit = if (hit == null && frame != null) {
        placementHit(frame, down.x, down.y, instantPlacement = false)
    } else null
    // Resolve the trackable before handing control to application code.
    val plane = planeHit?.trackable as? Plane
    onTap?.invoke(ARTap(down.x, down.y, hit, planeHit, plane))
    if (plane != null && planeHit != null) onPlaneTap?.invoke(planeHit, plane)
}
