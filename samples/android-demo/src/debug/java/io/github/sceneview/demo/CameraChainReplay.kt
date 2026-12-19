package io.github.sceneview.demo

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What `camera_stream_flat.mat` does to a camera texel, on the CPU: `inverseViewTonemapSRGB(c, true)`
 * of `sceneview/src/main/materials/include/view_tone_map_inverse.fs` (#5219, #5231).
 *
 * Exact sRGB EOTF, Rec.2020, inverse Filmic on luminance (EVILS), back to Rec.709,
 * clipped at 0. This matches createARView's luminanceScaling(true) and preserves camera
 * chromaticity under translucent black shadows. ArOverlayColourChainTest checks the chain.
 */
internal object CameraChainReplay {

    /** Filament's `sRGB_to_REC2020`, row-major (the include has it column-major). */
    val REC709_TO_REC2020 = arrayOf(
        floatArrayOf(0.6274040f, 0.3292820f, 0.0433136f),
        floatArrayOf(0.0690970f, 0.9195400f, 0.0113612f),
        floatArrayOf(0.0163916f, 0.0880132f, 0.8955950f),
    )

    /** Filament's `REC2020_to_sRGB`, row-major. */
    val REC2020_TO_REC709 = arrayOf(
        floatArrayOf(1.6604910f, -0.5876411f, -0.0728499f),
        floatArrayOf(-0.1245505f, 1.1328999f, -0.0083494f),
        floatArrayOf(-0.0181508f, -0.1005789f, 1.1187297f),
    )

    /**
     * The include's `VIEW_INVERSE_DISPLAY_TO_GRADING`, row-major: the inverse of Filament's
     * Rec.2020-to-sRGB output transform. Not [REC709_TO_REC2020]: Filament's grading also adapts
     * its white point (a CAT16 step that is not identity), and the rounded PBR matrices would
     * miss some cyans by more than 1/255.
     */
    val DISPLAY_TO_GRADING = arrayOf(
        floatArrayOf(0.6275090311f, 0.3292816697f, 0.0433031338f),
        floatArrayOf(0.0691069117f, 0.9195031211f, 0.0113593537f),
        floatArrayOf(0.0163965054f, 0.0880244447f, 0.8955135968f),
    )

    /** The include's `VIEW_INVERSE_GRADING_TO_MATERIAL`, row-major: back from grading space. */
    val GRADING_TO_MATERIAL = arrayOf(
        floatArrayOf(1.6600041764f, -0.5879012355f, -0.0728521080f),
        floatArrayOf(-0.1245027266f, 1.1330567652f, -0.0082730677f),
        floatArrayOf(-0.0181635781f, -0.1006472438f, 1.1182294839f),
    )

    /** The sRGB-encoded camera colour [srgb] (r, g, b in 0..1) as it lands in the HDR buffer. */
    fun cameraToBuffer(srgb: FloatArray): FloatArray = cameraToScene(srgb).let { scene ->
        FloatArray(3) { max(scene[it], 0f) }
    }

    /**
     * The shader's analytic inverse before the buffer clamp. At the D65-adapted gamut edge a vivid
     * cyan needs a slightly negative red, which [cameraToBuffer] clips (`CameraStreamColorContractTest`).
     */
    fun cameraToScene(srgb: FloatArray): FloatArray {
        val working = DISPLAY_TO_GRADING * FloatArray(3) { srgbToLinearExact(srgb[it]) }
        val l = luminance(working)
        if (l <= 0f) return FloatArray(3)
        return GRADING_TO_MATERIAL * FloatArray(3) { working[it] * inverseFilmic(l) / l }
    }

    /** Filament 1.77.3's Rec.2020 luminance weights (ColorSpaceUtils.h). */
    val LUMINANCE_REC2020 = floatArrayOf(0.2627002f, 0.6779981f, 0.0593017f)
    fun luminance(c: FloatArray) = c.indices.sumOf { (c[it] * LUMINANCE_REC2020[it]).toDouble() }.toFloat()

    operator fun Array<FloatArray>.times(v: FloatArray) =
        FloatArray(3) { r -> this[r][0] * v[0] + this[r][1] * v[1] + this[r][2] * v[2] }

    /** Exact sRGB EOTF (IEC 61966-2-1), `viewInverseSrgbToLinear`. */
    fun srgbToLinearExact(srgb: Float): Float {
        val s = srgb.coerceIn(0f, 1f)
        return if (s < SRGB_KNEE) s / SRGB_LINEAR_SLOPE else ((s + SRGB_OFFSET) / (1f + SRGB_OFFSET)).pow(SRGB_GAMMA)
    }

    /** Exact analytic inverse of `ToneMapper.Filmic`, `viewInverseFilmic`, on one channel. */
    fun inverseFilmic(x: Float): Float =
        (0.03f - 0.59f * x - sqrt(0.0009f + 1.3702f * x - 1.0127f * x * x)) / (-5.02f + 4.86f * x)

    private const val SRGB_KNEE = 0.04045f
    private const val SRGB_LINEAR_SLOPE = 12.92f
    private const val SRGB_OFFSET = 0.055f
    private const val SRGB_GAMMA = 2.4f
}
