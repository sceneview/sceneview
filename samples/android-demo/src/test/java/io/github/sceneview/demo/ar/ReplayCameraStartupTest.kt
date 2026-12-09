package io.github.sceneview.demo.ar

import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.FrameEffect
import io.github.sceneview.ar.FrameInput
import io.github.sceneview.ar.PlacementPhase
import org.junit.Assert.*
import org.junit.Test

class ReplayCameraStartupTest {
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
