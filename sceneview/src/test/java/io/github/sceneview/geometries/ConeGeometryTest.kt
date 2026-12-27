package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.Float3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min

class ConeGeometryTest {

    @Test
    fun `default radius is 1`() {
        assertEquals(1.0f, Cone.DEFAULT_RADIUS, 0f)
    }

    @Test
    fun `default height is 2`() {
        assertEquals(2.0f, Cone.DEFAULT_HEIGHT, 0f)
    }

    @Test
    fun `default center is origin`() {
        assertEquals(Float3(0f, 0f, 0f), Cone.DEFAULT_CENTER)
    }

    @Test
    fun `default side count is 24`() {
        assertEquals(24, Cone.DEFAULT_SIDE_COUNT)
    }

    @Test
    fun `getVertices produces non-empty list`() {
        val vertices = Cone.getVertices(1f, 2f, Float3(0f), 8)
        assertTrue("Should have vertices", vertices.isNotEmpty())
    }

    @Test
    fun `getIndices returns single primitive`() {
        val indices = Cone.getIndices(8)
        assertEquals(1, indices.size)
    }

    @Test
    fun `all index values are within vertex range`() {
        val sideCount = 8
        val vertices = Cone.getVertices(1f, 2f, Float3(0f), sideCount)
        val indices = Cone.getIndices(sideCount)
        for (idx in indices[0]) {
            assertTrue("Index $idx out of range [0, ${vertices.size})", idx in 0 until vertices.size)
        }
    }

    @Test
    fun `vertices y range matches half-height`() {
        val height = 2f
        val vertices = Cone.getVertices(1f, height, Float3(0f), 12)
        val minY = vertices.minOf { it.position.y }
        val maxY = vertices.maxOf { it.position.y }
        assertEquals(-height / 2f, minY, 0.001f)
        assertEquals(height / 2f, maxY, 0.001f)
    }

    @Test
    fun `tip vertex is at top`() {
        val height = 4f
        val vertices = Cone.getVertices(1f, height, Float3(0f), 6)
        val topVertices = vertices.filter { it.position.y == height / 2f }
        assertTrue("Should have tip vertices", topVertices.isNotEmpty())
    }

    @Test
    fun `vertices shift when center is non-zero`() {
        val center = Float3(10f, 20f, 30f)
        val height = 2f
        val vertices = Cone.getVertices(1f, height, center, 6)
        val minY = vertices.minOf { it.position.y }
        val maxY = vertices.maxOf { it.position.y }
        assertEquals(center.y - height / 2f, minY, 0.001f)
        assertEquals(center.y + height / 2f, maxY, 0.001f)
    }

    @Test
    fun `all vertices have normals and UVs`() {
        val vertices = Cone.getVertices(1f, 2f, Float3(0f), 6)
        for (v in vertices) {
            assertTrue("Missing normal", v.normal != null)
            assertTrue("Missing UV", v.uvCoordinate != null)
        }
    }

    /**
     * The light on a pixel follows the normal its triangle interpolates there. On a cone that
     * normal turns with the angle around the axis and nothing else: where a triangle says
     * otherwise, the cone wears a stripe from its base to its tip.
     */
    @Test
    fun `the side is lit as a round cone and not as facets`() {
        val vertices = Cone.getVertices(1f, 2f, Float3(0f), Cone.DEFAULT_SIDE_COUNT)
        val worst = Cone.getIndices(Cone.DEFAULT_SIDE_COUNT).single().chunked(3)
            .map { triangle -> triangle.map(vertices::get) }
            .filter { triangle -> triangle.none { it.normal!!.y == -1f } }
            .flatMap { (a, b, c) ->
                SHARES.map { (u, v) ->
                    val w = 1f - u - v
                    val at = a.position * u + b.position * v + c.position * w
                    val normal = a.normal!! * u + b.normal!! * v + c.normal!! * w
                    // Above nine tenths of the height the side is a speck.
                    if (at.y > 0.8f) 0f else turn(atan2(at.z, at.x), atan2(normal.z, normal.x))
                }
            }
            .max()
        assertTrue("The normal is $worst degrees off", worst < 1.5f)
    }

    /** Degrees between two angles in radians, the short way around. */
    private fun turn(from: Float, to: Float): Float {
        val degrees = abs(Math.toDegrees((to - from).toDouble())).toFloat() % 360f
        return min(degrees, 360f - degrees)
    }

    private companion object {
        /** Points all over a triangle, as the shares of its first two corners. */
        val SHARES = (0..10).flatMap { u -> (0..10 - u).map { v -> u / 10f to v / 10f } }
    }
}
