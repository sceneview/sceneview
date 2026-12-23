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
import kotlin.math.atan2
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

/** Turn of the product, in degrees, that shows [eye] its front three quarters: the toe is on +X. */
internal fun productPageOpeningYaw(eye: Position): Float =
    Math.toDegrees(atan2(eye.x.toDouble(), eye.z.toDouble())).toFloat() - PRODUCT_PAGE_DIMENSIONS_YAW_DEGREES

internal data class ProductPageDimensionsFraming(
    val fit: CameraFit,
    val points: List<Position>,
    val labelScale: Float,
) {
    // Filament's 24 mm sensor gives the vertical FOV used by the fitter on the padded viewport.
    val focalLengthMm: Double get() = 12.0 / tan(Math.toRadians(ProductPageProfile.fovDegrees / 2.0))
}

/**
 * Fit the parked front-right view, including every tag. Keep the rendered parts separate:
 * the corners of their union invent empty near/bottom geometry that shrinks and lifts the group.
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
        val points = productPageMarkedPoints(size, scale, eye).map { it * realSizeMetres }
        val fit = productPageFitPoints(points, -direction, tanY.toDouble(),
            safeAspect / PRODUCT_PAGE_VISIBLE_FRACTION)
        return ProductPageDimensionsFraming(fit, points, scale)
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
internal fun productPageMarkedPoints(size: Position, labelScale: Float, eye: Position): List<Position> = buildList {
    val halfWidth = 0.34f * labelScale / 2f
    val halfHeight = 0.085f * labelScale / 2f
    val front = size.z / 2f + 0.07f
    val right = size.x / 2f + 0.07f
    val slots = listOf(
        Position(0f, halfHeight + 0.03f, front + 0.03f + halfWidth),
        Position(right + 0.03f + halfWidth, halfHeight + 0.03f, 0f),
        Position(right + 0.02f, size.y + halfHeight + 0.04f, front + 0.02f),
    )
    fun box(center: Position, size: Position) {
        val half = size / 2f
        repeat(8) { i -> add(center + Position(
            if (i and 1 == 0) -half.x else half.x,
            if (i and 2 == 0) -half.y else half.y,
            if (i and 4 == 0) -half.z else half.z,
        )) }
    }
    // ProductPageHero's modelScale/modelPosition put its rest box in this exact local frame.
    box(Position(0f, size.y / 2f, 0f), size)
    // Every CubeNode in DimensionMarks, including edging, floor ticks and height caps.
    val w = size.x; val h = size.y; val d = size.z
    box(Position(0f, 0.0005f, front), Position(w + 0.028f, 0.001f, 0.028f))
    box(Position(right, 0.0005f, 0f), Position(0.028f, 0.001f, d + 0.028f))
    box(Position(0f, 0.004f, front), Position(w, 0.008f, 0.008f))
    box(Position(-w / 2f, 0.03f, front), Position(0.008f, 0.06f, 0.008f))
    box(Position(w / 2f, 0.03f, front), Position(0.008f, 0.06f, 0.008f))
    box(Position(right, 0.004f, 0f), Position(0.008f, 0.008f, d))
    box(Position(right, 0.03f, -d / 2f), Position(0.008f, 0.06f, 0.008f))
    box(Position(right, h / 2f, front), Position(0.008f, h, 0.008f))
    box(Position(right, h, front), Position(0.06f, 0.008f, 0.008f))
    box(Position(right, 0.004f, front), Position(0.06f, 0.008f, 0.008f))
    for (slot in slots) {
        val delta = eye - slot
        val horizontal = sqrt(delta.x * delta.x + delta.z * delta.z)
        val length = sqrt(horizontal * horizontal + delta.y * delta.y)
        val rightAxis = Position(delta.z / horizontal, 0f, -delta.x / horizontal)
        val upAxis = Position(-delta.x * delta.y / (horizontal * length), horizontal / length,
            -delta.z * delta.y / (horizontal * length))
        for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) {
            add(slot + rightAxis * (x * halfWidth) + upAxis * (y * halfHeight))
        }
    }
}

/**
 * The SDK fitter accepts one AABB (or animation pose boxes), not a set of oriented quads.
 * Use the same tangent-plane constraints here on the actual points, without re-boxing them.
 * Each point satisfies |p - offset| <= slope * (eyeDepth - pointDepth).
 */
private fun productPageFitPoints(points: List<Position>, back: Position, tanY: Double, aspect: Double): CameraFit {
    val horizontal = sqrt(back.x * back.x + back.z * back.z)
    val right = Position(back.z / horizontal, 0f, -back.x / horizontal)
    val up = Position(-back.x * back.y / horizontal, horizontal, -back.z * back.y / horizontal)
    fun dot(p: Position, axis: Position) =
        p.x.toDouble() * axis.x + p.y.toDouble() * axis.y + p.z.toDouble() * axis.z
    val xs = points.map { dot(it, right) }
    val ys = points.map { dot(it, up) }
    val zs = points.map { dot(it, back) }
    fun depth(ps: List<Double>, slope: Double): Double {
        val high = ps.indices.maxOf { ps[it] + slope * zs[it] }
        val low = ps.indices.maxOf { -ps[it] + slope * zs[it] }
        return (high + low) / (2.0 * slope)
    }
    val eyeDepth = maxOf(depth(xs, tanY * aspect * 0.85), depth(ys, tanY * 0.8), zs.max() + 1e-6)
    // At the chosen depth, centre each axis's perspective extrema, including the non-binding axis.
    fun offset(ps: List<Double>): Double {
        var low = ps.min()
        var high = ps.max()
        repeat(60) {
            val mid = (low + high) / 2.0
            var min = Double.POSITIVE_INFINITY
            var max = Double.NEGATIVE_INFINITY
            for (i in ps.indices) {
                val projected = (ps[i] - mid) / (eyeDepth - zs[i])
                min = minOf(min, projected)
                max = maxOf(max, projected)
            }
            if (min + max > 0.0) low = mid else high = mid
        }
        return (low + high) / 2.0
    }
    val eye = right * offset(xs).toFloat() + up * offset(ys).toFloat() + back * eyeDepth.toFloat()
    val distance = (eyeDepth - (zs.min() + zs.max()) / 2.0).toFloat()
    return CameraFit(eye, eye - back * distance)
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
