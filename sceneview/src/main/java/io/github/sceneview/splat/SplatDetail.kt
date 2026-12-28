package io.github.sceneview.splat

import kotlin.math.max
import kotlin.math.min

/**
 * How many splats a `SplatNode` may draw, decided from how far behind the GPU is (#6058).
 *
 * A splat costs the GPU for its four vertices and for every pixel it blends, on every frame, and
 * nothing in a file says how many a phone sustains: the 233 808 splats of the demo's scan kept an
 * Adreno 610 busy for more than two seconds on one frame, which its driver treats as a hang and
 * answers by ending the process. So the node starts with [START_BUDGET] splats, asks the backend
 * how late it is ([BackendLatencyProbe]), and draws more only while the answer stays short:
 *
 * - two samples in a row at or under [STEADY_NANOS] (one lucky frame is not enough): the budget
 *   grows — fourfold at or under [FAST_NANOS], twofold at or under [CALM_NANOS], by a quarter
 *   above, and by a quarter too when more would reach a budget that was just cut;
 * - a sample over [LIMIT_NANOS]: the budget is cut in proportion, to a quarter at most;
 * - in between it holds.
 *
 * A budget is judged only on frames that drew it: samples are ignored while an order sorted for
 * another budget is on its way, and so is the first one after it lands, which may still cover
 * the frames before it. And it grows only on frames it limits: frames that do not show the
 * cloud, or that draw fewer splats than the budget allows because the caller asked for fewer,
 * say nothing about what the budget costs.
 *
 * **A scene can be slow without its splats.** A sample times the whole frame, and a scene whose
 * other nodes, effects or resolution take a quarter of a second takes it whatever the cloud draws:
 * blurring the scan would cost its detail and give nothing back. So a phone found slow twice at
 * [floor] is not left there. The node draws twice as many splats and looks: while the frame costs
 * no more than half as much again as the scene does ([sceneCost]), it goes on; past that the splats
 * are what is slow, and the budget is cut. Two failures and it stays where it is.
 *
 * Samples only mean something while frames follow one another, so the node keeps its scene
 * rendering while [isJudging]. That lasts a few frames: once the budget holds, the scene is free
 * to park, and the budget is judged again — the camera may have come closer, or moved away —
 * every [WATCH_INTERVAL_NANOS] for as long as something else makes the scene render. A budget
 * held under the whole cloud by slow samples is the one case where the node asks for frames
 * itself, [SLOW_HOLD_RETRIES] times ([takeRetryDelayNanos]): the slowness may have been the app
 * starting up, not the splats.
 *
 * Filament-free, and without a clock of its own, so the rule is tested on the JVM.
 */
internal class SplatDetailGovernor(private val total: Int, start: Int = START_BUDGET) {

    /** The budget never goes under this: something is always drawn. */
    val floor: Int = min(total, start)

    /** Splats the next sort may include, [floor]..[total]. */
    var budget: Int = floor
        private set

    /**
     * Pixels the splats of the next sort may blend. Merged splats are fewer but not smaller, so a
     * budget in splats alone would let a camera close to a scan, or inside it, hold the GPU for
     * seconds. It is [FIRST_PIXELS] until frames came back in time, then what the GPU blends in
     * [LONGEST_FRAME_NANOS] at the best speed they showed.
     */
    val pixelBudget: Double
        get() = if (budget == total) Double.MAX_VALUE else max(FIRST_PIXELS, pixelsPerNano * LONGEST_FRAME_NANOS)

    /** The best speed seen, the rest of the frame included: less than what the GPU can do. */
    private var pixelsPerNano = 0.0
    private var drawnPixels = 0.0

    /** A cloud no larger than [floor] is drawn whole from the first frame: nothing to adapt. */
    val canAdapt: Boolean get() = total > floor

    /**
     * Whether the budget is being decided: an order is on its way, or the one on screen has not
     * been judged yet. The scene must keep rendering meanwhile; `false` once the budget holds.
     */
    val isJudging: Boolean
        get() = drawn != budget || !isJudged

    private var drawn = NOTHING_DRAWN
    private var samples = 0
    private var previous = 0L
    private var isJudged = false
    private var judgedAt = 0L
    private var isHeldBySlowSamples = false
    private var retries = 0

    /** The budget the last cut started from: known to be too much, until it is drawn calmly. */
    private var tooMuch = Int.MAX_VALUE

    /**
     * What a frame of this scene costs with hardly any splat, once it was found slow at [floor]; 0
     * while the splats are what is judged. A frame never costs less than the scene does, so any
     * quicker pair of samples lowers it: a cost read while the app was starting up corrects itself.
     */
    private var sceneCost = 0L
    private var isSlowAtFloor = false
    private var failures = 0

