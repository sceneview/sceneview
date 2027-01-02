package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.random.Random

/** The pixels a cloud will blend, known before the first frame ([SplatViewpoint]). */
class SplatViewpointTest {

    private val identity = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    /** A 90° camera on a 1000 x 1000 viewport: at a distance of 1, one unit is 500 pixels. */
    private fun camera(viewFromModel: FloatArray = identity) =
        SplatViewpoint().also { it.set(viewFromModel, 1f, 1f, 1000, 1000) }

    private fun SplatViewpoint.pixels(cloud: SplatCloud, shown: BooleanArray? = null, reach: Float = 3f) =
        blendedPixels(cloud, shown, reach)

    private fun splat(x: Float, y: Float, z: Float, scale: Float = 0.01f, opacity: Float = 1f) = SplatCloud(
        1, floatArrayOf(x, y, z), floatArrayOf(scale, scale, scale / 10), floatArrayOf(0f, 0f, 0f, 1f),
        FloatArray(3), floatArrayOf(opacity),
    )

    @Test
    fun `a splat takes the square of six sigmas on screen`() {
        // 0.01 is 5 pixels at a distance of 1, 2.5 at 2.
        assertEquals(900.0, camera().pixels(splat(0f, 0f, -1f)), 0.1)
        assertEquals(225.0, camera().pixels(splat(0f, 0f, -2f)), 0.1)
        val faint = 4 * 2 * ln(255 * 0.05) * 25
        assertEquals("Its quad stops where it no longer shows", faint, camera().pixels(splat(0f, 0f, -1f, opacity = 0.05f)), 0.1)
    }

    @Test
    fun `what the frame does not show costs nothing`() {
        assertEquals("behind", 0.0, camera().pixels(splat(0f, 0f, 1f)), 0.0)
        assertEquals("left of the frame", 0.0, camera().pixels(splat(-1.1f, 0f, -1f)), 0.0)
        assertTrue("half in the frame", camera().pixels(splat(-1.02f, 0f, -1f)) > 0)
        assertEquals("invisible", 0.0, camera().pixels(splat(0f, 0f, -1f, opacity = 0f)), 0.0)
        assertEquals("not shown", 0.0, camera().pixels(splat(0f, 0f, -1f), BooleanArray(1)), 0.0)
        assertEquals("not a number", 0.0, camera().pixels(splat(Float.NaN, 0f, -1f)), 0.0)
    }

    @Test
    fun `moving the padded viewport changes which splats cost pixels`() {
        val camera = camera()
        val left = splat(-1.2f, 0f, -1f)
        val top = splat(0f, 0.9f, -1f)
        assertEquals(0.0, camera.pixels(left), 0.0)
        assertTrue(camera.pixels(top) > 0)
        assertTrue(camera.set(identity, 1f, 1f, 1000, 1000, offsetX = 0.5f, offsetY = 0.5f))
        assertTrue(camera.pixels(left) > 0)
        assertEquals(0.0, camera.pixels(top), 0.0)
        assertFalse(camera.set(identity, 1f, 1f, 1000, 1000, offsetX = 0.5f, offsetY = 0.5f))
    }

    @Test
    fun `a splat in the face of the camera takes the screen, not more`() {
        assertEquals(1e6, camera().pixels(splat(0f, 0f, -0.01f, scale = 1f)), 0.1)
    }

    @Test
    fun `the node's transform counts, size included`() {
        // Twice as large, then moved 2 away along the view.
        val placed = FloatArray(16) { if (it % 5 == 0) 2f else 0f }.also { it[15] = 1f; it[14] = -2f }
        assertEquals(900.0, camera(placed).pixels(splat(0f, 0f, 0f)), 0.1)
    }

    @Test
    fun `a splat whose size is not a number leaves the count alone`() {
        val broken = SplatCloud(
            2, floatArrayOf(0f, 0f, -1f, 0f, 0f, -1f), floatArrayOf(0.01f, 0.01f, 0f, Float.NaN, 0.01f, 0.01f),
            FloatArray(8), FloatArray(6), floatArrayOf(1f, 1f),
        )
        assertEquals(900.0, camera().pixels(broken), 0.1)
    }

