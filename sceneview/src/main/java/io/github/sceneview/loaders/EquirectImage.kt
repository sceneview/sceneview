package io.github.sceneview.loaders

import android.graphics.Bitmap
import io.github.sceneview.DefaultCameraNode
import io.github.sceneview.environment.PanoramaLight
import io.github.sceneview.math.Direction
import io.github.sceneview.math.colorOf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal const val PANORAMA_IBL_INTENSITY = 13_500f

/** A sun at noon, in lux: the estimate never claims more. */
private const val MAX_PANORAMA_LIGHT = 110_000f

/**
 * Share of the light it receives that the ground of a photo sends back, taken on the low side
 * (grass, soil, tarmac, a wooden floor): the brighter the ground, the more light the photo's
 * sources must have sent, and what the visible sky does not account for was in the burnt pixels.
 * A ground brighter than that in the photo is taken for a pale one (snow, sand, white tiles) rather
 * than for a ground under a stronger sun: a light too weak passes, a hard light on an overcast day
 * does not. Measured on 24 panoramas against their HDR originals: the clipped sun came out 7 times
 * too weak without this balance, 2.2 times with it, and never more than twice too strong.
 */
private const val GROUND_ALBEDO = 0.15

/** A source at least this strong, next to the strongest, sent its share of the hidden light. */
private const val RIVAL = 0.5

/** The most 4.83 gave a light, in lux: what a source keeps of its own when it shares the rest. */
private const val MEASURED_PANORAMA_LIGHT = 20_000f

/** How far up the brightest level a source's core starts, when the source itself is too wide. */
private const val CORE_LEVEL = 0.97

/**
 * How many times its white a burnt pixel counts when the sources of a photo are compared: a sun
 * burns a few pixels and is worth far more than a wide pale cloud.
 */
private const val BURNT_WEIGHT = 50.0

/** Burnt area, in steradians (1.3 degrees across), from which a source counts as a real one. */
private const val SOLID_SOURCE = 4e-4

/**
 * A quarter of the sun's disc, in steradians: anything smaller is a glint or a hot pixel. Below
 * about 1300 pixels wide, a single pixel is already larger than that and counts as a source.
 */
private const val SPECK = 1.5e-5

/**
 * Refuses an image that is not 2:1 within 5 %, a rounding nobody sees resampled. A partial or
 * cylindrical panorama does not say which part of the sphere it covers: stretched over all of it,
 * objects would be deformed and the light would come from the wrong height.
 */
internal fun requireFullPanorama(width: Int, height: Int) =
    require(width > 0 && height > 0 && abs(width - 2L * height) * 10 <= height) {
        "A 360° panorama is 2:1 (equirectangular); this image is ${width}x$height. " +
            "Pad it to twice as wide as high."
    }

internal val PANORAMA_SKY_SCALE = 1.2f * DefaultCameraNode.DEFAULT_APERTURE *
    DefaultCameraNode.DEFAULT_APERTURE * 100f /
    (DefaultCameraNode.DEFAULT_SHUTTER_SPEED * DefaultCameraNode.DEFAULT_ISO * PANORAMA_IBL_INTENSITY)

internal class PanoramaCube(val size: Int, val pixels: ByteBuffer)
internal class EquirectImage(val lighting: PanoramaCube, val sky: PanoramaCube, val light: PanoramaLight?)

private val linear = FloatArray(256) {
    val v = it / 255f
    if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
}

private fun luminance(pixel: Int) = 0.2126f * linear[pixel shr 16 and 255] +
    0.7152f * linear[pixel shr 8 and 255] + 0.0722f * linear[pixel and 255]

internal fun prepareEquirectImage(
    bitmap: Bitmap,
    recycleBitmap: Boolean = false,
    checkCancelled: () -> Unit
): EquirectImage {
    val width = min(4096, bitmap.width.coerceAtLeast(2)) / 2 * 2
    val height = width / 2
    val readable = if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
        bitmap.copy(Bitmap.Config.ARGB_8888, false)
    } else bitmap
    val scaled = Bitmap.createScaledBitmap(readable, width, height, true)
    val pixels = try {
        IntArray(width * height).also { scaled.getPixels(it, 0, width, 0, 0, width, height) }
    } finally {
        if (scaled !== readable) scaled.recycle()
        if (readable !== bitmap) readable.recycle()
        if (recycleBitmap) bitmap.recycle()
    }
    val light = estimateLight(pixels, width, height, checkCancelled)
    // Oversample the cube centre slightly so a 2048-wide photo retains its detail.
    val skySize = Integer.highestOneBit((width / 2).coerceIn(1, 1024))
    return EquirectImage(
        buildCube(pixels, width, height, min(256, skySize), false, checkCancelled),
        buildCube(pixels, width, height, skySize, true, checkCancelled),
        light
    )
}

