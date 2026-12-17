package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeStudioThemeTest {
    @Test fun chromeWaitsForTheFirstTextureUpdateWithTheNewStudioInBothDirections() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onTextureUpdated()
        for (dark in listOf(true, false)) {
            fun chrome() = theme.chromeDark(requestedDark = dark, liveHome = true)

            // The previous HDR can still produce frames while the new one loads.
            assertEquals(!dark, chrome())
            val loading = theme.studioDark(dark, lightingReady = false)
            assertEquals(!dark, loading)
            theme.onFrame(loading)
            theme.onTextureUpdated()
            assertEquals(!dark, chrome())

            val ready = theme.studioDark(dark, lightingReady = true)
            assertEquals(dark, ready)
            theme.onFrame(ready)
            assertEquals(!dark, chrome())
            theme.onTextureUpdated()
            assertEquals(dark, chrome())
        }
    }

    @Test fun posterAndOtherTabsNeverWaitForAParkedOrDisposedSurface() {
        val theme = HomeStudioTheme()
        assertEquals(true, theme.chromeDark(requestedDark = true, liveHome = true))
        theme.onFrame(dark = true)
        theme.onTextureUpdated()
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = false))
        theme.clear()
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = true))
    }
}
