@file:Suppress("MatchingDeclarationName")

package io.github.sceneview.demo.demos.internal

import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Length and area units of the `ar-measure` demo. One rule with its plan ([SurveyFormat.units]):
 * feet and inches in US English, metres in every other language. The settings sheet picks the
 * other one, for the screen and its plan alike.
 */
enum class MeasureUnitSystem {
    Metric,
    Imperial,
    ;

    companion object {
        /** The units Measure starts in under [locale]: the plan's ([SurveyFormat.units]). */
        fun forLocale(locale: Locale): MeasureUnitSystem = SurveyFormat.units(locale)
    }
}

internal const val MILLIMETERS_PER_INCH = 25.4
internal const val METERS_PER_INCH = 0.0254f
internal const val INCHES_PER_FOOT = 12
internal const val METERS_PER_FOOT = 0.3048
private const val SQUARE_FEET_PER_SQUARE_METER = 10.763910f
private const val CUBIC_FEET_PER_CUBIC_METER = 35.314667f
private const val CENTIMETERS_PER_METER = 100f
private const val AREA_DECIMAL_LIMIT = 10f

/** Approximate distances (GPS fixes and spoken estimates) do not warrant inches. */
internal fun wholeFeet(meters: Double): String =
    "${(meters / METERS_PER_FOOT).roundToInt().coerceAtLeast(1)} ft"

/** Use the same default as Measure on screens without a unit switch. */
fun formatMeasureLength(meters: Float, locale: Locale): String {
    val units = MeasureUnitSystem.forLocale(locale)
    val halfDivision = if (units == MeasureUnitSystem.Imperial) METERS_PER_INCH / 2 else 0.005f
    val fine = meters > 0f && meters < halfDivision
    if (units == MeasureUnitSystem.Metric && !fine) {
        return metricLength(meters.safeLength(), locale, fixedDecimals = false)
    }
    return formatMeasureLength(meters, units, locale, millimeterPrecision = fine)
}

private fun Float.safeLength(): Float = if (isFinite()) coerceAtLeast(0f) else 0f

// Round once to the nearest centimetre. Only the tape pads whole metres to two decimals.
private fun metricLength(meters: Float, locale: Locale, fixedDecimals: Boolean): String {
    val centimeters = (meters * CENTIMETERS_PER_METER).roundToInt()
    if (centimeters < CENTIMETERS_PER_METER) return "$centimeters cm"
    val pattern = when {
        fixedDecimals -> "%.2f m"
        centimeters % 100 == 0 -> "%.0f m"
        centimeters % 10 == 0 -> "%.1f m"
        else -> "%.2f m"
    }
    return String.format(locale, pattern, centimeters / CENTIMETERS_PER_METER)
}

/**
 * A length as a person reads it off a tape: "42 cm" under a metre, "1.42 m" above (with the
 * locale's decimal separator), "11 in" under a foot, "3 ft 4 in" above.
 *
 * By default, whole centimetres and whole inches only: ARCore on a phone is good to a few centimetres,
 * and a millimetre digit would promise a precision the pose does not have (`AR_MEASURE.md`).
 */
fun formatMeasureLength(
    meters: Float,
    system: MeasureUnitSystem,
    locale: Locale,
    millimeterPrecision: Boolean = false,
): String {
    val safe = meters.safeLength()
    // File scales, material displacement and manually entered dimensions can be smaller
    // than a tape division. Keep them distinguishable even below half an inch.
    if (millimeterPrecision) {
        val number = NumberFormat.getNumberInstance(locale).apply { isGroupingUsed = false }
        return when (system) {
            MeasureUnitSystem.Metric -> {
                number.maximumFractionDigits = 1
                "${number.format(safe * 1000f)} mm"
            }
            MeasureUnitSystem.Imperial -> {
                number.maximumFractionDigits = if (safe < 0.001f) 3 else 2
                "${number.format(safe / METERS_PER_INCH)} in"
            }
        }
    }
    return when (system) {
        MeasureUnitSystem.Metric -> metricLength(safe, locale, fixedDecimals = true)
        MeasureUnitSystem.Imperial -> {
            val inches = (safe / METERS_PER_INCH).roundToInt()
            val feet = inches / INCHES_PER_FOOT
            val rest = inches % INCHES_PER_FOOT
            when {
                feet == 0 -> "$rest in"
                rest == 0 -> "$feet ft"
                else -> "$feet ft $rest in"
            }
        }
    }
}

// Prose keeps the tape's precision but omits trailing zeros.
private fun metricQuantity(value: Float, locale: Locale, fixedDecimals: Boolean): String {
    val decimals = if (value < AREA_DECIMAL_LIMIT) 2 else 1
    return NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        minimumFractionDigits = if (fixedDecimals) decimals else 0
        maximumFractionDigits = decimals
        roundingMode = RoundingMode.HALF_UP
    }.format(value)
}

/** An area: "3.24 m²" / "12.5 m²", or "35 ft²" / "4.2 ft²" — two significant decimals at most. */
fun formatMeasureArea(
    squareMeters: Float,
    system: MeasureUnitSystem,
    locale: Locale,
    fixedDecimals: Boolean = true,
): String {
    val safe = squareMeters.coerceAtLeast(0f)
    return when (system) {
        MeasureUnitSystem.Metric -> "${metricQuantity(safe, locale, fixedDecimals)} m²"
        MeasureUnitSystem.Imperial -> {
            val squareFeet = safe * SQUARE_FEET_PER_SQUARE_METER
            if (squareFeet < AREA_DECIMAL_LIMIT) {
                String.format(locale, "%.1f ft²", squareFeet)
            } else {
                "${squareFeet.roundToInt()} ft²"
            }
        }
    }
}

/** A volume: "4.50 m³" / "30.0 m³", or "8.5 ft³" / "1059 ft³" — like [formatMeasureArea]. */
fun formatMeasureVolume(
    cubicMeters: Float,
    system: MeasureUnitSystem,
    locale: Locale,
    fixedDecimals: Boolean = true,
): String {
    val safe = cubicMeters.coerceAtLeast(0f)
    return when (system) {
        MeasureUnitSystem.Metric -> "${metricQuantity(safe, locale, fixedDecimals)} m³"
        MeasureUnitSystem.Imperial -> {
            val cubicFeet = safe * CUBIC_FEET_PER_CUBIC_METER
            if (cubicFeet < AREA_DECIMAL_LIMIT) {
                String.format(locale, "%.1f ft³", cubicFeet)
            } else {
                "${cubicFeet.roundToInt()} ft³"
            }
        }
    }
}