// Filament face order: +X, -X, +Y, -Y, +Z, -Z. Image rows run from top to bottom.
// The centre of the equirectangular image is +Z and increasing longitude points towards -X: the way
// Filament's own loader turns a Radiance file, so a panorama lies the same as a photo or as an HDR.
private fun buildCube(
    pixels: IntArray, width: Int, height: Int, size: Int, sky: Boolean,
    checkCancelled: () -> Unit
): PanoramaCube {
    val data = ByteBuffer.allocateDirect(6 * size * size * 4).order(ByteOrder.nativeOrder())
    val inverse = FloatArray(3)
    val fallback = FloatArray(3)
    val rgb = FloatArray(3)
    for (face in 0..5) for (row in 0 until size) {
        checkCancelled()
        val t = 2.0 * (row + 0.5) / size - 1
        for (col in 0 until size) {
            val s = 2.0 * (col + 0.5) / size - 1
            val x = when (face) {
                0 -> 1.0
                1 -> -1.0
                5 -> -s
                else -> s
            }
            val y = when (face) {
                2 -> 1.0
                3 -> -1.0
                else -> -t
            }
            val z = when (face) {
                0 -> -s
                1 -> s
                2 -> t
                3 -> -t
                4 -> 1.0
                else -> -1.0
            }
            val u = (atan2(-x, z) / (2 * PI) + 0.5) * width - 0.5
            val v = (0.5 - asin(y / sqrt(x * x + y * y + z * z)) / PI) * height - 0.5
            val left = floor(u).toInt()
            val top = floor(v).toInt()
            val fx = (u - left).toFloat()
            val fy = (v - top).toFloat()
            val a = pixels[top.coerceIn(0, height - 1) * width + (left + width) % width]
            val b = pixels[top.coerceIn(0, height - 1) * width + (left + 1 + width) % width]
            val c = pixels[(top + 1).coerceIn(0, height - 1) * width + (left + width) % width]
            val d = pixels[(top + 1).coerceIn(0, height - 1) * width + (left + 1 + width) % width]
            for (channel in 0..2) {
                val shift = 16 - channel * 8
                rgb[channel] = (linear[a shr shift and 255] * (1 - fx) + linear[b shr shift and 255] * fx) * (1 - fy) +
                    (linear[c shr shift and 255] * (1 - fx) + linear[d shr shift and 255] * fx) * fy
            }
            if (sky) {
                inverseSkyColor(rgb[0], rgb[1], rgb[2], inverse, fallback, rgb)
                // Keep exposed sky radiance below the bloom threshold.
                val cap = PANORAMA_SKY_SCALE / max(PANORAMA_SKY_SCALE, rgb.max())
                for (i in rgb.indices) rgb[i] *= cap
            }
            data.putInt(packFloat(rgb[0], 6) or (packFloat(rgb[1], 6) shl 11) or (packFloat(rgb[2], 5) shl 22))
        }
    }
    data.rewind()
    return PanoramaCube(size, data)
}

// Unsigned 5-bit exponent, 6 (R/G) or 5 (B) mantissa bits.
private fun packFloat(value: Float, mantissa: Int): Int {
    if (value < 0.00006103515625f) return (value * (1 shl (14 + mantissa))).roundToInt()
    val bits = value.toRawBits()
    val shift = 23 - mantissa
    return ((bits - (112 shl 23)) + (1 shl (shift - 1))) ushr shift
}

/** The cell of a grid of [cells] that pixel [i] of [size] falls in, and the first pixel of a cell. */
private fun cellOf(i: Int, size: Int, cells: Int) = (i.toLong() * cells / size).toInt()
private fun firstOf(cell: Int, size: Int, cells: Int) = ((cell.toLong() * size + cells - 1) / cells).toInt()

