package io.github.sceneview.loaders

import android.graphics.Bitmap
import io.github.sceneview.environment.PanoramaLight
import io.github.sceneview.math.Direction
import io.github.sceneview.math.colorOf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal const val PANORAMA_IBL_INTENSITY = 30_000f

internal class EquirectImage(val lighting: RgbeImage, val sky: RgbeImage, val light: PanoramaLight?)

internal fun prepareEquirectImage(bitmap: Bitmap, checkCancelled: () -> Unit): EquirectImage {
    val width = min(2048, bitmap.width.coerceAtLeast(2)) / 2 * 2
    val height = width / 2
    val readable = if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false)
    } else bitmap
    val scaled = Bitmap.createScaledBitmap(readable, width, height, true)
    try {
        val lookup = FloatArray(256) {
            val v = it / 255f
            if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }
        val lighting = ByteBuffer.allocateDirect(width * height * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val sky = ByteBuffer.allocateDirect(width * height * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val row = IntArray(width)
        val inverse = FloatArray(3)
        val fallback = FloatArray(3)
        var total = 0.0
        var area = 0.0
        var peak = 0f
        for (y in 0 until height) {
            checkCancelled()
            scaled.getPixels(row, 0, width, 0, y, width, 1)
            val weight = sin(PI * (y + 0.5) / height)
            for (pixel in row) {
                val r = lookup[pixel shr 16 and 255]
                val g = lookup[pixel shr 8 and 255]
                val b = lookup[pixel and 255]
                val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
                peak = max(peak, l)
                total += l * weight
                area += weight
                lighting.put(r).put(g).put(b)
                // Compensate for the daylight camera exposure and PBR Neutral's toe/shoulder.
                // The separate sky cubemap never receives the lighting map's radiance boost.
                inverseSkyColor(r, g, b, inverse, fallback, sky)
            }
        }
        val mean = total / area
        var dx = 0.0
        var dy = 0.0
        var dz = 0.0
        var sum = 0.0
        var red = 0.0
        var green = 0.0
        var blue = 0.0
        // Only a concentrated region substantially brighter than the average qualifies.
        val threshold = max(mean * 3.0, peak * 0.7)
        val longitudeSin = DoubleArray(width) { sin(2 * PI * ((it + 0.5) / width - 0.5)) }
        val longitudeCos = DoubleArray(width) { cos(2 * PI * ((it + 0.5) / width - 0.5)) }
        for (y in 0 until height) {
            checkCancelled()
            val latitude = PI * (0.5 - (y + 0.5) / height)
            val cosLatitude = cos(latitude)
            val sinLatitude = sin(latitude)
            for (x in 0 until width) {
                val index = (y * width + x) * 3
                val r = lighting.get(index)
                val g = lighting.get(index + 1)
                val b = lighting.get(index + 2)
                val l = 0.2126 * r + 0.7152 * g + 0.0722 * b
                val weight = max(0.0, l - threshold) * cosLatitude
                dx += longitudeSin[x] * cosLatitude * weight
                dy += sinLatitude * weight
                dz += longitudeCos[x] * cosLatitude * weight
                sum += weight
                red += r * weight
                green += g * weight
                blue += b * weight
            }
        }
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        val maxColor = max(red, max(green, blue))
        val light = if (sum > area * 0.0001 && length > sum * 0.65 && dy > 0 && maxColor > 0) {
            PanoramaLight(
                Direction((-dx / length).toFloat(), (-dy / length).toFloat(), (-dz / length).toFloat()),
                colorOf((red / maxColor).toFloat(), (green / maxColor).toFloat(), (blue / maxColor).toFloat()),
                (PANORAMA_IBL_INTENSITY * (peak - mean).toFloat()).coerceAtMost(30_000f)
            )
        } else null
        // Raise low-energy LDR probes towards daylight without changing their relative colours.
        val boost = (0.35 / mean.coerceAtLeast(0.01)).coerceIn(1.0, 4.0).toFloat()
        for (index in 0 until lighting.capacity()) {
            if (index % (width * 3) == 0) checkCancelled()
            lighting.put(index, lighting.get(index) * boost)
        }
        lighting.rewind()
        sky.rewind()
        return EquirectImage(RgbeImage(width, height, lighting), RgbeImage(width, height, sky), light)
    } finally {
        if (scaled !== readable) scaled.recycle()
        if (readable !== bitmap) readable.recycle()
    }
}

/**
 * CPU counterpart of materials/include/view_tone_map_inverse.fs for the default 3D view.
 * The inverse is bounded at white, and out-of-gamut highlights use the Rec.709 fallback.
 */
private fun inverseSkyColor(
    r: Float, g: Float, b: Float,
    inverse: FloatArray, fallback: FloatArray, out: java.nio.FloatBuffer
) {
    val wr = 0.627404f * r + 0.329282f * g + 0.0433136f * b
    val wg = 0.069097f * r + 0.919540f * g + 0.0113612f * b
    val wb = 0.0163916f * r + 0.0880132f * g + 0.895595f * b
    inverseNeutral(wr, wg, wb, inverse)
    val cr = 1.660491f * inverse[0] - 0.5876411f * inverse[1] - 0.0728499f * inverse[2]
    val cg = -0.1245505f * inverse[0] + 1.1328999f * inverse[1] - 0.0083494f * inverse[2]
    val cb = -0.0181508f * inverse[0] - 0.1005789f * inverse[1] + 1.1187297f * inverse[2]
    val low = min(cr, min(cg, cb))
    val scale = 1.2f * 16f * 16f * 125f / PANORAMA_IBL_INTENSITY
    if (low >= 0f) {
        out.put(cr * scale).put(cg * scale).put(cb * scale)
    } else {
        inverseNeutral(r, g, b, fallback)
        val blend = (-low / (0.1f * max(max(cr, max(cg, cb)), 0.0001f))).coerceIn(0f, 1f)
        out.put((cr.coerceAtLeast(0f) * (1f - blend) + fallback[0] * blend) * scale)
        out.put((cg.coerceAtLeast(0f) * (1f - blend) + fallback[1] * blend) * scale)
        out.put((cb.coerceAtLeast(0f) * (1f - blend) + fallback[2] * blend) * scale)
    }
}

private fun inverseNeutral(r: Float, g: Float, b: Float, out: FloatArray) {
    val peak = max(r, max(g, b))
    if (peak < 0.76f) {
        out[0] = r
        out[1] = g
        out[2] = b
    } else {
        val target = peak.coerceAtMost(0.99143f)
        var p = 0.0576f / (1f - target) + 0.52f
        var newPeak = 1f - 0.0576f / (p - 0.52f)
        var desaturation = 1f - 1f / (0.15f * (p - newPeak) + 1f)
        var gain = p / (newPeak * (1f - desaturation))
        if (min(r, min(g, b)) - newPeak * desaturation < -0.0001f) {
            val minimum = min(r, min(g, b)).coerceAtLeast(0f)
            val encPeak = peak.pow(1f / 2.2f)
            val encMin = minimum.pow(1f / 2.2f)
            var lo = 0.76f
            var hi = p
            repeat(12) {
                val mid = (lo + hi) / 2f
                val np = 1f - 0.0576f / (mid - 0.52f)
                val d = 1f - 1f / (0.15f * (mid - np) + 1f)
                if (encPeak - np.pow(1f / 2.2f) > (minimum + np * d).pow(1f / 2.2f) - encMin) {
                    lo = mid
                } else {
                    hi = mid
                }
            }
            p = (lo + hi) / 2f
            newPeak = 1f - 0.0576f / (p - 0.52f)
            desaturation = 1f - 1f / (0.15f * (p - newPeak) + 1f)
            gain = p / (newPeak * (1f - desaturation))
        }
        out[0] = ((r - newPeak * desaturation) * gain).coerceIn(0f, p)
        out[1] = ((g - newPeak * desaturation) * gain).coerceIn(0f, p)
        out[2] = ((b - newPeak * desaturation) * gain).coerceIn(0f, p)
    }
    val low = min(out[0], min(out[1], out[2]))
    val offset = if (low < 0.04f) sqrt(low / 6.25f) - low else 0.04f
    for (i in out.indices) out[i] += offset
}
