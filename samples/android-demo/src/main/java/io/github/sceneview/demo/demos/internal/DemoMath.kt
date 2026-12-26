package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Rotation
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure-Kotlin maths of the demos — framing, spin, placement, contact-shadow motion — kept out of
 * the composables so JVM tests cover it without Filament, ARCore or Compose.
 */
internal object DemoMath {
    /**
     * Camera placement that frames a model in the Model Viewer (#1439).
     *
     * Offsets are relative to the model's **bounding-box centre** in world space, so the caller
     * adds them to the measured centre — the model is never moved, the camera is.
     *
     * @property distance Eye-to-target distance, metres.
     * @property targetOffset Look-at point relative to the bbox centre. Non-zero when the visible
     *   band (between the top chrome and the dock) is not centred on the viewport: aiming the
     *   camera past the model puts the model in the middle of the band.
     * @property eyeOffset Eye position relative to the bbox centre — in front of the model (+Z,
     *   the glTF "front" convention) and pitched above it.
     */
    data class ViewerFraming(
        val distance: Float,
        val targetOffset: Triple<Float, Float, Float>,
        val eyeOffset: Triple<Float, Float, Float>,
    )

    /** A horizontal circle swept by a turning subject, relative to its rest-box centre. */
    data class SpinRing(val y: Float, val radius: Float)

