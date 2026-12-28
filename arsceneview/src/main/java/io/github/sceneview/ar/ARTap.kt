package io.github.sceneview.ar

import android.view.MotionEvent
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.HitResult as ARHitResult
import com.google.ar.core.Plane
import io.github.sceneview.SceneTap
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.collision.HitResult as NodeHit

/**
 * A confirmed tap in [ARSceneView]. A virtual [node] blocks the plane behind it. Only a tap beside it
 * can have a [planeHit], the nearest tracked plane inside its polygon within five metres.
 * A feature point, depth point or instant placement estimate never counts as a plane.
 *
 * Use [planeHit] and [plane] during the callback only. Keep an anchor or [worldPosition] afterwards.
 */
class ARTap internal constructor(
    x: Float,
    y: Float,
    hit: NodeHit?,
    val planeHit: ARHitResult?,
) : SceneTap(x, y, hit?.node, hit?.getWorldPosition() ?: planeHit?.hitPose?.position) {
    /**
     * The plane of [planeHit]. `hit.plane?.type == Plane.Type.HORIZONTAL_UPWARD_FACING` is a floor
     * or a table. An object anchored on a wall lies along it: to offer no wall at all, set
     * `planeFindingMode = Config.PlaneFindingMode.HORIZONTAL`.
     */
    val plane: Plane? get() = planeHit?.trackable as? Plane

    /**
     * Anchor the plane under the finger. Returns null on a virtual node, a miss, or if ARCore
     * cannot create the anchor. Call once during `onTap`. Give the result to `AnchorNode` or
     * detach it yourself.
     */
    fun createAnchorOrNull(): Anchor? = planeHit?.createAnchorOrNull()
}

/** One hit test at confirmation, shared by both callbacks. Never retain a frame across updates. */
internal fun dispatchARTap(
    down: MotionEvent,
    hit: NodeHit?,
    frame: Frame?,
    onTap: ((ARTap) -> Unit)?,
    onTapOnPlane: ((ARHitResult, Plane) -> Unit)?,
) = arSessionGuarded("onTap", Unit) {
    val planeHit = if (hit == null && frame != null) {
        placementHit(frame, down.x, down.y, instantPlacement = false)
    } else null
    // Resolve the trackable before handing control to application code.
    val plane = if (onTapOnPlane != null) planeHit?.trackable as? Plane else null
    onTap?.invoke(ARTap(down.x, down.y, hit, planeHit))
    if (plane != null && planeHit != null) onTapOnPlane?.invoke(planeHit, plane)
}
