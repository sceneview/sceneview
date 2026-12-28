package io.github.sceneview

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
        leavesCamera: Boolean = true,
        orbit: Boolean = true,
    ) = resolveStage(stage, surfaceType, isOpaque, leavesCamera, orbit)

    private val studio = StagePlan(
        SurfaceType.TextureSurface, isOpaque = false, seeThrough = true, groundShadow = true, framing = true
    )
    private val opaque = studio.copy(surfaceType = SurfaceType.Surface, isOpaque = true, seeThrough = false)
    private val none = opaque.copy(groundShadow = false, framing = false)

    @Test
    fun `a call with no arguments is staged on a see-through TextureView`() {
        assertEquals(studio, plan())
    }

    @Test
    fun `SceneStage None is the rendering before stages`() {
        assertEquals(none, plan(stage = SceneStage.None))
        assertEquals(none, plan(stage = SceneStage.None, leavesCamera = false))
        assertEquals(none, plan(stage = SceneStage.None, isOpaque = true))
    }

    @Test
    fun `a camera of the caller's replaces the framing alone`() {
        assertEquals(studio.copy(framing = false), plan(leavesCamera = false))
    }

    @Test
    fun onlyAnUnplacedDefaultOrbitCanFrameAModelWithoutAStage() {
        fun front(untouched: Boolean = true, orbit: Boolean = true, center: Boolean = true) =
            resolveStage(SceneStage.None, null, null, untouched, orbit, center).front
        assertTrue(front())
        assertFalse(front(untouched = false))
        assertFalse(front(orbit = false))
        assertFalse(front(center = false))
        assertTrue(shapePadding(100f) < shapePadding(400f))
        assertTrue(shapePadding(400f) < stagePadding(400f))
    }

    @Test
    fun `a scene nobody can turn is framed too`() {
        assertEquals(studio.copy(orbit = false), plan(orbit = false))
    }

    @Test
    fun `an opaque background replaces the see-through one alone`() {
        assertEquals(opaque, plan(isOpaque = true))
        assertEquals(opaque, plan(surfaceType = SurfaceType.Surface))
        assertEquals(opaque.copy(surfaceType = SurfaceType.TextureSurface),
            plan(isOpaque = true, surfaceType = SurfaceType.TextureSurface))
    }

    @Test
    fun `asking for a see-through scene leaves the stage and the surface as they are`() {
        assertEquals(studio, plan(isOpaque = false))
        assertEquals(none.copy(isOpaque = false), plan(stage = SceneStage.None, isOpaque = false))
        assertEquals(studio.copy(surfaceType = SurfaceType.Surface),
            plan(surfaceType = SurfaceType.Surface, isOpaque = false))
    }

    @Test
    fun `each part of the stage switches off alone`() {
        assertEquals(opaque, plan(stage = SceneStage(transparentBackground = false)))
        assertEquals(studio.copy(groundShadow = false), plan(stage = SceneStage(groundShadow = false)))
        assertEquals(studio.copy(framing = false), plan(stage = SceneStage(framing = false)))
        assertEquals(SceneStage.None, SceneStage(false, false, false))
        assertEquals(SceneStage.Studio, SceneStage())
        assertFalse(SceneStage(darkBackground = true) == SceneStage.Studio)
        assertEquals(SceneStage(darkBackground = true), SceneStage(darkBackground = true))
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
        // Past the shadow (0.85 radii) and before the edge: light only.
        val x = centre + (centre * 0.86f).toInt()
        val pixel = pixels[centre * side + x]
        assertTrue("alpha of $pixel", pixel ushr 24 in 1..(StageLook.glowOnDark * 255f).toInt())
        assertEquals(0xFFFFFF, pixel and 0xFFFFFF)
        // Under the content the shadow wins.
        val middle = pixels[centre * side + centre]
        assertTrue(middle ushr 24 >= (StageLook.shadowIntensityOnDark * 255f).toInt())
        assertTrue(middle and 0xFF < 0x40)
    }

    // More cells than the picture has pixels under them, as the capture has.
    private val map = 64
    private val side = 96

    /** A silhouette map with a surface at [height] over the cells [cells] says are covered. */
    private fun silhouette(
        height: Float = 0f, lift: Float = 0f, dark: Boolean = false,
        cells: (u: Int, v: Int) -> Boolean,
    ): IntArray {
        val heights = FloatArray(map * map) { index ->
            if (cells(index % map, index / map)) height else Float.POSITIVE_INFINITY
        }
        // A square footprint: the map covers the middle 1 / glowReach of the picture.
        return stageSilhouettePixels(
            side, dark = dark, heights = heights, mapSide = map,
            boxU = 1f / StageLook.glowReach, boxV = 1f / StageLook.glowReach,
            quadU = StageLook.glowReach, quadV = StageLook.glowReach, lift = lift,
        )
    }

    private fun IntArray.alpha(column: Int, row: Int) = this[row * side + column] ushr 24

    @Test
    fun `a solid object's shadow is black, darkest under it and gone before the picture's edge`() {
        val pixels = silhouette { _, _ -> true }
        assertTrue(pixels.all { it and 0xFFFFFF == 0 })
        assertEquals((StageShadowLook.peakOnLight * 255f + 0.5f).toInt(), pixels.alpha(side / 2, side / 2))
        for (i in 0 until side) {
            assertEquals(0, pixels.alpha(i, 0))
            assertEquals(0, pixels.alpha(i, side - 1))
            assertEquals(0, pixels.alpha(0, i))
            assertEquals(0, pixels.alpha(side - 1, i))
        }
    }

    @Test
    fun `the shadow lies under the part of the footprint that holds something`() {
        // The map's first rows are the near (+Z) side, its first columns the -X side.
        val pixels = silhouette { u, v -> u >= map * 3 / 4 && v >= map * 3 / 4 }
        val near = side / 2 + side / 5
        val far = side / 2 - side / 5
        // +X and -Z: the last columns of the picture, its first rows.
        assertTrue(pixels.alpha(near, far) > 60)
        assertEquals(0, pixels.alpha(far, far))
        assertEquals(0, pixels.alpha(near, near))
        assertTrue(pixels.alpha(side / 2, side / 2) <= 4)
    }

    @Test
    fun `a wire casts a line, not the pool of a solid`() {
        val wire = silhouette { u, _ -> u / 2 == map / 4 }
        val solid = silhouette { _, _ -> true }
        val middle = side / 2
        assertTrue(wire.alpha(middle, middle) in 32..(solid.alpha(middle, middle) * 2 / 3))
        // A fifth of the footprint to its side almost nothing of it remains.
        assertTrue(wire.alpha(middle + side / 5, middle) <= 4)
    }

    @Test
    fun `what is held above the ground casts a paler shadow`() {
        val resting = silhouette { _, _ -> true }
        val raisedByHeight = silhouette(height = 2f) { _, _ -> true }
        val raisedByLift = silhouette(lift = 2f) { _, _ -> true }
        val middle = side / 2
        assertTrue(raisedByHeight.alpha(middle, middle) < resting.alpha(middle, middle) / 2)
        assertTrue(raisedByHeight.alpha(middle, middle) > 0)
        assertEquals(raisedByHeight.alpha(middle, middle), raisedByLift.alpha(middle, middle))
    }

    @Test
    fun `on a dark app a silhouette carves deep contact out of a soft studio floor pool`() {
        val pixels = silhouette(dark = true) { u, v -> u in map / 3..(map * 2 / 3) && v in map / 3..(map * 2 / 3) }
        val middle = side / 2
        val rim = side / 2 + side / 4
        val middleGrey = pixels[middle * side + middle] and 0xFF
        val rimGrey = pixels[middle * side + rim] and 0xFF
        // Contact center is deeply shaded; surrounding studio floor carries a subtle bright pool.
        assertTrue(pixels.alpha(middle, middle) > 160)
        // Under the object the light is gone: what is left of the picture there is black.
        assertTrue("expected dark contact grey, got $middleGrey", middleGrey < 0x30)
        assertTrue("expected rim ($rimGrey) brighter than contact ($middleGrey)", rimGrey > middleGrey)
    }
}
