package io.github.sceneview

import com.google.android.filament.Renderer
import com.google.android.filament.View.AmbientOcclusionOptions
import io.github.sceneview.utils.GlRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalSceneViewApi::class)
class AdaptiveQualityTest {
    private val full = AdaptiveSavings()
    private val reduced = AdaptiveSavings(0.67f)
    private val minimum = AdaptiveSavings(0.5f, hardShadows = true, noAmbientOcclusion = true)

    /** The real cap and settle gate with a synthetic panel and Filament timeline. */
    private inner class Scene(
        val hz: Int = 60,
        val policy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
        held: AdaptiveSavings? = null,
    ) {
        val gate = FrameRateGate()
        val writes = mutableListOf<AdaptiveSavings>()
        val log = mutableListOf<String>()
        val quality get() = writes.lastOrNull() ?: full
        var now = 1_000_000_000L
        var presented = full
        var reads = 0
        var timestamp: Long? = null
        private var lastPresent = 0L
        private var cost = 0L
        private val period = vsyncPeriodNanos(hz.toFloat())
        val adaptive = AdaptiveQuality(policy.maxFps, ::history, writes::add, held, log::add)

        private fun history(frames: Array<Renderer.FrameInfo>): Int {
            reads++
            frames[0].beginFrame = timestamp ?: now
            frames[0].gpuFrameDuration = cost
            return 1
        }

        fun tick(
            ms: Double,
            active: Boolean = true,
            drag: Boolean = false,
            loading: Boolean = false,
            accepted: Boolean = true,
            elapsed: Long = period,
            cameraPending: Boolean = false,
        ) {
            now += elapsed
            val awake = isSceneFrameActive(drag, false, cameraPending, active, loading, false, false)
            val requested = gate.isDirty
            if (!shouldPresentFrame(policy, now, lastPresent, period) { gate.shouldRender(awake, now) }) return
            adaptive.beforeFrame(now, active || policy is FrameRatePolicy.Continuous, requested, loading, drag)
            if (!accepted) return
            lastPresent = now
            presented = quality
            gate.didRender(now)
            cost = (ms * 1_000_000).toLong()
            adaptive.afterFrame()
        }

        fun pixels(ms: Int, drag: Boolean = false) {
            val scale = quality.resolutionScale.toDouble()
            val cost = ms * scale * scale
            val vsyncs = kotlin.math.ceil(cost * 1_000_000 / period).toLong()
            tick(cost, drag = drag, elapsed = period * vsyncs)
        }
    }

    @Test
    fun fiveCompilerStallsSpanningSecondsAtStartupOrAfterLoadingNeverSoftenAFastPhone() = with(Scene()) {
        repeat(2) {
            repeat(5) { tick(750.0, elapsed = 750_000_000) }
            repeat(120) { tick(10.0) }
            repeat(5) { tick(150.0) } // A new load must also discard the partial window.
            repeat(100) { tick(200.0, loading = true) }
        }
        assertTrue(writes.isEmpty())
    }

    @Test
    fun displayRefreshDoesNotSetTheQualityBudget() {
        for (hz in listOf(60, 90, 120)) with(Scene(hz)) {
            repeat(hz * 4) { tick(33.333334, accepted = it % (hz / 30) == 0) }
            assertTrue(reads > 0)
            assertTrue("$hz Hz", writes.isEmpty())
            repeat(hz) { tick(if (quality == full) 45.0 else 20.0) }
            assertEquals(listOf(reduced), writes)
        }
        with(Scene(120, FrameRatePolicy.Continuous(maxFps = 10))) {
            repeat(480) { tick(90.0, active = false) }
            assertTrue(reads > 0)
            assertTrue(writes.isEmpty())
        }
    }

    @Test
    fun aTwoMinuteOrbitHasNoRepeatedSwitchesEvenNearEitherThreshold() {
        for (ms in 34..90) with(Scene()) {
            val end = now + 120_000_000_000L
            while (now < end) pixels(ms, drag = true)
            val expected = if (ms * 0.67 * 0.67 > 40) listOf(reduced, minimum) else listOf(reduced)
            assertEquals("$ms ms", expected, writes)
        }
    }

