package io.github.sceneview.demo

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class FrenchArResourcesTest {
    @Test
    fun placementModesMatchTheFrenchChooser() {
        val french = File("src/main/res/values-fr")
        val chooser = strings(french.resolve("strings.xml"))
        val modes = strings(french.resolve("strings_demo_modes.xml"))
        val preview = strings(french.resolve("strings_demo_plane_grid_preview.xml"))
        val placement = strings(french.resolve("strings_demo_ar_placement.xml"))
        assertEquals("Sol", chooser.getValue("ar_placement_floor"))
        assertEquals("Sol", preview.getValue("plane_grid_preview_floor"))
        assertEquals("Sol toujours introuvable", placement.getValue("ar_place_handoff_no_floor_title"))
        for (surface in listOf("floor", "wall")) {
            assertEquals(
                surface,
                chooser.getValue("ar_placement_$surface"),
                modes.getValue("demo_mode_$surface")
            )
        }
    }

    @Test
    fun liveScanAndFloorSearchUseExpectedFrenchContinueLabels() {
        val french = File("src/main/res/values-fr")
        val scan = strings(french.resolve("strings_scan_live.xml")).getValue("scan_keep_scanning")
        val placement = strings(french.resolve("strings_demo_ar_placement.xml"))
            .getValue("ar_place_handoff_keep_scanning")
        assertEquals("Continuer le scan", scan)
        assertEquals("Continuer la recherche", placement)
        assertNotEquals(scan, placement)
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
