package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFramingTest {
    private val window = 890
    private val railAndTabs = 218
    private val resting = window - railAndTabs

    @Test fun sheetKeepsTheRestingFrameAsTheRailFades() {
        fun height(available: Int) = homeFramingHeight(available, window, railAndTabs, holdSceneHeight = true)

        assertEquals("Rail fading or returning", resting, height(resting))
        assertEquals("Rail gone, sheet still measuring", resting, height(window))
        assertEquals("System inset remains after the fade", resting, height(window - 24))
    }

    @Test fun liveConstraintsWinOutsideSheetsAndOnResize() {
        assertEquals(window, homeFramingHeight(window, window, railAndTabs, holdSceneHeight = false))
        assertEquals(500, homeFramingHeight(500, window, railAndTabs, holdSceneHeight = true))
        assertEquals(400, homeFramingHeight(400, 400, 0, holdSceneHeight = true))
        assertEquals(400, homeFramingHeight(400, 0, railAndTabs, holdSceneHeight = true))
    }
}
