package io.github.sceneview.demo

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class FrenchArResourcesTest {
    @Test
    fun placementModesMatchTheFrenchChooser() {
        val french = File("src/main/res/values-fr")
        val chooser = strings(french.resolve("strings.xml"))
        val modes = strings(french.resolve("strings_demo_modes.xml"))
        for (surface in listOf("floor", "wall")) {
            assertEquals(
                surface,
                chooser.getValue("ar_placement_$surface"),
                modes.getValue("demo_mode_$surface")
            )
        }
    }

    @Test
    fun frenchCoversAllTranslatableArStringsAndKeepsFormatArguments() {
        val res = File("../../arsceneview/src/main/res")
        val defaults = strings(res.resolve("values/strings.xml"))
        val french = strings(res.resolve("values-fr/strings.xml"))
        val argument = Regex("%(?:\\d+\\$)?[\\d.]*[a-zA-Z]")
        fun arguments(text: String) = argument.findAll(text).map { it.value }.sorted().toList()

        for ((name, source) in defaults) {
            val translation = french.getValue(name)
            assertTrue(name, translation.isNotBlank())
            assertEquals(name, arguments(source), arguments(translation))
        }
    }

    private fun strings(file: File): Map<String, String> {
        assertTrue("Missing $file", file.isFile)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val entries = document.getElementsByTagName("string")
        return buildMap {
            for (index in 0 until entries.length) {
                val entry = entries.item(index) as Element
                if (entry.getAttribute("translatable") != "false") {
                    put(entry.getAttribute("name"), entry.textContent)
                }
            }
        }
    }
}
