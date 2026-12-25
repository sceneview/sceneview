package io.github.sceneview.demo.common.placement

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.degrees
import dev.romainguy.kotlin.math.length
import kotlin.math.acos

/** Test helper, shared with `DemoMathTest`. */
object PlacementRotation {
    /** How far [quaternion] tips the up axis away from vertical, in degrees: `0` for any yaw. */
    fun tiltDegrees(quaternion: Quaternion): Float {
        val up = quaternion * Float3(y = 1f)
        return degrees(acos((up.y / length(up)).coerceIn(-1f, 1f)))
    }
}
