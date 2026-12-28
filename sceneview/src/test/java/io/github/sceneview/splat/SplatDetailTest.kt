package io.github.sceneview.splat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule that keeps a large scan from holding a weak GPU for seconds (#6058), without an engine:
 * [SplatDetailGovernor] and [BackendLatencyProbe] on their own, then both on a simulated phone.
 */
class SplatDetailTest {

    private val ms = 1_000_000L

    /** The scan of the Photographic 3D demo. */
    private val scan = 233_808

    /** The clock of the governor tests: one 16 ms tick per sample. */
    private var now = 0L

    /**
     * Feeds [latenciesMs] to the governor, one tick apart; the answer is the last sample's.
     *
     * @param wantedPixels what the splats on screen blend when nothing shortens them.
     */
    private fun SplatDetailGovernor.sample(
        vararg latenciesMs: Long, limits: Boolean = true, wantedPixels: Double = 0.0,
    ): Boolean {
        var changed = false
        latenciesMs.forEach {
            now += 16 * ms
            changed = onSample(it * ms, limits, now, wantedPixels > pixelBudget, minOf(wantedPixels, pixelBudget))
        }
        return changed
    }

    private fun SplatDetailGovernor.draw() = onDrawn(budget)

    /** Samples with no room left, after which twice the splats take longer: the budget holds. */
    private fun SplatDetailGovernor.hold() {
        val held = budget
        assertTrue("Twice the splats, to see", sample(16, 70, 80))
        draw()
        assertTrue(sample(16, 120))
        assertEquals(held, budget)
        draw()
        assertFalse(sample(16, 70, 80))
        assertEquals(held, budget)
        assertFalse(isJudging)
    }

    // ── SplatDetailGovernor ─────────────────────────────────────────────────────────────────

    @Test
    fun `the first frames draw a few thousand splats, not the scan`() {
        val governor = SplatDetailGovernor(scan)

        assertEquals(SplatDetailGovernor.START_BUDGET, governor.budget)
        assertTrue(governor.canAdapt)
        assertTrue("An order is owed: the scene must not park before it lands", governor.isJudging)
    }

    @Test
    fun `a cloud no larger than the first budget is drawn whole and never adapts`() {
        val governor = SplatDetailGovernor(5_000)

        assertEquals(5_000, governor.budget)
        assertFalse(governor.canAdapt)
        governor.draw()
        assertFalse(governor.sample(900, 900, 900))
        assertEquals(5_000, governor.budget)
        assertFalse(governor.isJudging)
    }

    @Test
    fun `a GPU that keeps up reaches the whole scan in three steps`() {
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
        assertFalse("The whole scan is drawn calmly: the scene is free to park", governor.isJudging)
    }

    @Test
    fun `a calm but not fast GPU only doubles`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        assertTrue(governor.sample(40, 40, 40))

        assertEquals(16_384, governor.budget)
    }

    @Test
    fun `a GPU with little room left adds a quarter`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        assertTrue(governor.sample(16, 60, 66))

        assertEquals(10_240, governor.budget)
    }

    @Test
    fun `the sample that may still cover the previous order is not judged`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()

        assertFalse("Slow, but it may be the frames of the order before", governor.sample(900))

        assertEquals(32_768, governor.budget)
    }

    @Test
    fun `samples taken while another order is on its way are ignored`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        val asked = governor.budget

        // The sort for 32 768 has not landed: these frames still draw 8 192.
        assertFalse(governor.sample(16, 16, 16, 16, 900, 900))

        assertEquals(asked, governor.budget)
        assertTrue(governor.isJudging)
    }

    @Test
    fun `a GPU that falls behind is cut in proportion`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        assertEquals(131_072, governor.budget)

        // 200 ms behind, and a cut aims for 80 ms: two fifths of the splats.
        assertTrue(governor.sample(16, 200, 200))

        assertEquals(52_428, governor.budget)
    }

    @Test
    fun `one slow sample is a hiccup, and cuts nothing`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()

        assertFalse(governor.sample(16, 300))
        assertTrue("Undecided: keep asking for frames", governor.isJudging)
        assertFalse(governor.sample(16))
        assertEquals(32_768, governor.budget)
        assertTrue("Calm again: the ramp goes on", governor.sample(16))
    }

    @Test
    fun `one sample never cuts more than three quarters, nor under the first budget`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()

        assertTrue(governor.sample(16, 5_000, 5_000))
        assertEquals(32_768, governor.budget)
        governor.draw()
        assertTrue(governor.sample(16, 5_000, 5_000))
        assertEquals(8_192, governor.budget)
        governor.draw()
        assertFalse(governor.sample(16, 5_000, 5_000))
        assertEquals("Something is always drawn", 8_192, governor.budget)
    }

    @Test
    fun `with no room left under the limit the budget holds, and the scene may park`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        governor.hold()

        assertEquals(8_192, governor.budget)
    }

    @Test
    fun `a slow first frame at the first budget does not stop the ramp`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        // The first frame with splats also compiles their shader: half a second, once.
        assertFalse(governor.sample(16, 500))
        assertTrue("One slow and no calm sample yet: keep asking for frames", governor.isJudging)
        assertFalse(governor.sample(16))
        assertTrue("One slow, one calm: still undecided", governor.isJudging)
        assertTrue(governor.sample(16))

        assertEquals(32_768, governor.budget)
    }

    @Test
    fun `a phone too slow for the first budget stops asking for frames`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        repeat(2) {
            assertTrue("Late with the least: would twice the splats cost more?", governor.sample(16, 300, 300))
            governor.draw()
            assertTrue("They would", governor.sample(16, 390))
            governor.draw()
        }
        assertFalse(governor.sample(16, 300, 300))

        assertEquals(8_192, governor.budget)
        assertFalse("Slow whatever it draws: hold, and let the scene park", governor.isJudging)
    }

    @Test
    fun `samples that never agree stop keeping the scene awake`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        repeat(5) { governor.sample(16, 70) }
        assertTrue(governor.isJudging)
        governor.sample(16, 70)

        assertEquals(8_192, governor.budget)
        assertFalse(governor.isJudging)
    }

    @Test
    fun `the budget does not grow on frames it does not limit`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        // Calm frames that do not show the cloud, or show it with fewer splats than the budget
        // because the caller asked for fewer, say nothing about what the budget costs.
        assertFalse(governor.sample(16, 16, 16, 16, 16, limits = false))
        assertEquals(8_192, governor.budget)
        assertFalse("Nothing to wait for until the camera turns to it", governor.isJudging)
        assertEquals("Not held by slowness: nothing to retry", -1L, governor.takeRetryDelayNanos())

        // The camera turns to it: the next judgement, a second later, grows the budget.
        now += SplatDetailGovernor.WATCH_INTERVAL_NANOS
        assertTrue(governor.wantsSample(now))
        assertTrue(governor.sample(16, 16, 16, limits = true))
        assertEquals(32_768, governor.budget)
    }

    @Test
    fun `a GPU that falls behind is cut even on frames the budget does not limit`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()

        assertTrue(governor.sample(16, 400, 400, limits = false))

        assertEquals(8_192, governor.budget)
    }

    @Test
    fun `a sample just over the limit cuts by a fifth, not by a handful of splats`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()

        assertTrue(governor.sample(16, 101, 101))

        assertEquals(25_954, governor.budget)
    }

    @Test
    fun `after a cut the budget approaches the old limit in small steps, then forgets it`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        governor.sample(16, 200, 200) // 131 072 was too much: back to 52 428
        governor.draw()

        // Calm again, but four times as many would jump over the budget that was just cut.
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
    fun `an order drawn again for the same budget keeps its samples`() {
        val governor = SplatDetailGovernor(scan)
        assertTrue(governor.draw())
        governor.sample(16, 16)

        // The camera moved: a new sort, the same budget.
        assertFalse(governor.draw())

        assertTrue(governor.sample(16))
    }

    @Test
    fun `a budget that holds is judged again a second later, not before`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        governor.hold()
        val held = now

        assertFalse(governor.wantsSample(held + 100 * ms))
        assertFalse("Not sampled: nothing is judged", governor.sample(900, 900, 900))
        assertEquals(32_768, governor.budget)

        // Still rendering a second later, with the camera now inside the scan.
        now = held + SplatDetailGovernor.WATCH_INTERVAL_NANOS
        assertTrue(governor.wantsSample(now))
        assertTrue(governor.isJudging)
        assertTrue(governor.sample(16, 300, 300))
        assertEquals(8_738, governor.budget)
    }

    @Test
    fun `the whole scan is watched too, and cut when the GPU falls behind`() {
        val governor = SplatDetailGovernor(20_000)
        governor.draw()
        governor.sample(16, 16, 16)
        governor.draw()
        assertEquals(20_000, governor.budget)
        governor.sample(16, 16, 16)
        assertFalse(governor.isJudging)

        now += SplatDetailGovernor.WATCH_INTERVAL_NANOS
        assertTrue(governor.wantsSample(now))
        assertTrue(governor.sample(16, 160, 160))

        assertEquals(10_000, governor.budget)
    }

    @Test
    fun `no sample is wanted while an order is on its way`() {
        val governor = SplatDetailGovernor(scan)

        assertFalse("Nothing drawn yet", governor.wantsSample(now))
        governor.draw()
        assertTrue(governor.wantsSample(now))
        governor.sample(16, 16, 16)
        assertFalse("The sort for the larger budget has not landed", governor.wantsSample(now))
    }

    @Test
    fun `a budget held by slow samples asks for three more judgements, further and further apart`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        val second = SplatDetailGovernor.WATCH_INTERVAL_NANOS
        assertEquals("Still judging: nothing to retry yet", -1L, governor.takeRetryDelayNanos())

        // The app was still starting up: slow, but not because of 8 192 splats.
        for (delay in listOf(second, 2 * second, 4 * second)) {
            assertFalse(governor.sample(16, 400, 400))
            assertEquals(delay, governor.takeRetryDelayNanos())
            assertEquals("Asked once per hold", -1L, governor.takeRetryDelayNanos())
            now += delay
            assertTrue(governor.wantsSample(now))
        }
        assertFalse(governor.sample(16, 400, 400))
        assertEquals("A phone that is simply slow is left alone", -1L, governor.takeRetryDelayNanos())
    }

    @Test
    fun `a change of budget starts the retries again`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 400, 400)
        governor.takeRetryDelayNanos()
        now += SplatDetailGovernor.WATCH_INTERVAL_NANOS
        governor.wantsSample(now)

        // The retry found the GPU calm: the start-up was the slow part.
        assertTrue(governor.sample(16, 16, 16))
        assertEquals(32_768, governor.budget)
        governor.draw()
        governor.hold()

        assertEquals(SplatDetailGovernor.WATCH_INTERVAL_NANOS, governor.takeRetryDelayNanos())
    }

    // ── The pixels, by the same clock ───────────────────────────────────────────────────────

    private val startPixels = SplatDetailGovernor.START_PIXELS

    @Test
    fun `the pixels grow with the splats while the GPU keeps up`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        assertTrue(governor.sample(16, 16, 16, wantedPixels = 10e6))
        assertEquals(32_768, governor.budget)
        assertEquals(4 * startPixels, governor.pixelBudget, 0.0)
        governor.draw()
        assertTrue("12 million allowed, 11 used", governor.sample(16, 16, 16, wantedPixels = 11e6))
        assertEquals(16 * startPixels, governor.pixelBudget, 0.0)
    }

    @Test
    fun `the pixels come down with the splats, from what was drawn and not from what was allowed`() {
        val governor = SplatDetailGovernor(scan)
        repeat(2) {
            governor.draw()
            governor.sample(16, 16, 16, wantedPixels = 11e6)
        }
        assertEquals(16 * startPixels, governor.pixelBudget, 0.0)
        governor.draw()

        assertTrue(governor.sample(16, 110, 110, wantedPixels = 20e6))

        assertEquals("80 ms out of 110", 20e6 * 80 / 110, governor.pixelBudget, 1.0)
        assertEquals(131_072 * 80 / 110, governor.budget)
    }

    @Test
    fun `the pixels come down under the first frames' too, on two slow samples`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        assertFalse("One may be the shader compiling", governor.sample(16, 160, wantedPixels = 10e6))
        assertTrue(governor.sample(160, wantedPixels = 10e6))
        assertEquals(startPixels / 2, governor.pixelBudget, 0.0)
        assertEquals("Fewer splats would not help the picture", 8_192, governor.budget)
        assertTrue(governor.sample(16, 400, 400, wantedPixels = 10e6))
        assertEquals(SplatDetailGovernor.LEAST_PIXELS, governor.pixelBudget, 0.0)
        assertFalse("Something is always drawn", governor.sample(16, 400, 400, wantedPixels = 10e6))
        assertFalse(governor.isJudging)
    }

    @Test
    fun `a view of almost nothing says nothing about the pixels`() {
        // Inside a room, facing the empty side: the vertices are all paid for, the pixels are not.
        val governor = SplatDetailGovernor(scan)
        while (governor.budget < scan) {
            governor.draw()
            assertTrue(governor.sample(16, 16, 16, wantedPixels = 0.2e6))
        }

        assertEquals("What the first frame towards the wall may blend", startPixels, governor.pixelBudget, 0.0)
    }

    @Test
    fun `a camera that comes closer does not wait a second for its picture`() {
        val governor = SplatDetailGovernor(10_000)
        governor.draw()
        governor.sample(16, 16, 16, wantedPixels = 1e6)
        governor.draw()
        assertFalse(governor.sample(16, 16, 16, wantedPixels = 1e6))
        assertFalse(governor.isJudging)

        assertFalse(governor.wantsSample(now + 16 * ms, isLimitedByPixels = false))
        assertTrue(governor.wantsSample(now + 16 * ms, isLimitedByPixels = true))

        assertTrue(governor.sample(16, 16, 16, wantedPixels = 24e6))
        assertEquals(4 * startPixels, governor.pixelBudget, 0.0)
    }

    @Test
    fun `where the picture holds, splats that cost no time are added, then pixels`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()

        assertTrue(governor.sample(16, 72, 72, wantedPixels = 10e6))
        assertEquals("Twice the splats", 16_384, governor.budget)
        assertEquals("over the same pixels", startPixels, governor.pixelBudget, 0.0)
        governor.draw()
        assertTrue("They took no longer: kept, and tried again", governor.sample(16, 72, 80, wantedPixels = 10e6))
        governor.sample(16, 80, 80, wantedPixels = 10e6)
        assertEquals(32_768, governor.budget)
        governor.draw()
        assertTrue("These did", governor.sample(16, 95, 95, wantedPixels = 10e6))
        assertEquals(16_384, governor.budget)
        governor.draw()

        assertTrue(governor.sample(16, 80, 80, wantedPixels = 10e6))
        assertEquals("The splats were tried: now the pixels", 1.5 * startPixels, governor.pixelBudget, 0.0)
        assertEquals(16_384, governor.budget)
        assertTrue("Slow once is enough to give them up", governor.sample(16, 130, wantedPixels = 10e6))
        assertEquals(startPixels, governor.pixelBudget, 0.0)

        assertFalse(governor.sample(16, 80, 80, wantedPixels = 10e6))
        assertFalse("Both tried: the picture holds", governor.isJudging)
    }

    @Test
    fun `a phone late with the least of both is given back what costs it no time`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 400, 400, wantedPixels = 10e6)
        assertEquals(SplatDetailGovernor.LEAST_PIXELS, governor.pixelBudget, 0.0)

        assertTrue("The pixels first: they close the surfaces", governor.sample(16, 130, 130, wantedPixels = 10e6))
        assertEquals(1.5 * SplatDetailGovernor.LEAST_PIXELS, governor.pixelBudget, 0.0)
        assertEquals(8_192, governor.budget)
        assertTrue("No longer than before: kept", governor.sample(16, 130, 135, wantedPixels = 10e6))
        assertTrue("and tried again", governor.sample(16, 135, 135, wantedPixels = 10e6))
        assertEquals(2.25 * SplatDetailGovernor.LEAST_PIXELS, governor.pixelBudget, 0.0)
        assertTrue("12 ms more than the last, but 17 more than the first", governor.sample(16, 147, 147, wantedPixels = 10e6))
        assertEquals(1.5 * SplatDetailGovernor.LEAST_PIXELS, governor.pixelBudget, 0.0)
        assertTrue("Once may be a hiccup", governor.sample(16, 135, 135, wantedPixels = 10e6))
        assertTrue(governor.sample(16, 147, 147, wantedPixels = 10e6))

        repeat(2) {
            assertTrue("Then the splats", governor.sample(16, 135, 135, wantedPixels = 10e6))
            assertEquals(16_384, governor.budget)
            governor.draw()
            assertTrue(governor.sample(16, 200, wantedPixels = 10e6))
            assertEquals(8_192, governor.budget)
            governor.draw()
        }
        assertFalse("Late, and not for what it draws: the picture holds", governor.sample(16, 135, 135, wantedPixels = 10e6))
        assertFalse(governor.isJudging)

        now += SplatDetailGovernor.WATCH_INTERVAL_NANOS
        governor.wantsSample(now, isLimitedByPixels = true)
        assertTrue("Later still: cut again", governor.sample(16, 200, 200, wantedPixels = 10e6))
    }

    @Test
    fun `a cut that saved no time is not repeated, and the splats come back`() {
        val governor = SplatDetailGovernor(scan)
        repeat(2) {
            governor.draw()
            governor.sample(16, 16, 16)
        }
        governor.draw()
        assertEquals(131_072, governor.budget)
        assertTrue(governor.sample(16, 120, 120))
        assertEquals(87_381, governor.budget)
        governor.draw()

        assertTrue("As late with fewer: it is not for them", governor.sample(16, 120, 120))
        assertEquals(2 * 87_381, governor.budget)
        governor.draw()
        assertTrue("No longer with more: kept", governor.sample(16, 120, 120))

        assertTrue("${governor.budget}", governor.budget > 131_072)
    }

    @Test
    fun `a cut that saved time is followed by another while the frames are late`() {
        val governor = SplatDetailGovernor(scan)
        repeat(2) {
            governor.draw()
            governor.sample(16, 16, 16)
        }
        governor.draw()
        assertTrue(governor.sample(16, 200, 200))
        assertEquals(52_428, governor.budget)
        governor.draw()

        assertTrue(governor.sample(16, 120, 120))

        assertEquals(34_952, governor.budget)
    }

    @Test
    fun `nothing is tried on frames too long to be timed`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        governor.sample(16, 400, 400, wantedPixels = 10e6)
        assertEquals(SplatDetailGovernor.LEAST_PIXELS, governor.pixelBudget, 0.0)

        assertFalse("400 ms is all the probe ever says", governor.sample(16, 400, 400, wantedPixels = 10e6))
        assertFalse(governor.isJudging)
    }

    @Test
    fun `samples of the frames before the camera came closer are forgotten`() {
        val governor = SplatDetailGovernor(scan)
        governor.draw()
        assertTrue(governor.wantsSample(now, isLimitedByPixels = false))
        governor.sample(16, 16, wantedPixels = 1e6)

        assertTrue(governor.wantsSample(now, isLimitedByPixels = true))
        assertFalse("16 ms, but for the frames from afar", governor.sample(16, 16, wantedPixels = 10e6))
        assertTrue(governor.sample(16, wantedPixels = 10e6))
    }

    @Test
    fun `nodes that start together may be given less`() {
        assertEquals(1e6, SplatDetailGovernor(scan, startPixels = 1e6).pixelBudget, 0.0)
        assertEquals(0.3e6, SplatDetailGovernor(scan, startPixels = 0.3e6).pixelBudget, 0.0)
    }

    @Test
    fun `the end of a judgement cannot open the next from its own settle frames`() {
        // A render-on-demand scene draws settle frames for SETTLE_DURATION_NANOS after its last
        // activity, and a judgement's last sample may be OVERDUE_NANOS in coming. A watch
        // interval inside that window would have the node keep its own scene awake for ever.
        assertTrue(
            SplatDetailGovernor.WATCH_INTERVAL_NANOS >
                io.github.sceneview.SETTLE_DURATION_NANOS + BackendLatencyProbe.OVERDUE_NANOS,
        )
        assertTrue(SplatDetailGovernor.CUT_TARGET_NANOS in SplatDetailGovernor.STEADY_NANOS..SplatDetailGovernor.LIMIT_NANOS)
    }

    // ── BackendLatencyProbe ─────────────────────────────────────────────────────────────────

    private class Fences {
        val live = mutableListOf<Int>()
        var created = 0
        var reached = false
        var errored = false
        var canCreate = true
        val probe = BackendLatencyProbe<Int>(
            createFence = { if (canCreate) (++created).also { live += it } else null },
            isReached = { if (errored) null else reached },
            destroyFence = { live -= it },
        )
    }

    private val none = BackendLatencyProbe.NO_SAMPLE

    @Test
    fun `a sample is the time from arming the fence to finding it reached`() {
        val fences = Fences()

        assertEquals(none, fences.probe.poll(1_000 * ms))
        assertEquals(none, fences.probe.poll(1_016 * ms))
        fences.reached = true

        assertEquals(48 * ms, fences.probe.poll(1_048 * ms))
        assertEquals("One fence at a time, the reached one destroyed", listOf(2), fences.live)
    }

    @Test
    fun `the next fence is armed on the tick that reached the last`() {
        val fences = Fences()
        fences.reached = true
        fences.probe.poll(0)

        assertEquals(16 * ms, fences.probe.poll(16 * ms))
        assertEquals(16 * ms, fences.probe.poll(32 * ms))

        assertEquals(3, fences.created)
    }

    @Test
    fun `a fence still pending after four times the limit says so once, without waiting`() {
        val fences = Fences()
        fences.probe.poll(0)

        assertEquals(none, fences.probe.poll(399 * ms))
        assertEquals(BackendLatencyProbe.OVERDUE_NANOS, fences.probe.poll(400 * ms))
        assertEquals(none, fences.probe.poll(900 * ms))
        fences.reached = true
        assertEquals("Already reported: not a second cut for the same frames", none, fences.probe.poll(1_200 * ms))

        fences.reached = true
        assertEquals(16 * ms, fences.probe.poll(1_216 * ms))
    }

    @Test
    fun `an app that was in the background is not a slow GPU`() {
        val fences = Fences()
        fences.probe.poll(0)
        fences.reached = true

        // Ten minutes later the fence is reached, of course.
        assertEquals(none, fences.probe.poll(600_000 * ms))

        assertEquals(16 * ms, fences.probe.poll(600_016 * ms))
    }

    @Test
    fun `nor is it one after fences were reached`() {
        val fences = Fences()
        fences.reached = true
        fences.probe.poll(0)
        assertEquals(16 * ms, fences.probe.poll(16 * ms))
        assertEquals(16 * ms, fences.probe.poll(32 * ms))

        // The fence armed at 32 ms is reached too, ten minutes later.
        assertEquals(none, fences.probe.poll(600_000 * ms))

        assertEquals(16 * ms, fences.probe.poll(600_016 * ms))
    }

    @Test
    fun `a frame that held the loop for two seconds is a slow GPU`() {
        val fences = Fences()
        fences.probe.poll(0)
        fences.reached = true

        assertEquals(2_000 * ms, fences.probe.poll(2_000 * ms))
    }

    @Test
    fun `an errored fence is replaced, a failed creation is retried`() {
        val fences = Fences()
        fences.canCreate = false
        assertEquals(none, fences.probe.poll(0))
        fences.canCreate = true
        fences.probe.poll(16 * ms)
        fences.errored = true

        assertEquals(none, fences.probe.poll(32 * ms))
        assertTrue(fences.live.isEmpty())
        fences.errored = false
        fences.reached = true
        fences.probe.poll(48 * ms)

        assertEquals(16 * ms, fences.probe.poll(64 * ms))
    }

    @Test
    fun `restart destroys the fence in flight`() {
        val fences = Fences()
        fences.probe.poll(0)

        fences.probe.restart()

        assertTrue(fences.live.isEmpty())
        fences.reached = true
        assertEquals(none, fences.probe.poll(16 * ms))
        assertEquals(16 * ms, fences.probe.poll(32 * ms))
    }

    // ── Both, on a simulated phone ──────────────────────────────────────────────────────────

    /**
     * A frame loop, a GPU that finishes one frame after the other and takes a new one when it is done
     * with the one before the last, and a sort that lands two ticks after it is asked for. The node
     * side is what `SplatNode` does on each tick: poll the probe while the governor wants a sample,
     * hand it over, re-sort when the budget changed.
     *
     * @param frameMs what the backend needs for one frame drawing that many splats over that many
     * millions of pixels.
     */
    private class Phone(
        val total: Int, val tickMs: Long, val frameMs: (splats: Int, megapixels: Double) -> Double,
    ) {
        val ms = 1_000_000L
        val governor = SplatDetailGovernor(total)
        var now = 0L
        /** When the GPU is done with the last frame, and with the one before. */
        private var lastDoneAt = 0L
        private var previousDoneAt = 0L
        private val isGpuBehind get() = previousDoneAt > now
        /** `SplatNode.splatCount`: what the caller asks for. */
        var cap = total
        var sorted = 0
        val drawn get() = minOf(cap, sorted)
        /** How much larger than in the demo the scan is on screen, in pixels. 0 looks away from it. */
        var zoom = 1.0
        /** What the splats on screen blend at their longest, as counted on the demo's scan. */
        private val wantedPixels
            get() = zoom * when (drawn) {
                0 -> 0.0
                total -> 24.8e6
                else -> 10e6 + 2.5e6 * drawn / total
            }
        /** What the same splats blend at the shortest reach that leaves surfaces closed. */
        private val closedPixels get() = minOf(
            SplatViewpoint.CLOSED_PIXELS, if (drawn == total) wantedPixels * 0.32 else wantedPixels * 0.6,
        )
        val pixels get() = minOf(wantedPixels, governor.pixelBudget)
        val isShort get() = wantedPixels > governor.pixelBudget
        val frame get() = frameMs(drawn, pixels / 1e6)
        /** Changes of either budget: a picture that settled no longer has any. */
        var changes = 0
        var slowestFrameMs = 0.0
        var framesDrawn = 0
        private var sortLandsAt = Long.MAX_VALUE
        private var sortBudget = 0
        private val probe = BackendLatencyProbe<Int>(
            createFence = { framesDrawn },
            isReached = { framesDrawn > it && !isGpuBehind },
            destroyFence = {},
        )

        fun tick() {
            now += tickMs * ms
            // What `uploadOrder` does when the sorted order reaches the texture.
            if (now >= sortLandsAt) {
                sortLandsAt = Long.MAX_VALUE
                sorted = sortBudget
                if (governor.onDrawn(sortBudget)) probe.restart()
            }
            // onOwnFrame: adaptDetail(), fitReach(), then maybeResort().
            if (governor.wantsSample(now, isShort)) {
                val sample = probe.poll(now)
                if (sample != BackendLatencyProbe.NO_SAMPLE) {
                    val changed = governor.onSample(sample, drawn >= governor.budget, now, isShort, pixels)
                    if (changed) changes++
                    if (changed || !governor.isJudging) probe.restart()
                }
            }
            governor.closedPixels = closedPixels
            if (sortLandsAt == Long.MAX_VALUE && sortBudget != governor.budget) {
                sortBudget = governor.budget
                sortLandsAt = now + 2 * tickMs * ms
            }
            if (isGpuBehind) return
            val cost = frame
            slowestFrameMs = maxOf(slowestFrameMs, cost)
            previousDoneAt = lastDoneAt
            lastDoneAt = maxOf(lastDoneAt, now) + (cost * ms).toLong()
            framesDrawn++
        }

        fun run(seconds: Int) = repeat((seconds * 1000 / tickMs).toInt()) { tick() }
    }

    @Test
    fun `the phone of the report never gets a frame near two seconds`() {
        // Galaxy A05s, 90 Hz: about 37 ms for a scene without the scan, and up to 2.5 s for one
        // frame of the whole scan, which is what its driver ended the process for.
        val a05s = Phone(scan, tickMs = 11) { splats, _ -> 37.0 + 2_500.0 * splats / scan }
        assertTrue("What the node did before: the whole scan in one frame", a05s.frameMs(scan, 24.8) > 2_000)

        a05s.run(seconds = 10)

        assertTrue("slowest frame ${a05s.slowestFrameMs} ms", a05s.slowestFrameMs < 500)
        assertTrue("It still draws something: ${a05s.drawn}", a05s.drawn >= SplatDetailGovernor.START_BUDGET)
    }

    @Test
    fun `the same phone on a good day settles on what it sustains`() {
        // The quickest frames of the report: a third of a second for the whole scan.
        val a05s = Phone(scan, tickMs = 11) { splats, _ -> 37.0 + 330.0 * splats / scan }

        a05s.run(seconds = 10)

        assertTrue("slowest frame ${a05s.slowestFrameMs} ms", a05s.slowestFrameMs < 250)
        assertTrue("drawn ${a05s.drawn}", a05s.drawn in 16_384 until scan)
        assertTrue("frame ${a05s.frame} ms", a05s.frame < 130)
    }

    @Test
    fun `lowering splatCount does not teach the node that the whole scan is affordable`() {
        val a05s = Phone(scan, tickMs = 11) { splats, _ -> 37.0 + 2_500.0 * splats / scan }
        a05s.cap = 2_000

        // Five seconds of cheap frames: the demo's slider at 1 %.
        a05s.run(seconds = 5)
        assertEquals(SplatDetailGovernor.START_BUDGET, a05s.governor.budget)

        // Then "Reset settings": every splat is asked for again.
        a05s.cap = scan
        a05s.run(seconds = 5)

        assertTrue("slowest frame ${a05s.slowestFrameMs} ms", a05s.slowestFrameMs < 500)
    }

    @Test
    fun `a phone that keeps up draws the whole scan within a third of a second`() {
        val flagship = Phone(scan, tickMs = 16) { splats, _ -> 3.0 + 8.0 * splats / scan }

        flagship.run(seconds = 1)

        assertEquals(scan, flagship.drawn)
        val ticksToWhole = Phone(scan, tickMs = 16) { splats, _ -> 3.0 + 8.0 * splats / scan }
            .let { phone -> generateSequence { phone.tick(); phone.drawn }.takeWhile { it < scan }.count() + 1 }
        assertTrue("ticks to the whole scan: $ticksToWhole", ticksToWhole <= 20)
    }

    @Test
    fun `a scan too large for a good phone is drawn in part rather than at four frames a second`() {
        val twoMillion = 2_000_000
        val phone = Phone(twoMillion, tickMs = 16) { splats, _ -> 5.0 + 250.0 * splats / twoMillion }

        phone.run(seconds = 10)

        assertTrue("drawn ${phone.drawn}", phone.drawn in 400_000 until twoMillion)
        assertTrue("frame ${phone.frame} ms", phone.frame < 130)
    }

    /** The same phone, if what it lacks is pixels: the whole scan in [ms], and any number of splats. */
    private fun phoneShortOfPixels(ms: Double) = Phone(scan, tickMs = 11) { _, megapixels -> 37.0 + ms * megapixels / 24.8 }

    /** Runs until the picture settles, and checks that it did: nothing changes any more. */
    private fun Phone.settle() {
        run(seconds = 10)
        val before = changes
        run(seconds = 20)
        assertEquals("still changing: ${governor.budget} splats, ${governor.pixelBudget} pixels", before, changes)
    }

    @Test
    fun `a phone short of pixels draws every splat, shorter, and stays fluid`() {
        val phone = phoneShortOfPixels(150.0)

        phone.settle()

        assertEquals("Splats cost it nothing: none is merged", scan, phone.drawn)
        assertTrue("frame ${phone.frame} ms", phone.frame <= 100)
        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 130)
        assertTrue("${phone.pixels} pixels", phone.isShort && phone.pixels > 4.7e6)
    }

    @Test
    fun `the subject stays in one piece when the camera comes close, on a frame that is not too long`() {
        val phone = phoneShortOfPixels(150.0)
        phone.settle()

        phone.zoom = 6.0
        phone.run(seconds = 30)

        assertTrue("${phone.pixels} pixels", phone.pixels > 20e6)
        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 450)
        assertTrue("frame ${phone.frame} ms", phone.frame < 310)
    }

    @Test
    fun `it does not on a GPU that would need half a second for it`() {
        val phone = phoneShortOfPixels(500.0)
        phone.zoom = 6.0

        phone.run(seconds = 30)

        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 1_000)
        assertTrue("frame ${phone.frame} ms for ${phone.pixels} pixels", phone.frame < 150)
        // Back where the whole of it is affordable, it is drawn in one piece again.
        phone.zoom = 1.0
        phone.run(seconds = 30)
        assertTrue("${phone.pixels} pixels", phone.pixels > 3.5e6)
    }

    @Test
    fun `a camera that turns from an empty side to a hundred screens of splats does not end the process`() {
        val phone = phoneShortOfPixels(330.0)
        phone.zoom = 0.01
        phone.settle()

        phone.zoom = 10.0
        phone.run(seconds = 30)

        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 700)
    }

    @Test
    fun `the phone of the report, short of pixels, never gets a frame near two seconds`() {
        val phone = phoneShortOfPixels(2_500.0)

        phone.run(seconds = 30)

        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 700)
    }

    @Test
    fun `the phone of the report, short of vertices, does not lose its surfaces for nothing`() {
        val phone = Phone(scan, tickMs = 11) { splats, _ -> 37.0 + 2_500.0 * splats / scan }

        phone.settle()

        assertFalse("${phone.pixels} pixels", phone.isShort)
        assertEquals(SplatDetailGovernor.START_BUDGET, phone.drawn)
        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 250)
    }

    @Test
    fun `a phone short of both settles in between`() {
        val phone = Phone(scan, tickMs = 11) { splats, megapixels ->
            37.0 + 165.0 * splats / scan + 165.0 * megapixels / 24.8
        }

        phone.settle()

        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 150)
        assertTrue("frame ${phone.frame} ms", phone.frame <= 100)
        assertTrue("In one piece: ${phone.pixels} pixels", phone.pixels >= 6e6)
    }

    @Test
    fun `a phone short of splats keeps all of their pixels`() {
        val phone = Phone(scan, tickMs = 11) { splats, _ -> 37.0 + 330.0 * splats / scan }

        phone.settle()

        assertFalse("${phone.pixels} pixels", phone.isShort)
        assertTrue("drawn ${phone.drawn}", phone.drawn in 16_384 until scan)
    }

    @Test
    fun `a phone that gets hot stays whole without going back and forth`() {
        var heat = 1.0
        val phone = Phone(scan, tickMs = 11) { _, megapixels -> heat * (37.0 + 150.0 * megapixels / 24.8) }
        phone.settle()

        heat = 1.4
        phone.settle()

        assertTrue("frame ${phone.frame} ms", phone.frame <= 125)
        assertTrue("drawn ${phone.drawn}", phone.drawn > scan / 2)
        assertTrue("In one piece: ${phone.pixels} pixels", phone.pixels >= 6e6)
    }

    @Test
    fun `a phone that keeps up draws every pixel of the whole scan, from any distance`() {
        val flagship = Phone(scan, tickMs = 16) { splats, megapixels -> 3.0 + 4.0 * splats / scan + 4.0 * megapixels / 24.8 }
        fun ticksToComplete() = generateSequence { flagship.tick(); flagship }
            .takeWhile { it.drawn < scan || it.isShort }.count() + 1

        val ticks = ticksToComplete()
        assertTrue("ticks to the whole picture: $ticks", ticks <= 24)

        flagship.run(seconds = 5)
        flagship.zoom = 4.0
        val ticksCloser = ticksToComplete()
        assertTrue("ticks to the whole picture, closer: $ticksCloser", ticksCloser <= 12)
    }

    /**
     * The same phone as it was timed on 28/12/2026, frame by frame: 26 ms for the scene alone, 0.24 ms
     * more for a thousand splats and 1.9 ms for a million pixels.
     */
    private fun timedA05s() = Phone(scan, tickMs = 11) { splats, megapixels -> 26.0 + 0.24 * splats / 1000 + 1.9 * megapixels }

    @Test
    fun `the phone of the report draws the scan in one piece and ten times a second`() {
        val phone = timedA05s()

        phone.settle()

        assertTrue("drawn ${phone.drawn}", phone.drawn >= 32_768)
        assertTrue("In one piece: ${phone.pixels} pixels", phone.pixels >= 4e6)
        assertTrue("frame ${phone.frame} ms", phone.frame < 100)
        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 150)
    }

    @Test
    fun `it still does with the camera close to it`() {
        val phone = timedA05s()
        phone.settle()

        phone.zoom = 6.0
        phone.settle()

        assertTrue("In one piece: ${phone.pixels} pixels", phone.pixels >= 36e6)
        assertTrue("drawn ${phone.drawn}", phone.drawn >= 32_768)
        assertTrue("frame ${phone.frame} ms", phone.frame < 130)
        assertTrue("slowest frame ${phone.slowestFrameMs} ms", phone.slowestFrameMs < 200)
    }

    // ── isPointInView ───────────────────────────────────────────────────────────────────────

    private val identity = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0)

    /** A 90° square perspective looking down -z, column-major as Filament returns it. */
    private val perspective = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, -1.0, -1.0, 0.0, 0.0, -0.2, 0.0)

    @Test
    fun `a point is in view when it projects inside the frame, in front of the camera`() {
        assertTrue(isPointInView(identity, perspective, 0.0, 0.0, -5.0))
        assertTrue(isPointInView(identity, perspective, 4.9, -4.9, -5.0))
        assertFalse("Left of the frame", isPointInView(identity, perspective, -5.1, 0.0, -5.0))
        assertFalse("Above the frame", isPointInView(identity, perspective, 0.0, 5.1, -5.0))
        assertFalse("Behind the camera", isPointInView(identity, perspective, 0.0, 0.0, 5.0))
    }

    @Test
    fun `the view matrix moves the frame with the camera`() {
        // A camera 10 to the right of the origin: its view matrix translates the world by -10.
        val moved = identity.copyOf().also { it[12] = -10.0 }

        assertFalse(isPointInView(moved, perspective, 0.0, 0.0, -5.0))
        assertTrue(isPointInView(moved, perspective, 10.0, 0.0, -5.0))
    }
}
