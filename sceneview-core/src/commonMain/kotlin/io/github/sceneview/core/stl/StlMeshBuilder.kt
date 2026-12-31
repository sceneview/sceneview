package io.github.sceneview.core.stl

import io.github.sceneview.core.threemf.FloatArrayBuilder
import io.github.sceneview.core.threemf.IntArrayBuilder
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.core.threemf.addAreaNormal
import io.github.sceneview.core.threemf.writeUnitNormal

/** Weld first, then accumulate geometric area vectors across all incident faces for smooth repair. */
internal class StlMeshBuilder(private val unit: ThreeMfUnit, private val maxTriangles: Int) {
    private val vertices = HashMap<Vertex, Int>()
    private val positions = FloatArrayBuilder()
    private val indices = IntArrayBuilder()
    private val faceNormals = FloatArrayBuilder()
    val triangleCount: Int get() = indices.size / 3

    fun checkTriangleCount(count: Long) {
        if (count > maxTriangles) stlError("STL exceeds $maxTriangles triangles (declared $count)")
    }

    fun add(facet: FloatArray) {
        repeat(3) { faceNormals.add(facet[it]) }
        repeat(3) { corner ->
            val at = 3 + corner * 3
            val vertex = Vertex(coordinate(facet[at]), coordinate(facet[at + 1]), coordinate(facet[at + 2]))
            indices.add(vertices.getOrPut(vertex) {
                val index = positions.size / 3
                positions.add(vertex.x)
                positions.add(vertex.y)
                positions.add(vertex.z)
                index
            })
        }
    }

    fun build(): StlModel {
        if (triangleCount == 0) stlError("STL contains no triangles")
        val points = positions.toArray()
        val triangles = indices.toArray()
        val faces = faceNormals.toArray()
        val sums = DoubleArray(points.size)
        for (at in triangles.indices step 3) {
            addAreaNormal(points, triangles[at] * 3, triangles[at + 1] * 3, triangles[at + 2] * 3, sums)
        }
        val normals = FloatArray(triangles.size * 3)
        for (corner in triangles.indices) {
            val face = corner / 3 * 3
            val x = faces[face].toDouble()
            if (!writeUnitNormal(normals, corner * 3, x, faces[face + 1].toDouble(), faces[face + 2].toDouble())) {
                val sum = triangles[corner] * 3
                writeUnitNormal(normals, corner * 3, sums[sum], sums[sum + 1], sums[sum + 2])
            }
        }
        return StlModel(points, triangles, normals, unit)
    }

    private fun coordinate(value: Float): Float {
        // Kotlin/JS stores Float as double; round to float32 before validation and welding.
        val rounded = Float.fromBits(value.toBits())
        if (!rounded.isFinite() || !Float.fromBits((rounded * unit.meters).toBits()).isFinite()) {
            stlError("STL position must be finite in model units and metres")
        }
        return if (rounded == 0f) 0f else rounded
    }

    private data class Vertex(val x: Float, val y: Float, val z: Float)
}
