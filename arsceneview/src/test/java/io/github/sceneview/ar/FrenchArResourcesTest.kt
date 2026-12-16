package io.github.sceneview.ar

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class FrenchArResourcesTest {
    @Test
    fun frenchCoversAllTranslatableArStringsAndKeepsFormatArguments() {
        val res = File("src/main/res")
        val defaults = strings(res.resolve("values/strings.xml"), translatableOnly = true)
        val french = strings(res.resolve("values-fr/strings.xml"))
        val argument = Regex("%(?:\\d+\\$)?[\\d.]*[a-zA-Z]")
        fun arguments(text: String) = argument.findAll(text).map { it.value }.sorted().toList()

        assertEquals(defaults.keys, french.keys)
        for ((name, source) in defaults) {
            val translation = french.getValue(name)
            assertTrue(name, translation.isNotBlank())
            assertEquals(name, arguments(source), arguments(translation))
        }
    }

    private fun strings(file: File, translatableOnly: Boolean = false): Map<String, String> {
        assertTrue("Missing $file", file.isFile)
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val entries = document.getElementsByTagName("string")
        return buildMap {
            for (index in 0 until entries.length) {
                val entry = entries.item(index) as Element
                if (!translatableOnly || entry.getAttribute("translatable") != "false") {
                    put(entry.getAttribute("name"), entry.textContent)
                }
            }
        }
    }
}
