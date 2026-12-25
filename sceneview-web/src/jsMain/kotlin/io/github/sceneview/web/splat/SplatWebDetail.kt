package io.github.sceneview.web.splat

import kotlin.math.max
import kotlin.math.min

/**
 * How many splats a web `SplatNode` may draw, decided from how late its frames are.
 *
 * A splat costs the GPU for its four vertices and for every pixel it blends, on every frame,
 * and the page's only thread for its place in the back-to-front sort. Nothing in a file says
 * how many a visitor's device sustains: the 233 808 splats of the demo scan hold a software
 * WebGL for seconds on one frame, and a tab that stops answering, or whose graphics context the
 * browser takes away, is as lost to its visitor as an app that closes. So the node starts with
 * [START_BUDGET] splats, measures how late its frames are ([FrameLatencyProbe]), and draws more
 * only while the answer stays short:
 *
 * - two samples in a row at or under [STEADY_MS] (one lucky frame is not enough): the budget
 *   grows — fourfold at or under [FAST_MS], twofold at or under [CALM_MS], by a quarter
 *   above, and by a quarter too when more would reach a budget that was just cut;
 * - a sample over [LIMIT_MS]: the budget is cut in proportion, to a quarter at most;
 * - in between it holds.
 *
 * A budget is judged only on frames that drew it: samples are ignored until the order sorted
 * for it is on screen, and so is the first one after, which may still cover the frames before
 * it. And it grows only on frames it limits: frames that do not show the cloud, or that draw
 * fewer splats than the budget allows because the caller asked for fewer, say nothing about
 * what the budget costs.
 *
 * Samples only mean something while frames follow one another, so the node keeps its view
 * painting while [isJudging]. That lasts a few frames: once the budget holds, the view is free
 * to go idle, and the node opens a new judgement ([wantsSample]) when its camera has moved
 * since, [WATCH_INTERVAL_MS] later at the earliest. A budget held under the whole cloud by slow
 * samples is retried [SLOW_HOLD_RETRIES] times unasked ([takeRetryDelayMs]): the slowness may
 * have been the page loading, not the splats.
 *
 * The same rule as Android's `SplatDetailGovernor`, on the browser's clock (milliseconds as
 * `Double`, what `performance.now()` returns). The two modules share no code today, as for
 * `SplatBuffers` and [SplatWebBuffers]; a change to one rule belongs in both.
 *
 * Free of Filament and of the DOM, and without a clock of its own, so the rule is unit-tested.
 */
internal class SplatDetailGovernor(private val total: Int, start: Int = START_BUDGET) {

    /** The budget never goes under this: something is always drawn. */
    val floor: Int = min(total, start)

    /** Splats the next sort may include, [floor]..[total]. */
    var budget: Int = floor
        private set

    /** A cloud no larger than [floor] is drawn whole from the first frame: nothing to adapt. */
    val canAdapt: Boolean get() = total > floor

    /**
     * Whether the budget is being decided: an order is on its way, or the one on screen has not
     * been judged yet. The view must keep painting meanwhile; `false` once the budget holds.
     */
    val isJudging: Boolean
        get() = drawn != budget || !isJudged

    private var drawn = NOTHING_DRAWN
    private var samples = 0
    private var previous = 0.0
    private var isJudged = false
    private var judgedAt = 0.0
    private var isHeldBySlowSamples = false
    private var retries = 0

    /** The budget the last cut started from: known to be too much, until it is drawn calmly. */
    private var tooMuch = Int.MAX_VALUE

    /**
     * An order sorted for [budget] is on screen: the frames from here on draw it.
     *
     * @return `true` when that is another budget than the one drawn so far, and the samples
     * start again.
     */
    fun onDrawn(budget: Int): Boolean {
        if (drawn == budget) return false
        drawn = budget
        samples = 0
        isJudged = false
        return true
    }

    /**
     * Whether a judgement is open at [nowMs]. A budget that holds is left alone; pass [reopen]
     * when something changed what it costs (the camera moved), and a new judgement opens once
     * the last one is [WATCH_INTERVAL_MS] old.
     */
    fun wantsSample(nowMs: Double, reopen: Boolean): Boolean {
        if (drawn != budget) return false
        if (isJudged) {
            if (!reopen || nowMs - judgedAt < WATCH_INTERVAL_MS) return false
            samples = 0
            isJudged = false
        }
        return true
    }

