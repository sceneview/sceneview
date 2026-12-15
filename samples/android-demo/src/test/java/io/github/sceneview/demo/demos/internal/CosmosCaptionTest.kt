package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CosmosCaptionTest {
    private val star = CosmosStop(CosmosScene.Star)
    private val gravity = star.copy(spacetime = true)

    @Test
    fun `picking Star during Burst waits for a visible frame with the ringed world`() {
        assertFalse(star.ready(current = CosmosScene.Burst))
        assertFalse(star.ready(meshesReady = false))
        assertFalse(star.ready(worldReady = false))
        assertFalse(star.ready(reveal = 0f))
        assertTrue(star.ready(reveal = 0.1f))
    }

    @Test
    fun `Gravity waits for the sheet and the Star tap hint waits until the return flight ends`() {
        assertFalse(gravity.ready(sequence = CosmosSpacetime.SHEET_IN_START))
        assertTrue(gravity.ready(sequence = CosmosSpacetime.ENTRY_SECONDS))
        assertFalse(star.ready(sequence = CosmosSpacetime.SHEET_IN_START))
        assertTrue(star.ready(sequence = 0f))
    }

    @Test
    fun `Galaxy needs its first layer while Burst and Flow need their own meshes`() {
        val galaxy = CosmosStop(CosmosScene.Galaxy)
        assertFalse(galaxy.ready(galaxyReady = false))
        assertTrue(galaxy.ready(meshesReady = false))
        for (scene in listOf(CosmosScene.Burst, CosmosScene.Flow)) {
            val stop = CosmosStop(scene)
            assertFalse(stop.ready(meshesReady = false))
            assertTrue(stop.ready(galaxyReady = false, worldReady = false))
        }
    }

    private fun CosmosStop.ready(
        current: CosmosScene = scene,
        reveal: Float = 1f,
        galaxyReady: Boolean = true,
        meshesReady: Boolean = true,
        worldReady: Boolean = true,
        sequence: Float = 0f,
    ) = captionFrameReady(current, reveal, galaxyReady, meshesReady, worldReady, sequence)
}
