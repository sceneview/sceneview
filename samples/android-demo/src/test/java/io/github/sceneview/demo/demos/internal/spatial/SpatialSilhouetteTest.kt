package io.github.sceneview.demo.demos.internal.spatial

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The silhouette of a dimensioned answer stays inside the size the user gave. */
class SpatialSilhouetteTest {

    @Test
    fun `desks and tables share the table silhouette, shelves get theirs`() {
        assertEquals(SpatialSilhouette.TABLE, spatialSilhouetteOf("desk"))
        assertEquals(SpatialSilhouette.TABLE, spatialSilhouetteOf("Table"))
        assertEquals(SpatialSilhouette.SHELF, spatialSilhouetteOf("shelf"))
        assertEquals(SpatialSilhouette.BOX, spatialSilhouetteOf("box"))
        assertEquals(SpatialSilhouette.BOX, spatialSilhouetteOf("anything else"))
    }

    @Test
    fun `a table is a top and four legs`() {
        assertEquals(5, silhouetteParts(SpatialSilhouette.TABLE, 0.8f, 0.75f, 0.4f).size)
    }

    @Test
    fun `every part stays inside the envelope and touches the floor and the top`() {
        val (w, h, d) = Triple(0.8f, 0.75f, 0.4f)
        val eps = 1e-4f
        SpatialSilhouette.entries.forEach { shape ->
            val parts = silhouetteParts(shape, w, h, d)
            var minY = Float.MAX_VALUE
            var maxY = -Float.MAX_VALUE
            parts.forEach { p ->
                assertTrue("$shape x", p.center.x - p.size.x / 2 >= -w / 2 - eps && p.center.x + p.size.x / 2 <= w / 2 + eps)
                assertTrue("$shape z", p.center.z - p.size.z / 2 >= -d / 2 - eps && p.center.z + p.size.z / 2 <= d / 2 + eps)
                minY = minOf(minY, p.center.y - p.size.y / 2)
                maxY = maxOf(maxY, p.center.y + p.size.y / 2)
            }
            assertEquals("$shape floor", 0f, minY, eps)
            assertEquals("$shape top", h, maxY, eps)
        }
    }
}
