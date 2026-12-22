package io.github.sceneview.demo.common.placement

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * The chooser tile width follows the system font scale, so the model names keep whole words
 * at 130 % and 200 % text (#5802). The rendered labels are checked in
 * [PlacementChooserBoundaryTest].
 */
class PlacementTileSizeTest {

    private val phones = listOf(360.dp, 393.dp, 411.dp, 412.dp)

    @Test
    fun `default text keeps three whole tiles and a quarter peek`() {
        for (window in phones + 600.dp) {
            val size = placementTileSize(window, fontScale = 1f)
            assertEquals(((window - 16.dp - 30.dp) / 3.25f).value, size.width.value, 0.001f)
            assertEquals(size.width.value, size.thumbnailHeight.value, 0.001f)
        }
    }

    @Test
    fun `smaller text keeps the default layout`() {
        for (window in phones) {
            assertEquals(placementTileSize(window, 1f), placementTileSize(window, 0.85f))
        }
    }

    @Test
    fun `larger text widens the label column at least by the font scale`() {
        for (fontScale in listOf(1.15f, 1.3f, 1.5f, 1.8f, 2f)) {
            for (window in phones) {
                val default = placementTileSize(window, 1f)
                val scaled = placementTileSize(window, fontScale)
                val defaultLabel = minOf(default.width, 112.dp) - 8.dp
                assertTrue(
                    "$window at ${fontScale}x: ${scaled.width} is too narrow",
                    scaled.width - 8.dp >= defaultLabel * fontScale,
                )
                // The thumbnail keeps its default height, so the catalogue does not grow taller.
                assertEquals(default.width.value, scaled.thumbnailHeight.value, 0.001f)
            }
        }
    }

    @Test
    fun `larger text still shows whole tiles and a quarter peek`() {
        for (fontScale in listOf(1.3f, 2f)) {
            for (window in phones) {
                val tiles = visibleTiles(window, placementTileSize(window, fontScale).width)
                val whole = tiles.roundToInt()
                assertTrue("$window at ${fontScale}x shows $tiles tiles", whole in 1..2)
                assertEquals(whole.toFloat(), tiles, 0.001f)
            }
        }
    }

    @Test
    fun `a Pixel 7 at 130 percent text shows two whole tiles and one at 200 percent`() {
        assertEquals(2f, visibleTiles(412.dp, placementTileSize(412.dp, 1.3f).width), 0.001f)
        assertEquals(1f, visibleTiles(412.dp, placementTileSize(412.dp, 2f).width), 0.001f)
    }

    @Test
    fun `a wide window already fits large text with three tiles`() {
        val size = placementTileSize(800.dp, fontScale = 1.3f)
        assertEquals(placementTileSize(800.dp, 1f), size)
    }

    /** Whole tiles before the quarter peek, from `width = (window - 16 - 10n) / (n + 0.25)`. */
    private fun visibleTiles(window: Dp, width: Dp): Float = (window - 16.dp - width * 0.25f) / (width + 10.dp)
}
