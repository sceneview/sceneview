package io.github.sceneview.demo.demos.internal

import io.github.sceneview.Aabb
import io.github.sceneview.demo.DEMO_FRAMING_FILL
import io.github.sceneview.fitDistanceForBounds
import io.github.sceneview.math.Position

/**
 * The framing of [io.github.sceneview.demo.demos.AnimationPhysicsDemo]: a subject that beats its wings
 * while the camera goes round it. Engine-free, so `AnimationStageTest` can turn all the way round it.
 */
internal object AnimationStage {

    /** Low heroic look-down: shows open wings soaring upward while keeping the ground shadow visible. */
    const val ELEVATION_DEGREES = 11f

    /**
     * [fill][orbitRadius] for a subject whose wings beat. The box it moves in, turned all the way round,
     * is a drum that it never fills: no feather ever reaches a corner. Fitted at 1.2 times the frame,
     * that drum leaves the farthest wing tip just inside the edge.
     */
    const val WINGED_FILL = 1.2f

    /**
     * The box a subject moves in once it stands on the stage: its feet at rest on y = 0, centered on the
     * vertical axis, its longest side [units] long. Null for a model without a size.
     *
     * @param rest The model's box at rest, in its own space.
     * @param motion The box of every pose of its clips, in the same space.
     */
    fun stageBounds(rest: Aabb, motion: Aabb, units: Float): Aabb? {
        val longest = maxOf(rest.extents.x, rest.extents.y, rest.extents.z)
        if (!(longest > 0f) || motion.isEmpty) return null
        val scale = units / longest
        val feet = Position(rest.center.x, rest.min.y, rest.center.z)
        return Aabb(center = (motion.center - feet) * scale, halfExtent = motion.halfExtent * scale)
    }

    /**
     * How far from the vertical axis the camera turns to keep [subject] in a free area of this [aspect]
     * (width over height), from every side: the width that counts is the one of its widest profile.
     */
    fun orbitRadius(subject: Aabb, aspect: Float, fill: Float = DEMO_FRAMING_FILL): Float = fitDistanceForBounds(
        bounds = subject,
        verticalFovDegrees = DemoMath.DEFAULT_FOV_DEGREES.toDouble(),
        aspect = aspect.toDouble(),
        // No margin here: a padding cannot be negative, and [fill] may go past the frame.
        padding = 0f,
        elevationDegrees = ELEVATION_DEGREES.toDouble(),
        azimuthInvariant = true,
    ) / fill
}
