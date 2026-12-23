@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.SheetValue.Hidden
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBottomChromeTest {
    private fun sheet(initialValue: SheetValue = Hidden) = HomeSheetMotion(
        SheetState(
            enabledValues = setOf(Hidden, Expanded),
            positionalThreshold = { 1f },
            velocityThreshold = { 1f },
            initialValue = initialValue,
        )
    )

    @Test fun onlyHomeHidesTheRailAndTabsForEitherSheet() {
        val chrome = HomeChromeState()
        assertTrue(chrome.bottomChromeVisible(homeVisible = true))
        chrome.viewerRequested = true
        chrome.viewerSheet = sheet()
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
        chrome.settingsSheet = sheet()
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
        assertTrue(chrome.bottomChromeVisible(homeVisible = false))
        chrome.viewerRequested = false
        chrome.viewerSheet = null
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
    }

    @Test fun onlyAMeasuredCoveringRequestHoldsTheScene() {
        val viewer = sheet()
        val chrome = HomeChromeState().apply {
            onWindowSizeChanged(IntSize(411, 890), railVisible = true)
            railAndTabsPx = 218
            viewerRequested = true
            viewerSheet = viewer
        }
        assertFalse(chrome.holdSceneHeight)
        viewer.size = IntSize(411, 217)
        assertFalse(chrome.holdSceneHeight)
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
        viewer.size = IntSize(411, 218)
        assertTrue(chrome.holdSceneHeight)
        chrome.onWindowSizeChanged(IntSize(800, 890), railVisible = false)
        viewer.size = IntSize(640, 320)
        assertFalse(chrome.holdSceneHeight)
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
    }

    @Test fun aSheetShownBeforeItsFirstLayoutCoversWhatItAimsAt() {
        // Opening Settings from the menu on Home crashed here: "The offset was read before being initialized".
        val settings = sheet(initialValue = Expanded)
        settings.hasShown = true
        val chrome = HomeChromeState().apply {
            onWindowSizeChanged(IntSize(411, 890), railVisible = true)
            railAndTabsPx = 218
            settingsSheet = settings
        }
        settings.size = IntSize(411, 400)
        assertTrue(chrome.holdSceneHeight)
        settings.size = IntSize(411, 100)
        assertFalse(chrome.holdSceneHeight)
    }

    @Test fun bothSheetsMustCommitToDismissalBeforeControlsReturn() {
        // Hidden means opening until hasShown marks it as the final frame of dismissal.
        val viewer = sheet()
        val settings = sheet()
        val chrome = HomeChromeState().apply {
            viewerRequested = true
            viewerSheet = viewer
            settingsSheet = settings
        }
        viewer.hasShown = true
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
        settings.hasShown = true
        assertTrue(chrome.bottomChromeVisible(homeVisible = true))
        viewer.hasShown = false
        assertFalse(chrome.bottomChromeVisible(homeVisible = true))
    }
}
