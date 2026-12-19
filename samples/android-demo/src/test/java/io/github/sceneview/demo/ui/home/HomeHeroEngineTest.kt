package io.github.sceneview.demo.ui.home

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.demos.ViewerPanels
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.RootTab
import io.github.sceneview.math.Position
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Replaces the old carousel's retained-engine contract: only values now outlive the scene. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeHeroEngineTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `hiding the scene releases its renderer and returning restores its values`() {
        var active by mutableStateOf(true)
        val state = HomeModelViewerState()
        var made = 0
        var released = 0
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                HomeScene(state, active, onSamples = {}, viewer = {
                    DisposableEffect(Unit) {
                        made++
                        onDispose { released++ }
                    }
                })
            }
        }
        rule.runOnIdle {
            state.eye = Position(1f, 2f, 3f)
            state.distance = 4f
            state.gestureSeen = true
            active = false
        }
        rule.runOnIdle { assertEquals(1, released); active = true }
        rule.runOnIdle {
            assertEquals(2, made)
            assertEquals(Position(1f, 2f, 3f), state.eye)
            assertEquals(4f, state.distance)
            assertTrue(state.gestureSeen)
        }
    }

    @Test fun `Samples parks the same renderer and resumes it without recreating it`() {
        var visible by mutableStateOf(true)
        var made = 0
        var released = 0
        lateinit var lifecycle: androidx.lifecycle.Lifecycle
        val state = HomeModelViewerState()
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                HomeScene(state, active = true, visible = visible, onSamples = {}, viewer = {
                    lifecycle = it
                    DisposableEffect(Unit) {
                        made++
                        onDispose { released++ }
                    }
                })
            }
        }
        rule.runOnIdle { visible = false }
        rule.runOnIdle {
            assertEquals(androidx.lifecycle.Lifecycle.State.CREATED, lifecycle.currentState)
            assertEquals(1, made)
            assertEquals(0, released)
            visible = true
        }
        rule.runOnIdle {
            assertEquals(androidx.lifecycle.Lifecycle.State.RESUMED, lifecycle.currentState)
            assertEquals(1, made)
            assertEquals(0, released)
        }
    }

    @Test fun `Back from Samples or About returns to Home before closing its animation bar`() {
        val state = HomeModelViewerState()
        var tab by mutableStateOf(RootTab.Home)
        var barOpen by mutableStateOf(true)
        lateinit var back: OnBackPressedDispatcher
        rule.setContent {
            back = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            // RootScreen registers first. Keep the viewer mounted, replacing only the GPU scene.
            BackHandler(enabled = tab != RootTab.Home) { tab = RootTab.Home }
            HomeScene(state, active = true, visible = tab == RootTab.Home, onSamples = {}) {
                val panels = ViewerPanels(barOpen, listOf("Walk"), sheetVisible = false)
                BackHandler(enabled = panels.backEnabled(standalone = false, modelSwapped = false)) {
                    barOpen = false
                }
            }
        }
        for (destination in listOf(RootTab.Samples, RootTab.About)) {
            rule.runOnIdle { tab = destination }
            rule.runOnIdle { back.onBackPressed() }
            rule.runOnIdle {
                assertEquals("First Back from $destination", RootTab.Home, tab)
                assertTrue(barOpen)
            }
        }
        rule.runOnIdle { back.onBackPressed() }
        rule.runOnIdle { assertFalse(barOpen) }
    }

    @Test fun `no renderer exists while navigation shows the poster`() {
        var made = 0
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                HomeScene(HomeModelViewerState(), active = false, onSamples = {}, viewer = { made++ })
            }
        }
        rule.runOnIdle { assertEquals(0, made) }
    }

    @Test fun `an app starting on a deep link does not retain a home engine`() {
        var showRoot by mutableStateOf(false)
        val state = HomeModelViewerState()
        var made = 0
        var released = 0
        rule.setContent {
            SceneViewDemoTheme(darkTheme = false) {
                if (showRoot) HomeScene(state, active = true, onSamples = {}, viewer = {
                    DisposableEffect(Unit) {
                        made++
                        onDispose { released++ }
                    }
                })
            }
        }
        rule.runOnIdle { assertEquals(0, made); showRoot = true }
        rule.runOnIdle { assertEquals(1, made); showRoot = false }
        rule.runOnIdle { assertEquals(1, released) }
    }
}
