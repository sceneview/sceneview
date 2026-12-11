package io.github.sceneview.demo.demos.internal

import io.github.sceneview.FitMode
import io.github.sceneview.cinematicDistance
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
internal fun productPageHeroRadius(
    envelope: AnimationEnvelope, aspect: Double, realSizeMetres: Float, showDimensions: Boolean = false,
): Float {
    val modelBounds = envelope.bounds.toAabb()
    val longest = maxOf(modelBounds.extents.x, modelBounds.extents.y, modelBounds.extents.z)
    if (longest <= 0f) return realSizeMetres
    val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()
    if (showDimensions) {
        val half = productPageMarkedBounds(productPagePlacement(modelBounds).size).halfExtent
        // Dimensions park the idle orbit at yaw 0, elevation 18, and return the list to its top.
        // Fit that presentation, not every possible billboard angle at the invisible full dolly.
        val elevation = Math.toRadians(ProductPageProfile.elevationDegrees.toDouble())
        val s = sin(elevation).toFloat()
        val c = cos(elevation).toFloat()
        val safeAspect = if (aspect.isFinite() && aspect > 0.0) aspect.toFloat() else 1f
        val tanX = tanY * safeAspect
        // A centred corner fits iff distance >= depth + abs(screen axis) / frustum slope.
        // Use the physical box + 15%, filling 62.5% horizontally (80% vertically on wide heroes).
        val distance = maxOf(
            half.x / (tanX * 0.625f) + half.y * s + half.z * c,
            half.y * (s + c / (tanY * 0.8f)) + half.z * kotlin.math.abs(c - s / (tanY * 0.8f)),
            half.y * kotlin.math.abs(s - c / (tanY * 0.8f)) + half.z * (c + s / (tanY * 0.8f)),
        )
        // Cancel the profile margin: the explicit screen fills already include breathing room.
        return distance * realSizeMetres * tanY / ProductPageProfile.frameMargin
    }
    val bounds = modelBounds
    // Fit the whole idle orbit at both ends of the scroll's rise, including portrait widths.
    val distance = (0 until 360 step 30).maxOf { yaw ->
        listOf(18.0, 40.0).maxOf { elevation ->
            val a = Math.toRadians(yaw.toDouble())
            val e = Math.toRadians(elevation)
            val fit = fitCameraToBounds(bounds,
                direction = Position((-cos(e) * sin(a)).toFloat(), -sin(e).toFloat(), (-cos(e) * cos(a)).toFloat()),
                verticalFovDegrees = ProductPageProfile.fovDegrees.toDouble(), aspect = aspect,
                fitMode = FitMode.Silhouette,
                animationEnvelope = envelope,
            ) ?: return@maxOf 0f
            // The hero aims at the centroid rather than CameraFit's optical target.
            val offset = fit.target - bounds.center
            fit.distance + sqrt(offset.x * offset.x + offset.y * offset.y + offset.z * offset.z)
        }
    }
    return distance * (realSizeMetres / longest) * tanY
}

/** Scale the SDK's 82 px text on an 85 mm / 128 px tag to at least 12 sp at the hero's distance. */
internal fun productPageLabelScale(
    radius: Float, realSizeMetres: Float, heroHeightDp: Float, fontScale: Float = 1f,
): Float {
    val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()
    // One product length of depth allowance keeps the farthest tag readable too. The shared
    // parent scales the SDK's tag geometry by realSizeMetres, just like the normalised shoe.
    val distance = cinematicDistance(radius, ProductPageProfile) + realSizeMetres
    val textHeight = 0.085f * (82f / 128f) * realSizeMetres
    return maxOf(1.25f, 12f * fontScale * 2f * tanY * distance / (heroHeightDp * textHeight))
}
