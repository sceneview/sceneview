package io.github.sceneview.demo.ui.home

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.ViewerModelBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The bundled still hands over to the live scene without moving the model (Galaxy A05s, 4.83.0). */
class HomeStillAlignmentTest {

    /** What the camera frames the model between: the status bar, identity row and headline, then the dock. */
    private fun band(navigationBar: Dp) = ViewerModelBand(top = 136.dp, bottom = 104.dp + navigationBar)

    /** Where [alignment] puts the model of a [size] still, from the top of a [space] scene. */
    private fun modelY(alignment: Alignment, size: IntSize, space: IntSize): Float =
        alignment.align(size, space, LayoutDirection.Ltr).y + size.height * (0.5f + HOME_STILL_MODEL_OFFSET)

    @Test
    fun `three navigation buttons do not make the model jump`() {
        // 450 dpi, 48 dp of buttons: the camera holds the model 8 dp above the middle of the scene.
        val scene = IntSize(1080, 1719)
        val still = IntSize(1080, 1828)
        val live = band(navigationBar = 48.dp).modelOffset.value * 2.8125f
        val liveY = scene.height / 2f + live

        assertEquals(liveY, modelY(HomeStillAlignment(live, HOME_STILL_MODEL_OFFSET), still, scene), 1f)
        // What Home did before, and what the video of the phone shows.
        assertEquals(33f, modelY(Alignment.Center, still, scene) - liveY, 1f)
    }

    @Test
    fun `the phone the still was captured on shows it whole`() {
        val scene = IntSize(1080, 1828)
        val live = band(navigationBar = 24.dp).modelOffset.value * 2.625f
        val offset = HomeStillAlignment(live, HOME_STILL_MODEL_OFFSET).align(scene, scene, LayoutDirection.Ltr)
        assertEquals(0, offset.y)
        assertEquals(0, offset.x)
    }

    @Test
    fun `the still always covers the scene`() {
        val still = IntSize(1080, 1828)
        for (height in listOf(1500, 1719, 1828)) for (live in listOf(-400f, 0f, 400f)) {
            val y = HomeStillAlignment(live, HOME_STILL_MODEL_OFFSET).align(still, IntSize(1080, height), LayoutDirection.Ltr).y
            assertTrue("a gap at the top", y <= 0)
            assertTrue("a gap at the bottom", y + still.height >= height)
        }
    }
}