    /**
     * Frames a model of the given AABB [extentX] × [extentY] × [extentZ] so that it spans [fill]
     * of the **visible** viewport band — the area between [topInset] (identity row) and
     * [bottomInset] (dock band + navigation bar) — seen from the front, [pitchDegrees] above.
     *
     * Filament derives the vertical FOV from the focal length against a fixed sensor height, so
     * the vertical framing is aspect-invariant and the horizontal extent follows `aspect`:
     * - `dVertical   = (extentY / 2) / (tan(vfov/2) · fill · visibleHeight / height)`
     * - `dHorizontal = (extentX / 2) / (tan(vfov/2) · aspect · horizontalFill)`
     *
     * The larger wins (fit, not cover). The distance is measured to the box centre; the horizontal
     * fit is taken at the box's front face, `extentZ / 2` closer. The height is the plain Y extent,
     * backed off by [DEPTH_ALLOWANCE] of the depth: folding the whole depth into it
     * (`ey·cos p + ez·sin p`) shrinks a deep model to a third of the band.
     *
     * The look-at target is shifted along the camera's up vector by the visible band's offset
     * from the viewport centre, expressed at the target distance — a band whose centre sits
     * above the viewport centre needs a target *below* the model so the model appears higher.
     * For an animated subject, [spinProfile] bounds the clip at all angles. A closer
     * [verticalFitScale] can only bring the camera as close as those limits allow.
     *
     * Degenerate extents and sizes fall back to safe values. The distance follows the subject at
     * every order of magnitude (#3543), between [MIN_VIEWER_DISTANCE] and [MAX_VIEWER_DISTANCE], so
     * callers must move the camera's near plane with it: see [viewerNearPlane].
     */
    fun viewerFraming(
        extentX: Float,
        extentY: Float,
        extentZ: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        topInset: Float,
        bottomInset: Float,
        verticalFovDegrees: Double = DEFAULT_VERTICAL_FOV_DEGREES,
        fill: Float = VIEWER_FILL,
        horizontalFill: Float = VIEWER_HORIZONTAL_FILL,
        pitchDegrees: Float = VIEWER_PITCH_DEGREES,
        verticalFitScale: Float = 1f,
        spinProfile: List<SpinRing> = emptyList(),
    ): ViewerFraming {
        fun safe(v: Float) = if (v.isFinite() && v > 0f) v else 0f
        val ex = safe(extentX); val ey = safe(extentY); val ez = safe(extentZ)
        val width = safe(viewportWidth).takeIf { it > 0f } ?: 1f
        val height = safe(viewportHeight).takeIf { it > 0f } ?: 1f
        val top = safe(topInset); val bottom = safe(bottomInset)
        val visibleHeight = (height - top - bottom).coerceAtLeast(height * 0.25f)
        val safeFill = if (fill.isFinite() && fill > 0f) fill else VIEWER_FILL
        val safeHorizontalFill = if (horizontalFill.isFinite() && horizontalFill > 0f) horizontalFill else VIEWER_HORIZONTAL_FILL
        val fovDegrees = verticalFovDegrees.takeIf { it.isFinite() }?.coerceIn(1.0, 179.0)
            ?: DEFAULT_VERTICAL_FOV_DEGREES
        val halfTan = tan(Math.toRadians(fovDegrees) / 2.0).toFloat()
        val pitch = Math.toRadians(pitchDegrees.toDouble())
        val cosP = cos(pitch).toFloat(); val sinP = sin(pitch).toFloat()

        val fillVertical = safeFill * visibleHeight / height
        val dVertical = if (ey > 0f) (ey / 2f) / (halfTan * fillVertical) else 0f
        val dHorizontal = if (ex > 0f) (ex / 2f) / (halfTan * (width / height) * safeHorizontalFill) else 0f
        // Deep models (the Fox is ~155 units long) carry their tallest part near the front face,
        // which perspective enlarges: a third of the depth on top of the fit distance lands them on
        // the target fill on device, and keeps the eye outside the box. The width is fitted at the
        // box's FRONT face (#4053), the widest the box can ever draw, so the margin
        // `horizontalFill` leaves is a real one.
        // A closer shot of a flying subject may use less height. Its wings still need
        // the full turned width and depth at the front of the box throughout the clip.
        val scale = verticalFitScale.takeIf { it > 0f && it <= 1f } ?: 1f
        val fit = max((dVertical + ez * DEPTH_ALLOWANCE) * scale, dHorizontal + ez / 2f)
        var distance = if (fit.isFinite() && fit > 0f) fit.coerceIn(MIN_VIEWER_DISTANCE, MAX_VIEWER_DISTANCE)
        else DEGENERATE_VIEWER_DISTANCE

        // Visible-band centre relative to the viewport centre, in half-viewport units; screen Y
        // grows downwards, so a band centred above the middle yields a negative value.
        val bandOffset = ((top - bottom) / 2f) / (height / 2f)
        var shift = bandOffset * distance * halfTan
        if (spinProfile.isNotEmpty() && top + bottom < height) {
            // A point fits above the lower edge when -up + bottomSlope * depth is at most
            // bottomSlope * distance - shift. The upper edge has the opposite signs.
            // Maximise each expression over all yaws of each ring, including perspective.
            val topSlope = halfTan * (1f - 2f * top / height)
            val bottomSlope = halfTan * (1f - 2f * bottom / height)
            val sideSlope = halfTan * width / height
            val upper = spinProfile.maxOf { (y, r) ->
                y * (cosP + topSlope * sinP) + r * abs(topSlope * cosP - sinP)
            }
            val lower = spinProfile.maxOf { (y, r) ->
                y * (bottomSlope * sinP - cosP) + r * abs(bottomSlope * cosP + sinP)
            }
            val sideFactor = hypot(1f / sideSlope, cosP)
            val horizontal = spinProfile.maxOf { (y, r) -> y * sinP + r * sideFactor }
            // Keep the intended zoom whenever a change of aim alone can fit both edges.
            distance = maxOf(distance, horizontal, (upper + lower) / (topSlope + bottomSlope))
                .coerceAtMost(MAX_VIEWER_DISTANCE)
            val centred = bandOffset * distance * halfTan
            shift = max(upper - topSlope * distance, min(centred, bottomSlope * distance - lower))
        }
        // Camera up vector for an eye pitched `p` above the target, looking down at it.
        val targetOffset = Triple(0f, shift * cosP, -shift * sinP)
        val eyeOffset = Triple(0f, targetOffset.second + distance * sinP, targetOffset.third + distance * cosP)
        return ViewerFraming(distance, targetOffset, eyeOffset)
    }

    /**
     * Floating-point floor on the framing distance — 1 mm, not a size opinion (#3543). A subject
     * whose fit distance is below this is smaller than the camera's own near plane can resolve.
     */
    const val MIN_VIEWER_DISTANCE = 0.001f

    /** Ceiling on the framing distance: the default far plane is 1000 m. */
    const val MAX_VIEWER_DISTANCE = 900f

    /** Distance used when the bounds measure nothing at all — an empty scene still needs a camera. */
    const val DEGENERATE_VIEWER_DISTANCE = 0.2f

    /**
     * Camera near plane for a scene framed at [distance] (#3543).
     *
     * The library's 1 cm default is right for the metre-scale subjects every bundled sample uses
     * and fatal for a small one: a 2 mm part frames at 5 mm, entirely inside a 1 cm near plane, so
     * even a correctly-placed camera renders nothing. A hundredth of the framing distance keeps a
     * comfortable margin at every scale — including a 4x pinch-in, which never gets closer than a
     * quarter of it — and is capped at the current default so metre-scale scenes keep exactly the
     * depth precision they have today.
     */
    fun viewerNearPlane(distance: Float, default: Float = DEFAULT_NEAR_PLANE): Float =
        if (distance.isFinite() && distance > 0f) min(default, distance * NEAR_PLANE_FRACTION) else default

