package io.github.sceneview.demo.ui

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.listedDemos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArFeaturedSelectionTest {
    @Test
    fun `placement leads the registered curated picks`() {
        assertEquals("ar-placement", FEATURED_AR_IDS.first())
        assertEquals(FEATURED_AR_IDS.size, FEATURED_AR_IDS.toSet().size)
        FEATURED_AR_IDS.forEach { id ->
            assertTrue("Featured demo is absent from the registry: $id", ALL_DEMOS.any { it.id == id })
            if (id != "ar-placement") {
                assertTrue("Featured demo has no real poster: $id", DemoPreviews.previews[id] is DemoPreviews.Preview.Image)
            }
        }
    }

    @Test
    fun `featured come first and every non-working demo goes to Labs last`() {
        val demos = listedDemos(ALL_DEMOS, xrDevice = false)
        val sections = arLauncherSections(demos)
        val rows = sections.featured + sections.categories.flatMap { it.second } + sections.labs
        assertEquals(demos.filter { it.isArDemo }.map { it.id }.sorted(), rows.map { it.id }.sorted())
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
        assertEquals("ar-placement", rows.first().id)
        assertEquals(
            FEATURED_AR_IDS.filter { id -> demos.any { it.id == id && it.status == DemoStatus.Working } },
            sections.featured.map { it.id },
        )
        assertTrue((sections.featured + sections.categories.flatMap { it.second }).all { it.status == DemoStatus.Working })
        assertEquals(demos.filter { it.isArDemo && it.status != DemoStatus.Working }, sections.labs)
    }

    @Test
    fun `every non-working status moves even a curated pick to Labs`() {
        val placement = ALL_DEMOS.first { it.id == "ar-placement" }
        DemoStatus.entries.filter { it != DemoStatus.Working }.forEach { status ->
            val entry = placement.copy(status = status)
            val sections = arLauncherSections(listOf(entry))
            assertTrue(sections.featured.isEmpty())
            assertTrue(sections.categories.isEmpty())
            assertEquals(listOf(entry), sections.labs)
        }
    }
}
