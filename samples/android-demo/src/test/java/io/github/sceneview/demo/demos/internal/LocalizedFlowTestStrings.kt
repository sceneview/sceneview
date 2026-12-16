package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** Resolve canonical English resources for the existing headless presentation-model tests. */
internal class XmlDemoStrings(private val directory: String, override val locale: Locale) : DemoStrings {
    private val names by lazy { R.string::class.java.fields.associate { it.getInt(null) to it.name } }
    private val values by lazy {
        val factory = DocumentBuilderFactory.newInstance()
        buildMap<String, String> {
            File(directory).listFiles().orEmpty().filter { it.extension == "xml" }.forEach { file ->
                val nodes = factory.newDocumentBuilder().parse(file).getElementsByTagName("string")
                for (index in 0 until nodes.length) {
                    val entry = nodes.item(index)
                    put(entry.attributes.getNamedItem("name").nodeValue,
                        entry.textContent.replace("\\'", "'").replace("\\n", "\n").replace("\\\"", "\""))
                }
            }
        }
    }

    override fun get(id: Int, vararg arguments: Any): String {
        val raw = requireNotNull(values[names[id]]) { "Unknown string resource $id" }
        val text = if (raw.startsWith('"') && raw.endsWith('"')) raw.substring(1, raw.length - 1) else raw
        if (text.startsWith("@string/")) return get(R.string::class.java.getField(text.substringAfter('/')).getInt(null), *arguments)
        return if (arguments.isEmpty()) text else String.format(locale, text, *arguments)
    }
}

internal val EnglishDemoStrings: DemoStrings = XmlDemoStrings("src/main/res/values", Locale.US)
internal val BritishDemoStrings: DemoStrings = XmlDemoStrings("src/main/res/values", Locale.UK)
internal val FrenchDemoStrings: DemoStrings = XmlDemoStrings("src/main/res/values-fr", Locale.FRANCE)

internal fun CloudAnchorFailure.message() = message(EnglishDemoStrings)
internal fun CloudAnchorBlocker.message() = message(EnglishDemoStrings)
internal fun CloudAnchorBlocker.blockedCopy() = blockedCopy(EnglishDemoStrings)
internal fun CloudAnchorFlowState.status() = status(EnglishDemoStrings)
internal fun CloudAnchorFlowState.card() = card(EnglishDemoStrings)
internal fun CloudAnchorFlowState.actionBar() = actionBar(EnglishDemoStrings)
internal fun RoomQuality.label() = label(EnglishDemoStrings)
internal fun cloudAnchorShareText(code: String) = cloudAnchorShareText(code, EnglishDemoStrings)

internal fun DropFeedback.message() = message(EnglishDemoStrings)
internal fun GeospatialFrame.statusCard() = statusCard(EnglishDemoStrings)
internal fun GeospatialFrame.primaryAction() = primaryAction(EnglishDemoStrings)
internal fun accuracyLabel(horizontalAccuracyM: Double?, yawAccuracyDeg: Double?) =
    accuracyLabel(horizontalAccuracyM, yawAccuracyDeg, EnglishDemoStrings)
internal fun earthErrorMessage(earthStateName: String?) = earthErrorMessage(earthStateName, EnglishDemoStrings)

internal val englishScanCopy get() = ScanCopy(EnglishDemoStrings)

internal val englishScanScopeCopy get() = ScanScopeCopy(EnglishDemoStrings)

internal val englishScanAreaCopy get() = ScanAreaCopy

internal val englishDollhouseCopy get() = DollhouseCopy(EnglishDemoStrings)

internal val englishScanReviewCopy get() = ScanReviewCopy(EnglishDemoStrings)


internal val englishDepthOcclusionCopy get() = DepthOcclusionCopy(EnglishDemoStrings)

internal val englishCaptureCopy get() = CaptureCopy(EnglishDemoStrings)

internal val OBJECT_MEASURE_UNCERTAINTY get() = EnglishDemoStrings.get(R.string.object_measure_uncertainty)
