package io.github.sceneview.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.View
import com.google.android.filament.View.ShadowType
import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.ViewQuality
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The clock and decisions run on the JVM. Only the Filament setters need instrumentation. */
@OptIn(ExperimentalSceneViewApi::class)
@RunWith(AndroidJUnit4::class)
class AdaptiveQualityViewTest {
    private val harness = RenderTestHarness()
    private val view get() = harness.view
    private val minimum = AdaptiveSavings(0.5f, hardShadows = true, noAmbientOcclusion = true)
    private val full = AdaptiveSavings()

    @After
    fun tearDown() = harness.destroy()

    @Test
    fun loweringAndRestoringReturnsAllOptionsIncludingTheOriginalScaler() = harness.runOnMain {
        val options = view.dynamicResolutionOptions
        val quality = ViewQuality(view)
        quality.write(AdaptiveSavings(0.67f))
        assertEquals(0.67f, view.dynamicResolutionOptions.minScale, 0f)
        assertTrue(view.ambientOcclusionOptions.enabled)
        quality.write(minimum)
        assertEquals(ShadowType.PCF, view.shadowType)
        assertFalse(view.ambientOcclusionOptions.enabled)
        assertTrue(view.dynamicResolutionOptions.enabled)
        assertEquals(0.5f, view.dynamicResolutionOptions.maxScale, 0f)
        quality.write(full)
        assertEquals(ShadowType.DPCF, view.shadowType)
        assertTrue(view.ambientOcclusionOptions.enabled)
        assertSame(options, view.dynamicResolutionOptions)
        assertFalse(options.enabled)
    }

    @Test
    fun customOptionsSurviveBothTransitions() = harness.runOnMain {
        view.shadowType = ShadowType.VSM
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { radius = 0.1f }
        view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { enabled = true }
        val quality = ViewQuality(view)
        for (settings in listOf(minimum, full)) {
            quality.write(settings)
            assertEquals(ShadowType.VSM, view.shadowType)
            assertTrue(view.ambientOcclusionOptions.enabled)
            assertTrue(view.dynamicResolutionOptions.enabled)
            assertEquals(1f, view.dynamicResolutionOptions.maxScale, 0f)
        }
    }

    @Test
    fun anAppCanTakeOverWhileLowered() = harness.runOnMain {
        val quality = ViewQuality(view)
        quality.write(minimum)
        view.shadowType = ShadowType.VSM
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = true }
        view.dynamicResolutionOptions = View.DynamicResolutionOptions().apply { enabled = true }
        quality.write(full)
        quality.write(minimum)
        assertTrue(view.ambientOcclusionOptions.enabled)
        assertEquals(ShadowType.VSM, view.shadowType)
        assertEquals(1f, view.dynamicResolutionOptions.maxScale, 0f)
    }
}
