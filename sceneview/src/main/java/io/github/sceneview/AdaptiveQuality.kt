@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.View.AmbientOcclusionOptions
import com.google.android.filament.View.DynamicResolutionOptions
import com.google.android.filament.View.QualityLevel
import com.google.android.filament.View.ShadowType
import io.github.sceneview.utils.GlRenderer
import io.github.sceneview.utils.OpenGL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fixed settings for comparing resolution, PCF shadows and SSAO individually or together. */
@ExperimentalSceneViewApi
data class AdaptiveSavings(
    val resolutionScale: Float = 1f,
    val hardShadows: Boolean = false,
    val noAmbientOcclusion: Boolean = false,
)

/** Overrides [RenderQuality.Adaptive] during motion for comparisons. Leave null to measure. */
@ExperimentalSceneViewApi
val LocalAdaptiveSavings: ProvidableCompositionLocal<AdaptiveSavings?> = staticCompositionLocalOf { null }

internal fun GlRenderer.isCpuRasterizer(): Boolean =
    listOf("SwiftShader", "llvmpipe", "softpipe").any {
        renderer.contains(it, ignoreCase = true) || version.contains(it, ignoreCase = true)
    }

// This probe creates an EGL context. Run it once off the render thread, only for Adaptive.
private val hardwareRendering by lazy {
    runCatching { OpenGL.queryRenderer() }.getOrNull()?.isCpuRasterizer() == false
}

private fun logQuality(message: String) {
    if (BuildConfig.DEBUG) Log.d("SceneView", "Adaptive quality: $message")
}

@Composable
internal fun rememberAdaptiveQuality(
    quality: RenderQuality,
    scene: Scene,
    view: View,
    renderer: Renderer,
    policy: FrameRatePolicy,
    gate: FrameRateGate,
    probe: suspend () -> Boolean = { withContext(Dispatchers.Default) { hardwareRendering } },
): AdaptiveQuality? {
    if (quality != RenderQuality.Adaptive) return null
    val supported = produceState(false) {
        value = probe()
        logQuality("Hardware probe: $value")
    }
    if (!supported.value) return null
    val held = LocalAdaptiveSavings.current
    val adaptive = remember(scene, view, renderer, policy.maxFps, held) {
        AdaptiveQuality(policy.maxFps, renderer::getFrameInfoHistory, ViewQuality(view)::write, held, ::logQuality)
    }
    // Continuous bypasses the gate. Switching back to OnDemand must still present a sharp frame.
    LaunchedEffect(adaptive, policy) { gate.requestRender() }
    DisposableEffect(adaptive) {
        // The caller may reuse this view with another preset or destroy it with the scene.
        onDispose { runCatching { adaptive.restore() } }
    }
    return adaptive
}

private const val MS = 1_000_000L
private const val REST = 300 * MS // Shorter than the on-demand gate's settle window.
private const val NEVER = Long.MIN_VALUE / 2

private enum class Step(val savings: AdaptiveSavings) {
    Full(AdaptiveSavings()),
    Reduced(AdaptiveSavings(0.67f)),
    Minimum(AdaptiveSavings(0.5f, hardShadows = true, noAmbientOcclusion = true)),
}

/**
 * Main thread. The clock comes from the render loop and Filament's completed frames. Each scene
 * learns its own moving quality, retained across gestures. An idle frame always uses full quality.
 */
