package io.github.sceneview

import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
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
    fun `a thumbnail is filled more than a full screen`() {
        assertEquals(0.80f, stageFill(72f))
        assertEquals(0.74f, stageFill(200f))
        assertEquals(0.68f, stageFill(411f))
        assertEquals(1f / 0.68f - 1f, stagePadding(411f), 1e-6f)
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
    fun `the ground holds the footprint and the whole throw of the shadow`() {
        val tall = Aabb(center = Position(0f, 1f, 0f), halfExtent = Position(0.1f, 1f, 0.1f))
        val side = stageGroundSide(tall, keyElevationDegrees = 45f, softness = 0f)
        // At 45° a 2 m pole throws a 2 m shadow from its foot.
        assertTrue("side $side", side / 2f > 2f + 0.1f)
        val flat = Aabb(center = Position(0f, 0f, 0f), halfExtent = Position(1f, 0.01f, 1f))
        val flatSide = stageGroundSide(flat, keyElevationDegrees = 54f, softness = 0.05f)
        assertTrue("side $flatSide", flatSide > 2f * 1.41f && abs(flatSide) < 8f)
    }
}
