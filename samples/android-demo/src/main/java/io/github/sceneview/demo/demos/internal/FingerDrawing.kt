package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.length
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One point of a stroke: where the finger was, and how thick the paint is there.
 *
 * @param position Centre of the stroke, in the space the stroke is drawn in (world space in
 *                 the 3D mode, the stroke's anchor in AR).
 * @param radius   Half the thickness at that point, same unit.
 */
internal data class StrokePoint(val position: Position, val radius: Float)

/**
 * One mesh of paint: a stroke from pen-down to pen-up, or one piece of a stroke too long for
 * a single mesh (see [Drawing.penMove]).
 *
 * A value type: adding a point makes a new [Stroke], so a `remember(stroke)` around the mesh
 * rebuilds exactly when the stroke changed and never otherwise.
 *
 * @param id         Stable across the stroke's life — the Compose `key` of its mesh.
 * @param colorIndex Index into the demo's palette.
 * @param points     The filtered touch samples, at least [spacing] apart.
 * @param spacing    Distance between two generated rings, in the stroke's unit. Fixed at
 *                   pen-down from the screen density, so a stroke looks equally smooth
 *                   whatever the camera distance was.
 * @param leadIn     Non-null when this piece continues another: the sample just before its
 *                   first point. The curve leaves the first point heading the way the previous
 *                   piece arrived.
 * @param leadOut    Non-null when another piece continues this one: the sample just after
 *                   its last point.
 */
internal data class Stroke(
    val id: Int,
    val colorIndex: Int,
    val points: List<StrokePoint>,
    val spacing: Float,
    val leadIn: StrokePoint? = null,
    val leadOut: StrokePoint? = null,
) {
    /** Sum of the distances between the control points. */
    val length: Float by lazy {
        var sum = 0f
        for (i in 1 until points.size) sum += length(points[i].position - points[i - 1].position)
        sum
    }
}

/**
 * The brush of each mode. Same tubes and same palette; the width and the gloss belong to the place.
 *
 * @property thicknessDp What the slider offers, in dp of screen for a slow finger.
 */
internal enum class FingerPaint(
    val thicknessDp: ClosedFloatingPointRange<Float>,
    val defaultThicknessDp: Float,
    val roughness: Float,
    val reflectance: Float,
) {
    /** On the studio stage: ribbons broad enough to carry a highlight and to cast a shadow. */
    Studio(thicknessDp = 8f..44f, defaultThicknessDp = 24f, roughness = 0.22f, reflectance = 0.68f),

    /** In the room, at arm's length: a line fine enough to write with, which does not hide the room. */
    Room(thicknessDp = 4f..28f, defaultThicknessDp = 12f, roughness = 0.28f, reflectance = 0.6f),
}

/**
 * What the Finger Drawing demo has on stage: the finished strokes, oldest first, and the one
 * under the finger. Every edit returns a new value, so undo is "drop the last element" and
 * the whole behaviour is unit-tested without a touch screen.
 */
internal data class Drawing(
    val strokes: List<Stroke> = emptyList(),
    val active: Stroke? = null,
    val nextId: Int = 0,
) {
    val isEmpty: Boolean get() = strokes.isEmpty() && active == null

    /**
     * Number of strokes on stage as the person drawing counts them — pen-down to pen-up, the
     * one being drawn included. A long stroke held in several meshes is still one.
     */
    val strokeCount: Int
        get() = strokes.count { it.leadIn == null } + if (active != null && active.leadIn == null) 1 else 0

    /**
     * Starts a stroke at [point]. A stroke left open by a lost `ACTION_UP` is closed first,
     * never dropped.
     */
    fun penDown(
        point: Position,
        radius: Float,
        colorIndex: Int,
        spacing: Float,
    ): Drawing {
        val closed = penUp()
        return closed.copy(
            active = Stroke(
                id = closed.nextId,
                colorIndex = colorIndex,
                points = listOf(StrokePoint(point, radius)),
                spacing = spacing,
            ),
            nextId = closed.nextId + 1,
        )
    }

    /**
     * Extends the stroke under the finger to [point]. [targetRadius] is where the thickness
     * is heading — [FingerDrawing.radiusFor] of the finger's current speed — and is eased in
     * over a length of stroke ([FingerDrawing.RADIUS_EASING_SPACINGS]), so the paint swells
     * and thins instead of stepping, the same way whatever the touch sampling rate.
     *
     * A sample closer than the stroke's spacing to the previous one is ignored: it would add
     * a ring the eye cannot see and, on a resting finger, a knot of them.
     *
     * A stroke that outgrows [FingerDrawing.MAX_RINGS] is continued in a new mesh, so no
     * single one grows without bound. The piece that is closed ends on the previous sample
     * and the new one starts there; each keeps the other's neighbouring sample as
     * [Stroke.leadOut] / [Stroke.leadIn], so both follow the very curve one mesh would have
     * drawn, at the same thickness, with no taper at the join: it does not show.
     */
    fun penMove(point: Position, targetRadius: Float): Drawing {
        val stroke = active ?: return this
        val last = stroke.points.last()
        val distance = length(point - last.position)
        if (distance < stroke.spacing * FingerDrawing.MIN_SAMPLE_SPACINGS) return this
        val easing = 1f - exp(-distance / (stroke.spacing * FingerDrawing.RADIUS_EASING_SPACINGS))
        val sample = StrokePoint(point, last.radius + (targetRadius - last.radius) * easing)
        val extended = stroke.copy(points = stroke.points + sample)
        if (stroke.points.size < 2 || FingerDrawing.ringEstimate(extended) < FingerDrawing.MAX_RINGS) {
            return copy(active = extended)
        }
        return copy(
            strokes = strokes + stroke.copy(leadOut = sample),
            active = Stroke(
                id = nextId,
                colorIndex = stroke.colorIndex,
                points = listOf(last, sample),
                spacing = stroke.spacing,
                leadIn = stroke.points[stroke.points.size - 2],
            ),
            nextId = nextId + 1,
        )
    }

    /** Lifts the pen: the stroke under the finger joins the finished ones. */
    fun penUp(): Drawing {
        val stroke = active ?: return this
        return copy(strokes = strokes + stroke, active = null)
    }

    /**
     * Removes the newest stroke — the one being drawn if there is one — whole: every mesh a
     * long stroke was held in goes with it.
     */
    fun undo(): Drawing {
        val all = strokes + listOfNotNull(active)
        val start = all.indexOfLast { it.leadIn == null }
        if (start < 0) return this
        return copy(strokes = all.subList(0, start).toList(), active = null)
    }

    /** Wipes the stage. Ids keep counting, so a new stroke never reuses a disposed mesh. */
    fun clear(): Drawing = copy(strokes = emptyList(), active = null)

    /**
     * Discards the stroke currently under the finger without committing it to [strokes] — used
     * when a second finger lands at pinch onset so pinching never leaves a stray dot.
     */
    fun cancelActive(): Drawing = if (active == null) this else copy(active = null)

    /**
     * The stage without the strokes whose id is in [ids] — the AR mode drops the strokes
     * whose anchor ARCore gave up on. Ids keep counting, like after [clear].
     */
    fun without(ids: Set<Int>): Drawing {
        if (ids.isEmpty()) return this
        return copy(strokes = strokes.filter { it.id !in ids }, active = active?.takeIf { it.id !in ids })
    }
}

/**
 * The geometry behind the *Finger Drawing* demo: touch samples in, a smooth round tube out.
 *
 * ## The pipeline, in the order the code runs
 *
 * 0. [SteadyPen] — before any geometry, the touch samples are steadied: the paint follows
 *    the finger a few milliseconds late, which is what turns the polygon a touch screen
 *    reports into a curve. Where the samples land is [FingerDrawingPlacement]'s business.
 * 1. [centerline] — a centripetal Catmull-Rom spline through the steadied samples, resampled
 *    every `spacing`. Touch events arrive 5–40 px apart; joined by straight segments they
 *    draw a polygon. The centripetal form is the one that never overshoots or loops between
 *    unevenly spaced samples.
 *    A stroke keeps its thickness right to its ends: there is no taper. The ends are closed
 *    by full hemispherical caps (`Tube.CapStyle.Round`), so a stroke reads as paint of the chosen
 *    thickness, not as a brush lifting off (#4504).
 *
 * ## TubeNode
 *
 * The stroke is drawn by `TubeNode` with per-point `radii`, `Tube.CapStyle.Round`
 * and a `capacity` stepped by [capacityFor], so a growing stroke rewrites the same buffers.
 */
internal object FingerDrawing {

    /** Vertices around one ring. Twelve reads as round at any thickness the slider allows. */
    const val RADIAL_SEGMENTS: Int = 12

    /** A spline segment is split in at most this many pieces, however far apart its ends. */
    const val MAX_SUBDIVISIONS: Int = 8

    /** A stroke is continued in a new mesh past this many centreline rings. */
    const val MAX_RINGS: Int = 600

    /** Ring capacities the stroke under the finger steps through as it grows. */
    private val CAPACITY_STEPS = intArrayOf(48, 96, 192, 384, 640)

    /** A touch sample closer than this many [Stroke.spacing]s to the previous one is dropped. */
    const val MIN_SAMPLE_SPACINGS: Float = 1.5f

    /**
     * Length of stroke, in [Stroke.spacing]s, over which the thickness covers 63 % of the way
     * to what the finger's speed asks for. Sixteen is 40 dp on screen: long enough that the
     * thickness reads as a brush swelling, short enough that a flick still thins.
     */
    const val RADIUS_EASING_SPACINGS: Float = 16f

    /**
     * Time constant of [smoothedSpeed]. Two touch samples a few milliseconds apart measure a
     * speed that jumps by a third from one to the next; a tenth of a second averages a dozen
     * of them and is still shorter than a deliberate change of pace.
     */
    const val SPEED_SMOOTHING_SECONDS: Float = 0.1f

    /** At and below this finger speed the stroke has its full thickness. */
    const val SLOW_SPEED_DP_PER_SECOND: Float = 180f

    /** At and above this finger speed the stroke is at its thinnest. */
    const val FAST_SPEED_DP_PER_SECOND: Float = 1_600f

    /** Thinnest a fast stroke gets, as a share of the chosen thickness. */
    const val FAST_WIDTH_FACTOR: Float = 0.45f

    /** Distance between two generated rings, in dp on screen at pen-down. */
    const val RING_SPACING_DP: Float = 2.5f

    private const val EPSILON = 1e-6f

    // ── Input ─────────────────────────────────────────────────────────────────

    /**
     * Finger speed between two touch samples, in dp per second. A zero or negative interval
     * (two events with one timestamp) reads as "not moving" rather than as infinitely fast.
     */
    fun speedDpPerSecond(dxPx: Float, dyPx: Float, dtMillis: Long, density: Float): Float {
        if (dtMillis <= 0L || density <= 0f) return 0f
        return sqrt(dxPx * dxPx + dyPx * dyPx) / density / (dtMillis / 1000f)
    }

    /**
     * The finger's speed with the jitter of single touch samples averaged out: [previous]
     * moved towards [measured] by the share of [SPEED_SMOOTHING_SECONDS] that [dtSeconds]
     * covers. Weighting by time makes a sample that arrived a millisecond after the last one —
     * the least reliable measure of all — count for almost nothing.
     */
    fun smoothedSpeed(previous: Float, measured: Float, dtSeconds: Float): Float {
        if (dtSeconds <= 0f) return previous
        return previous + (measured - previous) * (1f - exp(-dtSeconds / SPEED_SMOOTHING_SECONDS))
    }

    /**
     * Share of the chosen thickness a stroke has at finger speed [dpPerSecond]: `1` when
     * slow, [FAST_WIDTH_FACTOR] when fast, smoothstep in between — the way a marker drags
     * thick and flicks thin.
     */
    fun widthFactorForSpeed(dpPerSecond: Float): Float {
        val eased = smoothstep(SLOW_SPEED_DP_PER_SECOND, FAST_SPEED_DP_PER_SECOND, dpPerSecond)
        return 1f + (FAST_WIDTH_FACTOR - 1f) * eased
    }

    /**
     * Stroke radius for a thickness chosen in dp and a finger speed.
     *
     * @param unitsPerDp How long one dp on screen is on the surface being painted — see
     *                   [FingerDrawingPlacement.unitsPerDp].
     */
    fun radiusFor(thicknessDp: Float, unitsPerDp: Float, speedDpPerSecond: Float): Float =
        thicknessDp * 0.5f * unitsPerDp * widthFactorForSpeed(speedDpPerSecond)

    /**
     * Speed of the paint between two points of the painted surface, in dp of screen per
     * second. The AR mode measures the stroke this way rather than from the touch events: a
     * finger held still on a phone that sweeps through the room is drawing fast.
     */
    fun speedDpPerSecond(from: Position, to: Position, unitsPerDp: Float, dtSeconds: Float): Float {
        if (dtSeconds <= 0f || unitsPerDp <= 0f) return 0f
        return length(to - from) / unitsPerDp / dtSeconds
    }

    // ── Centreline ────────────────────────────────────────────────────────────

    /**
     * Upper bound on [centerline]`(stroke).size`, without building it — what [Drawing.penMove]
     * compares against [MAX_RINGS] at every sample.
     */
    fun ringEstimate(stroke: Stroke): Int =
        (stroke.length / stroke.spacing).toInt() + stroke.points.size

    /**
     * The smooth curve through [points], resampled about every [spacing].
     *
     * Each span between two samples is a centripetal Catmull-Rom segment — it depends on the
     * sample before and the sample after only, so the part of a stroke already drawn does not
     * move when the finger goes on. An end's missing outer control point is [leadIn] /
     * [leadOut] when the stroke is one piece of a longer one, and its neighbour mirrored
     * through it otherwise. The thickness runs straight from one sample to the next: a spline
     * would overshoot it into bumps. The samples themselves are always on the curve.
     */
    fun centerline(
        points: List<StrokePoint>,
        spacing: Float,
        leadIn: StrokePoint? = null,
        leadOut: StrokePoint? = null,
    ): List<StrokePoint> {
        if (points.size < 2) return points
        val result = ArrayList<StrokePoint>(points.size * 3)
        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]
            val before = (points.getOrNull(i - 1) ?: leadIn)?.position ?: mirrored(p1, p2)
            val after = (points.getOrNull(i + 2) ?: leadOut)?.position ?: mirrored(p2, p1)
            val span = length(p2.position - p1.position)
            val pieces = ceil(span / max(spacing, EPSILON)).toInt().coerceIn(1, MAX_SUBDIVISIONS)
            result += p1
            for (step in 1 until pieces) {
                val t = step / pieces.toFloat()
                result += StrokePoint(
                    catmullRom(before, p1.position, p2.position, after, t),
                    p1.radius + (p2.radius - p1.radius) * t,
                )
            }
        }
        result += points.last()
        return result
    }

    /** The control point a stroke end is missing: its neighbour mirrored through it. */
    private fun mirrored(end: StrokePoint, neighbour: StrokePoint) = end.position * 2f - neighbour.position

    /** Centripetal Catmull-Rom between [p1] and [p2] (Barry–Goldman form), `t` in 0..1. */
    private fun catmullRom(p0: Position, p1: Position, p2: Position, p3: Position, t: Float): Position {
        val t1 = knotInterval(p0, p1)
        val t2 = t1 + knotInterval(p1, p2)
        val t3 = t2 + knotInterval(p2, p3)
        val u = t1 + (t2 - t1) * t
        fun blend(a: Position, b: Position, from: Float, to: Float) =
            a * ((to - u) / (to - from)) + b * ((u - from) / (to - from))
        val a1 = blend(p0, p1, 0f, t1)
        val a2 = blend(p1, p2, t1, t2)
        val a3 = blend(p2, p3, t2, t3)
        return blend(blend(a1, a2, 0f, t2), blend(a2, a3, t1, t3), t1, t2)
    }

    /** Centripetal parameterisation: the square root of the chord. */
    private fun knotInterval(a: Position, b: Position): Float = max(sqrt(length(b - a)), 1e-4f)

    /**
     * The centreline capacity to allocate for a stroke of [centerlineCount] points that is
     * still growing: the first step that holds it. The result feeds `TubeNode(capacity = ...)`.
     */
    fun capacityFor(centerlineCount: Int): Int =
        CAPACITY_STEPS.firstOrNull { it >= centerlineCount } ?: centerlineCount

    /** The resampled centreline and radii that `TubeNode` sweeps for [stroke]. */
    fun line(stroke: Stroke): List<StrokePoint> =
        centerline(stroke.points, stroke.spacing, stroke.leadIn, stroke.leadOut)

    /**
     * Gentle organic 3D depth relief along the camera's view axis as a stroke sweeps across the
     * painting plane, so even a simple finger swipe sculpts a genuinely volumetric 3D ribbon with
     * parallax and an undulating shadow instead of a flat 2D stick. Starts at `0` when
     * [arcLength] is `0` so pen-down lands right under the finger with zero jump.
     */
    fun sculptedDepthOffset(
        arcLength: Float,
        amplitude: Float = 0.085f,
        wavelength: Float = 0.78f,
    ): Float {
        if (arcLength <= 0f || wavelength <= 0f) return 0f
        return sin(arcLength * (2f * PI.toFloat() / wavelength)) * amplitude
    }

    /**
     * A pre-sculpted 3D calligraphy composition loaded when the 3D canvas opens:
     * three interwoven enamel ribbons occupying X, Y and Z so first-time visitors see true
     * 3D parallax, specular curvature and grounded shadow immediately rather than a blank screen.
     */
    fun starterDrawing(): Drawing {
        val spacing = 0.012f
        val pi = PI.toFloat()

        // Stroke 0 (Coral): sweeping 3D calligraphy ribbon across X, Y and Z.
        val coralPoints = List(26) { index ->
            val u = -0.84f * pi + (1.68f * pi) * (index / 25f)
            val position = Position(
                x = 0.46f * sin(u),
                y = 0.04f + 0.24f * sin(2f * u) + 0.04f * cos(u),
                z = 0.28f * sin(u) * cos(u) + 0.05f * cos(u),
            )
            val radius = 0.025f + 0.019f * abs(sin(u))
            StrokePoint(position, radius)
        }

        // Stroke 1 (Azure): sculptural counter-sweep weaving through depth.
        val azurePoints = List(22) { index ->
            val v = -0.78f * pi + (1.56f * pi) * (index / 21f)
            val position = Position(
                x = -0.05f + 0.32f * sin(v * 0.72f),
                y = 0.06f + 0.22f * cos(v),
                z = 0.36f * sin(v),
            )
            val radius = 0.021f + 0.016f * (0.5f + 0.5f * cos(v))
            StrokePoint(position, radius)
        }

        // Stroke 2 (Amber): luminous diagonal highlight flourish.
        val amberPoints = List(18) { index ->
            val t = index / 17f
            val a = -0.55f * pi + (1.10f * pi) * t
            val position = Position(
                x = -0.18f + 0.58f * t,
                y = 0.16f + 0.22f * sin(t * pi) - 0.05f * t,
                z = -0.18f + 0.36f * sin(a * 0.65f + 0.4f),
            )
            val radius = 0.018f + 0.015f * sin(t * pi)
            StrokePoint(position, radius)
        }

        return Drawing(
            strokes = listOf(
                Stroke(id = 0, colorIndex = 0, points = coralPoints, spacing = spacing),
                Stroke(id = 1, colorIndex = 1, points = azurePoints, spacing = spacing),
                Stroke(id = 2, colorIndex = 2, points = amberPoints, spacing = spacing),
            ),
            active = null,
            nextId = 3,
        )
    }
}

