package io.github.sceneview.demo.demos.internal

import io.github.sceneview.Aabb
import io.github.sceneview.CameraFit
import io.github.sceneview.FitMode
import io.github.sceneview.cinematicDistance
import io.github.sceneview.demo.demos.ProductPageProfile
import io.github.sceneview.fitCameraToBounds
import io.github.sceneview.math.Position
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.toAabb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Convert a silhouette fit into CinematicHero's radius, retaining the model's real scale. */
internal fun productPageHeroRadius(
    envelope: AnimationEnvelope, aspect: Double, realSizeMetres: Float,
): Float {
    val modelBounds = envelope.bounds.toAabb()
    val longest = maxOf(modelBounds.extents.x, modelBounds.extents.y, modelBounds.extents.z)
    if (longest <= 0f) return realSizeMetres
    val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()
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

/** CinematicHero's fade begins here; dimensions occupy only the fully visible area above it. */
internal const val PRODUCT_PAGE_VISIBLE_FRACTION = 0.78f
internal const val PRODUCT_PAGE_DIMENSIONS_YAW_DEGREES = 35f

internal data class ProductPageDimensionsFraming(
    val fit: CameraFit,
    val bounds: Aabb,
    val labelScale: Float,
)

/**
 * Fit the parked front-right view, including every tag, using the public corner fitter.
 * The optical target centres the projected bounds, rather than their world-space centroid.
 */
internal fun productPageDimensionsFraming(
    size: Position, aspect: Double, realSizeMetres: Float, heroHeightDp: Float, fontScale: Float = 1f,
): ProductPageDimensionsFraming {
    val yaw = Math.toRadians(PRODUCT_PAGE_DIMENSIONS_YAW_DEGREES.toDouble())
    val elevation = Math.toRadians(ProductPageProfile.elevationDegrees.toDouble())
    val direction = Position((-cos(elevation) * sin(yaw)).toFloat(), -sin(elevation).toFloat(),
        (-cos(elevation) * cos(yaw)).toFloat())
    val safeAspect = if (aspect.isFinite() && aspect > 0.0) aspect else 1.0
    val tanY = tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0)).toFloat()
    fun frame(scale: Float, eye: Position): ProductPageDimensionsFraming {
        val local = productPageMarkedBounds(size, scale, eye)
        val bounds = Aabb(local.center * realSizeMetres, local.halfExtent * realSizeMetres)
        val fit = requireNotNull(fitCameraToBounds(bounds, direction,
            verticalFovDegrees = ProductPageProfile.fovDegrees.toDouble(),
            aspect = safeAspect / PRODUCT_PAGE_VISIBLE_FRACTION, widthFill = 0.85f, heightFill = 0.8f))
        return ProductPageDimensionsFraming(fit, bounds, scale)
    }
    // Text size and billboard orientation depend on the eye, while both affect the fit.
    // Fit the actual parked quads, not their worst-case diagonals over an unused full orbit.
    var scale = 1.25f
    var eye = -direction * 4f + Position(0f, size.y / 2f, 0f)
    repeat(64) {
        val framing = frame(scale, eye)
        val radius = framing.fit.distance * tanY / ProductPageProfile.frameMargin
        val next = productPageLabelScale(radius, realSizeMetres,
            heroHeightDp * PRODUCT_PAGE_VISIBLE_FRACTION, fontScale)
        val nextEye = framing.fit.eye * (1f / realSizeMetres)
        val movement = nextEye - eye
        if (abs(next - scale) < 1e-5f &&
            maxOf(abs(movement.x), abs(movement.y), abs(movement.z)) < 1e-5f) return framing
        scale = next
        eye = nextEye
    }
    return frame(scale, eye)
}

/**
 * The box, strokes and the three full tag quads in DimensionMarks' bottom-centred frame.
 * SDK geometry constants are internal: these mirror DimensionMarksGeometry, not product units.
 * Tags face the fitted camera, world +Y up without roll, just like TextNode's billboard.
 */
internal fun productPageMarkedBounds(size: Position, labelScale: Float, eye: Position): Aabb {
    val halfWidth = 0.34f * labelScale / 2f
    val halfHeight = 0.085f * labelScale / 2f
    val front = size.z / 2f + 0.07f
    val right = size.x / 2f + 0.07f
    val slots = listOf(
        Position(0f, halfHeight + 0.03f, front + 0.03f + halfWidth),
        Position(right + 0.03f + halfWidth, halfHeight + 0.03f, 0f),
        Position(right + 0.02f, size.y + halfHeight + 0.04f, front + 0.02f),
    )
    // Include the line edging and the ticks, not just the shoe.
    val lines = Aabb.fromMinMax(Position(-size.x / 2f - 0.014f, 0f, -size.z / 2f - 0.014f),
        Position(right + 0.03f, maxOf(size.y + 0.004f, 0.06f), front + 0.014f))
    val bounds = slots.fold(lines) { bounds, slot ->
        val delta = eye - slot
        val horizontal = sqrt(delta.x * delta.x + delta.z * delta.z)
        val length = sqrt(horizontal * horizontal + delta.y * delta.y)
        val rightAxis = Position(delta.z / horizontal, 0f, -delta.x / horizontal)
        val upAxis = Position(-delta.x * delta.y / (horizontal * length), horizontal / length,
            -delta.z * delta.y / (horizontal * length))
        val half = Position(
            abs(rightAxis.x) * halfWidth + abs(upAxis.x) * halfHeight,
            abs(upAxis.y) * halfHeight,
            abs(rightAxis.z) * halfWidth + abs(upAxis.z) * halfHeight,
        )
        bounds.union(Aabb(slot, half))
    }
    // Sub-pixel allowance for fixed-point convergence and Float transforms in the renderer.
    return Aabb(bounds.center, bounds.halfExtent + Position(0.001f))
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
