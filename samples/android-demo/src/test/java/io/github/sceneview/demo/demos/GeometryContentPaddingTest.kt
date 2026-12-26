package io.github.sceneview.demo.demos

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bottom the Geometry block is framed for: the chrome's with the settings sheet closed. The
 * padding rule itself is the demos' shared one, tested in `DemoSubjectFramingTest`.
 */
class GeometryContentPaddingTest {

    @Test
    fun `at rest the bottom is whatever the scaffold reports, and follows it`() {
        val rest = GeometryRestBottom()
        // First frame: the chips are not measured yet. Then they are.
        assertEquals(128.dp, rest.observe(live = 128.dp, sheetClosed = true))
        assertEquals(252.dp, rest.observe(live = 252.dp, sheetClosed = true))
    }

    @Test
    fun `an open sheet does not move the bottom at rest`() {
        val rest = GeometryRestBottom()
        rest.observe(live = 252.dp, sheetClosed = true)
        // Opening, settled at its detent, dragged all the way up.
        listOf(260f, 317f, 754f).forEach { live ->
            assertEquals(252.dp, rest.observe(live = live.dp, sheetClosed = false))
        }
    }

    @Test
    fun `a sheet on its way down is not the rest`() {
        val rest = GeometryRestBottom()
        rest.observe(live = 252.dp, sheetClosed = true)
        rest.observe(live = 317.dp, sheetClosed = false)
        // Let go: the scaffold calls it closed while it still covers more than the chrome.
        listOf(317f, 290f, 261f, 252f).forEach { live ->
            assertEquals(252.dp, rest.observe(live = live.dp, sheetClosed = true))
        }
        // Down. The chrome is followed again — here the chips wrapped onto one more row.
        assertEquals(300.dp, rest.observe(live = 300.dp, sheetClosed = true))
    }

    @Test
    fun `with Settings open from the start the live band stands in until it closes`() {
        // The phone was turned with the sheet open: this window was never seen at rest.
        val rest = GeometryRestBottom()
        assertEquals(240.dp, rest.observe(live = 240.dp, sheetClosed = false))
        assertEquals(240.dp, rest.observe(live = 240.dp, sheetClosed = true))
        assertEquals(180.dp, rest.observe(live = 180.dp, sheetClosed = true))
        assertEquals(180.dp, rest.observe(live = 200.dp, sheetClosed = false))
    }
}