    @Test
    fun aCheapViewingAngleDoesNotTriggerAnUpgradeDuringTheSameDrag() = with(Scene(120)) {
        repeat(12) {
            repeat(240) { tick(if (quality == full) 50.0 else 20.0, drag = true) }
            repeat(240) { tick(8.0, drag = true) }
        }
        assertEquals(listOf(reduced), writes)
        repeat(120) { tick(8.0) }
        assertEquals(full, presented)
    }

    @Test
    fun aSlowSceneParksAtFullQualityEvenIfTheFirstSharpFrameWasRefused() = with(Scene()) {
        repeat(200) { pixels(200) }
        assertEquals(listOf(reduced, minimum), writes)
        tick(200.0, active = false, accepted = false, elapsed = 600_000_000)
        assertFalse(gate.isSettled)
        assertEquals(minimum, presented)
        repeat(3) { tick(200.0, active = false, elapsed = 200_000_000) }
        assertTrue(gate.isSettled)
        assertEquals(full, presented)
        tick(50.0)
        assertEquals(minimum, presented)
        adaptive.restore()
        assertEquals(full, quality)
        val next = Scene()
        repeat(120) { next.tick(10.0) }
        assertTrue(next.writes.isEmpty())
    }

    @Test
    fun occasionalEditsStaySharpButASeriesOfChangesIsMotion() = with(Scene(held = reduced)) {
        repeat(10) {
            gate.requestRender()
            repeat(60) { tick(100.0, active = false) }
        }
        assertTrue(writes.isEmpty())
        repeat(10) {
            gate.requestRender()
            tick(100.0, active = false)
        }
        assertEquals(reduced, presented)
        repeat(60) { tick(100.0, active = false) }
        assertEquals(full, presented)
        assertTrue(gate.isSettled)
        assertEquals(0, reads)
    }

    @Test
    fun aStationaryCameraWaitingToResumeAnOrbitDoesNotLowerDetail() = with(Scene(90)) {
        repeat(18) { tick(100.0, drag = true, accepted = it % 9 == 0) }
        repeat(270) { tick(100.0, active = false, cameraPending = true, accepted = it % 9 == 0) }
        assertFalse(gate.isSettled)
        assertTrue(writes.toString(), writes.isEmpty())
        repeat(90) { tick(100.0, active = false) }
        assertTrue(gate.isSettled)
    }

    @Test
    fun aTrialDecidedOnTheLastMovingFrameDoesNotStartOnAStillImage() = with(Scene()) {
        repeat(11) {
            gate.requestRender()
            tick(100.0, active = false, drag = true, elapsed = 100_000_000)
        }
        assertTrue("Full to Reduced" in log)
        gate.requestRender() // ACTION_UP also invalidates the view.
        repeat(10) { tick(100.0, active = false, elapsed = 100_000_000) }
        assertTrue(writes.isEmpty())
    }

    @Test
    fun shortGesturesCannotInheritAnUnprovenSaving() = with(Scene()) {
        repeat(12) { tick(100.0, elapsed = 100_000_000) }
        assertEquals(reduced, presented)
        repeat(5) {
            repeat(10) { tick(100.0, active = false, elapsed = 100_000_000) }
            repeat(5) { tick(100.0, drag = true, elapsed = 100_000_000) }
            assertEquals(full, presented)
        }
    }

    @Test
    fun aCheaperModelCannotConfirmThePreviousModelsTrial() = with(Scene()) {
        repeat(12) { tick(100.0, elapsed = 100_000_000) }
        assertEquals(reduced, presented)
        tick(100.0, loading = true)
        repeat(120) { tick(20.0) }
        assertEquals(full, presented)
    }

