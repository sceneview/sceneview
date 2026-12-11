package io.github.sceneview.demo.demos.internal

import io.github.sceneview.FitMode
import io.github.sceneview.demo.demos.ProductPageProfile
import io.github.sceneview.fitCameraToBounds
import io.github.sceneview.math.Position
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.toAabb
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Convert a silhouette fit into CinematicHero's radius, retaining the model's real scale. */
internal fun productPageHeroRadius(envelope: AnimationEnvelope, aspect: Double, realSizeMetres: Float): Float {
    val bounds = envelope.bounds.toAabb()
    val longest = maxOf(bounds.extents.x, bounds.extents.y, bounds.extents.z)
    if (longest <= 0f) return realSizeMetres
    // Fit the whole idle orbit at both ends of the scroll's rise, including portrait widths.
    val distance = (0 until 360 step 30).maxOf { yaw ->
        listOf(18.0, 40.0).maxOf { elevation ->
            val a = Math.toRadians(yaw.toDouble())
            val e = Math.toRadians(elevation)
            val fit = fitCameraToBounds(bounds,
                direction = Position((-cos(e) * sin(a)).toFloat(), -sin(e).toFloat(), (-cos(e) * cos(a)).toFloat()),
                verticalFovDegrees = ProductPageProfile.fovDegrees.toDouble(), aspect = aspect,
                fitMode = FitMode.Silhouette, animationEnvelope = envelope,
            ) ?: return@maxOf 0f
            // The hero aims at the centroid rather than CameraFit's optical target.
            val offset = fit.target - bounds.center
            fit.distance + sqrt(offset.x * offset.x + offset.y * offset.y + offset.z * offset.z)
        }
    }
    val scale = realSizeMetres / longest
    return distance * scale * tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()
}
