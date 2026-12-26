package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The capture's chrome says one thing at a time, and the same thing everywhere: a room is complete
 * only once its walls close it *and* its floor is covered, so the coaching line never says
 * "Room complete" over a floor the map still hatches; the primary action names the step it leads to.
 */
class CaptureChromeTest {

    @Test
    fun `walls closed over a floor still hatched is not a complete room`() {
        assertFalse(CaptureChrome.complete(wallsDone = true, floorShare = 0.3f))
        assertFalse(CaptureChrome.complete(wallsDone = false, floorShare = 1f))
        assertTrue(CaptureChrome.complete(wallsDone = true, floorShare = CaptureChrome.FLOOR_DONE_SHARE))
    }

    @Test
    fun `the coach never says room complete while the floor is left to scan`() {
        for (line in listOf(englishScanCopy.COACH_SCANNING, englishScanCopy.COACH_STILL, englishScanCopy.COACH_NOTHING_NEW)) {
            val said = englishScanScopeCopy.coaching(ScanScope.Room, line, walls = 4, done = true, floorLeft = true)
            assertNotEquals(line, englishScanCopy.ROOM_DONE, said)
            assertEquals(line, englishScanCopy.FLOOR_LEFT, said)
        }
        assertEquals(
            englishScanCopy.ROOM_DONE,
            englishScanScopeCopy.coaching(ScanScope.Room, englishScanCopy.COACH_SCANNING, walls = 4, done = true, floorLeft = false),
        )
    }

    @Test
    fun `the floor line says what is left and where to look for it`() {
        assertTrue(englishScanCopy.FLOOR_LEFT.contains("hatched", ignoreCase = true))
        assertFalse(englishScanCopy.FLOOR_LEFT.contains("complete", ignoreCase = true))
    }

    @Test
    fun `room complete names the stop button by its visible label`() {
        assertTrue(englishScanCopy.ROOM_DONE.contains(englishCaptureCopy.STOP_AND_REVIEW, ignoreCase = true))
    }

    @Test
    fun `the gauge is full only on a complete room`() {
        assertEquals(1f, CaptureChrome.share(completion = 1f, wallsDone = true, floorShare = 0.9f), 0f)
        val wallsOnly = CaptureChrome.share(completion = 1f, wallsDone = true, floorShare = 0.3f)
        assertTrue("walls closed, floor at 30 %: $wallsOnly", wallsOnly < 1f)
        assertTrue(wallsOnly >= ScanGuide.WALLS_SHARE)
        // More floor, more gauge, short of full until the floor is covered.
        assertTrue(CaptureChrome.share(1f, true, 0.6f) > wallsOnly)
        assertTrue(CaptureChrome.share(1f, true, 0.79f) < 1f)
        assertTrue(CaptureChrome.share(completion = 0.97f, wallsDone = false, floorShare = 1f) < 1f)
        assertEquals(0.4f, CaptureChrome.share(completion = 0.4f, wallsDone = false, floorShare = 0.2f), 1e-6f)
    }

    @Test
    fun `where to go next is said as the next step`() {
        assertEquals("Next: Walk over the hatched floor", englishCaptureCopy.nextLine("Walk over the hatched floor"))
    }

    @Test
    fun `the steps follow the capture, scan then review then model`() {
        assertEquals(listOf("Scan", "Review", "Model"), ScanStep.entries.map { EnglishDemoStrings.get(it.label) })
        assertEquals("Step 2 of 3: Review", englishCaptureCopy.stepDescription(ScanStep.Review))
    }

    @Test
    fun `the primary actions name the step they lead to`() {
        assertEquals("Stop and review", englishCaptureCopy.STOP_AND_REVIEW)
        assertFalse(englishCaptureCopy.STOP_AND_REVIEW.contains("save", ignoreCase = true))
        assertTrue(englishCaptureCopy.BUILD_MODEL.contains("model", ignoreCase = true))
        assertTrue(englishCaptureCopy.REVIEW_DETAIL.contains("model", ignoreCase = true))
    }

    @Test
    fun `the top line is the useful state, not the word scanning`() {
        val working = ScanActivity.Working
        assertEquals("Room · 72 % scanned", englishCaptureCopy.headline("Room", ScanPhase.Scanning, working, roomShare = 0.72f))
        assertEquals("Area · 131 ft² covered", englishCaptureCopy.headline("Area", ScanPhase.Scanning, working, covered = 12.2f))
        val british = CaptureCopy(BritishDemoStrings)
        assertEquals("Area · 12 m² covered", british.headline("Area", ScanPhase.Scanning, working, covered = 12.2f))
        assertEquals("Area · Nothing covered yet", englishCaptureCopy.headline("Area", ScanPhase.Scanning, working, covered = 0f))
        assertEquals("Object · Scanning", englishCaptureCopy.headline("Object", ScanPhase.Scanning, working))
        assertTrue(englishCaptureCopy.headline("Room", ScanPhase.Scanning, ScanActivity.Stuck, 0.5f).contains(englishScanCopy.STUCK))
        assertTrue(englishCaptureCopy.headline("Room", ScanPhase.Paused, ScanActivity.Paused, 0.5f).contains(englishScanCopy.PAUSED))
        // Past the capture the card says what is happening, never "Paused" over the build.
        assertEquals("Room · In review", englishCaptureCopy.headline("Room", ScanPhase.Reviewing, ScanActivity.Paused, 0.5f))
        assertEquals("Room · Building the model", englishCaptureCopy.headline("Room", ScanPhase.Saving, ScanActivity.Paused, 0.5f))
    }

    @Test
    fun `a haptic marks a blocker appearing, clearing, and the room completing, never every line`() {
        val scanning = CaptureChromeState(blocker = null, complete = false)
        val blocked = CaptureChromeState(blocker = ScanBlocker.TooFast, complete = false)
        val other = CaptureChromeState(blocker = ScanBlocker.TrackingLost, complete = false)
        val done = CaptureChromeState(blocker = null, complete = true)
        assertEquals(ScanHaptic.Blocked, CaptureChrome.haptic(scanning, blocked))
        assertEquals(ScanHaptic.Blocked, CaptureChrome.haptic(blocked, other))
        assertEquals(ScanHaptic.Cleared, CaptureChrome.haptic(blocked, scanning))
        assertEquals(ScanHaptic.Complete, CaptureChrome.haptic(scanning, done))
        assertNull(CaptureChrome.haptic(scanning, scanning))
        assertNull(CaptureChrome.haptic(blocked, blocked))
        assertNull(CaptureChrome.haptic(done, done))
        assertNull(CaptureChrome.haptic(done, scanning))
        assertEquals(CaptureChromeState(ScanBlocker.TooFast, false), CaptureChromeState.of(CaptureCue.Blocked(ScanBlocker.TooFast), false))
        assertEquals(CaptureChromeState(null, true), CaptureChromeState.of(CaptureCue.Next(englishScanCopy.ROOM_DONE), true))
    }
}