    /**
     * After a sample that ended a judgement: how long to wait before judging again unasked, so
     * that a budget held by slow samples is not kept for ever on a view nobody touches. `-1`
     * when there is nothing to retry: the budget was not held by slowness, or it was retried
     * [SLOW_HOLD_RETRIES] times already (a change of budget starts the count again). Each call
     * that returns a delay counts as one retry, and doubles the next.
     */
    fun takeRetryDelayMs(): Double {
        if (!isJudged || !isHeldBySlowSamples || retries >= SLOW_HOLD_RETRIES) return -1.0
        isHeldBySlowSamples = false
        return WATCH_INTERVAL_MS * (1 shl retries++)
    }

    /**
     * One [FrameLatencyProbe] sample. [limits] is whether the budget is what limited the frames
     * it covers: they showed the cloud, with as many splats as the budget allows.
     *
     * @return `true` when [budget] changed, and a sort for the new one is owed.
     */
    fun onSample(latencyMs: Double, limits: Boolean, nowMs: Double): Boolean {
        if (drawn != budget || isJudged) return false
        samples++
        if (samples < FIRST_JUDGED_SAMPLE) return false
        // At the floor there is nothing to cut: a slow sample there only delays growth. It is
        // usually the first frame, which also compiled the splat shader.
        if (latencyMs > LIMIT_MS && budget > floor) return cut(latencyMs)
        val isPair = samples > FIRST_JUDGED_SAMPLE
        val slower = if (isPair) max(latencyMs, previous) else Double.MAX_VALUE
        val quicker = if (isPair) min(latencyMs, previous) else 0.0
        previous = latencyMs
        if (!isPair) return false
        val canGrow = budget < total && limits
        if (canGrow && slower <= STEADY_MS) return grow(slower)
        // Nothing to add, or two slow samples in a row: the budget holds. One slow and one calm
        // decide nothing: sample again, though not for ever.
        if (!canGrow || quicker > STEADY_MS || samples >= SAMPLES_TO_GIVE_UP) {
            isJudged = true
            judgedAt = nowMs
            isHeldBySlowSamples = canGrow
        }
        return false
    }

    private fun grow(slower: Double): Boolean {
        // Drawn calmly at what was too much: the load has changed, the old limit no longer holds.
        if (budget >= tooMuch) tooMuch = Int.MAX_VALUE
        val factor = when {
            slower <= FAST_MS -> FAST_GROWTH
            slower <= CALM_MS -> CALM_GROWTH
            else -> CAUTIOUS_GROWTH
        }
        var next = budget * factor
        // Close to a known limit, approach it in small steps instead of jumping over it again.
        if (next >= tooMuch) next = min(next, budget * CAUTIOUS_GROWTH)
        budget = min(total.toDouble(), max(budget + 1.0, next)).toInt()
        retries = 0
        return true
    }

    private fun cut(latencyMs: Double): Boolean {
        tooMuch = budget
        // Aim inside the band where the budget holds, not at its edge: a sample just over the
        // limit must not cost a sort for a handful of splats, nor leave the next one just over.
        val kept = max(DEEPEST_CUT, CUT_TARGET_MS / latencyMs)
        budget = max(floor, (budget * kept).toInt())
        retries = 0
        return true
    }

    companion object {
        /** Splats of the first frames: few enough for a software WebGL to answer at once. */
        const val START_BUDGET = 8192

        /** Over this, the view no longer answers a finger: the budget is cut. */
        const val LIMIT_MS = 100.0

        /** At or under this, a quarter more still fits under [LIMIT_MS]: the budget grows. */
        const val STEADY_MS = 66.0

        /** At or under this, twice the splats still fit. */
        const val CALM_MS = 50.0

        /** At or under this, four times the splats still fit. */
        const val FAST_MS = 25.0

        /** What a cut aims for: between [STEADY_MS] and [LIMIT_MS], where the budget holds. */
        const val CUT_TARGET_MS = 80.0

        /** How long a budget that holds is left alone before it may be judged again. */
        const val WATCH_INTERVAL_MS = 1000.0

        /** How many times a budget held by slow samples is judged again unasked: 1, 2, 4 s later. */
        const val SLOW_HOLD_RETRIES = 3

        private const val FAST_GROWTH = 4.0
        private const val CALM_GROWTH = 2.0
        private const val CAUTIOUS_GROWTH = 1.25

        /** One sample never takes away more than three quarters. */
        private const val DEEPEST_CUT = 0.25

        /** The first sample after an order lands may still cover the frames before it. */
        private const val FIRST_JUDGED_SAMPLE = 2

        /** A budget whose samples keep disagreeing is left as it is after this many. */
        private const val SAMPLES_TO_GIVE_UP = 12

        private const val NOTHING_DRAWN = -1
    }
}

