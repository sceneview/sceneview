package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeFramingTest {
    private val window = 890
    private val railAndTabs = 218
    private val resting = window - railAndTabs

    // One pixel per dp. Material caps the measured sheet width at 640 dp.
    private fun sceneHeight(
        width: Int = 411,
        height: Int = window,
        sheetHeight: Float = 320f,
        visibleTop: Float? = null,
    ): Int {
        val hold = homeSheetCoversRail(
            windowWidthPx = width,
            windowHeightPx = height,
            railAndTabsPx = railAndTabs,
            sheetWidthPx = minOf(width, 640),
            settledHeightPx = sheetHeight,
            visibleTopPx = visibleTop,
        )
        return homeFramingHeight(height, height, railAndTabs, hold)
    }

    @Test fun fullWidthPortraitSheetHoldsAtTheRailBoundary() {
        assertEquals(resting, sceneHeight())
        assertEquals(resting, sceneHeight(width = 640, sheetHeight = railAndTabs.toFloat()))
        assertEquals(resting, sceneHeight(visibleTop = resting.toFloat()))
    }

    @Test fun shortSheetLeavesTheSceneAtFullHeight() {
        assertEquals(window, sceneHeight(sheetHeight = railAndTabs - 1f))
        assertEquals(420, sceneHeight(width = 390, height = 420, sheetHeight = 210f))
    }

    @Test fun sheetCappedAtMaterialMaxWidthLeavesTheSceneAtFullHeight() {
        assertEquals(window, sceneHeight(width = 641))
        assertEquals(window, sceneHeight(width = 800, visibleTop = 100f))
    }

    @Test fun landscapeUsesTheAvailableHeightEvenInANarrowWindow() {
        assertEquals(411, sceneHeight(width = 600, height = 411))
    }

    @Test fun draggingBelowTheRailOverridesATallOpeningDetent() {
        assertEquals(window, sceneHeight(visibleTop = resting + 1f))
        assertEquals(resting, sceneHeight(visibleTop = resting - 1f))
    }

    @Test fun sheetKeepsTheRestingFrameAsTheRailFades() {
        fun height(available: Int) = homeFramingHeight(available, window, railAndTabs, holdSceneHeight = true)

        assertEquals("Rail fading or returning", resting, height(resting))
        assertEquals("Rail gone, sheet covers its space", resting, height(window))
        assertEquals("System inset remains after the fade", resting, height(window - 24))
    }

    @Test fun liveConstraintsWinOutsideSheetsAndOnResize() {
        assertEquals(window, homeFramingHeight(window, window, railAndTabs, holdSceneHeight = false))
        assertEquals(500, homeFramingHeight(500, window, railAndTabs, holdSceneHeight = true))
        assertEquals(400, homeFramingHeight(400, 400, 0, holdSceneHeight = true))
        assertEquals(400, homeFramingHeight(400, 0, railAndTabs, holdSceneHeight = true))
    }
}
