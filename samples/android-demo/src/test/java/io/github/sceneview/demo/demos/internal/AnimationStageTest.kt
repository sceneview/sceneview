package io.github.sceneview.demo.demos.internal

import io.github.sceneview.Aabb
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/** The turntable of the Animation demo, seen from every side and at every beat of the wings. */
class AnimationStageTest {

    /** `phoenix_bird.glb` at rest, then over its whole clip, its longest side one unit long. */
    private val rest = box(Position(-0.5f, 0f, -0.274f), Position(0.5f, 0.759f, 0.274f))
    private val motion = box(Position(-0.55f, -0.327f, -0.644f), Position(0.575f, 0.784f, 0.602f))

    /** The farthest its feathers go on each side, measured on the vertices over a hundred poses. */
    private val feathers = listOf(
        Position(0.28f, 0.22f, -0.66f), Position(0.33f, 0.31f, 0.61f), Position(0.38f, 0.12f, 0.56f),
        Position(0.58f, 0.33f, -0.02f), Position(-0.55f, 0.15f, 0.02f), Position(-0.52f, 0.23f, -0.02f),
        Position(0.20f, 0.76f, 0.11f), Position(0.25f, -0.33f, 0.06f),
    )

    private fun box(min: Position, max: Position) = Aabb(center = (min + max) * 0.5f, halfExtent = (max - min) * 0.5f)

    /** How close to the edge of the free area the feathers come in a full turn: 1 is the edge. */
    private fun reach(aspect: Float): Float {
        val subject = checkNotNull(AnimationStage.stageBounds(rest, motion, units = 1f))
        val radius = AnimationStage.orbitRadius(subject, aspect, AnimationStage.WINGED_FILL)
        val elevation = Math.toRadians(AnimationStage.ELEVATION_DEGREES.toDouble()).toFloat()
        val distance = radius / cos(elevation)
        val tanY = tan(Math.toRadians(DemoMath.DEFAULT_FOV_DEGREES / 2.0)).toFloat()
        return (0 until 360 step 5).maxOf { degrees ->
            val yaw = Math.toRadians(degrees.toDouble()).toFloat()
            feathers.maxOf { feather ->
                // The camera turns around the vertical axis, aimed at the middle of the box.
                val p = feather - Position(0f, subject.center.y, 0f)
                val towards = p.x * sin(yaw) + p.z * cos(yaw)
                val right = p.x * cos(yaw) - p.z * sin(yaw)
                val up = p.y * cos(elevation) - towards * sin(elevation)
                val depth = distance - towards * cos(elevation) - p.y * sin(elevation)
                max(abs(right) / (depth * tanY * aspect), abs(up) / (depth * tanY))
            }
        }
    }

    @Test
    fun `no wing leaves the frame in a full turn, upright or sideways`() {
        for (aspect in listOf(0.45f, 0.55f, 0.7f, 0.8f, 1f, 1.6f, 2.5f, 3.2f)) {
            val reach = reach(aspect)
            assertTrue("a wing leaves the frame at aspect $aspect: $reach", reach < 1f)
        }
    }

    @Test
    fun `the bird still fills an upright phone`() {
        for (aspect in listOf(0.45f, 0.55f, 0.7f, 0.8f)) {
            val reach = reach(aspect)
            assertTrue("the bird is lost in the frame at aspect $aspect: $reach", reach > 0.9f)
        }
    }

    @Test
    fun `a subject stands on the floor whatever the units and the pivot of its file`() {
        // The same bird exported in centimeters, away from the origin of its file.
        val pivot = Position(120f, -30f, 45f)
        fun exported(box: Aabb) = Aabb(center = box.center * 100f + pivot, halfExtent = box.halfExtent * 100f)
        val placed = checkNotNull(AnimationStage.stageBounds(exported(rest), exported(motion), units = 1f))
        assertEquals(motion.min.y, placed.min.y, 1e-3f)
        assertEquals(motion.max.y, placed.max.y, 1e-3f)
        assertEquals(motion.center.x, placed.center.x, 1e-3f)
        assertEquals(motion.center.z, placed.center.z, 1e-3f)
    }

    @Test
    fun `a model without a size has no bounds`() {
        assertNull(AnimationStage.stageBounds(Aabb(), motion, units = 1f))
        assertNull(AnimationStage.stageBounds(rest, Aabb(), units = 1f))
    }
}
