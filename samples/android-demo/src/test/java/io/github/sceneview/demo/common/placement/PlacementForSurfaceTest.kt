package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertEquals
import org.junit.Test

class PlacementForSurfaceTest {
    @Test
    fun `without a choice each surface opens on its own default`() {
        val models = BUNDLED_PLACEMENT_MODELS
        assertEquals(models.first(), models.placementForSurface(null, wallMode = false))
        assertEquals("models/khronos_lantern.glb", models.placementForSurface(null, wallMode = true)?.assetLocation)
        assertEquals(models.first(), models.placementForSurface(null, wallMode = false))
    }

    @Test
    fun `a picked tile wins on either surface even if it was already the default`() {
        val models = BUNDLED_PLACEMENT_MODELS
        for (picked in models) {
            assertEquals(picked, models.placementForSurface(picked.id, wallMode = true))
            assertEquals(picked, models.placementForSurface(picked.id, wallMode = false))
        }
    }

    @Test
    fun `a missing pick falls back to the available surface default`() {
        val lantern = BUNDLED_PLACEMENT_MODELS.single { it.assetLocation == "models/khronos_lantern.glb" }
        val borrowed = lantern.copy(id = "streamed", source = PlacementModelSource.Streamed, pending = true)
        val floor = BUNDLED_PLACEMENT_MODELS.first()
        val models = listOf(floor, borrowed, lantern)
        assertEquals(lantern, models.placementForSurface("gone", wallMode = true))
        assertEquals(floor, models.dropLast(1).placementForSurface(lantern.id, wallMode = true))
        assertEquals(null, emptyList<PlacementModel>().placementForSurface("gone", wallMode = true))
    }
}
