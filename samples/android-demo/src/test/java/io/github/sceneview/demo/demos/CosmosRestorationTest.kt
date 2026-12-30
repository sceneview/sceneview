package io.github.sceneview.demo.demos

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CosmosCaptionFrames
import io.github.sceneview.demo.demos.internal.CosmosChrome
import io.github.sceneview.demo.demos.internal.CosmosFocus
import io.github.sceneview.demo.demos.internal.CosmosScene
import io.github.sceneview.demo.demos.internal.CosmosStop
import org.junit.After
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
@Config(sdk = [35]) // API 34 can lose the last lazy Parcel in StateRestorationTester.
class CosmosRestorationTest {
    @get:Rule val rule = createComposeRule()

    @After
    fun clearLaunchTab() {
        DemoSettings.initialTab = null
    }

    @Test
    fun starlightStaysOnStarAndWaitsForNewFramesAfterRestore() {
        val restoration = StateRestorationTester(rule)
        DemoSettings.initialTab = COSMOS_MODES.indexOf("starlight")
        lateinit var state: CosmosSceneState
        lateinit var frames: CosmosCaptionFrames
        restoration.setContent {
            state = rememberCosmosSceneState()
            frames = rememberCosmosCaptionFrames(state.requested, engine = null)
        }

        fun caption() = CosmosChrome.caption(state.requested, frames.presented, null, CosmosFocus.System)
        fun present(nanos: Long) = frames.onFrame(
            nanos, CosmosScene.Star, reveal = 1f, galaxyReady = false,
            meshesReady = true, worldReady = true, sequence = 0f,
        )

        rule.runOnIdle {
            assertNull(DemoSettings.initialTab)
            present(1L)
            present(2L)
            assertEquals(R.string.demo_cosmos_tap_planet, caption())
        }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(CosmosStop(CosmosScene.Star), state.opening)
            assertEquals(state.opening, state.requested)
            assertFalse(state.voyage.autoplayEnabled)
            assertFalse(state.voyage.playing)
            assertNull(caption())
            present(3L)
            assertNull(caption())
            present(4L)
            assertEquals(R.string.demo_cosmos_tap_planet, caption())
        }
    }

    @Test
    fun currentViewAndAutoplayOverrideLaunchDefaultsWithoutConsumingAnotherTab() {
        val restoration = StateRestorationTester(rule)
        DemoSettings.initialTab = COSMOS_MODES.indexOf("starlight")
        lateinit var state: CosmosSceneState
        restoration.setContent { state = rememberCosmosSceneState() }
        rule.runOnIdle {
            state.spacetime.value = true
            DemoSettings.initialTab = 0
        }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(0, DemoSettings.initialTab)
            assertEquals(CosmosStop(CosmosScene.Star, spacetime = true), state.requested)
            assertFalse(state.voyage.autoplayEnabled)
            state.spacetime.value = false
            state.scene.value = CosmosScene.Flow
            state.voyage.resumeNow()
        }
        restoration.emulateSavedInstanceStateRestore()
        rule.runOnIdle {
            assertEquals(CosmosStop(CosmosScene.Flow), state.requested)
            assertTrue(state.voyage.autoplayEnabled)
        }
    }
}
