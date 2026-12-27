package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.fitOrbitRadius
import io.github.sceneview.math.Position
import io.github.sceneview.math.catmullRomSpline
import io.github.sceneview.math.quadraticBezier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The three ways [LinesPathsScene] turns the same eight control points into a route, and the
 * chip label each one shows in [io.github.sceneview.demo.demos.LinesPathsDemo]'s picker.
 *
 * They are the three curve families a 3D app actually needs, in increasing order of smoothness:
 * a raw **polyline**, a polyline with **rounded corners** (quadratic Bezier fillets on straight
 * runs — the shape of a road or a wire loom), and an interpolating **spline** through every
 * point (centripetal Catmull-Rom). Picking between them is the demo's central lesson, so it is
 * a control rather than a hard-coded choice.
 */
internal enum class CurveKind(@androidx.annotation.StringRes val label: Int) {
    Linear(R.string.ui_polyline),
    Rounded(R.string.ui_rounded),
    Smooth(R.string.ui_spline),
}

/**
 * Geometry, arc-length sampling and framing arithmetic behind
 * [io.github.sceneview.demo.demos.LinesPathsDemo].
 *
 * Everything here is pure Kotlin over [Position] — no Compose, no Filament — so
 * `LinesPathsSceneTest` can assert the curves close, the dashes stay inside the path and the
 * whole composition fits a phone-portrait frame, none of which is observable from a screenshot
 * that "renders something".
 *
 * ### What the scene is
 *
 * Eight control points on a circle of [LOOP_RADIUS], lifted by a two-period sine wave of
 * [LOOP_WAVE] so the loop is genuinely three-dimensional rather than a ring seen edge-on. From
 * them the demo draws four things, each demonstrating one primitive:
 *
 * | Element | What it shows |
 * |---|---|
 * | Route | a closed path — polyline, rounded or spline — swept as a tube |
 * | Marker + trail | a point and a sub-path sampled by **arc length** along that route |
 * | Ground track | a straight-segment polyline, drawn **dashed** and marching |
 * | Control points | the point set the whole thing is built from |
 *
 * ### Why arc length and not parameter
 *
 * A marker driven by "index into the sample list" crawls through the tight parts of a spline
 * and sprints through the straight ones, because Catmull-Rom samples are evenly spaced in
 * *parameter*, not in distance. [sampleAt] walks the polyline's cumulative length instead, so
 * the marker moves at constant speed and the dashes keep a constant pitch whichever curve is
 * selected — and [span] returns a **fixed** number of samples, which is what lets the demo
 * re-upload a dash every frame without reallocating its index buffer.
 *
 * ### Framing
 *
 * The route sweeps a circle about +Y, so its horizontal half-extent is rotation-invariant and
 * equals [LOOP_RADIUS] plus the stroke radius — the widest the scene can ever be.
 * [cameraDistance] fits it to the area the controls leave free, and `LinesPathsSceneTest` turns
 * the whole scene in front of that camera to pin the margin it delivers.
 *
 * **Precondition:** the demo passes `autoCenterContent = false` and lifts the scene by
 * [SCENE_LIFT] itself. The dashes move every frame, so letting the library re-centre on a
 * bounding box that changes 60 times a second would make the whole composition breathe.
 */
internal object LinesPathsScene {

    // ── The point set ─────────────────────────────────────────────────────────────────────────

    /** Number of control points the route is built from. */
    const val CONTROL_COUNT = 8

    /** Radius of the control-point circle in the XZ plane, in metres. */
    const val LOOP_RADIUS = 0.62f

    /** Peak vertical excursion of the control points, in metres. */
    const val LOOP_WAVE = 0.20f

    /** Height of the dashed ground track below the loop's centre plane, in metres. */
    const val GROUND_Y = -0.42f

