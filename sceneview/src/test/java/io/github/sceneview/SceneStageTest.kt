package io.github.sceneview

import io.github.sceneview.math.Size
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
        val thumbnail = StageSize.forSide(72f)
        val card = StageSize.forSide(200f)
        val large = StageSize.forSide(411f)
        assertEquals(0.78f, thumbnail.boxFill)
        assertEquals(0.72f, card.boxFill)
        assertEquals(0.72f, large.boxFill)
        assertEquals(0f, thumbnail.orbitSlack)
        assertTrue(card.orbitSlack < large.orbitSlack)
        assertTrue(large.orbitSlack <= 1f)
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
    fun `the first ellipse grounds a resting object and stays faint forty centimeters up at any scale`() {
        for (scale in listOf(0.001f, 1f, 1000f)) {
            val half = Size(0.051f, 0.006f, 0.051f) * scale
            for (dark in listOf(false, true)) {
                val center = stageEllipsePixel(0f, dark) ushr 24
                assertTrue(center * stageEllipseWeight(0f, half) > 80f)
                assertTrue(center * stageEllipseWeight(0.4f * scale, half) in 1f..7f)
            }
        }
        // The narrow axis of a long object and its height are not its footprint.
        assertEquals(2f, stageFootprint(0.02f, 2f, 5f), 0f)
        assertEquals(2f, stageFootprint(2f, 0.02f, 5f), 0f)
    }

    @Test
    fun `lifting the previous picture is continuous and never brightens the floor glow`() {
        for (baked in listOf(0f, 0.03f, 0.2f, 1f)) {
            assertEquals(1f, stageShadowWeight(0f, baked), 0f)
            assertEquals(1f, stageShadowWeight(baked, baked), 0f)
            var previous = 1f
            for (step in 1..1000) {
                val weight = stageShadowWeight(step / 1000f, baked)
                assertTrue("lift $step from $baked", weight in 0f..previous)
                assertTrue(previous - weight < 0.04f)
                previous = weight
            }
        }
        assertTrue(stageShadowWeight(StageShadowLook.contactHeight) < 0.4f)
    }

    @Test
    fun `a material swap keeps the silhouette but still needs a fresh capture`() {
        val captured = StageShadowSignature(geometry = 1, materials = 3)
        val swap = captured.measured(geometry = 1, materials = 4, now = 100L)
        assertTrue(swap.carries(captured))
        val ready = 100L + StageShadowLook.stillMillis
        assertFalse(swap.needsCapture(captured, ready - 1))
        val next = swap.measured(geometry = 1, materials = 4, now = ready)
        assertTrue(next.needsCapture(captured, ready))
        assertFalse(next.needsCapture(swap, ready))
    }

    @Test
    fun `new materials every frame keep the last shadow and postpone capture until the last swap`() {
        val captured = StageShadowSignature(geometry = 1, materials = 0)
        var current = captured
        for (frame in 1..100) {
            val now = frame * 16L
            current = current.measured(geometry = 1, materials = frame, now = now)
            assertTrue(current.carries(captured))
            assertFalse(current.needsCapture(captured, now + 16L))
            assertFalse(current.needsCapture(null, now + 16L))
        }
        val ready = 1600L + StageShadowLook.stillMillis
        assertTrue(current.needsCapture(captured, ready))
        assertTrue(current.needsCapture(null, ready))
    }

    @Test
    fun `a failed refresh drops the old outline and retries only after another change`() {
        val captured = StageShadowSignature(geometry = 1, materials = 1)
        val clear = captured.measured(geometry = 1, materials = 2, now = 1L)
        clear.failed = true
        assertFalse(clear.carries(captured))
        assertFalse(clear.needsCapture(null, now = 1000L))
        val retry = clear.measured(geometry = 1, materials = 3, now = 1000L)
        assertTrue(retry.needsCapture(null, now = 2000L))

        val replacement = captured.measured(geometry = 2, materials = 1, now = 3L)
        assertFalse(replacement.carries(captured))
        assertTrue(replacement.needsCapture(null, now = 1000L))
    }

    @Test
    fun `the ellipse blends into the silhouette without a blank frame or overshoot`() {
        val duration = StageShadowLook.fadeNanos
        assertEquals(0f, stageShadowFade(0L), 0f)
        assertEquals(0.5f, stageShadowFade(duration / 2), 1e-6f)
        assertEquals(1f, stageShadowFade(duration * 2), 0f)
        for (gap in listOf(0f, 0.03f, 0.7f)) {
            // The object has turned since capture. The ellipse still uses the current box.
            val half = Size(0.4f, 0.3f, 0.2f)
            val ellipse = stageEllipseWeight(gap, half)
            val lift = gap / 1f // The box was one meter wide at capture.
            assertEquals(ellipse, stagePreviousWeight(0f, null, lift, gap, half), 0f)
            assertEquals(stageShadowWeight(lift), stagePreviousWeight(0f, 0f, lift, gap, half), 0f)
            var previous = 0f
            for (frame in 0..60) {
                val fade = stageShadowFade(duration * frame / 60)
                assertTrue(fade in previous..1f)
                val old = stagePreviousWeight(fade, null, lift, gap, half)
                val new = fade * stageShadowWeight(lift, lift)
                assertEquals((1f - fade) * ellipse, old, 1e-6f)
                assertTrue(old + new > 0f && old + new <= 1f)
                previous = fade
            }
        }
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
