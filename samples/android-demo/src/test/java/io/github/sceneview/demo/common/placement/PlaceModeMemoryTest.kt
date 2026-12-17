package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * #4531: from Free pose or One call, "Place" in the mode selector went back to the model
 * picker, with the catalogue's first row armed, instead of reopening the Place session with
 * the model it had. Pure JVM: the rules the `ar-placement` card's host applies on a switch.
 */
class PlaceModeMemoryTest {

    @Test
    fun `a first visit opens on the chooser`() {
        assertEquals(PlacementFlowPhase.CHOOSING, placeModeOpeningPhase(visitedOtherMode = false))
        assertEquals(PlacementFlowPhase.CHOOSING, PlaceModeMemory().openingPhase())
    }

    @Test
    fun `switching back from another mode opens the camera, not the picker`() {
        assertEquals(PlacementFlowPhase.PLACING, placeModeOpeningPhase(visitedOtherMode = true))
        assertEquals(PlacementFlowPhase.PLACING, PlaceModeMemory(visitedOtherMode = true).openingPhase())
    }

    @Test
    fun `flipping Floor and Wall on the chooser stays on the chooser`() {
        // The chooser's Floor | Wall toggle is the card's mode pill: the switch must not
        // throw the user into the camera.
        val memory = PlaceModeMemory(surfacePhase = PlacementFlowPhase.CHOOSING)
        assertEquals(PlacementFlowPhase.CHOOSING, memory.openingPhase())
    }

    @Test
    fun `switching surface in the camera keeps the camera`() {
        val memory = PlaceModeMemory(visitedOtherMode = true, surfacePhase = PlacementFlowPhase.PLACING)
        assertEquals(PlacementFlowPhase.PLACING, memory.openingPhase())
    }

    @Test
    fun `the surface phase survives a configuration change`() {
        val saver = PlaceModeMemory.Saver
        val saved = with(saver) {
            SaverScope { true }.save(PlaceModeMemory(surfacePhase = PlacementFlowPhase.PLACING))
        }
        assertEquals(PlacementFlowPhase.PLACING, saver.restore(saved!!)!!.surfacePhase)
    }

    @Test
    fun `the model Place had armed is armed again after the switch`() {
        assertEquals("chair", placeModeChoiceId(handoffId = null, rememberedId = "chair"))
    }

    @Test
    fun `without a choice each surface opens on its own default`() {
        val choice = placeModeChoiceId(handoffId = null, rememberedId = null)
        val models = BUNDLED_PLACEMENT_MODELS
        assertEquals(models.first(), models.placementForSurface(choice, wallMode = false))
        assertEquals("models/khronos_lantern.glb", models.placementForSurface(choice, wallMode = true)?.assetLocation)
        assertEquals(models.first(), models.placementForSurface(choice, wallMode = false))
    }

    @Test
    fun `a picked tile wins on either surface even if it was already the default`() {
        val models = BUNDLED_PLACEMENT_MODELS
        for (picked in models) {
            val choice = placeModeChoiceId(handoffId = null, rememberedId = picked.id)
            assertEquals(picked, models.placementForSurface(choice, wallMode = true))
            assertEquals(picked, models.placementForSurface(choice, wallMode = false))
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

    @Test
    fun `a View in AR handoff still names the model`() {
        assertEquals("helmet", placeModeChoiceId(handoffId = "helmet", rememberedId = "chair"))
    }

    @Test
    fun `the memory survives a configuration change`() {
        val memory = PlaceModeMemory(modelId = "streamed:abc", wallMode = true, visitedOtherMode = true)
        val saver = PlaceModeMemory.Saver
        val saved = with(saver) { SaverScope { true }.save(memory) }
        assertNotNull(saved)
        val restored = saver.restore(saved!!)!!
        assertEquals("streamed:abc", restored.modelId)
        assertEquals(true, restored.wallMode)
        assertEquals(PlacementFlowPhase.PLACING, restored.openingPhase())
    }

    @Test
    fun `an unarmed memory saves and restores too`() {
        val saver = PlaceModeMemory.Saver
        val saved = with(saver) { SaverScope { true }.save(PlaceModeMemory()) }
        val restored = saver.restore(saved!!)!!
        assertEquals(null, restored.modelId)
        assertEquals(PlacementFlowPhase.CHOOSING, restored.openingPhase())
    }
}
