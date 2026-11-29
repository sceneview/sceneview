package io.github.sceneview.demo.demos.internal

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Metre-scale product motions, independent of frame rate and Filament. */
internal object ProductMotion {
    enum class Subject { FAN, DRONE }

    const val DURATION_SECONDS = 8f

    data class Pose(
        val x: Float = 0f, val y: Float = 0f, val z: Float = 0f,
        val pitch: Float = 0f, val yaw: Float = 0f, val roll: Float = 0f,
    ) {
        fun blend(other: Pose, weight: Float): Pose {
            val w = weight.coerceIn(0f, 1f)
            fun mix(a: Float, b: Float) = a + (b - a) * w
            return Pose(mix(x, other.x), mix(y, other.y), mix(z, other.z),
                mix(pitch, other.pitch), mix(yaw, other.yaw), mix(roll, other.roll))
        }
    }

    /** Two seamless clips per product: a broad / gentle sweep or hover / inspection flight. */
    fun pose(subject: Subject, clip: Int, seconds: Float): Pose {
        val time = if (seconds.isFinite()) seconds.coerceAtLeast(0f) else 0f
        val phase = (time % DURATION_SECONDS) / DURATION_SECONDS * (2f * PI.toFloat())
        return when (subject) {
            Subject.FAN -> Pose(yaw = (if (clip == 0) 40f else 20f) * sin(phase))
            Subject.DRONE -> if (clip == 0) {
                Pose(y = 0.35f + 0.025f * sin(phase), pitch = 1.5f * sin(phase),
                    roll = 1.5f * cos(phase))
            } else {
                // A slow closed inspection circuit, banking into its lateral motion.
                Pose(x = 0.08f * sin(phase), y = 0.35f + 0.025f * sin(2f * phase),
                    z = 0.05f * cos(phase), pitch = 2f * sin(phase),
                    yaw = 18f * sin(phase), roll = -4f * cos(phase))
            }
        }
    }
}
