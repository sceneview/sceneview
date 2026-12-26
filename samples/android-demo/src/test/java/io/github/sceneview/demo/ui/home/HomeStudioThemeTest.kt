package io.github.sceneview.demo.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.demoDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun chromeSwitchesOnTheFirstTextureUpdateAfterANewFrameInBothDirections() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        for (dark in listOf(true, false)) {
            theme.onRequest(dark)
            // The previous HDR can still produce frames while the new one loads.
            assertEquals(!dark, theme.chrome(dark))
            val loading = theme.studioDark(dark, lightingReady = false)
            assertEquals(!dark, loading)
            repeat(5) {
                theme.onFrame(loading)
                theme.onTextureUpdated()
            }
            assertNull(theme.pendingSwitch)
            assertEquals(!dark, theme.chrome(dark))

            val ready = theme.studioDark(dark, lightingReady = true)
            assertEquals(dark, ready)
            // The first frame is still queued behind the buffer on screen.
            assertTrue(theme.onFrame(ready))
            assertEquals(!dark, theme.chrome(dark))
            theme.onTextureUpdated()
            assertEquals(dark, theme.chrome(dark))
            assertNull(theme.pendingSwitch)
            assertNull(theme.bufferDark)
            // The renderer keeps going only for the poster's three-frame drain.
            assertTrue(theme.onFrame(ready))
            assertFalse(theme.onFrame(ready))
            assertFalse(theme.onFrame(ready))
        }
    }

    @Test fun submissionsAloneNeverReleaseTheChromeOrRestartItsTimeout() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onFrame(dark = true)
        val switch = requireNotNull(theme.pendingSwitch)
        repeat(5) {
            theme.onFrame(dark = true)
            assertEquals(switch, theme.pendingSwitch)
            assertFalse(theme.chrome(requestedDark = true))
            assertNull(theme.bufferDark)
        }
        theme.onTextureUpdated()
        assertTrue(theme.chrome(requestedDark = true))
        assertEquals(true, theme.bufferDark)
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

    @Test fun reversingBeforeTheUpdateCancelsEvenWhileTheOldLightingIsStillRendering() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onRequest(dark = true)
        repeat(2) { theme.onFrame(dark = true) }
        val cancelled = requireNotNull(theme.pendingSwitch)
        theme.onRequest(dark = false)
        assertNull(theme.pendingSwitch)
        theme.onTextureUpdated()
        assertFalse(theme.chrome(requestedDark = false))
        theme.onFrame(dark = true)
        theme.onTextureUpdated()
        theme.onSwitchTimeout(cancelled)
        assertFalse(theme.chrome(requestedDark = false))

        // Request dark again before the studio gets a chance to submit light.
        theme.onRequest(dark = true)
        theme.onFrame(dark = true)
        theme.onSwitchTimeout(cancelled)
        assertFalse(theme.chrome(requestedDark = true))
        theme.onTextureUpdated()
        assertTrue(theme.chrome(requestedDark = true))
    }

    @Test fun aReversedSubmissionCancelsThePendingSwitchAndRestartsTheDrain() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        repeat(2) { theme.onFrame(dark = true) }
        val cancelled = requireNotNull(theme.pendingSwitch)
        theme.onFrame(dark = false)
        assertNull(theme.pendingSwitch)
        theme.onTextureUpdated()
        theme.onSwitchTimeout(cancelled)
        assertFalse(theme.chrome(requestedDark = false))
        assertNull(theme.bufferDark)
    }

    @Test fun reversingAfterTheChromeMovedRestartsTheBufferDrain() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onFrame(dark = true)
        theme.onTextureUpdated()
        assertTrue(theme.chrome(requestedDark = false))

        theme.onFrame(dark = false)
        assertTrue(theme.chrome(requestedDark = false))
        theme.onTextureUpdated()
        assertFalse(theme.chrome(requestedDark = false))
        assertNull(theme.bufferDark)
        repeat(2) { theme.onFrame(dark = false) }
        theme.onTextureUpdated()
        assertEquals(false, theme.bufferDark)
    }

    @Test fun aTimeoutReleasesOnlyTheChromeWhenNoTextureUpdateComes() {
        val theme = HomeStudioTheme()
        theme.onFrame(dark = false)
        theme.onFrame(dark = true)
        val first = requireNotNull(theme.pendingSwitch)
        assertFalse(theme.chrome(requestedDark = true))
        theme.onSwitchTimeout(first)
        assertNull(theme.bufferDark)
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
                SyncHomeStudioTheme(theme, liveHome = true) {
                    HomeChromeOverlayTheme(theme) {
                        val dark = MaterialTheme.demoDarkTheme
                        val requested = LocalHomeShowroomDark.current
                        SideEffect {
                            chromeDark = dark
                            requestedDark = requested
                        }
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

        // The lighting can load for longer than the timeout without starting it.
        rule.mainClock.advanceTimeBy(CHROME_SWITCH_TIMEOUT_MS * 2)
        rule.waitForIdle()
        assertEquals(false, chromeDark)

        // No texture update. Even a second submission must leave the original deadline intact.
        rule.runOnUiThread { theme.onFrame(dark = true); Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(CHROME_SWITCH_TIMEOUT_MS / 2)
        rule.waitForIdle()
        assertEquals(false, chromeDark)
        rule.runOnUiThread { theme.onFrame(dark = true); Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(CHROME_SWITCH_TIMEOUT_MS / 2 + 64)
        rule.waitForIdle()
        assertEquals(true, chromeDark)
    }

    @Test fun paletteReleaseRecomposesOnlyNarrowChromeOverlayAndNotSceneHost() {
        val theme = HomeStudioTheme()
        var sceneRecompositions = 0
        var chromeRecompositions = 0
        var chromeDark: Boolean? = null
        var requestedDark: Boolean? = null

        rule.setContent {
            // Android is dark; the studio starts in light and will transition to dark.
            SceneViewDemoTheme(darkTheme = true) {
                SyncHomeStudioTheme(theme, liveHome = true) {
                    val requested = LocalHomeShowroomDark.current
                    SideEffect {
                        sceneRecompositions++
                        requestedDark = requested
                    }
                    HomeChromeOverlayTheme {
                        val dark = MaterialTheme.demoDarkTheme
                        SideEffect {
                            chromeRecompositions++
                            chromeDark = dark
                        }
                    }
                }
            }
        }

        // First frame pins the studio to light; chrome follows to light without recomposing scene.
        rule.runOnUiThread {
            theme.onFrame(dark = false)
            Snapshot.sendApplyNotifications()
        }
        rule.waitForIdle()
        assertEquals(false, chromeDark)
        assertEquals(true, requestedDark)
        val sceneBeforeSwitch = sceneRecompositions
        val chromeBeforeSwitch = chromeRecompositions

        // Studio renders a dark frame and TextureView acquires it -> only chrome recomposes (#5867).
        rule.runOnUiThread {
            theme.onFrame(dark = true)
            theme.onTextureUpdated()
            Snapshot.sendApplyNotifications()
        }
        rule.waitForIdle()
        assertEquals(true, chromeDark)
        assertEquals(
            "Releasing Home's chrome palette must not recompose the scene host",
            sceneBeforeSwitch,
            sceneRecompositions,
        )
        assertTrue(
            "Chrome overlay must recompose to apply the released palette",
            chromeRecompositions > chromeBeforeSwitch,
        )
    }
}
