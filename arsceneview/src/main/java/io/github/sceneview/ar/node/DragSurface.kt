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
import io.github.sceneview.ar.outsidePolygonDistance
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
    val isOnWall = abs(pose.getTransformedAxis(1, 1f)[1]) <= UsableSurfacePolicy.WALL_DEPTH_NORMAL_MAX_Y
    // Real furniture counts: the node goes up on a table and comes down again.
    hits.firstOrNull { it.isOnDetectedSurface() }?.let { surface ->
        // A lamp in front of the wall does not take a frame off it.
        val slidesOnWall = isOnWall && (surface.trackable as? Plane)?.type?.isVertical() == true
        return if (slidesOnWall) surface else hits.depthInFrontOf(surface) ?: surface
    }
    // ARCore grows a wall slowly, and the wall goes on around the patch it knows.
    if (isOnWall) hits.firstOrNull { isWallPlacementHit(it) }?.let { return it }
    val tracked = planes().filter { it.isInUse() }
    val support = tracked.filter { if (isOnWall) it.type.isVertical() else it.isLevelWith(pose) }
    // No plane there: the app put the node on a depth point, in mid-air, or looks for no plane.
    if (support.isEmpty()) return hits.firstOrNull { it.trackable !is Plane && it.isTracking() }
    if (isOnWall) return null
    // The floor goes on past its edges too.
    if (standsOnFloor(pose.ty(), trackedFloorY(tracked), cameraY)) {
        hits.firstOrNull {
            val plane = it.trackable as? Plane
            plane != null && plane.isInUse() && plane.isLevelWith(pose) && it.distance <= MAX_DRAG_DISTANCE_M
        }?.let { return hits.depthInFrontOf(it) ?: it }
    }
    // A table, only where ARCore sees something at its height: next to it, there is nothing.
    return hits.firstOrNull { hit -> support.any { hit.continues(it) } }
}

private fun HitResult.isTracking() = trackable.trackingState == TrackingState.TRACKING

private fun HitResult.isOnDetectedSurface(): Boolean = when (val trackable = trackable) {
    is Plane -> trackable.isInUse() && trackable.isPoseInPolygon(hitPose)
    is StreetscapeGeometry -> isTracking()
    else -> false
}

/**
 * What the finger is really on, when that is not the plane of [surface]: the depth shows a bed that
 * has no plane yet, and the node must not go under it, on the floor ARCore knows there.
 */
private fun List<HitResult>.depthInFrontOf(surface: HitResult): HitResult? {
    val plane = surface.trackable as? Plane ?: return null
    return takeWhile { it !== surface }.firstOrNull {
        it.trackable is DepthPoint && it.isTracking() &&
            abs(plane.centerPose.inverse().transformPoint(it.hitPose.translation)[1]) > SEAM_FLOOR_TOLERANCE_M
    }
}

/**
 * A point that shows [plane], a tabletop, going on past its edges: at its height, facing up, and no
 * further than a wall goes on. The wall across the room has points at the height of the table too.
 */
private fun HitResult.continues(plane: Plane): Boolean =
    trackable !is Plane && isTracking() && plane.isLevelWith(hitPose) &&
        hitPose.getTransformedAxis(1, 1f)[1] >= FACES_UP_MIN_Y &&
        plane.outsidePolygonDistance(hitPose) <= UsableSurfacePolicy.WALL_POLYGON_TOLERANCE_M

/** Up to 45 degrees: depth is rough at the edge of a table. */
private const val FACES_UP_MIN_Y = 0.7f

private fun Plane.isInUse() = trackingState == TrackingState.TRACKING && subsumedBy == null

private fun Plane.isLevelWith(pose: Pose) = type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
    abs(centerPose.ty() - pose.ty()) <= SEAM_FLOOR_TOLERANCE_M