    /** The library's [io.github.sceneview.node.CameraNode] near-plane default, in metres. */
    const val DEFAULT_NEAR_PLANE = 0.01f

    /** Share of the framing distance the near plane sits at, when that is closer than the default. */
    const val NEAR_PLANE_FRACTION = 0.01f

    /** Fraction of the visible band the framed model spans (QA target: 60–70 %). */
    const val VIEWER_FILL = 0.65f

    /**
     * Fraction of the viewport WIDTH a model's front face may span. Looser than [VIEWER_FILL]: on
     * a portrait phone 65 % of the visible height is wider than the screen, so a compact model is
     * width-limited. At 0.73 a subject seen three-quarter keeps a margin on both edges: its corners
     * reach past the front-face measure (#5483).
     */
    const val VIEWER_HORIZONTAL_FILL = 0.73f

    /** Share of the model's depth added to the fit distance — see [viewerFraming]. */
    const val DEPTH_ALLOWANCE = 1f / 3f

    /** Elevation of the viewer camera above the model's horizontal plane, degrees. */
    const val VIEWER_PITCH_DEGREES = 12f

    /**
     * The spin angle after [deltaNanos], always in `[0, 360)`. A negative delta (the clock can tick
     * backwards) counts as 0, and a negative rate spins the other way. The default rate makes one
     * turn every 10 s.
     */
    fun nextSpinDegrees(
        previousDegrees: Float,
        deltaNanos: Long,
        ratePerSecond: Float = 36f,
    ): Float {
        if (deltaNanos <= 0L) return previousDegrees.wrapTo360()
        val deltaSec = deltaNanos / 1_000_000_000f
        val raw = previousDegrees + deltaSec * ratePerSecond
        return raw.wrapTo360()
    }

    private fun Float.wrapTo360(): Float = ((this % 360f) + 360f) % 360f

    /** Default AR subject and its estimated physical longest dimension. */
    val PLACEMENT_SUBJECT_ASSET = DemoSubjects.arPlacement.assetPath
    val PLACEMENT_SUBJECT_SIZE_METRES = DemoSubjects.arPlacement.realSizeMetres

    /**
     * Per-asset yaw, in degrees, that an AR placement adds on top of an asset's loaded glTF
     * pose. Empty: every bundled asset already faces +Z.
     *
     * It is a yaw table on purpose — see [placementRotationFor].
     */
    private val PLACEMENT_YAW_DEGREES: Map<String, Float> = emptyMap()

    /**
     * The rotation every AR placement screen puts on a model on top of its loaded glTF pose.
     *
     * **It can only turn a model, never tilt it.** glTF defines +Y as up and +Z as front, and
     * gltfio applies every node transform in the file, so a loaded model already stands the way its
     * author meant — including a file whose root node carries a Z-up-to-Y-up quaternion, which must
     * not be "undone" here (#3735). An asset that really is authored lying down is fixed in the file.
     */
    fun placementRotationFor(assetPath: String): Rotation =
        Rotation(y = PLACEMENT_YAW_DEGREES[assetPath] ?: 0f)

    /**
     * The offset `(dx, dz)` from a centre once turned by [sceneYaw] degrees about the vertical
     * through it; the caller adds the centre back.
     *
     * The rotation is **clockwise in (x, z)** — at 90°, `(1, 0)` goes to `(0, -1)` — which is the
     * sign convention of a node's `Rotation(y = …)`: a model spun about its own centre passes the
     * same signed angle to both (#3821), and a turntable whose models keep facing the camera gives
     * each of them `Rotation(y = -sceneYaw)`.
     */
    fun rotateAroundCentre(dx: Float, dz: Float, sceneYaw: Float): Pair<Float, Float> {
        val rad = Math.toRadians(sceneYaw.toDouble())
        val cosY = cos(rad).toFloat()
        val sinY = sin(rad).toFloat()
        val rx = dx * cosY + dz * sinY
        val rz = -dx * sinY + dz * cosY
        return rx to rz
    }

    /**
     * SceneView's default 28 mm lens against a 24 mm sensor height ⇒ ≈46.4° vertical FOV: the
     * [viewerFraming] default, and its fallback when handed a non-finite FOV.
     */
    const val DEFAULT_VERTICAL_FOV_DEGREES = 46.4

    // ── AnimationPhysicsDemo ─────────────────────────────────────────────────

    /** Vertical FOV of every camera shot but the dolly zoom, in degrees. */
    const val DEFAULT_FOV_DEGREES = 45f

