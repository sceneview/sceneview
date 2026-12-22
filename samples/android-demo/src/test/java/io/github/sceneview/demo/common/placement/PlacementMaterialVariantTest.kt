package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlacementMaterialVariantTest {
    private val names = arrayOf("midnight", "beach", "street")

    @Test
    fun `the handed-off name resolves to the model's variant index`() {
        assertEquals(2, placementMaterialVariantIndex(names, "street"))
    }

    @Test
    fun `an unknown name leaves the loaded material alone`() {
        assertNull(placementMaterialVariantIndex(names, "unknown"))
        assertNull(placementMaterialVariantIndex(names, "Street"))
        assertNull(placementMaterialVariantIndex(emptyArray(), "street"))
    }
}
