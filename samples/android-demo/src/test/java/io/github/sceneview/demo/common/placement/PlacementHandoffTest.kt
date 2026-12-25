package io.github.sceneview.demo.common.placement

import io.github.sceneview.ar.FrameInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacementHandoffTest {
    @Test
    fun `viewer handoff keeps searching through the SDK timeout until twenty seconds`() {
        listOf(0L, 9_999L, 10_000L, 19_999L).forEach { elapsed ->
            assertNull(placementCard(PlacementPhase.SCANNING, modelHandoff = true, searchElapsedMillis = elapsed))
            assertNull(placementCard(PlacementPhase.NO_SURFACE, modelHandoff = true, searchElapsedMillis = elapsed))
        }
        listOf(20_000L, 30_000L).forEach { elapsed ->
            assertEquals(
                PlacementCard.STILL_LOOKING_FOR_FLOOR,
                placementCard(PlacementPhase.NO_SURFACE, modelHandoff = true, searchElapsedMillis = elapsed),
            )
        }
    }

    @Test
    fun `catalogue keeps its original no surface card regardless of the presentation clock`() {
        listOf(0L, 10_000L, 19_999L, 20_000L).forEach { elapsed ->
            assertNull(placementCard(PlacementPhase.SCANNING, searchElapsedMillis = elapsed))
            assertEquals(PlacementCard.NO_SURFACE, placementCard(PlacementPhase.NO_SURFACE, searchElapsedMillis = elapsed))
        }
    }

    @Test
    fun `handoff patience does not suppress other failures or show a card after placement`() {
        assertEquals(PlacementCard.CAMERA_ERROR, placementCard(PlacementPhase.CAMERA_ERROR, modelHandoff = true))
        assertEquals(PlacementCard.RECOVERY_FAILED, placementCard(PlacementPhase.RECOVERY_FAILED, modelHandoff = true))
        assertEquals(
            PlacementCard.MOTION_SENSOR_SILENT,
            placementCard(PlacementPhase.NO_SURFACE, motionSensorSilent = true, modelHandoff = true),
        )
        assertNull(placementCard(PlacementPhase.PLACED, modelHandoff = true, searchElapsedMillis = 30_000L))
    }

    @Test
    fun `keep scanning renews presentation patience on the same controller and model`() {
        val state = TapToPlaceState()
        val spec = PlacementModel("car", "Car Concept", "models/car.glb")
        val controller = state.controller
        val ticket = controller.selectModel()
        assertTrue(state.offerAsset(ticket, spec))
        controller.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        controller.onFrame(FrameInput(10_000L, true, surfaceAvailable = false))
        assertEquals("the SDK still times out at ten seconds", PlacementPhase.NO_SURFACE, controller.phase)

        state.keepScanning(nowMillis = 20_000L)

        assertSame(controller, state.controller)
        assertSame(spec, state.spec)
        assertEquals(ticket, controller.ticket)
        assertEquals(20_000L, state.searchStartedAtMillis)
        assertEquals(PlacementPhase.SCANNING, state.phase)
        assertTrue(controller.wantsSurface)
        controller.onFrame(FrameInput(30_000L, true, surfaceAvailable = false))
        assertNull(placementCard(controller.phase, modelHandoff = true, searchElapsedMillis = 10_000L))
        assertEquals(
            PlacementCard.STILL_LOOKING_FOR_FLOOR,
            placementCard(controller.phase, modelHandoff = true, searchElapsedMillis = 20_000L),
        )
    }
}
