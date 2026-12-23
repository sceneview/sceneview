package io.github.sceneview.ar

import com.google.ar.core.TrackingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlacementFallbackTest {
    private val state = AutoPlacementState()
    private val attempts = mutableListOf<PlacementSource>()

    private fun frame(
        now: Long,
        surface: Boolean = false,
        estimated: Boolean = true,
        tracking: Boolean = true,
        anchor: TrackingState? = null,
        result: ((PlacementSource) -> PlacementAttempt)? = null,
    ): FrameEffect =
        state.onFrame(
            FrameInput(now, tracking, surface, anchor?.let { it == TrackingState.TRACKING }),
            estimated, anchorPaused = anchor == TrackingState.PAUSED,
        ) {
            attempts += it
            result?.invoke(it) ?: when (it) {
                PlacementSource.SURFACE -> PlacementAttempt.SETTLED
                PlacementSource.ESTIMATED -> PlacementAttempt.APPROXIMATE
            }
        }

    @Test
    fun `the default estimate is eligible at 600 milliseconds`() {
        assertEquals(600L, state.estimatedFallbackMillis)
        state.requestPlacement()
        assertEquals(FrameEffect.NONE, frame(20L))
        assertEquals(FrameEffect.NONE, frame(619L))
        assertTrue(attempts.isEmpty())
        assertEquals(FrameEffect.PLACE, frame(620L))
        assertEquals(listOf(PlacementSource.ESTIMATED), attempts)
        assertTrue(state.isEstimated)
        assertFalse(state.isSettled)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `a usable surface has priority when the estimate is due`() {
        state.requestPlacement()
        frame(0L)
        assertEquals(FrameEffect.PLACE, frame(600L, surface = true))
        assertEquals(listOf(PlacementSource.SURFACE), attempts)
        assertFalse(state.isEstimated)
        assertTrue(state.isSettled)
    }

    @Test
    fun `a null fallback waits for a surface`() {
        state.estimatedFallbackMillis = null
        state.requestPlacement()
        frame(0L)
        assertEquals(FrameEffect.NONE, frame(15_000L))
        assertTrue(attempts.isEmpty())
        assertEquals(FrameEffect.PLACE, frame(15_001L, surface = true))
        assertFalse(state.isEstimated)
    }

    @Test
    fun `a wall flow offers no estimate`() {
        state.requestPlacement()
        frame(0L, estimated = false)
        assertEquals(FrameEffect.NONE, frame(600L, estimated = false))
        assertTrue(attempts.isEmpty())
        assertEquals(FrameEffect.PLACE, frame(900L, surface = true, estimated = false))
    }

    @Test
    fun `only frames received while tracking count toward the estimate`() {
        state.requestPlacement()
        frame(0L, tracking = false)
        frame(5_000L)
        frame(5_500L, tracking = false)
        frame(10_000L)
        assertEquals(FrameEffect.NONE, frame(10_599L))
        assertEquals(FrameEffect.PLACE, frame(10_600L))
    }

    @Test
    fun `the reset starts a fresh estimate timer on the next tracked frame`() {
        state.resetPlacement(0L)
        assertEquals(FrameEffect.NONE, frame(900L))
        assertEquals(FrameEffect.NONE, frame(1_499L))
        assertEquals(FrameEffect.PLACE, frame(1_500L))
    }

    @Test
    fun `adopting the resolved world anchor settles the estimate without a second placement`() {
        state.requestPlacement()
        frame(0L)
        frame(600L)
        frame(700L, anchor = TrackingState.TRACKING)
        assertFalse(state.isSettled)
        state.onPlacementAnchor(PlacementSource.ESTIMATED, settled = true)
        frame(900L, anchor = TrackingState.TRACKING)
        assertTrue(state.isSettled)
        assertTrue(state.isEstimated)
        assertEquals(1, state.placementsCreated)
        state.resetPlacement(1_000L)
        assertFalse(state.isEstimated)
        assertFalse(state.isSettled)
    }

    @Test
    fun `the user is not sent back to an object whose anchor is being replaced`() {
        state.requestPlacement()
        frame(0L, surface = true)
        fun paused(now: Long, pending: Boolean) = state.onFrame(
            FrameInput(now, tracking = true, surfaceAvailable = false, anchorTracking = false),
            estimatedAvailable = false, anchorPaused = true, anchorPending = pending,
        ) { PlacementAttempt.UNAVAILABLE }
        paused(100L, pending = true)
        assertEquals(PlacementPhase.PLACED, state.phase)
        paused(1_200L, pending = false)
        assertEquals(PlacementPhase.RECOVERING, state.phase)
        frame(1_300L, anchor = TrackingState.TRACKING)
        assertEquals(PlacementPhase.PLACED, state.phase)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `a paused estimate gets one timeout of grace before normal recovery`() {
        state.requestPlacement()
        frame(0L)
        assertEquals(FrameEffect.PLACE, frame(600L))
        frame(650L, anchor = TrackingState.TRACKING)
        assertEquals(PlacementPhase.PLACED, state.phase)
        val deadline = 700L + AutoPlacementState.RECOVERY_TIMEOUT_MS
        for (now in listOf(700L, 1_500L, deadline - 1)) {
            assertEquals(FrameEffect.NONE, frame(now, anchor = TrackingState.PAUSED))
            assertEquals(PlacementPhase.PLACED, state.phase)
            assertFalse(state.isSettled)
        }
        frame(deadline, anchor = TrackingState.PAUSED)
        assertEquals(PlacementPhase.RECOVERING, state.phase)
        val failedAt = deadline + AutoPlacementState.RECOVERY_TIMEOUT_MS
        frame(failedAt, anchor = TrackingState.PAUSED)
        assertEquals(PlacementPhase.RECOVERY_FAILED, state.phase)
        frame(failedAt + 100L, anchor = TrackingState.TRACKING)
        assertEquals(PlacementPhase.PLACED, state.phase)
        state.onPlacementAnchor(PlacementSource.ESTIMATED, settled = true)
        frame(failedAt + 200L, anchor = TrackingState.TRACKING)
        assertEquals(PlacementPhase.PLACED, state.phase)
        assertTrue(state.isSettled)
        assertEquals(listOf(PlacementSource.ESTIMATED), attempts)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `a stopped estimate starts recovery immediately even before refinement`() {
        state.requestPlacement()
        frame(0L)
        frame(600L)
        frame(700L, anchor = TrackingState.PAUSED)
        frame(12_000L, anchor = TrackingState.STOPPED)
        assertEquals(PlacementPhase.RECOVERING, state.phase)
        frame(22_000L, anchor = TrackingState.STOPPED)
        assertEquals(PlacementPhase.RECOVERY_FAILED, state.phase)
    }

    @Test
    fun `a resolved world anchor recovers on the same schedule as a plane`() {
        state.requestPlacement()
        frame(0L)
        frame(600L)
        for (source in listOf(PlacementSource.ESTIMATED, PlacementSource.SURFACE)) {
            state.onPlacementAnchor(source, settled = true)
            frame(1_000L, anchor = TrackingState.PAUSED)
            assertEquals(PlacementPhase.RECOVERING, state.phase)
            frame(1_000L + AutoPlacementState.RECOVERY_TIMEOUT_MS, anchor = TrackingState.PAUSED)
            assertEquals(PlacementPhase.RECOVERY_FAILED, state.phase)
            frame(12_000L, anchor = TrackingState.TRACKING)
            assertEquals(PlacementPhase.PLACED, state.phase)
        }
    }

    @Test
    fun `retry waits after anchor failure and keeps the placement request alive`() {
        state.requestPlacement()
        val fail: (PlacementSource) -> PlacementAttempt = { PlacementAttempt.FAILED }
        assertEquals(FrameEffect.NONE, frame(0L, surface = true, result = fail))
        assertEquals(FrameEffect.NONE, frame(99L, surface = true, result = fail))
        assertEquals(FrameEffect.NONE, frame(100L, surface = true, result = fail))
        assertEquals(FrameEffect.NONE, frame(299L, surface = true, result = fail))
        assertEquals(2, attempts.size)
        assertTrue(state.placementRequested)
        assertEquals(FrameEffect.PLACE, frame(300L, surface = true))
    }

    @Test
    fun `moving from an estimate onto a plane updates the source without consuming a new request`() {
        state.requestPlacement()
        frame(0L)
        frame(600L)
        state.onPlacementAnchor(PlacementSource.SURFACE, settled = true)
        assertFalse(state.isEstimated)
        assertTrue(state.isSettled)
        assertEquals(1, state.placementsCreated)
    }

    @Test
    fun `a new plane can win while an estimated anchor cools down`() {
        state.requestPlacement()
        frame(0L)
        frame(600L) { PlacementAttempt.FAILED }
        frame(616L)
        assertEquals(listOf(PlacementSource.ESTIMATED), attempts)
        assertEquals(FrameEffect.PLACE, frame(632L, surface = true))
        assertEquals(listOf(PlacementSource.ESTIMATED, PlacementSource.SURFACE), attempts)
    }

    @Test
    fun `missing instant points retry every 100 ms without exponential backoff`() {
        state.requestPlacement()
        frame(0L)
        for (now in listOf(600L, 700L)) {
            frame(now) { PlacementAttempt.UNAVAILABLE }
            assertEquals(FrameEffect.NONE, frame(now + 99L))
        }
        assertEquals(FrameEffect.PLACE, frame(800L))
        assertEquals(List(3) { PlacementSource.ESTIMATED }, attempts)
    }

    @Test
    fun `an unavailable instant point never delays a detected plane`() {
        state.requestPlacement()
        frame(0L)
        frame(600L) { PlacementAttempt.UNAVAILABLE }
        assertEquals(FrameEffect.PLACE, frame(616L, surface = true))
        assertEquals(listOf(PlacementSource.ESTIMATED, PlacementSource.SURFACE), attempts)
    }

    @Test
    fun `a queued recenter expires during a long gesture`() {
        var failures = 0
        val request = RecenterRequest(PlacementSurface.SURFACE) { failures++ }
        request.onCameraTracking(true)
        assertTrue(request.request(100L))
        request.onFrame(2_099L, ready = false) { error("Gesture still active") }
        assertEquals(0, failures)
        request.onFrame(2_100L, ready = false) { error("Expired request") }
        request.onFrame(2_101L, ready = true) { error("Stale move after release") }
        assertEquals(1, failures)
    }

    @Test
    fun `recenter signals failure once after the last attempt and accepts a fresh request`() {
        var failures = 0
        val request = RecenterRequest(PlacementSurface.SURFACE) { failures++ }
        request.onCameraTracking(true)
        assertTrue(request.request(0L))
        for (now in listOf(0L, 100L, 300L, 700L, 1_500L)) {
            assertEquals(0, failures)
            request.onFrame(now, ready = true) { false }
        }
        assertEquals(1, failures)
        request.onFrame(2_000L, ready = true) { error("Retries exhausted") }
        assertTrue(request.request(2_001L))
        var moved = false
        request.onFrame(2_001L, ready = true) { moved = true; true }
        assertTrue(moved)
        assertEquals(1, failures)
    }

    @Test
    fun `recenter needs a placement and a tracked camera`() {
        val request = RecenterRequest(PlacementSurface.SURFACE) { error("Unexpected failure") }
        state.recenterAction = { request.request(0L) }
        request.onCameraTracking(true)
        assertFalse(state.recenter())
        state.requestPlacement()
        frame(0L, surface = true)
        assertTrue(state.recenter())

        request.onCameraTracking(false)
        assertFalse(state.recenter())
        request.onFrame(16L, ready = true) { error("Tracking loss must cancel the request") }
        frame(16L, tracking = false)
        request.onCameraTracking(true)
        assertFalse(state.recenter())
    }

    @Test
    fun `recenter refuses a placed wall even with a tracked camera`() {
        val request = RecenterRequest(PlacementSurface.WALL) { error("Unexpected failure") }
        request.onCameraTracking(true)
        state.recenterAction = { request.request(0L) }
        state.requestPlacement()
        frame(0L, surface = true, estimated = false)
        assertTrue(state.hasPlacement)
        assertFalse(state.recenter())
    }

    @Test
    fun `recenter waits for the gesture to end and retries a refused anchor`() {
        val request = RecenterRequest(PlacementSurface.SURFACE) { error("Unexpected failure") }
        request.onCameraTracking(true)
        state.recenterAction = { request.request(0L) }
        state.requestPlacement()
        frame(0L, surface = true)
        assertTrue(state.beginAdjustment())
        assertTrue(state.recenter())
        request.onFrame(16L, ready = false) { error("An active gesture defers recentering") }
        state.endAdjustment()

        var moves = 0
        request.onFrame(32L, ready = true) { moves++; false }
        request.onFrame(131L, ready = true) { error("The failed anchor is still in back-off") }
        request.onFrame(132L, ready = true) { moves++; true }
        request.onFrame(250L, ready = true) { error("A successful recenter consumes the request") }
        assertEquals(2, moves)
        assertEquals(1, state.placementsCreated)
    }
}
