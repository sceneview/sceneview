package io.github.sceneview

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import com.google.android.filament.Scene
import com.google.android.filament.View
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLog

@OptIn(ExperimentalSceneViewApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class AdaptiveQualityCompositionTest {
    @Implements(View::class)
    class OptionReads {
        var reads = 0
        @Implementation fun getDynamicResolutionOptions() = View.DynamicResolutionOptions().also { reads++ }
        @Implementation fun getAmbientOcclusionOptions() = View.AmbientOcclusionOptions().also { reads++ }
    }

    @Test
    @Config(shadows = [OptionReads::class])
    fun fixedPresetsReadEachOptionOnlyToApplyIt() {
        for (preset in listOf(RenderQuality.Default, RenderQuality.Cinematic, RenderQuality.Performance)) {
            val view = View.wrap(1L)
            view.applyStagedRenderQuality(preset, stagedSeeThrough = true)
            assertEquals(preset.name, 2, Shadow.extract<OptionReads>(view).reads)
        }
    }

    @Test
    fun disablingMultisamplingAndOcclusionSeparatelyRestoresTheStage() {
        val view = View.wrap(1L)
        view.applyCreationRenderDefaults()
        view.applyStagedRenderQuality(RenderQuality.Adaptive, stagedSeeThrough = true)
        val quality = ViewQuality(view)
        quality.write(AdaptiveSavings(noAntiAliasing = true))
        assertEquals(false, view.multiSampleAntiAliasingOptions.enabled)
        assertEquals(true, view.ambientOcclusionOptions.enabled)
        assertEquals(false, view.dynamicResolutionOptions.enabled)
        quality.write(AdaptiveSavings(noAmbientOcclusion = true))
        assertEquals(true, view.multiSampleAntiAliasingOptions.enabled)
        assertEquals(4, view.multiSampleAntiAliasingOptions.sampleCount)
        assertEquals(false, view.ambientOcclusionOptions.enabled)
        quality.write(AdaptiveSavings())
        assertEquals(true, view.ambientOcclusionOptions.enabled)
    }

    @Test
    fun anArViewNeverProbesOrAdaptsEvenWithTheProvider() = runTest {
        val view = View.wrap(1L)
        val scene = Scene.wrap(1L)
        val gate = FrameRateGate()
        filmicViews += view
        val composition = HeadlessComposition(this) {
            CompositionLocalProvider(LocalRenderQuality provides RenderQuality.Adaptive) {
                val preset = LocalRenderQuality.current
                assertNull(rememberAdaptiveQuality(preset, scene, view, false, FrameRatePolicy.OnDemand(), gate) {
                    error("Unexpected probe on an AR view")
                })
                LaunchedEffect(view) { view.applyStagedRenderQuality(preset, false) }
            }
        }
        try {
            composition.frame()
            assertEquals(false, view.ambientOcclusionOptions.enabled)
            assertEquals(false, view.bloomOptions.enabled)
        } finally {
            composition.dispose()
            filmicViews -= view
        }
    }

    @Test
    fun onlyAdaptiveProbesTheGpuAndInstallsFrameHooksAndLeavingItRestoresTheView() = runTest {
        val scene = Scene.wrap(1L)
        val view = View.wrap(1L)
        val original = view.dynamicResolutionOptions
        val dispatch = SceneFrameDispatch()
        val staged = mutableStateOf(false)
        val gate = FrameRateGate()
        val preset = mutableStateOf<RenderQuality?>(null)
        val policy = mutableStateOf<FrameRatePolicy>(FrameRatePolicy.Continuous())
        var hardware = false
        var probes = 0
        var hook: AdaptiveQuality? = null
        val composition = HeadlessComposition(this) {
            assertEquals(RenderQuality.Default, LocalRenderQuality.current)
            val quality = preset.value ?: LocalRenderQuality.current
            CompositionLocalProvider(LocalAdaptiveSavings provides AdaptiveSavings(0.67f)) {
                hook = rememberAdaptiveQuality(quality, scene, view, staged.value, policy.value, gate) {
                    probes++
                    hardware
                }
                LaunchedEffect(view, quality, staged.value) {
                    view.applyStagedRenderQuality(quality, staged.value)
                }
            }
        }
        try {
            for (quality in listOf(null, RenderQuality.Cinematic, RenderQuality.Performance)) {
                preset.value = quality
                composition.frame()
                assertNull(hook)
            }
            assertEquals(0, probes)
            preset.value = RenderQuality.Adaptive
            repeat(2) { composition.frame() }
            assertEquals(1, probes)
            assertNull("Software rendering keeps the default", hook)

            preset.value = RenderQuality.Performance
            composition.frame()
            hardware = true
            preset.value = RenderQuality.Adaptive
            repeat(2) { composition.frame() } // The probe runs in an effect after composition.
            assertEquals(2, probes)
            checkNotNull(hook).beforeFrame(true, false, true, 16_666_667L, dispatch)
            assertEquals(0.67f, view.dynamicResolutionOptions.maxScale, 0f)
            val active = hook
            policy.value = FrameRatePolicy.OnDemand()
            composition.frame()
            assertSame(active, hook)
            assertEquals(0.67f, view.dynamicResolutionOptions.maxScale, 0f)
            staged.value = true
            composition.frame()
            assertSame(original, view.dynamicResolutionOptions)
            assertEquals(true, view.multiSampleAntiAliasingOptions.enabled)
            checkNotNull(hook).beforeFrame(true, false, true, 16_666_667L, dispatch)
            assertEquals(0.67f, view.dynamicResolutionOptions.maxScale, 0f)
            preset.value = RenderQuality.Default
            composition.frame()
            assertNull(hook)
            assertSame(original, view.dynamicResolutionOptions)
            if (BuildConfig.DEBUG) {
                val logs = ShadowLog.getLogsForTag("SceneView").map { it.msg }
                assertEquals(1, logs.count { "Hardware probe: false" in it })
                assertEquals(1, logs.count { "Hardware probe: true" in it })
                assertEquals(2, logs.count { "Applied scale=0.67" in it })
            }
        } finally {
            composition.dispose()
        }
    }
}
