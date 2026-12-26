package io.github.sceneview.ar.node

import android.view.MotionEvent
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.StreetscapeGeometry
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.MAX_DRAG_DISTANCE_M
import io.github.sceneview.ar.SEAM_FLOOR_TOLERANCE_M
import io.github.sceneview.ar.UsableSurfacePolicy
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.isVertical
import io.github.sceneview.ar.isWallPlacementHit
import io.github.sceneview.ar.standsOnFloor
import io.github.sceneview.ar.trackedFloorY
import kotlin.math.abs

/** What [PoseNode.moveHitTest] answers by default. */
internal fun PoseNode.surfaceUnderFinger(frame: Frame, event: MotionEvent): HitResult? {
    // Depth enabled solely for discovery marks must not change the default drag target.
    val planeOnly = (session as? ARSession)?.planeOnlyDepth == true
    return dragSurface(
        hits = frame.hitTest(event).filter { !planeOnly || it.trackable !is DepthPoint },
        pose = pose,
        cameraY = frame.camera.pose.ty(),
        planes = { session?.getAllTrackables(Plane::class.java).orEmpty() },
    )
}

/**
 * Among the [hits] under the finger, nearest first, the one a drag puts the node on.
 *
 * It is not simply the first. ARCore extends every plane past its edges: a finger on the floor in
 * front of a bed meets the level of the mattress first, in mid-air, and the object would hang there.
 * A feature point is no surface either, only a detail of the picture: on the floor give or take
 * 10 cm, or on a curtain.
 *
 * @param pose the node, before this move.
 * @param planes every plane of the session. Read only when the finger is on no detected surface.
 * @return `null` when there is nothing to stand on: the node waits where it is.
 */
internal fun dragSurface(
    hits: List<HitResult>,
    pose: Pose,
    cameraY: Float,
    planes: () -> Collection<Plane>,
): HitResult? {
    // Real furniture counts: the node goes up on a table and comes down again.
    hits.firstOrNull { it.isOnDetectedSurface() }?.let { return it }
    // ARCore grows a wall slowly, and the wall goes on around the patch it knows.
    val isOnWall = abs(pose.getTransformedAxis(1, 1f)[1]) <= UsableSurfacePolicy.WALL_DEPTH_NORMAL_MAX_Y
    if (isOnWall) hits.firstOrNull { isWallPlacementHit(it) }?.let { return it }
    val tracked = planes().filter { it.isInUse() }
    // No plane there: the app put the node on a depth point, in mid-air, or looks for no plane.
    if (tracked.none { if (isOnWall) it.type.isVertical() else it.isLevelWith(pose) }) {
        return hits.firstOrNull { it.trackable !is Plane && it.trackable.trackingState == TrackingState.TRACKING }
    }
    // The floor goes on past its edges too. A table does not.
    if (isOnWall || !standsOnFloor(pose.ty(), trackedFloorY(tracked), cameraY)) return null
    return hits.firstOrNull {
        val plane = it.trackable as? Plane
        plane != null && plane.isInUse() && plane.isLevelWith(pose) && it.distance <= MAX_DRAG_DISTANCE_M
    }
}

private fun HitResult.isOnDetectedSurface(): Boolean = when (val trackable = trackable) {
    is Plane -> trackable.isInUse() && trackable.isPoseInPolygon(hitPose)
    is StreetscapeGeometry -> trackable.trackingState == TrackingState.TRACKING
    else -> false
}

private fun Plane.isInUse() = trackingState == TrackingState.TRACKING && subsumedBy == null

private fun Plane.isLevelWith(pose: Pose) = type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
    abs(centerPose.ty() - pose.ty()) <= SEAM_FLOOR_TOLERANCE_M