/**
 * Pure multi-touch gesture gate for [io.github.sceneview.demo.demos.FingerDrawingDemo]:
 * - Defers committing a stroke on `ACTION_DOWN` until the single finger drags past touch slop or
 *   lifts cleanly on `ACTION_UP`, so a two-finger pinch (`ACTION_DOWN` followed ~20 ms later by
 *   `ACTION_POINTER_DOWN`) **never** leaves a stray dot or increments the stroke counter.
 * - As soon as a second finger lands (`ACTION_POINTER_DOWN`), hands the remainder of the touch
 *   stream over to `SceneView`'s camera manipulator ([handedOffToCamera] = `true`) until all
 *   pointers lift (`ACTION_UP` / `ACTION_CANCEL`), so **one finger draws, two fingers zoom and
 *   orbit directly without switching modes**.
 * - If a second finger lands after a tiny accidental nudge during pinch onset, signals the caller
 *   to discard the tiny active stroke rather than keeping a stub.
 * - If a second finger lands mid-way through a deliberate stroke, closes that stroke cleanly and
 *   suppresses phantom segments until every pointer has lifted.
 */
internal class FingerTouchSession {
    var drawingDown: Boolean = false
        private set
    var committed: Boolean = false
        private set
    var handedOffToCamera: Boolean = false
        private set

