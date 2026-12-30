package io.github.sceneview.demo.demos.internal

import io.github.sceneview.RenderQuality
import io.github.sceneview.demo.DemoQuality

/**
 * Hardware-adaptive rendering tiers for Canyon Flight:
 * - [ESSENTIAL] keeps budget phones (Galaxy A05s / Adreno 610, low-RAM devices) smooth by
 *   skipping the second planar-reflection pass and relying on the shader's analytical gorge mirror.
 * - [BALANCED] enables half-rate, lower-res planar river reflections for mid-range phones (Pixel 4a).
 * - [HIGH] unlocks full-rate planar reflections, 2-cascade soft shadows, and foliage reflections for
 *   flagship GPUs and the offline 60 fps film recorder.
 */
internal enum class CanyonQualityTier(
    val planarReflectionScale: Float,
    val skipMovingMirrorFrames: Boolean,
    val reflectFoliage: Boolean,
    val shadowMapSize: Int,
    val shadowCascades: Int,
    val shadowFar: Float,
    val useSoftDpcfShadows: Boolean,
    val enableSsao: Boolean,
    val hdrMediumOrHigher: Boolean,
    val dynamicResolutionMinScale: Float,
) {
    ESSENTIAL(
        planarReflectionScale = 0f,
        skipMovingMirrorFrames = true,
        reflectFoliage = false,
        shadowMapSize = 1024,
        shadowCascades = 1,
        shadowFar = 65f,
        useSoftDpcfShadows = false,
        enableSsao = false,
        hdrMediumOrHigher = false,
        dynamicResolutionMinScale = 0.56f,
    ),
    BALANCED(
        planarReflectionScale = 0.34f,
        skipMovingMirrorFrames = true,
        reflectFoliage = false,
        shadowMapSize = 1024,
        shadowCascades = 1,
        shadowFar = 95f,
        useSoftDpcfShadows = false,
        enableSsao = false,
        hdrMediumOrHigher = true,
        dynamicResolutionMinScale = 0.65f,
    ),
    HIGH(
        planarReflectionScale = 0.50f,
        skipMovingMirrorFrames = false,
        reflectFoliage = true,
        shadowMapSize = 2048,
        shadowCascades = 2,
        shadowFar = 140f,
        useSoftDpcfShadows = true,
        enableSsao = true,
        hdrMediumOrHigher = true,
        dynamicResolutionMinScale = 0.78f,
    ),
}

private val ADRENO_NUMBER = Regex("""Adreno\s*(?:\(TM\)\s*)?(\d+)""", RegexOption.IGNORE_CASE)
private val MALI_G_NUMBER = Regex("""Mali-G(\d+)""", RegexOption.IGNORE_CASE)

internal fun resolveCanyonQualityTier(
    glRenderer: String?,
    isLowRamDevice: Boolean,
    isFilmCapture: Boolean,
    qaQuality: DemoQuality? = null,
    cpuCores: Int = 8,
): CanyonQualityTier {
    if (qaQuality != null) {
        return when (qaQuality.renderQuality) {
            RenderQuality.Performance -> CanyonQualityTier.ESSENTIAL
            RenderQuality.Cinematic -> CanyonQualityTier.HIGH
            RenderQuality.Default, RenderQuality.Adaptive -> CanyonQualityTier.BALANCED
        }
    }
    if (isFilmCapture) return CanyonQualityTier.HIGH
    if (isLowRamDevice) return CanyonQualityTier.ESSENTIAL

    val r = glRenderer.orEmpty()
    var tier = when {
        r.contains("SwiftShader", ignoreCase = true) ||
            r.contains("ANGLE", ignoreCase = true) ||
            r.contains("Emulator", ignoreCase = true) -> CanyonQualityTier.ESSENTIAL
        r.contains("PowerVR", ignoreCase = true) -> CanyonQualityTier.ESSENTIAL
        r.contains("Xclipse", ignoreCase = true) ||
            r.contains("Immortalis", ignoreCase = true) -> CanyonQualityTier.HIGH
        else -> classifyAdrenoOrMali(r)
    }

    if (cpuCores <= 4 && tier == CanyonQualityTier.HIGH) {
        tier = CanyonQualityTier.BALANCED
    }
    return tier
}

private fun classifyAdrenoOrMali(renderer: String): CanyonQualityTier {
    ADRENO_NUMBER.find(renderer)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { model ->
        return when {
            model < 615 -> CanyonQualityTier.ESSENTIAL
            model < 700 -> CanyonQualityTier.BALANCED
            else -> CanyonQualityTier.HIGH
        }
    }
    MALI_G_NUMBER.find(renderer)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { model ->
        return when {
            model < 70 -> CanyonQualityTier.ESSENTIAL
            model < 710 && model != 78 -> CanyonQualityTier.BALANCED
            model == 78 -> CanyonQualityTier.BALANCED
            else -> CanyonQualityTier.HIGH
        }
    }
    if (renderer.contains("Mali-T", ignoreCase = true)) return CanyonQualityTier.ESSENTIAL
    return CanyonQualityTier.BALANCED
}
