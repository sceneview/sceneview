package io.github.sceneview.ar.scene

import com.google.ar.core.Plane
import com.google.ar.core.Pose
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.dot
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.arcore.yDirection
import kotlin.math.abs

/**
 * One reading of an ARCore plane, or the version of it that is drawn: where it lies and its
 * outline.
 *
 * @property outline Interleaved `[x0, z0, x1, z1, ...]` in the frame of [pose], whose Y axis is
 *   the surface normal. ARCore reports convex outlines.
 */
internal class PlaneSurface(val type: Plane.Type, val pose: Pose, val outline: FloatArray) {
    val center: Float3 = pose.position
    val normal: Float3 = pose.yDirection

    /** Square metres. */
    val area: Float = polygonArea(outline)

    fun worldPoint(index: Int): Float3 {
        val point = pose.transformPoint(floatArrayOf(outline[index * 2], 0f, outline[index * 2 + 1]))
        return Float3(point[0], point[1], point[2])
    }

    val pointCount: Int get() = outline.size / 2

    /** Signed distance of [point] above this surface. */
    fun heightOf(point: Float3): Float = dot(point - center, normal)

    /** [point] dropped on this surface, in the frame of [origin]: `[x, z]`. */
    fun project(point: Float3, origin: Pose, out: FloatArray, at: Int) {
        val onSurface = point - normal * heightOf(point)
        val local = origin.inverse().transformPoint(floatArrayOf(onSurface.x, onSurface.y, onSurface.z))
        out[at] = local[0]
        out[at + 1] = local[2]
    }

    companion object {
        /** Reads [plane] once, so every decision of one update uses the same geometry. */
        fun of(plane: Plane): PlaneSurface {
            val polygon = plane.polygon
            polygon.rewind()
            return PlaneSurface(
                plane.type, plane.centerPose, FloatArray(polygon.limit()).also { polygon.get(it) },
            )
        }
    }
}

/**
 * Draws one floor once ([#5323](https://github.com/sceneview/sceneview/issues/5323),
 * [#5322](https://github.com/sceneview/sceneview/issues/5322)).
 *
 * ARCore often tracks the same floor as two or three planes a few centimetres apart, for as long
 * as it takes to merge them (and it does not always). Each one carries its own field of marks,
 * and because they lie at different heights the camera sees two shifted fields: dots in pairs, at
 * two spacings, floating over each other.
 *
 * Planes of the same type that overlap and lie within [MERGE_HEIGHT_M] of each other are one
 * surface. The largest is its reference; the others are laid flat on it. The pattern is anchored
 * to the world, so their marks then fall exactly on the reference's.
 *
 * Rendering only: hit tests, anchors and `onPlanesChanged` keep ARCore's own planes.
 */
internal class PlaneSurfaceMerger<K : Any> {
    private var references = emptyMap<K, K>()

    /** The surface to draw for each plane of [planes]; an unmerged plane keeps its own. */
    fun merge(planes: Map<K, PlaneSurface>): Map<K, PlaneSurface> {
        val previous = references
        val current = HashMap<K, K>(planes.size)
        val result = LinkedHashMap<K, PlaneSurface>(planes.size)
        // The sitting reference is only replaced by a clearly larger plane: two planes growing
        // side by side must not swap heights at every update.
        val ranked = planes.entries.sortedByDescending { (key, surface) ->
            if (previous[key] == key) surface.area * REFERENCE_ADVANTAGE else surface.area
        }
        for ((key, surface) in ranked) {
            val reference = result.keys.firstNotNullOfOrNull { other ->
                current.getValue(other).takeIf { root ->
                    val limit = if (previous[key] == root) KEEP_HEIGHT_M else MERGE_HEIGHT_M
                    val rootSurface = planes.getValue(root)
                    areLevel(rootSurface, surface, limit) &&
                        overlap(rootSurface, planes.getValue(other), surface)
                }
            }
            current[key] = reference ?: key
            result[key] = if (reference == null) surface else laidOn(planes.getValue(reference), surface)
        }
        // Only a plane that others follow has a seat to defend.
        val followed = current.entries.filter { it.key != it.value }.mapTo(HashSet()) { it.value }
        references = current.filterValues { it in followed }
        return result
    }