    @Test
    fun reportsMissingThenAvailableTimingsOnceAndSkipsHistoryForForcedSavings() {
        with(Scene()) {
            repeat(120) { tick(0.0) }
            repeat(120) { tick(10.0) }
            assertEquals(1, log.count { "No usable" in it })
            assertEquals(1, log.count { "First GPU" in it })
        }
        with(Scene(held = reduced)) {
            repeat(120) { tick(10.0) }
            assertEquals(0, reads)
            assertEquals(1, log.count { "Forced" in it })
        }
    }

    @Test
    fun repeatedOrMissingTimingsAndOldLoadsCannotMakeAStreak() = with(Scene()) {
        repeat(60) { tick(200.0, loading = true) }
        assertEquals(0, reads)
        timestamp = now
        repeat(60) { tick(200.0) }
        timestamp = now
        repeat(100) { tick(200.0) }
        timestamp = null
        repeat(100) { tick(0.0) }
        assertTrue(writes.isEmpty())
    }

    @Test
    fun unhelpfulTrialsReturnToTheLastUsefulStepAndWaitBeforeRetrying() {
        with(Scene()) {
            repeat(3_000) { tick(60.0) }
            assertEquals(listOf(reduced, minimum, full), writes)
            repeat(1_000) { tick(if (quality == full) 60.0 else 25.0) }
            assertEquals(reduced, presented)
        }
        with(Scene()) {
            repeat(240) { tick(if (quality == full) 200.0 else 60.0) }
            assertEquals(listOf(reduced, minimum, reduced), writes)
        }
        with(Scene()) {
            repeat(240) { tick(if (quality == minimum) 25.0 else 60.0) }
            assertEquals(minimum, presented)
            assertTrue("Minimum: 60 to 25 ms" in log)
        }
    }

    @Test
    fun marginalGainsDoNotBuyLowerResolution() {
        for (lowered in listOf(34.0, 34.1)) with(Scene()) {
            repeat(180) { tick(if (quality == full) 40.0 else lowered) }
            assertEquals(if (lowered == 34.0) reduced else full, presented)
        }
    }

    @Test
    fun aLongDragDoesNotRepeatAnUnhelpfulExperiment() = with(Scene()) {
        repeat(2_000) { tick(60.0, drag = true, elapsed = 66_666_668L) }
        assertEquals(listOf(reduced, minimum, full), writes)
    }

    @Test
    fun earlyUpgradesBackOffAndAStableRecoveryResetsTheDelay() = with(Scene()) {
        val upgrades = mutableListOf<Long>()
        repeat(60 * 90) {
            val before = quality
            tick(if (before == full) 45.0 else 10.0)
            if (quality == full && before != full) upgrades += now
        }
        assertEquals(listOf(2L, 8L, 30L, 30L), upgrades.zipWithNext { a, b -> (b - a) / 1_000_000_000 })
        repeat(60 * 45) { tick(10.0) }
        repeat(20) {
            repeat(10) { tick(70.0) }
            assertEquals(reduced, quality)
            repeat(90) { tick(8.0) }
            assertEquals(full, quality)
            repeat(600) { tick(8.0) }
        }
    }

    @Test
    fun onlyDefaultOcclusionIsEligible() {
        val options = AmbientOcclusionOptions().apply {
            enabled = true
            quality = CREATION_SSAO_QUALITY
            upsampling = CREATION_SSAO_QUALITY
        }
        assertTrue(options.isSceneViewDefault())
        assertFalse(options.apply { radius = 0.1f }.isSceneViewDefault())
    }

    @Test
    fun cpuRasterizersIncludeEmulatorAndAngleWrappers() {
        for (name in listOf("SwiftShader", "ANGLE (SwiftShader Device)", "virgl (LLVMPIPE)", "softpipe")) {
            assertTrue(GlRenderer("Google", name, "").isCpuRasterizer())
        }
        assertTrue(GlRenderer("Google", "Translator", "ES 3.0 SwiftShader").isCpuRasterizer())
        assertFalse(GlRenderer("Qualcomm", "Adreno (TM) 610", "").isCpuRasterizer())
    }
}
