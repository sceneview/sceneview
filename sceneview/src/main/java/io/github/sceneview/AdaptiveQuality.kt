// `RenderQuality.Adaptive`: the look of `RenderQuality.Default`, with less of it while the scene moves
// on a phone that cannot draw it at 30 fps. [QualityLadder] decides from what frames cost and
// [SceneMotion] tells a moving scene from one at rest, both without a Filament object, so plain JVM
// tests run them. [AdaptiveQuality] connects them to a Filament view and renderer.
@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview

import android.util.Log
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.android.filament.Renderer
import com.google.android.filament.View
import com.google.android.filament.View.AmbientOcclusionOptions
import com.google.android.filament.View.QualityLevel
import com.google.android.filament.View.ShadowType
import io.github.sceneview.utils.GlRenderer
import io.github.sceneview.utils.OpenGL

/**
 * What [RenderQuality.Adaptive] leaves out while a scene moves.
 *
 * @property resolutionScale share of the view's width and height that is rendered, then upscaled.
 * @property hardShadows shadows without a penumbra (`ShadowType.PCF`).
 * @property noAmbientOcclusion no SSAO.
 */
@ExperimentalSceneViewApi
data class AdaptiveSavings(
    val resolutionScale: Float = 1f,
    val hardShadows: Boolean = false,
    val noAmbientOcclusion: Boolean = false,
)

/**
 * Holds [RenderQuality.Adaptive] at these savings, whatever a frame costs: to see on a fast phone
 * what a slow one shows, or to measure one saving alone. `null`, the default, lets it measure.
 *
 * ```kotlin
 * CompositionLocalProvider(LocalAdaptiveSavings provides AdaptiveSavings(resolutionScale = 0.5f)) {
 *     SceneView(renderQuality = RenderQuality.Adaptive) { … }
 * }
 * ```
 */
@ExperimentalSceneViewApi
val LocalAdaptiveSavings: ProvidableCompositionLocal<AdaptiveSavings?> = staticCompositionLocalOf { null }

private val NO_SAVINGS = AdaptiveSavings()

/** What a moving scene is drawn with, from the whole [RenderQuality.Default] look to the cheapest one. */
internal enum class QualityStep(
    val savings: AdaptiveSavings,
    /** How far over budget a frame has to be to go one step further. 1.2 is 25 fps. */
    val lateAt: Float,
) {
    Full(NO_SAVINGS, lateAt = 1f),
    LowerResolution(AdaptiveSavings(resolutionScale = 0.67f), lateAt = 1.2f),
    Cheapest(
        AdaptiveSavings(resolutionScale = 0.5f, hardShadows = true, noAmbientOcclusion = true),
        lateAt = Float.POSITIVE_INFINITY,
    ),
}

/** What a frame may cost before it counts as late: 30 fps. */
internal const val ADAPTIVE_FRAME_BUDGET_NANOS: Long = 33_333_333L

/** Frames in a row that decide a step down, and then whether it was worth it. */
internal const val FRAMES_TO_JUDGE: Int = 5

/** Easy frames in a row that decide a step back up. */
internal const val EASY_FRAMES_TO_STEP_UP: Int = 30

/**
 * A frame is easy below this share of the budget. Full resolution draws 2.2 times the pixels of 67 %:
 * with 0.4, a scene limited by its pixels still fits the budget once back up, and stays there.
 */
private const val EASY_BUDGET_SHARE = 0.4f

/** A step that leaves more than this share of what a frame cost before is not worth its look. */
private const val WORTHWHILE_SHARE = 0.85f

/** A step up that lasts less than this came too early. */
private const val STEP_UP_HOLDS_NANOS = 10_000_000_000L

/** How long the next step up waits after one that came too early: 2 s, 8 s, then never more than 30 s. */
private const val FIRST_STEP_UP_DELAY_NANOS = 2_000_000_000L
private const val LONGEST_STEP_UP_DELAY_NANOS = 30_000_000_000L

/** How long the scene keeps its whole look once every step proved useless. */
private const val USELESS_STEPS_DELAY_NANOS = 60_000_000_000L

/** Far in the past, and far enough from `Long.MIN_VALUE` for a subtraction to hold. */
private const val NEVER = Long.MIN_VALUE / 2

/**
 * Chooses the [QualityStep] from what each frame costs.
 *
 * Every step down is on trial for [FRAMES_TO_JUDGE] frames. One that saves nothing is skipped for the
 * next one, and when that one saves nothing either, the scene goes back to the last step that helped:
 * a scene slowed by its draw calls, or by an app that has fixed the resolution itself, does not lose
 * its look for nothing.
 *
 * Fixed steps rather than Filament's own dynamic resolution, whose target is the display's refresh
 * rate: on a 90 or 120 Hz phone it softens a scene that runs perfectly well at 60.
 *
 * Main thread only.
 */
