package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.BUNDLED_VIEWER_MODELS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Viewer handoffs keep the approved catalogue's explicit maquette size and truthful label. */
class PlacementCatalogueCoverageTest {
    @Test
    fun `viewer and placement offer exactly the same six models`() {
        assertEquals(BUNDLED_VIEWER_MODELS.map { it.assetPath }, BUNDLED_PLACEMENT_MODELS.map { it.assetLocation })
        assertEquals(6, BUNDLED_PLACEMENT_MODELS.size)
    }

    @Test
    fun `every bundled model is a one-metre preview rather than a measured full-size object`() {
        for (row in BUNDLED_PLACEMENT_MODELS) {
            assertFalse("${row.assetLocation} must be labelled as a preview size", row.sizeIsMeasured)
            assertEquals(row.assetLocation, 1f, row.realWorldSizeMeters, 0f)
        }
        assertEquals("models/khronos_car_concept.glb", BUNDLED_PLACEMENT_MODELS.first().assetLocation)
    }
}
