package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.rendering.Vertex
import io.github.sceneview.triangulation.Delaunator
import io.github.sceneview.triangulation.Earcut

/**
 * Generates a flat 2D shape from a polygon outline, optionally with holes, and/or from a set of
 * points triangulated on their own (Delaunay, over their convex hull).
 *
 * The shape lies in the XY plane and every triangle's front face points towards +Z; [normal] is
 * only the shading normal. Earcut triangulates the polygon, Delaunator the extra points. The
 * extra points do not refine the polygon: they are a second set of triangles in the same plane.
 *
 * @param polygonPath 2D polygon outline vertices (counter-clockwise winding).
 * @param polygonHoles Hole start-indices into [polygonPath], as required by [Earcut].
 * @param delaunayPoints Points triangulated on their own via Delaunay (at least 3, or none).
 * @param normal Surface normal assigned to every vertex.
 * @param uvScale Scale factor applied to position XY to produce UV coordinates.
 * @param color Optional per-vertex color.
 */
fun generateShape(
    polygonPath: List<Float2>,
    polygonHoles: List<Int> = emptyList(),
    delaunayPoints: List<Float2> = emptyList(),
    normal: Float3 = Float3(z = 1f),
    uvScale: Float2 = Float2(1f),
    color: Float4? = null
): GeometryData {
    val allPositions = polygonPath + delaunayPoints

    val vertices = allPositions.map { pos ->
        Vertex(
            position = Float3(pos.x, pos.y, 0f),
            normal = normal,
            uvCoordinate = pos * uvScale,
            color = color
        )
    }

    val polygonIndices = if (polygonPath.isNotEmpty()) {
        Earcut.triangulate(polygonPath, polygonHoles)
    } else {
        emptyList()
    }

    val delaunayIndices = if (delaunayPoints.isNotEmpty()) {
        val offset = polygonPath.size
        // Delaunator winds its triangles clockwise in a Y-up plane, Earcut counter-clockwise:
        // reverse them so the whole shape faces +Z.
        Delaunator(delaunayPoints.map {
            Delaunator.Point(it.x.toDouble(), it.y.toDouble())
        }).triangles.reversed().map { it + offset }
    } else {
        emptyList()
    }

    return GeometryData(vertices, polygonIndices + delaunayIndices)
}
