package io.github.sceneview.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.View
import com.google.android.filament.View.ShadowType
import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.RenderQuality
import io.github.sceneview.ViewQuality
import io.github.sceneview.applyRenderQuality
import io.github.sceneview.applyStagedRenderQuality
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
    fun disablingOnlyAntialiasingRestoresTheEdgesChosenByTheStage() = harness.runOnMain {
        // FXAA lives in native Filament. A wrapped View in Robolectric always reads NONE.
        for (staged in listOf(false, true)) {
            view.applyStagedRenderQuality(RenderQuality.Adaptive, staged)
            val quality = ViewQuality(view)
            quality.write(AdaptiveSavings(noAntiAliasing = true))
            assertEquals(View.AntiAliasing.NONE, view.antiAliasing)
            assertFalse(view.multiSampleAntiAliasingOptions.enabled)
            assertTrue(view.ambientOcclusionOptions.enabled)
            assertFalse(view.dynamicResolutionOptions.enabled)
            quality.write(full)
            assertEquals(staged, view.multiSampleAntiAliasingOptions.enabled)
            assertEquals(if (staged) View.AntiAliasing.NONE else View.AntiAliasing.FXAA, view.antiAliasing)
        }
    }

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
    fun switchingFromAFixedPresetRestoresTheAdaptiveStartingPoint() = harness.runOnMain {
        for (preset in listOf(RenderQuality.Performance, RenderQuality.Cinematic)) {
            view.applyRenderQuality(preset)
            view.applyRenderQuality(RenderQuality.Adaptive)
            val quality = ViewQuality(view)
            quality.write(AdaptiveSavings(0.67f))
            assertEquals(0.67f, view.dynamicResolutionOptions.maxScale, 0f)
            assertEquals(ShadowType.DPCF, view.shadowType)
            quality.write(minimum)
            assertFalse(view.ambientOcclusionOptions.enabled)
            assertEquals(ShadowType.PCF, view.shadowType)
            quality.write(full)
            assertEquals(ShadowType.DPCF, view.shadowType)
            assertTrue(view.ambientOcclusionOptions.enabled)
            assertFalse(view.dynamicResolutionOptions.enabled)
        }
    }

    @Test
    fun switchingPresetsPreservesEditsToThePreviousPresetsOptions() = harness.runOnMain {
        view.applyRenderQuality(RenderQuality.Performance)
        view.shadowType = ShadowType.VSM
        view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { quality = View.QualityLevel.HIGH }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { upsampling = View.QualityLevel.HIGH }
        view.applyRenderQuality(RenderQuality.Adaptive)
        ViewQuality(view).write(minimum)
        assertEquals(ShadowType.VSM, view.shadowType)
        assertEquals(View.QualityLevel.HIGH, view.dynamicResolutionOptions.quality)
        assertEquals(View.QualityLevel.HIGH, view.ambientOcclusionOptions.upsampling)
        assertTrue(view.ambientOcclusionOptions.enabled)
    }

    @Test
    fun anInPlaceSharpnessEditDoesNotLeaveTheViewAtHalfResolution() = harness.runOnMain {
        val quality = ViewQuality(view)
        quality.write(minimum)
        view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { sharpness = 0.45f }
        quality.write(full)
        with(view.dynamicResolutionOptions) {
            assertFalse(enabled)
            assertFalse(homogeneousScaling)
            assertEquals(View.QualityLevel.LOW, this.quality)
            assertEquals(1f, maxScale, 0f)
            assertEquals(0.45f, sharpness, 0f)
        }
    }

    @Test
    fun anEditedBoundSurvivesWhileTheOtherBoundReturnsToItsDefault() = harness.runOnMain {
        val quality = ViewQuality(view)
        quality.write(AdaptiveSavings(0.67f))
        view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { maxScale = 0.9f }
        quality.write(full)
        assertFalse(view.dynamicResolutionOptions.enabled)
        assertEquals(0.5f, view.dynamicResolutionOptions.minScale, 0f)
        assertEquals(0.9f, view.dynamicResolutionOptions.maxScale, 0f)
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