    /** Begins tracking a primary finger down; stroke creation is deferred until move or clean up. */
    fun onPrimaryDown(): Boolean {
        handedOffToCamera = false
        drawingDown = true
        committed = false
        return true
    }

    /** Marks the deferred single-finger gesture as a committed live stroke. */
    fun onCommitStroke() {
        if (drawingDown && !handedOffToCamera) committed = true
    }

    /** Returns `true` if a single-finger `ACTION_MOVE` may extend (or start) the stroke. */
    fun canMove(pointerCount: Int): Boolean =
        drawingDown && !handedOffToCamera && pointerCount == 1

    /**
     * Hands the active gesture to the camera when a second finger touches down.
     * Returns `true` only if a stroke had already been committed to [Drawing].
     */
    fun onSecondaryDown(): Boolean {
        val wasCommitted = drawingDown && committed
        drawingDown = false
        committed = false
        handedOffToCamera = true
        return wasCommitted
    }

    /**
     * Ends a gesture on `ACTION_CANCEL` or mode toggle (no camera handoff).
     * Returns `true` only if a stroke had already been committed to [Drawing].
     */
    fun onCancel(): Boolean {
        val wasCommitted = drawingDown && committed
        drawingDown = false
        committed = false
        handedOffToCamera = false
        return wasCommitted
    }

    /** Resets camera handoff once the last finger lifts (`ACTION_UP`). */
    fun onAllPointersUp() {
        drawingDown = false
        committed = false
        handedOffToCamera = false
    }

    /**
     * Ends a clean single-finger gesture on `ACTION_UP`.
     * Returns `true` if the gesture stayed single-finger all the way through (never saw a 2nd finger).
     */
    fun onPrimaryUp(): Boolean {
        val wasCleanSingleFinger = drawingDown && !handedOffToCamera
        drawingDown = false
        committed = false
        handedOffToCamera = false
        return wasCleanSingleFinger
    }
}
