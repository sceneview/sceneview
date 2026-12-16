package io.github.sceneview.ar

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class FrenchArResourcesTest {
    @Test
    fun frenchCoversArStringsAndPluralsAndPreservesArgumentsAndLineBreaks() {
        val res = File("src/main/res")
        val defaults = strings(res.resolve("values"), translatableOnly = true)
        val french = strings(res.resolve("values-fr"))
        val lineBreak = Regex("""\\n""")
        val argument = Regex("%(?:\\d+\\$)?[\\d.]*[a-zA-Z]")
        fun arguments(text: String) = argument.findAll(text).map { it.value }.sorted().toList()

        assertEquals(defaults.keys, french.keys)
        for ((name, source) in defaults) {
            val translation = french.getValue(name)
            assertTrue(name, translation.isNotBlank())
            assertEquals(name, lineBreak.findAll(source).count(), lineBreak.findAll(translation).count())
            assertEquals(name, arguments(source), arguments(translation))
        }
    }

    private fun strings(directory: File, translatableOnly: Boolean = false): Map<String, String> {
        val files = directory.listFiles { file -> file.isFile && file.extension == "xml" }.orEmpty()
        assertTrue("No XML resources in $directory", files.isNotEmpty())
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        return buildMap {
            for (file in files) {
                val entries = parser.parse(file).documentElement.childNodes
                for (index in 0 until entries.length) {
                    val entry = entries.item(index) as? Element ?: continue
                    if (translatableOnly && entry.getAttribute("translatable") == "false") continue
                    val name = entry.getAttribute("name")
                    when (entry.tagName) {
                        "string" -> put("string/$name", entry.textContent)
                        "plurals" -> {
                            val items = entry.getElementsByTagName("item")
                            for (i in 0 until items.length) {
                                val item = items.item(i) as Element
                                val quantity = item.getAttribute("quantity")
                                put("plurals/$name[$quantity]", item.textContent)
                            }
                        }
                    }
                }
            }
        }
    }
}
