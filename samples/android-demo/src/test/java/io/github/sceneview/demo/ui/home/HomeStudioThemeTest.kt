package io.github.sceneview.demo.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.demoColorScheme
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
            assertEquals(!dark, theme.fadeTargetDark)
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
            assertEquals(dark, theme.fadeTargetDark)
            assertEquals(!dark, theme.chrome(dark))
            theme.onTextureUpdated()
            assertEquals(dark, theme.fadeTargetDark)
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
        assertEquals(false, theme.fadeTargetDark)
        assertNull(theme.pendingSwitch)
        theme.onTextureUpdated()
        assertFalse(theme.chrome(requestedDark = false))
        theme.onFrame(dark = true)
        theme.onTextureUpdated()
        theme.onSwitchTimeout(cancelled)
        assertEquals(false, theme.fadeTargetDark)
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
        assertEquals(false, theme.fadeTargetDark)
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
        assertNull(theme.fadeTargetDark)
        assertEquals(false, theme.chromeDark(requestedDark = false, liveHome = true))
        assertNull(theme.pendingSwitch)
    }

    private fun advanceAfterFrame(millis: Long, update: () -> Unit) {
        rule.runOnUiThread {
            update()
            Snapshot.sendApplyNotifications()
        }
        rule.mainClock.advanceTimeBy(millis)
        rule.waitForIdle()
    }

    @Test fun chromeColorsMoveBeforeTextureReleaseAndKeepMovingThroughIt() {
        val theme = HomeStudioTheme().apply { onFrame(dark = false) }
        val light = demoColorScheme(false)
        val dark = demoColorScheme(true)
        var background = Color.Unspecified
        var content = Color.Unspecified
        var released = false
        rule.mainClock.autoAdvance = false
        rule.setContent {
            SceneViewDemoTheme(darkTheme = true) {
                HomeChromeTheme(theme, liveHome = true) {
                    val surface = homeChromeColor { it.surfaceContainer }
                    val label = homeChromeContentColor(surface) { it.onSurface }
                    val shown = MaterialTheme.demoDarkTheme
                    SideEffect {
                        background = surface
                        content = label
                        released = shown
                    }
                }
            }
        }
        advanceAfterFrame(200) { theme.onFrame(dark = false) }
        assertEquals(light.surfaceContainer, background)
        assertEquals(light.onSurface, content)

        advanceAfterFrame(64) { theme.onFrame(dark = true) }
        assertFalse(released)
        assertTrue(background != light.surfaceContainer && background != dark.surfaceContainer)
        assertEquals(light.onSurface, content)

        advanceAfterFrame(48) { theme.onTextureUpdated() }
        assertTrue(released)
        assertEquals(dark.onSurface, content)
        assertTrue(background != dark.surfaceContainer)
        advanceAfterFrame(112) { theme.onFrame(dark = true) }
        assertEquals(dark.surfaceContainer, background)
        assertEquals(dark.onSurface, content)
    }

    @Test fun tabAndDockContentKeepContrastThroughTheFade() {
        val fades = listOf(0.25f, 0.5f, 0.75f).map { mutableStateOf(it) }
        rule.setContent {
            for (fade in fades) {
                CompositionLocalProvider(LocalHomeChromeFade provides fade) {
                    val surface = homeChromeColor { it.surfaceContainer }
                    val label = homeChromeContentColor(surface) { it.onSurfaceVariant }
                    val indicator = homeChromeColor { it.secondaryContainer }
                    val icon = homeChromeContentColor(indicator) { it.onSecondaryContainer }
                    val accent = dockColor { it.accent }
                    val action = dockAccentContentColor(accent)
                    val tool = dockContentChrome().onGlass
                    val glass = dockGlass(fade.value)
                    SideEffect {
                        fun checkContrast(name: String, foreground: Color, background: Color) {
                            val a = foreground.luminance() + 0.05f
                            val b = background.luminance() + 0.05f
                            val ratio = maxOf(a, b) / minOf(a, b)
                            assertTrue("$name at ${fade.value}: $ratio", ratio >= 3f)
                        }
                        checkContrast("Unselected tab", label, surface)
                        checkContrast("Selected icon", icon, indicator)
                        checkContrast("Dock action", action, accent)
                        checkContrast("Dock tool over white", tool, glass.compositeOver(Color.White))
                        checkContrast("Dock tool over black", tool, glass.compositeOver(Color.Black))
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun motionOffSnapsAtReleaseAndLeavingLiveHomeSnapsToTheRequest() {
        val theme = HomeStudioTheme().apply { onFrame(dark = false) }
        val motion = mutableStateOf(false)
        val live = mutableStateOf(true)
        val requested = mutableStateOf(true)
        var color = Color.Unspecified
        var hasFade = true
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motion.value) {
                SceneViewDemoTheme(darkTheme = requested.value) {
                    HomeChromeTheme(theme, liveHome = live.value) {
                        val surface = homeChromeColor { it.surfaceContainer }
                        val fade = LocalHomeChromeFade.current
                        SideEffect {
                            color = surface
                            hasFade = fade != null
                        }
                    }
                }
            }
        }
        advanceAfterFrame(80) { theme.onFrame(dark = true) }
        assertFalse(hasFade)
        assertEquals(demoColorScheme(false).surfaceContainer, color)
        advanceAfterFrame(16) { theme.onTextureUpdated() }
        assertFalse(hasFade)
        assertEquals(demoColorScheme(true).surfaceContainer, color)

        advanceAfterFrame(16) {
            motion.value = true
            requested.value = false
        }
        advanceAfterFrame(80) { theme.onFrame(dark = false) }
        assertTrue(hasFade)
        advanceAfterFrame(16) { live.value = false }
        assertFalse(hasFade)
        assertEquals(demoColorScheme(false).surfaceContainer, color)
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
}
