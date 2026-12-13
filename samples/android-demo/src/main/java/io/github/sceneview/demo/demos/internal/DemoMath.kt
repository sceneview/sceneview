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
 * Pure-Kotlin math helpers extracted from the Compose demos so they can be exercised
 * by JVM unit tests without firing up Filament / ARCore / Compose.
 *
 * Each function is the **single source of truth** for the calculation it implements —
 * the demo composables just call into here. Adding a JVM test for any of these
 * functions is the cheapest way to pin the demo's visible behaviour against
 * regressions, since the math drives the screen pixels (rotation, animation curve,
 * slider derivation) and the math is what tends to break when someone refactors.
 *
 * Closes part of [#880](https://github.com/sceneview/sceneview/issues/880) — the
 * non-AR demo regression-detection roadmap.
 */
internal object DemoMath {
    /**
     * Camera placement that frames a model in the Model Viewer (#1439, QA round 3).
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

    /**
     * Frames a model of the given AABB [extentX] × [extentY] × [extentZ] so that it spans [fill]
     * of the **visible** viewport band — the area between [topInset] (identity row) and
     * [bottomInset] (dock band + navigation bar) — seen from the front, [pitchDegrees] above.
     *
     * Filament derives the vertical FOV from the focal length against a fixed sensor height, so
     * the vertical framing is aspect-invariant and the horizontal extent follows `aspect`:
     * - `dVertical   = (projectedHeight / 2) / (tan(vfov/2) · fill · visibleHeight / height)`
     * - `dHorizontal = (extentX / 2) / (tan(vfov/2) · aspect · horizontalFill)`
     *
     * The larger wins (fit, not cover); the horizontal one is measured to the box's front face,
 * `extentZ / 2` closer than the centre. The distance is measured to the bbox centre and the
     * height is the plain Y extent: an AABB is already looser than the silhouette, and folding
     * the depth into the height (`ey·cos p + ez·sin p`) shrank deep models like the Fox to a
     * third of the band; a [DEPTH_ALLOWANCE] share of the depth is added instead.
     *
     * The look-at target is shifted along the camera's up vector by the visible band's offset
     * from the viewport centre, expressed at the target distance — a band whose centre sits
     * above the viewport centre needs a target *below* the model so the model appears higher.
     *
     * Degenerate inputs (non-finite / non-positive extents or sizes) fall back to safe values.
     *
     * **The distance follows the subject at every order of magnitude (#3543).** It used to be
     * clamped to `[0.2, 900]`, and that 20 cm floor is what made a 2 mm mesh open as a
     * near-invisible dot with a Recenter that could not fix it: the fit distance is ~5 mm, the
     * clamp pushed the camera forty times further out, and Recenter dutifully returned to the same
     * wrong place. Only the far end is a real constraint now — the bundled Khronos Fox is ~155
     * glTF units and must stay inside the default 1000 m far plane — while the near end is
     * [MIN_VIEWER_DISTANCE], a floating-point guard rather than a size opinion. A model too small
     * to frame at that distance cannot be seen at any distance. Callers must move the camera's
     * near plane with it: see [viewerNearPlane].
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
        // Deep models (the Fox is ~155 units long) carry their tallest part near the front
        // face, which perspective enlarges: a third of the depth on top of the fit distance
        // lands them on the target fill on device (a full half over-corrected, none
        // under-corrected). It also keeps the eye outside the box.
        //
        // The width is fitted at the box's FRONT face, half the depth closer than the centre
        // (#4053). Fitted at the centre with only the third, the front corners of a wide, deep
        // model (a streamed treasure chest) projected past `horizontalFill` and the model ran
        // into both screen edges. At the front face, `horizontalFill` is the widest the box can
        // ever draw, so the margin it leaves is a real one.
        val fit = max(dVertical + ez * DEPTH_ALLOWANCE, dHorizontal + ez / 2f)
        val distance = if (fit.isFinite() && fit > 0f) fit.coerceIn(MIN_VIEWER_DISTANCE, MAX_VIEWER_DISTANCE)
        else DEGENERATE_VIEWER_DISTANCE

        // Visible-band centre relative to the viewport centre, in half-viewport units; screen Y
        // grows downwards, so a band centred above the middle yields a negative value.
        val bandOffset = ((top - bottom) / 2f) / (height / 2f)
        val shift = bandOffset * distance * halfTan
        // Camera up vector for an eye pitched `p` above the target, looking down at it.
        val targetOffset = Triple(0f, shift * cosP, -shift * sinP)
        val eyeOffset = Triple(0f, targetOffset.second + distance * sinP, targetOffset.third + distance * cosP)
        return ViewerFraming(distance, targetOffset, eyeOffset)
    }

    /**
     * Frames the Explorer's Idle envelope from any yaw at the showroom pitch. The upright span
     * sets the shot size, then the cylinder swept by the X/Z footprint guards the band and sides.
     * [halfWidth] and [halfDepth] refer to the unrotated envelope.
     */
    fun explorerFraming(
        halfWidth: Float,
        halfHeight: Float,
        halfDepth: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        topInset: Float,
        bottomInset: Float,
        verticalFovDegrees: Double,
        pitchDegrees: Float,
    ): ViewerFraming {
        val height = viewportHeight.coerceAtLeast(1f)
        val bandFraction = ((height - topInset - bottomInset) / height).coerceIn(0.25f, 1f)
        val halfTan = tan(Math.toRadians(verticalFovDegrees) / 2.0).toFloat()
        val bandCenterSlope = (bottomInset - topInset) / height * halfTan
        val pitch = Math.toRadians(pitchDegrees.toDouble())
        val cosPitch = cos(pitch).toFloat()
        val sinPitch = sin(pitch).toFloat()
        val orbitRadius = hypot(halfWidth, halfDepth)
        val horizontalSlope = halfTan * viewportWidth.coerceAtLeast(0.001f) / height * 0.98f

        // Multiply each projected edge inequality by its perspective depth. The extreme over
        // the swept cylinder is then the sum of the vertical and radial support distances.
        fun bandDistance(fill: Float, radius: Float): Float {
            val slope = halfTan * bandFraction * fill
            fun edge(sign: Float): Float {
                val y = sign * (cosPitch + bandCenterSlope * sinPitch) + slope * sinPitch
                val z = sign * (-sinPitch + bandCenterSlope * cosPitch) + slope * cosPitch
                return (abs(y) * halfHeight + abs(z) * radius) / slope
            }
            return max(edge(1f), edge(-1f))
        }

        val widthDistance = halfHeight * abs(sinPitch) + orbitRadius * hypot(1f / horizontalSlope, cosPitch)
        val distance = maxOf(
            bandDistance(fill = 0.58f, radius = 0f),
            bandDistance(fill = 0.94f, radius = orbitRadius),
            widthDistance,
        ).coerceIn(MIN_VIEWER_DISTANCE, MAX_VIEWER_DISTANCE)
        val shift = -bandCenterSlope * distance
        val target = Triple(0f, shift * cosPitch, -shift * sinPitch)
        val eye = Triple(0f, target.second + distance * sinPitch, target.third + distance * cosPitch)
        return ViewerFraming(distance, target, eye)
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
     * a portrait phone 65 % of the visible height is wider than the screen, so a compact model
     * (the helmet) is width-limited — this keeps it from shrinking to a third of the band.
     *
     * 0.86, not the 0.92 it was (#4053): measured at the front face it leaves 7 % of the width
     * on each side, so a wide model sits inside the screen instead of touching both edges.
     * 0.73 since the Chronograph took over the viewer (#5483): at the three-quarter resting angle
     * its lugs reached past that front-face measure and touched both edges on the Pixel 4a, so
     * the art director asked for the camera 18 % further back (0.86 / 1.18).
     */
    const val VIEWER_HORIZONTAL_FILL = 0.73f

    /** Share of the model's depth added to the fit distance — see [viewerFraming]. */
    const val DEPTH_ALLOWANCE = 1f / 3f

    /** Elevation of the viewer camera above the model's horizontal plane, degrees. */
    const val VIEWER_PITCH_DEGREES = 12f

    /**
     * Y-axis spin used by [io.github.sceneview.demo.demos.GeometryDemo]. Returns the
     * next rotation angle in degrees, advancing [previousDegrees] by `ratePerSecond *
     * deltaNanos` and wrapping at 360°.
     *
     * The wrap is `((next % 360) + 360) % 360` so callers passing a deliberately
     * negative rate (reverse spin) still land in `[0, 360)`. Without the second
     * modulo, Kotlin's `%` returns a negative remainder for negative operands.
     *
     * @param previousDegrees Last spin angle (must be in `[0, 360)`).
     * @param deltaNanos      Elapsed time since the previous frame, in nanoseconds. The
     *                        Choreographer typically delivers ~16.67 ms (≈16 666 666 ns)
     *                        per frame on a 60 Hz display. Negative values clamp to 0.
     * @param ratePerSecond   Rotation speed in degrees per second. Default 36°/s gives
     *                        one full revolution every 10 s — slow enough to see, fast
     *                        enough to read as motion.
     * @return Next rotation angle, always in `[0, 360)`.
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
     * The rotation every AR placement screen puts on a model on top of its loaded glTF pose
     * — the one seam `PlacedModelNode`, `ARFeatureComparison` and `PointAndAskDemo` read.
     *
     * **It can only turn a model, never tilt it.** glTF defines +Y as up and +Z as front,
     * and gltfio applies every node transform in the file, so a model already stands the way
     * its author meant as soon as it is loaded. The Model Viewer shows it that way with no
     * correction; an AR plane anchor is Y-up too, so AR must show it the same way.
     *
     * History ([#3735](https://github.com/sceneview/sceneview/issues/3735)): #1477 read the
     * Khronos *DamagedHelmet*'s root-node quaternion `(0.7071, 0, 0, 0.7071)` (+90° X) as a
     * leftover and undid it here with `Rotation(x = -90f)`. That quaternion is the file's own
     * Z-up-to-Y-up conversion — the transform that stands the helmet up. Undoing it laid the
     * helmet on its back with the visor to the ceiling, in AR only, while the Model Viewer
     * (which applies nothing, `ModelViewerDemo`) kept showing it upright: "View in AR" put a
     * different object in the room than the one on screen. Returning a pure yaw makes that
     * mistake impossible to write back in; an asset that really is authored lying down is
     * fixed in the file, not here.
     *
     * @param assetPath The bundled asset path passed to `rememberModelInstance`.
     * @return A pure-yaw rotation (degrees) to apply on top of the loaded pose.
     */
    fun placementRotationFor(assetPath: String): Rotation =
        Rotation(y = PLACEMENT_YAW_DEGREES[assetPath] ?: 0f)

    /**
     * Tabletop-display rotation used by [io.github.sceneview.demo.demos.ModelViewerDemo]'s
     * Multi-Model section (formerly `MultiModelDemo`, #2239 Batch 5).
     * Each model has a fixed `(dx, dz)` offset relative to the formation centre at
     * `(0, _, centerZ)`. As `sceneYaw` advances, the formation rotates around the
     * centre. Returns the new world-space `(x, z)` for the model.
     *
     * The rotation is **clockwise in (x, z)** when looking down +Y — combined with
     * each model's per-frame `Rotation(y = -sceneYaw)` (counter-clockwise in
     * Filament's Y-up right-handed convention), every model keeps facing the camera
     * even as the formation orbits. This is the visual "turntable display" effect.
     *
     * @param dx       Model's offset on the X axis (relative to formation centre).
     * @param dz       Model's offset on the Z axis (relative to formation centre,
     *                 i.e. `worldZ - centerZ`).
     * @param sceneYaw Current scene yaw in degrees.
     * @return The new local `(x, z)` after rotation. Caller adds the centre back to
     *         get world-space coordinates.
     */
    fun rotateAroundCentre(dx: Float, dz: Float, sceneYaw: Float): Pair<Float, Float> {
        val rad = Math.toRadians(sceneYaw.toDouble())
        val cosY = cos(rad).toFloat()
        val sinY = sin(rad).toFloat()
        // Clockwise in (x, z) when viewed from +Y down — see KDoc.
        val rx = dx * cosY + dz * sinY
        val rz = -dx * sinY + dz * cosY
        return rx to rz
    }

    /**
     * SceneView's default 28 mm lens against a 24 mm sensor height ⇒ ≈46.4° vertical FOV: the
     * [viewerFraming] default, and its fallback when handed a non-finite FOV.
     */
    const val DEFAULT_VERTICAL_FOV_DEGREES = 46.4

    // ── AnimationDemo cinematic-camera choreography ──────────────────────────

    /**
     * The five scripted camera shots offered by
     * [io.github.sceneview.demo.demos.AnimationPhysicsDemo] (Animation tab).
     *
     * Mirrors the demo's private `CameraMode` enum — kept as a separate public
     * type in [DemoMath] so the choreography ([cameraModeScript]) can be
     * JVM-unit-tested without touching the Compose / Filament demo body.
     */
    enum class CameraShot { HERO, REVEAL, VERTIGO, TRACKING, FREE }

    /**
     * One keyframe in a cinematic camera shot. Each step animates the spherical
     * camera coordinates (and, for VERTIGO, the lens FOV) to [target values][to]
     * over [durationMillis]; a step with `durationMillis == 0` is an instant
     * `snapTo`, and a step with all-null targets is a pure hold ([holdMillis]).
     *
     * This is a *specification* of the choreography in `AnimationDemo`'s
     * `LifecyclePausingLaunchedEffect` — it pins the keyframe values (radii,
     * yaw sweep, FOV range, hold beats) so a refactor that drifts the cinematic
     * timing fails a unit test instead of silently shipping. The demo keeps
     * driving the real `Animatable`s imperatively; this model is the
     * golden reference those values are checked against.
     */
    data class CameraStep(
        /** Human-readable label for the beat (test diagnostics only). */
        val label: String,
        /** Target yaw in degrees, or `null` to leave yaw unchanged. */
        val yaw: Float? = null,
        /** Target orbit radius in metres, or `null` to leave radius unchanged. */
        val radius: Float? = null,
        /** Target camera Y-height in metres, or `null` to leave height unchanged. */
        val yHeight: Float? = null,
        /** Target vertical FOV in degrees (VERTIGO only), or `null` to leave FOV unchanged. */
        val fov: Float? = null,
        /** Tween duration in ms. `0` means an instant snap (no interpolation). */
        val durationMillis: Int = 0,
        /** Extra dwell after the tween completes, in ms (the cinematic "beat"). */
        val holdMillis: Int = 0,
    )

    /** Default vertical FOV (degrees) — a 50 mm-equivalent natural cinema lens. */
    const val DEFAULT_FOV_DEGREES = 45f

    /** Base orbit radius (metres) used as the framing reference for all shots. */
    const val BASE_RADIUS = 3.5f

    /** Base camera Y-height (metres) — level with the soldier's chest target. */
    const val BASE_Y_HEIGHT = 0.5f

    /** Inclusive playback-speed range of the AnimationDemo speed slider. */
    val ANIMATION_SPEED_RANGE: ClosedFloatingPointRange<Float> = 0.25f..3f

    /** Inclusive IBL-intensity range (lux) of the AnimationDemo IBL slider. */
    val IBL_INTENSITY_RANGE: ClosedFloatingPointRange<Float> = 0f..10_000f

    // ── ContactShadowPreviewDemo bounce choreography ─────────────────────────

    /**
     * One full ground-to-ground hop of the contact-shadow preview's comparison boxes,
     * in nanoseconds (2.6 s). Slow enough to read the shadow's response at the landing,
     * fast enough that the loop never feels idle.
     */
    const val CONTACT_BOUNCE_PERIOD_NANOS = 2_600_000_000L

    /** Peak height (metres) reached at the middle of each hop. */
    const val CONTACT_BOUNCE_MAX_HEIGHT_METERS = 0.34f

    /**
     * Height above the floor of the contact-shadow preview's bouncing boxes at
     * [elapsedNanos] into the loop: `maxHeight * |sin(π · t / period)|`.
     *
     * The rectified sine is deliberate — unlike a smooth hover (`(1-cos)/2`), `|sin|`
     * has a **non-zero slope at the zero crossings**, so the box visibly *strikes* the
     * floor once per period instead of easing into it. The landing instant is the
     * event the contact shadow exists to sell (the pool snaps dark and tight exactly
     * when the box touches), so the motion is shaped to emphasise it.
     *
     * The phase is reduced with integer math (`elapsedNanos % periodNanos`) **before**
     * the float conversion, so precision never degrades no matter how long the demo
     * runs. `t = 0` starts at ground contact — which is also the deterministic pose QA
     * mode freezes at (a zeroed clock).
     *
     * @param elapsedNanos Accumulated animation time. Values `<= 0` return `0` (contact).
     * @param periodNanos  Loop period. Values `<= 0` return `0` rather than dividing by zero.
     * @param maxHeight    Peak hop height in metres.
     * @return Height in `[0, maxHeight]`.
     */
    fun bounceHeight(
        elapsedNanos: Long,
        periodNanos: Long = CONTACT_BOUNCE_PERIOD_NANOS,
        maxHeight: Float = CONTACT_BOUNCE_MAX_HEIGHT_METERS,
    ): Float {
        if (elapsedNanos <= 0L || periodNanos <= 0L || maxHeight <= 0f) return 0f
        val phase = (elapsedNanos % periodNanos).toFloat() / periodNanos.toFloat()
        return maxHeight * abs(sin(PI.toFloat() * phase))
    }

    /**
     * How much of its base opacity a contact shadow keeps when its object hovers
     * [height] above the surface: `1` at contact, fading linearly to [liftedFactor]
     * at [maxHeight].
     *
     * This is the perceptual core of the preview. A contact shadow is an
     * ambient-occlusion pool: the closer the object, the more sky it blocks from the
     * patch beneath it, so the pool is densest at contact and washes out as the object
     * lifts. Coupling the pool's opacity to the hop height is what makes the grounded
     * box read as *landing on* the floor while its shadowless twin reads as floating —
     * the object/shadow motion-coupling cue (the classic "ball-in-a-box" illusion).
     *
     * Never returns less than [liftedFactor]: the pool must stay faintly visible at
     * the top of the hop so the eye keeps attributing it to the box. The default is
     * 0.45, not the physically purer 0.28 it shipped with: device QA measured the
     * 0.28 pool at ~0.15 alpha at the peak — near-invisible on the demo's light floor,
     * so the grounded-vs-floating contrast blinked out at the top of every hop. 0.45
     * keeps the pool legible at every phase while preserving a 2.2× contact/peak fade.
     * That measurement, its method (matched box-height crops under an identical
     * fixed-range contrast stretch) and the before/after evidence are recorded in the
     * QA report on PR #2851 — this default is empirical, not a taste call.
     *
     * @param height       Current hover height, metres. Coerced into `[0, maxHeight]`.
     * @param maxHeight    Height at which the factor bottoms out. `<= 0` returns `1`.
     * @param liftedFactor Factor kept at [maxHeight], in `0..1`.
     * @return Multiplier in `[liftedFactor, 1]`.
     */
    fun groundingIntensityFactor(
        height: Float,
        maxHeight: Float = CONTACT_BOUNCE_MAX_HEIGHT_METERS,
        liftedFactor: Float = 0.45f,
    ): Float {
        if (maxHeight <= 0f) return 1f
        val lift = (height / maxHeight).coerceIn(0f, 1f)
        return 1f - (1f - liftedFactor) * lift
    }

    /**
     * Uniform scale of the contact-shadow quad when its object hovers [height] above
     * the surface: `1` at contact, growing linearly to [liftedSpread] at [maxHeight].
     *
     * Physically, lifting an occluder widens its penumbra: the pool spreads and
     * softens as the object rises, then snaps back tight at the landing. Paired with
     * [groundingIntensityFactor] (dimming), this scale (spreading) completes the
     * ambient-occlusion response — dark-and-tight on contact, faint-and-wide in the air.
     *
     * @param height       Current hover height, metres. Coerced into `[0, maxHeight]`.
     * @param maxHeight    Height at which the spread tops out. `<= 0` returns `1`.
     * @param liftedSpread Scale reached at [maxHeight]. `>= 1`.
     * @return Scale in `[1, liftedSpread]`.
     */
    fun groundingSpread(
        height: Float,
        maxHeight: Float = CONTACT_BOUNCE_MAX_HEIGHT_METERS,
        liftedSpread: Float = 1.5f,
    ): Float {
        if (maxHeight <= 0f) return 1f
        val lift = (height / maxHeight).coerceIn(0f, 1f)
        return 1f + (liftedSpread - 1f) * lift
    }

    /**
     * Horizontal ground offset `(dx, dz)` of a contact shadow when its object hovers [height]
     * above the floor: the pool *slides out from under* the object as it lifts and slides back
     * beneath it on the way down.
     *
     * This is the perceptual payload the preview was missing. Dimming
     * ([groundingIntensityFactor]) and spreading ([groundingSpread]) alone leave the pool pinned
     * under the box — a lifted object still reads as merely "a fainter shadow", not as "higher".
     * The shadow's **path** is the strongest grounding cue the visual system has (the classic
     * "ball-in-a-box" illusion: the same vertical trajectory reads as bouncing or floating
     * depending only on where the shadow goes). Moving the pool is what makes the grounded box
     * read as *landing on* the floor while its shadowless twin, animated identically, floats.
     *
     * The offset is the exact geometric projection of the object's base along the key light: a
     * directional light travelling `(lightDirX, lightDirY, lightDirZ)` throws a point at height
     * `h` onto the ground `h / |lightDirY|` along the light's horizontal component. A light with
     * no vertical component (`|lightDirY| ~ 0`) grazes the floor and would project to infinity,
     * so it returns no offset rather than a `NaN`/∞ position.
     *
     * @param height    Current hover height, metres. Values `<= 0` (contact) return `(0, 0)`.
     * @param lightDirX Key-light travel direction, X component.
     * @param lightDirY Key-light travel direction, Y component (negative for a ceiling light).
     * @param lightDirZ Key-light travel direction, Z component.
     * @return The `(dx, dz)` in metres to add to the pool's ground position.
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
     * Bob period (nanoseconds, 3.4 s) of the contact-shadow preview's FLOATING box.
     *
     * Deliberately *longer* and non-harmonic with [CONTACT_BOUNCE_PERIOD_NANOS] (2.6 s): the
     * two boxes drift out of phase, which reads as "two independent objects doing two different
     * things" rather than a single synchronised animation.
     */
    const val CONTACT_FLOAT_PERIOD_NANOS = 3_400_000_000L

    /**
     * Rest height (metres, box **centre**) of the floating box.
     *
     * The two boxes are 0.82 m apart along X and never intersect, so what this constant buys is
     * a **vertical reading order on screen**, not a physical gap. The real geometry, with the
     * demo's real-size stool (0.458 m tall, half-height 0.229 m) and 0.34 m hop peak:
     *
     * | face | metres |
     * |---|---|
     * | grounded box top, at its landing pose | 0.458 |
     * | grounded box top, at the peak of the hop | 0.798 |
     * | floating box bottom, at the bottom of the bob | 0.461 |
     * | floating box top, at the bottom of the bob | 0.919 |
     * | floating box top, at the top of the bob | 1.019 |
     *
     * So there is **no face-to-face clearance over the hopping box**: at the peak of the hop the
     * grounded box's top face is 0.337 m *above* the floating box's lowest bottom face — the two
     * silhouettes overlap in screen-Y, and they are only told apart by their horizontal
     * separation. Against the grounded box's *landing* pose the floating box clears it by 3 mm,
     * the floor this constant may never sink below.
     *
     * What the constants *do* guarantee, and what carries the "aloft" reading at every phase, is
     * a **top-face** ordering: the floating box's top face at its lowest (0.919 m) still sits
     * 0.121 m above the grounded box's top face at its highest (0.798 m), so the floating box is
     * never overtaken by its hopping twin. Its own top face stays 0.121 m below the 32 cm wall
     * clock (1.019 m vs 1.14 m). All four figures are pinned by the
     * `floatHoverY stool bounds clear the landed stool and stay below the wall clock` test.
     *
     * 0.74 m since the stool went to its real size (2026-11-29); it was 0.62 m for a 0.38 m box.
     */
    const val CONTACT_FLOAT_CENTER_Y_METERS = 0.74f

    /** Peak bob deviation of the floating box from [CONTACT_FLOAT_CENTER_Y_METERS], metres. */
    const val CONTACT_FLOAT_BOB_METERS = 0.05f

    /**
     * Vertical position (box **centre**, metres) of the contact-shadow preview's FLOATING box
     * at [elapsedNanos]: a slow, smooth sine bob of ±[bobAmplitude] around [centerY].
     *
     * This is the *positive* half of the grounded-vs-floating comparison. Its twin
     * ([bounceHeight]) is a **rectified** sine that STRIKES the floor once per period; this is a
     * **plain** sine — smooth at every phase, no zero-crossing landing, and centred high above
     * the floor so the box never touches it. One box hammers the ground (its contact pool snaps
     * dark at each landing); its twin serenely levitates. The floating box's *motion* — not the
     * mere absence of a shadow — is what makes it read as airborne (#2740): a shadow that is
     * simply missing reads as a rendering bug, but a box visibly hovering high and bobbing reads
     * as floating, so of course it casts no contact shadow.
     *
     * `t = 0` returns exactly [centerY] (`sin 0 = 0`), the deterministic pose QA mode freezes at
     * — the same zeroed clock that lands [bounceHeight]'s box on the floor.
     *
     * @param elapsedNanos Accumulated animation time. Values `<= 0` are treated as `0` (rest).
     * @param periodNanos  Bob period. Values `<= 0` return [centerY] rather than dividing by zero.
     * @param centerY      Rest height of the box centre, metres.
     * @param bobAmplitude Peak deviation from [centerY], metres.
     * @return Box-centre height in `[centerY - bobAmplitude, centerY + bobAmplitude]`.
     */
    fun floatHoverY(
        elapsedNanos: Long,
        periodNanos: Long = CONTACT_FLOAT_PERIOD_NANOS,
        centerY: Float = CONTACT_FLOAT_CENTER_Y_METERS,
        bobAmplitude: Float = CONTACT_FLOAT_BOB_METERS,
    ): Float {
        if (periodNanos <= 0L) return centerY
        val safeElapsed = if (elapsedNanos <= 0L) 0L else elapsedNanos
        val phase = (safeElapsed % periodNanos).toFloat() / periodNanos.toFloat()
        return centerY + bobAmplitude * sin(2f * PI.toFloat() * phase)
    }

    /**
     * The keyframe choreography for one cinematic [shot] of
     * [io.github.sceneview.demo.demos.AnimationPhysicsDemo] (Animation tab).
     *
     * Returns the ordered list of [CameraStep]s that make up **one loop** of the
     * shot (the demo replays the list forever). [CameraShot.FREE] returns an
     * empty list — there is no scripted motion, the user drives the camera.
     *
     * The returned values are the single source of truth for the shot's framing:
     * a unit test pins them, and any drift in the demo's hand-written
     * `animateTo` calls is caught by comparing against this model.
     */
    fun cameraModeScript(shot: CameraShot): List<CameraStep> = when (shot) {
        CameraShot.HERO -> listOf(
            // Eyes-level heroic orbit broken into 4 segments with a 2 s hold at
            // the front-3/4 angle for a cinematic beat.
            CameraStep("enter", radius = BASE_RADIUS + 0.2f, yHeight = 0.55f, durationMillis = 0),
            CameraStep("reset-yaw", yaw = 0f, durationMillis = 0),
            CameraStep("q1 0→45", yaw = 45f, durationMillis = 5_000, holdMillis = 2_000),
            CameraStep("q2 45→180", yaw = 180f, durationMillis = 8_000),
            CameraStep("half 180→360", yaw = 360f, durationMillis = 10_000),
        )
        CameraShot.REVEAL -> listOf(
            // Close-up → wide high-angle dolly-out. Slight 15° off-axis hold.
            CameraStep("off-axis", yaw = 15f, durationMillis = 0),
            CameraStep("close-up", radius = 1.5f, yHeight = 0.9f, durationMillis = 0),
            CameraStep("pull-back", radius = 5.0f, yHeight = 1.2f, durationMillis = 6_000, holdMillis = 2_000),
        )
        CameraShot.VERTIGO -> listOf(
            // Hitchcock dolly-zoom — radius and FOV move in opposition.
            CameraStep("enter", yaw = 20f, yHeight = BASE_Y_HEIGHT, durationMillis = 0),
            CameraStep("vertigo-start", radius = 2.0f, fov = 60f, durationMillis = 0),
            CameraStep("vertigo-in", radius = 5.0f, fov = 25f, durationMillis = 10_000, holdMillis = 1_000),
            CameraStep("vertigo-out", radius = 2.0f, fov = 60f, durationMillis = 8_000, holdMillis = 1_000),
        )
        CameraShot.TRACKING -> listOf(
            // Lateral straight-line pass — described as the yaw-free sweep beat.
            // The demo drives an absolute eye position; the spherical fields are
            // left null because TRACKING bypasses the (yaw, radius, yHeight) path.
            CameraStep("sweep -4→+4", durationMillis = 8_000, holdMillis = 1_000),
        )
        CameraShot.FREE -> emptyList()
    }
}
