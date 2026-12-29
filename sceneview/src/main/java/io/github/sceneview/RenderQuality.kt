@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.View.AntiAliasing
import com.google.android.filament.View.QualityLevel
import com.google.android.filament.View.ShadowType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Rendering quality preset for a [SceneView].
 *
 * Pass to `SceneView(renderQuality = ...)` to apply a coherent set of Filament defaults in one
 * line, instead of tuning [View.bloomOptions], [View.ambientOcclusionOptions], shadows, MSAA,
 * dynamic resolution, etc. individually.
 *
 * Choose the preset based on what the user is doing in the scene:
 * - [Default] gives a model soft shadows, tuned SSAO, subtle bloom and PBR Neutral tone mapping.
 * - [Adaptive] (experimental) starts with [Default] and can lower resolution during a gesture.
 * - [Cinematic] for hero shots and marketing captures on flagship GPUs: 4× MSAA, high-quality
 *   SSAO, contact-hardening shadows, a HIGH HDR buffer.
 * - [Performance] for low-end Android devices, many-model scenes or battery-sensitive flows —
 *   disables shadows, AO and bloom, enables dynamic resolution.
 *
 * In AR usage, every preset keeps SSAO and bloom **off** so they never darken or tint the live
 * camera background (#657), and the Filmic tone mapper is never touched (#1434). Everything else
 * in the preset applies. `ARSceneView` supplies the AR context explicitly,
 * including when its [View] was created by the caller.
 *
 * The preset can be combined with finer-grained tweaks: explicit calls to
 * `view.colorGrading = ...` or `view.bloomOptions = bloomOptions.apply { strength = 0.2f }`
 * after the preset is applied will override the preset's settings.
 */
enum class RenderQuality {

    /**
     * Maximum visual fidelity — hero shots and single-model showcases on flagship devices.
     *
     * - Shadows: on, contact-hardening soft shadows (`ShadowType.PCSS`)
     * - SSAO: on, HIGH quality, HIGH (bilateral) upsampling
     * - Bloom: on, strength 0.15
     * - Anti-aliasing: MSAA 4× + FXAA
     * - HDR color buffer: HIGH
     * - Dynamic resolution: off
     * - Tone mapping: unchanged — PBR Neutral from [createView], Filmic from `createARView`
     *   (any other tone mapper via [View.colorGrading])
     */
    Cinematic,

    /**
     * The out-of-the-box `SceneView` look: a premium product shot at mid-range cost.
     *
     * - Shadows: on, soft (`ShadowType.DPCF`) from a high key light
     *   ([DEFAULT_MAIN_LIGHT_DIRECTION])
     * - SSAO: on, MEDIUM quality, MEDIUM (bilateral) upsampling
     * - Bloom: on, strength 0.10
     * - Anti-aliasing: FXAA (no MSAA: it would multisample the HDR target)
     * - HDR color buffer: MEDIUM
     * - Dynamic resolution: off
     * - Tone mapping: PBR Neutral (Filmic in AR)
     *
     * Matches the settings applied by [createView] when no preset is specified. In AR, the same
     * minus SSAO and bloom — what `createARView` applies.
     *
     * The shadow filter and the SSAO quality/upsampling are **creation defaults**, not preset
     * values: [createView] and `createARView` set them once, and this preset leaves them as they
     * are, so a `view.setShadowType(...)` or an `ambientOcclusionOptions` quality made before or
     * after it survives. A view moved from [Cinematic] or [Performance] back to [Default]
     * keeps their values. [Adaptive] clears those preset overrides.
     */
    Default,

    /**
     * Minimal post-processing for low-end devices or GPU-constrained scenes.
     *
     * - Shadows: off (`view.isShadowingEnabled = false`)
     * - SSAO: off
     * - Bloom: off
     * - Anti-aliasing: FXAA (cheaper than MSAA)
     * - HDR color buffer: LOW
     * - Dynamic resolution: on (auto-scales rendering resolution to keep frame rate)
     * - Tone mapping: unchanged
     */
    Performance,

    /**
     * Starts at [Default]. Each Android [SceneView] times frames during touches. If frames
     * repeatedly miss the target (30 fps or a lower [FrameRatePolicy.maxFps]), the next gesture
     * can start at a lower resolution. Release restores full resolution over two presented
     * frames, even if an animation keeps the scene awake. A visible scan that adjusts its own
     * detail keeps the entire scene at full resolution, including during comparisons.
     * A trial that saves too little time gives way to the last useful setting.
     *
     * On a reused view, restores creation defaults for settings left by [Performance] or
     * [Cinematic]. Adaptation respects custom shadow filters, SSAO settings and scaling applied
     * after the preset. An edit identical to the current setting cannot be detected.
     * Software rendering, `ARSceneView` and direct [applyRenderQuality] calls skip adaptation.
     */
    @ExperimentalSceneViewApi
    Adaptive,
}

/** Default for the current Android [SceneView] overload. AR and deprecated overloads ignore it. */
@ExperimentalSceneViewApi
val LocalRenderQuality: ProvidableCompositionLocal<RenderQuality> = staticCompositionLocalOf { RenderQuality.Default }

@Composable
internal fun rememberAdaptiveQuality(
    quality: RenderQuality,
    scene: Scene,
    view: View,
    stagedSeeThrough: Boolean,
    policy: FrameRatePolicy,
    gate: FrameRateGate,
    probe: (() -> Boolean)? = null,
): AdaptiveQuality? {
    if (quality != RenderQuality.Adaptive || view in filmicViews) return null
    val supported = produceState(false) {
        value = probe?.invoke() ?: withContext(Dispatchers.Default) { hardwareRendering }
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

/**
 * Applies a [RenderQuality] preset to this Filament [View].
 *
 * This mutates the view in place. Call once after creating the view, or whenever the preset
 * changes. Safe to call repeatedly — Filament settings are idempotent.
 *
 * Individual settings can still be overridden after the call (e.g. set a custom
 * [View.colorGrading] or tweak [View.bloomOptions.strength] to a non-preset value).
 *
 * This one-argument API retains its creation-based AR inference for compatibility: a [View]
 * created by `createARView` gets the AR-safe preset. `ARSceneView` passes
 * its AR usage explicitly, so caller-managed views are AR-safe too.
 *
 * **Important — re-application semantics**: [io.github.sceneview.SceneView] wires this
 * call into a `LaunchedEffect(view, renderQuality)` (#1078) so the preset is reapplied
 * ONLY when `renderQuality` changes. Tweaks made AFTER the preset are preserved across
 * recompositions — but a renderQuality change (e.g. `Default → Cinematic` toggle) WILL
 * clobber them, since the new preset writes its fields. [RenderQuality.Default] never writes
 * the shadow filter nor the SSAO quality/upsampling (creation defaults, set by [createView]).
 * To keep custom tweaks across preset changes, re-apply them in a
 * `LaunchedEffect(view, renderQuality)` that runs after this one.
 */
fun View.applyRenderQuality(quality: RenderQuality) {
    applyRenderQuality(quality, isArView = this in filmicViews)
}

/**
 * Library-group bridge that applies [quality] with the rendering usage supplied explicitly.
 *
 * AR callers must pass `true` even for a caller-managed [View], because SSAO and bloom would
 * otherwise darken or tint the live camera feed (#657).
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
fun View.applyRenderQuality(quality: RenderQuality, isArView: Boolean) {
    applyPreset(quality, isArView, stagedSeeThrough = false)
}

private fun View.applyPreset(quality: RenderQuality, isArView: Boolean, stagedSeeThrough: Boolean) {
    val spec = quality.spec(isArView)
    if (!isArView && quality == RenderQuality.Adaptive) {
        // Check the shadow filter and both SSAO settings together on entry to Adaptive.
        // Fixed presets need no bookkeeping on behalf of this one.
        val ao = ambientOcclusionOptions
        val preset = when (shadowType) {
            ShadowType.PCF -> PERFORMANCE_SPEC
            ShadowType.PCSS -> CINEMATIC_SPEC
            else -> null
        }
        if (preset != null && ao.quality == preset.ssaoQuality && ao.upsampling == preset.ssaoUpsampling) {
            shadowType = CREATION_SHADOW_TYPE
            ao.quality = CREATION_SSAO_QUALITY
            ao.upsampling = CREATION_SSAO_QUALITY
        }
        // Performance leaves this pair behind even across a switch to Default or Cinematic.
        dynamicResolutionOptions.apply {
            if (homogeneousScaling && this.quality == QualityLevel.MEDIUM) {
                homogeneousScaling = false
                this.quality = QualityLevel.LOW
            }
        }
    }
    applyRenderQualitySpec(if (stagedSeeThrough) spec.seeThrough(quality) else spec)
}

/**
 * Everything a [RenderQuality] preset writes to a [View], as plain values so the presets can be
 * compared and pinned without a Filament engine (`RenderQualitySpecTest`).
 */
internal data class RenderQualitySpec(
    val hdrColorBuffer: QualityLevel,
    val dynamicResolution: Boolean,
    val msaaSampleCount: Int,
    val ssao: Boolean,
    /** `null`: left as the view has it ([createView] sets [CREATION_SSAO_QUALITY]). */
    val ssaoQuality: QualityLevel?,
    /** `null`: left as the view has it ([createView] sets [CREATION_SSAO_QUALITY]). */
    val ssaoUpsampling: QualityLevel?,
    val bloom: Boolean,
    val bloomStrength: Float,
    val shadows: Boolean,
    /** `null`: left as the view has it ([createView] sets [CREATION_SHADOW_TYPE]). */
    val shadowType: ShadowType?,
    val fxaa: Boolean = true,
)

/** Samples that draw the silhouettes of a see-through staged scene, see [seeThrough]. */
internal const val SEE_THROUGH_MSAA_SAMPLES = 4

/**
 * This preset for a scene the stage made see-through ([io.github.sceneview.SceneStage]).
 *
 * FXAA finds edges by their contrast, and around the content of a see-through view there is
 * transparent black, not the screen the app shows behind it: a dark object has no edge to smooth
 * and keeps its stairs, a light one is blended with black. Multisampling resolves the coverage of
 * each edge pixel instead, which is right over any screen. It costs the resolve of a multisampled
 * target on every rendered frame, so [RenderQuality.Performance] keeps what it asked for.
 */
internal fun RenderQualitySpec.seeThrough(quality: RenderQuality): RenderQualitySpec =
    if (quality == RenderQuality.Performance) {
        this
    } else {
        copy(msaaSampleCount = maxOf(msaaSampleCount, SEE_THROUGH_MSAA_SAMPLES), fxaa = false)
    }

/**
 * [applyRenderQuality] for `SceneView`: [stagedSeeThrough] is whether its stage made the scene
 * see-through. Same contract: written when the preset or the stage changes, and a tweak made
 * after it stays.
 */
internal fun View.applyStagedRenderQuality(quality: RenderQuality, stagedSeeThrough: Boolean) {
    applyPreset(quality, isArView = this in filmicViews, stagedSeeThrough = stagedSeeThrough)
}

/**
 * Set the soft shadow filter at creation so [RenderQuality.Default] preserves caller overrides.
 */
internal val CREATION_SHADOW_TYPE = ShadowType.DPCF

/**
 * SSAO quality and upsampling a view gets at creation: MEDIUM samples with bilateral upsampling.
 * Filament's LOW default leaves a blotchy half-resolution halo along silhouettes; HIGH doubles
 * the sample count again. Set at creation for the same reason as [CREATION_SHADOW_TYPE].
 */
internal val CREATION_SSAO_QUALITY = QualityLevel.MEDIUM

/**
 * Writes the creation defaults that [RenderQuality.Default] deliberately leaves alone (see
 * [CREATION_SHADOW_TYPE], [CREATION_SSAO_QUALITY]). Only the quality settings: whether SSAO is
 * on stays with the preset (off in AR, #657). Main thread, like every Filament call.
 */
internal fun View.applyCreationRenderDefaults() {
    ambientOcclusionOptions = ambientOcclusionOptions.apply {
        quality = CREATION_SSAO_QUALITY
        upsampling = CREATION_SSAO_QUALITY
    }
    setShadowType(CREATION_SHADOW_TYPE)
}

/**
 * The values [quality] writes. [isArView] is `true` when the view is used for AR, regardless of
 * where it was created: SSAO and bloom then stay off whatever the preset, because both would
 * darken and tint the live camera background drawn under the virtual content (#657). Everything
 * else is free in AR.
 */
internal fun RenderQuality.spec(isArView: Boolean = false): RenderQualitySpec {
    val base = when (this) {
        RenderQuality.Cinematic -> CINEMATIC_SPEC
        RenderQuality.Default, RenderQuality.Adaptive -> DEFAULT_SPEC
        RenderQuality.Performance -> PERFORMANCE_SPEC
    }
    return if (isArView) base.copy(ssao = false, bloom = false) else base
}

private val CINEMATIC_SPEC = RenderQualitySpec(
    hdrColorBuffer = QualityLevel.HIGH,
    dynamicResolution = false,
    msaaSampleCount = 4,
    ssao = true,
    ssaoQuality = QualityLevel.HIGH,
    ssaoUpsampling = QualityLevel.HIGH,
    bloom = true,
    bloomStrength = 0.15f,
    shadows = true,
    // Contact-hardening soft shadows: sharp where the object touches, wide further away.
    // The most expensive filter Filament has — flagship budget only.
    shadowType = ShadowType.PCSS,
)

private val DEFAULT_SPEC = RenderQualitySpec(
    hdrColorBuffer = QualityLevel.MEDIUM,
    dynamicResolution = false,
    // No MSAA: with post-processing on, Filament renders into a multisampled HDR target
    // that has to be resolved every frame; FXAA alone keeps the frame cheap on Adreno 6xx.
    msaaSampleCount = 1,
    ssao = true,
    // Quality, upsampling and shadow filter are creation defaults (MEDIUM / MEDIUM / DPCF, see
    // applyCreationRenderDefaults): the default preset never overwrites the caller's choice.
    ssaoQuality = null,
    ssaoUpsampling = null,
    bloom = true,
    bloomStrength = 0.1f,
    shadows = true,
    shadowType = null,
)

private val PERFORMANCE_SPEC = RenderQualitySpec(
    hdrColorBuffer = QualityLevel.LOW,
    dynamicResolution = true,
    msaaSampleCount = 1,
    ssao = false,
    ssaoQuality = QualityLevel.LOW,
    ssaoUpsampling = QualityLevel.LOW,
    bloom = false,
    bloomStrength = 0f,
    shadows = false,
    shadowType = ShadowType.PCF,
)

internal fun View.applyRenderQualitySpec(spec: RenderQualitySpec) {
    renderQuality = renderQuality.apply {
        hdrColorBuffer = spec.hdrColorBuffer
    }
    dynamicResolutionOptions = dynamicResolutionOptions.apply {
        enabled = spec.dynamicResolution
        // Only tune the scaler when the preset turns it on: a caller's own settings survive a
        // preset that leaves dynamic resolution off.
        if (spec.dynamicResolution) {
            homogeneousScaling = true
            quality = QualityLevel.MEDIUM
        }
    }
    multiSampleAntiAliasingOptions = multiSampleAntiAliasingOptions.apply {
        enabled = spec.msaaSampleCount > 1
        if (spec.msaaSampleCount > 1) sampleCount = spec.msaaSampleCount
    }
    antiAliasing = if (spec.fxaa) AntiAliasing.FXAA else AntiAliasing.NONE
    ambientOcclusionOptions = ambientOcclusionOptions.apply {
        enabled = spec.ssao
        spec.ssaoQuality?.let { quality = it }
        spec.ssaoUpsampling?.let { upsampling = it }
    }
    bloomOptions = bloomOptions.apply {
        enabled = spec.bloom
        if (spec.bloom) strength = spec.bloomStrength
    }
    spec.shadowType?.let { setShadowType(it) }
    setShadowingEnabled(spec.shadows)
}
