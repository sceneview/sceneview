package io.github.sceneview.demo.demos

import io.github.sceneview.CameraFit
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Guards the `splat-preview` orbit-home arithmetic (#2646, #3620). The first version of the demo
 * hand-picked `z = 1.6` and clipped its subject in portrait; these cases pin the property that
 * actually matters — the framed radius fits inside the frustum, and the framing is derived from
 * the capture rather than typed in.
 */
class SplatFramingTest {

    /** Half-width of the frustum at [distance], for the same vertical-fit model the demo uses. */
    private fun halfWidthAt(distance: Float, aspect: Float = 9f / 20f, focalLengthMm: Float = 28f): Float {
        val tanHalfVertical = (24f / 2f) / focalLengthMm
        return distance * aspect * tanHalfVertical
    }

    /** Perpendicular distance from the view axis to the tangent point of a sphere of [radius]. */
    private fun silhouetteHalfWidth(distance: Float, radius: Float): Float {
        val sinHalf = radius / distance
        return sinHalf / sqrt(1f - sinHalf * sinHalf) // = tan(asin(r/d))
    }

    /**
     * A cloud whose points sit on a sphere of [radius] around [center] — every point at the same
     * distance, so the "radius containing half the points" the demo measures IS [radius].
     */
    private fun shellCloud(
        radius: Float,
        center: Triple<Float, Float, Float> = Triple(0f, 0f, 0f),
        count: Int = 512,
    ): SplatCloud {
        val positions = FloatArray(count * 3)
        for (i in 0 until count) {
            // Fibonacci sphere: an even spread, and deterministic.
            val y = 1f - 2f * (i + 0.5f) / count
            val ring = sqrt((1f - y * y).coerceAtLeast(0f))
            val theta = GOLDEN_ANGLE * i
            positions[i * 3] = center.first + radius * ring * kotlin.math.cos(theta)
            positions[i * 3 + 1] = center.second + radius * y
            positions[i * 3 + 2] = center.third + radius * ring * kotlin.math.sin(theta)
        }
        return SplatCloud(
            count = count,
            positions = positions,
            scales = FloatArray(count * 3) { 0.01f },
            rotations = FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            colors = FloatArray(count * 3) { 0.5f },
            opacities = FloatArray(count) { 1f },
        )
    }

    @Test
    fun `the framed radius fits inside the portrait frustum`() {
        val radius = 0.32f
        val distance = splatFramingDistance(radius = radius)
        val tanHalfHorizontal = halfWidthAt(distance) / distance
        val tanSilhouette = silhouetteHalfWidth(distance, radius = radius)
        assertTrue(
            "Silhouette angle $tanSilhouette must stay inside the frustum half-angle " +
                "$tanHalfHorizontal at distance $distance",
            tanSilhouette < tanHalfHorizontal,
        )
    }

    @Test
    fun `the margin is small - the subject still fills most of the frame`() {
        val radius = 0.32f
        val distance = splatFramingDistance(radius = radius)
        val fill = silhouetteHalfWidth(distance, radius) / (halfWidthAt(distance) / distance)
        assertTrue("Subject should fill >=90% of the half-width, was $fill", fill >= 0.90f)
        assertTrue("Subject should not touch the edge, was $fill", fill <= 0.99f)
    }

    @Test
    fun `a wider viewport needs less distance`() {
        assertTrue(
            splatFramingDistance(radius = 0.4f, aspect = 16f / 9f) <
                splatFramingDistance(radius = 0.4f, aspect = 9f / 20f)
        )
    }

    @Test
    fun `SPZ keeps its original orientation and center`() {
        val framing = scanFraming(shellCloud(radius = 0.4f, center = Triple(1f, -2f, 0.5f)), ModelFormat.SPZ)
        assertEquals(0f, framing.rotation.x, 0f)
        assertEquals(1f, framing.target.x, 1e-3f)
        assertEquals(-2f, framing.target.y, 1e-3f)
        assertEquals(0.5f, framing.target.z, 1e-3f)
    }

    @Test
    fun `SPLAT and INRIA PLY orbit the upright center from the same height as SPZ`() {
        val trainer = shellCloud(radius = 0.4f, center = Triple(1f, -2f, 3f))
        val spz = scanFraming(shellCloud(radius = 0.4f, center = Triple(1f, 2f, -3f)), ModelFormat.SPZ)
        for (format in listOf(ModelFormat.SPLAT, ModelFormat.PLY_SPLAT)) {
            val framing = scanFraming(trainer, format)
            assertEquals(180f, framing.rotation.x, 0f)
            assertEquals(1f, framing.target.x, 1e-3f)
            assertEquals(2f, framing.target.y, 1e-3f)
            assertEquals(-3f, framing.target.z, 1e-3f)
            assertEquals(spz.cameraPosition.y, framing.cameraPosition.y, 1e-3f)
            assertEquals(spz.cameraPosition.z, framing.cameraPosition.z, 1e-3f)
        }
    }

    @Test
    fun `the haze goes and every other point stays as it was`() {
        val cloud = shellCloud(radius = 0.4f, count = 8)
        cloud.scales[3 * 2 + 1] = 0.05f // one axis is enough: a wide splat is often a flat one
        val clear = cloud.withoutHaze(maxRadius = 0.02f)
        assertEquals(7, clear.count)
        for (i in 0 until clear.count) {
            val source = if (i < 2) i else i + 1
            for (axis in 0..2) assertEquals(cloud.positions[source * 3 + axis], clear.positions[i * 3 + axis], 0f)
            for (part in 0..3) assertEquals(cloud.rotations[source * 4 + part], clear.rotations[i * 4 + part], 0f)
        }
    }

    @Test
    fun `one splat has an extent even without a spread of centres`() {
        val framing = scanFraming(shellCloud(radius = 0f, count = 1))
        assertTrue(framing.cameraPosition.z > framing.target.z)
        assertTrue(framing.cameraPosition.y.isFinite())
    }

    @Test
    fun `the camera stands back far enough for the measured radius`() {
        val radius = 0.45f
        val framing = scanFraming(shellCloud(radius = radius))
        val distance = sqrt(
            framing.cameraPosition.x * framing.cameraPosition.x +
                framing.cameraPosition.y * framing.cameraPosition.y +
                framing.cameraPosition.z * framing.cameraPosition.z
        )
        assertEquals(splatFramingDistance(radius = radius), distance, 1e-2f)
        assertTrue("Camera must sit in front of the capture", framing.cameraPosition.z > 0f)
        assertTrue("Camera is tilted slightly above the target", framing.cameraPosition.y > 0f)
    }

    @Test
    fun `a bigger capture is framed from further away`() {
        val near = scanFraming(shellCloud(radius = 0.3f)).cameraPosition.z
        val far = scanFraming(shellCloud(radius = 0.9f)).cameraPosition.z
        assertTrue("0.9 m capture ($far) must be framed further than a 0.3 m one ($near)", far > near)
    }

    @Test
    fun `the bundled scan spans nearly the whole width of a phone held upright, at every angle`() {
        for (aspect in listOf(0.5f, 0.6f, 0.7f)) {
            val fit = bundledScanFit(aspect)
            assertTrue("aspect $aspect", rim().maxOf { abs(onScreen(it, fit, aspect).first) } in 0.9f..1f)
        }
    }

    @Test
    fun `the bundled scan stays inside the free area, from a tall phone to a wide one`() {
        for (aspect in listOf(0.5f, 0.6f, 1f, 1.5f, 2.2f)) {
            val fit = bundledScanFit(aspect)
            val top = onScreen(Position(y = 0.78f), fit, aspect)
            assertTrue("aspect $aspect", (rim().map { onScreen(it, fit, aspect) } + top).all { (x, y) ->
                abs(x) <= 1f && abs(y) <= 1f
            })
        }
    }

    /** The circle the outermost blade of grass of the bundled scan draws when it turns. */
    private fun rim() = (0 until 360 step 5).map { Math.toRadians(it.toDouble()) }
        .map { Position(x = 0.56f * cos(it).toFloat(), z = 0.56f * sin(it).toFloat()) }

    /** Where [point] lands in the free area, `-1..1` on both axes, for a camera facing `-Z` at 37 mm. */
    private fun onScreen(point: Position, fit: CameraFit, aspect: Float): Pair<Float, Float> {
        val back = (fit.eye - fit.target) / fit.distance
        val p = point - fit.eye
        val depth = -(p.y * back.y + p.z * back.z)
        val slope = 12f / 37f
        return p.x / depth / (slope * aspect) to (p.y * back.z - p.z * back.y) / depth / slope
    }

    companion object {
        private const val GOLDEN_ANGLE = 2.3999632f
    }
}