internal class QualityLadder(
    start: QualityStep = QualityStep.Full,
    private val log: (String) -> Unit = {},
) {

    var step: QualityStep = start
        private set

    /** The last frames drawn at [step], and how many there were in all. */
    private val costs = LongArray(FRAMES_TO_JUDGE)
    private var frames = 0
    private var easyFrames = 0

    /** What a frame cost before the step on trial. 0 when none is. */
    private var costBeforeTrial = 0L
    private var lastWorthwhile = start
    private var noTrialBefore = NEVER

    private var steppedUpAt = NEVER
    private var stepUpDelay = 0L
    private var noStepUpBefore = NEVER

    /** Records a frame drawn at [step] at the time [now]. Returns `true` when [step] changed. */
    fun onFrame(costNanos: Long, budgetNanos: Long, now: Long): Boolean {
        costs[frames % costs.size] = costNanos
        frames++
        easyFrames = if (costNanos < budgetNanos * EASY_BUDGET_SHARE) easyFrames + 1 else 0
        if (frames < costs.size) return false

        // The fastest of the last five: over a limit, all five are.
        val cost = costs.min()
        val isLate = cost > budgetNanos * step.lateAt.toDouble()
        if (costBeforeTrial > 0L) {
            if (cost > costBeforeTrial * WORTHWHILE_SHARE) return dropTrial(cost, isLate, now)
            log("$step brought a frame from ${costBeforeTrial.ms} to ${cost.ms} ms")
            costBeforeTrial = 0L
            lastWorthwhile = step
        }
        return when {
            isLate && now >= noTrialBefore -> {
                stepDown(cost, now)
                true
            }
            easyFrames >= EASY_FRAMES_TO_STEP_UP && step != QualityStep.Full && now >= noStepUpBefore -> {
                steppedUpAt = now
                moveTo(QualityStep.entries[step.ordinal - 1], cost)
                lastWorthwhile = step
                true
            }
            else -> false
        }
    }

    private fun stepDown(cost: Long, now: Long) {
        // Soon after a step up, that one came too early. Later, it is a new slowdown.
        stepUpDelay = if (now - steppedUpAt < STEP_UP_HOLDS_NANOS) {
            (stepUpDelay * 4).coerceIn(FIRST_STEP_UP_DELAY_NANOS, LONGEST_STEP_UP_DELAY_NANOS)
        } else {
            0L
        }
        noStepUpBefore = now + stepUpDelay
        costBeforeTrial = cost
        moveTo(QualityStep.entries[step.ordinal + 1], cost)
    }

    /** The step on trial saved nothing: on to the next one, or back to the last that helped. */
    private fun dropTrial(cost: Long, isLate: Boolean, now: Long): Boolean {
        log("$step saved nothing: ${costBeforeTrial.ms} then ${cost.ms} ms")
        if (isLate) {
            moveTo(QualityStep.entries[step.ordinal + 1], cost)
        } else {
            costBeforeTrial = 0L
            noTrialBefore = now + USELESS_STEPS_DELAY_NANOS
            moveTo(lastWorthwhile, cost)
        }
        return true
    }

    private fun moveTo(next: QualityStep, cost: Long) {
        log("$step to $next, a frame takes ${cost.ms} ms")
        step = next
        frames = 0
        easyFrames = 0
    }

    private val Long.ms get() = this / 1_000_000
}

/**
 * How long a scene stays unchanged before it counts as at rest. Shorter than
 * [SETTLE_DURATION_NANOS], so the frames that end the settle window have the whole look.
 */
internal const val REST_AFTER_NANOS: Long = 300_000_000L

/**
 * Tells a scene in motion from one at rest, or changing now and then.
 *
 * A change counts as motion only when another one came less than [REST_AFTER_NANOS] before it. A
 * clock that redraws once a second therefore always keeps the whole look, instead of a blurred
 * frame then a sharp one at every tick.
 */
internal class SceneMotion {

    private var lastMotionNanos = NEVER
    private var lastChangeNanos = NEVER

    /**
     * @param active a gesture, an animation, a load: something is known to be moving.
     * @param changed something asked for this frame.
     */
    fun isMoving(active: Boolean, changed: Boolean, frameTimeNanos: Long): Boolean {
        if (active || (changed && frameTimeNanos - lastChangeNanos < REST_AFTER_NANOS)) {
            lastMotionNanos = frameTimeNanos
        }
        if (changed) lastChangeNanos = frameTimeNanos
        return frameTimeNanos - lastMotionNanos < REST_AFTER_NANOS
    }
}

/** The step a scene ended on, for the next one to start at. */
internal class QualityMemory {
    var step: QualityStep = QualityStep.Full
}

/** Shared by every scene of the process: the phone is the same. */
private val processMemory = QualityMemory()

