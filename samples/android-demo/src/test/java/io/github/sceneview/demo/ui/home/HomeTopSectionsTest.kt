package io.github.sceneview.demo.ui.home

import org.junit.Assert.*
import org.junit.Test

/** The former carousel contracts now protect the flat Samples catalogue. */
class HomeTopSectionsTest {
    @Test fun `former pager pages may now be Featured shortcuts`() {
        val top = homeTopSections(FEATURED_IDS)
        assertTrue("model-viewer" in top.featured)
        assertTrue("cosmos" in top.featured)
    }

    @Test fun `Featured preserves editorial order without duplicate shortcuts`() {
        assertEquals(listOf("b", "a", "c"), homeTopSections(listOf("b", "a", "b", "c")).featured)
    }

    @Test fun `an empty Featured group leaves the whole catalogue`() {
        val top = homeTopSections(emptyList())
        assertTrue(top.featured.isEmpty())
        assertEquals(listOf("a", "b"), top.catalogue(listOf("a", "b"), false))
    }

    @Test fun `each former carousel page appears once across Featured and categories`() {
        val top = homeTopSections(FEATURED_IDS)
        val shown = top.featured + top.catalogue(LEGACY_FEATURED_DEMO_IDS, false)
        LEGACY_FEATURED_DEMO_IDS.forEach { id -> assertEquals(id, 1, shown.count { it == id }) }
    }

    @Test fun `the common Featured list stays intact`() {
        assertEquals(FEATURED_IDS, homeTopSections(FEATURED_IDS).featured)
    }

    @Test fun `no Featured shortcut is listed twice`() {
        val top = homeTopSections(FEATURED_IDS + FEATURED_IDS)
        assertEquals(top.featured.distinct(), top.featured)
    }

    @Test fun `category rows exclude demos already shown in Featured`() {
        val top = homeTopSections(listOf("a", "b"))
        assertEquals(listOf("c", "d"), top.catalogue(listOf("a", "b", "c", "d"), false))
    }

    @Test fun `a search lists every match whether Featured or not`() {
        val top = homeTopSections(listOf("a", "b"))
        assertEquals(listOf("b", "c"), top.catalogue(listOf("b", "c"), true))
    }
}