    /**
     * Vertical offset applied to the whole scene so its bounding box straddles the origin.
     *
     * The route spans ±[LOOP_WAVE] and the ground track sits at [GROUND_Y], so the union's
     * centre is `(LOOP_WAVE + GROUND_Y) / 2` ≈ −0.11 m; lifting by the negation of that puts
     * the composition on the camera's axis without asking the library to re-centre it.
     */
    const val SCENE_LIFT = 0.11f

    /**
     * The eight control points: a circle in XZ lifted by two full sine periods.
     *
     * Two periods (not one) so that every quarter of the loop reads differently from a 3/4
     * camera — one period gives a tilted ellipse, which is indistinguishable from a flat ring.
     */
    val controlPoints: List<Position> = List(CONTROL_COUNT) { i ->
        val angle = i.toFloat() / CONTROL_COUNT * TAU
        Position(
            x = cos(angle) * LOOP_RADIUS,
            y = sin(angle * 2f) * LOOP_WAVE,
            z = sin(angle) * LOOP_RADIUS,
        )
    }

    /**
     * The dashed ground track: the control points flattened onto `y = `[GROUND_Y].
     *
     * Deliberately *not* re-sampled — it stays an eight-segment polyline with visible corners,
     * so the screen shows a straight-segment polyline next to a smooth spline built from the
     * very same points.
     */
    val groundTrack: List<Position> = controlPoints.map { Position(it.x, GROUND_Y, it.z) }

    // ── Curves ────────────────────────────────────────────────────────────────────────────────

    /**
     * Samples every curve kind emits **per control point**.
     *
     * Deliberately shared by all three, so `route()` always returns exactly
     * `CONTROL_COUNT * SAMPLES_PER_SPAN` positions whichever kind is selected. That is not
     * cosmetic: a `Tube`'s Filament vertex buffer is allocated for a fixed vertex count, so a
     * curve change that kept the same count re-uploads into the buffers it already owns, while
     * one that changed it would need the whole renderable rebuilt. Switching curve type is the
     * demo's headline control — it has to be instant, and it has to not leak GPU buffers.
     */
    const val SAMPLES_PER_SPAN = 24

    /**
     * How far into each adjacent segment a [CurveKind.Rounded] fillet reaches, as a fraction of
     * that segment. Must stay below `0.5` or neighbouring fillets would overlap and the
     * "straight run between corners" the mode exists to show would disappear.
     */
    const val FILLET_FRACTION = 0.35f

    /** Total samples in a route, whatever its [CurveKind]. */
    const val ROUTE_SAMPLES = CONTROL_COUNT * SAMPLES_PER_SPAN

    /**
     * The closed route through [controlPoints] for a given [kind].
     *
     * The returned list is the *open* form of a closed loop — the first point is not repeated
     * at the end, because the tube that draws it is built with `closed = true` and joins the
     * ends itself. Every element of the demo that walks the route ([sampleAt], [span],
     * [dashes]) therefore also passes `closed = true`.
     *
     * Always [ROUTE_SAMPLES] long. See [SAMPLES_PER_SPAN].
     */
    fun route(kind: CurveKind): List<Position> = when (kind) {
        CurveKind.Linear -> linear(controlPoints, SAMPLES_PER_SPAN)
        CurveKind.Rounded -> rounded(controlPoints, FILLET_FRACTION, SAMPLES_PER_SPAN)
        CurveKind.Smooth -> smooth(controlPoints, SAMPLES_PER_SPAN)
    }

    /**
     * The closed polyline through [points], subdivided into [segments] evenly spaced samples per
     * side.
     *
     * Subdivision — rather than re-sampling the whole loop at a constant arc length — is what
     * keeps every control point *exactly* on a sample, so the corners stay sharp. A constant-
     * arc-length resampling would step over most corners and quietly round them off, turning the
     * one mode that is supposed to look like a polyline into a bad spline.
     */
    fun linear(points: List<Position>, segments: Int = SAMPLES_PER_SPAN): List<Position> {
        require(points.size >= 2) { "a polyline needs at least 2 control points" }
        require(segments >= 1) { "segments must be >= 1" }
        val count = points.size
        return buildList {
            for (i in 0 until count) {
                val from = points[i]
                val to = points[(i + 1) % count]
                // Half-open: the segment's end point is the next segment's start, so emitting it
                // here would duplicate every control point and desynchronise the sample count.
                for (s in 0 until segments) {
                    add(from + (to - from) * (s.toFloat() / segments))
                }
            }
        }
    }

