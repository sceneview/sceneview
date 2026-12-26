package io.github.sceneview

import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class SceneStageTest {

    private fun plan(
        stage: SceneStage = SceneStage.Studio,
        surfaceType: SurfaceType? = null,
        isOpaque: Boolean? = null,
        environment: Boolean = true,
        lights: Boolean = true,
        camera: Boolean = true,
    ) = resolveStage(stage, surfaceType, isOpaque, environment, lights, camera)

    private val before = StagePlan(SurfaceType.Surface, isOpaque = true, groundShadow = false, framing = false)

    @Test
    fun `a call with no arguments is staged on a see-through TextureView`() {
        assertEquals(
            StagePlan(SurfaceType.TextureSurface, isOpaque = false, groundShadow = true, framing = true),
            plan()
        )
    }

    @Test
    fun `SceneStage None is the rendering before stages`() {
        assertEquals(before, plan(stage = SceneStage.None))
        assertFalse(before.isActive)
    }

    @Test
    fun `a background, a light or a camera of the caller's keeps the call as it was`() {
        assertEquals(before, plan(environment = false))
        assertEquals(before, plan(lights = false))
        assertEquals(before, plan(camera = false))
        assertEquals(before, plan(isOpaque = true))
        assertEquals(before.copy(isOpaque = false), plan(isOpaque = false))
        assertEquals(
            before.copy(surfaceType = SurfaceType.TextureSurface, isOpaque = false),
            plan(surfaceType = SurfaceType.TextureSurface, isOpaque = false)
        )
    }

    @Test
    fun `an explicit SurfaceView stays opaque, the rest of the stage applies`() {
        assertEquals(
            StagePlan(SurfaceType.Surface, isOpaque = true, groundShadow = true, framing = true),
            plan(surfaceType = SurfaceType.Surface)
        )
    }

    @Test
    fun `each part of the stage switches off alone`() {
        assertEquals(
            StagePlan(SurfaceType.Surface, isOpaque = true, groundShadow = true, framing = true),
            plan(stage = SceneStage(transparentBackground = false))
        )
        assertFalse(plan(stage = SceneStage(groundShadow = false)).groundShadow)
        assertFalse(plan(stage = SceneStage(framing = false)).framing)
        assertEquals(SceneStage.None, SceneStage(false, false, false))
        assertEquals(SceneStage.Studio, SceneStage())
    }

    @Test
    fun `a thumbnail is filled more than a full screen, and framed for the side it shows`() {
        assertEquals(0.78f, stageFill(72f))
        assertEquals(0.72f, stageFill(200f))
        assertEquals(0.72f, stageFill(411f))
        assertEquals(1f / 0.72f - 1f, stagePadding(411f), 1e-6f)
        assertEquals(0f, stageOrbitSlack(72f))
        assertTrue(stageOrbitSlack(200f) < stageOrbitSlack(411f))
        assertTrue(stageOrbitSlack(411f) <= 1f)
    }

    @Test
    fun `the camera stands right of the front and above, looking at the content`() {
        val direction = stageViewDirection(azimuthDegrees = 28f, elevationDegrees = 18f)
        assertEquals(1f, hypot(hypot(direction.x, direction.y), direction.z), 1e-5f)
        // The eye is at −direction.
        assertTrue(-direction.x > 0f && -direction.y > 0f && -direction.z > 0f)
        assertEquals(28.0, Math.toDegrees(atan2(-direction.x, -direction.z).toDouble()), 1e-3)
        assertEquals(
            18.0,
            Math.toDegrees(atan2(-direction.y, hypot(direction.x, direction.z)).toDouble()),
            1e-3
        )
    }

    @Test
    fun `the ground is a shadow that fades to nothing before its edge`() {
        val side = 64
        val pixels = stageGroundPixels(side, dark = false)
        fun alpha(x: Int, y: Int) = pixels[y * side + x] ushr 24
        val centre = side / 2
        assertEquals((StageLook.shadowIntensityOnLight * 255f + 0.5f).toInt(), alpha(centre, centre))
        // Black, whatever its strength.
        assertTrue(pixels.all { it and 0xFFFFFF == 0 })
        // Nothing on the border, so the quad has no edge to show.
        for (i in 0 until side) {
            assertEquals(0, alpha(i, 0))
            assertEquals(0, alpha(i, side - 1))
            assertEquals(0, alpha(0, i))
            assertEquals(0, alpha(side - 1, i))
        }
        // Fading from the centre out, never back up.
        for (x in centre until side - 1) assertTrue(alpha(x, centre) >= alpha(x + 1, centre))
    }

    @Test
    fun `on a dark app the ground carries a faint light around the shadow`() {
        val side = 64
        val pixels = stageGroundPixels(side, dark = true)
        val centre = side / 2
        // Past the shadow (1.45 radii of 1.8) and before the edge: light only.
        val x = centre + (centre * 1.5f / 1.8f).toInt()
        val pixel = pixels[centre * side + x]
        assertTrue("alpha of $pixel", pixel ushr 24 in 1..(0.065f * 255f).toInt())
        assertEquals(0xFFFFFF, pixel and 0xFFFFFF)
        // Under the content the shadow wins.
        val middle = pixels[centre * side + centre]
        assertTrue(middle ushr 24 >= (StageLook.shadowIntensityOnDark * 255f).toInt())
        assertTrue(middle and 0xFF < 0x40)
    }

    @Test
    fun `the ground lies under what stands, not under what overhangs`() {
        val foot = Aabb(center = Position(1f, 0.05f, 0f), halfExtent = Position(0.2f, 0.05f, 0.2f))
        val pole = Aabb(center = Position(1f, 1f, 0f), halfExtent = Position(0.02f, 1f, 0.02f))
        val shade = Aabb(center = Position(0f, 1.8f, 0f), halfExtent = Position(0.4f, 0.2f, 0.4f))
        val lamp = listOf(foot, pole, shade).union()
        val standing = standingFootprint(listOf(foot, pole, shade), lamp)
        assertEquals(1f, standing.center.x, 1e-5f)
        assertEquals(0.2f, standing.halfExtent.x, 1e-5f)
        // One mesh, or parts that do not add up to the framed bounds: the whole footprint.
        assertEquals(lamp, standingFootprint(listOf(lamp), lamp))
        val elsewhere = Aabb(center = Position(9f, 9f, 9f), halfExtent = Position(1f, 1f, 1f))
        assertEquals(lamp, standingFootprint(listOf(foot, elsewhere), lamp))
    }
}