    /** Splats of every size, at every depth, a tenth of them faint. */
    private fun scan(count: Int): SplatCloud {
        val random = Random(7)
        return SplatCloud(
            count,
            FloatArray(count * 3) { if (it % 3 == 2) -1f - random.nextFloat() else 2 * random.nextFloat() - 1 },
            FloatArray(count * 3) { exp(-5f + 1.5f * random.nextFloat()) },
            FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            FloatArray(count * 3),
            FloatArray(count) { if (it % 10 == 0) 0.02f else 0.9f },
        )
    }

    @Test
    fun `a scan is counted on a few of its splats`() {
        val cloud = scan(200_000)
        // The same count, a few thousand splats at a time.
        val part = SplatViewpoint.SAMPLED
        val all = (0 until cloud.count step part).sumOf { from ->
            camera().pixels(cloud.part(from, min(from + part, cloud.count)))
        }

        assertEquals(1.0, camera().pixels(cloud) / all, 0.05)
    }

    @Test
    fun `regular masks keeping roughly a third give stable cost estimates`() {
        for (count in listOf(5_000, 9_000, SplatViewpoint.SAMPLED * 4, 20_000)) {
            val cloud = scan(count).apply {
                for (i in positions.indices) positions[i] = if (i % 3 == 2) -1f else 0f
                scales.fill(0.01f)
                opacities.fill(1f)
            }
            val camera = camera()
            val whole = camera.pixels(cloud)
            for (period in 2..64) for (kept in 0 until period) {
                val size = (period + 2) / 3
                val mask = BooleanArray(count) { (it + kept) % period < size }
                val pixels = camera.pixels(cloud, mask)
                assertEquals("$count, $kept of $period", size / period.toDouble(), pixels / whole, 0.1)
                assertEquals(pixels, camera.pixels(cloud, mask), 0.0)
            }
        }
    }

    private fun SplatCloud.part(from: Int, to: Int) = SplatCloud(
        to - from, positions.copyOfRange(from * 3, to * 3), scales.copyOfRange(from * 3, to * 3),
        rotations.copyOfRange(from * 4, to * 4), colors.copyOfRange(from * 3, to * 3), opacities.copyOfRange(from, to),
    )

    @Test
    fun `a level whose filter keeps nothing blends nothing`() =
        assertEquals(0.0, camera().pixels(scan(0)), 0.0)

    @Test
    fun `the splats are cut just short enough for the budget`() {
        val cloud = scan(5_000)
        val camera = camera()
        val wanted = camera.pixels(cloud)

        fun reachFor(budget: Double) = camera.reachWithin(cloud, null, 3f, wanted, budget)

        assertEquals("Within the budget: untouched", 3f, reachFor(wanted), 0f)
        for (share in listOf(0.8, 0.5, 0.2, 0.05)) {
            val reach = reachFor(wanted * share)
            assertEquals("a share of $share", share, camera.pixels(cloud, reach = reach) / wanted, 0.02)
        }
        assertEquals("Never to nothing", SplatViewpoint.LEAST_REACH, reachFor(1.0), 0f)
    }

    @Test
    fun `closed surfaces have a price, and a limit`() {
        val cloud = scan(5_000)
        val camera = camera()
        assertEquals(camera.pixels(cloud, reach = SplatViewpoint.CLOSED_REACH), camera.closedPixels(cloud, null), 0.0)

        // A hundred times the pixels: the camera is in the middle of them.
        camera.set(identity, 1f, 1f, 10_000, 10_000)
        assertEquals(SplatViewpoint.CLOSED_PIXELS, camera.closedPixels(cloud, null), 0.0)
    }

    @Test
    fun `whatever moves on screen is counted again, and nothing else`() {
        val camera = camera()
        assertFalse("The same frame", camera.set(identity.copyOf(), 1f, 1f, 1000, 1000))
        assertTrue("The camera turned on the spot", camera.set(identity.copyOf().also { it[0] = 0.9f; it[2] = 0.4f }, 1f, 1f, 1000, 1000))
        assertTrue("It zoomed", camera.set(identity, 2f, 2f, 1000, 1000))
        assertTrue("The view was resized", camera.set(identity, 2f, 2f, 1000, 500))
        assertFalse(camera.set(identity, 2f, 2f, 1000, 500))
    }
}
