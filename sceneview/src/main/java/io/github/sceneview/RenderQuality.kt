package io.github.sceneview

import androidx.annotation.RestrictTo
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import com.google.android.filament.View
import com.google.android.filament.View.AntiAliasing
import com.google.android.filament.View.QualityLevel
import com.google.android.filament.View.ShadowType
import java.util.WeakHashMap

/**
 * Rendering quality preset for a [SceneView].
 *
 * Pass to `SceneView(renderQuality = ...)` to apply a coherent set of Filament defaults in one
 * line, instead of tuning [View.bloomOptions], [View.ambientOcclusionOptions], shadows, MSAA,
 * dynamic resolution, etc. individually.
 *
 * Choose the preset based on what the user is doing in the scene:
 * - [Default] — the out-of-the-box look: a single product model reads as a studio product shot
 *   (soft shadows, tuned SSAO, subtle bloom, PBR Neutral tone mapping) at a cost a mid-range
 *   phone (Adreno 618 class) holds at 60 fps.
 * - [Adaptive] starts with [Default] and can reduce detail during motion to improve frame rate.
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
     * Starts each Android [SceneView] at [Default]. After warm-up, six consecutive frames over
     * the 30 fps budget lower the moving scene to 67% resolution on each axis. If it still misses
     * 25 fps, it tries 50%, PCF shadows and no SSAO. A lower frame rate cap relaxes both targets.
     *
     * A step must save at least 15%. Upgrades wait for sustained headroom outside a gesture.
     * [FrameRatePolicy.OnDemand] restores full detail before parking. [FrameRatePolicy.Continuous]
     * treats the scene as moving. Use [Default] for repeatable screenshots and manual switches.
     *
     * On a reused view, restores creation defaults for settings left by [Performance] or
     * [Cinematic]. Adaptation respects custom shadow filters, SSAO settings and scaling applied
     * after the preset. An edit identical to the current setting cannot be detected.
     * Software rendering, `ARSceneView` and direct [applyRenderQuality] calls skip adaptation.
     */
    Adaptive,
}

/** The preset for Android [SceneView] calls that omit `renderQuality`. `ARSceneView` ignores it. */
val LocalRenderQuality: ProvidableCompositionLocal<RenderQuality> = compositionLocalOf { RenderQuality.Default }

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
    val spec = quality.spec(isArView)
    if (!isArView && quality == RenderQuality.Adaptive) {
        fixedSettings.remove(this)?.let { previous ->
            if (shadowType == previous.spec.shadowType) shadowType = CREATION_SHADOW_TYPE
            // These are live objects. applyRenderQualitySpec submits both below.
            ambientOcclusionOptions.takeIf { it === previous.occlusion }?.apply {
                if (this.quality == previous.spec.ssaoQuality) this.quality = CREATION_SSAO_QUALITY
                if (upsampling == previous.spec.ssaoUpsampling) upsampling = CREATION_SSAO_QUALITY
            }
            dynamicResolutionOptions.takeIf { it === previous.scaler }?.apply {
                homogeneousScaling = false
                if (this.quality == QualityLevel.MEDIUM) this.quality = QualityLevel.LOW
            }
        }
    }
    applyRenderQualitySpec(spec)
    if (spec.shadowType != null && !isArView) {
        val scaler = if (spec.dynamicResolution) dynamicResolutionOptions else fixedSettings[this]?.scaler
        fixedSettings[this] = FixedSettings(spec, ambientOcclusionOptions, scaler)
    }
}

// Default intentionally leaves these fields alone. Only undo known preset writes on entry to
// Adaptive, including a Performance scaler that survived a later switch to Cinematic or Default.
private class FixedSettings(
    val spec: RenderQualitySpec,
    val occlusion: View.AmbientOcclusionOptions,
    val scaler: View.DynamicResolutionOptions?,
)
private val fixedSettings = WeakHashMap<View, FixedSettings>()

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
)

/**
 * Set the soft shadow filter at creation so [RenderQuality.Default] preserves caller overrides.
 * Filament uses the PCSS path for DPCF. [RenderQuality.Adaptive] can switch to PCF during motion.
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
    antiAliasing = AntiAliasing.FXAA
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
