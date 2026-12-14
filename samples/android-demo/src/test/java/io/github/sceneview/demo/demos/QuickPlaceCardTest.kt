package io.github.sceneview.demo.demos

import io.github.sceneview.ar.PlacementPhase
import io.github.sceneview.demo.common.placement.PlacementCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Quick place (One-Call AR) on a first run: once [PlacementPhase.NO_SURFACE] is reached, the
 * visitor gets the Floor card (why, what to try, *Try again*), not a bare "No surface found."
 * line with the retry hidden in Settings.
 */
class QuickPlaceCardTest {

    @Test
    fun `no surface and a lost placement show the Floor help card`() {
        assertEquals(PlacementCard.NO_SURFACE, quickPlaceCard(PlacementPhase.NO_SURFACE))
        assertEquals(PlacementCard.RECOVERY_FAILED, quickPlaceCard(PlacementPhase.RECOVERY_FAILED))
    }

    @Test
    fun `the SDK keeps the camera error and every other phase shows no card`() {
        PlacementPhase.entries
            .filter { it != PlacementPhase.NO_SURFACE && it != PlacementPhase.RECOVERY_FAILED }
            .forEach { assertNull("$it", quickPlaceCard(it)) }
    }
}
