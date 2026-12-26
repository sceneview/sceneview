package io.github.sceneview.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.Renderer
import com.google.android.filament.View
import com.google.android.filament.View.ShadowType
import io.github.sceneview.AdaptiveQuality
import io.github.sceneview.AdaptiveSavings
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.QualityMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What [io.github.sceneview.RenderQuality.Adaptive] writes to a real Filament view, driven by frame
 * costs written by hand: the emulator that runs this test has no GPU of its own to be slow with.
 */
@OptIn(ExperimentalSceneViewApi::class)
@RunWith(AndroidJUnit4::class)
class AdaptiveQualityViewTest {

    private lateinit var harness: RenderTestHarness
    private lateinit var adaptive: AdaptiveQuality
    private val view: View get() = harness.view

    private val memory = QualityMemory()
    private var frameId = 0
    private var costMs: (scale: Float) -> Float = { 0f }
    private var nowMs = 1_000L

    @Before
    fun setup() {
        harness = RenderTestHarness()
    }

    @After
    fun tearDown() {
        harness.destroy()
    }

    private fun openScene(isCpuRasterizer: Boolean = false) {
        adaptive = AdaptiveQuality(
            view = view,
            readFrames = { frames: Array<Renderer.FrameInfo> ->
                frames[0].frameId = ++frameId
                frames[0].beginFrame = nowMs * 1_000_000
                frames[0].gpuFrameDuration = (costMs(resolutionScale()) * 1_000_000).toLong()
                1
            },
            memory = memory,
            isCpuRasterizer = { isCpuRasterizer },
        ).apply { isEnabled = true }
    }

    private fun resolutionScale() = view.dynamicResolutionOptions.run { if (enabled) maxScale else 1f }

    /** Draws two seconds of a moving scene: long enough for both steps, and the frames ignored around them. */
    private fun move(isLoading: Boolean = false, costMs: (scale: Float) -> Float) {
        this.costMs = costMs
        repeat(125) { frame(active = true, isLoading = isLoading) }
    }

    private fun rest() {
        nowMs += 1_000
        frame(active = false)
    }

    private fun frame(active: Boolean, isLoading: Boolean = false) {
        nowMs += 16
        adaptive.beforeFrame(active, changed = false, isLoading, frameTimeNanos = nowMs * 1_000_000)
        adaptive.afterFrame(FrameRatePolicy.OnDemand())
    }

    private val rollingBalls = { scale: Float -> 200f * scale * scale }

    private fun assertWholeLook() {
        assertEquals(ShadowType.DPCF, view.shadowType)
        assertTrue(view.ambientOcclusionOptions.enabled)
        assertFalse(view.dynamicResolutionOptions.enabled)
        assertFalse(adaptive.owesFullLook)
    }

    private fun assertCheapestLook() {
        assertEquals(ShadowType.PCF, view.shadowType)
        assertFalse(view.ambientOcclusionOptions.enabled)
        assertEquals(0.5f, resolutionScale(), 0f)
        assertTrue(adaptive.owesFullLook)
    }

    @Test
    fun aSlowSceneIsLoweredWhileItMovesAndWholeAtRest() = harness.runOnMain {
        openScene()
        move(costMs = rollingBalls)
        assertCheapestLook()
        rest()
        assertWholeLook()
        frame(active = true)
        assertCheapestLook()
    }

    @Test
    fun aFastPhoneNeverTouchesTheView() = harness.runOnMain {
        openScene()
        move { 12f }
        assertWholeLook()
        rest()
        assertWholeLook()
    }

    @Test
    fun aLoadIsNoReasonToLowerAnything() = harness.runOnMain {
        openScene()
        move(isLoading = true) { 200f }
        assertWholeLook()
        // The first frames of the model that just loaded compile its shaders.
        costMs = { 200f }
        repeat(30) { frame(active = true) }
        costMs = { 12f }
        repeat(30) { frame(active = true) }
        assertWholeLook()
    }

    @Test
    fun theNextSceneStartsWhereTheLastOneEnded() = harness.runOnMain {
        openScene()
        move(costMs = rollingBalls)
        adaptive.isEnabled = false
        assertWholeLook()

        openScene()
        costMs = rollingBalls
        frame(active = true)
        assertCheapestLook()
    }

    @Test
    fun aSceneThatLeavesGivesTheViewBackAsItWas() = harness.runOnMain {
        val minScale = view.dynamicResolutionOptions.minScale
        openScene()
        move(costMs = rollingBalls)
        adaptive.isEnabled = false
        assertWholeLook()
        assertEquals(minScale, view.dynamicResolutionOptions.minScale, 0f)
    }

    @Test
    fun optionsTheAppSetStayAsTheyAre() = harness.runOnMain {
        view.shadowType = ShadowType.VSM
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { radius = 0.1f }
        view.dynamicResolutionOptions = view.dynamicResolutionOptions.apply { enabled = true; minScale = 0.8f }
        openScene()
        adaptive.held = AdaptiveSavings(resolutionScale = 0.5f, hardShadows = true, noAmbientOcclusion = true)
        move(costMs = rollingBalls)
        rest()
        assertEquals(ShadowType.VSM, view.shadowType)
        assertTrue(view.ambientOcclusionOptions.enabled)
        assertTrue(view.dynamicResolutionOptions.enabled)
        assertEquals(0.8f, view.dynamicResolutionOptions.minScale, 0f)
    }

    @Test
    fun anOptionTheAppWritesWhileLoweredIsItsOwn() = harness.runOnMain {
        openScene()
        move(costMs = rollingBalls)
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = true }
        rest()
        move(costMs = rollingBalls)
        assertTrue(view.ambientOcclusionOptions.enabled)
    }

    @Test
    fun oneSavingCanBeHeldAlone() = harness.runOnMain {
        openScene()
        adaptive.held = AdaptiveSavings(noAmbientOcclusion = true)
        move { 200f }
        assertFalse(view.ambientOcclusionOptions.enabled)
        assertEquals(ShadowType.DPCF, view.shadowType)
        assertFalse(view.dynamicResolutionOptions.enabled)
    }

    @Test
    fun aCpuRasterizerIsLeftAlone() = harness.runOnMain {
        openScene(isCpuRasterizer = true)
        move(costMs = rollingBalls)
        assertWholeLook()
    }
}