/**
 * Measures how late the frames are, one fence after the other.
 *
 * A browser gives a page no frame timings, and `requestAnimationFrame` alone hides a GPU that
 * is falling behind for as long as its queue absorbs it. What WebGL 2 does give is a sync
 * object: a marker put in the command stream, which reads "signaled" once the GPU has run
 * everything before it. A fence is armed on a frame tick and checked, without waiting, on the
 * following ones; the next is armed on the very tick that finds one reached, so while frames
 * follow one another every frame is covered by one fence. The time from arming a fence to
 * finding it reached is then what the page's thread and the GPU needed for that frame — the
 * sort included, which on the web runs on the same thread — to within a tick.
 *
 * Without a sync object ([createFence] returns one that is always reached) a sample is the time
 * between two ticks: less sharp, and still what the visitor feels.
 *
 * A fence still pending after [OVERDUE_MS] reports that much at once rather than when it
 * completes: by then the answer is "at least four times too slow", and waiting to learn how
 * much more only delays the cut. A tick more than [AWAY_MS] after the previous one is a tab
 * that was in the background, not a slow frame, and reports nothing. (A shorter absence reads
 * as one slow frame and costs a cut, which the next judgement gives back.)
 *
 * A fence still pending after [STUCK_MS] and [STUCK_POLLS] ticks is one that will never be
 * reached: a page held by a slow frame does not tick that often. The probe drops it and says
 * so once through [takeStuck], for the caller to time frames another way; left alone, it
 * would keep the governor waiting for ever on its first budget.
 *
 * Generic over the fence type and without a clock of its own, so it is unit-tested.
 */
internal class FrameLatencyProbe<F : Any>(
    private val createFence: () -> F?,
    private val isReached: (F) -> Boolean?,
    private val destroyFence: (F) -> Unit,
) {
    private var fence: F? = null
    private var armedAt = 0.0
    private var overdueReported = false
    private var lastPollAt = NEVER
    private var pollsSinceArmed = 0
    private var isStuck = false

    /** `true` once after a fence was given up as never reached; see the class comment. */
    fun takeStuck(): Boolean = isStuck.also { isStuck = false }

    /**
     * Call once per frame tick.
     *
     * @return the latency in milliseconds when this tick produced a sample, else [NO_SAMPLE].
     */
    fun poll(nowMs: Double): Double {
        if (lastPollAt != NEVER && nowMs - lastPollAt > AWAY_MS) drop()
        lastPollAt = nowMs
        val held = fence
        if (held == null) {
            arm(nowMs)
            return NO_SAMPLE
        }
        return when (isReached(held)) {
            true -> {
                val latency = nowMs - armedAt
                val alreadyReported = overdueReported
                drop()
                arm(nowMs)
                if (alreadyReported) NO_SAMPLE else latency
            }
            false -> {
                pollsSinceArmed++
                if (nowMs - armedAt >= STUCK_MS && pollsSinceArmed >= STUCK_POLLS) {
                    drop()
                    isStuck = true
                    NO_SAMPLE
                } else if (!overdueReported && nowMs - armedAt >= OVERDUE_MS) {
                    overdueReported = true
                    OVERDUE_MS
                } else {
                    NO_SAMPLE
                }
            }
            // A fence that cannot be read measures nothing: start again on the next tick.
            null -> {
                drop()
                NO_SAMPLE
            }
        }
    }

    /** Drops the fence in flight: what it covers is no longer what is being judged. */
    fun restart() {
        drop()
        lastPollAt = NEVER
    }

    private fun drop() {
        fence?.let { runCatching { destroyFence(it) } }
        fence = null
        overdueReported = false
    }

    private fun arm(nowMs: Double) {
        fence = createFence() ?: return
        armedAt = nowMs
        pollsSinceArmed = 0
    }

    companion object {
        const val NO_SAMPLE = -1.0

        /** Four times [SplatDetailGovernor.LIMIT_MS]: the deepest cut one sample can ask for. */
        const val OVERDUE_MS = 4 * SplatDetailGovernor.LIMIT_MS

        /**
         * Longer than a frame a visitor waits for, shorter than any stay in another tab. A
         * frame that really took this long has been reported as overdue well before.
         */
        const val AWAY_MS = 10_000.0

        /** No frame a page still ticks through is this late: such a fence is never reached. */
        const val STUCK_MS = 2_000.0

        /** Ticks a pending fence must have seen to be stuck: a held page does not tick. */
        const val STUCK_POLLS = 30

        private const val NEVER = Double.NEGATIVE_INFINITY
    }
}
