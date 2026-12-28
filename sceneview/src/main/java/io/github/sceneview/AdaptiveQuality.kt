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
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.View.AmbientOcclusionOptions
import com.google.android.filament.View.AntiAliasing
import com.google.android.filament.View.DynamicResolutionOptions
import com.google.android.filament.View.MultiSampleAntiAliasingOptions
import com.google.android.filament.View.QualityLevel
import com.google.android.filament.View.ShadowType
import io.github.sceneview.utils.GlRenderer
import io.github.sceneview.utils.OpenGL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Settings to compare under the finger with [LocalAdaptiveSavings]. Scale is per dimension.
 * [hardShadows] replaces DPCF with PCF. [noAntiAliasing] turns off FXAA or the stage's MSAA.
 * Leave a field at its default to keep that part of the picture.
 */
@ExperimentalSceneViewApi
data class AdaptiveSavings(
    val resolutionScale: Float = 1f,
    val hardShadows: Boolean = false,
    val noAmbientOcclusion: Boolean = false,
    val noAntiAliasing: Boolean = false,
) {
    init {
        require(resolutionScale in 0.25f..1f) { "resolutionScale must be between 0.25 and 1" }
    }
}

/** Holds [RenderQuality.Adaptive] at the given settings during every touch. Null enables learning. */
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
    stagedSeeThrough: Boolean,
    policy: FrameRatePolicy,
    gate: FrameRateGate,
    probe: suspend () -> Boolean = { withContext(Dispatchers.Default) { hardwareRendering } },
): AdaptiveQuality? {
    if (quality != RenderQuality.Adaptive || view in filmicViews) return null
    val supported = produceState(false) {
        value = probe()
        logQuality("Hardware probe: $value")
    }
    if (!supported.value) return null
    val held = LocalAdaptiveSavings.current
    val adaptive = remember(scene, view, stagedSeeThrough, gate, policy.maxFps, held) {
        AdaptiveQuality(policy.maxFps, ViewQuality(view)::write, held)
    }
    // Continuous bypasses the gate. Switching back must still present a sharp frame.
    LaunchedEffect(adaptive, policy) { gate.requestRender() }
    DisposableEffect(adaptive) {
        onDispose { adaptive.restore() }
    }
    return adaptive
}

// In order of increasing savings. Keep lighting and edges steady until a phone comparison
// justifies changing them. The same settings can be tried individually with LocalAdaptiveSavings.
private val dragSteps = listOf(
    AdaptiveSavings(),
    AdaptiveSavings(resolutionScale = 0.67f),
    AdaptiveSavings(resolutionScale = 0.50f),
)

/** One per 3D scene, on the render thread. No timers, extra frames or GPU history reads. */
internal class AdaptiveQuality(
    maxFps: Int?,
    private val write: (AdaptiveSavings) -> Unit,
    private val held: AdaptiveSavings? = null,
) {
    private val target = 1_000_000_000L / minOf(maxFps ?: 30, 30)
    private val costs = LongArray(4) { Long.MAX_VALUE }
    private var samples = 0
    private var step = 0
    private var best = 0
    private var baseline = 0L
    private var exhausted = false
    private var touching = false
    private var lastTouchFrame = 0L
    private var written = dragSteps.first()
    private var release = written

    /** Called after the frame cap and gate, before Filament can accept or refuse this frame. */
    fun beforeFrame(down: Boolean, loading: Boolean, ready: Boolean, vsync: Long) {
        if (loading || !ready) {
            // Uploads and the first frames after attachment say nothing about dragging the model.
            lastTouchFrame = 0L
            touching = false
            if (loading && (samples > 0 || step > 0 || exhausted)) {
                best = 0
                exhausted = false
                select(0)
            }
            return restore()
        }
        if (down && !touching) {
            if (held == null) choose(vsync)
            val drag = held ?: dragSteps[step]
            release = if (drag.resolutionScale == 1f) dragSteps.first()
                else AdaptiveSavings((drag.resolutionScale + 1f) / 2f)
        }
        touching = down
        // ACTION_UP / CANCEL arms the gate for at least two *presentations*. Take one
        // intermediate step on the way back. A refused frame never spends that step.
        apply(when {
            down -> held ?: dragSteps[step]
            lastTouchFrame != 0L -> release
            else -> dragSteps.first()
        })
    }

    /** The next accepted frame closes the previous one's interval, even on release. This
     * counts a one-frame swipe, never the gap between swipes or work done while settling. */
    fun presented(now: Long) {
        if (lastTouchFrame != 0L && held == null) {
            val duration = now - lastTouchFrame
            if (duration in 1..SETTLE_DURATION_NANOS) costs[samples++ % costs.size] = duration
        }
        lastTouchFrame = if (touching) now else 0L
    }

    private fun choose(vsync: Long) {
        if (samples < 2) return
        val cost = costs.min() // One missed frame cannot make the next drag blurry.
        // Leave room for a cap rounded to whole vsyncs, as in shouldPresentAtCap.
        val late = cost > target + maxOf(target / 5, vsync * 3 / 4)
        if (baseline != 0L && cost <= baseline * 0.85) {
            best = step
            baseline = 0L
        }
        if (late && !exhausted && step < dragSteps.lastIndex) {
            if (baseline == 0L) baseline = cost
            select(step + 1)
        } else if (baseline != 0L) {
            // Fewer pixels can cost just as much on a geometry-bound model. Stop trying.
            exhausted = true
            select(best)
        } else if (step > 0 && samples >= 12 && costs.max() < target * 0.6) {
            best = step - 1
            select(best)
        }
    }

    private fun select(next: Int) {
        if (next == best) baseline = 0L
        step = next
        samples = 0
        costs.fill(Long.MAX_VALUE)
    }

    private fun apply(next: AdaptiveSavings) {
        if (next == written) return
        write(next)
        written = next
    }

    fun restore() = apply(dragSteps.first())
}

/** Only restore options we still own. Filament's Java getters return the live option objects. */
internal class ViewQuality(private val view: View) {
    private var shadows = false
    private var occlusion: AmbientOcclusionOptions? = null
    private var appControlsOcclusion = false
    private var fxaa = false
    private var msaa: MultiSampleAntiAliasingOptions? = null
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
        if (savings.noAntiAliasing) {
            if (view.antiAliasing == AntiAliasing.FXAA) {
                fxaa = true
                view.antiAliasing = AntiAliasing.NONE
            }
            view.multiSampleAntiAliasingOptions.takeIf { it.enabled }?.let {
                msaa = it
                view.multiSampleAntiAliasingOptions = it.apply { enabled = false }
            }
        } else {
            if (fxaa && view.antiAliasing == AntiAliasing.NONE) view.antiAliasing = AntiAliasing.FXAA
            fxaa = false
            msaa?.let {
                if (view.multiSampleAntiAliasingOptions === it && !it.enabled) {
                    view.multiSampleAntiAliasingOptions = it.apply { enabled = true }
                }
            }
            msaa = null
        }
        if (scale != savings.resolutionScale) resolution(savings.resolutionScale)
        if (BuildConfig.DEBUG) {
            logQuality("Requested $savings. Applied scale=$scale, PCF=$shadows, SSAO off=${occlusion != null}, AA off=${fxaa || msaa != null}")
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