internal class AdaptiveQuality(
    maxFps: Int?,
    private val readFrames: (Array<Renderer.FrameInfo>) -> Int,
    private val write: (AdaptiveSavings) -> Unit,
    private val held: AdaptiveSavings? = null,
    private val log: (String) -> Unit = {},
) {
    // At most 30 fps, even on a 120 Hz display. Round up to tolerate nanosecond rounding at 30.
    private val fps = minOf(maxFps ?: 30, 30)
    private val budget = (1_000_000_000L + fps - 1) / fps
    private val frames = Array(4) { Renderer.FrameInfo() }
    private var readFrom = NEVER
    private var readUntil = NEVER
    private var lastChange = NEVER
    private var lastMotion = NEVER
    private var measure = false
    private var interacting = false
    private var written = Step.Full.savings

    private var step = Step.Full
    private var confirmed = step
    private var baseline = 0L
    private var failed = false
    private var upgradedAt = NEVER
    private var upgradeDelay = 0L
    private var upgradeAt = NEVER
    private val costs = LongArray(6)
    private var samples = 0
    private var easyFrames = 0
    private var emptyReads = 0 // Negative after the first usable duration.

    init {
        if (held != null) log("Forced $held")
    }

    /** Called after the frame cap and the gate. A single occasional invalidation isn't motion. */
    fun beforeFrame(now: Long, animating: Boolean, requested: Boolean, loading: Boolean, interacting: Boolean) {
        val moving = animating || interacting || (requested && now - lastChange < REST)
        // ACTION_UP invalidates once more. It must not extend a run of drag events.
        if (interacting || animating) lastChange = NEVER else if (requested) lastChange = now
        if (loading || readFrom == NEVER) {
            confirmed = Step.Full
            failed = false
            baseline = 0L
            upgradedAt = NEVER
            changeTo(confirmed, now, warmup = 500 * MS)
        }
        if (moving) {
            lastMotion = now
            if (readUntil != Long.MAX_VALUE) readFrom = maxOf(readFrom, now)
            readUntil = Long.MAX_VALUE
            // Choose before the first frame of a drag, then hold it until the finger lifts.
            if (!interacting || !this.interacting) adjust(now, interacting)
        } else if (readUntil == Long.MAX_VALUE) readUntil = now
        this.interacting = interacting
        val next = if (moving) held ?: step.savings else Step.Full.savings
        if (next != written && (moving || now - lastMotion >= REST)) {
            write(next)
            written = next
        }
        // Drain late completions during settling. Only frames begun in motion count.
        measure = held == null && now >= readFrom && now - lastMotion <= SETTLE_DURATION_NANOS
    }

    fun restore() {
        if (written != Step.Full.savings) write(Step.Full.savings)
    }

    /** Filament returns overlapping batches, newest first. Only consume each timing once. */
    fun afterFrame() {
        if (!measure) return
        for (i in readFrames(frames) - 1 downTo 0) {
            val frame = frames[i]
            if (frame.beginFrame !in readFrom until readUntil || frame.gpuFrameDuration <= 0L) continue
            if (BuildConfig.DEBUG && emptyReads >= 0) {
                log("First GPU duration: ${frame.gpuFrameDuration / MS} ms")
                emptyReads = -1
            }
            readFrom = frame.beginFrame + 1
            costs[samples++ % costs.size] = frame.gpuFrameDuration
            easyFrames = if (frame.gpuFrameDuration < budget * 0.4) easyFrames + 1 else 0
        }
        if (BuildConfig.DEBUG && emptyReads in 0 until costs.size) {
            emptyReads++
            if (emptyReads == costs.size) log("No usable GPU duration after $emptyReads reads")
        }
    }

    private fun changeTo(next: Step, now: Long, warmup: Long = 200 * MS) {
        if (step != next) log("$step to $next")
        step = next
        readFrom = now + warmup
        costs.fill(Long.MAX_VALUE)
        samples = 0
        easyFrames = 0
    }

    private fun adjust(now: Long, startingDrag: Boolean) {
        if (samples < 2) return
        val cost = costs.min() // Even the fastest frame must miss the target.
        // Two slow frames can consume the whole window's budget in a short drag.
        if (samples < costs.size && (!startingDrag || cost < budget * costs.size / samples)) return
        val late = when (step) {
            Step.Full -> cost > budget
            Step.Reduced -> cost > budget * 6 / 5 // Accept 25 fps before changing shading.
            Step.Minimum -> false
        }
        // Fence timing can include driver or upload work. Keep only a measurable win.
        if (baseline > 0) {
            log("$step: ${baseline / MS} to ${cost / MS} ms")
            if (cost <= baseline * 0.85) {
                confirmed = step
                baseline = 0
            } else if (late) {
                return changeTo(Step.Minimum, now)
            } else {
                baseline = 0
                failed = true
                return changeTo(confirmed, now)
            }
        }
        if (late && !failed) {
            // A premature upgrade backs off for 2, 8, then 30 seconds. Forget it after 10 good seconds.
            upgradeDelay = if (now - upgradedAt < 10_000 * MS) {
                (upgradeDelay * 4).coerceIn(2_000 * MS, 30_000 * MS)
            } else 0L
            upgradeAt = now + upgradeDelay
            baseline = cost
            return changeTo(if (step == Step.Full) Step.Reduced else Step.Minimum, now)
        }
        if (easyFrames >= 30 && now >= upgradeAt) {
            failed = false
            if (step == Step.Full) return
            upgradedAt = now
            confirmed = if (step == Step.Minimum) Step.Reduced else Step.Full
            changeTo(confirmed, now)
        }
    }
}

