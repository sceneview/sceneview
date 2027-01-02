@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview

import com.google.android.filament.View
import com.google.android.filament.View.AmbientOcclusionOptions
import com.google.android.filament.View.AntiAliasing
import com.google.android.filament.View.DynamicResolutionOptions
import com.google.android.filament.View.MultiSampleAntiAliasingOptions
import com.google.android.filament.View.QualityLevel
import com.google.android.filament.View.ShadowType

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
        shadowFilter(savings.hardShadows)
        ambientOcclusion(savings.noAmbientOcclusion)
        antiAliasing(savings.noAntiAliasing)
        if (scale != savings.resolutionScale) resolution(savings.resolutionScale)
        if (BuildConfig.DEBUG) {
            logQuality(
                "Requested $savings. Applied scale=$scale, PCF=$shadows, " +
                    "SSAO off=${occlusion != null}, AA off=${fxaa || msaa != null}"
            )
        }
    }

    private fun shadowFilter(hard: Boolean) {
        if (shadows && !hard) {
            if (view.shadowType == ShadowType.PCF) view.shadowType = CREATION_SHADOW_TYPE
            shadows = false
        } else if (!shadows && hard && view.isShadowingEnabled &&
            view.shadowType == CREATION_SHADOW_TYPE
        ) {
            view.shadowType = ShadowType.PCF
            shadows = true
        }
    }

    private fun ambientOcclusion(disable: Boolean) {
        if (disable && !appControlsOcclusion) {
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
    }

    private fun antiAliasing(disable: Boolean) {
        if (disable) {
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
