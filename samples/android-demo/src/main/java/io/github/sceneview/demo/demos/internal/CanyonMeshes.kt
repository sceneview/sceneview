package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Position
import kotlin.math.sin

/** CPU-only geometry data. Filament buffers are created on the main thread. */
internal class CanyonMesh(val band: Int, val vertices: List<Geometry.Vertex>, val indices: List<Int>)

internal val canyonBandColors = listOf(
    0xFF986044, 0xFFBD855C, 0xFFAA5030, 0xFFC3683C, 0xFF8F422E,
    0xFFD58B56, 0xFFB95434, 0xFFCD7345, 0xFFD89A69,
)

internal fun buildCanyonMeshes(terrain: CanyonTerrain): List<CanyonMesh> {
    val stride = CanyonTerrain.CELLS + 1
    val coordinates = FloatArray(stride) { CanyonTerrain.coordinate(it) }
    val heights = Array(stride) { row ->
        FloatArray(stride) { column -> terrain.height(coordinates[column], coordinates[row]) }
    }
    val vertices = List(stride * stride) { index ->
        val row = index / stride
        val column = index % stride
        val x = coordinates[column]
        val z = coordinates[row]
        val normal = normalize(Position(
            terrain.height(x - 0.18f, z) - terrain.height(x + 0.18f, z),
            0.36f,
            terrain.height(x, z - 0.18f) - terrain.height(x, z + 0.18f),
        ))
        Geometry.Vertex(Position(x, heights[row][column], z), normal)
    }
    val bands = List(canyonBandColors.size) { mutableListOf<Int>() }
    fun triangle(a: Int, b: Int, c: Int) {
        val center = (vertices[a].position + vertices[b].position + vertices[c].position) / 3f
        // Slightly tilted, undulating strata cut across the erosion instead of following the slope.
        val layer = center.y + 0.19f * sin(center.x * 0.26f + center.z * 0.18f)
        val band = when {
            layer < 0.18f -> 0
            layer < 0.55f -> 1
            layer < 1.7f -> 2
            layer < 3.2f -> 3
            layer < 3.85f -> 4
            layer < 5f -> 5
            layer < 6.8f -> 6
            layer < 8.6f -> 7
            else -> 8
        }
        bands[band].add(a)
        bands[band].add(b)
        bands[band].add(c)
    }
    for (row in 0 until CanyonTerrain.CELLS) {
        for (column in 0 until CanyonTerrain.CELLS) {
            val a = row * stride + column
            triangle(a, a + stride, a + 1)
            triangle(a + 1, a + stride, a + stride + 1)
        }
    }

    return bands.mapIndexedNotNull { band, indices ->
        if (indices.isEmpty()) return@mapIndexedNotNull null
        // Keep only the vertices a draw call uses, while sharing the same normals at band edges.
        val remap = IntArray(vertices.size) { -1 }
        val compactVertices = mutableListOf<Geometry.Vertex>()
        val compactIndices = indices.map { index ->
            val existing = remap[index]
            if (existing >= 0) existing else compactVertices.size.also {
                remap[index] = it
                compactVertices.add(vertices[index])
            }
        }
        CanyonMesh(band, compactVertices, compactIndices)
    }
}
