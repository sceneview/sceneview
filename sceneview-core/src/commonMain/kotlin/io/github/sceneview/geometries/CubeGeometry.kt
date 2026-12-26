package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.rendering.Vertex

/**
 * Generates a unit cube (or sized box) as a list of vertices and triangle indices.
 *
 * Each face has 4 unique vertices (with per-face normals), giving 24 vertices total.
 * Indices form 12 triangles (2 per face), giving 36 indices.
 *
 * @param size Full extents along each axis. Default is 1x1x1.
 * @param center Offset applied to every vertex position.
 */
fun generateCube(
    size: Float3 = Float3(1f),
    center: Float3 = Float3(0f)
): GeometryData {
    val extents = size * 0.5f

    val p0 = center + Float3(-extents.x, -extents.y, extents.z)
    val p1 = center + Float3(extents.x, -extents.y, extents.z)
    val p2 = center + Float3(extents.x, -extents.y, -extents.z)
    val p3 = center + Float3(-extents.x, -extents.y, -extents.z)
    val p4 = center + Float3(-extents.x, extents.y, extents.z)
    val p5 = center + Float3(extents.x, extents.y, extents.z)
    val p6 = center + Float3(extents.x, extents.y, -extents.z)
    val p7 = center + Float3(-extents.x, extents.y, -extents.z)

    val uv00 = Float2(0f, 0f)
    val uv10 = Float2(1f, 0f)
    val uv01 = Float2(0f, 1f)
    val uv11 = Float2(1f, 1f)

    fun face(normal: Float3, a: Float3, b: Float3, c: Float3, d: Float3) = listOf(
        Vertex(position = a, normal = normal, uvCoordinate = uv01),
        Vertex(position = b, normal = normal, uvCoordinate = uv11),
        Vertex(position = c, normal = normal, uvCoordinate = uv10),
        Vertex(position = d, normal = normal, uvCoordinate = uv00)
    )

    val faces = listOf(
        face(normal = Float3(y = -1f), p0, p1, p2, p3), // Bottom
        face(normal = Float3(x = -1f), p7, p4, p0, p3), // Left
        face(normal = Float3(z = 1f), p4, p5, p1, p0), // Back
        face(normal = Float3(z = -1f), p6, p7, p3, p2), // Front
        face(normal = Float3(x = 1f), p5, p6, p2, p1), // Right
        face(normal = Float3(y = 1f), p7, p6, p5, p4) // Top
    )
    val indices = faces.indices.flatMap { face ->
        listOf(3, 1, 0, 3, 2, 1).map { face * 4 + it }
    }
    return GeometryData(faces.flatten(), indices)
}
