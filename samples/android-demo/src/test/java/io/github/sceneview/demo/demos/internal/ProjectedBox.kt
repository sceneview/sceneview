package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import org.junit.Assert.assertTrue
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * The extent of [bounds]' eight corners on screen from [pose], in NDC: `[minX, minY, maxX, maxY]`.
 * Written from the eye and the look-at, not from a framing's own algebra, so the two can disagree.
 */
internal fun projected(bounds: FloatArray, pose: OrbitPose, verticalFovDegrees: Double, aspect: Float): FloatArray {
    val eye = CameraRig.eye(pose)
    val forward = normalize(pose.target - eye)
    val right = normalize(cross(forward, Float3(0f, 1f, 0f)))
    val up = cross(right, forward)
    val tanV = tan(Math.toRadians(verticalFovDegrees / 2.0)).toFloat()
    val tanH = tanV * aspect
    val out = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
    for (corner in 0 until 8) {
        val point = Float3(
            bounds[if (corner and 1 == 0) 0 else 3],
            bounds[if (corner and 2 == 0) 1 else 4],
            bounds[if (corner and 4 == 0) 2 else 5],
        ) - eye
        val depth = dot(point, forward)
        assertTrue("a corner is behind the lens", depth > 0f)
        val x = dot(point, right) / (depth * tanH)
        val y = dot(point, up) / (depth * tanV)
        out[0] = min(out[0], x)
        out[1] = min(out[1], y)
        out[2] = max(out[2], x)
        out[3] = max(out[3], y)
    }
    return out
}
