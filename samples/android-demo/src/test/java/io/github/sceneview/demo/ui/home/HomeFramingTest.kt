package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFramingTest {
    private val window = 890
    private val railAndTabs = 218
    private val resting = window - railAndTabs

    @Test fun viewerSheetNeverGainsTheSpaceReleasedByTheRail() {
        fun height(available: Int, requested: Boolean) =
            homeFramingHeight(available, window, railAndTabs, viewerSheet = requested, settingsSheet = false)

        assertEquals(resting, height(resting, requested = false))
        assertEquals("Rail fading", resting, height(resting, requested = true))
        assertEquals("Rail gone, sheet still measuring", resting, height(window, requested = true))
        assertEquals("Rail back during dismissal", resting, height(resting, requested = true))
        assertEquals(resting, height(resting, requested = false))
    }

    @Test fun settingsUsesTheSameFrameEvenIfSystemInsetsRemainAfterTheFade() {
        fun height(available: Int) =
            homeFramingHeight(available, window, railAndTabs, viewerSheet = false, settingsSheet = true)

        assertEquals(resting, height(window - 24))
        assertEquals(resting, height(resting))
    }

    @Test fun liveConstraintsWinOutsideSheetsAndOnResize() {
        assertEquals(window, homeFramingHeight(window, window, railAndTabs, false, false))
        assertEquals(500, homeFramingHeight(500, window, railAndTabs, true, true))
        assertEquals(400, homeFramingHeight(400, 400, 0, true, false))
        assertEquals(400, homeFramingHeight(400, 0, railAndTabs, true, false))
        assertEquals(182, homeFramingHeight(400, 400, railAndTabs, true, false))
    }
}