private fun estimateLight(pixels: IntArray, width: Int, height: Int, checkCancelled: () -> Unit): PanoramaLight? {
    // Sources are grouped on a grid at most 1024 wide, but every pixel counts: a sun or a lamp may
    // be smaller than a cell, and must not depend on where it falls between two of them.
    val w = min(width, 1024)
    val h = w / 2
    val peaks = FloatArray(w * h)
    val areaByLevel = DoubleArray(256)
    val unit = 2 * PI * PI / (width.toDouble() * height)
    var total = 0.0
    var weightSum = 0.0
    // What the upper half sends down on a horizontal ground, and how bright the lower half is
    // (without the tripod, straight down).
    var received = 0.0
    var ground = 0.0
    var groundWeight = 0.0
    for (y in 0 until height) {
        checkCancelled()
        val weight = sin(PI * (y + 0.5) / height)
        val up = cos(PI * (y + 0.5) / height)
        val row = cellOf(y, height, h) * w
        var sum = 0.0
        for (x in 0 until width) {
            val level = luminance(pixels[y * width + x])
            sum += level
            areaByLevel[(level * 255).toInt().coerceIn(0, 255)] += weight * unit
            val cell = row + cellOf(x, width, w)
            if (level > peaks[cell]) peaks[cell] = level
        }
        total += sum * weight
        weightSum += weight * width
        if (up > 0) {
            received += sum * weight * unit * up
        } else if (up > -0.985) {
            ground += sum * weight
            groundWeight += weight * width
        }
    }
    val mean = total / weightSum
    // The light the burnt pixels hid, on a horizontal ground: none when the visible sky already
    // lights the ground as much as the photo shows.
    val hidden = if (groundWeight > 0) {
        val level = ground / groundWeight
        PI * level / max(GROUND_ALBEDO, level) - received
    } else {
        0.0
    }
    val lowest = maxOf(0.15, mean + 0.12 * (1 - mean))
    var top = 255
    while (true) {
        // The brightest level that covers more than a speck: one hot pixel must not hide a real lamp.
        var topArea = areaByLevel[top]
        while (top > 0 && topArea < SPECK) topArea += areaByLevel[--top]
        val threshold = maxOf(lowest, top / 255.0 * 0.75)
        val strongest = strongestSource(
            pixels, width, height, w, h, peaks, mean, hidden, threshold.toFloat(), checkCancelled
        )
        if (strongest != null) {
            // A sun in haze or behind thin cloud burns a wide glow, too wide to give a direction:
            // its burnt core does, when it has one. Only the core of that glow: a lesser source
            // elsewhere would cast shadows the photo contradicts.
            val glow = strongest.wide ?: return strongest.light?.light
            val core = top / 255.0 * CORE_LEVEL
            if (core <= threshold) return null
            return strongestSource(
                pixels, width, height, w, h, peaks, mean, hidden, core.toFloat(), checkCancelled
            )?.light?.takeIf { it.clipped && it.towards.dot(glow) > COS_SAME_SOURCE }?.light
        }
        // Several specks, together larger than one: look below them.
        top = (threshold * 255).toInt()
        if (threshold <= lowest || top == 0) return null
    }
}

/** A core counts as the centre of a glow within 30 degrees of the middle of that glow. */
private const val COS_SAME_SOURCE = 0.866

private class Towards(val x: Double, val y: Double, val z: Double) {
    fun dot(other: Towards) = x * other.x + y * other.y + z * other.z
}

/** A [light], the unit vector [towards] its source, and whether the photo [clipped] that source. */
private class FoundLight(val light: PanoramaLight, val towards: Towards, val clipped: Boolean)

/**
 * The strongest source, whose [light] is `null` when it gives no direction. [wide] points to its
 * middle when the only reason is that it is too wide or in pieces.
 */
private class StrongestSource(val light: FoundLight?, val wide: Towards?)

