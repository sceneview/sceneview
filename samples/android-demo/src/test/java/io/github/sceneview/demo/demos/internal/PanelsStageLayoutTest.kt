package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** Pure-JVM geometry and layout invariants for the Panels & Media studio showcase. */
class PanelsStageLayoutTest {
    private val layout = PanelsStageLayout
    private val epsilon = 1e-4f

    @Test
    fun `pedestal and rear stand feet rest flush at y zero in both portrait and landscape`() {
        assertEquals(0f, layout.pedestalOrigin(strip = false).y, epsilon)
        assertEquals(0f, layout.pedestalOrigin(strip = true).y, epsilon)
        assertEquals(layout.PEDESTAL_HEIGHT + layout.TURNTABLE_HEIGHT, layout.HERO_BASE_Y, epsilon)
        assertTrue(layout.PEDESTAL_RADIUS > layout.TURNTABLE_RADIUS)

        val portraitStand = layout.standSpec(strip = false)
        assertEquals(2, portraitStand.posts.size)
        assertTrue(portraitStand.posts.all { it.basePosition.y == 0f && it.height > 0f })
        assertTrue(portraitStand.railCenter != null)

        // Landscape keeps each panel anchored to a floor stanchion so nothing floats mid-air.
        val landscapeStand = layout.standSpec(strip = true)
        assertEquals(2, landscapeStand.posts.size)
        assertTrue(landscapeStand.posts.all { it.basePosition.y == 0f && it.height > 0f })
        assertNull(landscapeStand.railCenter)
    }

    @Test
    fun `mixer glTF part names map cleanly to material regions`() {
        assertEquals(MixerPart.Body, MixerPart.fromGltfName("polySurface8_SSP_304254:Metallic_SSP_304254_0"))
        assertEquals(MixerPart.Body, MixerPart.fromGltfName(null))
        assertEquals(MixerPart.Bowl, MixerPart.fromGltfName("shiny_SSP_581268:Aluminum_SSP_581268_0"))
        assertEquals(MixerPart.Controls, MixerPart.fromGltfName("black_aiStandardSurface5_0"))
        assertEquals(MixerPart.Controls, MixerPart.fromGltfName("typeMesh1_aiStandardSurface4_0"))
        assertEquals(MixerPart.Controls, MixerPart.fromGltfName("cable_geo_aiStandardSurface5_0"))
    }

    @Test
    fun `portrait display rail aligns image and video above mixer beside foreground card`() {
        val gallery = layout.showcase(strip = false)
        assertEquals(2, gallery.size)
        val image = gallery[0]
        val video = gallery[1]
        val stand = layout.standSpec(strip = false)
        val card = layout.cardAnchor(strip = false)
        val azRad = Math.toRadians(layout.STAGE_AZIMUTH_DEGREES.toDouble())
        val camRight = Position(cos(azRad).toFloat(), 0f, -sin(azRad).toFloat())
        val camBack = Position(sin(azRad).toFloat(), 0f, cos(azRad).toFloat())
        fun xScreen(p: Position) = p.x * camRight.x + p.z * camRight.z
        fun zDepth(p: Position) = p.x * camBack.x + p.z * camBack.z

        // Matching height, gentle dihedral, and tie bar tucked cleanly behind the lower bezel.
        assertEquals(image.position.y, video.position.y, epsilon)
        assertTrue(stand.railCenter!!.y < image.position.y)
        assertTrue(kotlin.math.abs(image.yawDegrees - video.yawDegrees) <= 10f)

        // Side-by-side separation without touching.
        val imageRight = xScreen(image.position) + layout.frameSize(image.size).x / 2f
        val videoLeft = xScreen(video.position) - layout.frameSize(video.size).x / 2f
        assertTrue(videoLeft > imageRight)

        // Panels clear the mixer crown below, and card stays clear to the right and behind hero front.
        val mixerTop = layout.HERO_BASE_Y + layout.HERO_SCALE_TO_UNITS * 0.903f
        assertTrue(image.position.y - layout.frameSize(image.size).y / 2f > mixerTop)
        assertTrue(
            xScreen(card) - layout.VIEW_CARD_METERS.x / 2f >
                xScreen(layout.pedestalOrigin(strip = false)) + layout.PEDESTAL_RADIUS - 0.06f,
        )
        assertTrue(zDepth(card) < zDepth(layout.pedestalOrigin(strip = false)))
    }

    @Test
    fun `landscape strip fans artwork, hero, and card side by side with grounded posts`() {
        val gallery = layout.showcase(strip = true)
        val stand = layout.standSpec(strip = true)
        assertEquals(2, gallery.size)
        val azRad = Math.toRadians(layout.STAGE_AZIMUTH_DEGREES.toDouble())
        val camRight = Position(cos(azRad).toFloat(), 0f, -sin(azRad).toFloat())
        fun xScreen(p: Position) = p.x * camRight.x + p.z * camRight.z

        assertTrue(xScreen(gallery[0].position) < xScreen(layout.pedestalOrigin(strip = true)))
        assertTrue(
            xScreen(layout.cardAnchor(strip = true)) - layout.VIEW_CARD_METERS.x / 2f >
                xScreen(layout.pedestalOrigin(strip = true)) + layout.PEDESTAL_RADIUS,
        )
        gallery.zip(stand.posts).forEach { (panel, post) ->
            assertEquals(panel.position.y, post.height, epsilon)
        }
    }

    @Test
    fun `cardScale delivers uniform world width across screen densities`() {
        val low = layout.cardScale(layout.VIEW_CARD_METERS.x, layout.CARD_WIDTH_DP, density = 2.0f)
        val high = layout.cardScale(layout.VIEW_CARD_METERS.x, layout.CARD_WIDTH_DP, density = 3.5f)
        assertEquals(layout.VIEW_CARD_METERS.x, (layout.CARD_WIDTH_DP * 2.0f / layout.VIEW_PIXELS_PER_UNIT) * low, epsilon)
        assertEquals(layout.VIEW_CARD_METERS.x, (layout.CARD_WIDTH_DP * 3.5f / layout.VIEW_PIXELS_PER_UNIT) * high, epsilon)
    }

    @Test
    fun `screen parallel target preserves card-to-camera parallax without allocation`() {
        val card = Position(0.4f, 0.3f, 0.2f)
        val cam = Position(1.4f, 1.0f, 2.5f)
        val focus = Position(0f, 0.5f, 0f)
        val out = Position()
        val returned = layout.writeScreenParallelTarget(card, cam, focus, out)
        assertTrue(returned === out)
        assertEquals(card.x + (cam.x - focus.x), out.x, epsilon)
        assertEquals(card.y + (cam.y - focus.y), out.y, epsilon)
        assertEquals(card.z + (cam.z - focus.z), out.z, epsilon)
    }

    @Test
    fun `turntable spin wraps angles cleanly across +/-180 degrees`() {
        assertEquals(42f, layout.nextTurntableYaw(42f, 0L), 0f)
        assertEquals(42f, layout.nextTurntableYaw(42f, -1L), 0f)
        assertEquals(18f, layout.nextTurntableYaw(0f, 1_000_000_000L), epsilon)
        assertEquals(-172f, layout.nextTurntableYaw(170f, 1_000_000_000L), epsilon)
    }
}
