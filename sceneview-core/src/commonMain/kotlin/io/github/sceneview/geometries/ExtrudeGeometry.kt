package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.rendering.Vertex
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates a mesh by extruding a 2D cross-section along a 3D path.
 *
 * The cross-section is defined in local 2D space and oriented perpendicular
 * to the path direction at each path point using a Frenet frame.
 *
 * @param crossSection 2D cross-section points (should form a closed loop). At least 3 points.
 * @param path 3D path points to extrude along. At least 2 points.
 * @param closed Whether to connect the last path point back to the first. Default false.
 */
fun generateExtrude(
    crossSection: List<Float2>,
    path: List<Float3>,
    closed: Boolean = false
): GeometryData {
    require(crossSection.size >= 3) { "Cross-section requires at least 3 points" }
    require(path.size >= 2) { "Path requires at least 2 points" }

    val frames = computeFrenetFrames(path, closed)
    val csCount = crossSection.size
    val pathCount = if (closed) path.size + 1 else path.size

    val vertices = mutableListOf<Vertex>()
    for (i in 0 until pathCount) {
        val pathIdx = i % path.size
        val frame = frames[pathIdx]
        val v = i.toFloat() / (pathCount - 1)

        for ((j, csPoint) in crossSection.withIndex()) {
            // The cross-section lies in the plane of the frame's normal and binormal
            val alongNormal = frame.normal * csPoint.x
            val alongBinormal = frame.binormal * csPoint.y
            vertices.add(
                Vertex(
                    position = path[pathIdx] + alongNormal + alongBinormal,
                    normal = normalize(alongNormal + alongBinormal),
                    uvCoordinate = Float2(j.toFloat() / csCount, v)
                )
            )
        }
    }

    // The path runs along normal × binormal. A counter-clockwise section needs the
    // section edge first for the triangles to face outwards.
    var signedArea = 0f
    for ((i, p) in crossSection.withIndex()) {
        val next = crossSection[(i + 1) % csCount]
        signedArea += p.x * next.y - p.y * next.x
    }

    // Unlike [gridIndices], the last column of a row stitches back to its first
    val indices = buildList {
        for (i in 0 until pathCount - 1) {
            for (j in 0 until csCount) {
                val a = i * csCount + j
                val b = a + csCount
                val c = i * csCount + (j + 1) % csCount
                val d = c + csCount

                if (signedArea > 0f) {
                    add(a); add(d); add(b)
                    add(a); add(c); add(d)
                } else {
                    add(a); add(b); add(d)
                    add(a); add(d); add(c)
                }
            }
        }
    }

    return GeometryData(vertices, indices)
}

/** The plane perpendicular to a path at one of its points. */
private class FrenetFrame(val normal: Float3, val binormal: Float3)

/**
 * Compute Frenet frames along a 3D path using the parallel transport method
 * to avoid twist discontinuities.
 */
private fun computeFrenetFrames(path: List<Float3>, closed: Boolean): List<FrenetFrame> {
    val tangents = path.indices.map { i ->
        val next = if (i < path.lastIndex) i + 1 else if (closed) 0 else i
        val prev = if (i > 0) i - 1 else if (closed) path.lastIndex else i
        normalize(path[next] - path[prev])
    }

    // Compute initial normal using the smallest component of the first tangent
    val t0 = tangents[0]
    val initial = if (abs(t0.x) < abs(t0.y)) {
        if (abs(t0.x) < abs(t0.z)) Float3(1f, 0f, 0f) else Float3(0f, 0f, 1f)
    } else {
        if (abs(t0.y) < abs(t0.z)) Float3(0f, 1f, 0f) else Float3(0f, 0f, 1f)
    }

    // Parallel transport
    var normal = normalize(cross(t0, initial))
    return tangents.mapIndexed { i, tangent ->
        if (i > 0) {
            // Zero only on a straight line: a path that doubles back has a tiny one, and must turn
            val turn = cross(tangents[i - 1], tangent)
            if (length(turn) != 0f) {
                val theta = acos(dot(tangents[i - 1], tangent).coerceIn(-1f, 1f))
                normal = rotateVector(normal, normalize(turn), theta)
            }
        }
        FrenetFrame(normal, cross(tangent, normal))
    }
}

/**
 * Rotate a vector around an axis by an angle (Rodrigues' rotation formula).
 */
private fun rotateVector(v: Float3, axis: Float3, angle: Float): Float3 {
    val cosA = cos(angle)
    return v * cosA + cross(axis, v) * sin(angle) + axis * dot(axis, v) * (1f - cosA)
}
