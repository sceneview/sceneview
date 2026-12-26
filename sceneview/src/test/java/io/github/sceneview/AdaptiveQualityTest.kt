package io.github.sceneview

import com.google.android.filament.View.AmbientOcclusionOptions
import com.google.android.filament.View.QualityLevel
import io.github.sceneview.utils.GlRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** The decisions behind [RenderQuality.Adaptive], on frame costs written by hand. */
@OptIn(ExperimentalSceneViewApi::class)
class AdaptiveQualityTest {

    private var ladder = QualityLadder()
    private var nowMs = 0L

    /** Draws [count] frames, each [everyMs] long and costing [costMs] at the step it is drawn at. */
    private fun draw(
        count: Int,
        everyMs: Long = 16,
        policy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
        costMs: (QualityStep) -> Double,
    ): QualityStep {
        repeat(count) {
            nowMs += everyMs
            ladder.onFrame((costMs(ladder.step) * 1_000_000).toLong(), frameBudgetNanos(policy), nowMs * 1_000_000)
        }
        return ladder.step
    }

    private fun draw(count: Int, costMs: Int, policy: FrameRatePolicy = FrameRatePolicy.OnDemand()) =
        draw(count, policy = policy) { costMs.toDouble() }

    /** A scene limited by its pixels: [fullMs] at full resolution. */
    private fun pixels(fullMs: Int, fixedMs: Int = 0): (QualityStep) -> Double =
        { fixedMs + (fullMs - fixedMs) * it.savings.resolutionScale.toDouble().pow(2) }

    @Test
    fun aGpuThatHolds30FpsKeepsTheWholeLook() {
        assertEquals(QualityStep.Full, draw(1_000, costMs = 30))
    }

    @Test
    fun aStallShorterThanFiveFramesChangesNothing() {
        repeat(20) {
            assertEquals(QualityStep.Full, draw(4, costMs = 400))
            assertEquals(QualityStep.Full, draw(1, costMs = 10))
        }
    }

    @Test
    fun aLateSceneLosesResolutionFirstAndNothingElseIfThatIsEnough() {
        // Model Viewer on the Galaxy A05s (Adreno 610, 4.83.0) took 90 ms.
        draw(5, costMs = pixels(80))
        assertEquals(QualityStep.LowerResolution, ladder.step)
        assertEquals("36 ms is 27 fps", QualityStep.LowerResolution, draw(1_000, costMs = pixels(80)))
    }

    @Test
    fun aSceneAtFiveFpsEndsAtTheCheapestStepInTenFrames() {
        // Rolling balls on the same phone: 200 ms.
        assertEquals(QualityStep.Cheapest, draw(10, costMs = pixels(200)))
        assertEquals("nothing left to give up", QualityStep.Cheapest, draw(1_000, costMs = pixels(200)))
    }

    @Test
    fun aSceneThatIsNotSlowedByItsPixelsKeepsItsLook() {
        draw(16, costMs = 60)
        assertEquals("both steps tried, neither helped", QualityStep.Full, ladder.step)
        assertEquals("and not tried again at once", QualityStep.Full, draw(3_000, costMs = 60))
        assertEquals("but a minute later", QualityStep.LowerResolution, draw(1_000) { step ->
            if (step == QualityStep.Full) 60.0 else 25.0
        })
    }

    @Test
    fun anAppThatFixesTheResolutionItselfStillGetsCheaperShading() {
        val shadingOnly = { step: QualityStep -> if (step == QualityStep.Cheapest) 30.0 else 60.0 }
        assertEquals(QualityStep.Cheapest, draw(100, costMs = shadingOnly))
    }

    @Test
    fun aCheapestStepThatAddsNothingGoesBackToTheResolutionAlone() {
        val resolutionOnly = { step: QualityStep -> if (step == QualityStep.Full) 200.0 else 60.0 }
        assertEquals(QualityStep.LowerResolution, draw(100, costMs = resolutionOnly))
    }

    @Test
    fun aSceneBetween33And41MillisecondsDoesNotBlinkBetweenBlurredAndSharp() {
        for (fullMs in 34..90) {
            ladder = QualityLadder()
            var changes = 0
            var last = ladder.step
            repeat(60 * 120) {
                val step = draw(1, costMs = pixels(fullMs))
                if (step != last) changes++
                last = step
            }
            assertTrue("$fullMs ms changed $changes times in two minutes", changes <= 2)
        }
    }

    @Test
    fun aGoodPhoneGetsItsLookBackAfterEverySlowdownOfTheDay() {
        repeat(20) {
            draw(5, costMs = 80)
            val lowered = nowMs
            while (ladder.step != QualityStep.Full) draw(1, costMs = 8)
            assertTrue("slowdown $it: lowered for ${nowMs - lowered} ms", nowMs - lowered < 1_500)
            draw(60 * 60, costMs = 8)
        }
    }

