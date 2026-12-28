package io.github.sceneview

import com.google.android.filament.Box
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import io.github.sceneview.math.toPosition
import io.github.sceneview.model.AnimationEnvelope
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.Node
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Library-level **auto-fit camera framing**. Project static mesh shapes, animated poses or
 * renderable bounds through the active lens to find the opening camera pose ([#1439]).
 *
 * This is the Android counterpart of the iOS demo's height-adaptive framing. Where
 * [SceneAutoCenter] answers *where* content sits (it translates the content centroid onto the
 * orbit pivot), this answers *how far* the camera must be so a 5 cm bee and a 5 m crate both read
 * as "comfortably framed" without per-demo `scaleToUnits` tuning.
 *
 * The geometry is intentionally split from any Filament / Compose plumbing so it can be unit
 * tested in pure JVM — see `CameraFramingTest`. The two entry points are:
 *
 * - [fitDistanceForBounds] — pure trigonometry: bounds + FOV + aspect → distance. Testable.
 * - [CameraNode.frameToContent] / [CameraNode.frameToBounds] — convenience extensions that read
 *   the camera's own projection and apply the result. Must run on the main (render) thread.
 *
 * @see SceneAutoCenter
 * @see io.github.sceneview.SceneView
 */

/**
 * Default framing margin around the content. `0.15` aims for ~87% of the limiting viewport
 * dimension. Room to turn and the container size can change the opening view.
 */
const val DEFAULT_FRAMING_PADDING: Float = 0.15f

/**
 * The 35 mm-equivalent sensor height (in millimetres) Filament assumes when a camera is
 * configured via [CameraNode.focalLength]. Filament's `setLensProjection` derives the vertical
 * field-of-view from `focalLength` against this full-frame 24 mm sensor height.
 */
private const val FILAMENT_SENSOR_HEIGHT_MM: Double = 24.0

/**
 * Converts a lens [focalLength] (millimetres, as passed to [CameraNode.setLensProjection]) into the
 * vertical field-of-view in **degrees**, using Filament's full-frame 24 mm sensor model.
 *
 * `vfov = 2 · atan(sensorHeight / (2 · focalLength))`
 *
 * @param focalLength Lens focal length in millimetres. Must be `> 0`.
 * @return Vertical field-of-view in degrees, in the open interval `(0, 180)`.
 */
fun verticalFovDegreesForFocalLength(focalLength: Double): Double {
    require(focalLength > 0.0) { "focalLength must be > 0, was $focalLength" }
    val vfovRadians = 2.0 * atan(FILAMENT_SENSOR_HEIGHT_MM / (2.0 * focalLength))
    return Math.toDegrees(vfovRadians)
}

// Filament accepts millimetres in setLensProjection but reports metres in getFocalLength.
internal fun framingVerticalFovDegrees(focalLengthMeters: Double): Double =
    verticalFovDegreesForFocalLength(focalLengthMeters * 1000.0)

/**
 * Converts a Filament [Box] — the type [io.github.sceneview.model.Model.getBoundingBox] and
 * [io.github.sceneview.node.RenderableNode.axisAlignedBoundingBox] return — into the centre /
 * half-extent [Aabb] the framing math operates on.
 *
 * Use this to compute a fit distance directly from a freshly loaded model's intrinsic bounds
 * (`modelInstance.model.restPoseBoundingBox.toAabb()`) without first attaching it to the scene graph.
 */
fun Box.toAabb(): Aabb = Aabb(
    center = center.toPosition(),
    halfExtent = halfExtent.toPosition()
)

/** Re-box all eight corners before fitting, even when the fit itself uses silhouette probes. */
internal fun Aabb.transformed(transform: Transform): Aabb {
    if (isEmpty) return this
    return BoundsAccumulator().apply { add(this@transformed, transform) }.bounds
}

/**
 * Default camera elevation (degrees above the content centroid) the framing math assumes when a
 * caller does not derive one from a look direction. `0` means the camera sits level with the
 * centroid — the pose [frameToBounds]'s default `(0, 0, -1)` direction produces.
 */
const val DEFAULT_FRAMING_ELEVATION_DEGREES: Double = 0.0

/**
 * Computes the distance from the content centroid at which a camera with the given projection
 * frames [bounds] so it just fits the viewport, with [padding] breathing room.
 *
 * ### What is fitted (#3426 — the Android half of the iOS #3383 / PR #3395 fix)
 *
 * This used to fit the content's **bounding sphere** — half the AABB's *space diagonal* — against
 * each FOV axis and take the larger distance. That charged every subject twice over:
 *
 * 1. The subject was billed for a diagonal it does not occupy. A 1 m cube got a radius of 0.866 m
 *    for 0.5 m of half-height.
 * 2. Each axis was billed the *other* axis's distance. On a portrait viewport the horizontal FOV
 *    is the narrow one, so a subject bound purely by its **height** was pushed back by a **width**
 *    constraint it never hits — a portrait viewport could never be filled. That is the "subject
 *    starts far too small" every non-AR sample showed (#3426).
 *
 * The fit is now **per FOV axis**, in closed form. A point `v` relative to the target is inside
 * the frustum at distance `d` iff `d >= v·back + |v·axis| / tanAxis` on *both* the horizontal and
 * the vertical axis. Maximising the right-hand side over the subject is a support-function
 * evaluation at `w = back ± axis / tanAxis`, since `|x| = max(x, −x)`.
 *
 * ### Azimuth invariance is kept, deliberately
 *
 * An auto-rotating model must not clip when it turns broadside, so the fit does **not** specialise
 * on the current yaw. Instead of the box it frames the box's **sweep about world Y** — a cylinder
 * of radius `hypot(halfX, halfZ)` and half-height `halfY`, whose support is
 * `halfY·|w.y| + R·hypot(w.x, w.z)`. That sweep is fitted *exactly*, not bounded, so this is the
 * tightest azimuth-independent distance that exists. The result is never larger than the old
 * bounding-sphere distance, so nothing is framed further away than before.
 *
 * Unlike the sphere fit, the result depends on [elevationDegrees]: a camera looking down at a
 * subject sees a shorter projected height than one level with it.
 *
 * A degenerate / empty [bounds] (not-yet-loaded async model) yields `0` so callers can detect
 * "nothing to frame yet" and defer.
 *
 * @param bounds                Content bounding box, in the space the camera orbits.
 * @param verticalFovDegrees    Camera vertical field-of-view in degrees, `(0, 180)`.
 * @param aspect                Viewport aspect ratio `width / height`. Must be `> 0`.
 * @param padding               Extra framing margin as a *fraction* of the fitted distance.
 *                              Default [DEFAULT_FRAMING_PADDING]. Clamped to `>= 0`.
 * @param elevationDegrees      Camera elevation above the content centroid, in degrees. `0` is
 *                              level with the centroid, `90` straight down. [frameToBounds]
 *                              derives it from its look direction.
 * @param azimuthInvariant      `true` (default) frames the Y-sweep, so the subject never clips at
 *                              any orbit yaw — required for auto-rotating or user-orbited scenes.
 *                              `false` frames the raw box at azimuth 0: strictly tighter, and
 *                              correct for a scene the camera views head-on and does not orbit.
 * @return The orbit distance (world units) from the content centroid, or `0` when [bounds] is
 *         empty / degenerate.
 */
fun fitDistanceForBounds(
    bounds: Aabb,
    verticalFovDegrees: Double,
    aspect: Double,
    padding: Float = DEFAULT_FRAMING_PADDING,
    elevationDegrees: Double = DEFAULT_FRAMING_ELEVATION_DEGREES,
    azimuthInvariant: Boolean = true
): Float {
    if (bounds.isEmpty) return 0f
    val safeAspect = if (aspect.isFinite() && aspect > 0.0) aspect else 1.0
    val half = bounds.halfExtent
    val halfX = abs(half.x)
    val halfY = abs(half.y)
    val halfZ = abs(half.z)
    if (!halfX.isFinite() || !halfY.isFinite() || !halfZ.isFinite()) return 0f
    if (halfX <= 0f && halfY <= 0f && halfZ <= 0f) return 0f

    // Radius of the box's sweep about world Y — a cylinder. Sweeping is what makes the fit
    // azimuth-invariant, so an auto-rotating model never clips as it turns broadside.
    val sweptRadius = sqrt(halfX * halfX + halfZ * halfZ)

    val vfovRad = Math.toRadians(verticalFovDegrees.coerceIn(1.0, 179.0))
    val tanY = tan(vfovRad / 2.0)
    val tanX = tanY * safeAspect
    if (tanY <= 0.0 || tanX <= 0.0) return 0f

    // Camera basis at azimuth 0 — for the swept fit azimuth is irrelevant, so this loses no
    // generality, and it avoids the `cross(forward, worldUp)` that degenerates at elevation ±90°:
    //   back = (0, s, c)    right = (1, 0, 0)    up = (0, c, -s)
    val elevationRad = Math.toRadians(
        if (elevationDegrees.isFinite()) elevationDegrees else DEFAULT_FRAMING_ELEVATION_DEGREES
    )
    val s = sin(elevationRad).toFloat()
    val c = cos(elevationRad).toFloat()

    // Support of the subject along `w`, in the horizontal plane. The swept cylinder answers
    // `R·hypot(w.x, w.z)`; the raw box — correct when the camera stays at azimuth 0 — answers
    // `halfX·|w.x| + halfZ·|w.z|`, which is strictly tighter and is what a static, non-orbiting
    // scene should pay.
    fun planarSupport(wx: Float, wz: Float): Float = if (azimuthInvariant) {
        sweptRadius * sqrt(wx * wx + wz * wz)
    } else {
        halfX * abs(wx) + halfZ * abs(wz)
    }

    // Horizontal: w = (±1/tanX, s, c) — both signs give the same support.
    val inverseTanX = (1.0 / tanX).toFloat()
    val horizontal = halfY * abs(s) + planarSupport(inverseTanX, c)
    // Vertical: w = (0, s ± c/tanY, c ∓ s/tanY) — the two signs differ.
    val inverseTanY = (1.0 / tanY).toFloat()
    val verticalUpper = halfY * abs(s + c * inverseTanY) + planarSupport(0f, c - s * inverseTanY)
    val verticalLower = halfY * abs(s - c * inverseTanY) + planarSupport(0f, c + s * inverseTanY)

    val fitted = max(horizontal, max(verticalUpper, verticalLower)) * (1f + max(0f, padding))
    return if (fitted.isFinite() && fitted > 0f) fitted else 0f
}

/**
 * Camera elevation, in degrees above the content centroid, implied by a look [direction] pointing
 * **from the camera towards the content**. A camera above the subject looks down, so its direction
 * has a negative `y` and the elevation is positive.
 *
 * Returns [DEFAULT_FRAMING_ELEVATION_DEGREES] for a zero / non-finite direction.
 */
internal fun elevationDegreesForDirection(direction: Position): Double {
    val length =
        sqrt(direction.x * direction.x + direction.y * direction.y + direction.z * direction.z)
    if (!length.isFinite() || length <= 1e-6f) return DEFAULT_FRAMING_ELEVATION_DEGREES
    return Math.toDegrees(asin((-direction.y / length).toDouble().coerceIn(-1.0, 1.0)))
}

/**
 * Computes the auto-fit orbit distance for an arbitrary content subtree against this camera's
 * current projection.
 *
 * Walks [content] with [computeContentBounds] (so it includes the renderable child nodes a
 * `ModelNode` exposes for its meshes), then feeds the union AABB plus this camera's
 * focal-length-derived vertical FOV and viewport aspect into [fitDistanceForBounds].
 *
 * **Threading:** reads Filament `RenderableManager` / `TransformManager` state and the camera's
 * viewport — must run on the main (render) thread. `SceneView`'s frame loop satisfies this.
 *
 * @param content    Subtree whose bounds drive the framing — typically a `ModelNode` or the
 *                   `SceneView` content root.
 * @param relativeTo Retained for compatibility. Framing always uses world-space bounds.
 * @param padding    Extra framing margin — see [fitDistanceForBounds].
 * @return The orbit distance from the content centroid, or `0` when the content has no measurable
 *         bounds yet (async load not finished).
 */
@Suppress("UNUSED_PARAMETER")
fun CameraNode.fitDistanceForContent(
    content: Node,
    relativeTo: Node = content,
    padding: Float = DEFAULT_FRAMING_PADDING
): Float {
    val bounds = computeContentBounds(listOf(content))
    return fitDistanceForBounds(
        bounds = bounds,
        verticalFovDegrees = framingVerticalFovDegrees(focalLength),
        aspect = getViewPortAspect(),
        padding = padding
    )
}

/**
 * Positions this camera so [bounds] fills the viewport, looking at the content from [direction].
 *
 * The camera is moved to `bounds.center - direction · fitDistance` and oriented to look at the
 * content centroid. [direction] is the unit vector **from the camera towards the content**; the
 * default `(0, 0, -1)` is the canonical "look down −Z" front view.
 *
 * No-op when [bounds] is empty / degenerate (returns `false`), so callers can run this every
 * frame until the async model load populates and frame exactly once.
 *
 * **Threading:** writes a Filament transform — must run on the main (render) thread.
 *
 * @param bounds    Content bounding box, in world space.
 * @param direction Unit look direction from camera to content. Default front view `(0, 0, -1)`.
 * @param padding   Extra framing margin — see [fitDistanceForBounds].
 * @param fitMode [FitMode.Corners] preserves the historical swept-box distance. [FitMode.Silhouette]
 *                uses a directional probe fit and can crop box-shaped products at their corners.
 * @param animationEnvelope Optional poses in world space, replacing [bounds] for the fit. Each
 *                          pose contributes its own probes, even with [FitMode.Corners].
 * @return `true` if the camera was repositioned, `false` when [bounds] was empty.
 */
fun CameraNode.frameToBounds(
    bounds: Aabb,
    direction: Position = Position(0f, 0f, -1f),
    padding: Float = DEFAULT_FRAMING_PADDING,
    fitMode: FitMode = FitMode.Corners,
    animationEnvelope: AnimationEnvelope? = null
): Boolean {
    if (fitMode == FitMode.Silhouette || animationEnvelope != null) {
        val fill = 1f / (1f + max(0f, padding))
        val fit = fitToBounds(bounds, direction, fill, fill, fitMode, animationEnvelope) ?: return false
        frame(fit)
        return true
    }
    val normalized = normalizeOrDefault(direction)
    val distance = fitDistanceForBounds(
        bounds = bounds,
        verticalFovDegrees = framingVerticalFovDegrees(focalLength),
        aspect = getViewPortAspect(),
        padding = padding,
        // The projected height of a subject shrinks as the camera rises, so the fit has to know
        // the pose it is fitting for (#3426). Derived from the caller's look direction.
        elevationDegrees = elevationDegreesForDirection(normalized)
    )
    if (distance <= 0f) return false
    val eye = bounds.center - normalized * distance
    worldPosition = eye
    lookAt(bounds.center)
    return true
}

/**
 * Positions this camera so the content subtree rooted at [content] fills the viewport.
 *
 * Convenience wrapper around [frameToBounds] that first measures [content] with
 * [computeContentBounds]. Use this to one-shot frame a freshly loaded `ModelNode`:
 *
 * ```kotlin
 * SceneView(
 *     cameraNode = cameraNode,
 *     onFrame = {
 *         if (cameraNode.frameToContent(modelNode)) framed = true
 *     }
 * ) {
 *     ModelNode(modelInstance = instance)
 * }
 * ```
 *
 * **Threading:** reads/writes Filament state — must run on the main (render) thread.
 *
 * @param content    Subtree to frame — typically the model's `ModelNode`.
 * @param relativeTo Retained for compatibility. Framing always uses world-space bounds.
 * @param direction  Unit look direction from camera to content. Default front view `(0, 0, -1)`.
 * @param padding    Extra framing margin — see [fitDistanceForBounds].
 * @return `true` if the camera was repositioned, `false` when [content] had no bounds yet.
 */
@Suppress("UNUSED_PARAMETER")
fun CameraNode.frameToContent(
    content: Node,
    relativeTo: Node = content,
    direction: Position = Position(0f, 0f, -1f),
    padding: Float = DEFAULT_FRAMING_PADDING
): Boolean = frameToBounds(
    bounds = computeContentBounds(listOf(content)),
    direction = direction,
    padding = padding
)

/**
 * Default share of the visible area a subject framed by [fitCameraToBounds] occupies on the axis
 * that binds: `0.8` leaves a tenth of the area free on each side.
 */
const val DEFAULT_FRAMING_FILL: Float = 0.8f

/**
 * A camera pose that frames a bounding box — the result of [fitCameraToBounds].
 *
 * @property eye    Where the camera stands.
 * @property target The point it looks at: on the optical axis, at the depth of the box's centre.
 *                  It is what an orbit should turn around — pass it as `targetPosition`, and
 *                  [eye] as `orbitHomePosition`, to `rememberCameraManipulator`.
 */
data class CameraFit(val eye: Position, val target: Position) {
    /** Distance from [eye] to [target]: the orbit radius. */
    val distance: Float
        get() {
            val d = eye - target
            return sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        }
}

/**
 * Frames an arbitrary box **under a given angle**: where a camera looking along [direction] has to
 * stand for [bounds] to fill the view, centred.
 *
 * Where [fitDistanceForBounds] answers "how far" for a subject that may turn — it frames the box's
 * sweep about Y, on purpose — this fits the box as it is seen from [direction], using the probes
 * selected by [fitMode], and also answers "aimed where". After a perspective projection the
 * centre of a box is not the centre of its picture, so the fit moves the eye sideways and
 * vertically as well as back:
 *
 * - on the axis that binds, the projected probes span exactly `±widthFill` (or `±heightFill`) of the
 *   half-view — both edges touch, the picture is centred by construction;
 * - on the other axis it is centred too, and spans less.
 *
 * The box needs no model behind it. A scene made of many nodes — a board, a room, a solar
 * system — declares the volume worth framing as an [Aabb] and gets the same treatment as a single
 * mesh measured by [computeContentBounds].
 *
 * To frame inside the part of a view a panel leaves free, pass the **visible area's** aspect
 * ratio — which is what [CameraNode.fitToBounds] does once a `contentPadding` is set. The padding
 * centres the projection on that area; this fills it.
 *
 * The camera is assumed upright (no roll, world `+Y` up), as every orbit manipulator and
 * `lookAt` produce. Looking straight down or straight up, "right" is world `+X`.
 *
 * @param bounds             The box to frame, in world space (or in the space the camera lives in).
 * @param direction          Look direction, **from the camera towards the subject**. Need not be
 *                           normalised. Default: the front view, `(0, 0, -1)`.
 * @param verticalFovDegrees Vertical field of view, `(0, 180)`. See
 *                           [verticalFovDegreesForFocalLength].
 * @param aspect             Width / height of the area to frame in.
 * @param widthFill          Share of the half-width the box may span, `(0, 1]`.
 * @param heightFill         Share of the half-height the box may span, `(0, 1]`.
 * @param fitMode            [FitMode.Corners] fits all eight corners, unchanged. [FitMode.Silhouette]
 *                           fits side mid-lines and top/bottom face centres for organic subjects;
 *                           it can crop box-shaped products with geometry in the corners.
 * @param animationEnvelope Optional poses in the same coordinate space as [bounds], replacing it
 *                          for fitting. Fits every pose's probes; the union only sets target depth.
 * @return The pose, or `null` when [bounds] is empty / non-finite — nothing to frame yet.
 */
fun fitCameraToBounds(
    bounds: Aabb,
    direction: Position = Position(0f, 0f, -1f),
    verticalFovDegrees: Double,
    aspect: Double,
    widthFill: Float = DEFAULT_FRAMING_FILL,
    heightFill: Float = DEFAULT_FRAMING_FILL,
    fitMode: FitMode = FitMode.Corners,
    animationEnvelope: AnimationEnvelope? = null
): CameraFit? {
    val framingBounds = animationEnvelope?.bounds?.toAabb() ?: bounds
    val probes = animationEnvelope?.poseBounds?.flatMap { it.framingProbes(fitMode) }
        ?: bounds.framingProbes(fitMode)
    return fitCameraToPoints(
        framingBounds, probes, direction, verticalFovDegrees, aspect,
        widthFill.coerceAtMost(1f), heightFill.coerceAtMost(1f),
        keepInFront = fitMode == FitMode.Silhouette || animationEnvelope != null,
    )
}

/** Project actual mesh supports, or the probes of a caller-supplied box or envelope. */
internal fun fitCameraToPoints(
    framingBounds: Aabb,
    probes: List<Position>,
    direction: Position,
    verticalFovDegrees: Double,
    aspect: Double,
    widthFill: Float,
    heightFill: Float,
    keepInFront: Boolean = true,
    keepInside: List<Position> = emptyList(),
): CameraFit? {
    if (framingBounds.isEmpty) return null
    val safeAspect = if (aspect.isFinite() && aspect > 0.0) aspect else 1.0
    val tanY = tan(Math.toRadians(verticalFovDegrees.coerceIn(1.0, 179.0)) / 2.0)
    val slopeX = tanY * safeAspect * widthFill.toDouble().coerceAtLeast(MIN_FRAMING_FILL)
    val slopeY = tanY * heightFill.toDouble().coerceAtLeast(MIN_FRAMING_FILL)

    // Camera basis. `back` points from the subject to the camera.
    val forward = normalizeOrDefault(direction)
    val back = doubleArrayOf(-forward.x.toDouble(), -forward.y.toDouble(), -forward.z.toDouble())
    // right = worldUp × back. Degenerate when looking along Y: fall back on world +X.
    var right = doubleArrayOf(back[2], 0.0, -back[0])
    val rightLength = sqrt(right[0] * right[0] + right[2] * right[2])
    right = if (rightLength > 1e-6) {
        doubleArrayOf(right[0] / rightLength, 0.0, right[2] / rightLength)
    } else {
        doubleArrayOf(1.0, 0.0, 0.0)
    }
    val up = doubleArrayOf(
        back[1] * right[2] - back[2] * right[1],
        back[2] * right[0] - back[0] * right[2],
        back[0] * right[1] - back[1] * right[0]
    )

    // Probes in the camera's basis: (along right, along up, along back).
    // Corners preserve the historical order and Float-to-Double conversion bit for bit.
    if (probes.isEmpty()) return null
    val xs = DoubleArray(probes.size)
    val ys = DoubleArray(probes.size)
    val zs = DoubleArray(probes.size)
    for (i in probes.indices) {
        val x = probes[i].x.toDouble()
        val y = probes[i].y.toDouble()
        val z = probes[i].z.toDouble()
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
        xs[i] = x * right[0] + y * right[1] + z * right[2]
        ys[i] = x * up[0] + y * up[1] + z * up[2]
        zs[i] = x * back[0] + y * back[1] + z * back[2]
    }

    // On each axis, the eye whose two frustum planes of half-slope `slope` both touch the box.
    val tightX = tangentEye(xs, zs, slopeX)
    val tightY = tangentEye(ys, zs, slopeY)
    // The deeper of the two is the fit; the other axis re-centres at that depth.
    val tightDepth = max(tightX.depth, tightY.depth)
    // Looking along Y, a silhouette's face centre can coincide with the eye while its side
    // probes already fit. Keep every probe strictly in front of the camera in that case.
    var depth = if (keepInFront) {
        max(tightDepth, zs.max() + max(1e-4, framingBounds.diagonal.toDouble() * 1e-4))
    } else tightDepth
    val eyeX = if (tightX.depth >= depth) tightX.offset else centredOffset(xs, zs, slopeX, depth)
    val eyeY = if (tightY.depth >= depth) tightY.offset else centredOffset(ys, zs, slopeY, depth)

    // Automatic silhouettes place the subject by its six probes. Any sampled pose corner
    // outside that view must still fit, even the tip of a limb at the very end of a clip.
    for (point in keepInside) {
        fun along(axis: DoubleArray) = point.x * axis[0] + point.y * axis[1] + point.z * axis[2]
        depth = max(depth, along(back) + max(
            abs(along(right) - eyeX) / (tanY * safeAspect),
            abs(along(up) - eyeY) / tanY,
        ))
    }

    val centre = framingBounds.center
    val centreDepth =
        depth - (centre.x * back[0] + centre.y * back[1] + centre.z * back[2])
    if (!depth.isFinite() || !centreDepth.isFinite() || centreDepth <= 0.0) return null

    fun world(axis: Int) = eyeX * right[axis] + eyeY * up[axis] + depth * back[axis]
    val eye = Position(world(0).toFloat(), world(1).toFloat(), world(2).toFloat())
    val target = Position(
        (world(0) - back[0] * centreDepth).toFloat(),
        (world(1) - back[1] * centreDepth).toFloat(),
        (world(2) - back[2] * centreDepth).toFloat()
    )
    return CameraFit(eye = eye, target = target)
}

/**
 * [fitCameraToBounds] for this camera: its lens, the aspect ratio of the area it projects into —
 * the viewport minus [CameraNode.contentPadding] — and, by default, the direction it is looking
 * in now. Nothing is written: apply the result with [frame], or hand it to a camera manipulator.
 *
 * [fitMode] defaults to the unchanged eight-corner fit. [FitMode.Silhouette] is an opt-in
 * heuristic for organic subjects and can crop box-shaped products at their corners.
 *
 * [animationEnvelope], when supplied, replaces [bounds] with separate world-space poses.
 *
 * **Threading:** reads the camera's viewport and transform — main (render) thread.
 */
fun CameraNode.fitToBounds(
    bounds: Aabb,
    direction: Position = worldQuaternion * Position(0f, 0f, -1f),
    widthFill: Float = DEFAULT_FRAMING_FILL,
    heightFill: Float = DEFAULT_FRAMING_FILL,
    fitMode: FitMode = FitMode.Corners,
    animationEnvelope: AnimationEnvelope? = null
): CameraFit? = fitCameraToBounds(
    bounds = bounds,
    direction = direction,
    verticalFovDegrees = framingVerticalFovDegrees(focalLength),
    aspect = getViewPortAspect(),
    widthFill = widthFill,
    heightFill = heightFill,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope
)

/**
 * Moves this camera to [fit] and aims it at the fit's target.
 *
 * For a camera no manipulator drives. With an orbit manipulator installed, seed the manipulator
 * with [CameraFit.eye] / [CameraFit.target] instead — it owns the pose and would overwrite this.
 *
 * **Threading:** writes a Filament transform — main (render) thread.
 */
fun CameraNode.frame(fit: CameraFit) {
    worldPosition = fit.eye
    lookAt(fit.target)
}

/** Smallest fill [fitCameraToBounds] honours: below it the fit distance runs away. */
private const val MIN_FRAMING_FILL = 0.01

/** An eye coordinate along one screen axis ([offset]) and how far back it stands ([depth]). */
private class AxisFit(val depth: Double, val offset: Double)

/**
 * The eye, on one screen axis, whose two frustum planes of half-slope [slope] are both tangent to
 * the corners. A corner `(p, z)` is inside iff `|p − e| <= slope · (depth − z)`, i.e.
 * `e + slope·depth >= p + slope·z` and `−e + slope·depth >= −p + slope·z`; taking both with
 * equality at their tightest corner gives the two unknowns in closed form.
 */
private fun tangentEye(ps: DoubleArray, zs: DoubleArray, slope: Double): AxisFit {
    var high = Double.NEGATIVE_INFINITY
    var low = Double.NEGATIVE_INFINITY
    for (i in ps.indices) {
        high = max(high, ps[i] + slope * zs[i])
        low = max(low, -ps[i] + slope * zs[i])
    }
    return AxisFit(depth = (high + low) / (2.0 * slope), offset = (high - low) / 2.0)
}

/**
 * The eye coordinate that centres the corners' projection on an axis that does *not* bind: the
 * narrower slope whose tangent eye stands at exactly [depth]. [tangentEye]'s depth only grows as
 * the slope shrinks, so a bisection finds it.
 */
private fun centredOffset(ps: DoubleArray, zs: DoubleArray, slope: Double, depth: Double): Double {
    var wide = slope
    var narrow = slope
    // Find a slope narrow enough to stand at least `depth` back. A flat axis never gets there —
    // every slope is then equally centred, and the loop simply runs out.
    var guard = 0
    while (tangentEye(ps, zs, narrow).depth < depth && guard < CENTRING_STEPS) {
        wide = narrow
        narrow /= 2.0
        guard++
    }
    repeat(CENTRING_STEPS) {
        val middle = (wide + narrow) / 2.0
        if (tangentEye(ps, zs, middle).depth < depth) wide = middle else narrow = middle
    }
    return tangentEye(ps, zs, (wide + narrow) / 2.0).offset
}

private const val CENTRING_STEPS = 60

/** Negative air is an explicit close-up. Bound the zoom to 2× and never invert the camera. */
internal fun framingFill(padding: Float): Float =
    1f / (1f + if (padding.isFinite()) padding.coerceAtLeast(-0.5f) else DEFAULT_FRAMING_PADDING)

/**
 * Allow room to turn around the target without fitting the empty corners of a world box.
 * The sweep of a point about Y is a circle at its own height. As in fitDistanceForBounds,
 * take the support against each frustum plane, here for each circle individually.
 */
internal fun fitFramingPoints(
    bounds: Aabb,
    points: List<Position>,
    direction: Position,
    verticalFovDegrees: Double,
    aspect: Double,
    padding: Float,
    orbit: Boolean = true,
    keepInside: List<Position> = emptyList(),
    targetLift: Float = 0f,
): CameraFit? {
    val margin = if (padding.isFinite()) padding else DEFAULT_FRAMING_PADDING
    val fill = framingFill(margin)
    val forward = normalizeOrDefault(direction)
    val opening = fitCameraToPoints(
        bounds, points, forward, verticalFovDegrees, aspect, fill, fill, keepInside = keepInside
    ) ?: return null
    // At zero the requested view is tangent, below it the caller explicitly wants a crop.
    if (margin <= 0f) return opening
    val fit = if (targetLift == 0f) opening else {
        val offset = Position(y = targetLift)
        CameraFit(opening.eye + offset, opening.target + offset)
    }
    if (!orbit) return fit
    // A skinned silhouette can place the eye using six probes. Every sampled corner must
    // still clear the sides during a turn, just as every static mesh support must.
    val turn = keepInside.ifEmpty { points }
    val s = -forward.y
    val c = sqrt(maxOf(0f, 1f - s * s))
    val reserve = 1f + minOf(margin, 0.02f)
    val invY = (reserve / tan(Math.toRadians(verticalFovDegrees.coerceIn(1.0, 179.0)) / 2.0)).toFloat()
    val invX = invY / (aspect.takeIf { it.isFinite() && it > 0.0 } ?: 1.0).toFloat()
    val horizontal = sqrt(invX * invX + c * c)
    val upper = abs(c - s * invY)
    val lower = abs(c + s * invY)
    var sweep = 0f
    for (point in turn) {
        val x = point.x - fit.target.x
        val y = point.y - fit.target.y
        val z = point.z - fit.target.z
        val radius = sqrt(x * x + z * z)
        sweep = maxOf(sweep, y * s + maxOf(
            radius * horizontal,
            y * c * invY + radius * upper,
            -y * c * invY + radius * lower,
        ))
    }
    if (sweep <= fit.distance) return fit

    // Perspective can move the pivot towards one end of a long object. That makes the
    // other end swing needlessly far out. Also try the vertical through the centre, with
    // the same opening margins and turn clearance, and keep the closer of the two.
    if (c > 1e-4f) {
        val centre = bounds.center
        val ratio = fill * reserve // opening fill / turning fill
        var sides = 0f
        var top = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        var turnTop = Float.NEGATIVE_INFINITY
        var turnBottom = Float.NEGATIVE_INFINITY
        for (point in turn) {
            val x = point.x - centre.x
            val y = point.y - centre.y
            val z = point.z - centre.z
            val radius = sqrt(x * x + z * z)
            val depth = y * s - x * forward.x - z * forward.z
            val right = (z * forward.x - x * forward.z) / c
            val up = (y - s * depth) / c
            sides = maxOf(sides, depth + abs(right) * invX / ratio, y * s + radius * horizontal)
            top = maxOf(top, depth + up * invY / ratio)
            bottom = maxOf(bottom, depth - up * invY / ratio)
            turnTop = maxOf(turnTop, y * (s + c * invY) + radius * upper)
            turnBottom = maxOf(turnBottom, y * (s - c * invY) + radius * lower)
        }
        // A lift h along screen up subtracts h * invY from the upper distance and adds
        // it to the lower one (h * invY / ratio at the opening angle). Each upper/lower
        // pair puts a lower bound on depth. At the maximum they all fit simultaneously.
        val depth = maxOf(
            (top + bottom) * 0.5f, (turnTop + turnBottom) * 0.5f,
            maxOf(top * ratio + turnBottom, turnTop + bottom * ratio) / (1f + ratio),
        )
        val lift = maxOf((top - depth) * ratio, turnTop - depth) / (c * invY)
        val distance = maxOf(sides, depth) - lift * s
        if (distance > 0f && maxOf(sides, depth) < sweep) {
            val target = centre + Position(y = lift)
            return CameraFit(target - forward * distance, target)
        }
    }
    return CameraFit(fit.target - forward * sweep, fit.target)
}

/** Returns [v] normalized to unit length, or `(0, 0, -1)` when [v] is zero / non-finite. */
private fun normalizeOrDefault(v: Position): Position {
    val length = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    return if (length.isFinite() && length > 1e-6f) v * (1f / length) else Position(0f, 0f, -1f)
}

/**
 * Mutable holder for the library-level auto-fit framing pass. Lives in a Compose `remember` so the
 * gate state survives recomposition — the framing analogue of [SceneAutoCenterState].
 *
 * Drives [SceneView]'s default orbit, Studio and `autoFitContent`. A subject eligible for
 * the default orbit latches on the first fit. Other scenes, including models scaled by the
 * app, keep the existing wait for the union diagonal to settle.
 *
 * Backed by a [FramingGate]: the pass re-runs whenever an async model grows the content's union
 * bounds, so a model that finishes loading after a sibling already framed still triggers a
 * re-frame (#1596 / #1540) — it is not frozen on a stale first-frame latch.
 */
class SceneAutoFitState {
    private val gate = FramingGate()
    internal val playbackTracker = AutoFramingPlaybackTracker()

    /** `true` once the union diagonal has settled and the auto-fit pass has latched. */
    val didFit: Boolean get() = gate.latched

    /**
     * `true` while the pass still needs presented frames to converge — see [FramingGate.isPending].
     * `SceneView` reads this while the default orbit, the stage or [SceneView]'s
     * `autoFitContent` pass owns the camera. A custom orbit can park without a fit.
     */
    val isFramingPending: Boolean get() = gate.isPending

    /**
     * The orbit distance the last [maybeFit] framing computed. `0` until the content has been
     * framed. Camera manipulators can read this to seed their orbit radius.
     */
    var fitDistance: Float = 0f
        private set

    /**
     * Runs the auto-fit pass against [contentRoot] for [cameraNode]. No-op once the gate has
     * latched on a settled union, or while the content bounds are still empty / degenerate (async
     * loads not finished). Changes to [CameraNode.contentPadding] or the effective viewport
     * aspect re-arm the pass. On a frame where the union diagonal materially changed the camera is
     * repositioned via [CameraNode.frameToBounds] and the computed [fitDistance] is recorded; the
     * gate latches once that diagonal settles across consecutive frames.
     *
     * **Threading:** must run on the main thread — reads and writes Filament state.
     *
     * @param cameraNode   Camera to reposition.
     * @param contentRoot  Subtree whose bounds drive the framing.
     * @param padding      Extra margin. A negative value allows a crop, down to -0.5 (2× fill).
     * @param fitMode      `null` projects static model shapes or their local box corners. It
     *                     selects [FitMode.Silhouette] plus the playing clip's envelope (or
     *                     all clips sampled separately, up to eight, when none plays) when every
     *                     rendered model is fully skinned and animated and nothing else renders.
     *                     Composed clip channels are sampled together. Other content or incomplete
     *                     channel coverage uses [FitMode.Corners] and keeps measured bounds. Pass
     *                     [FitMode.Corners] to opt out. An explicit mode keeps the raw-box path.
     * @param animationEnvelope Optional world-space poses replacing the automatically computed
     *                          envelope. With automatic mode this does not change how the mode is
     *                          selected. Transform model-space poses by the model node's world
     *                          transform after centering/scaling the content.
     * @return `true` if this call performed the framing.
     */
    fun maybeFit(
        cameraNode: CameraNode,
        contentRoot: Node,
        padding: Float = DEFAULT_FRAMING_PADDING,
        fitMode: FitMode? = null,
        animationEnvelope: AnimationEnvelope? = null
    ): Boolean = maybeFit(
        cameraNode, listOf(contentRoot), padding, fitMode, animationEnvelope,
        tracksAutomaticCenter = false
    )

    /** Auto-centred SceneView path: re-arms while its intermediate content root is moving. */
    internal fun maybeFitAutoCentered(
        cameraNode: CameraNode,
        contentRoot: Node,
        padding: Float = DEFAULT_FRAMING_PADDING,
        fitMode: FitMode? = null,
        animationEnvelope: AnimationEnvelope? = null,
        direction: Position? = null,
        shapePadding: Float = padding,
        stage: StagePlan? = null,
    ): Boolean = maybeFit(
        cameraNode, listOf(contentRoot), padding, fitMode, animationEnvelope,
        tracksAutomaticCenter = true, direction = direction, shapePadding = shapePadding, stage = stage
    )

    /**
     * [maybeFit] seen from [direction] (from the camera towards the content) instead of the front:
     * the eight corners are fitted as that view shows them, and [lastFit] keeps the pose so an
     * orbit can be started from it. Used by the default stage ([SceneStage]).
     */
    internal fun maybeFitFrom(
        cameraNode: CameraNode,
        contentRoots: List<Node>,
        padding: Float,
        fitMode: FitMode?,
        animationEnvelope: AnimationEnvelope?,
        direction: Position,
        shapePadding: Float = padding,
        stage: StagePlan? = null,
    ): Boolean = maybeFit(
        cameraNode, contentRoots, padding, fitMode, animationEnvelope,
        tracksAutomaticCenter = false, direction = direction, shapePadding = shapePadding, stage = stage
    )

    /** The pose and the world bounds of the last directional framing, see [maybeFitFrom]. */
    internal var lastFit: CameraFit? = null
        private set
    internal var lastFitBounds: Aabb = Aabb()
        private set

    /**
     * Runs the auto-fit pass against the union bounds of every node in [contentRoots]. Used when
     * `SceneView`'s content is registered directly with the node manager (no intermediate
     * content-root node, i.e. `autoCenterContent = false`). Each renderable contributes its
     * corners directly in world space, independent of root order.
     * [fitMode] and the world-space [animationEnvelope] have the same automatic-selection contract
     * as the single-root overload; an envelope describes the entire subject to frame.
     *
     * **Threading:** must run on the main thread — reads and writes Filament state.
     */
    fun maybeFit(
        cameraNode: CameraNode,
        contentRoots: List<Node>,
        padding: Float = DEFAULT_FRAMING_PADDING,
        fitMode: FitMode? = null,
        animationEnvelope: AnimationEnvelope? = null
    ): Boolean = maybeFit(
        cameraNode, contentRoots, padding, fitMode, animationEnvelope,
        tracksAutomaticCenter = false
    )

    private fun maybeFit(
        cameraNode: CameraNode,
        contentRoots: List<Node>,
        padding: Float,
        fitMode: FitMode?,
        animationEnvelope: AnimationEnvelope?,
        tracksAutomaticCenter: Boolean,
        direction: Position? = null,
        shapePadding: Float = padding,
        stage: StagePlan? = null,
    ): Boolean {
        // No content to frame yet. See [FramingGate.isPending]: this is a wait on a push source
        // (the DSL node sync invalidates and resets the gate when content arrives), never a reason
        // to hold the render loop awake.
        if (contentRoots.isEmpty()) {
            playbackTracker.clear()
            gate.recordNoContent()
            return false
        }
        // Compare the visible aspect used for framing, including padding or viewport clipping.
        val aspect = cameraNode.getViewPortAspect()
        // An automatically computed envelope follows auto-centred content in world space. Include
        // only that intermediate root's position: arbitrary animation or gesture movement with
        // auto-centering disabled must remain a one-shot fit.
        // Playback changes can select another envelope, pause it or change clip composition.
        // This reads only stable node/map state; pose sampling stays below the gate. It runs on
        // every tick, latched or not, so the models are remembered until the hierarchy changes
        // rather than found again by walking the whole tree (#5319).
        val playback = if (fitMode == null) {
            playbackTracker.signature(contentRoots)
        } else {
            playbackTracker.clear()
            emptyList()
        }
        val autoFitKey = autoFitFramingKey(
            cameraNode.contentPadding, aspect, fitMode, animationEnvelope, tracksAutomaticCenter,
            contentRoots.first().worldPosition, playback, padding, shapePadding, stage?.orbit == true
        )
        if (gate.rearmOnChange(autoFitKey)) fitDistance = 0f
        if (!gate.shouldRun(hasContent = true)) return false
        val worldBounds = computeContentBounds(contentRoots)
        if (worldBounds.isEmpty) {
            gate.recordNoContent()
            return false
        }
        // Resolve automatic mode only after the gate admits this frame. In particular, do not
        // sample envelopes after a settled gate has latched, and never put the newly allocated
        // envelope in the re-arm key above: automatic mode is keyed on the caller's stable null.
        val automatic = if (fitMode == null) {
            resolveAutoFraming(contentRoots, computeEnvelope = animationEnvelope == null)
        } else null
        val resolvedFitMode = fitMode ?: automatic!!.fitMode
        val resolvedEnvelope = animationEnvelope ?: automatic?.animationEnvelope
        val includeMeasuredPose = animationEnvelope == null &&
            automatic?.includeMeasuredPose == true
        val shape = if (automatic?.fitShape == true) framingPoints(contentRoots) else null
        val roots = if (tracksAutomaticCenter) contentRoots.first().childNodes else contentRoots
        if (shape != null || padding < 0f || direction != null ||
            resolvedFitMode == FitMode.Silhouette || resolvedEnvelope != null || includeMeasuredPose
        ) {
            val framingEnvelope = if (includeMeasuredPose) {
                val measured = AnimationEnvelope(listOf(Box(
                    worldBounds.center.x,
                    worldBounds.center.y,
                    worldBounds.center.z,
                    worldBounds.halfExtent.x,
                    worldBounds.halfExtent.y,
                    worldBounds.halfExtent.z,
                )))
                mergeEnvelopes(listOfNotNull(resolvedEnvelope, measured))
            } else {
                resolvedEnvelope
            }
            val framedBounds = framingEnvelope?.bounds?.toAabb() ?: worldBounds
            val guardEnvelope = fitMode == null && framingEnvelope != null && padding >= 0f
            val probes = shape ?: framingEnvelope?.poseBounds?.flatMap { it.framingProbes(resolvedFitMode) }
                ?: worldBounds.framingProbes(resolvedFitMode)
            // Studio places a scene of plain geometry slightly lower to leave space above it.
            // Models and sampled poses use the same opening margins, even on a box fallback.
            val model = automatic?.hasSubject == true
            val pose = fitFramingPoints(
                framedBounds,
                probes,
                direction ?: if (shape != null) Position(z = -1f) else cameraNode.worldQuaternion * Position(z = -1f),
                framingVerticalFovDegrees(cameraNode.focalLength), aspect,
                padding = if (model) shapePadding else padding,
                orbit = stage?.orbit == true,
                keepInside = if (guardEnvelope && resolvedFitMode == FitMode.Silhouette) {
                    framingEnvelope.poseBounds.flatMap { it.framingProbes(FitMode.Corners) }
                } else emptyList(),
                targetLift = if (stage?.front == false && !model && framingEnvelope == null) {
                    framedBounds.extents.y * StageLook.targetLift
                } else 0f,
            )
            if (pose == null) {
                gate.recordNoContent()
                return false
            }
            val diagonal = framedBounds.diagonal
            val framed = gate.shouldFrame(diagonal)
            if (framed) {
                fitDistance = pose.distance
                if (direction == null) {
                    cameraNode.frame(pose)
                } else {
                    // The stage applies the pose. Writing it here would cut before a return glide.
                    lastFit = pose
                    lastFitBounds = framedBounds
                }
            }
            gate.recordFraming(diagonal, complete = roots.canFrameByDefault())
            return framed
        }
        val distance = fitDistanceForBounds(
            bounds = worldBounds,
            verticalFovDegrees = framingVerticalFovDegrees(cameraNode.focalLength),
            aspect = aspect,
            padding = padding
        )
        if (distance <= 0f) {
            gate.recordNoContent()
            return false
        }
        val diagonal = worldBounds.diagonal
        val framed = gate.shouldFrame(diagonal)
        if (framed) {
            if (!cameraNode.frameToBounds(worldBounds, padding = padding)) {
                gate.recordNoContent()
                return false
            }
            fitDistance = distance
        }
        gate.recordFraming(diagonal, complete = roots.canFrameByDefault())
        return framed
    }

    /**
     * Resets the gate so the next frame re-runs the auto-fit pass from scratch. Call this when the
     * scene content is *replaced* so a shrinking union still re-frames — a growing union already
     * re-frames automatically via the diagonal-stability gate.
     */
    fun reset() {
        playbackTracker.clear()
        gate.reset()
        fitDistance = 0f
        lastFit = null
    }
}

/** Inputs that can change the fit while the content diagonal stays the same. */
internal data class AutoFitFramingKey(
    val contentPadding: ViewportPadding,
    val aspect: Double,
    val fitMode: FitMode?,
    val animationEnvelope: AnimationEnvelope?,
    val automaticCenterPosition: Position?,
    val playback: List<AutoFramingPlayback>,
    val padding: Float = DEFAULT_FRAMING_PADDING,
    val shapePadding: Float = padding,
    val orbit: Boolean = false,
)

internal fun autoFitFramingKey(
    contentPadding: ViewportPadding,
    aspect: Double,
    fitMode: FitMode?,
    animationEnvelope: AnimationEnvelope?,
    tracksAutomaticCenter: Boolean,
    contentPosition: Position,
    playback: List<AutoFramingPlayback>,
    padding: Float = DEFAULT_FRAMING_PADDING,
    shapePadding: Float = padding,
    orbit: Boolean = false,
) = AutoFitFramingKey(
    contentPadding = contentPadding,
    aspect = aspect,
    fitMode = fitMode,
    animationEnvelope = animationEnvelope,
    automaticCenterPosition = contentPosition.takeIf {
        tracksAutomaticCenter && fitMode == null && animationEnvelope == null
    },
    playback = playback,
    padding = padding,
    shapePadding = shapePadding,
    orbit = orbit,
)