    private val isSceneSlow: Boolean get() = sceneCost > STEADY_NANOS

    /** Two samples at or under this: the budget grows. */
    private val steady: Long
        get() = if (budget == floor) STEADY_NANOS else max(STEADY_NANOS, sceneCost + sceneCost / 4)

    /** Over this, the budget is cut. Under what the probe reports for a fence still pending. */
    private val limit: Long
        get() = max(LIMIT_NANOS, min(sceneCost + sceneCost / 2, BackendLatencyProbe.OVERDUE_NANOS - 1))

    /**
     * An order sorted for [budget] reached the GPU: the frames from here on draw it, and blend
     * about [pixels] (0 when nobody counted them).
     *
     * @return `true` when that is another budget than the one drawn so far, and the samples
     * start again.
     */
    fun onDrawn(budget: Int, pixels: Double = 0.0): Boolean {
        drawnPixels = pixels
        if (drawn == budget) return false
        drawn = budget
        samples = 0
        isJudged = false
        return true
    }

    /**
     * Call on each frame-loop tick: whether the backend should be sampled on this one. Opens a
     * new judgement when the last one is [WATCH_INTERVAL_NANOS] old.
     */
    fun wantsSample(nowNanos: Long): Boolean {
        if (drawn != budget) return false
        if (isJudged) {
            if (nowNanos - judgedAt < WATCH_INTERVAL_NANOS) return false
            samples = 0
            isJudged = false
        }
        return true
    }

    /**
     * After a sample that ended a judgement: how long to wait before asking the scene for a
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
     * One [BackendLatencyProbe] sample. [limits] is whether the budget is what limited the
     * frames it covers: they showed the cloud, with as many splats as the budget allows.
     *
     * @return `true` when [budget] changed, and a sort for the new one is owed.
     */
    fun onSample(latencyNanos: Long, limits: Boolean, nowNanos: Long): Boolean {
        if (drawn != budget || isJudged) return false
        samples++
        if (samples < FIRST_JUDGED_SAMPLE) return false
        val isPair = samples > FIRST_JUDGED_SAMPLE
        val slower = if (isPair) max(latencyNanos, previous) else Long.MAX_VALUE
        val quicker = if (isPair) min(latencyNanos, previous) else 0L
        previous = latencyNanos
        if (isPair) {
            sceneCost = min(sceneCost, slower)
            if (limits && slower < BackendLatencyProbe.OVERDUE_NANOS) {
                pixelsPerNano = max(pixelsPerNano, drawnPixels / slower)
            }
        }
        // At the floor there is nothing to cut: a slow sample there only delays growth. It is
        // usually the first frame, which also compiled the splat shader. In a scene slow by
        // itself one late frame is nothing new either: there it takes two.
        val isTooSlow = if (isSceneSlow) quicker > limit else latencyNanos > limit
        if (isTooSlow && budget > floor) return cut(latencyNanos)
        if (!isPair) return false
        val canGrow = budget < total && limits
        if (canGrow && slower <= steady) return grow(slower)
        // Nothing to add, or two slow samples in a row: the budget holds. One slow and one calm
        // decide nothing: sample again, though not for ever.
        if (!canGrow || quicker > steady || samples >= SAMPLES_TO_GIVE_UP) {
            if (canGrow && budget == floor) {
                // Slow twice, a second apart: no longer the app starting up. Is it the splats?
                if (isSlowAtFloor && failures < FAILURES_TO_GIVE_UP) {
                    if (slower < SCENE_COST_LIMIT_NANOS) {
                        sceneCost = slower
                        return grow(slower)
                    }
                    // One frame later than the others does not tell what the scene costs.
                    if (quicker < SCENE_COST_LIMIT_NANOS && samples < SAMPLES_TO_GIVE_UP) return false
                }
                isSlowAtFloor = true
            }
            isJudged = true
            judgedAt = nowNanos
            isHeldBySlowSamples = canGrow
        }
        return false
    }

    private fun grow(slower: Long): Boolean {
        // Drawn calmly at what was too much: the load has changed, the old limit no longer holds.
        if (budget >= tooMuch) tooMuch = Int.MAX_VALUE
        val factor = when {
            slower <= FAST_NANOS -> FAST_GROWTH
            slower <= CALM_NANOS || isSceneSlow -> CALM_GROWTH
            else -> CAUTIOUS_GROWTH
        }
        var next = (budget * factor).toLong()
        // Close to a known limit, approach it in small steps instead of jumping over it again.
        if (next >= tooMuch) next = min(next, (budget * CAUTIOUS_GROWTH).toLong())
        budget = min(total.toLong(), max(budget + 1L, next)).toInt()
        if (!isSceneSlow) {
            sceneCost = 0
            failures = 0
            isSlowAtFloor = false
            // Not in a slow scene, where samples disagree more: it must be left to park.
            retries = 0
        }
        return true
    }

