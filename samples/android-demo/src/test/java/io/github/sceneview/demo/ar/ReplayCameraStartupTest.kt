package io.github.sceneview.demo.ar

import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.FrameEffect
import io.github.sceneview.ar.FrameInput
import io.github.sceneview.ar.PlacementPhase
import org.junit.Assert.*
import org.junit.Test

class ReplayCameraStartupTest {
    @Test fun lostPlacementIsNotAStartupTimeoutAndDoesNotPlaceAgain() {
        // The PEOPLE capture says RECOVERY_FAILED. That requires an earlier successful
        // commit, unlike the zero-placement CAMERA_ERROR reproduced by the first test below.
        for (replaying in listOf(false, true)) {
            val state = AutoPlacementState()
            state.selectModel()
            state.requestPlacement()
            state.onFrame(FrameInput(1_000L, false, false))
            assertEquals(FrameEffect.PLACE, state.onFrame(FrameInput(3_000L, true, true)))
            state.onFrame(FrameInput(4_000L, true, true, false))
            assertFalse(state.onCameraStartupTimeout(replaying))
            assertEquals(PlacementPhase.RECOVERING, state.phase)
            repeat(334) { frame ->
                assertEquals(FrameEffect.NONE, state.onFrame(FrameInput(14_000L + frame * 250L, true, true, false)))
            }
            assertEquals(PlacementPhase.RECOVERY_FAILED, state.phase)
            assertEquals(1, state.placementsCreated)
            assertTrue(state.hasPlacement)
            assertFalse(state.wantsSurface)
        }
    }

    @Test fun liveTimeoutReproducesFramesAndPlanesWithoutAnyAnchor() {
        val state = AutoPlacementState()
        state.requestPlacement()
        assertTrue(state.onCameraStartupTimeout(replaying = false))
        var anchors = 0
        repeat(105) { frame ->
            state.onFrame(FrameInput(9_000L + frame * 1_000L, true, true)) { anchors++; true }
        }
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)
        assertEquals(0, anchors)
    }

    @Test fun replayStillPlacesWhenFirstFrameArrivesAfterTheLiveTimeout() {
        val state = AutoPlacementState()
        state.requestPlacement()
        assertFalse(state.onCameraStartupTimeout(replaying = true))
        var anchors = 0
        assertEquals(FrameEffect.PLACE, state.onFrame(FrameInput(25_000L, true, true)) { anchors++; true })
        assertEquals(1, anchors)
        assertEquals(PlacementPhase.PLACED, state.phase)
        repeat(105) { state.onFrame(FrameInput(26_000L + it * 1_000L, true, true, true)) { anchors++; true } }
        assertEquals(1, anchors)
    }

    @Test fun replayTimeoutDoesNotInventFramesOrAPlacement() {
        val state = AutoPlacementState()
        state.requestPlacement()
        assertFalse(state.onCameraStartupTimeout(replaying = true))
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        assertFalse(state.hasCameraFrame)
        assertEquals(0, state.placementsCreated)
        assertEquals("wall-timeout", ReplayHarnessPolicy.observationEnd(
            360_000, io.github.sceneview.ar.replay.ARReplayObservation(0),
            setOf(io.github.sceneview.ar.replay.ARReplayCheck.REPLAYED),
        ))
    }
}
