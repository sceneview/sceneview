package io.github.sceneview.demo.whatsnew

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewTargetsTest {
    private val titles = listOf("ask-ar" to "Ask in AR", "ar-orbital" to "Catch the flyers", "ar-measure" to "Measure your space", "point-and-ask" to "Point & Ask")

    @Test fun `visible changes open the exact sample even after a title change`() {
        assertEquals(listOf("ar-orbital"), newsDemoIds("The butterflies are now within reach", titles))
        assertEquals(listOf("ar-measure"), newsDemoIds("AR Measure has clearer labels", titles))
        assertEquals(listOf("ask-ar"), newsDemoIds("`Ask in AR` supports typing", titles))
        assertEquals(listOf("point-and-ask"), newsDemoIds("Point and Ask is clearer", titles))
    }

    @Test fun `unrelated app changes never route to an arbitrary sample`() {
        assertTrue(newsDemoIds("Three measured laws", titles).isEmpty())
        assertTrue(newsDemoIds("Purchases stay private", titles).isEmpty())
        assertTrue(newsDemoIds("Ask in architecture", titles).isEmpty())
    }

    @Test fun `multi sample release retains both destinations without duplicates`() {
        assertEquals(listOf("ask-ar", "ar-orbital"), newsDemoIds("Ask in AR and Catch the flyers, with butterflies", titles))
    }
}