    /** Inclusive playback-speed range of the speed slider. */
    val ANIMATION_SPEED_RANGE: ClosedFloatingPointRange<Float> = 0.25f..3f

    /** Inclusive range of the IBL-intensity slider, in lux. */
    val IBL_INTENSITY_RANGE: ClosedFloatingPointRange<Float> = 0f..10_000f

    // ── ContactShadowPreviewDemo motion ──────────────────────────────────────

    /** One ground-to-ground hop of the grounded subject, in nanoseconds (2.6 s). */
    const val CONTACT_BOUNCE_PERIOD_NANOS = 2_600_000_000L

    /** Peak height of that hop, in metres. */
    const val CONTACT_BOUNCE_MAX_HEIGHT_METERS = 0.34f

    /**
     * Height of the bouncing subject above the floor, [elapsedNanos] into the loop.
     *
     * The rectified sine is deliberate: `|sin|` has a non-zero slope at the zero crossings, so the
     * subject visibly *strikes* the floor once per period instead of easing into it.
     *
     * The phase is reduced with integer math before the float conversion, so precision never
     * degrades however long the demo runs. `t = 0` is ground contact, the pose QA mode freezes at.
     */
    fun bounceHeight(elapsedNanos: Long): Float {
        if (elapsedNanos <= 0L) return 0f
        val phase = (elapsedNanos % CONTACT_BOUNCE_PERIOD_NANOS).toFloat() / CONTACT_BOUNCE_PERIOD_NANOS.toFloat()
        return CONTACT_BOUNCE_MAX_HEIGHT_METERS * abs(sin(PI.toFloat() * phase))
    }

    /**
     * Share of its opacity the contact shadow keeps when its subject is [height] metres up: `1` at
     * contact, fading linearly to `0.45` at the top of the hop.
     *
     * A contact shadow is an ambient-occlusion pool, densest at contact. The 0.45 is measured, not
     * a taste call: at 0.28 the pool was near-invisible on the light floor at the peak, and the
     * grounded-vs-floating contrast blinked out at the top of every hop (PR #2851).
     */
    fun groundingIntensityFactor(height: Float): Float = 1f - 0.55f * lift(height)

    /** Scale of the contact-shadow quad at [height]: `1` at contact, growing to `1.5` at the peak. */
    fun groundingSpread(height: Float): Float = 1f + 0.5f * lift(height)

    /** [height] as a share of the hop's peak, in `0..1`. */
    private fun lift(height: Float): Float = (height / CONTACT_BOUNCE_MAX_HEIGHT_METERS).coerceIn(0f, 1f)

    /**
     * Horizontal offset `(dx, dz)`, in metres, of the contact shadow when its subject is [height]
     * up: the base projected onto the ground along the key light's travel direction, that is
     * `height / |lightDirY|` along the light's horizontal component.
     *
     * The shadow's **path** is the strongest grounding cue there is (the "ball-in-a-box" illusion):
     * dimming and spreading alone read as a fainter shadow, not as a higher subject. A light with
     * no vertical component would project to infinity, so it returns no offset.
     */
    fun groundingShadowOffset(
        height: Float,
        lightDirX: Float,
        lightDirY: Float,
        lightDirZ: Float,
    ): Pair<Float, Float> {
        if (height <= 0f) return 0f to 0f
        val vertical = abs(lightDirY)
        if (vertical <= 1e-4f) return 0f to 0f
        val k = height / vertical
        return (lightDirX * k) to (lightDirZ * k)
    }

    /**
     * Bob period of the floating twin, in nanoseconds (3.4 s). Longer than and non-harmonic with
     * [CONTACT_BOUNCE_PERIOD_NANOS], so the two subjects read as independent.
     */
    const val CONTACT_FLOAT_PERIOD_NANOS = 3_400_000_000L

    /** Peak bob deviation of the floating twin, in metres. */
    const val CONTACT_FLOAT_BOB_METERS = 0.05f

    /**
     * Height of the floating twin's **centre** at [elapsedNanos]: a slow sine bob around [centerY].
     *
     * A plain sine where [bounceHeight] is a rectified one: the motion, not the missing shadow, is
     * what reads as airborne (#2740). `t = 0` returns exactly [centerY], the pose QA mode freezes at.
     */
    fun floatHoverY(elapsedNanos: Long, centerY: Float): Float {
        val phase = (elapsedNanos.coerceAtLeast(0L) % CONTACT_FLOAT_PERIOD_NANOS).toFloat() /
            CONTACT_FLOAT_PERIOD_NANOS.toFloat()
        return centerY + CONTACT_FLOAT_BOB_METERS * sin(2f * PI.toFloat() * phase)
    }
}
