package io.github.sceneview.demo.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.demoDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeStudioThemeTest {
    @get:Rule val rule = createComposeRule()

    private fun HomeStudioTheme.chrome(requestedDark: Boolean) = chromeDark(requestedDark, liveHome = true)

    @Test fun chromeSwitchesOnTheSecondFrameInTheNewPaletteInBothDirections() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        for (dark in listOf(true, false)) {
            // The previous HDR can still produce frames while the new one loads.
            assertEquals(!dark, theme.chrome(dark))
            val loading = theme.studioDark(dark, lightingReady = false)
            assertEquals(!dark, loading)
            repeat(5) { theme.onFrame(loading) }
            assertEquals(!dark, theme.chrome(dark))

            val ready = theme.studioDark(dark, lightingReady = true)
            assertEquals(dark, ready)
            // The first frame is still queued behind the buffer on screen.
            assertTrue(theme.onFrame(ready))
            assertEquals(!dark, theme.chrome(dark))
            // The second frame is drawn in the traversal that latches the first one.
            assertTrue(theme.onFrame(ready))
            assertEquals(dark, theme.chrome(dark))
            assertNull(theme.pendingSwitch)
            // The renderer keeps going only for the poster's three-frame drain.
            assertFalse(theme.onFrame(ready))
            assertFalse(theme.onFrame(ready))
        }
    }

    @Test fun chromeNeverWaitsForATextureUpdateOrAPosterCapture() {
        // On the Pixel 4a the chrome trailed the studio by up to 300 ms while it waited for a
        // texture update after three frames and a synchronous read-back. Neither is needed now.
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        repeat(2) { theme.onFrame(dark = true) }
        assertTrue(theme.chrome(requestedDark = true))
        assertNull(theme.bufferDark)
    }

    @Test fun posterBufferStillDrainsThreeFramesAndATextureUpdate() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onTextureUpdated()
        assertEquals(false, theme.bufferDark)
        repeat(2) {
            theme.onFrame(dark = true)
            theme.onTextureUpdated()
            assertNull(theme.bufferDark)
        }
        theme.onFrame(dark = true)
        // TextureView can skip buffers: the last submission alone is not proof.
        assertNull(theme.bufferDark)
        theme.onTextureUpdated()
        assertEquals(true, theme.bufferDark)
    }

    @Test fun reversingBeforeTheSecondFrameNeverFlashesTheChrome() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onFrame(dark = true)
        assertNotNull(theme.pendingSwitch)
        theme.onFrame(dark = false)
        assertNull(theme.pendingSwitch)
        repeat(3) {
            theme.onFrame(dark = false)
            assertFalse(theme.chrome(requestedDark = true))
        }
    }

    @Test fun reversingAfterTheChromeMovedRestartsTheBufferDrain() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        repeat(2) { theme.onFrame(dark = true) }
        assertTrue(theme.chrome(requestedDark = false))

        // A dark buffer can still arrive after the user switches back to light.
        theme.onFrame(dark = false)
        theme.onTextureUpdated()
        assertNull(theme.bufferDark)
        assertTrue(theme.chrome(requestedDark = false))
        theme.onFrame(dark = false)
        assertFalse(theme.chrome(requestedDark = false))
        theme.onFrame(dark = false)
        theme.onTextureUpdated()
        assertEquals(false, theme.bufferDark)
    }

    @Test fun aTimeoutReleasesTheChromeWhenNoSecondFrameComes() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onFrame(dark = true)
        val first = requireNotNull(theme.pendingSwitch)
        assertFalse(theme.chrome(requestedDark = true))
        theme.onSwitchTimeout(first)
        assertTrue(theme.chrome(requestedDark = true))
        assertNull(theme.pendingSwitch)

        // A timeout that fires after a newer switch began must not release that one.
        theme.onFrame(dark = false)
        val second = requireNotNull(theme.pendingSwitch)
        theme.onSwitchTimeout(first)
        assertTrue(theme.chrome(requestedDark = false))
        theme.onSwitchTimeout(second)
        assertFalse(theme.chrome(requestedDark = false))
    }

    @Test fun studioKeepsTheLastRenderedPaletteWhileLightingLoads() {
        val theme = HomeStudioTheme()
        assertEquals(true, theme.studioDark(requestedDark = true, lightingReady = false))
        theme.onFrame(dark = false)
        // One dark frame is out, then the user switches back before the light HDR is ready:
        // the floor, fog and sky stay with the dark HDR that is still on the stage.
        theme.onFrame(dark = true)
        assertEquals(true, theme.studioDark(requestedDark = false, lightingReady = false))
        assertEquals(false, theme.studioDark(requestedDark = false, lightingReady = true))
    }

    @Test fun posterAndOtherTabsNeverWaitForAParkedOrDisposedSurface() {
        val theme = HomeStudioTheme()
        assertEquals(true, theme.chromeDark(requestedDark = true, liveHome = true))
        theme.onFrame(dark = true)
        assertEquals(true, theme.chromeDark(requestedDark = false, liveHome = true))
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = false))
        theme.clear()
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = true))
        assertNull(theme.pendingSwitch)
    }

    @Test fun homeChromeThemeTimesOutAStalledSwitch() {
        val theme = HomeStudioTheme()
        var chromeDark: Boolean? = null
        var requestedDark: Boolean? = null
        rule.mainClock.autoAdvance = false
        rule.setContent {
            // Android is already dark; the studio has not rendered its first dark frame yet.
            SceneViewDemoTheme(darkTheme = true) {
                HomeChromeTheme(theme, liveHome = true) {
                    val dark = MaterialTheme.demoDarkTheme
                    val requested = LocalHomeShowroomDark.current
                    SideEffect {
                        chromeDark = dark
                        requestedDark = requested
                    }
                }
            }
        }
        // Frames arrive outside composition: publish the write before stepping the paused clock.
        rule.runOnUiThread { theme.onFrame(dark = false); Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        assertEquals(false, chromeDark)
        assertEquals(true, requestedDark)

        // One dark frame, then the renderer stalls: no second frame will release the chrome.
        rule.runOnUiThread { theme.onFrame(dark = true); Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(CHROME_SWITCH_TIMEOUT_MS / 2)
        rule.waitForIdle()
        assertEquals(false, chromeDark)
        rule.mainClock.advanceTimeBy(CHROME_SWITCH_TIMEOUT_MS)
        rule.waitForIdle()
        assertEquals(true, chromeDark)
    }
}
