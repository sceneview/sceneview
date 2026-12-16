package io.github.sceneview.ar

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class FrenchArResourcesTest {
    @Test
    fun frenchCoversArStringsAndPluralQuantitiesAndPreservesArgumentsAndLineBreaks() {
        val res = File("src/main/res")
        val defaults = resources(res.resolve("values"), translatableOnly = true)
        val french = resources(res.resolve("values-fr"))
        val lineBreak = Regex("""\\n""")
        val argument = Regex("%(?:\\d+\\$)?[\\d.]*[a-zA-Z]")
        fun arguments(text: String) = argument.findAll(text).map { it.value }.sorted().toList()

        assertEquals(defaults.plurals.keys, french.plurals.keys)
        for ((name, source) in defaults.plurals) {
            val translations = french.plurals.getValue(name)
            // French can have additional plural categories, such as "many".
            assertTrue(name, translations.keys.containsAll(source.keys))
            val expected = arguments(source.getValue("other"))
            for ((quantity, translation) in translations) {
                assertEquals("$name[$quantity]", expected, arguments(translation))
            }
        }
        assertEquals(defaults.strings.keys, french.strings.keys)
        for ((name, source) in defaults.strings) {
            val translation = french.strings.getValue(name)
            assertTrue(name, translation.isNotBlank())
            assertEquals(name, lineBreak.findAll(source).count(), lineBreak.findAll(translation).count())
            assertEquals(name, arguments(source), arguments(translation))
        }
    }

    private data class Resources(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>
    )

    private fun resources(directory: File, translatableOnly: Boolean = false): Resources {
        val files = directory.listFiles { file -> file.isFile && file.extension == "xml" }.orEmpty()
        assertTrue("No XML resources in $directory", files.isNotEmpty())
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        for (file in files) {
            val entries = parser.parse(file).documentElement.childNodes
            for (index in 0 until entries.length) {
                val entry = entries.item(index) as? Element ?: continue
                if (translatableOnly && entry.getAttribute("translatable") == "false") continue
                val name = entry.getAttribute("name")
                when (entry.tagName) {
                    "string" -> strings[name] = entry.textContent
                    "plurals" -> {
                        val items = entry.getElementsByTagName("item")
                        plurals[name] = buildMap {
                            for (i in 0 until items.length) {
                                val item = items.item(i) as Element
                                put(item.getAttribute("quantity"), item.textContent)
                            }
                        }
                    }
                }
            }
        }
        return Resources(strings, plurals)
    }
}
