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

internal fun logQuality(message: String) {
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
    private val costs = LongArray(3) { Long.MAX_VALUE }
    private var samples = 0
    private var step = 0
    private var best = 0
    private var bestCost = 0L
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
            if (loading && (samples > 0 || step > 0 || exhausted)) reset()
            return restore()
        }
        if (down && !touching) {
            // The previous release might never have reached the surface.
            lastTouchFrame = 0L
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
        // Two slow intervals suffice. The first pair can be queued back to back even on
        // a slow phone, and a single compilation stall can happen on a fast one.
        val cost = if (samples == 2) costs.min() else costs.sortedArray()[1]
        // Leave room for a cap rounded to whole vsyncs, as in shouldPresentAtCap.
        val late = cost > target + maxOf(target / 5, vsync * 3 / 4)
        if (step != best) {
            if (cost <= bestCost * 0.85) {
                best = step
                bestCost = cost
            } else if (!late || step == dragSteps.lastIndex) {
                // Fewer pixels can cost just as much on a geometry-bound model. Stop trying.
                exhausted = true
                select(best)
                return
            }
        }
        if (late && !exhausted && step < dragSteps.lastIndex) {
            if (step == best) bestCost = cost
            select(step + 1)
        } else if (step > 0 && costs.max() < minOf(target, bestCost) * 0.6) {
            // The same setting got much faster. A successful reduction alone cannot trigger this.
            reset()
        }
    }

    private fun reset() {
        best = 0
        exhausted = false
        select(0)
    }

    private fun select(next: Int) {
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