    /**
     * A closed centripetal Catmull-Rom spline through every point of [points], [segments]
     * samples per span.
     *
     * `catmullRomSpline` needs one control point of context on each side and returns a curve
     * that *ends* on its last interior point, so the ring is padded by wrapping — last point in
     * front, first two behind. Its final sample lands back on `points[0]`, which the closed tube
     * would draw twice, so it is dropped.
     */
    fun smooth(points: List<Position>, segments: Int = SAMPLES_PER_SPAN): List<Position> {
        require(points.size >= 3) { "a closed spline needs at least 3 control points" }
        require(segments >= 1) { "segments must be >= 1" }
        val padded = listOf(points.last()) + points + listOf(points[0], points[1])
        return catmullRomSpline(padded, segments).dropLast(1)
    }

    /**
     * [points] with every corner replaced by a quadratic Bezier fillet, [segments] samples each.
     *
     * Each corner contributes its samples from [fraction] of the way back along the incoming
     * segment, through the corner itself as the Bezier handle, to [fraction] of the way along
     * the outgoing one. The straight runs between corners are left implicit — consecutive
     * fillets are joined by a single segment, which is exactly the straight line the mode is
     * meant to show.
     */
    fun rounded(
        points: List<Position>,
        fraction: Float = FILLET_FRACTION,
        segments: Int = SAMPLES_PER_SPAN,
    ): List<Position> {
        require(points.size >= 3) { "a closed rounded path needs at least 3 control points" }
        require(fraction > 0f && fraction < 0.5f) { "fraction must be in (0, 0.5), was $fraction" }
        require(segments >= 2) { "segments must be >= 2, was $segments" }
        val count = points.size
        return buildList {
            for (i in 0 until count) {
                val corner = points[i]
                val previous = points[(i - 1 + count) % count]
                val next = points[(i + 1) % count]
                val entry = corner + (previous - corner) * fraction
                val exit = corner + (next - corner) * fraction
                for (s in 0 until segments) {
                    add(quadraticBezier(entry, corner, exit, s.toFloat() / (segments - 1)))
                }
            }
        }
    }

    // ── Arc-length sampling ───────────────────────────────────────────────────────────────────

    /** Total length of the polyline through [points], including the closing segment when [closed]. */
    fun totalLength(points: List<Position>, closed: Boolean): Float {
        require(points.size >= 2) { "a path needs at least 2 points" }
        var total = 0f
        for (i in 0 until segmentCount(points.size, closed)) {
            total += segmentLength(points[i], points[(i + 1) % points.size])
        }
        return total
    }

    /**
     * The position [distance] metres along the polyline through [points].
     *
     * The distance wraps when [closed] and clamps to the ends otherwise, so a caller animating a
     * loop can just keep adding without a modulo of its own.
     */
    fun sampleAt(points: List<Position>, closed: Boolean, distance: Float): Position {
        require(points.size >= 2) { "a path needs at least 2 points" }
        val total = totalLength(points, closed)
        if (total <= 0f) return points[0]
        var remaining = if (closed) {
            // `rem` keeps the sign of the dividend, so a negative offset (a trail behind the
            // marker) would land outside the path; the extra `+ total` folds it back in.
            ((distance % total) + total) % total
        } else {
            distance.coerceIn(0f, total)
        }
        for (i in 0 until segmentCount(points.size, closed)) {
            val from = points[i]
            val to = points[(i + 1) % points.size]
            val length = segmentLength(from, to)
            if (remaining <= length || length <= 0f) {
                val t = if (length > 0f) remaining / length else 0f
                return from + (to - from) * t
            }
            remaining -= length
        }
        return points[if (closed) 0 else points.size - 1]
    }

