package io.github.sceneview.ar

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlacementResetTest {
    @Test
    fun `a replacement session must deliver its own first frame`() {
        val state = AutoPlacementState()
        val asset = state.selectModel()
        state.requestPlacement()
        state.onFrame(FrameInput(0L, true, true))

        // Fatal update: the closing session releases the placement, then the SDK offers retry.
        state.resetPlacement(20L)
        state.cameraFailed()
        state.onSessionCreated()
        state.cameraResumed()
        assertTrue(state.acceptsAsset(asset))
        assertTrue(state.wantsSurface)
        assertFalse(state.hasCameraFrame)
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        state.cameraFailed() // No frame before the new deadline.
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)

        state.onSessionCreated()
        state.cameraResumed()
        state.onFrame(FrameInput(30_000L, false, false))
        state.cameraFailed()
        assertTrue(state.hasCameraFrame)
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        state.onFrame(FrameInput(30_100L, true, false))
        assertEquals(PlacementPhase.SCANNING, state.phase)
    }

    @Test
    fun `a failed session must deliver a new frame, and keeps its placement`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        assertEquals(FrameEffect.PLACE, state.onFrame(FrameInput(0L, true, true)))

        // Back from the background, another app holds the camera: the resume fails.
        state.onSessionFailed()
        assertFalse(state.hasCameraFrame)
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)

        // Retry resumes the same session, but no frame comes: the deadline fires again.
        state.cameraResumed()
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        state.cameraFailed()
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)

        // The camera is back: the object still stands on its anchor, nothing is placed twice.
        state.cameraResumed()
        state.onFrame(FrameInput(30_000L, false, false))
        assertTrue(state.hasCameraFrame)
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        assertEquals(FrameEffect.NONE, state.onFrame(FrameInput(30_100L, true, true, true)))
        assertEquals(PlacementPhase.PLACED, state.phase)
        assertTrue(state.hasPlacement)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `scan again and resume in the same session keep the camera frame`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onFrame(FrameInput(0L, true, true))
        state.resetPlacement(20L)
        state.cameraResumed()
        state.cameraFailed()
        assertTrue(state.hasCameraFrame)
        assertEquals(PlacementPhase.SCANNING, state.phase)
    }

    @Test
    fun `reset notifies custom adapters even while tracking is lost`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onFrame(FrameInput(0L, true, true))
        state.onFrame(FrameInput(16L, false, false))
        assertEquals(PlacementPhase.TRACKING_LOST, state.phase)
        Snapshot.sendApplyNotifications()

        var invalidations = 0
        val observer = SnapshotStateObserver { it() }
        observer.start()
        try {
            observer.observeReads(Unit, { invalidations++ }) { assertTrue(state.hasPlacement) }
            state.resetPlacement(100L)
            Snapshot.sendApplyNotifications()
            assertEquals(1, invalidations)
            assertEquals(PlacementPhase.TRACKING_LOST, state.phase)
            assertFalse(state.hasPlacement)
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    @Test
    fun `reset releases scene ownership without waiting for another camera frame`() {
        val state = AutoPlacementState()
        var ownedPlacement: Any? = null
        var releases = 0
        state.releasePlacement = {
            if (ownedPlacement != null) releases++
            ownedPlacement = null
        }
        state.requestPlacement()

        repeat(5) { cycle ->
            assertEquals(FrameEffect.PLACE, state.onFrame(FrameInput(cycle * 100L, true, true)) {
                ownedPlacement = Any()
                true
            })
            assertTrue(state.hasPlacement)

            state.resetPlacement(cycle * 100L + 1L)

            assertNull(ownedPlacement)
            assertEquals(cycle + 1, releases)
            assertFalse(state.hasPlacement)
            assertTrue(state.wantsSurface)
            assertEquals(PlacementPhase.SCANNING, state.phase)
        }
    }

    @Test
    fun `dismiss releases ownership and a later reset cannot revive the scene`() {
        val state = AutoPlacementState()
        var ownedPlacement: Any? = Any()
        var releases = 0
        state.releasePlacement = {
            if (ownedPlacement != null) releases++
            ownedPlacement = null
        }
        state.requestPlacement()
        state.onFrame(FrameInput(0L, true, true))
        state.dismiss()
        state.resetPlacement(100L)
        state.dismiss()

        assertNull(ownedPlacement)
        assertEquals(1, releases)
        assertFalse(state.hasPlacement)
        assertFalse(state.wantsSurface)
    }

    // A camera failure (#6074) and a state kept above the scene (#6108), together.

    private val tracked = FrameInput(16L, tracking = true, surfaceAvailable = true)

    @Test
    fun `a failure on the first visit does not follow the state to the second`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onSessionFailed()
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)
        state.dismiss()

        state.reopen()
        state.requestPlacement()
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        state.onSessionCreated()

        assertEquals(FrameEffect.PLACE, state.onFrame(tracked))
        assertEquals(PlacementPhase.PLACED, state.phase)
    }

    @Test
    fun `the start-up deadline runs again on the second visit, and a late frame ends it`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onFrame(tracked)
        state.dismiss()

        state.reopen()
        state.requestPlacement()
        state.cameraFailed()
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)

        assertEquals(FrameEffect.PLACE, state.onFrame(tracked))
        assertTrue(state.hasCameraFrame)
    }

    @Test
    fun `what the previous session reports after the scene left is gone when it comes back`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.dismiss()
        assertEquals(FrameEffect.NONE, state.onFrame(tracked))
        assertFalse(state.hasCameraFrame)
        state.onSessionFailed()

        state.reopen()
        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        state.requestPlacement()
        assertEquals(FrameEffect.PLACE, state.onFrame(tracked))
    }

    @Test
    fun `a failure reported while a model stands does not place it again`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onFrame(tracked)
        // The camera was busy when the app came back, and the next try worked.
        state.onSessionFailed()

        state.onFrame(FrameInput(32L, tracking = true, surfaceAvailable = true, anchorTracking = true))

        assertEquals(PlacementPhase.PLACED, state.phase)
        assertEquals(1, state.placementsCreated)
    }
}
