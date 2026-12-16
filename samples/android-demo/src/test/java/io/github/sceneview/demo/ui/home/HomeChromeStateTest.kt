@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.sceneview.demo.ui.home

import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.SheetValue.Hidden
import androidx.compose.material3.SheetValue.PartiallyExpanded
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeChromeStateTest {
    @Test fun `the dock rail and navigation return before the sheet settles or leaves composition`() {
        for (current in listOf(PartiallyExpanded, Expanded)) {
            val hidden = homeSheetHidesChrome(current, Hidden, animating = true, travelAfterRelease = null)
            assertFalse(hidden)
            assertTrue(homeBottomChromeVisible(homeVisible = true, viewerSheetOpen = hidden, settingsSheetOpen = false))
            assertTrue(homeBottomChromeVisible(homeVisible = true, viewerSheetOpen = false, settingsSheetOpen = hidden))
        }
        assertFalse(homeSheetHidesChrome(Hidden, Hidden, animating = false, travelAfterRelease = null))
    }

    @Test fun `opening and moving between visible detents keep the controls out of the way`() {
        for (target in listOf(PartiallyExpanded, Expanded)) {
            assertTrue(homeSheetHidesChrome(Hidden, target, animating = true, travelAfterRelease = null))
            assertTrue(homeSheetHidesChrome(target, target, animating = false, travelAfterRelease = null))
        }
        assertTrue(homeSheetHidesChrome(Expanded, PartiallyExpanded, animating = true, travelAfterRelease = 20f))
    }

    @Test fun `a provisional Hidden target and an upward rebound never flash the controls`() {
        for (travel in listOf(null, 0f, -1f)) {
            assertTrue(homeSheetHidesChrome(Expanded, Hidden, animating = false, travelAfterRelease = travel))
        }
        assertTrue(homeSheetHidesChrome(Expanded, Expanded, animating = true, travelAfterRelease = -20f))
    }

    @Test fun `a released swipe reveals the controls as soon as the sheet continues down`() {
        assertFalse(homeSheetHidesChrome(PartiallyExpanded, Hidden, animating = false, travelAfterRelease = 1f))
    }
}
