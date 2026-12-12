package io.github.sceneview.demo.demos.internal

import org.junit.Assert.*
import org.junit.Test

class LocalizedCopyTest {
    @Test fun `French cloud failures give plain next steps`() {
        val forbidden = Regex("ERROR_|ARCORE_|SHA-1|\\.md|YOLOX|TFLite|COCO")
        for (strings in listOf(EnglishDemoStrings, FrenchDemoStrings)) {
            for (blocker in CloudAnchorBlocker.entries) {
                val copy = blocker.blockedCopy(strings)
                for (message in listOfNotNull(blocker.message(strings), copy?.title, copy?.body)) {
                    assertFalse(message, forbidden.containsMatchIn(message))
                }
            }
        }
        assertTrue(CloudAnchorBlocker.ApiKeyMissing.message(FrenchDemoStrings).contains("AR"))
        assertEquals("Héberger", CloudAnchorFlowState(tracking = true, anchorPlaced = true,
            roomQuality = RoomQuality.Good).actionBar(FrenchDemoStrings).first().label)
    }

    @Test fun `localized scan coaching preserves blocker decisions`() {
        for (strings in listOf(EnglishDemoStrings, FrenchDemoStrings)) {
            val scan = ScanCopy(strings)
            val chrome = CaptureCopy(strings)
            assertEquals(CaptureCue.Blocked(ScanBlocker.TrackingLost), chrome.cue(scan.TRACKING_LOST))
            assertEquals(CaptureCue.Blocked(ScanBlocker.NoDepth), chrome.cue(scan.COACH_NO_DEPTH))
            assertEquals(CaptureCue.Blocked(ScanBlocker.Full), chrome.cue(scan.SCAN_FULL))
            assertEquals(CaptureCue.Next(chrome.PAUSED_NEXT), chrome.cue(scan.COACH_PAUSED))
            assertEquals(chrome.FLOOR_MOSTLY, chrome.roomLine(scan.ROOM_DONE, RoomDone.Plateau))
        }
    }

    @Test fun `French room controls use translated resources`() {
        assertEquals("Pièce suivante", ScanScopeCopy(FrenchDemoStrings).NEXT_ROOM)
        assertEquals("Effacer le placement", FrenchDemoStrings.get(io.github.sceneview.demo.R.string.spatial_clear))
    }
    @Test fun `French measure shares explain the dimensions and their provenance`() {
        val values = mapOf(ObjectDimension.Length to ObjectMeasureValue(800.0, ObjectMeasureProvenance.Manual))
        val text = objectMeasureShareText(values, FrenchDemoStrings)
        assertTrue(text, text.startsWith("Objet 800"))
        assertTrue(text, text.contains("saisi manuellement"))
        assertFalse(text, text.contains("entered manually"))
    }

}
