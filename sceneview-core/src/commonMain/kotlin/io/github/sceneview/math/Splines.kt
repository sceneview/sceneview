package io.github.sceneview.math

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.distance
import dev.romainguy.kotlin.math.times
import kotlin.math.pow

/**
 * Catmull-Rom spline interpolation between four control points.
 *
 * Given points p0, p1, p2, p3, this evaluates the spline segment between p1 and p2
 * at parameter [t] in [0..1]. The [alpha] parameter controls the knot parameterization:
 * - 0.0 = uniform (matrix formulation; may overshoot or form cusps near sharp turns)
 * - 0.5 = centripetal (recommended, avoids cusps and self-intersections)
 * - 1.0 = chordal
 *
 * The non-uniform case (alpha != 0) is evaluated with the Barry-Goldman pyramidal
 * recurrence over knots `t_i` spaced by `|p_{i+1} - p_i|^alpha`, so that [alpha]
 * genuinely changes the shape of the curve.
 *
 * @param p0 Control point before the segment start.
 * @param p1 Segment start point (t=0 returns this).
 * @param p2 Segment end point (t=1 returns this).
 * @param p3 Control point after the segment end.
 * @param t Parameter in [0..1].
 * @param alpha Knot parameterization. Default 0.5 (centripetal).
 * @return Interpolated position on the spline.
 */
fun catmullRom(
    p0: Float3, p1: Float3, p2: Float3, p3: Float3,
    t: Float, alpha: Float = 0.5f
): Float3 {
    if (alpha == 0f) {
        // Uniform Catmull-Rom matrix formulation.
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (2f * p1 +
            (p2 - p0) * t +
            (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
            (-p0 + 3f * p1 - 3f * p2 + p3) * t3)
    }

    // Non-uniform (centripetal/chordal) parameterization via the Barry-Goldman
    // pyramidal algorithm. Knots are spaced by the alpha-power of the chord length.
    fun knot(ti: Float, a: Float3, b: Float3): Float = ti + distance(a, b).pow(alpha)

    val t0 = 0f
    val t1 = knot(t0, p0, p1)
    val t2 = knot(t1, p1, p2)
    val t3 = knot(t2, p2, p3)

    // Degenerate (coincident) control points collapse a knot interval to zero;
    // fall back to uniform spacing for that interval to avoid division by zero.
    val k0 = t0
    val k1 = if (t1 > t0) t1 else t0 + 1f
    val k2 = if (t2 > k1) t2 else k1 + 1f
    val k3 = if (t3 > k2) t3 else k2 + 1f

    // Evaluate the spline between p1 and p2: remap t in [0,1] onto [k1, k2].
    val tt = k1 + t * (k2 - k1)

    fun lerp(a: Float3, b: Float3, ta: Float, tb: Float, x: Float): Float3 {
        val w = (tb - x) / (tb - ta)
        return a * w + b * (1f - w)
    }

    val a1 = lerp(p0, p1, k0, k1, tt)
    val a2 = lerp(p1, p2, k1, k2, tt)
    val a3 = lerp(p2, p3, k2, k3, tt)
    val b1 = lerp(a1, a2, k0, k2, tt)
    val b2 = lerp(a2, a3, k1, k3, tt)
    return lerp(b1, b2, k1, k2, tt)
}

/**
 * Evaluates a Catmull-Rom spline through a list of control points.
 *
 * Returns [segments] + 1 evenly-spaced sample points along the entire spline.
 * The spline passes through every control point. The first and last control points
 * are used only for tangent computation (the spline spans from points[1] to points[n-2]).
 * For a spline that starts at points[0], pass the first point twice at the beginning
 * and the last point twice at the end.
 *
 * @param points At least 4 control points.
 * @param segments Number of line segments per span (between consecutive interior points).
 * @param alpha Knot parameterization forwarded to [catmullRom]. Default 0.5 (centripetal);
 * 0.0 = uniform, 1.0 = chordal.
 * @return List of sampled positions along the spline.
 */
fun catmullRomSpline(
    points: List<Float3>,
    segments: Int = 16,
    alpha: Float = 0.5f
): List<Float3> {
    require(points.size >= 4) { "Catmull-Rom spline requires at least 4 control points" }
    require(segments >= 1) { "segments must be >= 1" }

    return buildList {
        for ((p0, p1, p2, p3) in points.windowed(4)) {
            for (s in 0 until segments) {
                add(catmullRom(p0, p1, p2, p3, s.toFloat() / segments, alpha))
            }
        }
        val (p0, p1, p2, p3) = points.takeLast(4)
        add(catmullRom(p0, p1, p2, p3, 1f, alpha))
    }
}

/**
 * Cubic Bezier curve evaluation.
 *
 * Given four control points, evaluates the Bezier curve at parameter [t] in [0..1].
 * The curve passes through p0 (at t=0) and p3 (at t=1); p1 and p2 are control handles.
 *
 * @param p0 Start point.
 * @param p1 First control point (handle).
 * @param p2 Second control point (handle).
 * @param p3 End point.
 * @param t Parameter in [0..1].
 * @return Position on the Bezier curve.
 */
fun cubicBezier(
    p0: Float3, p1: Float3, p2: Float3, p3: Float3,
    t: Float
): Float3 {
    val u = 1f - t
    val u2 = u * u
    val u3 = u2 * u
    val t2 = t * t
    val t3 = t2 * t

    return u3 * p0 + 3f * u2 * t * p1 + 3f * u * t2 * p2 + t3 * p3
}

/**
 * Tangent (first derivative) of a cubic Bezier curve at parameter [t].
 *
 * @return Non-normalized tangent vector at the given parameter.
 */
fun cubicBezierTangent(
    p0: Float3, p1: Float3, p2: Float3, p3: Float3,
    t: Float
): Float3 {
    val u = 1f - t
    val u2 = u * u
    val t2 = t * t

    return 3f * u2 * (p1 - p0) + 6f * u * t * (p2 - p1) + 3f * t2 * (p3 - p2)
}

/**
 * Samples a cubic Bezier curve at evenly spaced parameter values.
 *
 * @param p0 Start point.
 * @param p1 First control point.
 * @param p2 Second control point.
 * @param p3 End point.
 * @param segments Number of segments (returns segments+1 points).
 * @return List of sampled positions.
 */
fun cubicBezierSpline(
    p0: Float3, p1: Float3, p2: Float3, p3: Float3,
    segments: Int = 16
): List<Float3> {
    require(segments >= 1) { "segments must be >= 1" }
    return (0..segments).map { i ->
        cubicBezier(p0, p1, p2, p3, i.toFloat() / segments)
    }
}

/**
 * Quadratic Bezier curve evaluation (3 control points).
 *
 * @param p0 Start point.
 * @param p1 Control point (handle).
 * @param p2 End point.
 * @param t Parameter in [0..1].
 * @return Position on the curve.
 */
fun quadraticBezier(
    p0: Float3, p1: Float3, p2: Float3,
    t: Float
): Float3 {
    val u = 1f - t
    return u * u * p0 + 2f * u * t * p1 + t * t * p2
}
