package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A room is complete only once its walls close it *and* its floor is covered, so the coaching line
 * never says "Room complete" over a floor the map still hatches.
 */
class CaptureChromeTest {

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
}
