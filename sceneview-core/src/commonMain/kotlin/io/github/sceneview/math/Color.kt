package io.github.sceneview.math

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * sRGB to linear conversion using the precise piecewise sRGB transfer function.
 */
internal fun srgbToLinear(v: Float): Float =
    if (v <= 0.04045f) v / 12.92f
    else ((v + 0.055f) / 1.055f).pow(2.4f)

/**
 * Linear to sRGB conversion using the precise piecewise sRGB transfer function.
 */
private fun linearToSrgb(v: Float): Float =
    if (v <= 0.0031308f) v * 12.92f
    else 1.055f * v.pow(1.0f / 2.4f) - 0.055f

/**
 * Converts this color from sRGB space to linear space.
 * Alpha is left unchanged.
 */
fun Color.toLinearSpace(): Color = Color(
    srgbToLinear(x),
    srgbToLinear(y),
    srgbToLinear(z),
    w
)

/**
 * Converts this color from linear space to sRGB space.
 * Alpha is left unchanged.
 */
fun Color.toSrgbSpace(): Color = Color(
    linearToSrgb(x),
    linearToSrgb(y),
    linearToSrgb(z),
    w
)

/**
 * Returns the perceived luminance of this color using the BT.709 coefficients.
 * Assumes the color is in linear space.
 */
fun Color.luminance(): Float = 0.2126f * x + 0.7152f * y + 0.0722f * z

/**
 * Component-wise linear interpolation between two colors in linear space.
 * Both colors are converted to linear space before interpolation, and the result
 * is converted back to sRGB space.
 */
fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val s = start.toLinearSpace()
    val e = end.toLinearSpace()
    return (s + (e - s) * fraction).toSrgbSpace()
}

/**
 * Returns a copy of this color with the given alpha value.
 */
fun Color.withAlpha(alpha: Float): Color = Color(x, y, z, alpha)

/**
 * Converts HSV color values to an RGB [Color].
 *
 * @param h Hue in degrees (0..360)
 * @param s Saturation (0..1)
 * @param v Value / brightness (0..1)
 * @return An sRGB [Color] with alpha = 1.0
 */
fun hsvToRgb(h: Float, s: Float, v: Float): Color {
    val chroma = v * s
    return hueToRgb(h, chroma, v - chroma)
}

/** RGB of hue [h] in degrees at the given [chroma], with [m] added to every channel. */
private fun hueToRgb(h: Float, chroma: Float, m: Float): Color {
    val hPrime = (h % 360f) / 60f
    val x = chroma * (1f - abs(hPrime % 2f - 1f))

    val (r, g, b) = when {
        hPrime < 1f -> Float3(chroma, x, 0f)
        hPrime < 2f -> Float3(x, chroma, 0f)
        hPrime < 3f -> Float3(0f, chroma, x)
        hPrime < 4f -> Float3(0f, x, chroma)
        hPrime < 5f -> Float3(x, 0f, chroma)
        else -> Float3(chroma, 0f, x)
    }

    return Color(r + m, g + m, b + m, 1.0f)
}

/**
 * Converts this RGB [Color] to HSV.
 *
 * @return A [Float3] where x = hue (0..360), y = saturation (0..1), z = value (0..1).
 */
fun Color.toHsv(): Float3 {
    val cMax = max(x, max(y, z))
    val delta = cMax - min(x, min(y, z))
    return Float3(hue(cMax, delta), if (cMax == 0f) 0f else delta / cMax, cMax)
}

/** Hue (0..360) of a color whose largest channel is [cMax], [delta] above its smallest one. */
private fun Color.hue(cMax: Float, delta: Float): Float {
    val hue = when {
        delta == 0f -> 0f
        cMax == x -> 60f * (((y - z) / delta) % 6f)
        cMax == y -> 60f * (((z - x) / delta) + 2f)
        else -> 60f * (((x - y) / delta) + 4f)
    }
    return if (hue < 0f) hue + 360f else hue
}

/**
 * Converts HSL color values to an RGB [Color].
 *
 * @param h Hue in degrees (0..360).
 * @param s Saturation (0..1).
 * @param l Lightness (0..1).
 * @return An sRGB [Color] with alpha = 1.0.
 */
fun hslToRgb(h: Float, s: Float, l: Float): Color {
    val chroma = (1f - abs(2f * l - 1f)) * s
    return hueToRgb(h, chroma, l - chroma / 2f)
}

/**
 * Converts this RGB [Color] to HSL.
 *
 * @return A [Float3] where x = hue (0..360), y = saturation (0..1), z = lightness (0..1).
 */
fun Color.toHsl(): Float3 {
    val cMax = max(x, max(y, z))
    val cMin = min(x, min(y, z))
    val delta = cMax - cMin
    val l = (cMax + cMin) / 2f
    val saturation = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
    return Float3(hue(cMax, delta), saturation.coerceIn(0f, 1f), l)
}

/**
 * Evaluates a color gradient at the given [t] position.
 *
 * @param stops List of (position, color) pairs sorted by position in [0..1].
 *              Must contain at least 2 stops.
 * @param t Parameter in [0..1] to evaluate.
 * @return Interpolated color at the given position (uses linear-space interpolation).
 */
fun colorGradient(stops: List<Pair<Float, Color>>, t: Float): Color {
    require(stops.size >= 2) { "Gradient requires at least 2 color stops" }

    val clamped = t.coerceIn(0f, 1f)

    // Before first stop
    if (clamped <= stops.first().first) return stops.first().second
    // After last stop
    if (clamped >= stops.last().first) return stops.last().second

    // Find the two surrounding stops
    for (i in 0 until stops.size - 1) {
        val (pos0, color0) = stops[i]
        val (pos1, color1) = stops[i + 1]
        if (clamped in pos0..pos1) {
            val localT = if (pos1 == pos0) 0f else (clamped - pos0) / (pos1 - pos0)
            return lerpColor(color0, color1, localT)
        }
    }

    return stops.last().second
}

/**
 * Creates a color from 0-255 integer RGB values.
 *
 * @param r Red (0..255).
 * @param g Green (0..255).
 * @param b Blue (0..255).
 * @param a Alpha (0..255). Default 255.
 * @return An sRGB [Color] with values in [0..1].
 */
fun colorFromRgb(r: Int, g: Int, b: Int, a: Int = 255): Color = Color(
    r / 255f, g / 255f, b / 255f, a / 255f
)

/**
 * Creates a color from a hex string (e.g., "#FF5500" or "FF5500" or "#FF550080").
 *
 * Supports 6-character (RGB) and 8-character (RGBA) hex strings.
 *
 * @param hex Hex color string, optionally prefixed with '#'.
 * @return An sRGB [Color].
 */
fun colorFromHex(hex: String): Color {
    val clean = hex.removePrefix("#")
    require(clean.length == 6 || clean.length == 8) {
        "Hex color must be 6 or 8 characters (got ${clean.length})"
    }
    val r = clean.substring(0, 2).toInt(16)
    val g = clean.substring(2, 4).toInt(16)
    val b = clean.substring(4, 6).toInt(16)
    val a = if (clean.length == 8) clean.substring(6, 8).toInt(16) else 255
    return colorFromRgb(r, g, b, a)
}
