package io.github.sceneview.ar

import io.github.sceneview.ar.AutoPlacementState.Companion.NO_SURFACE_TIMEOUT_MS
import io.github.sceneview.ar.AutoPlacementState.Companion.RECOVERY_TIMEOUT_MS
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The automatic placement decision, pinned on the JVM.
 *
 * The AR emulator replays no ARCore frames, so nothing below can be reached through the
 * UI on CI. [AutoPlacementState] is therefore a pure state machine fed one
 * [FrameInput] per frame, and this file is where the plan's invariants live:
 *
 *  - **one request, one placement** — 100 frames with a surface and any number of
 *    background taps create exactly one anchor;
 *  - **a tracking interruption never creates a second anchor** and never resets to
 *    scanning (§2.2);
 *  - **stale asset results cannot land** — a ticket minted before `dismiss()` or before
 *    the next `selectModel()` is refused;
 *  - the **10 s** timeouts, at exactly 10 s and not a frame before;
 *  - the phase transitions the overlays render.
 */
class AutoPlacementStateTest {

    @Test
    fun `successful resume after a cold start failure restores pending placement`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.cameraFailed()
        val frame = FrameInput(0L, tracking = true, surfaceAvailable = true)
        assertEquals(PlacementPhase.CAMERA_ERROR, state.phase)

        state.cameraResumed()

