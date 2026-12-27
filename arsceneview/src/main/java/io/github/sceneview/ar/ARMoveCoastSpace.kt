package io.github.sceneview.ar

import com.google.android.filament.View
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.length
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.node.PoseNode
import io.github.sceneview.gesture.MoveCoastSpace
import io.github.sceneview.math.Position
import io.github.sceneview.node.Node
import io.github.sceneview.utils.screenToRay
import io.github.sceneview.utils.worldToScreen
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * An AR drag coasts along the surface it was dragged on, in world space: the phone moving
 * mid-coast no longer drags the object with the camera.
 *
 * The last accepted hit fixes the surface normal. For a detected plane we also keep the
 * support and the grab offset. A new hit test could choose the floor behind a table.
 * The node still gets the projected pointer and can veto the move in `onMove`. A feature
 * point without a normal and any owner other than a [PoseNode] keep the screen-space coast.
 */
internal class ARMoveCoastSpace(private val view: View) : MoveCoastSpace {

    // The view outlives a drag. Do not retain its node or ARCore session between gestures.
    private var coast: PlaneCoast? = null

    override fun release(owner: Node, x: Float, y: Float): MoveCoastSpace.Surface? {
        coast = null
        val node = owner as? PoseNode ?: return null
        // A feature point with no estimated normal has a Y axis that only points up the world,
        // not out of the surface: there is no plane to slide along.
        val point = node.lastMoveTrackable as? Point
        if (point?.orientationMode == Point.OrientationMode.INITIALIZED_TO_IDENTITY) return null
        val surface = runCatching { surfaceAt(node.pose, x, y) }.getOrNull()
        val plane = node.movePlane ?: return surface
        coast = PlaneCoast(node, plane, surface?.origin)
        // A known plane seen edge-on cannot safely fall back to an unrestricted screen drag.
        return surface ?: MoveCoastSpace.Surface(node.pose.position, Position(), Position())
    }

    private fun surfaceAt(pose: Pose, x: Float, y: Float): MoveCoastSpace.Surface? {
        val onPlane = pose.position
        val normal = pose.getTransformedAxis(1, 1f).let { Position(it[0], it[1], it[2]) }
        fun onSurface(sx: Float, sy: Float): Position? {
            val ray = view.screenToRay(sx, sy) ?: return null
            return rayPlane(ray.origin, ray.direction, onPlane, normal)
        }
        val origin = onSurface(x, y) ?: return null
        val alongX = onSurface(x + PROBE_PX, y) ?: return null
        val alongY = onSurface(x, y + PROBE_PX) ?: return null
        return surfaceOf(origin, alongX, alongY)
    }

    override fun toScreen(position: Position): Float2? {
        val slide = coast ?: return project(position)
        return arSessionGuarded("AR drag coast", null) { slide.step(position) }
    }

    private fun project(position: Position): Float2? {
        val screen = view.worldToScreen(position) ?: return null
        val viewport = view.viewport
        return screen.takeIf {
            it.x in 0f..viewport.width.toFloat() && it.y in 0f..viewport.height.toFloat()
        }
    }

    /** Move the contact point by the finger's displacement, even for an off-center grab. */
    private inner class PlaneCoast(node: PoseNode, plane: Plane, origin: Position?) {
        private val owner = WeakReference(node)
        private val support = WeakReference(plane)
        private val release = node.pose
        private val offset = origin?.let { release.position - it }

        fun step(position: Position): Float2? {
            val node = owner.get() ?: return null
            val plane = support.get() ?: return null
            val grab = offset ?: return null
            if (node.frame == null || node.movePlane !== plane ||
                node.cameraTrackingState != TrackingState.TRACKING ||
                plane.trackingState != TrackingState.TRACKING || plane.subsumedBy != null ||
                !plane.isPoseInPolygon(node.pose)
            ) return null
            val target = position + grab
            val y = if (plane.type == Plane.Type.VERTICAL) target.y else release.ty()
            var next = Pose(floatArrayOf(target.x, y, target.z), release.rotationQuaternion)
            val edge = !plane.isPoseInPolygon(next)
            if (edge) {
                // Bisect only the crossing step. Stop within 1/1024 of that step on the inside.
                var inside = node.pose
                repeat(10) {
                    val mid = Pose.makeInterpolated(inside, next, 0.5f)
                    if (plane.isPoseInPolygon(mid)) inside = mid else next = mid
                }
                next = inside
            }
            val screen = project(next.position - grab) ?: return null
            node.coastStep = PoseNode.CoastStep(next, edge)
            return screen
        }
    }

    companion object {
        /** The screen offset the release maps to the surface, along x and along y. */
        const val PROBE_PX = 8f

        /**
         * Past this, one pixel is too much floor — a surface seen almost edge-on: the coast would
         * shoot to the horizon. Stop on a detected plane, otherwise keep the screen-space coast.
         */
        const val MAX_METERS_PER_PX = 0.05f

        /**
         * Where the ray from [origin] along [direction] meets the plane through [point] with
         * [normal], or `null` when it runs parallel to it or meets it behind the camera.
         */
        fun rayPlane(origin: Position, direction: Position, point: Position, normal: Position): Position? {
            val facing = direction.x * normal.x + direction.y * normal.y + direction.z * normal.z
            if (abs(facing) < 1e-6f) return null
            val toPlane = (point.x - origin.x) * normal.x +
                (point.y - origin.y) * normal.y +
                (point.z - origin.z) * normal.z
            val t = toPlane / facing
            if (t <= 0f || !t.isFinite()) return null
            return origin + direction * t
        }

        /** The release surface from the release point and its two [PROBE_PX] neighbours. */
        fun surfaceOf(origin: Position, alongX: Position, alongY: Position): MoveCoastSpace.Surface? {
            val perPixelX = (alongX - origin) / PROBE_PX
            val perPixelY = (alongY - origin) / PROBE_PX
            if (length(perPixelX) > MAX_METERS_PER_PX || length(perPixelY) > MAX_METERS_PER_PX) {
                return null
            }
            return MoveCoastSpace.Surface(origin, perPixelX, perPixelY)
        }
    }
}
