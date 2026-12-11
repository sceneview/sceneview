package io.github.sceneview.demo.ui

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DEMO_CATEGORIES
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.listedDemos
import io.github.sceneview.demo.ui.home.FEATURED_IDS
import io.github.sceneview.demo.ui.home.HomeSearchEntry
import io.github.sceneview.demo.ui.home.SamplesFilter
import io.github.sceneview.demo.ui.home.samplesResults
import io.github.sceneview.demo.ui.home.samplesSections
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-440dpi")
class SamplesSectionsTest {
    private val demos get() = listedDemos(ALL_DEMOS, xrDevice = false)

    @Test fun `Featured mixes 3D and AR, every non-working status moves to Labs last`() {
        val sections = samplesSections(demos)
        val rows = sections.featured + sections.categories.flatMap { it.second } + sections.labs
        assertEquals(demos.map { it.id }.sorted(), rows.map { it.id }.sorted())
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
        assertEquals(FEATURED_IDS.filter { id -> demos.any { it.id == id && it.status == DemoStatus.Working } },
            sections.featured.map { it.id })
        assertTrue(sections.featured.any { it.isArDemo })
        assertTrue(sections.featured.any { !it.isArDemo })
        assertTrue((sections.featured + sections.categories.flatMap { it.second }).all { it.status == DemoStatus.Working })
        assertEquals(demos.filter { it.status != DemoStatus.Working }.sortedBy { it.order }, sections.labs)
        assertEquals(DEMO_CATEGORIES.filter { category -> sections.categories.any { it.first == category } },
            sections.categories.map { it.first })
        val placement = demos.single { it.id == "ar-placement" }
        DemoStatus.entries.filter { it != DemoStatus.Working }.forEach { status ->
            val entry = placement.copy(status = status)
            val labsOnly = samplesSections(listOf(entry))
            assertTrue(labsOnly.featured.isEmpty())
            assertTrue(labsOnly.categories.isEmpty())
            assertEquals(listOf(entry), labsOnly.labs)
        }
    }

    @Test fun `each type filter intersects localized multi-word search and preserves order`() {
        val entries = demos.map { HomeSearchEntry(it.id, "Shared ${it.id}", "models", it.category, it.category, it.tags, it.order) }
        for (filter in SamplesFilter.entries) {
            for (query in listOf("", "Shared", "shared MODELS", "ar plane", "no-such-demo")) {
                val result = samplesResults(demos, entries, query, filter)
                val words = query.lowercase().split(" ").filter { it.isNotBlank() }
                val expected = entries.filter { entry ->
                    words.all { word -> (listOf(entry.title, entry.subtitle, entry.categoryLabel, entry.category) + entry.tags)
                        .any { it.contains(word, ignoreCase = true) } }
                }.map { entry -> demos.single { it.id == entry.id } }.filter { demo ->
                    when (filter) {
                        SamplesFilter.All -> true
                        SamplesFilter.Ar -> demo.isArDemo
                        SamplesFilter.ThreeD -> !demo.isArDemo
                        SamplesFilter.Online -> false // No current online-model registry category.
                    }
                }.sortedBy { it.order }
                assertEquals("$filter / $query", expected, result)
            }
        }
        val onlineModel = demos.first().copy(id = "online-fixture", category = "Online models")
        assertTrue(SamplesFilter.Online.includes(onlineModel))
    }
}
