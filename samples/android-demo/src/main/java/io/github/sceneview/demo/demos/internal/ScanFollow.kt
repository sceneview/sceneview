package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * What a view of the scan needs to follow the phone: the way it faces, so the way ahead is the top
 * of the screen, and the point of the scanned cloud a drag orbits.
 */
object ScanFollow {
    /**
     * The least horizontal share of the phone's forward axis that still gives a heading:
     * under it (pointing within ~80° of straight up or down) the last heading holds, since
     * the yaw of a phone looking at the floor is noise.
     */
    const val MIN_HORIZONTAL = 0.17f

    /**
     * The heading of [camera], in the [OrbitPose.azimuthDegrees] convention: the azimuth at
     * which an [OrbitPose] looks the way the phone does. The phone looks down its local −Z;
     * an orbit camera at azimuth `a` looks along `(−sin a, ·, −cos a)`. [previous] comes
     * back when the phone points too close to vertical to have one.
     */
    fun headingOf(camera: DebugPose, previous: Float? = null): Float? {
        val (forwardX, _, forwardZ) = forwardOf(camera)
        val horizontal = sqrt(forwardX * forwardX + forwardZ * forwardZ)
        if (!horizontal.isFinite() || horizontal < MIN_HORIZONTAL) return previous
        return Math.toDegrees(atan2(-forwardX, -forwardZ).toDouble()).toFloat()
    }

    /** The phone's forward axis in the world: its local −Z, rotated by its quaternion. */
    fun forwardOf(camera: DebugPose): Triple<Float, Float, Float> {
        val x = camera.qx
        val y = camera.qy
        val z = camera.qz
        val w = camera.qw
        // Minus the rotation matrix's third column.
        return Triple(
            -2f * (x * z + w * y),
            -2f * (y * z - w * x),
            -(1f - 2f * (x * x + y * y)),
        )
    }

    /** At most this many points are averaged: enough for a stable centre, cheap per frame. */
    const val CENTRE_SAMPLE = 20_000

    /**
     * Where a drag orbits: the mean of the scanned points, `null` without any. Not the centre
     * of the phone's path and the planes — the phone stands at the edge of what it scans, so
     * orbiting its path half a turn left the view facing away from the cloud. Large clouds are
     * sampled evenly, [CENTRE_SAMPLE] points at most.
     */
    fun cloudCentre(points: FloatArray): Position? {
        val count = points.size / 3
        if (count == 0) return null
        val step = (count + CENTRE_SAMPLE - 1) / CENTRE_SAMPLE
        var x = 0.0
        var y = 0.0
        var z = 0.0
        var n = 0
        var i = 0
        while (i < count) {
            x += points[i * 3]
            y += points[i * 3 + 1]
            z += points[i * 3 + 2]
            n++
            i += step
        }
        return Position((x / n).toFloat(), (y / n).toFloat(), (z / n).toFloat())
    }
}
