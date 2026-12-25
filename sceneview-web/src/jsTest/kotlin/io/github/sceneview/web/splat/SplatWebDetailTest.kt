package io.github.sceneview.web.splat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The rule that keeps a large scan from freezing a page on a weak device, without a browser:
 * [SplatDetailGovernor] and [FrameLatencyProbe] on their own, then both on a simulated device.
 */
class SplatWebDetailTest {

    /** The scan of the web demo. */
    private val scan = 233_808

    /** The clock of the governor tests: one 16 ms tick per sample. */
    private var now = 0.0

    /** Feeds [latenciesMs] to the governor, one tick apart; the answer is the last sample's. */
    private fun SplatDetailGovernor.sample(vararg latenciesMs: Int, limits: Boolean = true): Boolean {
        var changed = false
        latenciesMs.forEach {
            now += 16.0
            changed = onSample(it.toDouble(), limits, now)
        }
        return changed
    }

    private fun SplatDetailGovernor.draw() = onDrawn(budget)

    // ── SplatDetailGovernor ─────────────────────────────────────────────────────────────────

    @Test
    fun theFirstFramesDrawAFewThousandSplatsNotTheScan() {
        val governor = SplatDetailGovernor(scan)

        assertEquals(SplatDetailGovernor.START_BUDGET, governor.budget)
        assertTrue(governor.canAdapt)
        assertTrue(governor.isJudging, "the view must keep painting until the budget is judged")
    }

    @Test
    fun aCloudWithinTheFirstBudgetIsDrawnWholeAndNeverAdapts() {
        val governor = SplatDetailGovernor(5_000)

        assertEquals(5_000, governor.budget)
        assertFalse(governor.canAdapt)
        governor.draw()
        assertFalse(governor.sample(900, 900, 900))
        assertEquals(5_000, governor.budget)
        assertFalse(governor.isJudging)
    }

    @Test
    fun aDeviceThatKeepsUpReachesTheWholeScanInThreeSteps() {
        val governor = SplatDetailGovernor(scan)
        val budgets = mutableListOf(governor.budget)

        while (governor.budget < scan) {
            governor.draw()
            // The first sample after an order lands is not judged; two calm ones grow the budget.
            assertFalse(governor.sample(16))
            assertFalse(governor.sample(16))
            assertTrue(governor.sample(16))
            budgets += governor.budget
        }

        assertEquals(listOf(8_192, 32_768, 131_072, scan), budgets)
        governor.draw()
        assertFalse(governor.sample(16, 16, 16))
        assertFalse(governor.isJudging, "the whole scan is drawn calmly: the view may go idle")
    }

    @Test
    fun growthFollowsHowMuchRoomIsLeft() {
        val calm = SplatDetailGovernor(scan).also { it.draw() }
        assertTrue(calm.sample(16, 40, 40))
        assertEquals(16_384, calm.budget)

        val steady = SplatDetailGovernor(scan).also { it.draw() }
        assertTrue(steady.sample(16, 60, 66))
        assertEquals(10_240, steady.budget)

        val full = SplatDetailGovernor(scan).also { it.draw() }
        assertFalse(full.sample(16, 70, 80))
        assertEquals(8_192, full.budget)
        assertFalse(full.isJudging)
    }

    @Test
    fun samplesAreIgnoredUntilTheOrderForTheBudgetIsOnScreen() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        val asked = governor.budget

        // The sort for 32 768 is not on screen: these frames still draw 8 192.
        assertFalse(governor.sample(16, 16, 16, 16, 900, 900))
        assertEquals(asked, governor.budget)
        assertTrue(governor.isJudging)