/** Groups the pixels from [threshold] up into sources; `null` when there are only specks. */
private fun strongestSource(
    pixels: IntArray, width: Int, height: Int, w: Int, h: Int, peaks: FloatArray, mean: Double,
    hiddenOnGround: Double, threshold: Float, checkCancelled: () -> Unit
): StrongestSource? {
    val unit = 2 * PI * PI / (width.toDouble() * height)
    fun bright(x: Int, y: Int) = luminance(pixels[y * width + x]) >= threshold
    val seen = BooleanArray(peaks.size)
    val queue = IntArray(peaks.size)
    var bestScore = 0.0
    // The score of every source above the horizon, to share the hidden light between equals.
    val scores = ArrayList<Double>()
    // The hidden light the strongest source would have sent alone, in lux, and its light without.
    var alone = 0f
    var measured = 0f
    var light: FoundLight? = null
    var wide: Towards? = null
    var found = false
    for (start in peaks.indices) {
        if (start % w == 0) checkCancelled()
        if (seen[start] || peaks[start] < threshold) continue
        var count = 1
        var index = 0
        queue[0] = start
        seen[start] = true
        var area = 0.0
        var energy = 0.0
        var dx = 0.0
        var dy = 0.0
        var dz = 0.0
        var red = 0.0
        var green = 0.0
        var blue = 0.0
        var polar = false
        var burnt = 0.0
        var burntRed = 0.0
        var burntGreen = 0.0
        var burntBlue = 0.0
        while (index < count) {
            if (index % 1024 == 0) checkCancelled()
            val i = queue[index++]
            val x = i % w
            val y = i / w
            val latitude = PI * (0.5 - (y + 0.5) / h)
            val longitude = 2 * PI * ((x + 0.5) / w - 0.5)
            val weight = cos(latitude) * unit
            val before = energy
            polar = polar || y < h * 0.04 || y >= h * 0.96
            val rows = firstOf(y, height, h) until firstOf(y + 1, height, h)
            val columns = firstOf(x, width, w) until firstOf(x + 1, width, w)
            for (py in rows) {
                for (px in columns) {
                    val color = pixels[py * width + px]
                    val level = luminance(color)
                    if (level < threshold) continue
                    // Red and green at their top, whatever the blue: a low sun is burnt and still yellow.
                    if (min(color shr 16 and 255, color shr 8 and 255) >= 250 || level >= 0.95f) {
                        burnt += weight
                        burntRed += linear[color shr 16 and 255] * weight
                        burntGreen += linear[color shr 8 and 255] * weight
                        burntBlue += linear[color and 255] * weight
                    }
                    val excess = (level - mean).coerceAtLeast(0.0) * weight
                    area += weight
                    energy += excess
                    red += linear[color shr 16 and 255] * excess
                    green += linear[color shr 8 and 255] * excess
                    blue += linear[color and 255] * excess
                }
            }
            val gained = energy - before
            dx -= sin(longitude) * cos(latitude) * gained
            dy += sin(latitude) * gained
            dz += cos(longitude) * cos(latitude) * gained
            // Two cells are one source only where their bright pixels touch: scattered glints are not
            // a lamp.
            fun visit(nx: Int, ny: Int, touches: () -> Boolean) {
                if (ny !in 0 until h) return
                val next = ny * w + (nx + w) % w
                if (!seen[next] && peaks[next] >= threshold && touches()) {
                    seen[next] = true
                    queue[count++] = next
                }
            }
            fun touchesColumn(from: Int, to: Int) = rows.any { row ->
                bright(from, row) && (row - 1..row + 1).any { it in rows && bright((to + width) % width, it) }
            }
            fun touchesRow(from: Int, to: Int) = columns.any { column ->
                bright(column, from) && (column - 1..column + 1).any { it in columns && bright(it, to) }
            }
            visit(x - 1, y) { touchesColumn(columns.first, columns.first - 1) }
            visit(x + 1, y) { touchesColumn(columns.last, columns.last + 1) }
            visit(x, y - 1) { touchesRow(rows.first, rows.first - 1) }
            visit(x, y + 1) { touchesRow(rows.last, rows.last + 1) }
        }
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        // Straight down is the tripod, or the patch that hides it.
        if (energy <= 0 || area < SPECK) continue
        found = true
        if (dy < -0.985 * length) continue
        val score = energy + BURNT_WEIGHT * burnt
        if (dy > 0) scores += score
        if (score <= bestScore) continue
        bestScore = score
        // Only the strongest source gives the direction. When it is no sun or lamp (too wide,
        // below the horizon, in pieces, or a pale patch at the top of the photo), a lesser one
        // would cast shadows the photo contradicts: no direction at all, and the soft overhead
        // light takes over. A burnt source overhead is a sun at noon or a ceiling lamp.
        light = null
        wide = null
        if (dy <= 0 || polar && burnt < SPECK) continue
        val towards = Towards(dx / length, dy / length, dz / length)
        if (area > 0.25 || length < energy * 0.97) {
            wide = towards
            continue
        }
        val elevation = max(asin(dy / length), PI / 12)
        val azimuth = atan2(dx, -dz)
        // A burnt source has the colour of its burnt pixels: the glow around a sun at noon is the
        // blue of the sky, and that light would tint the model.
        if (burnt >= SPECK) {
            red = burntRed
            green = burntGreen
            blue = burntBlue
        }
        val color = maxOf(red, green, blue)
        // A clipped source was brighter than the photo can say: a sun covers so few pixels that
        // they alone would give a few hundred lux. It sent at least about as much as its
        // surroundings (pi * mean), and what the ground received and the visible sky did not
        // send; less for a broad source, already in the ambient light, and less for a speck.
        val clipped = (1 - area / 0.25) * min(1.0, burnt / SOLID_SOURCE)
        measured = (PANORAMA_IBL_INTENSITY * (energy * 4 + PI * mean * clipped)).toFloat()
            .coerceAtMost(MEASURED_PANORAMA_LIGHT)
        alone = (PANORAMA_IBL_INTENSITY * (energy * 4 + max(PI * mean, hiddenOnGround / sin(elevation)) * clipped))
            .toFloat().coerceAtMost(MAX_PANORAMA_LIGHT)
        light = FoundLight(
            PanoramaLight(
                Direction((-sin(azimuth) * cos(elevation)).toFloat(), -sin(elevation).toFloat(),
                    (cos(azimuth) * cos(elevation)).toFloat()),
                colorOf((red/color).toFloat(), (green/color).toFloat(), (blue/color).toFloat()),
                alone
            ),
            towards, burnt >= SPECK
        )
    }
    // Four ceiling lamps each sent a quarter of what the floor received: the strongest source
    // keeps what the photo measured of it and its share of the rest, among the sources that
    // count next to it.
    light = light?.let { strongest ->
        val share = bestScore / scores.filter { it >= RIVAL * bestScore }.sum()
        val intensity = (measured + (alone - measured).coerceAtLeast(0f) * share.toFloat())
            .coerceAtMost(MAX_PANORAMA_LIGHT)
        FoundLight(strongest.light.copy(intensity = intensity), strongest.towards, strongest.clipped)
    }
    return if (found) StrongestSource(light, wide) else null
}

