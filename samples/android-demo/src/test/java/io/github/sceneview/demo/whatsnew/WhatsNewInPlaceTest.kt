package io.github.sceneview.demo.whatsnew

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What's new stages a product in a real place for the samples whose own preview is a test model. */
class WhatsNewInPlaceTest {
    @Test fun `every staged card opens a registered sample`() {
        val ids = ALL_DEMOS.map { it.id }.toSet()
        val unknown = NEWS_IN_PLACE.keys.filterNot { it in ids }
        assertTrue("What's new stages unregistered ids: $unknown", unknown.isEmpty())
    }

    @Test fun `the staged samples are the ones with test-model previews, Ask in AR in the room it measures`() {
        assertEquals(setOf("ar-placement", "camera-path", "contact-shadow-preview", "ask-ar"), NEWS_IN_PLACE.keys)
        assertEquals(R.drawable.news_place_room, NEWS_IN_PLACE.getValue("ask-ar").place)
        assertEquals(R.drawable.news_place_street, NEWS_IN_PLACE.getValue("camera-path").place)
    }
}
