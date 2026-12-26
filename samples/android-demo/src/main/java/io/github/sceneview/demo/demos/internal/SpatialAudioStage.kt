package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure geometry and multi-touch drag mechanics for
 * [io.github.sceneview.demo.demos.SpatialAudioDemo].
 *
 * Kept engine-free so ray-to-floor dragging, multi-finger cancellation and rotated-camera
 * dragging can be pinned on the JVM.
 */
internal object SpatialAudioStage {

    const val FLOOR_Y: Float = -0.18f
    const val EMITTER_Y: Float = 0.0f
    const val ORBIT_RADIUS: Float = 0.22f
    const val MAX_DRAG_RADIUS: Float = 0.30f
    const val QA_ORBIT_ANGLE_RAD: Float = 1.05f

    /** Position on the circular studio orbit for [angleRad]. */
    fun orbitPosition(angleRad: Float, radius: Float = ORBIT_RADIUS): Position =
        Position(
            x = cos(angleRad) * radius,
            y = EMITTER_Y,
            z = sin(angleRad) * radius,
        )

    /**
     * Projects a screen ray `(rayOrigin, rayDirection)` onto the horizontal plane `y = planeY`
     * and clamps it within [maxRadius] of the stage centre so the dragged acoustic beacon cannot
     * vanish past the room bounds. Returns `null` when the ray points away from or parallel to
     * the floor plane.
     */
    fun projectRayToStageFloor(
        rayOrigin: Position,
        rayDirection: Direction,
        planeY: Float = FLOOR_Y,
        maxRadius: Float = MAX_DRAG_RADIUS,
    ): Position? {
        if (rayDirection.y >= -1e-4f && rayOrigin.y > planeY) return null
        if (rayDirection.y <= 1e-4f && rayOrigin.y < planeY) return null
        val denom = rayDirection.y
        if (kotlin.math.abs(denom) < 1e-5f) return null
        val t = (planeY - rayOrigin.y) / denom
        if (t <= 0f) return null
        val rawX = rayOrigin.x + rayDirection.x * t
        val rawZ = rayOrigin.z + rayDirection.z * t
        val distance = hypot(rawX, rawZ)
        return if (distance > maxRadius && distance > 1e-6f) {
            val scale = maxRadius / distance
            Position(x = rawX * scale, y = EMITTER_Y, z = rawZ * scale)
        } else {
            Position(x = rawX, y = EMITTER_Y, z = rawZ)
        }
    }
}

/**
 * Multi-touch guard for dragging the spatial audio beacon directly in 3D: a second finger
 * (`ACTION_POINTER_DOWN`) or `ACTION_CANCEL` ends the drag cleanly until every finger lifts.
 */
internal class SpatialAudioDragSession {
    var dragging: Boolean = false
        private set
    private var waitForAllPointersUp: Boolean = false

    fun onStartDrag(): Boolean {
        waitForAllPointersUp = false
        dragging = true
        return true
    }

    fun canMove(pointerCount: Int): Boolean =
        dragging && !waitForAllPointersUp && pointerCount == 1

    fun onSecondaryOrCancel(): Boolean {
        val wasDragging = dragging
        dragging = false
        waitForAllPointersUp = true
        return wasDragging
    }

    fun onPrimaryUp(): Boolean {
        val wasDragging = dragging && !waitForAllPointersUp
        dragging = false
        waitForAllPointersUp = false
        return wasDragging
    }
}