/** What the tone mapper makes of a scene white of 1, just below the bloom threshold. */
private const val SKY_WHITE = 0.869f

/**
 * CPU counterpart of materials/include/view_tone_map_inverse.fs for the default 3D view.
 * The inverse is bounded at white, and out-of-gamut highlights use the Rec.709 fallback.
 */
private fun inverseSkyColor(
    r: Float, g: Float, b: Float,
    inverse: FloatArray, fallback: FloatArray, out: FloatArray
) {
    // Above SKY_WHITE the inverse only adds saturation, which the bloom cap would then darken: a
    // blue sky whose blue is burnt would come out dull.
    val wr = (0.627404f * r + 0.329282f * g + 0.0433136f * b).coerceAtMost(SKY_WHITE)
    val wg = (0.069097f * r + 0.919540f * g + 0.0113612f * b).coerceAtMost(SKY_WHITE)
    val wb = (0.0163916f * r + 0.0880132f * g + 0.895595f * b).coerceAtMost(SKY_WHITE)
    inverseNeutral(wr, wg, wb, inverse)
    val cr = 1.660491f * inverse[0] - 0.5876411f * inverse[1] - 0.0728499f * inverse[2]
    val cg = -0.1245505f * inverse[0] + 1.1328999f * inverse[1] - 0.0083494f * inverse[2]
    val cb = -0.0181508f * inverse[0] - 0.1005789f * inverse[1] + 1.1187297f * inverse[2]
    val low = min(cr, min(cg, cb))
    val scale = PANORAMA_SKY_SCALE
    if (low >= 0f) {
        out[0] = cr * scale
        out[1] = cg * scale
        out[2] = cb * scale
    } else {
        inverseNeutral(r, g, b, fallback)
        val blend = (-low / (0.1f * max(max(cr, max(cg, cb)), 0.0001f))).coerceIn(0f, 1f)
        out[0] = (cr.coerceAtLeast(0f) * (1f - blend) + fallback[0] * blend) * scale
        out[1] = (cg.coerceAtLeast(0f) * (1f - blend) + fallback[1] * blend) * scale
        out[2] = (cb.coerceAtLeast(0f) * (1f - blend) + fallback[2] * blend) * scale
    }
}

internal fun inverseNeutral(r: Float, g: Float, b: Float, out: FloatArray) {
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
        val needsGamutFit = (min(r, min(g, b)) - newPeak * desaturation) * gain < -0.0001f
        if (needsGamutFit) {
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
        out[0] = (r - newPeak * desaturation) * gain
        out[1] = (g - newPeak * desaturation) * gain
        out[2] = (b - newPeak * desaturation) * gain
        if (needsGamutFit) for (i in out.indices) out[i] = out[i].coerceIn(0f, p)
    }
    val low = min(out[0], min(out[1], out[2]))
    val offset = if (low < 0.04f) sqrt(low.coerceAtLeast(0f) / 6.25f) - low else 0.04f
    for (i in out.indices) out[i] += offset
}
