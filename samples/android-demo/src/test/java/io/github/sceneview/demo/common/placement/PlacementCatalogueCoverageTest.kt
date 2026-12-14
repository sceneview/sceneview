package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.internal.DemoSubjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Picker dimensions are physical estimates, not measured claims or a universal preview size. */
class PlacementCatalogueCoverageTest {
    @Test
    fun `the Air Jordan opens a car-free catalogue with every surprise subject`() {
        assertEquals("models/air_jordan_1.glb", BUNDLED_PLACEMENT_MODELS.first().assetLocation)
        assertEquals(DemoSubjects.arPicker.map { it.assetPath }, BUNDLED_PLACEMENT_MODELS.map { it.assetLocation })
        assertEquals(12, BUNDLED_PLACEMENT_MODELS.size)
        assertTrue(BUNDLED_PLACEMENT_MODELS.none { it.assetLocation.contains("car_concept") })
    }

    @Test
    fun `every bundled model carries its own estimated physical size`() {
        for ((subject, row) in DemoSubjects.arPicker.zip(BUNDLED_PLACEMENT_MODELS)) {
            assertFalse("${row.assetLocation} is an estimate, not a measured size", row.sizeIsMeasured)
            assertEquals(row.assetLocation, subject.realSizeMetres, row.realWorldSizeMeters, 0f)
        }
        // The art director's casting (07/12) heads the picker with the 0.3 m Air Jordan 1.
        assertEquals(0.3f, BUNDLED_PLACEMENT_MODELS.first().realWorldSizeMeters, 0f)
    }
}