    @Test
    fun aStepUpThatComesTooEarlyWaitsLongerButNeverMoreThanHalfAMinute() {
        // Cheap at 67 %, late at full resolution: what no scene limited by its pixels does.
        val trap = { step: QualityStep -> if (step == QualityStep.Full) 45.0 else 10.0 }
        val waits = mutableListOf<Long>()
        draw(5, costMs = trap)
        repeat(6) {
            val lowered = nowMs
            while (ladder.step != QualityStep.Full) draw(1, costMs = trap)
            waits += (nowMs - lowered) / 1_000
            draw(5, costMs = trap)
        }
        assertEquals(listOf(0L, 2L, 8L, 30L, 30L, 30L), waits)
    }

    @Test
    fun aSceneCappedAtTenFpsIsNotLateAtFiftyMilliseconds() {
        assertEquals(QualityStep.Full, draw(100, costMs = 50, FrameRatePolicy.OnDemand(maxFps = 10)))
        assertEquals(QualityStep.LowerResolution, draw(5, costMs = 50, FrameRatePolicy.OnDemand(maxFps = 60)))
    }

    @Test
    fun theLogSaysWhatEachStepBrought() {
        val lines = mutableListOf<String>()
        ladder = QualityLadder(log = lines::add)
        draw(20, costMs = pixels(200))
        assertEquals(
            listOf(
                "Full to LowerResolution, a frame takes 200 ms",
                "LowerResolution brought a frame from 200 to 89 ms",
                "LowerResolution to Cheapest, a frame takes 89 ms",
                "Cheapest brought a frame from 89 to 50 ms",
            ),
            lines,
        )
    }

    // ── Motion ──────────────────────────────────────────────────────────────────────────────────

    private val motion = SceneMotion()

    private fun isMoving(atMs: Long, active: Boolean = false, changed: Boolean = false) =
        motion.isMoving(active, changed, frameTimeNanos = 10_000_000_000L + atMs * 1_000_000)

    @Test
    fun aGestureIsMotionFromItsFirstFrame() {
        assertTrue(isMoving(atMs = 0, active = true))
    }

    @Test
    fun aSceneIsAtRestBeforeItsLastFrames() {
        isMoving(atMs = 0, active = true)
        assertTrue(isMoving(atMs = 299))
        assertFalse(isMoving(atMs = 300))
        assertTrue("the settle window must outlast the motion", REST_AFTER_NANOS < SETTLE_DURATION_NANOS)
    }

    @Test
    fun changesInARowAreMotion() {
        assertFalse(isMoving(atMs = 0, changed = true))
        assertTrue(isMoving(atMs = 200, changed = true))
        assertTrue(isMoving(atMs = 400, changed = true))
    }

    @Test
    fun aClockThatTicksOnceASecondNeverLeavesTheWholeLook() {
        for (second in 0L..10L) {
            assertFalse(isMoving(atMs = second * 1_000, changed = true))
            assertFalse(isMoving(atMs = second * 1_000 + 16))
        }
    }

    // ── What belongs to the app ─────────────────────────────────────────────────────────────────

    private fun defaultOcclusion() = AmbientOcclusionOptions().apply {
        enabled = true
        quality = CREATION_SSAO_QUALITY
        upsampling = CREATION_SSAO_QUALITY
    }

    @Test
    fun onlyUntouchedOptionsCountAsDefaults() {
        assertTrue(defaultOcclusion().isSceneViewDefault())
        assertFalse(defaultOcclusion().apply { radius = 0.1f }.isSceneViewDefault())
        assertFalse(defaultOcclusion().apply { quality = QualityLevel.HIGH }.isSceneViewDefault())
        assertFalse(defaultOcclusion().apply { enabled = false }.isSceneViewDefault())
    }

    // ── CPU rasterisers ─────────────────────────────────────────────────────────────────────────

    @Test
    fun aCpuRasterizerIsRecognisedBehindTheEmulatorAndAngle() {
        fun gl(renderer: String, version: String = "OpenGL ES 3.0") =
            GlRenderer(vendor = "Google Inc.", renderer = renderer, version = version)

        assertTrue(gl("Google SwiftShader").isCpuRasterizer())
        assertTrue(gl("Android Emulator OpenGL ES Translator (Google SwiftShader)").isCpuRasterizer())
        assertTrue(gl("ANGLE (Google, Vulkan 1.3.0 (SwiftShader Device (LLVM 10.0.0)))").isCpuRasterizer())
        assertTrue(gl("virgl (LLVMPIPE (LLVM 15.0.7, 256 bits))").isCpuRasterizer())

        assertFalse(gl("Adreno (TM) 610").isCpuRasterizer())
        assertFalse(gl("Mali-G715").isCpuRasterizer())
        assertFalse(gl("Android Emulator OpenGL ES Translator (Apple M3 Max)").isCpuRasterizer())
    }
}