/** After a load, or the start of the scene: its first frames still compile shaders and upload textures. */
private const val IGNORED_AFTER_LOAD_NANOS = 500_000_000L

/** After a change of options, whose first frames may compile shaders too. */
private const val IGNORED_AFTER_WRITE_NANOS = 200_000_000L

/**
 * Drives a view for [RenderQuality.Adaptive]: reads what its last frames cost, and lowers or gives
 * back its options through a [QualityLadder].
 *
 * - The cost is Filament's `gpuFrameDuration`. It is GPU time where the driver has a timer Filament
 *   trusts. On Adreno and older Mali it is the time between two fences, which also counts the driver's
 *   thread: draw calls, uploads, shader compilation. So the frames around a model load are not read, and
 *   a step that saves nothing is undone.
 * - An option the app has set itself is never touched ([ViewQuality]).
 * - A scene at rest always has its whole look.
 * - The next scene starts at the step this one ended on: on a weak phone, only the first scene of the
 *   app is slow at first.
 * - No timer means no data, so nothing changes. A CPU rasteriser (emulator without a GPU, CI) is left
 *   alone: its captures must not depend on the machine's load.
 *
 * Main thread only, like every Filament call.
 *
 * @param readFrames `Renderer.getFrameInfoHistory`: fills the array with the last frames whose GPU
 * work is over, newest first, and returns how many.
 */
internal class AdaptiveQuality(
    private val view: View,
    private val readFrames: (Array<Renderer.FrameInfo>) -> Int,
    private val memory: QualityMemory = processMemory,
    private val isCpuRasterizer: () -> Boolean = { cpuRasterizer },
) {

    private var viewQuality = ViewQuality(view)
    private var ladder = QualityLadder()
    private var motion = SceneMotion()
    private var written = NO_SAVINGS

    private val frames = Array(4) { Renderer.FrameInfo() }
    private var lastFrameId = 0
    private var readFrom = NEVER
    private var hasStarted = false
    private var atRest = false
    private var isOnCpu = false

    /** Off, the view gets back every option this class lowered. */
    var isEnabled: Boolean = false
        set(value) {
            if (isOnCpu || field == value) return
            field = value
            if (value) {
                viewQuality = ViewQuality(view)
                ladder = QualityLadder(start = memory.step) { Log.i(TAG, "Adaptive quality: $it") }
                motion = SceneMotion()
                hasStarted = false
                atRest = false
            } else {
                write(NO_SAVINGS)
            }
        }

    /** [LocalAdaptiveSavings]. */
    var held: AdaptiveSavings? = null

    /** `true` when the last frame was drawn with less than the whole look: the scene must not stop on it. */
    val owesFullLook: Boolean get() = written != NO_SAVINGS

    /** Call before each frame, with what [SceneMotion.isMoving] needs. */
    fun beforeFrame(active: Boolean, changed: Boolean, isLoading: Boolean, frameTimeNanos: Long) {
        if (!isEnabled) return
        if (isLoading || !hasStarted) ignoreUntil(frameTimeNanos + IGNORED_AFTER_LOAD_NANOS)
        hasStarted = true
        atRest = !motion.isMoving(active, changed, frameTimeNanos)
        val savings = if (atRest) NO_SAVINGS else held ?: ladder.step.savings
        if (savings != written) {
            write(savings)
            ignoreUntil(frameTimeNanos + IGNORED_AFTER_WRITE_NANOS)
        }
    }

    /**
     * Call after each presented frame. Returns `true` when the next one is drawn differently, so the
     * caller owes the scene that frame.
     */
    fun afterFrame(policy: FrameRatePolicy): Boolean {
        if (!isEnabled || held != null) return false
        // The whole look of a scene at rest says nothing about the current step.
        if (atRest && ladder.step != QualityStep.Full) return false
        // From the oldest to the newest.
        for (i in readFrames(frames) - 1 downTo 0) {
            val frame = frames[i]
            if (frame.frameId <= lastFrameId) continue
            lastFrameId = frame.frameId
            // `beginFrame` is on the clock of the frame times: `System.nanoTime()`.
            if (frame.beginFrame < readFrom || frame.gpuFrameDuration <= 0L) continue
            if (ladder.onFrame(frame.gpuFrameDuration, frameBudgetNanos(policy), frame.beginFrame)) {
                if (isCpuRasterizer()) {
                    Log.i(TAG, "Adaptive quality: off, this device has no GPU")
                    isEnabled = false
                    isOnCpu = true
                    return false
                }
                memory.step = ladder.step
                return true
            }
        }
        return false
    }

    private fun ignoreUntil(nanos: Long) {
        readFrom = maxOf(readFrom, nanos)
    }

    private fun write(savings: AdaptiveSavings) {
        viewQuality.write(savings)
        written = savings
    }

    private companion object {
        const val TAG = "SceneView"

        /** Read once per process, and only on a device that needs a step down. */
        val cpuRasterizer: Boolean by lazy { OpenGL.queryRenderer()?.isCpuRasterizer() ?: true }
    }
}

