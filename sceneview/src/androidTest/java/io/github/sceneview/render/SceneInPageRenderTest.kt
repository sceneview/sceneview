package io.github.sceneview.render

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Rotation
import io.github.sceneview.render.StageScreen.Companion.distance
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * A scene that fills part of a page leaves the rest of the page as the app drew it.
 *
 * A `SurfaceView` shows its surface through a hole in the window. Up to Android 11, it opens that
 * hole by clearing the whole canvas, and Compose does not clip an `AndroidView`: the background
 * and every text drawn before the scene were gone. So the page is compared with the same page
 * where a plain black box stands for the scene, at each size the app gives it.
 */
@RunWith(AndroidJUnit4::class)
class SceneInPageRenderTest {

    private val comparator = GoldenImageComparator()

    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    /** What a call that names no surface gets. */
    @Test
    fun a_scene_leaves_the_page_around_it() = assertPageIsKept("scene_in_page", surfaceType = null)

    @Test
    fun a_texture_scene_leaves_the_page_around_it() =
        assertPageIsKept("scene_in_page_texture", SurfaceType.TextureSurface)

    private var size by mutableStateOf(DpSize.Zero)
    private var bounds = Rect.Zero

    private fun assertPageIsKept(name: String, surfaceType: SurfaceType?) {
        StageScreen(dark = false).use { screen ->
            screen.show { Page { Box(it.background(Color.Black)) } }
            val expected = SIZES.map { (_, size) -> screen.captureAt(size) }

            val presented = AtomicInteger()
            screen.show {
                Page { modifier ->
                    SceneView(
                        modifier = modifier,
                        surfaceType = surfaceType,
                        onFrame = { if (presented.get() > 0) presented.incrementAndGet() },
                    ) {
                        val red = remember(materialLoader) {
                            materialLoader.createUnlitColorInstance(Color.Red)
                        }
                        LaunchedEffect(Unit) { presented.incrementAndGet() }
                        CubeNode(materialInstance = red, rotation = Rotation(x = 25f, y = 35f))
                    }
                }
            }
            SIZES.forEachIndexed { index, (step, size) ->
                val shot = screen.captureAt(size) { presented.get() > 1 }
                    .also { comparator.saveToDisk(it, "${name}_$step") }
                assertSameAround(step, expected[index], shot)
                if (size.height > 0.dp) assertSceneInside(step, shot)
            }
        }
    }

    private fun StageScreen.captureAt(size: DpSize, ready: () -> Boolean = { true }): Bitmap {
        this@SceneInPageRenderTest.size = size
        return captureWhenStill(timeoutMillis = 120_000, ready)
    }

    /** [scene] gets the modifier of an app that also draws a frame outside the bounds. */
    @Composable
    private fun Page(scene: @Composable (Modifier) -> Unit) {
        Column(
            modifier = Modifier.fillMaxSize().background(PAGE).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText("Drawn before the scene", style = TextStyle(INK, 24.sp))
            scene(
                Modifier
                    .padding(vertical = 32.dp)
                    .size(size)
                    .onGloballyPositioned { bounds = it.boundsInRoot() }
                    .drawBehind {
                        val out = FRAME.toPx()
                        drawRect(
                            color = Color.Magenta,
                            topLeft = Offset(-out, -out),
                            size = Size(this.size.width + 2 * out, this.size.height + 2 * out),
                        )
                    }
            )
            BasicText("Drawn after the scene", style = TextStyle(INK, 24.sp))
        }
    }

    private fun assertSameAround(step: String, expected: Bitmap, shot: Bitmap) {
        var sampled = 0
        var lost = 0
        // One pixel of tolerance: a TextureView smooths its own edge.
        val scene = bounds.inflate(1f)
        for (y in 0 until shot.height step 2) for (x in 0 until shot.width step 2) {
            if (scene.contains(Offset(x + 0.5f, y + 0.5f))) continue
            sampled++
            if (distance(shot.getPixel(x, y), expected.getPixel(x, y)) > 8) lost++
        }
        assertTrue("$step: the page is $sampled samples", sampled > shot.width * shot.height / 10)
        assertTrue("$step: $lost of $sampled samples of the page changed", lost * 1000 <= sampled)
    }

    /** The cube in the middle, the opaque black of a scene without a stage in the corners. */
    private fun assertSceneInside(step: String, shot: Bitmap) {
        val middle = shot.getPixel(bounds.center.x.toInt(), bounds.center.y.toInt())
        assertTrue(
            "$step: the middle is #${Integer.toHexString(middle)}",
            android.graphics.Color.red(middle) > android.graphics.Color.blue(middle) + 60
        )
        for (x in listOf(bounds.left + 3, bounds.right - 4)) {
            for (y in listOf(bounds.top + 3, bounds.bottom - 4)) {
                val corner = shot.getPixel(x.toInt(), y.toInt())
                assertTrue(
                    "$step: the corner ($x, $y) is #${Integer.toHexString(corner)}",
                    distance(corner, Color.Black.toArgb()) <= 8
                )
            }
        }
    }

    private companion object {
        val PAGE = Color(0xFFCFE3F5)
        val INK = Color(0xFF13293D)
        val FRAME = 12.dp

        /** One scene, resized by the app: the last size is a section that folded up. */
        val SIZES = listOf(
            "small" to DpSize(160.dp, 160.dp),
            "grown" to DpSize(280.dp, 240.dp),
            "folded" to DpSize(280.dp, 0.dp),
        )
    }
}
