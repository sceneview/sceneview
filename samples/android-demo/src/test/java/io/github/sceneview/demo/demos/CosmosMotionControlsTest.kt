package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.sceneview.demo.DemoScaffoldTestTags
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CosmosChrome
import io.github.sceneview.demo.demos.internal.CosmosFlight
import io.github.sceneview.demo.demos.internal.CosmosRig
import io.github.sceneview.demo.demos.internal.CosmosScene
import io.github.sceneview.demo.demos.internal.CosmosStop
import io.github.sceneview.demo.demos.internal.VoyageState
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CosmosMotionControlsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    @After
    fun resetSettings() {
        DemoSettings.qaMode = false
        DemoSettings.initialTab = null
    }

    @Test
    @Config(sdk = [35]) // Avoid API 34's lazy Parcel race in StateRestorationTester.
    fun galaxyRestoresDefaultAutoplayWhenMotionReturnsButKeepsAnExplicitPause() {
        val restoration = StateRestorationTester(composeRule)
        var motionEnabled = false
        lateinit var state: CosmosSceneState
        restoration.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motionEnabled) {
                state = rememberCosmosSceneState()
            }
        }
        composeRule.runOnIdle {
            assertEquals(CosmosStop(CosmosScene.Galaxy), state.requested)
            assertFalse(state.voyage.playing)
            motionEnabled = true
        }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.runOnIdle {
            assertTrue(state.voyage.autoplayEnabled)
            assertTrue(state.voyage.playing)
            state.voyage.stop(CosmosFlight(CosmosRig()))
        }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.runOnIdle {
            assertFalse(state.voyage.autoplayEnabled)
            assertFalse(state.voyage.playing)
        }
    }

    @Test
    @Config(sdk = [35])
    fun restoringGalaxyWithMotionOffHoldsTheVoyageWithoutClearingAutoplay() {
        val restoration = StateRestorationTester(composeRule)
        var motionEnabled = true
        lateinit var state: CosmosSceneState
        restoration.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides motionEnabled) {
                state = rememberCosmosSceneState()
            }
        }
        composeRule.runOnIdle {
            assertTrue(state.voyage.playing)
            motionEnabled = false
        }
        restoration.emulateSavedInstanceStateRestore()
        composeRule.runOnIdle {
            assertTrue(state.voyage.autoplayEnabled)
            assertFalse(state.voyage.playing)
        }
    }

    @Test
    fun motionOff_disablesAutoplayAndSpeed_keepsGravityRecenterAndSceneSwitch() {
        var selected by mutableStateOf(CosmosStop(CosmosScene.Star, spacetime = true))
        var timeScale by mutableStateOf(CosmosTimeScale.Normal)
        var autoplayPlayCalls = 0
        var speedCycleCalls = 0
        var recenterCalls = 0
        val voyage = VoyageState(autoplayEnabled = false)

        composeRule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides false) {
                SceneViewDemoTheme(darkTheme = false) {
                    CosmosScaffold(
                        selected = selected,
                        caption = R.string.demo_cosmos_spacetime_legend,
                        autoplayEnabled = voyage.autoplayEnabled,
                        voyagePlaying = voyage.playing,
                        animating = true,
                        timeScale = timeScale,
                        bloom = 0.45f,
                        onBack = {},
                        onAutoplayPause = {},
                        onAutoplayPlay = {
                            autoplayPlayCalls++
                            selected = selected.copy(spacetime = false)
                            voyage.resumeNow()
                        },
                        onCycleSpeed = {
                            speedCycleCalls++
                            timeScale = timeScale.next
                        },
                        onRecenter = { recenterCalls++ },
                        onPick = { picked -> selected = picked },
                        onBloomChange = {},
                        onAnimatingChange = {},
                        onResetSettings = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.demo_cosmos_dock_motion_off))
            .assertIsDisplayed()
        val autoplayUnavailable = context.getString(R.string.demo_cosmos_autoplay_unavailable)
        composeRule.onNodeWithContentDescription(autoplayUnavailable)
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(0, autoplayPlayCalls)
        assertEquals(CosmosStop(CosmosScene.Star, spacetime = true), selected)
        assertFalse(voyage.autoplayEnabled)
        assertTrue(voyage.leaving < 0f)

        val speedUnavailable = context.getString(R.string.demo_cosmos_speed_unavailable)
        composeRule.onNodeWithContentDescription(speedUnavailable)
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(0, speedCycleCalls)
        assertEquals(CosmosTimeScale.Normal, timeScale)

        val recenterLabel = context.getString(R.string.demo_cosmos_recenter_label)
        composeRule.onNodeWithContentDescription(recenterLabel)
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, recenterCalls)

        val burstStop = CosmosStop(CosmosScene.Burst)
        val gravityStop = CosmosStop(CosmosScene.Star, spacetime = true)
        composeRule.onNodeWithTag(CosmosChrome.switchTestTag(burstStop))
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(burstStop, selected)

        composeRule.onNodeWithTag(CosmosChrome.switchTestTag(gravityStop))
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(gravityStop, selected)
    }

    @Test
    fun motionOff_settingsShowsAnimateOffAndDisabledWithExplanation_whileBloomStaysEnabled() {
        var animatingChangeCalls = 0

        composeRule.setContent {
            var bloom by remember { mutableFloatStateOf(0.45f) }
            CompositionLocalProvider(LocalMotionEnabled provides false) {
                SceneViewDemoTheme(darkTheme = false) {
                    CosmosScaffold(
                        selected = CosmosStop(CosmosScene.Galaxy),
                        caption = R.string.ui_a_spiral_galaxy_of_60_000_stars,
                        autoplayEnabled = false,
                        voyagePlaying = false,
                        animating = true,
                        timeScale = CosmosTimeScale.Normal,
                        bloom = bloom,
                        onBack = {},
                        onAutoplayPause = {},
                        onAutoplayPlay = {},
                        onCycleSpeed = {},
                        onRecenter = {},
                        onPick = {},
                        onBloomChange = { bloom = it },
                        onAnimatingChange = { animatingChangeCalls++ },
                        onResetSettings = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription(context.getString(R.string.ui_bloom))
            .assertIsDisplayed()
            .assertIsEnabled()

        val animateLabel = context.getString(R.string.demo_geometry_animate)
        val motionOffNote = context.getString(R.string.demo_cosmos_motion_off_note)
        composeRule.onNodeWithText(motionOffNote).assertIsDisplayed()
        composeRule.onNodeWithText(animateLabel)
            .assertIsDisplayed()
            .assertIsOff()
            .assertIsNotEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(0, animatingChangeCalls)
        composeRule.onNodeWithText(animateLabel).assertIsOff()
    }

    @Test
    fun qaMode_disablesCosmosTimeControlsEvenWhenMotionLocalIsTrue() {
        DemoSettings.qaMode = true
        composeRule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides true) {
                SceneViewDemoTheme(darkTheme = false) {
                    CosmosScaffold(
                        selected = CosmosStop(CosmosScene.Galaxy),
                        caption = R.string.ui_a_spiral_galaxy_of_60_000_stars,
                        autoplayEnabled = true,
                        voyagePlaying = false,
                        animating = true,
                        timeScale = CosmosTimeScale.Normal,
                        bloom = 0.45f,
                        onBack = {},
                        onAutoplayPause = {},
                        onAutoplayPlay = {},
                        onCycleSpeed = {},
                        onRecenter = {},
                        onPick = {},
                        onBloomChange = {},
                        onAnimatingChange = {},
                        onResetSettings = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.demo_cosmos_dock_motion_off))
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.demo_cosmos_autoplay_unavailable))
            .assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(context.getString(R.string.demo_cosmos_speed_unavailable))
            .assertIsNotEnabled()

        composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.demo_geometry_animate))
            .assertIsOff()
            .assertIsNotEnabled()
    }

    @Test
    fun motionOn_keepsAutoplaySpeedAndAnimateInteractive() {
        var selected by mutableStateOf(CosmosStop(CosmosScene.Star, spacetime = true))
        var animating by mutableStateOf(true)
        var timeScale by mutableStateOf(CosmosTimeScale.Normal)
        val voyage = VoyageState(autoplayEnabled = false)
        val flight = CosmosFlight(CosmosRig())

        composeRule.setContent {
            CompositionLocalProvider(LocalMotionEnabled provides true) {
                SceneViewDemoTheme(darkTheme = false) {
                    CosmosScaffold(
                        selected = selected,
                        caption = R.string.demo_cosmos_spacetime_legend,
                        autoplayEnabled = voyage.autoplayEnabled,
                        voyagePlaying = voyage.playing,
                        animating = animating,
                        timeScale = timeScale,
                        bloom = 0.45f,
                        onBack = {},
                        onAutoplayPause = { voyage.stop(flight) },
                        onAutoplayPlay = {
                            selected = selected.copy(spacetime = false)
                            animating = true
                            voyage.resumeNow()
                        },
                        onCycleSpeed = { timeScale = timeScale.next },
                        onRecenter = {},
                        onPick = { selected = it },
                        onBloomChange = {},
                        onAnimatingChange = { animating = it },
                        onResetSettings = {},
                    ) {
                        Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(context.getString(R.string.demo_cosmos_dock_motion_off))
            .assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.demo_cosmos_autoplay_play))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(CosmosStop(CosmosScene.Star, spacetime = false), selected)
        assertTrue(voyage.autoplayEnabled)

        composeRule.onNodeWithContentDescription(context.getString(R.string.demo_cosmos_autoplay_pause))
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertFalse(voyage.autoplayEnabled)

        val initialSpeedLabel = context.getString(R.string.demo_cosmos_speed_label, CosmosTimeScale.Normal.label)
        composeRule.onNodeWithContentDescription(initialSpeedLabel)
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(CosmosTimeScale.Fast, timeScale)

        composeRule.onNodeWithTag(DemoScaffoldTestTags.SETTINGS_FAB).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(context.getString(R.string.demo_cosmos_motion_off_note)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.demo_geometry_animate))
            .assertIsEnabled()
            .assertIsOn()
            .performClick()
        composeRule.waitForIdle()
        assertFalse(animating)
        composeRule.onNodeWithText(context.getString(R.string.demo_geometry_animate)).assertIsOff()
    }
}
