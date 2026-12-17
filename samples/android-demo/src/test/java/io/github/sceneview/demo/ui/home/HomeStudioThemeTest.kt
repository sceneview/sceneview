package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeStudioThemeTest {
    private fun HomeStudioTheme.presentBuffer() {
        onTextureUpdated()
        onPresented()
    }

    @Test fun chromeWaitsForTheBufferQueueToDrainInBothDirections() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.presentBuffer()
        for (dark in listOf(true, false)) {
            fun chrome() = theme.chromeDark(requestedDark = dark, liveHome = true)

            // The previous HDR can still produce frames while the new one loads.
            assertEquals(!dark, chrome())
            val loading = theme.studioDark(dark, lightingReady = false)
            assertEquals(!dark, loading)
            theme.onFrame(loading)
            theme.presentBuffer()
            assertEquals(!dark, chrome())

            val ready = theme.studioDark(dark, lightingReady = true)
            assertEquals(dark, ready)
            repeat(2) {
                assertEquals(true, theme.onFrame(ready))
                theme.presentBuffer()
                assertEquals(!dark, chrome())
            }
            assertEquals(false, theme.onFrame(ready))
            assertEquals(!dark, chrome())
            theme.presentBuffer()
            assertEquals(dark, chrome())
        }
    }

    @Test fun reversingASwitchRestartsTheWaitEvenWhenTheChromeAlreadyMatches() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.presentBuffer()
        repeat(2) { theme.onFrame(dark = true) }

        // A dark buffer can still arrive after the user switches back to light.
        repeat(2) {
            theme.onFrame(dark = false)
            theme.presentBuffer()
            assertNull(theme.bufferDark)
        }
        theme.onFrame(dark = false)
        theme.presentBuffer()
        assertEquals(false, theme.bufferDark)
    }

    @Test fun posterAndOtherTabsNeverWaitForAParkedOrDisposedSurface() {
        val theme = HomeStudioTheme()
        assertEquals(true, theme.chromeDark(requestedDark = true, liveHome = true))
        theme.onFrame(dark = true)
        theme.presentBuffer()
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = false))
        theme.clear()
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = true))
    }
}
