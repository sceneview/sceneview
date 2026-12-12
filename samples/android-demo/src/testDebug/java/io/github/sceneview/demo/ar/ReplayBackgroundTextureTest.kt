package io.github.sceneview.demo.ar

import io.github.sceneview.ar.replay.ScreenRect
import kotlin.random.Random
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayBackgroundTextureTest {
    private val width = 120
    private val height = 240

    @Test
    fun rejectsStartupCoverAndBlackBackgrounds() {
        val cover = IntArray(width * height) { 0xFF1D2026.toInt() }
        val black = IntArray(width * height) { gray(0) }
        val nearBlack = IntArray(width * height) { i -> gray(3 + (i / 2) % 2) }

        assertFalse(passes(cover))
        assertFalse(passes(black))
        assertFalse(passes(nearBlack))
    }

    @Test
    fun acceptsAShadedRoomWithTextureOutsideTheModel() {
        val noise = Random(5727)
        val room = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            // Lit floorboards, a shadow and camera noise.
            val floor = if ((x + y / 3) % 24 < 12) 144 else 112
            val shadow = if (x + y < 150) 32 else 0
            gray(floor - shadow + noise.nextInt(-8, 9))
        }

        assertTrue(passes(room, ScreenRect(0.30f, 0.30f, 0.70f, 0.65f)))
    }

    @Test
    fun masksModelPixelsAndIgnoresBarsAndSmallControls() {
        val cover = IntArray(width * height) { 0xFF1D2026.toInt() }
        val model = ScreenRect(0.30f, 0.30f, 0.70f, 0.65f)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val inModel = x in 36 until 84 && y in 72 until 156
                val inBars = y < 48 || y >= 168
                val inControl = x in 8 until 20 && y in 58 until 78
                if (inModel || inBars || inControl) {
                    cover[y * width + x] = gray(if ((x / 4 + y / 4) % 2 == 0) 255 else 0)
                }
            }
        }

        assertTrue(passes(cover))
        assertFalse(passes(cover, model))
        assertNull(ReplayBackgroundTexture.measure(cover, width, height, ScreenRect.FULL))
    }

    private fun passes(pixels: IntArray, model: ScreenRect? = null): Boolean =
        ReplayBackgroundTexture.passes(ReplayBackgroundTexture.measure(pixels, width, height, model))

    private fun gray(value: Int): Int = 0xFF000000.toInt() or (value * 0x010101)
}
