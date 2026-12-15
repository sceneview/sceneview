package io.github.sceneview.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColdCosmosReturnTest {
    private val opening = ColdCosmosReturn.start("cosmos")
        .destinationChanged(isHome = true, demoId = null)
        .destinationChanged(isHome = false, demoId = "cosmos")

    @Test fun `Back during launch keeps the outgoing ground until Home draws`() {
        assertFalse(opening.keepBackground)
        val returning = opening.destinationChanged(isHome = true, demoId = null)
        assertTrue(returning.keepBackground)
        // Even a late completion of the outgoing transition cannot release the background.
        assertEquals(returning, returning.cosmosSettled())
        assertFalse(returning.homeDrawn().keepBackground)
    }

    @Test fun `a predictive preview cannot spend the cover before the pop commits`() {
        val preview = opening.cosmosSettled()
        assertTrue(preview.keepBackground)
        assertEquals(preview, preview.homeDrawn())
        val returning = preview.destinationChanged(isHome = true, demoId = null)
        assertTrue(returning.keepBackground)
        val finished = returning.homeDrawn()
        assertEquals(ColdCosmosReturn.Finished, finished)
        assertEquals(finished, finished.destinationChanged(isHome = false, demoId = "cosmos"))
    }

    @Test fun `ordinary launches and replacement demos leave the navigation background alone`() {
        assertEquals(ColdCosmosReturn.Finished, ColdCosmosReturn.start(null))
        assertEquals(ColdCosmosReturn.Finished, ColdCosmosReturn.start("lighting"))
        for (replacement in listOf("lighting", "cosmos")) {
            val replaced = opening.cosmosSettled().destinationChanged(isHome = false, demoId = replacement)
            assertFalse(replaced.keepBackground)
            assertFalse(replaced.destinationChanged(isHome = true, demoId = null).keepBackground)
        }
    }
}
