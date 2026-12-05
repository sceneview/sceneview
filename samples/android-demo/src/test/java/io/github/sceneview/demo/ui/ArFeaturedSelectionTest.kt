package io.github.sceneview.demo.ui

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArFeaturedSelectionTest {
    @Test
    fun `all four featured cards are registered demos with real posters`() {
        assertEquals(4, FEATURED_AR_IDS.size)
        assertEquals(4, FEATURED_AR_IDS.toSet().size)
        assertFalse("Placement has its own button", "ar-placement" in FEATURED_AR_IDS)
        FEATURED_AR_IDS.forEach { id ->
            assertTrue("Featured demo is absent from the registry: $id", ALL_DEMOS.any { it.id == id })
            assertTrue("Featured demo has no real poster: $id", DemoPreviews.previews[id] is DemoPreviews.Preview.Image)
        }
    }
}
