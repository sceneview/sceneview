package io.github.sceneview.splat

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * How much a `SplatNode` may draw in a frame, decided from how far behind the GPU is (#6058).
 *
 * A splat costs the GPU for its four vertices and for every pixel it blends, on every frame, and
 * nothing in a file says how many a phone sustains: the 233 808 splats of the demo's scan kept an
 * Adreno 610 busy for more than two seconds on one frame, which its driver treats as a hang and
 * answers by ending the process. So the node starts with [START_BUDGET] splats over [START_PIXELS]
 * pixels, asks the backend how late it is ([BackendLatencyProbe]), and draws more only while the
 * answer stays short.
 *
 * One clock governs both, the splats ([budget], fewer merged ones) and the pixels ([pixelBudget],
 * the same splats with a shorter reach), up and down alike:
 *
 * - two samples in a row at or under [STEADY_NANOS] (one lucky frame is not enough): what limits
 *   the picture grows — fourfold at or under [FAST_NANOS], twofold at or under [CALM_NANOS], by a
 *   quarter above, and by a quarter too when more would reach an amount that was just cut;
 * - two in a row over [LIMIT_NANOS] (one is a hiccup, or the frame that compiled the splat shader):
 *   both are cut in proportion, to a quarter at most, since one duration does not tell which of the
 *   two is slow;
 * - in between they hold, and that is when it is told: [budget] is doubled alone, then
 *   [pixelBudget] raised alone, and the raise kept only if the frames take no longer. A GPU slowed
 *   by pixels ends up with every splat of the scan, each shorter; one slowed by vertices with
 *   fewer splats and all their pixels. A phone still over the limit with the least of both, or
 *   after a cut that saved no time, holds there, and is told the same way, the pixels first: they
 *   are what closes the surfaces.
 *
 * An amount is judged only on frames that drew it: samples are ignored while an order sorted for
 * another budget is on its way, and so is the first one after it lands, which may still cover
 * the frames before it. And it grows only on frames it limits: frames that do not show the
 * cloud, or that draw fewer splats than the budget allows because the caller asked for fewer,
 * say nothing about what the budget costs.
 *
 * The node keeps its scene rendering while it [needsFrames]. Once the picture holds, the scene is free
 * to park, and it is judged again — the camera may have come closer, or moved away —
 * every [WATCH_INTERVAL_NANOS] for as long as something else makes the scene render. A picture
 * held under the whole cloud by slow samples is the one case where the node asks for frames
 * itself, [SLOW_HOLD_RETRIES] times ([takeRetryDelayNanos]): the slowness may have been the app
 * starting up, not the splats.
 *
 * Filament-free, and without a clock of its own, so the rule is tested on the JVM.
 *
 * @param startPixels What the first frames may blend: less than [START_PIXELS] when other nodes of
 *                    the same engine are adapting too.
 */
internal class SplatDetailGovernor(
    private val total: Int,
    start: Int = START_BUDGET,
    startPixels: Double = START_PIXELS,
) {

    /** The budget never goes under this: something is always drawn. */
    val floor: Int = min(total, start)

    private val splats = Amount(floor.toDouble(), floor.toDouble(), total.toDouble())
    private val pixels = Amount(startPixels, min(startPixels, LEAST_PIXELS), Double.MAX_VALUE)

    /**
     * What the splats on screen blend at the shortest reach that leaves surfaces closed
     * ([SplatViewpoint.closedPixels]). [pixelBudget] does not go under it, since a subject in one
     * piece on a slower frame is better than specks on a quick one. Unless a GPU needs
     * [BackendLatencyProbe.OVERDUE_NANOS] for as many: then it has to draw less than half of them.
     * Nor is a GPU asked at once for more than [UNPROVEN_STEP] times what it was seen to draw.
     */
    var closedPixels = 0.0
        set(value) {
            field = value
            setLeastPixels()
        }

    /** The fewest pixels that took the GPU that long, forgotten once it draws them calmly. */
    private var overduePixels = Double.MAX_VALUE

    /** The most pixels it drew sooner than that. */
    private var provenPixels = startPixels

    private fun setLeastPixels() {
        if (pixels.own >= overduePixels) overduePixels = Double.MAX_VALUE
        val closed = if (closedPixels < overduePixels / 2) min(closedPixels, provenPixels * UNPROVEN_STEP) else 0.0
        pixels.least = max(LEAST_PIXELS, closed)
    }

    /** Splats the next sort may include, [floor]..[total]. */
    val budget: Int get() = splats.value.toInt()

    /**
     * Pixels the splats of a frame may blend, wherever its camera is: from the frame it changes on,
     * without a sort.
     */
    val pixelBudget: Double get() = pixels.value

    /** A cloud no larger than [floor] is drawn whole from the first frame: nothing to adapt. */
    val canAdapt: Boolean get() = total > floor

    /**
     * Whether the picture is being decided: an order is on its way, or the one on screen has not
     * been judged yet, including periodic checks.
     */
    val isJudging: Boolean
        get() = drawn != budget || !isJudged

    /** A periodic check borrows frames. Two scans must never keep each other's checks running. */
    val needsFrames: Boolean get() = isJudging && !watching
    private var watching = false

    private var drawn = NOTHING_DRAWN
    private var samples = 0
    private var previous = 0L
    private var wasPreviousBusy = false
    private var isJudged = false
    private var judgedAt = 0L
    private var wasLimitedByPixels = false
    private var isHeldBySlowSamples = false
    private var retries = 0

    /** The amount being raised alone, and the latency before that. */
    private var trial: Amount? = null
    private var latencyBeforeTrial = 0L
    private var hasGainedByTrial = false

    /** The latency the last cut was for, until it is known whether it helped. 0 once it is. */
    private var latencyBeforeCut = 0L

    /** Over this a cut helps: [LIMIT_NANOS], or more for a phone that is as late with the least picture. */
    private var limit = LIMIT_NANOS

    /**
     * An order sorted for [budget] reached the GPU: the frames from here on draw it.
     *
     * @return `true` when that is another budget than the one drawn so far, and the samples
     * start again.
     */
    fun onDrawn(budget: Int): Boolean {
        if (drawn == budget) return false
        drawn = budget
        judgeAgain()
        return true
    }

    /** Roll back an unaffordable raise. Keep timing pixels and slow frames. */
    fun onMemoryLimit(count: Int) {
        if (drawn == budget && count >= budget) return
        splats.own = count.coerceIn(floor, budget).toDouble()
        trial = null
        judgeAgain(watching = true)
    }

    /**
     * Call on each frame-loop tick: whether the backend should be sampled on this one. Opens a
     * new judgment when the last one is [WATCH_INTERVAL_NANOS] old, and at once when
     * [pixelBudget] starts to shorten the splats: the camera came closer, and a phone that can
     * should not wait for its picture. A judgment under way starts again when that changes: its
     * samples are of frames that drew something else.
     */
    fun wantsSample(nowNanos: Long, isLimitedByPixels: Boolean = false): Boolean {
        if (drawn != budget) return false
        val isNews = isLimitedByPixels != wasLimitedByPixels
        wasLimitedByPixels = isLimitedByPixels
        if (isJudged) {
            val isCloser = isNews && isLimitedByPixels
            if (!isCloser && nowNanos - judgedAt < WATCH_INTERVAL_NANOS) return false
            judgeAgain(watching = !isCloser)
        } else if (isNews) {
            judgeAgain()
        }
        return true
    }

    /**
     * After a sample that ended a judgment: how long to wait before asking the scene for a
     * frame, so that a budget held by slow samples is judged again without anyone touching the
     * screen. `-1` when there is nothing to retry: the budget was not held by slowness, or it
     * was retried [SLOW_HOLD_RETRIES] times already (a change of budget starts the count again).
     * Each call that returns a delay counts as one retry, and doubles the next.
     */
    fun takeRetryDelayNanos(): Long {
        if (!isJudged || !isHeldBySlowSamples || retries >= SLOW_HOLD_RETRIES) return -1L
        isHeldBySlowSamples = false
        return WATCH_INTERVAL_NANOS shl retries++
    }

    /**
     * One [BackendLatencyProbe] sample. [limits] is whether [budget] is what limited the frames it
     * covers: they showed the cloud, with as many splats as the budget allows.
     * [isLimitedByPixels] is whether [pixelBudget] did, by shortening them, and [drawnPixels]
     * about how many they blended. [wasSeenBusy] is [BackendLatencyProbe.wasSeenBusy]: without it
     * the tick may have come late on its own. That cuts nothing, but a raise that made it later
     * is still undone.
     *
     * @return `true` when [budget] or [pixelBudget] changed. A sort is owed for the first only.
     */
    fun onSample(
        latencyNanos: Long,
        limits: Boolean,
        nowNanos: Long,
        isLimitedByPixels: Boolean = false,
        drawnPixels: Double = 0.0,
        wasSeenBusy: Boolean = true,
    ): Boolean {
        if (drawn != budget || isJudged) return false
        samples++
        if (samples < FIRST_JUDGED_SAMPLE) return false
        val isPair = samples > FIRST_JUDGED_SAMPLE
        val slower = if (isPair) max(latencyNanos, previous) else Long.MAX_VALUE
        val quicker = if (isPair) min(latencyNanos, previous) else 0L
        previous = latencyNanos
        val isGpuLate = quicker >= BackendLatencyProbe.OVERDUE_NANOS || (wasSeenBusy && wasPreviousBusy)
        wasPreviousBusy = wasSeenBusy
        if (trial != null && latencyNanos > limit) return endTrial(isKept = false)
        if (!isPair) return false
        if (quicker >= BackendLatencyProbe.OVERDUE_NANOS) {
            overduePixels = min(overduePixels, drawnPixels)
        } else if (slower < BackendLatencyProbe.OVERDUE_NANOS) {
            provenPixels = max(provenPixels, drawnPixels)
        }
        val judgedPixels = pixels.value
        setLeastPixels()
        if (pixels.value > judgedPixels) {
            // Proven enough for a step toward closed surfaces: nothing else before that is timed.
            trial = null
            latencyBeforeCut = 0L
            judgeAgain()
            return true
        }
        val isCutInVain = quicker < BackendLatencyProbe.OVERDUE_NANOS && quicker > latencyBeforeCut - FREE_NANOS &&
            latencyBeforeCut != 0L
        latencyBeforeCut = 0L
        if (quicker > limit) {
            val canCut = !splats.isLeast || (!pixels.isLeast && drawnPixels > pixels.least)
            if (canAdapt && canCut && !isCutInVain && isGpuLate) return cut(quicker, drawnPixels)
            // Still late with nothing left to cut, or after a cut that saved no time: what else costs
            // none is worth a try. Not on an overdue frame, though: all the probe says of it is that it
            // takes longer than that.
            if (isCutInVain || !isGpuLate || slower <= quicker + 2 * FREE_NANOS) {
                limit = min(slower + 2 * FREE_NANOS, BackendLatencyProbe.OVERDUE_NANOS - 1)
                splats.failures = 0
                pixels.failures = 0
            }
        }
        if (trial != null && quicker > STEADY_NANOS) {
            val isFree = slower <= latencyBeforeTrial ||
                slower <= min(latencyBeforeTrial + FREE_NANOS, limit - FREE_NANOS)
            // One raise after the other must not add up.
            if (isFree) limit = min(limit, max(LIMIT_NANOS, slower + 2 * FREE_NANOS))
            return endTrial(isFree)
        }
        val canGrow = (limits && !splats.isMost) || isLimitedByPixels
        if (canGrow && slower <= STEADY_NANOS) return grow(slower, limits, isLimitedByPixels, drawnPixels)
        // Nothing to add, or two slow samples in a row: the picture holds. One slow and one calm
        // decide nothing: sample again, though not for ever.
        if (!canGrow || quicker > STEADY_NANOS || samples >= SAMPLES_TO_GIVE_UP) {
            val isSteady = quicker > STEADY_NANOS && slower <= limit
            if (canGrow && isSteady && tryMore(slower, limits, isLimitedByPixels)) return true
            isJudged = true
            judgedAt = nowNanos
            isHeldBySlowSamples = canGrow
            trial = null
        }
        return false
    }

    private fun judgeAgain(watching: Boolean = false) {
        this.watching = watching
        samples = 0
        isJudged = false
    }

    private fun grow(slower: Long, limits: Boolean, isLimitedByPixels: Boolean, drawnPixels: Double): Boolean {
        val factor = when {
            slower <= FAST_NANOS -> FAST_GROWTH
            slower <= CALM_NANOS -> CALM_GROWTH
            else -> CAUTIOUS_GROWTH
        }
        if (limits) splats.grow(factor)
        // More splats blend a little more: the pixels grow with them, once half of them are used.
        if (isLimitedByPixels || drawnPixels >= pixels.value / 2) pixels.grow(factor)
        splats.failures = 0
        pixels.failures = 0
        hasGainedByTrial = false
        limit = LIMIT_NANOS
        trial = null
        retries = 0
        judgeAgain()
        return true
    }

    private fun cut(latencyNanos: Long, drawnPixels: Double): Boolean {
        // Aim inside the band where the budget holds, not at its edge: a sample just over the
        // limit must not cost a sort for a handful of splats, nor leave the next one just over.
        val kept = max(DEEPEST_CUT, CUT_TARGET_NANOS.toDouble() / latencyNanos)
        splats.cut(kept, splats.value)
        // Frames that blend next to nothing are not slow for their pixels.
        if (drawnPixels > pixels.least) pixels.cut(kept, drawnPixels)
        // Too much again after a raise that seemed free: leave it there until the load drops.
        if (hasGainedByTrial) {
            splats.failures = TRIES
            pixels.failures = TRIES
        }
        latencyBeforeCut = latencyNanos
        retries = 0
        judgeAgain()
        return true
    }

    /** Raises alone the first amount that limits the picture and is not known to cost time. */
    private fun tryMore(slower: Long, limits: Boolean, isLimitedByPixels: Boolean): Boolean {
        val canTrySplats = limits && !splats.isMost && !splats.isTried
        val canTryPixels = isLimitedByPixels && !pixels.isTried
        val next = when {
            canTryPixels && (limit > LIMIT_NANOS || !canTrySplats) -> pixels
            canTrySplats -> splats
            else -> return false
        }
        trial = next
        latencyBeforeTrial = slower
        next.tryMore(if (next === splats) CALM_GROWTH else TRIED_PIXELS)
        judgeAgain()
        return true
    }

    private fun endTrial(isKept: Boolean): Boolean {
        val tried = trial ?: return false
        trial = null
        if (isKept) {
            hasGainedByTrial = true
            tried.failures = 0
        } else {
            // Late whatever it draws, a phone that gives up shows holes for nothing: once may be a hiccup.
            tried.undo(if (limit > LIMIT_NANOS) 1 else TRIES)
        }
        judgeAgain()
        return true
    }

    /** Splats or pixels: how much of them, and what is known of too much. */
    private class Amount(start: Double, var least: Double, val most: Double) {
        /** What the GPU was found to sustain, which may be less than the [least] to draw now. */
        var own = start
        val value get() = max(own, least)

        /** Raised alone, it cost time: [TRIES] of them, and it is not tried again. */
        var failures = 0
        val isTried get() = failures >= TRIES

        /** What the last cut started from: known to be too much, until it is drawn calmly. */
        private var tooMuch = Double.MAX_VALUE
        private var beforeTrial = start

        val isLeast get() = value <= least
        val isMost get() = value >= most

        fun grow(factor: Double) {
            // Drawn calmly at what was too much: the load has changed, the old limit no longer holds.
            if (value >= tooMuch) tooMuch = Double.MAX_VALUE
            var next = floor(value * factor)
            // Close to a known limit, approach it in small steps instead of jumping over it again.
            if (next >= tooMuch) next = min(next, floor(value * CAUTIOUS_GROWTH))
            own = min(most, max(value + 1, next))
        }

        fun cut(kept: Double, used: Double) {
            tooMuch = min(value, used)
            // Never deeper than the deepest cut, even when little of it was used.
            own = min(own, max(least, floor(max(value * DEEPEST_CUT, tooMuch * kept))))
        }

        fun tryMore(factor: Double) {
            beforeTrial = own
            own = min(most, floor(value * factor))
        }

        fun undo(failures: Int) {
            own = beforeTrial
            this.failures += failures
        }
    }

    companion object {
        /**
         * Splats of the first frames. Small enough that the phone of #6058, where 233 808 of
         * them cost up to 2.5 s a frame, spends under 100 ms on them; a phone that draws them in
         * a frame reaches half a million three steps later.
         */
        const val START_BUDGET = 8192

        /**
         * Pixels of the first frames: about one screen of 1080 x 2400, where the whole scan of
         * #6058 blends eight or more.
         */
        const val START_PIXELS = 3_000_000.0

        /** The pixels never go under this: what [START_BUDGET] splats of that scan blended unmerged. */
        const val LEAST_PIXELS = 1_000_000.0

        /** Over this, the scene no longer answers a finger: the budget is cut. */
        const val LIMIT_NANOS = 100_000_000L

        /** At or under this, a quarter more still fits under [LIMIT_NANOS]: the budget grows. */
        const val STEADY_NANOS = 66_000_000L

        /** At or under this, twice the splats still fit. */
        const val CALM_NANOS = 50_000_000L

        /** At or under this, four times the splats still fit. */
        const val FAST_NANOS = 25_000_000L

        /** What a cut aims for: between [STEADY_NANOS] and [LIMIT_NANOS], where the budget holds. */
        const val CUT_TARGET_NANOS = 80_000_000L

        /** A raise that adds no more than this is free: about a tick, which is what a sample is worth. */
        const val FREE_NANOS = 12_000_000L

        /**
         * How long a budget that holds is left alone before it is judged again. Longer than the
         * settle frames a render-on-demand scene draws after its last activity plus the longest
         * wait for a sample, or the end of one judgment would open the next and the scene would
         * never park.
         */
        const val WATCH_INTERVAL_NANOS = 1_000_000_000L

        /** How many times a budget held by slow samples is judged again unasked: 1, 2, 4 s later. */
        const val SLOW_HOLD_RETRIES = 3

        private const val FAST_GROWTH = 4.0
        private const val CALM_GROWTH = 2.0
        private const val CAUTIOUS_GROWTH = 1.25
        private const val TRIED_PIXELS = 1.5
        private const val UNPROVEN_STEP = 2.5
        private const val TRIES = 2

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
 * Measures how late the backend is, one fence after the other: the time between asking for a
 * fence and finding it reached is what the driver thread and the GPU needed to finish what was
 * queued before it — shader compilation, uploads and the frames themselves. `SplatNode` takes the
 * frames of its scene for fences: one is reached once the GPU is ready for the next.
 *
 * A fence is armed on a frame-loop tick and checked, without waiting, on the following ones; the
 * next is armed on the very tick that finds one reached, so while frames follow one another
 * every frame is covered by one fence, and a sample reads what a frame costs, to within a tick.
 * (A fence that covers no frame, the first of a series, is reached a tick later: the governor
 * does not judge it.) A fence still pending after [OVERDUE_NANOS] reports that much at once
 * rather than when it completes: by then the answer is "at least four times too slow", and
 * waiting to learn how much more only delays the cut.
 *
 * The ticks must keep coming while a fence is pending, or the wait for the next tick is counted
 * as the backend's: the owner keeps its scene rendering, calls [restart] when it stops
 * sampling, and asks [wasSeenBusy] whether the backend was late or only the tick.
 *
 * Generic over the fence type and without a clock of its own, like `FreshFenceProbe`.
 */
internal class BackendLatencyProbe<F : Any>(
    private val createFence: () -> F?,
    private val isReached: (F) -> Boolean?,
    private val destroyFence: (F) -> Unit,
    private val waitingForFrame: (F) -> Boolean = { false },
) {
    private var fence: F? = null
    private var armedAt = 0L
    private var skipped = false
    private var overdueReported = false
    private var lastPollAt = NEVER
    private var isSeenBusy = false

    /**
     * Whether a tick found the backend still busy during the last sample. If none did, the sample
     * is the time to the next tick, which an app busy elsewhere makes as long as it likes.
     */
    var wasSeenBusy = false
        private set

    /**
     * Call once per frame-loop tick, on the engine's thread.
     *
     * @return the latency in nanoseconds when this tick produced a sample, else [NO_SAMPLE].
     */
    fun poll(nowNanos: Long): Long {
        // A tick this long after the previous one is an app that was in the background, not a GPU
        // that was late: what the pending fence would report is how long the user was away.
        if (lastPollAt != NEVER && nowNanos - lastPollAt > AWAY_NANOS) drop()
        lastPollAt = nowNanos
        val held = fence
        if (held == null) {
            arm(nowNanos)
            return NO_SAMPLE
        }
        if (waitingForFrame(held)) {
            skipped = true
            return NO_SAMPLE
        }
        // Filament tells us about frame N only after N+1. If N already finished during a
        // cap, its cost is unknown. Grow at most a quarter. If still busy, time it in full.
        val elapsed = nowNanos - armedAt
        val latency = if (skipped) min(elapsed, SplatDetailGovernor.STEADY_NANOS) else elapsed
        skipped = false
        return when (isReached(held)) {
            true -> {
                val alreadyReported = overdueReported
                wasSeenBusy = isSeenBusy
                drop()
                arm(nowNanos)
                if (alreadyReported) NO_SAMPLE else latency
            }
            false -> {
                isSeenBusy = true
                if (!overdueReported && elapsed >= OVERDUE_NANOS) {
                    overdueReported = true
                    wasSeenBusy = true
                    OVERDUE_NANOS
                } else {
                    NO_SAMPLE
                }
            }
            // An errored fence measures nothing: start again on the next tick.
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
        skipped = false
        overdueReported = false
        isSeenBusy = false
    }

    private fun arm(nowNanos: Long) {
        fence = createFence() ?: return
        armedAt = nowNanos
    }

    companion object {
        const val NO_SAMPLE = -1L

        /** Four times [SplatDetailGovernor.LIMIT_NANOS]: the deepest cut one sample can ask for. */
        const val OVERDUE_NANOS = 4 * SplatDetailGovernor.LIMIT_NANOS

        /** Longer than any frame a process survives: the Adreno driver gives up after 2 s. */
        const val AWAY_NANOS = 3_000_000_000L

        private const val NEVER = Long.MIN_VALUE
    }
}

/**
 * Whether the world point ([x], [y], [z]) projects inside the frame of a camera, given its
 * column-major view and projection matrices as Filament returns them.
 */
internal fun isPointInView(
    viewFromWorld: DoubleArray,
    clipFromView: DoubleArray,
    x: Double,
    y: Double,
    z: Double,
): Boolean {
    val vx = viewFromWorld[0] * x + viewFromWorld[4] * y + viewFromWorld[8] * z + viewFromWorld[12]
    val vy = viewFromWorld[1] * x + viewFromWorld[5] * y + viewFromWorld[9] * z + viewFromWorld[13]
    val vz = viewFromWorld[2] * x + viewFromWorld[6] * y + viewFromWorld[10] * z + viewFromWorld[14]
    val vw = viewFromWorld[3] * x + viewFromWorld[7] * y + viewFromWorld[11] * z + viewFromWorld[15]
    val cx = clipFromView[0] * vx + clipFromView[4] * vy + clipFromView[8] * vz + clipFromView[12] * vw
    val cy = clipFromView[1] * vx + clipFromView[5] * vy + clipFromView[9] * vz + clipFromView[13] * vw
    val cw = clipFromView[3] * vx + clipFromView[7] * vy + clipFromView[11] * vz + clipFromView[15] * vw
    return cw > 0.0 && cx >= -cw && cx <= cw && cy >= -cw && cy <= cw
}