    /**
     * A sub-path of [points]: [samples] positions evenly spaced by arc length, covering
     * [length] metres from [startDistance].
     *
     * The sample count is fixed by the caller and independent of where the span falls, which is
     * the whole point: a dash re-generated every frame keeps the same vertex count, so
     * `Tube.update` re-uploads into the buffers it already owns instead of reallocating them.
     */
    fun span(
        points: List<Position>,
        closed: Boolean,
        startDistance: Float,
        length: Float,
        samples: Int,
    ): List<Position> {
        require(samples >= 2) { "a span needs at least 2 samples, was $samples" }
        return List(samples) { i ->
            sampleAt(points, closed, startDistance + length * i / (samples - 1))
        }
    }

    /**
     * [count] evenly pitched dashes along the polyline through [points].
     *
     * @param dutyCycle Fraction of each pitch that is ink rather than gap, in `(0, 1)`.
     * @param phase Offset along the path expressed in pitches — advancing it by 1 marches the
     *              pattern forward by exactly one dash, so an animation that loops `0..1` is
     *              seamless.
     * @param samples Positions per dash. 2 is enough on a straight run; 3 keeps a dash that
     *                straddles a corner from cutting it.
     */
    fun dashes(
        points: List<Position>,
        closed: Boolean,
        count: Int,
        dutyCycle: Float,
        phase: Float,
        samples: Int,
    ): List<List<Position>> {
        require(count >= 1) { "count must be >= 1, was $count" }
        require(dutyCycle > 0f && dutyCycle < 1f) { "dutyCycle must be in (0, 1), was $dutyCycle" }
        val pitch = totalLength(points, closed) / count
        val ink = pitch * dutyCycle
        return List(count) { i ->
            span(points, closed, (phase + i) * pitch, ink, samples)
        }
    }

    // ── Animation ─────────────────────────────────────────────────────────────────────────────

    /** Dashes on the ground track. Eight corners, two dashes per side reads as a track. */
    const val DASH_COUNT = 16

    /** Ink fraction of each dash pitch — a dash slightly longer than its gap. */
    const val DASH_DUTY_CYCLE = 0.55f

    /** Samples per dash: a mid-point so a dash straddling a corner bends instead of cutting it. */
    const val DASH_SAMPLES = 3

    /** Length of the marker's trail as a fraction of the route, so it scales with the curve. */
    const val TRAIL_FRACTION = 0.10f

    /** Samples in the trail. Enough to hug the tightest part of a spline without faceting. */
    const val TRAIL_SAMPLES = 14

    /** Radius of the travelling marker, in metres. */
    const val MARKER_RADIUS = 0.045f

    /** Radius of a control-point marker, in metres. */
    const val POINT_RADIUS = 0.032f

    /**
     * Progress the animation freezes at in `DemoSettings.qaMode`.
     *
     * Not `0`: at zero the marker sits exactly on `controlPoints[0]`, hiding the control-point
     * marker underneath it — a screenshot golden that silently stops testing one of the four
     * elements. A quarter-turn-ish offset keeps every element visible in every capture.
     */
    const val STATIC_PROGRESS = 0.22f

    // ── Stroke width ──────────────────────────────────────────────────────────────────────────

    /**
     * Thinnest stroke the slider offers, in millimeters of **diameter**.
     *
     * The floor is a product decision, not a range: at [cameraDistance] on a 1080-wide portrait
     * phone this projects to ~4 px, so even the thinnest setting is unambiguously a line (#3397).
     */
    const val MIN_STROKE_MM = 8f

    /** Thickest stroke the slider offers, in millimeters of **diameter** — ~17 px. */
    const val MAX_STROKE_MM = 36f

