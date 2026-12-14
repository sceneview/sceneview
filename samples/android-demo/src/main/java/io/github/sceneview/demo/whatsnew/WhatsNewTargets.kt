package io.github.sceneview.demo.whatsnew

import java.util.Locale

/** Stable aliases survive renamed samples and do not depend on the phone's display language. */
private val NEWS_SAMPLE_ALIASES = mapOf(
    "ar-orbital" to listOf("catch the flyers", "butterflies", "orbital ar"),
    "ask-ar" to listOf("ask in ar", "spatial answer"),
    "point-and-ask" to listOf("point & ask", "point and ask"),
    "ar-measure" to listOf("ar measure", "measure your space"),
    "finger-drawing" to listOf("finger drawing"),
    "ar-raw-depth-point-cloud" to listOf("raw depth"),
    "model-viewer" to listOf("model viewer"),
    "camera-gestures" to listOf("camera controls"),
)

/** Exact words and explicit aliases only: never open Measure for "measured laws". */
internal fun newsDemoIds(headline: String, titles: List<Pair<String, String>>): List<String> {
    fun normalise(text: String) = text.lowercase(Locale.ROOT).replace('&', ' ').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    val text = " ${normalise(headline)} "
    return titles.filter { (id, title) ->
        val terms = listOf(title).filter { it.length >= 6 } + NEWS_SAMPLE_ALIASES[id].orEmpty()
        terms.any { term -> " ${normalise(term)} " in text }
    }.map { it.first }.distinct().take(3)
}
