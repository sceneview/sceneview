package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Test

/** When the loading cover may go: with the first sorted picture, not once the detail has settled. */
class SplatFirstPictureTest {

    @Test
    fun `nothing drawn yet keeps the cover`() =
        assertEquals(true, awaitsFirstSort(drawn = 0, asked = 232_483, active = true))

    @Test
    fun `a whole scan still being sorted keeps the cover`() =
        assertEquals(true, awaitsFirstSort(drawn = 232_483, asked = 232_483, active = true))

    @Test
    fun `a merged scan is on screen while its detail grows`() =
        assertEquals(false, awaitsFirstSort(drawn = 8_192, asked = 232_483, active = true))

    @Test
    fun `a scan at rest is on screen`() =
        assertEquals(false, awaitsFirstSort(drawn = 232_483, asked = 232_483, active = false))

    @Test
    fun `a scan turned down to nothing does not hold the cover`() =
        assertEquals(false, awaitsFirstSort(drawn = 0, asked = 0, active = false))
}