    /**
     * Default stroke, in millimetres of diameter.
     *
     * 22 mm at [cameraDistance] projects to ~10 px on a 1080-wide portrait phone — a stroke you
     * cannot miss, unlike `PrimitiveType.LINES`, 1 px wide at any distance (#3397).
     */
    const val DEFAULT_STROKE_MM = 22f

    /** Sides of the tube cross-section. 10 reads as round at the thickest stroke. */
    const val TUBE_SEGMENTS = 10

    /** Converts a stroke **diameter** in millimetres to the tube **radius** in metres. */
    fun strokeRadius(millimetres: Float): Float {
        require(millimetres > 0f) { "stroke must be > 0 mm, was $millimetres" }
        return millimetres / 2000f
    }

    /** The ground track is drawn quieter than the route — this fraction of the main stroke. */
    const val GROUND_STROKE_RATIO = 0.56f

    // ── Framing ───────────────────────────────────────────────────────────────────────────────

    /** The camera's lens, in millimeters. Longer than SceneView's 28 mm, so the loop looks less stretched. */
    const val FOCAL_LENGTH_MM = 37.0

    /**
     * How far above the loop's plane the camera opens.
     *
     * Measured on the QA emulator, not chosen: at 18° the loop goes nearly edge-on and reads as an
     * arc rather than a closed path, and the dashed ground track collapses onto the route instead
     * of sitting below it. 27° keeps both readable from every side while still showing the loop's
     * depth rather than flattening it into a plan view.
     */
    const val CAMERA_ELEVATION_DEGREES = 27f

    /** How far round the loop the camera opens: a quarter view, never square to an axis. */
    const val CAMERA_AZIMUTH_DEGREES = 26f

    /**
     * Vertical excursion from the ground track plane up to `controlPoints[0]` (`y = 0`),
     * in metres — annotated by the vertical elevation dimension bracket on the right flank.
     */
    const val ELEVATION_METERS = -GROUND_Y

    /** Width and height of the camera-facing curve identity pill (`4:1` matches `TextNode`'s bitmap). */
    const val CURVE_LABEL_WIDTH = 0.76f
    const val CURVE_LABEL_HEIGHT = 0.19f
    private const val CURVE_LABEL_VERTEX_INDEX = 5
    private const val CURVE_LABEL_Y = 0.41f

    /** Position of the floating curve identity badge above the back-left peak. */
    val curveLabelPosition: Position = controlPoints[CURVE_LABEL_VERTEX_INDEX].let {
        Position(it.x, CURVE_LABEL_Y, it.z)
    }

    /** Short vertical witness tick connecting the back-left peak up to the curve badge. */
    val curveLabelTick: List<Position> = controlPoints[CURVE_LABEL_VERTEX_INDEX].let { peak ->
        listOf(
            Position(peak.x, peak.y + 0.015f, peak.z),
            Position(peak.x, CURVE_LABEL_Y - CURVE_LABEL_HEIGHT * 0.5f, peak.z),
        )
    }

    /** Width and height of the vertical elevation dimension pill (`4:1` matches `TextNode`). */
    const val ELEVATION_LABEL_WIDTH = 0.44f
    const val ELEVATION_LABEL_HEIGHT = 0.11f
    private const val ELEVATION_LABEL_X = 0.71f
    private const val ELEVATION_TICK_START_X = 0.655f
    private const val ELEVATION_TICK_END_X = 0.745f
    private const val ELEVATION_GAP_HALF = 0.065f

    /** Centre of the architectural elevation dimension pill outside `controlPoints[0]`. */
    val elevationLabelPosition: Position = Position(ELEVATION_LABEL_X, GROUND_Y * 0.5f, 0f)

