package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.listedDemos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDemoCatalogueTest {
    @Test fun `home count equals Samples on phones and XR devices`() {
        for (xr in listOf(false, true)) {
            val listed = listedDemos(ALL_DEMOS, xrDevice = xr)
            val catalogue = homeDemoCatalogue(listed)
            assertEquals(listed.size, catalogue.totalCount)
            assertEquals(listOf("cosmos", "product-page", "rolling-balls"), catalogue.demos.take(3).map { it.id })
            assertEquals("lighting", catalogue.demos.last().id)
            assertTrue(catalogue.demos.size in 4..5)
            assertEquals(catalogue.demos.size, catalogue.demos.distinctBy { it.id }.size)
            assertTrue(catalogue.demos.all { it in listed })
        }
    }

    @Test fun `more counts every listed demo except the shortcuts actually shown`() {
        val listed = listedDemos(ALL_DEMOS, xrDevice = false)
        for (entries in listOf(listed, listed.filterNot { it.id == "product-page" }, emptyList())) {
            val catalogue = homeDemoCatalogue(entries)
            val shown = catalogue.demos.map { it.id }.toSet()
            assertEquals(entries.count { it.id !in shown }, catalogue.moreCount)
            assertEquals(catalogue.totalCount, catalogue.demos.size + catalogue.moreCount)
            assertTrue(catalogue.moreCount >= 0)
        }
    }

    @Test fun `missing physics card falls back to Matter and absent demos are skipped`() {
        val listed = listedDemos(ALL_DEMOS, xrDevice = false).filterNot { it.id == "rolling-balls" || it.generates3d() }
        assertEquals(listOf("cosmos", "product-page", "matter", "lighting"), homeDemoCatalogue(listed).demos.map { it.id })
        assertEquals(emptyList<String>(), homeDemoCatalogue(emptyList()).demos.map { it.id })
    }

    @Test fun `only a registered 3D generator can occupy the optional AI slot`() {
        val listed = listedDemos(ALL_DEMOS, xrDevice = false).filterNot { it.generates3d() }
        assertEquals(listOf("cosmos", "product-page", "rolling-balls", "lighting"), homeDemoCatalogue(listed).demos.map { it.id })
        val generator = listed.first { it.id == "model-viewer" }.copy(tags = setOf("text-to-3d"))
        val catalogue = homeDemoCatalogue(listed.map { if (it.id == generator.id) generator else it })
        assertEquals(listOf("cosmos", "product-page", "rolling-balls", generator.id, "lighting"), catalogue.demos.map { it.id })
        assertEquals(listed.size - catalogue.demos.size, catalogue.moreCount)
    }

    @Test fun `Models Light and Settings hide the home rail and navigation together`() {
        assertTrue(homeBottomChromeVisible(homeVisible = true, viewerSheetOpen = false, settingsSheetOpen = false))
        assertFalse(homeBottomChromeVisible(homeVisible = true, viewerSheetOpen = true, settingsSheetOpen = false))
        assertFalse(homeBottomChromeVisible(homeVisible = true, viewerSheetOpen = false, settingsSheetOpen = true))
        assertFalse(homeBottomChromeVisible(homeVisible = true, viewerSheetOpen = true, settingsSheetOpen = true))
        // A parked home cannot hide another tab's navigation.
        assertTrue(homeBottomChromeVisible(homeVisible = false, viewerSheetOpen = true, settingsSheetOpen = true))
    }

    @Test fun `only widths below 380 dp shorten Animate`() {
        assertTrue(compactHomeDock(360))
        assertTrue(compactHomeDock(379))
        assertFalse(compactHomeDock(380))
        assertFalse(compactHomeDock(411))
    }
}
