package io.github.sceneview.demo.demos.internal
import io.github.sceneview.demo.demos.internal.englishCaptureCopy
import io.github.sceneview.demo.demos.internal.englishScanScopeCopy
import io.github.sceneview.demo.demos.internal.englishScanCopy


import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The capture's chrome says one thing at a time, and the same thing everywhere: a room is complete
 * only once its walls close it *and* its floor is covered, so the coaching line never says
 * "Room complete" over a floor the map still hatches; a cause that stops the scan is a banner with
 * its way out, never a "Next" line; the primary action names the step it leads to.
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
    fun `what stops the scan is a blocker, with its cause and the way out`() {
        assertEquals(CaptureCue.Blocked(ScanBlocker.TrackingLost), englishCaptureCopy.cue(englishScanCopy.TRACKING_LOST))
        assertEquals(CaptureCue.Blocked(ScanBlocker.TooDark), englishCaptureCopy.cue(englishScanCopy.TRACKING_LOST, dark = true))
        assertEquals(CaptureCue.Blocked(ScanBlocker.TooFast), englishCaptureCopy.cue(englishScanCopy.COACH_SLOWER))
        assertEquals(CaptureCue.Blocked(ScanBlocker.LowTexture), englishCaptureCopy.cue(englishScanCopy.COACH_LOW_TEXTURE))
        assertEquals(CaptureCue.Blocked(ScanBlocker.NoDepth), englishCaptureCopy.cue(englishScanCopy.COACH_NO_DEPTH))
        assertEquals(CaptureCue.Blocked(ScanBlocker.DepthLost), englishCaptureCopy.cue(englishScanCopy.COACH_DEPTH_LOST))
        assertEquals(CaptureCue.Blocked(ScanBlocker.Full), englishCaptureCopy.cue(englishScanCopy.SCAN_FULL))
        for (blocker in ScanBlocker.entries) {
            assertTrue(blocker.name, EnglishDemoStrings.get(blocker.cause).isNotBlank() && EnglishDemoStrings.get(blocker.wayOut).isNotBlank())
            assertNotEquals(blocker.name, blocker.cause, blocker.wayOut)
        }
    }

    @Test
    fun `a full scan's way out is the stop button, by its label`() {
        assertTrue(EnglishDemoStrings.get(ScanBlocker.Full.wayOut).contains(englishCaptureCopy.STOP_AND_REVIEW, ignoreCase = true))
    }

    @Test
    fun `everything else is the next step`() {
        assertEquals(CaptureCue.Next(englishScanCopy.ROOM_DONE), englishCaptureCopy.cue(englishScanCopy.ROOM_DONE))
        assertEquals(CaptureCue.Next(englishScanCopy.FLOOR_LEFT), englishCaptureCopy.cue(englishScanCopy.FLOOR_LEFT))
        val walk = englishScanScopeCopy.scanning(ScanScope.Area)
        assertEquals(CaptureCue.Next(walk), englishCaptureCopy.cue(walk))
        assertEquals(CaptureCue.Next(englishCaptureCopy.PAUSED_NEXT), englishCaptureCopy.cue(englishScanCopy.COACH_PAUSED))
        assertNull(englishCaptureCopy.cue(null))
        assertEquals("Next: $walk", englishCaptureCopy.nextLine(walk))
    }

    @Test
    fun `the steps follow the capture, scan then review then model`() {
        assertEquals(listOf("Scan", "Review", "Model"), ScanStep.entries.map { EnglishDemoStrings.get(it.label) })
        assertEquals(ScanStep.Scan, ScanStep.of(ScanPhase.Scanning))
        assertEquals(ScanStep.Scan, ScanStep.of(ScanPhase.Paused))
        assertEquals(ScanStep.Review, ScanStep.of(ScanPhase.Reviewing))
        assertEquals(ScanStep.Model, ScanStep.of(ScanPhase.Saving))
        assertEquals(ScanStep.Model, ScanStep.of(ScanPhase.SaveFailed))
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
    fun `the second line counts walls against the room, then the clock`() {
        assertEquals("3 of 4 walls · 0:42", englishCaptureCopy.detail("0:42", walls = 3, points = 1000))
        assertEquals("No walls yet · 0:42", englishCaptureCopy.detail("0:42", walls = 0, points = 1000))
        assertEquals("5 walls · 0:42", englishCaptureCopy.detail("0:42", walls = 5, points = 1000))
        assertEquals("0:42 · ${englishScanCopy.pointsCaptured(1234)}", englishCaptureCopy.detail("0:42", walls = null, points = 1234))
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
        assertEquals(CaptureChromeState(ScanBlocker.Full, false), CaptureChromeState.of(CaptureCue.Blocked(ScanBlocker.Full), false))
        assertEquals(CaptureChromeState(null, true), CaptureChromeState.of(CaptureCue.Next(englishScanCopy.ROOM_DONE), true))
    }

    @Test
    fun `Live Room's line says the time, the floor and the points, never a share`() {
        val line = englishCaptureCopy.honestDetail("0:42", 6.24f, 12_345, "floor", "points")
        assertEquals("0:42 · 67 ft² floor · 12,345 points", line)
        val british = CaptureCopy(BritishDemoStrings)
        val french = CaptureCopy(FrenchDemoStrings)
        assertEquals("0:42 · 6.2 m² floor · 12,345 points", british.honestDetail("0:42", 6.24f, 12_345, "floor", "points"))
        assertEquals("0:42 · 6,2 m² sol · 12 points", french.honestDetail("0:42", 6.24f, 12, "sol", "points"))
        assertEquals("0:01 · 0.0 m² floor · 1 point", british.honestDetail("0:01", 0f, 1, "floor", "point"))
        assertTrue(line, line.endsWith(" points"))
        assertFalse(line, "%" in line)
        assertTrue(englishCaptureCopy.honestDetail("0:01", 0f, 1, "floor", "point").endsWith("0.0 ft² floor · 1 point"))
    }
}
