package io.github.sceneview.ar.scene

import com.google.ar.core.Plane
import com.google.ar.core.Pose
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.arcore.xDirection
import io.github.sceneview.ar.arcore.yDirection
import io.github.sceneview.ar.arcore.zDirection
import kotlin.math.abs
import kotlin.math.hypot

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
    private val axisX: Float3 = pose.xDirection
    private val axisZ: Float3 = pose.zDirection

    /** Square metres. */
    val area: Float = polygonArea(outline)

    val pointCount = outline.size / 2

    /** The outline in the room, `[x0, y0, z0, ...]`: each decision reads it several times. */
    private val points = FloatArray(pointCount * 3).also { out ->
        for (i in 0 until pointCount) {
            val x = outline[i * 2]
            val z = outline[i * 2 + 1]
            out[i * 3] = center.x + axisX.x * x + axisZ.x * z
            out[i * 3 + 1] = center.y + axisX.y * x + axisZ.y * z
            out[i * 3 + 2] = center.z + axisX.z * x + axisZ.z * z
        }
    }

    /** The outline fits in this distance of [center]. */
    private val radius: Float = (0 until pointCount)
        .maxOfOrNull { hypot(outline[it * 2], outline[it * 2 + 1]) } ?: 0f

    /** Outline point [index] in the room. */
    fun worldPoint(index: Int) = Float3(points[index * 3], points[index * 3 + 1], points[index * 3 + 2])

    /** Signed distance of [point] above this surface. */
    fun heightOf(point: Float3): Float = dot(point - center, normal)

    /** Same kind of surface, same direction, and nowhere further than [limit] from this one. */
    fun isLevelWith(other: PlaneSurface, limit: Float): Boolean {
        if (type != other.type || dot(normal, other.normal) < PlaneSurfaceMerger.MIN_NORMAL_DOT) return false
        val offset = dot(center, normal)
        for (i in 0 until other.pointCount) {
            val height = other.points[i * 3] * normal.x + other.points[i * 3 + 1] * normal.y +
                other.points[i * 3 + 2] * normal.z - offset
            if (abs(height) > limit) return false
        }
        return true
    }

    /** Whether [other] covers common ground once dropped on this surface. */
    fun overlaps(other: PlaneSurface): Boolean =
        length(other.center - center) < radius + other.radius &&
            convexOverlap(outline, other.outlineFrom(this, center))

    /** This surface moved onto [reference]: same place in the room, at its height and tilt. */
    fun laidOn(reference: PlaneSurface): PlaneSurface {
        val origin = center - reference.normal * reference.heightOf(center)
        val pose = Pose(floatArrayOf(origin.x, origin.y, origin.z), reference.pose.rotationQuaternion)
        return PlaneSurface(type, pose, outlineFrom(reference, origin))
    }

    /** Extend this axis-aligned receiver rectangle over an original reading, in the same frame. */
    fun extendedOver(other: PlaneSurface): PlaneSurface {
        var minX = outline[0]
        var minZ = outline[1]
        var maxX = outline[4]
        var maxZ = outline[5]
        other.projectOnto(this, center) { x, z ->
            minX = minOf(minX, x)
            maxX = maxOf(maxX, x)
            minZ = minOf(minZ, z)
            maxZ = maxOf(maxZ, z)
        }
        if (minX == outline[0] && minZ == outline[1] && maxX == outline[4] && maxZ == outline[5]) return this
        return PlaneSurface(type, pose, floatArrayOf(minX, minZ, maxX, minZ, maxX, maxZ, minX, maxZ))
    }

    /** The outline dropped on [reference], along its axes, measured from [origin]. */
    private fun outlineFrom(reference: PlaneSurface, origin: Float3): FloatArray {
        val out = FloatArray(outline.size)
        var i = 0
        projectOnto(reference, origin) { x, z ->
            out[i++] = x
            out[i++] = z
        }
        return out
    }

    private inline fun projectOnto(reference: PlaneSurface, origin: Float3, point: (Float, Float) -> Unit) {
        for (i in 0 until pointCount) {
            val x = points[i * 3] - origin.x
            val y = points[i * 3 + 1] - origin.y
            val z = points[i * 3 + 2] - origin.z
            point(
                x * reference.axisX.x + y * reference.axisX.y + z * reference.axisX.z,
                x * reference.axisZ.x + y * reference.axisZ.y + z * reference.axisZ.z,
            )
        }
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

        /** A rectangle of [width] by [depth] metres centred on [pose]. */
        fun rectangle(type: Plane.Type, pose: Pose, width: Float, depth: Float): PlaneSurface {
            val x = width / 2f
            val z = depth / 2f
            return PlaneSurface(type, pose, floatArrayOf(-x, -z, x, -z, x, z, -x, z))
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
 * Planes of the same type that overlap and lie within [MERGE_HEIGHT_M] of each other, directly or
 * through another plane, are one surface. The largest is its reference; the others are laid flat
 * on it. The pattern is anchored to the world, so their marks then fall exactly on the
 * reference's.
 *
 * Rendering only: hit tests, anchors and `onPlanesChanged` keep ARCore's own planes.
 */
internal class PlaneSurfaceMerger<K : Any> {
    private var references = emptyMap<K, K>()

    /** The surface to draw for each plane of [planes]; an unmerged plane keeps its own. */
    fun merge(planes: Map<K, PlaneSurface>): Map<K, PlaneSurface> {
        // Largest first: the smaller of two planes is the one measured against the other.
        val ranked = planes.entries.sortedByDescending { it.value.area }
        val group = IntArray(ranked.size) { it }
        for (i in ranked.indices) for (j in i + 1 until ranked.size) {
            if (group[i] == group[j]) continue
            val (key, surface) = ranked[i]
            val (otherKey, other) = ranked[j]
            val together = references[key].let { it != null && it == references[otherKey] }
            val limit = if (together) KEEP_HEIGHT_M else MERGE_HEIGHT_M
            if (surface.isLevelWith(other, limit) && surface.overlaps(other)) {
                val joined = group[j]
                for (k in group.indices) if (group[k] == joined) group[k] = group[i]
            }
        }
        val current = HashMap<K, K>()
        val result = LinkedHashMap<K, PlaneSurface>(planes.size)
        for (members in ranked.indices.groupBy { group[it] }.values) {
            if (members.size == 1) {
                result[ranked[members[0]].key] = ranked[members[0]].value
                continue
            }
            // The sitting reference is only replaced by a clearly larger plane: two planes
            // growing side by side must not swap heights at every update.
            val root = ranked[members.maxBy { index ->
                val (key, surface) = ranked[index]
                if (references[key] == key) surface.area * REFERENCE_ADVANTAGE else surface.area
            }]
            for (index in members) {
                val (key, surface) = ranked[index]
                current[key] = root.key
                result[key] = if (key == root.key) surface else surface.laidOn(root.value)
            }
        }
        references = current
        return result
    }

    fun clear() {
        references = emptyMap()
    }

    internal companion object {
        /**
         * Two readings of one floor were measured up to 11 cm apart on recorded sessions, the
         * smaller one being wrong. A step is 15 cm or more.
         */
        const val MERGE_HEIGHT_M = 0.12f

        /** Planes already merged may drift a little further, so they do not flicker at the limit. */
        const val KEEP_HEIGHT_M = 0.14f

        const val REFERENCE_ADVANTAGE = 1.5f
        const val MIN_NORMAL_DOT = 0.985f // 10°
    }
}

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