    fun clear() {
        references = emptyMap()
    }

    internal companion object {
        /** Two readings of one floor are a few centimetres apart; a step or a tray is more. */
        const val MERGE_HEIGHT_M = 0.06f

        /** A plane already merged stays so a little further, so it does not flicker at the limit. */
        const val KEEP_HEIGHT_M = 0.08f

        const val REFERENCE_ADVANTAGE = 1.5f
        const val MIN_NORMAL_DOT = 0.985f // 10°
    }
}

/** Same kind of surface, same direction, and nowhere further than [limit] from [reference]. */
private fun areLevel(reference: PlaneSurface, surface: PlaneSurface, limit: Float): Boolean =
    reference.type == surface.type &&
        dot(reference.normal, surface.normal) >= PlaneSurfaceMerger.MIN_NORMAL_DOT &&
        (0 until surface.pointCount).all { abs(reference.heightOf(surface.worldPoint(it))) <= limit }

/** [surface] moved onto [reference]: same place in the room, at the reference's height and tilt. */
private fun laidOn(reference: PlaneSurface, surface: PlaneSurface): PlaneSurface {
    val center = surface.center - reference.normal * reference.heightOf(surface.center)
    val pose = Pose(floatArrayOf(center.x, center.y, center.z), reference.pose.rotationQuaternion)
    return PlaneSurface(surface.type, pose, surface.outlineOn(reference, pose))
}

private fun PlaneSurface.outlineOn(reference: PlaneSurface, origin: Pose) =
    FloatArray(outline.size).also { out ->
        for (i in 0 until pointCount) reference.project(worldPoint(i), origin, out, i * 2)
    }

/** Whether two outlines cover common ground once dropped on [reference]. */
private fun overlap(reference: PlaneSurface, first: PlaneSurface, second: PlaneSurface): Boolean =
    convexOverlap(
        first.outlineOn(reference, reference.pose), second.outlineOn(reference, reference.pose),
    )

/** Separating-axis test on two convex outlines `[x0, z0, x1, z1, ...]`; touching is not enough. */
internal fun convexOverlap(first: FloatArray, second: FloatArray): Boolean {
    if (first.size < 6 || second.size < 6) return false
    return !hasSeparatingEdge(first, second) && !hasSeparatingEdge(second, first)
}

private fun hasSeparatingEdge(edges: FloatArray, other: FloatArray): Boolean {
    val count = edges.size / 2
    for (i in 0 until count) {
        val next = (i + 1) % count
        val axisX = edges[next * 2 + 1] - edges[i * 2 + 1]
        val axisZ = edges[i * 2] - edges[next * 2]
        if (axisX == 0f && axisZ == 0f) continue // Repeated point: no direction to test.
        val a = extent(edges, axisX, axisZ)
        val b = extent(other, axisX, axisZ)
        if (a.endInclusive <= b.start || b.endInclusive <= a.start) return true
    }
    return false
}

private fun extent(outline: FloatArray, axisX: Float, axisZ: Float): ClosedFloatingPointRange<Float> {
    var low = Float.POSITIVE_INFINITY
    var high = Float.NEGATIVE_INFINITY
    for (i in 0 until outline.size / 2) {
        val value = outline[i * 2] * axisX + outline[i * 2 + 1] * axisZ
        if (value < low) low = value
        if (value > high) high = value
    }
    return low..high
}

internal fun polygonArea(outline: FloatArray): Float {
    var twice = 0f
    val count = outline.size / 2
    for (i in 0 until count) {
        val next = (i + 1) % count
        twice += outline[i * 2] * outline[next * 2 + 1] - outline[next * 2] * outline[i * 2 + 1]
    }
    return abs(twice) / 2f
}