/** Only restore options we still own. Filament's Java getters return the live option objects. */
internal class ViewQuality(private val view: View) {
    private var shadows = false
    private var occlusion: AmbientOcclusionOptions? = null
    private var appControlsOcclusion = false
    private var original: DynamicResolutionOptions? = null
    private var scaled: DynamicResolutionOptions? = null
    private var scale = 1f

    fun write(savings: AdaptiveSavings) {
        if (shadows && !savings.hardShadows) {
            if (view.shadowType == ShadowType.PCF) view.shadowType = CREATION_SHADOW_TYPE
            shadows = false
        } else if (!shadows && savings.hardShadows && view.isShadowingEnabled &&
            view.shadowType == CREATION_SHADOW_TYPE
        ) {
            view.shadowType = ShadowType.PCF
            shadows = true
        }
        if (savings.noAmbientOcclusion && !appControlsOcclusion) {
            val options = view.ambientOcclusionOptions
            if (options.isSceneViewDefault()) {
                occlusion = options
                view.ambientOcclusionOptions = options.apply { enabled = false }
            }
        } else {
            occlusion?.let {
                if (view.ambientOcclusionOptions === it && !it.enabled) {
                    view.ambientOcclusionOptions = it.apply { enabled = true }
                } else appControlsOcclusion = true
            }
            occlusion = null
        }
        if (scale != savings.resolutionScale) resolution(savings.resolutionScale)
        if (BuildConfig.DEBUG) {
            logQuality("Requested $savings. Applied scale=$scale, PCF=$shadows, SSAO off=${occlusion != null}")
        }
    }

    private fun resolution(next: Float) {
        val current = view.dynamicResolutionOptions
        if (scaled == null) {
            if (current.enabled || current.homogeneousScaling || current.quality != defaultScale.quality ||
                current.minScale != defaultScale.minScale || current.maxScale != defaultScale.maxScale ||
                current.sharpness != defaultScale.sharpness
            ) return
            original = current
            scaled = DynamicResolutionOptions().apply {
                enabled = true
                homogeneousScaling = true
                quality = QualityLevel.MEDIUM
            }
        } else if (current !== scaled) {
            scale = 1f
            return // The app replaced the whole scaler.
        } else if (next == 1f || !current.enabled || !current.homogeneousScaling ||
            current.minScale != scale || current.maxScale != scale || current.quality != QualityLevel.MEDIUM
        ) {
            // Merge in-place edits into the original. The two flags started false, so disabling
            // either on the live object also agrees with the original.
            view.dynamicResolutionOptions = checkNotNull(original).apply {
                if (current.minScale != scale) minScale = current.minScale
                if (current.maxScale != scale) maxScale = current.maxScale
                if (current.quality != QualityLevel.MEDIUM) quality = current.quality
                if (current.sharpness != defaultScale.sharpness) sharpness = current.sharpness
            }
            scaled = null
            scale = 1f
            return
        }
        // Pin both bounds so Filament's refresh-rate target cannot lower the scale again.
        view.dynamicResolutionOptions = checkNotNull(scaled).apply {
            minScale = next
            maxScale = next
        }
        scale = next
    }
}

private val defaultScale = DynamicResolutionOptions()
private val defaults = AmbientOcclusionOptions()

internal fun AmbientOcclusionOptions.isSceneViewDefault() =
    enabled && quality == CREATION_SSAO_QUALITY && upsampling == CREATION_SSAO_QUALITY &&
        aoType == defaults.aoType && lowPassFilter == defaults.lowPassFilter &&
        radius == defaults.radius && power == defaults.power && bias == defaults.bias &&
        resolution == defaults.resolution && intensity == defaults.intensity &&
        bilateralThreshold == defaults.bilateralThreshold && minHorizonAngleRad == defaults.minHorizonAngleRad &&
        !bentNormals && !ssctEnabled
