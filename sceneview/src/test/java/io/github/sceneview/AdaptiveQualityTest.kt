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
    private fun a05sFrameMs(quality: AdaptiveSavings) = when (quality) {
        full -> 200.0
        reduced -> 60.0
        else -> 35.0
    }

    /** The real cap and settle gate with a synthetic panel and Filament timeline. */
    private inner class Scene(
        val hz: Int = 60,
        val policy: FrameRatePolicy = FrameRatePolicy.OnDemand(),
        held: AdaptiveSavings? = null,
        private val lag: Int = 0,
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
        private val history = ArrayDeque<Pair<Long, Long>>()
        private val period = vsyncPeriodNanos(hz.toFloat())
        val adaptive = AdaptiveQuality(policy.maxFps, ::history, writes::add, held, log::add)

        private fun history(frames: Array<Renderer.FrameInfo>): Int {
            reads++
            if (lag > 0) {
                val count = minOf(frames.size, history.size - lag).coerceAtLeast(0)
                repeat(count) { i ->
                    val (begin, duration) = history[history.lastIndex - lag - i]
                    frames[i].beginFrame = begin
                    frames[i].gpuFrameDuration = duration
                }
                return count
            }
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
            frameCost: ((AdaptiveSavings) -> Double)? = null,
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
            cost = ((frameCost?.invoke(presented) ?: ms) * 1_000_000).toLong()
            if (lag > 0) {
                history.addLast(now to cost)
                if (history.size > lag + 4) history.removeFirst()
            }
            adaptive.afterFrame()
        }

        fun settle() {
            gate.requestRender() // ACTION_UP
            repeat(8) { tick(200.0, active = false, elapsed = 200_000_000) }
            assertTrue(gate.isSettled)
            assertEquals(full, presented)
        }

        /** The GPU cost and the time until the next accepted frame follow the actual preset. */
        fun swipe(durationMs: Int = 500, frameCost: (AdaptiveSavings) -> Double): AdaptiveSavings {
            val end = now + durationMs * 1_000_000L
            var elapsed = period
            var first: AdaptiveSavings? = null
            while (now + elapsed <= end) {
                tick(0.0, active = false, drag = true, elapsed = elapsed, frameCost = frameCost)
                if (first == null) first = presented
                assertEquals("Detail changed under the finger", first, presented)
                elapsed = period * maxOf(1, (cost + period - 1) / period)
            }
            settle()
            return checkNotNull(first)
        }

        fun pixels(ms: Int) {
            val scale = quality.resolutionScale.toDouble()
            val cost = ms * scale * scale
            val vsyncs = kotlin.math.ceil(cost * 1_000_000 / period).toLong()
            tick(cost, elapsed = period * vsyncs)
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
            while (now < end) pixels(ms)
            val expected = if (ms * 0.67 * 0.67 > 40) listOf(reduced, minimum) else listOf(reduced)
            assertEquals("$ms ms", expected, writes)
        }
    }

    @Test
    fun aCheapViewingAngleDoesNotTriggerAnUpgradeDuringTheSameDrag() = with(Scene(120)) {
        repeat(240) { tick(if (quality == full) 50.0 else 20.0) }
        repeat(240) { tick(8.0, drag = true) }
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
    fun aTrialWaitsForTheNextDragEvenWhenTheReleaseInvalidatesTheView() = with(Scene()) {
        repeat(11) {
            gate.requestRender()
            tick(100.0, active = false, drag = true, elapsed = 100_000_000)
        }
        gate.requestRender() // ACTION_UP also invalidates the view.
        repeat(10) { tick(100.0, active = false, elapsed = 100_000_000) }
        assertTrue(writes.isEmpty())
        tick(35.0, active = false, drag = true)
        assertEquals(reduced, presented)
    }

    @Test
    fun shortA05sSwipesStartAtTheLearnedStepAndStayThere() {
        for (ms in listOf(500, 1000)) for (lag in 0..2) with(Scene(90, lag = lag)) {
            settle()
            val swipes = List(4) { swipe(ms, ::a05sFrameMs) }
            assertEquals(listOf(full, reduced, minimum, minimum), swipes)
            assertTrue("Reduced: 200 to 60 ms" in log)
            assertTrue("Minimum: 60 to 35 ms" in log)
        }
    }

    @Test
    fun aColdFirstSwipeCanMissWarmupAndStillStartTheThirdAtReducedCost() = with(Scene(90, lag = 2)) {
        val swipes = List(4) { swipe { if (it == full) 200.0 else 35.0 } }
        assertEquals(listOf(full, full, reduced, reduced), swipes)
    }

    @Test
    fun aSingleTimingPerGestureStillBuildsEvidenceOnTheNextOne() = with(Scene(90, lag = 1)) {
        settle()
        val swipes = List(6) { swipe(150) { if (it == full) 200.0 else 35.0 } }
        assertEquals(listOf(full, full, reduced, reduced, reduced, reduced), swipes)
        assertTrue("Reduced: 200 to 35 ms" in log)
    }

    @Test
    fun interruptedTrialsAndEasyFramesAccumulateAcrossGestures() = with(Scene(60, lag = 2)) {
        settle()
        val swipes = List(5) { swipe { if (it == full) 200.0 else 35.0 } }
        assertEquals(listOf(full, reduced, reduced, reduced, reduced), swipes)
        assertTrue("Reduced: 200 to 35 ms" in log)
        // Each gesture is shorter than the recovery window. Expensive idle frames do not count.
        val light = List(5) { swipe(250) { 8.0 } }
        assertEquals(reduced, light.first())
        assertEquals(full, light.last())
    }

    @Test
    fun oneSlowMovingFrameAndItsRepeatedHistoryCannotSoftenTheNextGesture() = with(Scene(90, lag = 2)) {
        settle()
        assertEquals(full, swipe(150) { 200.0 })
        repeat(3) { assertEquals(full, swipe { 10.0 }) }
        assertTrue(writes.isEmpty())
    }

    @Test
    fun missingTimingsDoNotCountAsProofOfASavingOrAnotherSlowFrame() = with(Scene(90)) {
        settle()
        swipe { 200.0 }
        repeat(3) { assertEquals(reduced, swipe { 0.0 }) }
        assertFalse(log.any { "Reduced:" in it })
        assertEquals(reduced, swipe { 35.0 })
        assertEquals(reduced, swipe { 35.0 })
        assertTrue("Reduced: 200 to 35 ms" in log)
    }

    @Test
    fun aFailedTrialIsNotRepeatedBetweenShortGestures() = with(Scene(90, lag = 1)) {
        settle()
        val swipes = List(40) { swipe { 200.0 } }
        assertEquals(listOf(full, reduced, minimum), swipes.take(3))
        assertTrue(swipes.drop(3).all { it == full })
        assertEquals(1, log.count { it == "Full to Reduced" })
    }

    @Test
    fun aFreshSceneCanLearnAfterAnUnhelpfulTrial() = with(Scene()) {
        repeat(240) { tick(60.0) }
        tick(200.0, loading = true)
        repeat(240) { tick(if (quality == full) 60.0 else 25.0) }
        assertEquals(reduced, presented)
    }

    @Test
    fun shortSwipesRecoverFromMinimumEvenWithABatteryCap() {
        with(Scene(90, FrameRatePolicy.OnDemand(maxFps = 30), lag = 1)) {
            settle()
            repeat(4) { swipe(frameCost = ::a05sFrameMs) }
            val light = List(10) { swipe { 8.0 } }
            assertEquals(listOf(minimum, reduced, full), light.distinct())
            assertTrue(light.zipWithNext().all { (a, b) -> a.resolutionScale <= b.resolutionScale })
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
    fun unhelpfulTrialsReturnToTheLastUsefulStepWithoutATimer() {
        with(Scene()) {
            repeat(12_000) { tick(60.0) }
            assertEquals(listOf(reduced, minimum, full), writes)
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
    fun continuousRenderingDoesNotRepeatAnUnhelpfulExperiment() = with(Scene(policy = FrameRatePolicy.Continuous())) {
        repeat(2_000) { tick(60.0, active = false, elapsed = 66_666_668L) }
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
