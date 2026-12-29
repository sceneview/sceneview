package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.CameraFit
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * JVM tests for [GeometryLayout] — the layout and framing arithmetic behind
 * [io.github.sceneview.demo.demos.GeometryDemo].
 *
 * These exist because the defects they guard against are numbers, invisible to every other
 * gate: a row wider than the frame it was viewed in
 * ([#2873](https://github.com/sceneview/sceneview/issues/2873)), then a landscape viewport
 * squeezed until the shapes were a dozen pixels across. The demo compiled and rendered through
 * both. So the numbers are what get asserted — in the free band of real windows, portrait and
 * landscape.
 *
 * The frustum relation used here (`halfHeight = distance · 12 / focalLength`) is the one
 * Filament's `setLensProjection` implements, and it reproduced on-device pixel measurements
 * to within 1.5 % on the QA emulator. The fit itself is the SDK's `fitCameraToBounds`; what is
 * checked here is what the demo asks of it — which box, from where, into which band.
 */
class GeometryLayoutTest {

    /** The band a window's chrome leaves free, in dp — what the scene hands to `contentPadding`. */
    private data class Band(val name: String, val width: Float, val height: Float) {
        val aspect: Float get() = width / height
    }

    /** The QA phone (426 × 952 dp), portrait: title row above, two chip rows and the dock below. */
    private val portraitPhone = Band("portrait phone", width = 426f, height = 612f)

    /** The same phone turned: the controls take a column on the side. */
    private val landscapePhone = Band("landscape phone", width = 520f, height = 390f)

    private val tablet = Band("tablet", width = 800f, height = 500f)

    private val bands = listOf(portraitPhone, landscapePhone, tablet)

    private fun Band.framing() = GeometryLayout.framing(aspect)

    private val tanHalfFov = 12f / GeometryLayout.FOCAL_LENGTH_MM.toFloat()

    /** Where [point] lands in the band, as shares of its half-width and half-height (±1 is the edge). */
    private fun Band.project(point: Position, fit: CameraFit): Pair<Float, Float> {
        val forward = normalize(fit.target - fit.eye)
        val right = normalize(cross(forward, Position(0f, 1f, 0f)))
        val up = cross(right, forward)
        val fromEye = point - fit.eye
        val depth = dot(fromEye, forward)
        return dot(fromEye, right) / (depth * tanHalfFov * aspect) to dot(fromEye, up) / (depth * tanHalfFov)
    }

    /** The rim of the stand and the space over its shapes, whatever the angle it has turned to. */
    private fun outline(): List<Position> = (0 until 360 step 5).flatMap { degrees ->
        val angle = Math.toRadians(degrees.toDouble())
        val x = sin(angle).toFloat()
        val z = cos(angle).toFloat()
        val reach = GeometryLayout.RING_RADIUS + GeometryLayout.CUBE_EDGE / 2f
        listOf(
            Position(GeometryLayout.STAND_RADIUS * x, -GeometryLayout.STAND_THICKNESS, GeometryLayout.STAND_RADIUS * z),
            Position(reach * x, 2f * GeometryLayout.SPHERE_RADIUS, reach * z),
        )
    }

    /** Radius of the shape on the ground, however it is turned. */
    private fun footprint(shape: GeometryShape): Float = when (shape) {
        GeometryShape.Cube -> hypot(GeometryLayout.CUBE_EDGE, GeometryLayout.CUBE_EDGE) / 2f
        GeometryShape.Sphere -> GeometryLayout.SPHERE_RADIUS
        GeometryShape.Cylinder -> GeometryLayout.CYLINDER_RADIUS
        GeometryShape.Cone -> GeometryLayout.CONE_RADIUS
        GeometryShape.Torus -> GeometryLayout.TORUS_MAJOR_RADIUS + GeometryLayout.TORUS_MINOR_RADIUS
        GeometryShape.Capsule -> GeometryLayout.CAPSULE_HEIGHT / 2f + GeometryLayout.CAPSULE_RADIUS
        GeometryShape.Plane -> hypot(GeometryLayout.PLANE_EDGE, GeometryLayout.PLANE_EDGE) / 2f
    }

    // ── Places on the stand ──────────────────────────────────────────────────────────────────────

    @Test
    fun `the stand holds every shape, the sphere in the middle`() {
        assertEquals(GeometryShape.entries.toSet() - GeometryShape.Sphere, GeometryLayout.RING.toSet())
        assertEquals(GeometryShape.entries.size - 1, GeometryLayout.RING.size)
        val sphere = GeometryLayout.position(GeometryShape.Sphere)
        assertEquals(0f, hypot(sphere.x, sphere.z), EPSILON)
    }

    @Test
    fun `no two shapes can touch`() {
        val shapes = GeometryShape.entries
        for (i in shapes.indices) for (j in i + 1 until shapes.size) {
            val a = GeometryLayout.position(shapes[i])
            val b = GeometryLayout.position(shapes[j])
            val gap = hypot(a.x - b.x, a.z - b.z) - footprint(shapes[i]) - footprint(shapes[j])
            assertTrue("${shapes[i]} and ${shapes[j]} are $gap m apart", gap > 0.02f)
        }
    }

    @Test
    fun `every shape rests on the stand and inside its rim`() {
        GeometryShape.entries.forEach { shape ->
            val place = GeometryLayout.position(shape)
            assertTrue("$shape is under the stand", place.y > 0f)
            assertTrue("$shape is over the rim", hypot(place.x, place.z) + footprint(shape) < GeometryLayout.STAND_RADIUS)
        }
    }

    // ── Framing ──────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the stand stays in the free band as it turns, and fills most of it`() {
        bands.forEach { band ->
            val points = outline().map { band.project(it, band.framing()) }
            val across = points.maxOf { abs(it.first) }
            val upright = points.maxOf { abs(it.second) }
            assertTrue("${band.name}: $across of the width", across <= 0.95f)
            assertTrue("${band.name}: $upright of the height", upright <= 0.95f)
            assertTrue("${band.name} is loose: $across × $upright", max(across, upright) >= 0.75f)
            assertEquals("${band.name} is not centred across", 0f, points.minOf { it.first } + across, FIT_EPSILON)
        }
    }

    @Test
    fun `shapes are big enough to read in portrait and in landscape`() {
        // On main the landscape viewport was squeezed until the sphere was ~4 dp across.
        bands.forEach { band ->
            val metresPerDp = 2f * band.framing().distance * tanHalfFov / band.height
            val sphereDp = 2f * GeometryLayout.SPHERE_RADIUS / metresPerDp
            assertTrue("${band.name}: sphere is $sphereDp dp across", sphereDp >= 64f)
        }
    }

    @Test
    fun `a band with no room still yields a camera`() {
        // Not a throw: the first layout pass can report a zero or unmeasured band.
        listOf(0f, -4f, Float.NaN, Float.POSITIVE_INFINITY).forEach { aspect ->
            val fit = GeometryLayout.framing(aspect)
            assertTrue("aspect $aspect gave ${fit.distance}", fit.distance.isFinite() && fit.distance > 0f)
        }
    }

    // ── Camera ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the camera looks down at the stand, square on`() {
        bands.forEach { band ->
            val fit = band.framing()
            val back = fit.eye - fit.target
            assertEquals("${band.name} is off to one side", 0f, back.x, EPSILON)
            assertEquals(
                band.name,
                GeometryLayout.CAMERA_PITCH_DEGREES.toDouble(),
                Math.toDegrees(atan2(back.y, back.z).toDouble()),
                1e-3,
            )
        }
    }

    @Test
    fun `a QA distance moves the eye along the same line of sight`() {
        val fitted = portraitPhone.framing()
        val forced = GeometryLayout.framing(portraitPhone.aspect, distance = 5f)
        assertEquals(fitted.target, forced.target)
        assertEquals(5f, forced.distance, EPSILON)
        val fittedBack = normalize(fitted.eye - fitted.target)
        val forcedBack = normalize(forced.eye - forced.target)
        assertEquals(1f, dot(fittedBack, forcedBack), EPSILON)
    }

    private companion object {
        const val EPSILON = 1e-4f

        /** Float arithmetic through a perspective divide: a thousandth of the half-view. */
        const val FIT_EPSILON = 1e-3f
    }
}