    private fun cut(latencyNanos: Long): Boolean {
        tooMuch = budget
        // Aim inside the band where the budget holds, not at its edge: a sample just over the
        // limit must not cost a sort for a handful of splats, nor leave the next one just over.
        val target = if (isSceneSlow) (steady + limit) / 2 else CUT_TARGET_NANOS
        val kept = max(DEEPEST_CUT, target.toDouble() / latencyNanos)
        budget = max(floor, (budget * kept).toInt())
        if (!isSceneSlow) retries = 0 else if (budget == floor) failures++
        return true
    }

    companion object {
        /**
         * Splats of the first frames. Small enough that the phone of #6058, where 233 808 of
         * them cost up to 2.5 s a frame, spends under 100 ms on them; a phone that draws them in
         * a frame reaches half a million three steps later.
         */
        const val START_BUDGET = 8192

        /**
         * Nine screens of 1080 x 2400: a scan that fills the frame, and under half of the pixels
         * of the frame that took the phone of #6058 up to 2.5 s.
         */
        const val FIRST_PIXELS = 24_000_000.0

        /** Half of what the Adreno driver takes for a hang: better a slow frame than no process. */
        const val LONGEST_FRAME_NANOS = 1_000_000_000.0

        /** Over this, the scene no longer answers a finger: the budget is cut. */
        const val LIMIT_NANOS = 100_000_000L

        /** At or under this, a quarter more still fits under [LIMIT_NANOS]: the budget grows. */
        const val STEADY_NANOS = 66_000_000L

        /** At or under this, twice the splats still fit. */
        const val CALM_NANOS = 50_000_000L

        /** At or under this, four times the splats still fit. */
        const val FAST_NANOS = 25_000_000L

        /**
         * The slowest scene that is tried with more splats. Slower ones leave no room between what
         * they cost and what the probe can tell ([BackendLatencyProbe.OVERDUE_NANOS]).
         */
        const val SCENE_COST_LIMIT_NANOS = 300_000_000L

        /** What a cut aims for: between [STEADY_NANOS] and [LIMIT_NANOS], where the budget holds. */
        const val CUT_TARGET_NANOS = 80_000_000L

        /**
         * How long a budget that holds is left alone before it is judged again. Longer than the
         * settle frames a render-on-demand scene draws after its last activity plus the longest
         * wait for a sample, or the end of one judgement would open the next and the scene would
         * never park.
         */
        const val WATCH_INTERVAL_NANOS = 1_000_000_000L

        /** How many times a budget held by slow samples is judged again unasked: 1, 2, 4 s later. */
        const val SLOW_HOLD_RETRIES = 3

        private const val FAST_GROWTH = 4.0
        private const val CALM_GROWTH = 2.0
        private const val CAUTIOUS_GROWTH = 1.25

        /** One sample never takes away more than three quarters. */
        private const val DEEPEST_CUT = 0.25

        /** The first sample after an order lands may still cover the frames before it. */
        private const val FIRST_JUDGED_SAMPLE = 2

        /** After this many cuts back to the first budget, the splats are what is slow. */
        private const val FAILURES_TO_GIVE_UP = 2

        /** A budget whose samples keep disagreeing is left as it is after this many. */
        private const val SAMPLES_TO_GIVE_UP = 12

        private const val NOTHING_DRAWN = -1
    }
}

/**
 * Measures how late the backend is, one fence after the other: the time between asking for a
 * fence and finding it reached is what the driver thread and the GPU needed to finish everything
 * queued before it — shader compilation, uploads and the frames themselves.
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
 * as the backend's: the owner keeps its scene rendering, and calls [restart] when it stops
 * sampling.
 *
 * Generic over the fence type and without a clock of its own, like `FreshFenceProbe`.
 */
internal class BackendLatencyProbe<F : Any>(
    private val createFence: () -> F?,
    private val isReached: (F) -> Boolean?,
    private val destroyFence: (F) -> Unit,
) {
    private var fence: F? = null
    private var armedAt = 0L
    private var overdueReported = false
    private var lastPollAt = NEVER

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
        return when (isReached(held)) {
            true -> {
                val latency = nowNanos - armedAt
                val alreadyReported = overdueReported
                drop()
                arm(nowNanos)
                if (alreadyReported) NO_SAMPLE else latency
            }
            false -> if (!overdueReported && nowNanos - armedAt >= OVERDUE_NANOS) {
                overdueReported = true
                OVERDUE_NANOS
            } else {
                NO_SAMPLE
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
        overdueReported = false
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
