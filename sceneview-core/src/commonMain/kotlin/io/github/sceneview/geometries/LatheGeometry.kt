package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.TWO_PI
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.rendering.Vertex
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates a surface of revolution (lathe) by rotating a 2D profile curve around the Y axis.
 *
 * The profile is defined as a list of 2D points where X is the distance from the
 * revolution axis and Y is the height. The profile is rotated around the Y axis to
 * create the 3D surface.
 *
 * @param profile 2D profile points (x = radius from axis, y = height). Must have at least 2 points.
 *                Points may run from bottom to top or from top to bottom.
 * @param center Offset applied to every vertex position.
 * @param segments Number of radial subdivisions around the Y axis. Default 24.
 * @param closed Whether to close the mesh by connecting the last slice back to the first.
 *               When `true` (default) the surface wraps a full 2π revolution. When `false`
 *               the final angular gap is left unstitched, producing an open lathe (a
 *               non-wrapping ribbon). Default true.
 */
fun generateLathe(
    profile: List<Float2>,
    center: Float3 = Float3(0f),
    segments: Int = 24,
    closed: Boolean = true
): GeometryData {
    require(profile.size >= 2) { "Lathe profile requires at least 2 points" }

    // Keep the vertex order and V coordinates tied to the supplied profile. Use the
    // upward tangent for shading and the same orientation for the triangle winding.
    val ascending = profile.last().y >= profile.first().y
    val vertices = mutableListOf<Vertex>()

    // The vertex grid always carries `segments + 1` rings: slice 0 (θ=0) and slice
    // `segments` (θ=2π) are geometrically coincident but kept distinct so the seam UVs
    // are correct. `closed` controls only whether the final wrap strip is stitched.
    for (slice in 0..segments) {
        val theta = TWO_PI * slice.toFloat() / segments
        val cosT = cos(theta)
        val sinT = sin(theta)
        val u = slice.toFloat() / segments

        for ((index, point) in profile.withIndex()) {
            // The normal is the profile's tangent turned a quarter turn in the profile plane.
            val previous = profile[maxOf(index - 1, 0)]
            val next = profile[minOf(index + 1, profile.lastIndex)]
            val tangent = if (ascending) next - previous else previous - next
            vertices.add(
                Vertex(
                    position = Float3(point.x * cosT, point.y, point.x * sinT) + center,
                    normal = normalize(Float3(tangent.y * cosT, -tangent.x, tangent.y * sinT)),
                    uvCoordinate = Float2(u, index.toFloat() / (profile.size - 1))
                )
            )
        }
    }

    // A closed lathe stitches all `segments` angular strips (the last bridges slice
    // segments-1 → segments, closing the seam). An open lathe omits that final wrap strip,
    // leaving the seam unstitched — `segments - 1` strips.
    val strips = if (closed) segments else segments - 1
    return GeometryData(vertices, gridIndices(strips, profile.size - 1, flipped = ascending))
}
