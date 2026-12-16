package io.github.sceneview.demo.demos

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.sceneview.demo.demos.internal.ReleaseRetiredStudioResources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ViewerEnvironmentRetirementTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun viewerReleasesAfterTheSceneRebinds() {
        assertEquals(
            listOf("bind garden", "unbind garden", "bind studio", "release garden"),
            swap(releaseInParent = false),
        )
    }

    @Test
    fun parentReleaseFailsTheSameSafetyCheck() {
        // Negative control from 2e95f121168. Only the placement of the release changes.
        val failure = assertThrows(AssertionError::class.java) { swap(releaseInParent = true) }
        assertEquals(
            "Released a bound HDR: [bind garden, release garden, unbind garden, bind studio]",
            failure.message,
        )
    }

    @Test
    fun aLoadThatFinishesBeforeMeasurementWaitsForItsOwnRebind() {
        assertEquals(
            listOf(
                "bind garden", "unbind garden", "bind studio",
                "unbind studio", "bind night", "release garden", "release studio",
            ),
            swap(releaseInParent = false, superseded = true),
        )
    }

    @Suppress("UnusedBoxWithConstraintsScope") // Its measurement-time subcomposition is the subject.
    private fun swap(releaseInParent: Boolean, superseded: Boolean = false): List<String> {
        val current = mutableStateOf("garden")
        val retired = mutableListOf<String>()
        val events = mutableListOf<String>()
        var bound: String? = null
        var releasedWhileBound = false
        val release: (String) -> Unit = {
            events += "release $it"
            if (it == bound) releasedWhileBound = true
        }
        composeRule.setContent {
            // Read in the parent, so measurement receives the same snapshot as the viewer.
            val env = current.value
            if (releaseInParent) ReleaseRetiredStudioResources(env, retired, release)
            BoxWithConstraints {
                DisposableEffect(env) {
                    bound = env
                    events += "bind $env"
                    onDispose {
                        events += "unbind $env"
                        bound = null
                    }
                }
                if (!releaseInParent) ReleaseRetiredViewerLighting(env, retired, release)
            }
        }
        composeRule.runOnIdle {
            retired += current.value
            current.value = "studio"
            // Model a stale parent snapshot. The queue already includes the replacement,
            // but the scene has yet to receive the latest selection.
            if (superseded) retired += "studio"
        }
        if (superseded) composeRule.runOnIdle { current.value = "night" }
        return composeRule.runOnIdle {
            assertFalse("Released a bound HDR: $events", releasedWhileBound)
            assertEquals(current.value, bound)
            assertEquals(emptyList<String>(), retired)
            events.toList()
        }
    }
}