        governor.draw()
        assertFalse(governor.sample(900), "slow, but it may be the frames of the order before")
        assertEquals(asked, governor.budget)
    }

    @Test
    fun aDeviceThatFallsBehindIsCutInProportionToAQuarterAtMostAndNeverUnderTheFirstBudget() {
        val governor = SplatDetailGovernor(scan)
        repeat(2) {
            governor.draw()
            governor.sample(16, 16, 16)
        }
        governor.draw()
        assertEquals(131_072, governor.budget)

        // 200 ms late, and a cut aims for 80 ms: two fifths of the splats.
        assertTrue(governor.sample(16, 200))
        assertEquals(52_428, governor.budget)
        governor.draw()
        assertTrue(governor.sample(16, 5_000))
        assertEquals(13_107, governor.budget)
        governor.draw()
        assertTrue(governor.sample(16, 5_000))
        assertEquals(8_192, governor.budget)
        governor.draw()
        assertFalse(governor.sample(16, 5_000, 5_000))
        assertEquals(8_192, governor.budget, "something is always drawn")
    }

    @Test
    fun aSlowFirstFrameAtTheFirstBudgetDoesNotStopTheRamp() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        // The first frame with splats also compiles their shader: half a second, once.
        assertFalse(governor.sample(16, 500))
        assertTrue(governor.isJudging)
        assertFalse(governor.sample(16))
        assertTrue(governor.isJudging, "one slow, one calm: still undecided")
        assertTrue(governor.sample(16))

        assertEquals(32_768, governor.budget)
    }

    @Test
    fun samplesThatNeverAgreeStopKeepingTheViewAwake() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        repeat(5) { governor.sample(16, 70) }
        assertTrue(governor.isJudging)
        governor.sample(16, 70)

        assertEquals(8_192, governor.budget)
        assertFalse(governor.isJudging)
    }

    @Test
    fun theBudgetDoesNotGrowOnFramesItDoesNotLimit() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        // Calm frames that do not show the cloud, or show it with fewer splats than the budget
        // because the caller asked for fewer, say nothing about what the budget costs.
        assertFalse(governor.sample(16, 16, 16, 16, 16, limits = false))
        assertEquals(8_192, governor.budget)
        assertFalse(governor.isJudging)
        assertEquals(-1.0, governor.takeRetryDelayMs(), "not held by slowness: nothing to retry")

        // But a device that falls behind is cut all the same.
        now += SplatDetailGovernor.WATCH_INTERVAL_MS
        assertTrue(governor.wantsSample(now, reopen = true))
        governor.sample(16, 16, 16)
        governor.draw()
        assertTrue(governor.sample(16, 400, limits = false))
        assertEquals(8_192, governor.budget)
    }

    @Test
    fun afterACutTheBudgetApproachesTheOldLimitInSmallStepsThenForgetsIt() {
        val governor = SplatDetailGovernor(scan)
        repeat(2) {
            governor.draw()
            governor.sample(16, 16, 16)
        }
        governor.draw()
        governor.sample(16, 200) // 131 072 was too much: back to 52 428
        governor.draw()

        while (governor.budget < 131_072) {
            val before = governor.budget
            assertTrue(governor.sample(16, 16, 16))
            assertEquals((before * 1.25).toInt(), governor.budget)
            governor.draw()
        }

        // Drawn calmly above what was too much: the load changed, growth is fast again.
        assertTrue(governor.sample(16, 16, 16))
        assertEquals(scan, governor.budget)
    }

    @Test
    fun aBudgetThatHoldsIsJudgedAgainOnlyWhenAskedAndASecondLater() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        assertFalse(governor.sample(16, 70, 80))
        val held = now

        // An idle page ticks for ever: without a reason, the budget is left alone.
        assertFalse(governor.wantsSample(held + 60_000.0, reopen = false))
        // The camera moved, but the last judgement is fresh.
        assertFalse(governor.wantsSample(held + 100.0, reopen = true))
        assertFalse(governor.sample(900, 900, 900), "not sampled: nothing is judged")
        assertEquals(32_768, governor.budget)

        now = held + SplatDetailGovernor.WATCH_INTERVAL_MS
        assertTrue(governor.wantsSample(now, reopen = true))
        assertTrue(governor.isJudging)
        assertTrue(governor.sample(16, 300))
        assertEquals(8_738, governor.budget)
    }

    @Test
    fun noSampleIsWantedWhileAnOrderIsOnItsWay() {
        val governor = SplatDetailGovernor(scan)

        assertFalse(governor.wantsSample(now, reopen = true), "nothing drawn yet")
        governor.draw()
        assertTrue(governor.wantsSample(now, reopen = false))
        governor.sample(16, 16, 16)
        assertFalse(governor.wantsSample(now, reopen = true), "the larger budget is not on screen")
    }

    @Test
    fun aBudgetHeldBySlowSamplesAsksForThreeMoreJudgementsFurtherAndFurtherApart() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        val second = SplatDetailGovernor.WATCH_INTERVAL_MS
        assertEquals(-1.0, governor.takeRetryDelayMs(), "still judging: nothing to retry yet")

        // The page was still loading: slow, but not because of 8 192 splats.
        for (delay in listOf(second, 2 * second, 4 * second)) {
            assertFalse(governor.sample(16, 300, 300))
            assertEquals(delay, governor.takeRetryDelayMs())
            assertEquals(-1.0, governor.takeRetryDelayMs(), "asked once per hold")
            now += delay
            assertTrue(governor.wantsSample(now, reopen = true))
        }
        assertFalse(governor.sample(16, 300, 300))
        assertEquals(-1.0, governor.takeRetryDelayMs(), "a device that is simply slow is left alone")
    }

    @Test
    fun aRetryThatFindsTheDeviceCalmGrowsTheBudgetAndStartsTheRetriesAgain() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 300, 300)
        governor.takeRetryDelayMs()
        now += SplatDetailGovernor.WATCH_INTERVAL_MS
        governor.wantsSample(now, reopen = true)

        assertTrue(governor.sample(16, 16, 16))
        assertEquals(32_768, governor.budget)
        governor.draw()
        assertFalse(governor.sample(16, 70, 80))

        assertEquals(SplatDetailGovernor.WATCH_INTERVAL_MS, governor.takeRetryDelayMs())
    }

    @Test
    fun aCutAimsInsideTheBandWhereTheBudgetHolds() {
        assertTrue(SplatDetailGovernor.CUT_TARGET_MS > SplatDetailGovernor.STEADY_MS)
        assertTrue(SplatDetailGovernor.CUT_TARGET_MS < SplatDetailGovernor.LIMIT_MS)

        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        // Just over the limit: a fifth of the splats, not a handful.
        assertTrue(governor.sample(16, 101))
        assertEquals(25_954, governor.budget)
    }

    // ── FrameLatencyProbe ───────────────────────────────────────────────────────────────────

    private class Fences {
        val live = mutableListOf<Int>()
        var created = 0
        var reached = false
        var unreadable = false
        var canCreate = true
        val probe = FrameLatencyProbe<Int>(
            createFence = { if (canCreate) (++created).also { live += it } else null },
            isReached = { if (unreadable) null else reached },
            destroyFence = { live -= it },
        )
    }

    private val none = FrameLatencyProbe.NO_SAMPLE

    @Test
    fun aSampleIsTheTimeFromArmingTheFenceToFindingItReached() {
        val fences = Fences()

        assertEquals(none, fences.probe.poll(1_000.0))
        assertEquals(none, fences.probe.poll(1_016.0))
        fences.reached = true

        assertEquals(48.0, fences.probe.poll(1_048.0))
        assertEquals(listOf(2), fences.live, "one fence at a time, the reached one destroyed")
    }

    @Test
    fun theNextFenceIsArmedOnTheTickThatReachedTheLast() {
        val fences = Fences()
        fences.reached = true
        fences.probe.poll(0.0)

        assertEquals(16.0, fences.probe.poll(16.0))
        assertEquals(16.0, fences.probe.poll(32.0))

        assertEquals(3, fences.created)
    }

    @Test
    fun aFenceStillPendingAfterFourTimesTheLimitSaysSoOnceWithoutWaiting() {
        val fences = Fences()
        fences.probe.poll(0.0)

        assertEquals(none, fences.probe.poll(399.0))
        assertEquals(FrameLatencyProbe.OVERDUE_MS, fences.probe.poll(400.0))
        assertEquals(none, fences.probe.poll(900.0))
        fences.reached = true
        assertEquals(none, fences.probe.poll(1_200.0), "already reported: not a second cut")

        assertEquals(16.0, fences.probe.poll(1_216.0))
    }

    @Test
    fun aFrameThatHeldThePageForSecondsIsASlowFrame() {
        val fences = Fences()
        fences.probe.poll(0.0)
        fences.reached = true

        // The whole scan on a software WebGL: nothing ticks while the frame is drawn.
        assertEquals(7_000.0, fences.probe.poll(7_000.0))
    }

    @Test
    fun aTabThatWasInTheBackgroundIsNotASlowFrame() {
        val fences = Fences()
        fences.reached = true
        fences.probe.poll(0.0)
        assertEquals(16.0, fences.probe.poll(16.0))
        assertEquals(16.0, fences.probe.poll(32.0))

        // The fence armed at 32 ms is reached too, ten minutes later.
        assertEquals(none, fences.probe.poll(600_000.0))

        assertEquals(16.0, fences.probe.poll(600_016.0))
    }

    @Test
    fun aFenceThatCannotBeReadIsReplacedAndAFailedCreationIsRetried() {
        val fences = Fences()
        fences.canCreate = false
        assertEquals(none, fences.probe.poll(0.0))
        fences.canCreate = true
        fences.probe.poll(16.0)
        fences.unreadable = true

        assertEquals(none, fences.probe.poll(32.0))
        assertTrue(fences.live.isEmpty())
        fences.unreadable = false
        fences.reached = true
        fences.probe.poll(48.0)

        assertEquals(16.0, fences.probe.poll(64.0))
    }

    @Test
    fun aFenceThatIsNeverReachedIsGivenUpAfterTwoSecondsOfTicks() {
        val fences = Fences()
        var now = 0.0
        fences.probe.poll(now)

        var overdue = 0
        while (now < 1_980.0) {
            now += 16.0
            if (fences.probe.poll(now) == FrameLatencyProbe.OVERDUE_MS) overdue++
            assertFalse(fences.probe.takeStuck())
        }
        assertEquals(1, overdue)
        now += 16.0
        assertEquals(none, fences.probe.poll(now))

        assertTrue(fences.probe.takeStuck())
        assertFalse(fences.probe.takeStuck(), "said once")
        assertTrue(fences.live.isEmpty(), "the fence that never signals is destroyed")
    }

    @Test
    fun aFencePendingAfterOneLongFrameIsNotGivenUp() {
        val fences = Fences()
        fences.probe.poll(0.0)

        // The page was held for three seconds by one frame: two ticks, not a stream of them.
        assertEquals(FrameLatencyProbe.OVERDUE_MS, fences.probe.poll(3_000.0))
        assertFalse(fences.probe.takeStuck())
        fences.reached = true
        assertEquals(none, fences.probe.poll(3_016.0))
        assertFalse(fences.probe.takeStuck())
    }

    @Test
    fun aGovernorFedByAStuckFenceThenByTicksStillReachesTheWholeScan() {
        // What SplatNode does: sync objects first, tick to tick once the probe gives them up.
        var useTicks = false
        var syncReached = false
        val probe = FrameLatencyProbe<Int>(
            createFence = { if (useTicks) 0 else 1 },
            isReached = { fence -> fence == 0 || syncReached },
            destroyFence = { },
        )
        val governor = SplatDetailGovernor(scan)
        governor.onDrawn(governor.budget)
        var now = 0.0

        while (now < 4_000.0 && governor.budget < scan) {
            if (governor.wantsSample(now, reopen = false)) {
                val sample = probe.poll(now)
                if (probe.takeStuck()) useTicks = true
                if (sample != FrameLatencyProbe.NO_SAMPLE && governor.onSample(sample, true, now)) {
                    probe.restart()
                    governor.onDrawn(governor.budget)
                }
            }
            now += 16.0
        }

        assertTrue(useTicks)
        assertEquals(scan, governor.budget)
        assertTrue(now < 3_000.0, "the whole scan after $now ms")
    }

    @Test
    fun restartDestroysTheFenceInFlight() {
        val fences = Fences()
        fences.probe.poll(0.0)

        fences.probe.restart()

        assertTrue(fences.live.isEmpty())
        fences.reached = true
        assertEquals(none, fences.probe.poll(16.0))
        assertEquals(16.0, fences.probe.poll(32.0))
    }

    // ── Both, on a simulated device ─────────────────────────────────────────────────────────

    /**
     * A frame loop that blocks for as long as a frame takes, as a page's only thread does, and
     * a node side that does what `SplatNode.onFrame` does on each tick: poll the probe while the
     * governor wants a sample, hand it over, and sort for the new budget in the same tick.
     *
     * @param frameMs what one frame drawing that many splats costs, sort included.
     */
    private class Device(val total: Int, val tickMs: Double, val frameMs: (splats: Int) -> Double) {
        val governor = SplatDetailGovernor(total)
        var now = 0.0

        /** `SplatNode.splatCount`: what the caller asks for. */
        var cap = total
        var sorted = governor.budget
        val drawn get() = minOf(cap, sorted)
        var slowestFrameMs = 0.0
        private var armedAt = -1.0
        private val probe = FrameLatencyProbe<Int>(
            createFence = { 1 },
            // The frame of the previous tick has been drawn by the time the next one runs.
            isReached = { true },
            destroyFence = { },
        )

        init {
            governor.onDrawn(sorted)
        }

        fun tick() {
            if (governor.wantsSample(now, reopen = true)) {
                val sample = probe.poll(now)
                if (sample != FrameLatencyProbe.NO_SAMPLE) {
                    val changed = governor.onSample(sample, limits = drawn >= governor.budget, nowMs = now)
                    if (changed || !governor.isJudging) probe.restart()
                    if (changed) {
                        sorted = governor.budget
                        if (governor.onDrawn(sorted)) probe.restart()
                    }
                }
            }
            val cost = frameMs(drawn)
            slowestFrameMs = maxOf(slowestFrameMs, cost)
            now += maxOf(tickMs, cost)
        }

        fun run(seconds: Int) {
            val end = now + seconds * 1000.0
            while (now < end) tick()
        }
    }

    @Test
    fun aDeviceThatNeedsSecondsForTheWholeScanNeverGetsSuchAFrame() {
        // Software WebGL behind a throttled CPU: 7 s for one frame of the whole scan.
        val weak = Device(scan, tickMs = 16.7) { splats -> 30.0 + 7_000.0 * splats / scan }
        assertTrue(weak.frameMs(scan) > 5_000, "what the node did before: the whole scan at once")

        weak.run(seconds = 10)

        assertTrue(weak.slowestFrameMs < 1_100, "slowest frame ${weak.slowestFrameMs} ms")
        assertEquals(SplatDetailGovernor.START_BUDGET, weak.drawn)
    }

    @Test
    fun aMiddlingDeviceSettlesOnWhatItSustains() {
        val phone = Device(scan, tickMs = 16.7) { splats -> 12.0 + 330.0 * splats / scan }

        phone.run(seconds = 10)

        assertTrue(phone.slowestFrameMs < 250, "slowest frame ${phone.slowestFrameMs} ms")
        assertTrue(phone.drawn in 16_384 until scan, "drawn ${phone.drawn}")
        assertTrue(phone.frameMs(phone.drawn) < 130, "frame ${phone.frameMs(phone.drawn)} ms")
    }

    @Test
    fun aDeviceThatKeepsUpDrawsTheWholeScanWithinAThirdOfASecond() {
        val laptop = Device(scan, tickMs = 16.7) { splats -> 3.0 + 8.0 * splats / scan }

        laptop.run(seconds = 1)

        assertEquals(scan, laptop.drawn)
        val fresh = Device(scan, tickMs = 16.7) { splats -> 3.0 + 8.0 * splats / scan }
        while (fresh.drawn < scan) fresh.tick()
        assertTrue(fresh.now < 340, "the whole scan after ${fresh.now} ms")
    }

    @Test
    fun loweringSplatCountDoesNotTeachTheNodeThatTheWholeScanIsAffordable() {
        val weak = Device(scan, tickMs = 16.7) { splats -> 30.0 + 7_000.0 * splats / scan }
        weak.cap = 2_000

        weak.run(seconds = 5)
        assertEquals(SplatDetailGovernor.START_BUDGET, weak.governor.budget)

        weak.cap = scan
        weak.run(seconds = 5)

        assertTrue(weak.slowestFrameMs < 1_100, "slowest frame ${weak.slowestFrameMs} ms")
    }
}