        assertEquals(PlacementPhase.INITIALIZING, state.phase)
        assertTrue(state.placementRequested)
        assertEquals(FrameEffect.PLACE, state.onFrame(frame))
        assertEquals(1, state.placementsCreated)
        state.cameraResumed()
        assertEquals(PlacementPhase.PLACED, state.phase)
        assertEquals(FrameEffect.NONE, state.onFrame(frame))
        assertEquals(1, state.placementsCreated)
    }

    // ── One placement per request ─────────────────────────────────────────────────────

    @Test
    fun `a request is consumed by exactly one placement across 100 frames`() {
        val c = AutoPlacementState()
        c.requestPlacement()

        val effects = (0 until 100).map { i ->
            c.onFrame(FrameInput(nowMillis = i * 16L, tracking = true, surfaceAvailable = true))
        }

        assertEquals(1, effects.count { it == FrameEffect.PLACE })
        assertEquals(FrameEffect.PLACE, effects.first())
        assertEquals(1, c.placementsCreated)
        assertEquals(PlacementPhase.PLACED, c.phase)
        assertFalse("the request must be consumed", c.placementRequested)
        assertFalse("nothing should be searching once placed", c.wantsSurface)
    }

    @Test
    fun `repeated background taps never place anything`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, tracking = true, surfaceAvailable = true))

        repeat(50) { assertEquals(FrameEffect.NONE, c.onBackgroundTap()) }
        repeat(100) { i ->
            c.onBackgroundTap()
            c.onFrame(FrameInput(16L * i, tracking = true, surfaceAvailable = true, anchorTracking = true))
        }

        assertEquals(1, c.placementsCreated)
    }

    @Test
    fun `a background tap before any surface does not place either`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        repeat(20) {
            assertEquals(FrameEffect.NONE, c.onBackgroundTap())
            assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(16L * it, true, surfaceAvailable = false)))
        }
        assertEquals(0, c.placementsCreated)
    }

    @Test
    fun `requestPlacement is idempotent while pending and a no-op once placed`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.requestPlacement()
        c.onFrame(FrameInput(16L, true, surfaceAvailable = true, anchorTracking = true))
        assertEquals(1, c.placementsCreated)
    }

    @Test
    fun `nothing searches before an asset is offered`() {
        val c = AutoPlacementState()
        assertFalse(c.wantsSurface)
        repeat(10) { c.onFrame(FrameInput(16L * it, true, surfaceAvailable = true)) }
        assertEquals(0, c.placementsCreated)
        assertEquals("frames without a request still leave INITIALIZING", PlacementPhase.SCANNING, c.phase)
    }

    // ── Tracking loss ─────────────────────────────────────────────────────────────────

    @Test
    fun `tracking loss and recovery cannot create another anchor`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))

        assertEquals(FrameEffect.TRACKING_LOST, c.onFrame(FrameInput(100L, tracking = false, surfaceAvailable = false)))
        assertEquals(PlacementPhase.TRACKING_LOST, c.phase)
        // While lost, a surface is meaningless and must not be taken.
        repeat(30) {
            assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(200L + it, tracking = false, surfaceAvailable = true)))
        }
        // Back: the anchor re-tracks, no second placement, straight back to PLACED.
        val back = c.onFrame(FrameInput(1_000L, tracking = true, surfaceAvailable = true, anchorTracking = true))
        assertEquals(FrameEffect.NONE, back)
        assertEquals(PlacementPhase.PLACED, c.phase)
        assertEquals(1, c.placementsCreated)
        assertFalse(c.wantsSurface)
    }

    @Test
    fun `tracking loss emits its effect once and restores the prior phase`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)

        assertEquals(FrameEffect.TRACKING_LOST, c.onFrame(FrameInput(10L, tracking = false, surfaceAvailable = false)))
        assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(20L, tracking = false, surfaceAvailable = false)))
        assertEquals(PlacementPhase.TRACKING_LOST, c.phase)

        c.onFrame(FrameInput(30L, tracking = true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
    }

    @Test
    fun `tracking loss does not reset a placement to scanning`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.onFrame(FrameInput(10L, tracking = false, surfaceAvailable = false))
        assertTrue(c.hasPlacement)
        c.onFrame(FrameInput(20L, tracking = true, surfaceAvailable = false, anchorTracking = true))
        assertEquals(PlacementPhase.PLACED, c.phase)
        assertTrue(c.hasPlacement)
    }

    @Test
    fun `the no-surface clock does not run while tracking is lost`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        c.onFrame(FrameInput(5_000L, tracking = false, surfaceAvailable = false))
        // 20 s later tracking returns: the search clock restarts, no card yet.
        c.onFrame(FrameInput(25_000L, tracking = true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
        c.onFrame(FrameInput(25_000L + NO_SURFACE_TIMEOUT_MS - 1, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
        c.onFrame(FrameInput(25_000L + NO_SURFACE_TIMEOUT_MS, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.NO_SURFACE, c.phase)
    }

    // ── Stale asset results ───────────────────────────────────────────────────────────

    @Test
    fun `a ticket issued before dismiss is refused afterwards`() {
        val c = AutoPlacementState()
        val ticket = c.selectModel()
        assertTrue(c.acceptsAsset(ticket))
        c.dismiss()
        assertFalse("a dismissed session accepts nothing", c.acceptsAsset(ticket))
        assertFalse(c.wantsSurface)
        assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(0L, true, surfaceAvailable = true)))
        assertEquals(0, c.placementsCreated)
    }

    @Test
    fun `a state kept above the scene places again when the scene comes back`() {
        // `val state = rememberAutoPlacementState()` above `if (showAr) AutoPlacementScene(state)`,
        // one model, so the app never calls `selectModel()`. Leaving dismisses the state; coming
        // back used to request a placement the dismissed state refused, for good.
        val c = AutoPlacementState()
        val before = c.ticket
        c.requestPlacement()
        assertEquals(FrameEffect.PLACE, c.onFrame(FrameInput(0L, true, surfaceAvailable = true)))
        c.dismiss()

        c.reopen()
        c.requestPlacement()

        assertTrue(c.wantsSurface)
        assertEquals(FrameEffect.PLACE, c.onFrame(FrameInput(16L, true, surfaceAvailable = true)))
        assertEquals(2, c.placementsCreated)
        assertFalse("what was issued before the dismiss stays refused", c.acceptsAsset(before))
    }

    @Test
    fun `a new selection after dismiss opens a fresh session that places again`() {
        // Codex review of #3766, P1: the host keeps one state across chooser ↔ camera, so
        // Back (dismiss) followed by a re-entry must not leave a bricked controller.
        val c = AutoPlacementState()
        val before = c.selectModel()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.dismiss()
        assertEquals(PlacementPhase.INITIALIZING, c.phase)

        val after = c.selectModel()
        assertFalse("the pre-dismiss ticket stays stale", c.acceptsAsset(before))
        assertTrue("the fresh ticket is the live one", c.acceptsAsset(after))
        c.requestPlacement()
        assertTrue(c.wantsSurface)
        assertEquals(FrameEffect.PLACE, c.onFrame(FrameInput(16L, true, surfaceAvailable = true)))
        assertEquals(2, c.placementsCreated)
    }

    @Test
    fun `withdrawing the request stops the search until the next offer`() {
        // Codex review of #3766, P1: a streamed row picked while the previous asset is
        // still scanning must not let a surface place the previous asset.
        val c = AutoPlacementState()
        c.selectModel()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        c.selectModel()
        c.withdrawRequest()
        assertFalse(c.placementRequested)
        assertFalse(c.wantsSurface)
        repeat(20) {
            assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(16L * it, true, surfaceAvailable = true)))
        }
        assertEquals(0, c.placementsCreated)
        assertEquals(PlacementPhase.SCANNING, c.phase)

        // The download lands: one placement, for the new asset's request.
        c.requestPlacement()
        assertEquals(FrameEffect.PLACE, c.onFrame(FrameInput(1_000L, true, surfaceAvailable = true)))
        assertEquals(1, c.placementsCreated)
    }

    @Test
    fun `withdrawing never touches a standing placement`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.withdrawRequest()
        assertTrue(c.hasPlacement)
        assertEquals(PlacementPhase.PLACED, c.phase)
    }

    @Test
    fun `a ticket is superseded by the next selection`() {
        val c = AutoPlacementState()
        val first = c.selectModel()
        val second = c.selectModel()
        assertFalse("the earlier download must not land", c.acceptsAsset(first))
        assertTrue(c.acceptsAsset(second))
    }

    @Test
    fun `a request after dismiss is ignored`() {
        val c = AutoPlacementState()
        c.dismiss()
        c.requestPlacement()
        assertFalse(c.placementRequested)
        assertFalse(c.wantsSurface)
        repeat(10) { c.onFrame(FrameInput(16L * it, true, surfaceAvailable = true)) }
        assertEquals(0, c.placementsCreated)
    }

    // ── Timeouts ──────────────────────────────────────────────────────────────────────

    @Test
    fun `no surface becomes a card at exactly 10 seconds`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(1_000L, true, surfaceAvailable = false))
        c.onFrame(FrameInput(1_000L + NO_SURFACE_TIMEOUT_MS - 1, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
        c.onFrame(FrameInput(1_000L + NO_SURFACE_TIMEOUT_MS, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.NO_SURFACE, c.phase)
        assertEquals(10_000L, NO_SURFACE_TIMEOUT_MS)
    }

    @Test
    fun `the no-surface card still places when a surface finally appears`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        c.onFrame(FrameInput(NO_SURFACE_TIMEOUT_MS, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.NO_SURFACE, c.phase)
        // Detection never stopped: the card is advice, not a gate.
        val later = FrameInput(NO_SURFACE_TIMEOUT_MS + 16, true, surfaceAvailable = true)
        assertEquals(FrameEffect.PLACE, c.onFrame(later))
        assertEquals(PlacementPhase.PLACED, c.phase)
    }

    @Test
    fun `keep scanning restarts the 10 second clock`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        c.onFrame(FrameInput(NO_SURFACE_TIMEOUT_MS, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.NO_SURFACE, c.phase)

        c.keepScanning(12_000L)
        assertEquals(PlacementPhase.SCANNING, c.phase)
        c.onFrame(FrameInput(12_000L + NO_SURFACE_TIMEOUT_MS - 1, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
        c.onFrame(FrameInput(12_000L + NO_SURFACE_TIMEOUT_MS, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.NO_SURFACE, c.phase)
    }

    @Test
    fun `keep scanning is a no-op outside the no-surface card`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.keepScanning(1L)
        assertEquals(PlacementPhase.PLACED, c.phase)
    }

    @Test
    fun `a paused anchor recovers or fails at exactly 10 seconds`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))

        c.onFrame(FrameInput(1_000L, true, surfaceAvailable = false, anchorTracking = false))
        assertEquals(PlacementPhase.RECOVERING, c.phase)
        c.onFrame(FrameInput(1_000L + RECOVERY_TIMEOUT_MS - 1, true, surfaceAvailable = false, anchorTracking = false))
        assertEquals(PlacementPhase.RECOVERING, c.phase)
        c.onFrame(FrameInput(1_000L + RECOVERY_TIMEOUT_MS, true, surfaceAvailable = false, anchorTracking = false))
        assertEquals(PlacementPhase.RECOVERY_FAILED, c.phase)
        // Still one anchor, and nothing is searching: the card asks, the user decides.
        assertEquals(1, c.placementsCreated)
        assertFalse(c.wantsSurface)
        assertEquals(10_000L, RECOVERY_TIMEOUT_MS)
    }

    @Test
    fun `an anchor that re-tracks in time goes back to placed`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.onFrame(FrameInput(1_000L, true, surfaceAvailable = false, anchorTracking = false))
        assertEquals(PlacementPhase.RECOVERING, c.phase)
        c.onFrame(FrameInput(4_000L, true, surfaceAvailable = false, anchorTracking = true))
        assertEquals(PlacementPhase.PLACED, c.phase)
        // A new pause starts a fresh 10 s, not the remainder of the first.
        c.onFrame(FrameInput(5_000L, true, surfaceAvailable = false, anchorTracking = false))
        c.onFrame(FrameInput(5_000L + RECOVERY_TIMEOUT_MS - 1, true, surfaceAvailable = false, anchorTracking = false))
        assertEquals(PlacementPhase.RECOVERING, c.phase)
    }

    @Test
    fun `scan again after a failed recovery places once more`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.onFrame(FrameInput(1_000L, true, surfaceAvailable = false, anchorTracking = false))
        c.onFrame(FrameInput(1_000L + RECOVERY_TIMEOUT_MS, true, surfaceAvailable = false, anchorTracking = false))
        assertEquals(PlacementPhase.RECOVERY_FAILED, c.phase)

        c.resetPlacement(20_000L)
        assertEquals(PlacementPhase.SCANNING, c.phase)
        assertTrue(c.wantsSurface)
        assertEquals(FrameEffect.PLACE, c.onFrame(FrameInput(20_016L, true, surfaceAvailable = true)))
        assertEquals(2, c.placementsCreated)
    }

    // ── Transitions ───────────────────────────────────────────────────────────────────

    @Test
    fun `the first frame moves initializing to scanning`() {
        val c = AutoPlacementState()
        assertEquals(PlacementPhase.INITIALIZING, c.phase)
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
    }

    @Test
    fun `reset placement from placed drops the anchor and scans again`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(100L, true, surfaceAvailable = true))
        assertEquals(100L, c.placedAtMillis)

        c.resetPlacement(500L)
        assertFalse(c.hasPlacement)
        assertTrue(c.placementRequested)
        assertTrue(c.wantsSurface)
        assertEquals(PlacementPhase.SCANNING, c.phase)
        assertEquals(0L, c.placedAtMillis)

        assertEquals(FrameEffect.PLACE, c.onFrame(FrameInput(600L, true, surfaceAvailable = true)))
        assertEquals(2, c.placementsCreated)
        assertEquals(600L, c.placedAtMillis)
    }

    @Test
    fun `reset placement during tracking loss waits for tracking`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, true, surfaceAvailable = true))
        c.onFrame(FrameInput(10L, tracking = false, surfaceAvailable = false))
        c.resetPlacement(20L)
        assertEquals(PlacementPhase.TRACKING_LOST, c.phase)
        c.onFrame(FrameInput(30L, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
    }

    @Test
    fun `a start-up deadline only fires before the first frame, and a late frame ends it`() {
        val slow = AutoPlacementState()
        slow.cameraFailed()
        assertEquals(PlacementPhase.CAMERA_ERROR, slow.phase)
        // The camera was slow, not broken: its first frame clears the error and places.
        slow.requestPlacement()
        assertEquals(FrameEffect.NONE, slow.onFrame(FrameInput(0L, tracking = false, surfaceAvailable = false)))
        assertEquals(PlacementPhase.INITIALIZING, slow.phase)
        assertTrue(slow.hasCameraFrame)
        assertEquals(FrameEffect.PLACE, slow.onFrame(FrameInput(16L, true, surfaceAvailable = true)))
        assertEquals(1, slow.placementsCreated)

        val running = AutoPlacementState()
        running.requestPlacement()
        running.onFrame(FrameInput(0L, true, surfaceAvailable = false))
        running.cameraFailed()
        assertEquals(PlacementPhase.SCANNING, running.phase)
    }

    @Test
    fun `untracked frames before the first tracked one are start-up, not a loss`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        assertFalse(c.hasCameraFrame)
        // ARCore delivers a few untracked frames at every session start: no TRACKING_LOST
        // phase, no warning effect, no "paused" copy.
        repeat(30) { i ->
            assertEquals(
                FrameEffect.NONE,
                c.onFrame(FrameInput(i * 16L, tracking = false, surfaceAvailable = false)),
            )
            assertEquals(PlacementPhase.INITIALIZING, c.phase)
        }
        assertTrue(c.hasCameraFrame)
        c.onFrame(FrameInput(480L, tracking = true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
        // A real loss after that is still reported, once.
        assertEquals(FrameEffect.TRACKING_LOST, c.onFrame(FrameInput(496L, false, surfaceAvailable = false)))
        assertEquals(PlacementPhase.TRACKING_LOST, c.phase)
        assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(512L, false, surfaceAvailable = false)))
        c.onFrame(FrameInput(528L, true, surfaceAvailable = false))
        assertEquals(PlacementPhase.SCANNING, c.phase)
    }

    @Test
    fun `camera failure is refused once any frame arrived, even untracked`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.onFrame(FrameInput(0L, tracking = false, surfaceAvailable = false))
        c.cameraFailed()
        assertEquals(PlacementPhase.INITIALIZING, c.phase)
    }

    @Test
    fun `dismiss forgets the camera frame`() {
        val c = AutoPlacementState()
        c.onFrame(FrameInput(0L, tracking = true, surfaceAvailable = false))
        assertTrue(c.hasCameraFrame)
        c.dismiss()
        assertFalse(c.hasCameraFrame)
    }

    @Test
    fun `dismiss stops every frame effect`() {
        val c = AutoPlacementState()
        c.requestPlacement()
        c.dismiss()
        assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(0L, tracking = false, surfaceAvailable = false)))
        assertEquals(FrameEffect.NONE, c.onFrame(FrameInput(16L, tracking = true, surfaceAvailable = true)))
        assertEquals(PlacementPhase.INITIALIZING, c.phase)
    }

    @Test
    fun `the ticket carries both generations`() {
        val c = AutoPlacementState()
        val t0 = c.ticket
        val t1 = c.selectModel()
        assertEquals(AssetTicket(0, 0), t0)
        assertEquals(AssetTicket(0, 1), t1)
        c.dismiss()
        assertEquals(AssetTicket(1, 1), c.ticket)
    }

    @Test fun `failed anchor creation keeps request armed and emits no placement`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        assertEquals(FrameEffect.NONE, state.onFrame(FrameInput(0, true, true)) { false })
        assertTrue(state.wantsSurface)
        assertFalse(state.hasPlacement)
        assertEquals(FrameEffect.PLACE, state.onFrame(FrameInput(16, true, true)) { true })
        var commits = 0
        repeat(100) { state.onFrame(FrameInput(32, true, true, true)) { commits++; true } }
        assertEquals(0, commits)
        assertEquals(1, state.placementsCreated)
    }

    @Test fun `tracking loss cancels combined gestures without a new placement`() {
        val state = AutoPlacementState()
        state.requestPlacement()
        state.onFrame(FrameInput(0, true, true))
        assertTrue(state.beginAdjustment())
        assertTrue(state.beginAdjustment())
        state.endAdjustment()
        assertTrue(state.isAdjusting)
        state.onFrame(FrameInput(16, false, true, false))
        assertFalse(state.isAdjusting)
        assertFalse(state.beginAdjustment())
        state.onFrame(FrameInput(32, true, true, false))
        assertEquals(PlacementPhase.RECOVERING, state.phase)
        state.onFrame(FrameInput(48, true, true, true))
        assertEquals(PlacementPhase.PLACED, state.phase)
        assertEquals(1, state.placementsCreated)
    }

    @Test fun `double-tap toggles only a standing placement and selects it`() {
        val state = AutoPlacementState()
        var toggles = 0
        state.scaleToggleAction = { toggles++ }
        state.toggleBaseScale()
        assertEquals("nothing placed yet", 0, toggles)
        state.requestPlacement()
        state.onFrame(FrameInput(0, true, true)) { true }
        state.deselectPlacement()
        assertFalse(state.isSelected)
        state.toggleBaseScale()
        assertEquals(1, toggles)
        assertTrue("a double-tap on the object selects it too", state.isSelected)
        state.onFrame(FrameInput(16, false, true, false))
        state.toggleBaseScale()
        assertEquals("never during tracking loss", 1, toggles)
    }

    @Test fun `the selection ring is on by default`() {
        assertTrue(AutoPlacementState().showsSelectionRing)
    }

    @Test fun `resizing is allowed by default`() {
        assertTrue(AutoPlacementState().allowsScaling)
    }

    @Test fun `a real-size lock ignores scaleTo but keeps move and rotate`() {
        val state = AutoPlacementState()
        val scales = mutableListOf<Float>()
        var rotations = 0
        state.scaleAction = { scales += it }
        state.rotateAction = { rotations++ }
        state.moveAction = { _, _ -> true }
        state.requestPlacement()
        state.onFrame(FrameInput(0, true, true)) { true }
        state.selectPlacement()
        state.allowsScaling = false
        state.scaleTo(2f)
        assertTrue("a locked size never reaches the pivot", scales.isEmpty())
        state.rotateBy(15f)
        assertEquals(1, rotations)
        assertTrue(state.moveBy(0.1f, 0f))
        state.allowsScaling = true
        state.scaleTo(2f)
        assertEquals(listOf(2f), scales)
    }

    @Test fun `a real-size lock turns the double-tap into a plain selection`() {
        val state = AutoPlacementState()
        var toggles = 0
        state.scaleToggleAction = { toggles++ }
        state.allowsScaling = false
        state.requestPlacement()
        state.onFrame(FrameInput(0, true, true)) { true }
        state.deselectPlacement()
        state.toggleBaseScale()
        assertEquals("no resize while the size is locked", 0, toggles)
        assertTrue("the double-tap still selects the object", state.isSelected)
    }

    // ── The floor ─────────────────────────────────────────────────────────────────────

    @Test
    fun `the floor follows the lowest plane, not its jitter`() {
        val state = AutoPlacementState()
        assertEquals(null, state.floorHeight)
        state.onFloor(-1.30f)
        assertEquals(-1.30f, state.floorHeight)
        state.onFloor(-1.305f)
        assertEquals("half a centimetre is the plane's jitter", -1.30f, state.floorHeight)
        state.onFloor(-1.42f)
        assertEquals("a lower floor found replaces it", -1.42f, state.floorHeight)
        state.onFloor(null)
        assertEquals("a floor lost for a while keeps its height", -1.42f, state.floorHeight)
    }

    @Test
    fun `the camera height follows the phone in steps, not every frame`() {
        val state = AutoPlacementState()
        assertEquals(null, state.cameraHeight)
        state.onCamera(Position(y = 0.10f))
        assertEquals(0.10f, state.cameraHeight)
        state.onCamera(Position(y = 0.13f))
        assertEquals("three centimetres is a hand's sway", 0.10f, state.cameraHeight)
        state.onCamera(Position(y = -0.50f))
        assertEquals("crouching moves it", -0.50f, state.cameraHeight)
        state.onCamera(null)
        state.onCamera(Position(y = Float.NaN))
        assertEquals(-0.50f, state.cameraHeight)
        state.dismiss()
        assertEquals("a dismissed state knows no camera", null, state.cameraHeight)
    }

    // ── The scale range ───────────────────────────────────────────────────────────────

    @Test
    fun `scaleTo clamps to the scale range, 25 to 400 percent by default`() {
        val state = AutoPlacementState()
        val scales = mutableListOf<Float>()
        state.scaleAction = { scales += it }
        state.requestPlacement()
        state.onFrame(FrameInput(0, true, true)) { true }
        state.selectPlacement()
        assertEquals(0.25f..4f, state.scaleRange)
        state.scaleTo(9f)
        // A 1:16 miniature that may grow up to real size (#4731).
        state.scaleRange = 0.25f..16f
        state.scaleTo(9f)
        state.scaleTo(40f)
        assertEquals(listOf(4f, 9f, 16f), scales)
    }

    @Test
    fun `an unusable scale range falls back to the default one`() {
        val state = AutoPlacementState()
        state.scaleRange = 0f..2f
        assertEquals(0.25f..4f, state.usableScaleRange)
        state.scaleRange = 0.5f..Float.POSITIVE_INFINITY
        assertEquals(0.25f..4f, state.usableScaleRange)
        state.scaleRange = 0.01f..1f
        assertEquals(0.01f..1f, state.usableScaleRange)
    }
}
