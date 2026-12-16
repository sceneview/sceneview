package io.github.sceneview.demo.demos.internal.spatial

import io.github.sceneview.demo.demos.internal.INCHES_PER_FOOT
import io.github.sceneview.demo.demos.internal.METERS_PER_INCH

/** Deliberately small offline grammar. Unrecognised words or missing axes never imply dimensions. */
object SpatialSentenceParser {
    // Searches must not restart at the digits after a bare decimal separator.
    private const val NUMBER = "(?<![.,0-9])[+-]?[0-9]+(?:[.,][0-9]+)?"
    private const val UNIT = "mm|cm|m|ft|in"
    private val feetAndInches = Regex("""(?<![.,\d])([0-9]+)\s*ft\s+([0-9]+)\s*in\b""")
    private val pair = Regex("($NUMBER)\\s*($UNIT)?\\s*(?:×|x|by)\\s*($NUMBER)\\s*($UNIT)\\b")
    private val axis = Regex("($NUMBER)\\s*($UNIT)\\s*(wide|high|tall|deep)\\b")
    private val noun = Regex("\\b(desk|box|table|shelf|bureau|boîte|étagère)\\b")
    private val filler = Regex("\\b(show|a|an|here|on|the|floor|table|and|montrez|ici|un|une|de|et)\\b|[, .!?]")

    fun parse(sentence: String): SpatialResult {
        // The editable example must accept the same tape labels as the drawing.
        var rest = feetAndInches.replace(sentence.lowercase().trim()) { match ->
            val feet = match.groupValues[1].toLongOrNull() ?: return@replace match.value
            val remainder = match.groupValues[2].toIntOrNull() ?: return@replace match.value
            if (feet > Int.MAX_VALUE || remainder >= INCHES_PER_FOOT) match.value else "${feet * INCHES_PER_FOOT + remainder} in"
        }
        rest = rest.replace("de hauteur", "high")
            .replace("de large", "wide")
            .replace("de profondeur", "deep")
        val label = noun.find(rest)?.value ?: return SpatialResult.Error(SpatialError.UnknownSentence)
        rest = rest.replaceFirst(Regex("\\b$label\\b"), " ")
        val values = mutableMapOf<String, Float>()
        fun metres(value: String, unit: String) = value.replace(',', '.').toFloatOrNull()?.times(
            when (unit) {
                "mm" -> 0.001f
                "cm" -> 0.01f
                "in" -> METERS_PER_INCH
                "ft" -> METERS_PER_INCH * INCHES_PER_FOOT
                else -> 1f
            }
        ) ?: Float.NaN
        val pairs = pair.findAll(rest).toList()
        if (pairs.size > 1) return SpatialResult.Error(SpatialError.UnknownSentence)
        pairs.singleOrNull()?.let {
            values["wide"] = metres(it.groupValues[1], it.groupValues[2].ifEmpty { it.groupValues[4] })
            values["deep"] = metres(it.groupValues[3], it.groupValues[4])
            rest = rest.replaceRange(it.range, " ")
        }
        val axes = axis.findAll(rest).toList()
        for (match in axes) {
            val key = match.groupValues[3].let { if (it == "tall") "high" else it }
            if (key in values) return SpatialResult.Error(SpatialError.UnknownSentence)
            values[key] = metres(match.groupValues[1], match.groupValues[2])
        }
        rest = axis.replace(rest, " ")
        val table = Regex("\\bon (?:a |the )?table\\b").containsMatchIn(rest)
        val floor = Regex("\\bon (?:a |the )?floor\\b").containsMatchIn(rest)
        if (table && floor || filler.replace(rest, "").isNotBlank() ||
            values.keys != setOf("wide", "high", "deep")) {
            return SpatialResult.Error(SpatialError.UnknownSentence)
        }
        val spec = SpatialAnswerSpec(
            v = 1,
            subject = SpatialObject.Box(listOf(values.getValue("wide"), values.getValue("high"), values.getValue("deep"))),
            dimensionSource = DimensionSource.USER,
            placement = if (table) SpatialPlacement.TABLE else SpatialPlacement.FLOOR,
            label = label.replaceFirstChar { it.uppercase() },
        )
        return spec.validate()?.let { SpatialResult.Error(it) } ?: SpatialResult.Success(spec)
    }
}
