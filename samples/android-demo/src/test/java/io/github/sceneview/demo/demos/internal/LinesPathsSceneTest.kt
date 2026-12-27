package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.angle
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.degrees
import dev.romainguy.kotlin.math.distance
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.math.Position
import io.github.sceneview.verticalFovDegreesForFocalLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/**
 * JVM coverage for [LinesPathsScene] — the curves, arc-length sampling and framing behind the
 * `lines-paths` demo (#3425).
 *
 * Three families of claim are pinned here, because none of them is observable from a screenshot
 * that merely "renders something":
 *
 *  1. **Constant sample counts.** Every curve kind returns exactly the same number of points, so
 *     the tubes on screen never reallocate their Filament buffers. A change that broke this
 *     would look fine and quietly leak GPU memory on every curve switch.
 *  2. **Arc-length honesty.** The marker and the dashes are placed by distance travelled, not by
 *     sample index — the difference is invisible on a circle and glaring on a spline.
 *  3. **Framing.** The loop must clear the frame at the widest stroke and from every side, through
 *     the camera the demo opens with.
 */
class LinesPathsSceneTest {

    // ── The point set ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `control points sit on a circle of the loop radius`() {
        LinesPathsScene.controlPoints.forEach { point ->
            assertEquals(
                LinesPathsScene.LOOP_RADIUS,
                hypot(point.x, point.z),
                1e-4f,
            )
        }
    }

    @Test
    fun `the loop is three-dimensional, not a flat ring`() {
        val ys = LinesPathsScene.controlPoints.map { it.y }
        assertTrue("the loop is flat — it would read as a circle", ys.max() - ys.min() > 0.2f)
    }

    @Test
    fun `the ground track is the control points flattened to one plane`() {
        val track = LinesPathsScene.groundTrack
        assertEquals(LinesPathsScene.controlPoints.size, track.size)
        track.forEachIndexed { i, point ->
            assertEquals(LinesPathsScene.controlPoints[i].x, point.x, 0f)
            assertEquals(LinesPathsScene.controlPoints[i].z, point.z, 0f)
            assertEquals(LinesPathsScene.GROUND_Y, point.y, 0f)
        }
    }

    // ── Constant sample counts ────────────────────────────────────────────────────────────────

    @Test
    fun `every curve kind produces the same number of samples`() {
        CurveKind.entries.forEach { kind ->
            assertEquals(
                "$kind changed the point count — the tube would reallocate its buffers",
                LinesPathsScene.ROUTE_SAMPLES,
                LinesPathsScene.route(kind).size,
            )
        }
    }

    @Test
    fun `the three curve kinds are genuinely different shapes`() {
        val linear = LinesPathsScene.route(CurveKind.Linear)
        val rounded = LinesPathsScene.route(CurveKind.Rounded)
        val smooth = LinesPathsScene.route(CurveKind.Smooth)
        assertNotEquals(linear, rounded)
        assertNotEquals(rounded, smooth)
        assertNotEquals(linear, smooth)
    }

    // ── Linear ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the polyline passes exactly through every control point`() {
        val linear = LinesPathsScene.route(CurveKind.Linear)
        LinesPathsScene.controlPoints.forEachIndexed { i, control ->
            val sample = linear[i * LinesPathsScene.SAMPLES_PER_SPAN]
            assertEquals("control $i x", control.x, sample.x, 1e-5f)
            assertEquals("control $i y", control.y, sample.y, 1e-5f)
            assertEquals("control $i z", control.z, sample.z, 1e-5f)
        }
    }

    @Test
    fun `polyline samples between two control points are collinear with them`() {
        // What makes the "Polyline" mode honest: the straight runs are actually straight, so the
        // subdivision only adds vertices, it does not bend the shape.
        val linear = LinesPathsScene.linear(
            listOf(
                Position(0f, 0f, 0f),
                Position(3f, 0f, 0f),
                Position(3f, 3f, 0f),
            ),
            segments = 3,
        )
        assertEquals(9, linear.size)
        assertEquals(1f, linear[1].x, 1e-5f)
        assertEquals(2f, linear[2].x, 1e-5f)
        assertEquals(0f, linear[1].y, 1e-5f)
    }

    // ── Rounded ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `rounding cuts every corner — no sample reaches the control point itself`() {
        val rounded = LinesPathsScene.route(CurveKind.Rounded)
        LinesPathsScene.controlPoints.forEach { control ->
            val nearest = rounded.minOf { distance(it, control) }
            assertTrue(
                "a rounded route still touches a corner — the fillet did nothing",
                nearest > 1e-3f,
            )
        }
    }

    @Test
    fun `a rounded corner stays inside the triangle it cuts`() {
        // The fillet is a quadratic Bezier over (entry, corner, exit): by the convex-hull
        // property every sample must lie within that triangle, so rounding can never bulge
        // outside the original polyline.
        val rounded = LinesPathsScene.route(CurveKind.Rounded)
        val maxRadius = rounded.maxOf { hypot(it.x, it.z) }
        assertTrue(
            "rounding pushed the route outside the control circle",
            maxRadius <= LinesPathsScene.LOOP_RADIUS + 1e-3f,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a fillet that reaches past half a segment is rejected`() {
        LinesPathsScene.rounded(LinesPathsScene.controlPoints, fraction = 0.6f)
    }

    // ── Smooth ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the spline passes through every control point`() {
        val smooth = LinesPathsScene.route(CurveKind.Smooth)
        LinesPathsScene.controlPoints.forEach { control ->
            val nearest = smooth.minOf { distance(it, control) }
            assertTrue("the spline misses a control point by $nearest", nearest < 1e-3f)
        }
    }

    @Test
    fun `the spline does not repeat its first point at the end`() {
        // The closed tube joins the ends itself; a duplicated point would give it a zero-length
        // final segment and an undefined tangent there.
        val smooth = LinesPathsScene.route(CurveKind.Smooth)
        assertTrue(
            "the spline closes on itself — the tube would see a zero-length segment",
            distance(smooth.first(), smooth.last()) > 1e-3f,
        )
    }

    @Test
    fun `only the polyline has corners`() {
        // The measure that actually separates the three chips: the sharpest direction change
        // between consecutive samples. A polyline turns through a full exterior angle at each of
        // its eight control points; the rounded and spline routes spread the same total turning
        // over their samples, so no single joint is sharp. This is what a user sees, and it is
        // what a regression in either curve function would break first.
        assertTrue(
            "the polyline has no corners — it is not a polyline",
            maxTurnDegrees(CurveKind.Linear) > 30f,
        )
        assertTrue(
            "the spline has a corner in it",
            maxTurnDegrees(CurveKind.Smooth) < 10f,
        )
        assertTrue(
            "rounding left a corner uncut",
            maxTurnDegrees(CurveKind.Rounded) < 15f,
        )
    }

    @Test
    fun `no curve leaves the control circle`() {
        // The polyline and the spline touch it (they interpolate their control points); rounding
        // stays strictly inside because a quadratic Bezier never leaves the hull of its three
        // points. Nothing may exceed it, or the framing arithmetic — which assumes a half-extent
        // of LOOP_RADIUS plus the stroke — would under-estimate the scene and clip it.
        CurveKind.entries.forEach { kind ->
            val maxRadius = LinesPathsScene.route(kind).maxOf { hypot(it.x, it.z) }
            assertTrue(
                "$kind reaches $maxRadius, outside the ${LinesPathsScene.LOOP_RADIUS} circle",
                maxRadius <= LinesPathsScene.LOOP_RADIUS + 1e-4f,
            )
        }
    }

    // ── Arc-length sampling ───────────────────────────────────────────────────────────────────

    @Test
    fun `total length of a unit square loop is four`() {
        assertEquals(4f, LinesPathsScene.totalLength(unitSquare(), closed = true), 1e-4f)
    }

    @Test
    fun `total length of an open unit square is three`() {
        assertEquals(3f, LinesPathsScene.totalLength(unitSquare(), closed = false), 1e-4f)
    }

    @Test
    fun `sampling at zero returns the first point`() {
        val at = LinesPathsScene.sampleAt(unitSquare(), closed = true, distance = 0f)
        assertEquals(0f, distance(at, unitSquare().first()), 1e-5f)
    }

    @Test
    fun `sampling wraps around a closed path`() {
        val loop = unitSquare()
        val at = LinesPathsScene.sampleAt(loop, closed = true, distance = 4f)
        assertEquals(0f, distance(at, loop.first()), 1e-4f)
    }

    @Test
    fun `a negative distance folds back onto a closed path`() {
        // The trail starts *behind* the marker, so this path is exercised every frame.
        val loop = unitSquare()
        val behind = LinesPathsScene.sampleAt(loop, closed = true, distance = -0.5f)
        val ahead = LinesPathsScene.sampleAt(loop, closed = true, distance = 3.5f)
        assertEquals(0f, distance(behind, ahead), 1e-4f)
    }

    @Test
    fun `sampling clamps at both ends of an open path`() {
        val open = unitSquare()
        val before = LinesPathsScene.sampleAt(open, closed = false, distance = -10f)
        val after = LinesPathsScene.sampleAt(open, closed = false, distance = 10f)
        assertEquals(0f, distance(before, open.first()), 1e-5f)
        assertEquals(0f, distance(after, open.last()), 1e-5f)
    }

    @Test
    fun `samples advance at constant speed, whatever the curve`() {
        // The point of arc-length sampling: equal distance steps must produce equal-length
        // moves. A parameter-indexed marker fails this badly on a spline.
        CurveKind.entries.forEach { kind ->
            val route = LinesPathsScene.route(kind)
            val total = LinesPathsScene.totalLength(route, closed = true)
            val step = total / 64f
            val moves = (0 until 64).map { i ->
                distance(
                    LinesPathsScene.sampleAt(route, closed = true, distance = i * step),
                    LinesPathsScene.sampleAt(route, closed = true, distance = (i + 1) * step),
                )
            }
            // Chord vs arc: a step across a curved span measures slightly short, never long.
            moves.forEach { move ->
                assertTrue("$kind: a step of $move is not ~$step", abs(move - step) < step * 0.05f)
            }
        }
    }

    // ── Spans and dashes ──────────────────────────────────────────────────────────────────────

    @Test
    fun `a span covers the length asked for`() {
        val span = LinesPathsScene.span(unitSquare(), closed = true, 0f, 1f, samples = 33)
        val walked = LinesPathsScene.totalLength(span, closed = false)
        assertEquals(1f, walked, 1e-2f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a span of one sample is rejected`() {
        LinesPathsScene.span(unitSquare(), closed = true, 0f, 1f, samples = 1)
    }

    @Test
    fun `dashes are evenly pitched and all the same length`() {
        val loop = unitSquare()
        val dashes = LinesPathsScene.dashes(
            points = loop, closed = true, count = 8, dutyCycle = 0.5f, phase = 0f, samples = 3,
        )
        assertEquals(8, dashes.size)
        val lengths = dashes.map { LinesPathsScene.totalLength(it, closed = false) }
        val pitch = 4f / 8f
        lengths.forEach { assertEquals(pitch * 0.5f, it, 1e-2f) }
    }

    @Test
    fun `every dash has the demo's fixed sample count`() {
        val dashes = LinesPathsScene.dashes(
            points = LinesPathsScene.groundTrack,
            closed = true,
            count = LinesPathsScene.DASH_COUNT,
            dutyCycle = LinesPathsScene.DASH_DUTY_CYCLE,
            phase = 0.37f,
            samples = LinesPathsScene.DASH_SAMPLES,
        )
        assertEquals(LinesPathsScene.DASH_COUNT, dashes.size)
        dashes.forEach { assertEquals(LinesPathsScene.DASH_SAMPLES, it.size) }
    }

    @Test
    fun `advancing the phase by one pitch reproduces the pattern`() {
        // What makes a 0..1 animation loop seamless rather than jumping at the wrap.
        val loop = unitSquare()
        val at0 = LinesPathsScene.dashes(loop, true, 8, 0.5f, 0f, 3)
        val at1 = LinesPathsScene.dashes(loop, true, 8, 0.5f, 1f, 3)
        at0.forEachIndexed { i, dash ->
            // Dash i at phase 0 is dash i-1 at phase 1 — the whole set shifted by one slot.
            val shifted = at1[(i - 1 + 8) % 8]
            dash.forEachIndexed { j, point ->
                assertEquals("dash $i sample $j", 0f, distance(point, shifted[j]), 1e-4f)
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a duty cycle of one — no gaps — is rejected`() {
        LinesPathsScene.dashes(unitSquare(), true, 8, dutyCycle = 1f, phase = 0f, samples = 3)
    }

    // ── Stroke ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `stroke millimetres convert to a radius in metres`() {
        // 16 mm of stroke *diameter* is 8 mm of tube radius.
        assertEquals(0.008f, LinesPathsScene.strokeRadius(16f), 1e-6f)
    }

    @Test
    fun `the default stroke is inside the slider range`() {
        assertTrue(LinesPathsScene.DEFAULT_STROKE_MM >= LinesPathsScene.MIN_STROKE_MM)
        assertTrue(LinesPathsScene.DEFAULT_STROKE_MM <= LinesPathsScene.MAX_STROKE_MM)
    }

    @Test
    fun `even the thinnest stroke is thicker than a device pixel`() {
        // The regression this whole rebuild exists to prevent: `PrimitiveType.LINES` is 1 px.
        val pixels = pixelsOnPhone(LinesPathsScene.MIN_STROKE_MM)
        assertTrue("the thinnest stroke is $pixels px — barely better than LINES", pixels > 3.5f)
    }

    @Test
    fun `the default stroke reads at nearly ten pixels`() {
        val pixels = pixelsOnPhone(LinesPathsScene.DEFAULT_STROKE_MM)
        assertTrue("the default stroke is only $pixels px wide", pixels > 9f)
    }

    // ── Framing ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the camera opens at the fitted distance, looking down on the loop`() {
        val distance = LinesPathsScene.cameraDistance(PHONE_FREE_ASPECT)
        val eye = LinesPathsScene.cameraHome(distance)
        assertEquals(distance, length(eye), 1e-3f)
        assertEquals(
            LinesPathsScene.CAMERA_ELEVATION_DEGREES,
            degrees(asin(eye.y / distance)),
            1e-2f,
        )
    }

    @Test
    fun `the loop fills most of a phone-portrait frame without touching the edges`() {
        for (aspect in listOf(PHONE_FREE_ASPECT, PHONE_PORTRAIT_ASPECT)) {
            val (across, _) = widestReach(aspect)
            assertTrue("aspect $aspect: the scene fills only ${across * 100}% — too small", across > 0.55f)
            assertTrue("aspect $aspect: the scene fills ${across * 100}% — too tight", across < 0.85f)
        }
    }

    @Test
    fun `going round the loop never clips the widest stroke, whatever the free area`() {
        // From the narrowest portrait phone to a phone held sideways.
        for (aspect in listOf(NARROWEST_EXPECTED_ASPECT, PHONE_FREE_ASPECT, 1.5f, 3f)) {
            val (across, up) = widestReach(aspect)
            assertTrue("aspect $aspect: clipped on the sides, ${across * 100}%", across < 1f)
            assertTrue("aspect $aspect: clipped at the top or bottom, ${up * 100}%", up < 1f)
        }
    }

    @Test
    fun `labels and dimension bracket stay inside every viewport across a full turn`() {
        for (aspect in listOf(NARROWEST_EXPECTED_ASPECT, PHONE_FREE_ASPECT, 1.5f, 3f)) {
            val (across, up) = widestLabelReach(aspect)
            assertTrue("aspect $aspect: labels clipped on the sides, ${across * 100}%", across < 1f)
            assertTrue("aspect $aspect: labels clipped at top or bottom, ${up * 100}%", up < 1f)
        }
    }

    @Test
    fun `text nodes match the 4 to 1 canvas aspect and the dimension shaft clears its pill`() {
        assertEquals(4f, LinesPathsScene.CURVE_LABEL_WIDTH / LinesPathsScene.CURVE_LABEL_HEIGHT, 1e-4f)
        assertEquals(4f, LinesPathsScene.ELEVATION_LABEL_WIDTH / LinesPathsScene.ELEVATION_LABEL_HEIGHT, 1e-4f)
        assertEquals(4f, LinesPathsScene.GROUND_LABEL_WIDTH / LinesPathsScene.GROUND_LABEL_HEIGHT, 1e-4f)
        assertEquals(8f / 3f, LinesPathsScene.MARKER_PIN_WIDTH / LinesPathsScene.MARKER_PIN_HEIGHT, 1e-4f)

        val topShaftEndY = LinesPathsScene.elevationBracketSegments[2][1].y
        val bottomShaftStartY = LinesPathsScene.elevationBracketSegments[3][0].y
        val shaftGap = topShaftEndY - bottomShaftStartY
        assertTrue(
            "dimension shaft gap ($shaftGap m) must exceed pill height (${LinesPathsScene.ELEVATION_LABEL_HEIGHT} m)",
            shaftGap > LinesPathsScene.ELEVATION_LABEL_HEIGHT,
        )
        assertEquals(-LinesPathsScene.GROUND_Y, LinesPathsScene.ELEVATION_METERS, 1e-5f)
        assertEquals(
            LinesPathsScene.totalLength(LinesPathsScene.groundTrack, closed = true),
            LinesPathsScene.groundTrackLength,
            1e-5f,
        )
    }

    @Test
    fun `the scene lift centres the composition on the camera axis`() {
        // Route top and ground track bottom must straddle y = 0 once lifted.
        val top = LinesPathsScene.LOOP_WAVE + LinesPathsScene.SCENE_LIFT
        val bottom = LinesPathsScene.GROUND_Y + LinesPathsScene.SCENE_LIFT
        assertEquals("the scene is not vertically centred", 0f, top + bottom, 0.02f)
    }

    // ── QA determinism ────────────────────────────────────────────────────────────────────────

    @Test
    fun `the frozen QA phase does not park the marker on a control point`() {
        // A marker sitting on top of a control-point sphere would hide it, and the render
        // golden would silently stop covering one of the four elements on screen.
        val route = LinesPathsScene.route(CurveKind.Smooth)
        val total = LinesPathsScene.totalLength(route, closed = true)
        val marker = LinesPathsScene.sampleAt(
            route, closed = true, distance = LinesPathsScene.STATIC_PROGRESS * total,
        )
        val nearest = LinesPathsScene.controlPoints.minOf { distance(it, marker) }
        assertTrue(
            "the frozen marker sits $nearest m from a control point — it would hide it",
            nearest > LinesPathsScene.MARKER_RADIUS + LinesPathsScene.POINT_RADIUS,
        )
    }

    // ── Fixtures ──────────────────────────────────────────────────────────────────────────────

    /** Half of what the demo's lens shows of a unit-distance plane, vertically. */
    private val tanY = tan(Math.toRadians(verticalFovDegreesForFocalLength(LinesPathsScene.FOCAL_LENGTH_MM) / 2.0))
        .toFloat()

    /** Width, in pixels of a 1080-wide portrait phone, of a stroke at the center of the opening shot. */
    private fun pixelsOnPhone(strokeMillimeters: Float): Float {
        val frameWidth = 2f * LinesPathsScene.cameraDistance(PHONE_FREE_ASPECT) * tanY * PHONE_FREE_ASPECT
        return 2f * LinesPathsScene.strokeRadius(strokeMillimeters) / (frameWidth / 1080f)
    }

    /**
     * Largest share of the half-frame — across, then up — that anything drawn reaches while the
     * scene makes a full turn in front of the camera the demo opens with. Every curve kind, the
     * widest stroke, the marker's radius everywhere it travels.
     */
    private fun widestReach(aspect: Float): Pair<Float, Float> {
        val distance = LinesPathsScene.cameraDistance(aspect)
        val back = normalize(LinesPathsScene.cameraHome(distance))
        val right = normalize(cross(Position(0f, 1f, 0f), back))
        val up = cross(back, right)
        val stroke = LinesPathsScene.strokeRadius(LinesPathsScene.MAX_STROKE_MM)
        val drawn = CurveKind.entries.flatMap { LinesPathsScene.route(it) }
            .map { it to maxOf(LinesPathsScene.MARKER_RADIUS, stroke) } +
            LinesPathsScene.groundTrack.map { it to stroke * LinesPathsScene.GROUND_STROKE_RATIO }
        var across = 0f
        var upward = 0f
        for (turn in 0 until 360 step 15) {
            val angle = Math.toRadians(turn.toDouble()).toFloat()
            for ((point, radius) in drawn) {
                val turned = Position(
                    x = point.x * cos(angle) + point.z * sin(angle),
                    y = point.y + LinesPathsScene.SCENE_LIFT,
                    z = point.z * cos(angle) - point.x * sin(angle),
                )
                val depth = distance - dot(turned, back)
                across = maxOf(across, (abs(dot(turned, right)) + radius) / (depth * tanY * aspect))
                upward = maxOf(upward, (abs(dot(turned, up)) + radius) / (depth * tanY))
            }
        }
        return across to upward
    }

    private fun widestLabelReach(aspect: Float): Pair<Float, Float> {
        val distance = LinesPathsScene.cameraDistance(aspect)
        val back = normalize(LinesPathsScene.cameraHome(distance))
        val right = normalize(cross(Position(0f, 1f, 0f), back))
        val up = cross(back, right)

        fun billboardCorners(center: Position, width: Float, height: Float): List<Position> {
            val hw = width * 0.5f
            val hh = height * 0.5f
            return listOf(-hw to -hh, hw to -hh, -hw to hh, hw to hh).map { (sx, sy) ->
                Position(
                    x = center.x + right.x * sx + up.x * sy,
                    y = center.y + right.y * sx + up.y * sy,
                    z = center.z + right.z * sx + up.z * sy,
                )
            }
        }

        val yaw = Math.toRadians(LinesPathsScene.GROUND_LABEL_YAW_DEGREES.toDouble()).toFloat()
        val floorRight = Position(cos(yaw), 0f, -sin(yaw))
        val floorUp = Position(-sin(yaw), 0f, -cos(yaw))
        val floorCorners = listOf(
            -LinesPathsScene.GROUND_LABEL_WIDTH * 0.5f to -LinesPathsScene.GROUND_LABEL_HEIGHT * 0.5f,
            LinesPathsScene.GROUND_LABEL_WIDTH * 0.5f to -LinesPathsScene.GROUND_LABEL_HEIGHT * 0.5f,
            -LinesPathsScene.GROUND_LABEL_WIDTH * 0.5f to LinesPathsScene.GROUND_LABEL_HEIGHT * 0.5f,
            LinesPathsScene.GROUND_LABEL_WIDTH * 0.5f to LinesPathsScene.GROUND_LABEL_HEIGHT * 0.5f,
        ).map { (sx, sy) ->
            Position(
                x = LinesPathsScene.groundLabelPosition.x + floorRight.x * sx + floorUp.x * sy,
                y = LinesPathsScene.groundLabelPosition.y,
                z = LinesPathsScene.groundLabelPosition.z + floorRight.z * sx + floorUp.z * sy,
            )
        }

        val markerPinCorners = CurveKind.entries.flatMap { LinesPathsScene.route(it) }.flatMap { point ->
            billboardCorners(
                Position(point.x, point.y + LinesPathsScene.MARKER_PIN_OFFSET_Y, point.z),
                LinesPathsScene.MARKER_PIN_WIDTH,
                LinesPathsScene.MARKER_PIN_HEIGHT,
            )
        }

        val labelPoints = billboardCorners(
            LinesPathsScene.curveLabelPosition,
            LinesPathsScene.CURVE_LABEL_WIDTH,
            LinesPathsScene.CURVE_LABEL_HEIGHT,
        ) + LinesPathsScene.curveLabelTick + billboardCorners(
            LinesPathsScene.elevationLabelPosition,
            LinesPathsScene.ELEVATION_LABEL_WIDTH,
            LinesPathsScene.ELEVATION_LABEL_HEIGHT,
        ) + LinesPathsScene.elevationBracketSegments.flatten() + floorCorners + markerPinCorners

        var across = 0f
        var upward = 0f
        for (turn in 0 until 360 step 15) {
            val angle = Math.toRadians(turn.toDouble()).toFloat()
            for (point in labelPoints) {
                val turned = Position(
                    x = point.x * cos(angle) + point.z * sin(angle),
                    y = point.y + LinesPathsScene.SCENE_LIFT,
                    z = point.z * cos(angle) - point.x * sin(angle),
                )
                val depth = distance - dot(turned, back)
                across = maxOf(across, abs(dot(turned, right)) / (depth * tanY * aspect))
                upward = maxOf(upward, abs(dot(turned, up)) / (depth * tanY))
            }
        }
        return across to upward
    }

    private fun unitSquare() = listOf(
        Position(0f, 0f, 0f),
        Position(1f, 0f, 0f),
        Position(1f, 0f, 1f),
        Position(0f, 0f, 1f),
    )

    /** Sharpest direction change, in degrees, between consecutive samples of a closed route. */
    private fun maxTurnDegrees(kind: CurveKind): Float {
        val route = LinesPathsScene.route(kind)
        val steps = route.indices.map { route[(it + 1) % route.size] - route[it] }
        assertTrue("$kind repeats a point", steps.all { length(it) > 0f })
        return steps.indices.maxOf { degrees(angle(steps[it], steps[(it + 1) % steps.size])) }
    }

    private companion object {
        /** Free area between the title row and the controls on a 360 × 800 dp phone. */
        const val PHONE_FREE_ASPECT = 0.85f
    }
}
