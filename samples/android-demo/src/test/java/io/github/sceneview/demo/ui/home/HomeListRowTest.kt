package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** Column arithmetic remains unchanged by the shared card surface. */
class HomeListRowTest {

    @Test
    fun a_phone_gets_one_column_and_a_wide_tablet_several() {
        assertEquals(1, homeListColumns(360))
        assertEquals(1, homeListColumns(411))
        assertEquals(1, homeListColumns(600))
        assertEquals(2, homeListColumns(840))
        assertEquals(3, homeListColumns(1280))
    }

}