/** A scene capped below 30 fps is on time as long as it holds its own cap. */
internal fun frameBudgetNanos(policy: FrameRatePolicy): Long =
    policy.maxFps?.let { maxOf(ADAPTIVE_FRAME_BUDGET_NANOS, 1_000_000_000L / it) } ?: ADAPTIVE_FRAME_BUDGET_NANOS

/** SwiftShader, whether alone, behind the emulator's translator or under ANGLE, and Mesa's rasterisers. */
internal fun GlRenderer.isCpuRasterizer(): Boolean =
    listOf("SwiftShader", "llvmpipe", "softpipe").any { name ->
        renderer.contains(name, ignoreCase = true) || version.contains(name, ignoreCase = true)
    }

/**
 * Lowers the options of [view] and gives them back.
 *
 * Only an option still at its `SceneView` default is lowered, so a view tuned by the app keeps its
 * tuning. An option the app writes while it is lowered belongs to the app from then on, with one
 * blind spot: SSAO turned off while it already is off cannot be told apart from what was written here,
 * and comes back. A switch in the app should pass [RenderQuality.Default] with it.
 */
internal class ViewQuality(private val view: View) {

    private val shadows = LoweredOption(
        isDefault = { view.isShadowingEnabled && view.shadowType == CREATION_SHADOW_TYPE },
        lower = { view.shadowType = ShadowType.PCF },
        isLowered = { view.shadowType == ShadowType.PCF },
        restore = { view.shadowType = CREATION_SHADOW_TYPE },
    )
    private val ambientOcclusion = LoweredOption(
        isDefault = { view.ambientOcclusionOptions.isSceneViewDefault() },
        lower = { view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false } },
        isLowered = { !view.ambientOcclusionOptions.enabled },
        restore = { view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = true } },
    )

    private var scale = 1f
    private var isResolutionReleased = false
    private var appMinScale = 0f
    private var appMaxScale = 0f
    private var appHomogeneousScaling = false
    private var appUpscaling = QualityLevel.LOW

    fun write(savings: AdaptiveSavings) {
        shadows.set(lowered = savings.hardShadows)
        ambientOcclusion.set(lowered = savings.noAmbientOcclusion)
        writeResolution(savings.resolutionScale)
    }

    private fun writeResolution(newScale: Float) {
        if (isResolutionReleased || newScale == scale) return
        val options = view.dynamicResolutionOptions
        if (scale < 1f) {
            if (!options.enabled || options.minScale != scale || options.maxScale != scale) {
                isResolutionReleased = true
                scale = 1f
                return
            }
        } else {
            // Dynamic resolution is off by default: on, it is the app's own.
            if (options.enabled) return
            appMinScale = options.minScale
            appMaxScale = options.maxScale
            appHomogeneousScaling = options.homogeneousScaling
            appUpscaling = options.quality
        }
        val lowered = newScale < 1f
        // Equal bounds make Filament's scaler a fixed scale; MEDIUM is its sharp SGSR upscaling.
        view.dynamicResolutionOptions = options.apply {
            enabled = lowered
            minScale = if (lowered) newScale else appMinScale
            maxScale = if (lowered) newScale else appMaxScale
            homogeneousScaling = lowered || appHomogeneousScaling
            quality = if (lowered) QualityLevel.MEDIUM else appUpscaling
        }
        scale = newScale
    }
}

/** One on/off option of [ViewQuality]. */
private class LoweredOption(
    private val isDefault: () -> Boolean,
    private val lower: () -> Unit,
    private val isLowered: () -> Boolean,
    private val restore: () -> Unit,
) {
    private var lowered = false
    private var released = false

    fun set(lowered: Boolean) {
        if (released || lowered == this.lowered) return
        when {
            lowered && !isDefault() -> return
            lowered -> lower()
            isLowered() -> restore()
            else -> released = true
        }
        this.lowered = lowered
    }
}

/** On, with the quality [applyCreationRenderDefaults] gave it and nothing else changed. */
internal fun AmbientOcclusionOptions.isSceneViewDefault(): Boolean {
    val default = AmbientOcclusionOptions()
    return enabled &&
        quality == CREATION_SSAO_QUALITY &&
        upsampling == CREATION_SSAO_QUALITY &&
        aoType == default.aoType &&
        lowPassFilter == default.lowPassFilter &&
        radius == default.radius &&
        power == default.power &&
        bias == default.bias &&
        resolution == default.resolution &&
        intensity == default.intensity &&
        bilateralThreshold == default.bilateralThreshold &&
        minHorizonAngleRad == default.minHorizonAngleRad &&
        bentNormals == default.bentNormals &&
        ssctEnabled == default.ssctEnabled
}