    /** Top and bottom horizontal witness ticks and split vertical shaft for the elevation dimension. */
    val elevationBracketSegments: List<List<Position>> = listOf(
        listOf(Position(ELEVATION_TICK_START_X, 0f, 0f), Position(ELEVATION_TICK_END_X, 0f, 0f)),
        listOf(Position(ELEVATION_TICK_START_X, GROUND_Y, 0f), Position(ELEVATION_TICK_END_X, GROUND_Y, 0f)),
        listOf(Position(ELEVATION_LABEL_X, 0f, 0f), Position(ELEVATION_LABEL_X, GROUND_Y * 0.5f + ELEVATION_GAP_HALF, 0f)),
        listOf(Position(ELEVATION_LABEL_X, GROUND_Y * 0.5f - ELEVATION_GAP_HALF, 0f), Position(ELEVATION_LABEL_X, GROUND_Y, 0f)),
    )

    /** World-space width, height and vertical lift of the moving marker's callout `BillboardNode`. */
    const val MARKER_PIN_WIDTH = 0.50f
    const val MARKER_PIN_HEIGHT = 0.1875f
    const val MARKER_PIN_OFFSET_Y = 0.145f

    /** Width, height and rotation of the flat stenciled ground-track caption in XZ. */
    const val GROUND_LABEL_WIDTH = 1.20f
    const val GROUND_LABEL_HEIGHT = 0.30f
    const val GROUND_LABEL_YAW_DEGREES = 22.5f
    private const val GROUND_LABEL_OUTSET = 0.16f
    private const val GROUND_LABEL_LIFT = 0.002f

    /** Total arc length of the octagonal dashed [groundTrack], in metres. */
    val groundTrackLength: Float by lazy { totalLength(groundTrack, closed = true) }

    /**
     * Centre of the ground-track caption, laid parallel to the front octagon edge `1 -> 2`
     * just outside the dashed track in the floor plane (`y = GROUND_Y + 0.002 m`).
     */
    val groundLabelPosition: Position = run {
        val midX = (groundTrack[1].x + groundTrack[2].x) * 0.5f
        val midZ = (groundTrack[1].z + groundTrack[2].z) * 0.5f
        val radialLength = sqrt(midX * midX + midZ * midZ)
        Position(
            x = midX + (midX / radialLength) * GROUND_LABEL_OUTSET,
            y = GROUND_Y + GROUND_LABEL_LIFT,
            z = midZ + (midZ / radialLength) * GROUND_LABEL_OUTSET,
        )
    }

    /** Width and depth of the box the camera is fitted to: the loop, ticks and ground label included. */
    private const val FRAMING_EXTENT_XZ = 1.36f

    /** Height of that box, from under the ground track to the top of the curve badge. */
    private const val FRAMING_EXTENT_Y = 0.76f

    /** Share of the free area that box spans once swept about +Y; the loop itself spans ~62 %. */
    private const val FRAMING_FILL = 0.88f

    /**
     * How far the camera stands, in meters, to frame the scene in a free area of this [aspect]
     * (width over height). Fitted for a full turn: going round the loop never clips it.
     */
    fun cameraDistance(aspect: Float): Float = fitOrbitRadius(
        extentX = FRAMING_EXTENT_XZ,
        extentY = FRAMING_EXTENT_Y,
        extentZ = FRAMING_EXTENT_XZ,
        aspect = aspect,
        elevationDegrees = CAMERA_ELEVATION_DEGREES,
        fill = FRAMING_FILL,
        focalLengthMm = FOCAL_LENGTH_MM,
    )

    /** Where the camera opens, and where Recenter brings it back: [distance] meters from the origin. */
    fun cameraHome(distance: Float): Position {
        val azimuth = CAMERA_AZIMUTH_DEGREES / 360f * TAU
        val elevation = CAMERA_ELEVATION_DEGREES / 360f * TAU
        return Position(
            x = distance * sin(azimuth) * cos(elevation),
            y = distance * sin(elevation),
            z = distance * cos(azimuth) * cos(elevation),
        )
    }

    // ── Internals ─────────────────────────────────────────────────────────────────────────────

    private const val TAU = 2f * PI.toFloat()

    private fun segmentCount(pointCount: Int, closed: Boolean) =
        if (closed) pointCount else pointCount - 1

    private fun segmentLength(a: Position, b: Position): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}
