package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import androidx.compose.ui.graphics.Color
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * The stage of the Lighting demo — geometry, rig math and the environment catalogue, as pure
 * functions so they can be read, unit-tested and reused without a Filament engine.
 *
 * Everything is expressed once, so a rig change only changes the light.
 */
object LightingStage {

    // ── Geometry ─────────────────────────────────────────────────────────────────────────────

    /** The casting registry supplies the subject for every light rig. */
    val HERO_MODEL: String = DemoSubjects.lighting.assetPath
    // GLB Glass Face / Watch Face lie on +Z; share Variants' dial-facing presentation.
    val HERO_YAW_DEGREES: Float = DemoSubjects.lighting.presentationYawDegrees
    const val HERO_UNITS: Float = 1f

    /** Fixed rig floor. The loaded hero's bounds determine its centre, 1 mm above this face. */
    const val FLOOR_TOP: Float = -0.501f

    /** Floor slab thickness. Thin, but a solid so it casts and receives like anything else. */
    const val FLOOR_THICKNESS: Float = 0.04f

    /**
     * Side length of the solid floor mounted when volumetric fog is enabled: 240 m so a pinch-out
     * still has ground for the fog to envelop.
     *
     * This floor does not receive shadows: see [SHADOW_FLOOR_SIZE].
     */
    const val FLOOR_SIZE: Float = 240f

    /**
     * Side length of the part of the floor that receives shadows, laid on top of the big one.
     *
     * Filament fits a directional light's shadow map to the shadow receivers in view; a 240 m
     * receiver would spread the map over the whole floor and blur the hero's contact shadow away.
     * 8 m holds that shadow down to a sun about 7° above the horizon.
     *
     * A side-less plane lying exactly on [FLOOR_TOP], in the floor's own material, that wins the
     * depth test through a polygon offset ([SHADOW_FLOOR_DEPTH_OFFSET]): raised even 2 mm, it drew
     * a visible edge from the far end of a pinch.
     */
    const val SHADOW_FLOOR_SIZE: Float = 8f

    /**
     * Polygon offset pulling the shadow inset toward the eye, in `glPolygonOffset` units (Filament
     * flips the sign for its reversed depth). Only the inset carries it, so it wins over the big
     * floor it lies on at every distance and angle the orbit allows, without being raised.
     */
    const val SHADOW_FLOOR_DEPTH_OFFSET: Float = -2f

    /** Centre of the big floor slab, so its top face lands exactly on [FLOOR_TOP]. */
    val floorCenter: Position get() = Position(0f, FLOOR_TOP - FLOOR_THICKNESS / 2f, 0f)

    /** The shadow inset's plane: [FLOOR_TOP], coplanar with the big floor's top face. */
    val shadowFloorCenter: Position get() = Position(0f, FLOOR_TOP, 0f)

    /**
     * Floor material — a dark, faintly polished studio sweep (`DESIGN.md`'s dark `outline`,
     * shared with `RerunModelUi`), paired with a warm light sweep for light-mode fog.
     */
    val FLOOR_COLOR: Color = Color(0xFF2A3346)
    val FLOOR_COLOR_LIGHT: Color = Color(0xFFF6F5F2)
    const val FLOOR_ROUGHNESS: Float = 0.45f
    const val FLOOR_ROUGHNESS_LIGHT: Float = 0.34f
    const val FLOOR_REFLECTANCE: Float = 0.55f

    fun floorColor(isDark: Boolean): Color = if (isDark) FLOOR_COLOR else FLOOR_COLOR_LIGHT

    fun floorRoughness(isDark: Boolean): Float = if (isDark) FLOOR_ROUGHNESS else FLOOR_ROUGHNESS_LIGHT

    fun stageBackdropColor(isDark: Boolean): Color =
        if (isDark) Color(0xFF141923) else Color(0xFFDAD8D2)

    /**
     * Room the framing keeps beside and in front of the hero: two balls of [PROBE_RADIUS] standing
     * [PROBE_OFFSET_X] to either side and [PROBE_OFFSET_Z] forward. The balls are no longer drawn;
     * the numbers still set how far the camera stands.
     */
    const val PROBE_RADIUS: Float = 0.065f
    private const val PROBE_OFFSET_X: Float = 0.34f
    const val PROBE_OFFSET_Z: Float = 0.14f

    // ── Framing ──────────────────────────────────────────────────────────────────────────────

    /** Width framed when the hero is narrower — see [PROBE_RADIUS]. Never the floor's. */
    const val SUBJECT_EXTENT_X: Float = (PROBE_OFFSET_X + PROBE_RADIUS) * 2f

    /**
     * Shared default camera elevation above the stage centre (used by `ProductConfiguratorDemo`).
     * Higher than the library's stock 8.3° so the floor and contact shadow read cleanly.
     */
    const val ORBIT_ELEVATION_DEGREES: Float = 20f

    /**
     * Camera height above the stage centre for a given orbit radius.
     *
     * `rememberHeroOrbitCameraManipulator` takes a **horizontal** radius and a height, so a fixed
     * height would mean a different angle on every viewport; deriving it from the radius keeps
     * [elevationDegrees] true on every device.
     */
    fun orbitHeight(
        radius: Float,
        elevationDegrees: Float = ORBIT_ELEVATION_DEGREES,
    ): Float = radius * tan(elevationDegrees.toRadians())

    /**
     * Clearance kept between the eye and [FLOOR_TOP] when a user drag pitches the camera all the
     * way down (#3794). Zero clearance would let the eye reach exactly floor height — level with
     * a floor that runs past the frame on every side — which still reads as a wall filling the
     * screen rather than as "the drag stopped on purpose"; a visible sliver of floor under the
     * hero is what tells the two apart.
     */
    const val ORBIT_FLOOR_CLEARANCE: Float = 0.05f

    /**
     * Polar-angle ceiling to pass as `maxPolarDegrees` to
     * [io.github.sceneview.demo.rememberHeroOrbitCameraManipulator]'s user-drag clamp (#3794). Its
     * own default (`179°`) only keeps the eye off the orbit pole, while [FLOOR_TOP] sits close below
     * the orbit target: an upward drag would take the camera under the floor.
     *
     * Derived from the **sphere** distance a drag preserves — eye to target — not the horizontal
     * [radius] the idle orbit is authored with: the two differ by `cos(`[elevationDegrees]`)`.
     */
    fun maxOrbitPolarDegrees(
        radius: Float,
        targetY: Float = 0f,
        elevationDegrees: Float = ORBIT_ELEVATION_DEGREES,
    ): Float {
        val sphereDistance = radius / cos(elevationDegrees.toRadians())
        // A non-positive or non-finite radius has no orbit sphere to clamp against; fall back to
        // the clamp's own default rather than dividing by it.
        if (!sphereDistance.isFinite() || sphereDistance <= 0f) {
            return io.github.sceneview.demo.DEFAULT_MAX_ORBIT_POLAR_DEGREES
        }
        val minEyeY = FLOOR_TOP + ORBIT_FLOOR_CLEARANCE - targetY
        val cosPolar = (minEyeY / sphereDistance).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cosPolar).toDouble()).toFloat()
    }

    /** One idle orbit lap. Slow — the subject of these screens is the light, not the turntable. */
    const val ORBIT_DURATION_MILLIS: Int = 26_000

    /** Yaw the idle orbit freezes at in QA mode, so captures are comparable run to run. */
    // With the subject at -30 degrees, +Z gives the QA shot a 30-degree view of the dial.
    const val STATIC_YAW: Float = 0f

    // ── Three-point rig ──────────────────────────────────────────────────────────────────────

    /** Distance from the stage centre to every analytic light in the rig. */
    const val RIG_RADIUS: Float = 1.35f

    /** Key light elevation — 34° illuminates the recessed watch dial without bezel self-shadowing. */
    const val KEY_ELEVATION_DEGREES: Float = 34f

    /** Fill sits front-right opposite the key: opens the crown, pushers and gold bezel. */
    const val FILL_ELEVATION_DEGREES: Float = 22f

    /** Fill sits 85° right of the front-left key so both sides of the watch face read clearly. */
    const val FILL_AZIMUTH_OFFSET_DEGREES: Float = 85f

    /** Rim comes from behind-right to trace the black strap and brushed steel clasp. */
    const val RIM_ELEVATION_DEGREES: Float = 44f
    const val RIM_AZIMUTH_OFFSET_DEGREES: Float = 155f

    /**
     * Position of a light on the rig sphere.
     *
     * Azimuth is measured from the camera's home direction (+Z) turning towards +X, so azimuth 0
     * puts the light between the viewer and the subject and 90° puts it stage right — the way a
     * lighting diagram is read, rather than the way a maths library defaults.
     */
    fun rigPosition(
        azimuthDegrees: Float,
        elevationDegrees: Float,
        radius: Float = RIG_RADIUS,
    ): Position {
        val azimuth = azimuthDegrees.toRadians()
        val elevation = elevationDegrees.toRadians()
        val horizontal = radius * cos(elevation)
        return Position(
            x = horizontal * sin(azimuth),
            y = radius * sin(elevation),
            z = horizontal * cos(azimuth),
        )
    }

    /**
     * Direction a light at [from] must point to aim at the stage centre.
     *
     * Not normalised on purpose: Filament normalises the light direction itself, and keeping the
     * raw vector means a caller can read it as "towards the origin" without an epsilon guard for
     * the degenerate `from == origin` case, which the rig never produces.
     */
    fun aimAtStage(from: Position): Direction = Direction(-from.x, -from.y, -from.z)

    /**
     * Row-major 3×3 rotation about the world Y axis, in the layout
     * `IndirectLight.setRotation` expects.
     *
     * This is the whole of "rotate the environment": Filament turns the *lighting* — the
     * irradiance and the reflection probe — and leaves the skybox where it is, which is why the
     * demo disables the slider while the sky is drawn rather than letting the two drift apart on
     * screen.
     */
    fun iblRotation(degrees: Float): FloatArray {
        val radians = degrees.toRadians()
        val c = cos(radians)
        val s = sin(radians)
        return floatArrayOf(
            c, 0f, -s,
            0f, 1f, 0f,
            s, 0f, c,
        )
    }

    // ── Environments ─────────────────────────────────────────────────────────────────────────

    /**
     * One bundled HDR, with the two colours its swatch is drawn from.
     *
     * The swatch is a hand-picked sky/ground pair rather than a decoded thumbnail: decoding
     * seven 1.7 MB HDRs to paint seven 36 dp circles would cost more than the environment the
     * user actually picks, and the pair is what a photographer recognises an environment by
     * anyway — warm top over dark floor is the sunset, cold top over pale floor is the overcast.
     */
    data class EnvironmentOption(
        val id: String,
        @androidx.annotation.StringRes val label: Int,
        val file: String,
        val swatchTop: Color,
        val swatchBottom: Color,
    )

    /** Every HDR in `assets/environments/`, ordered bright to dark. */
    val environments: List<EnvironmentOption> = listOf(
        EnvironmentOption(
            id = "studio",
            label = R.string.demo_environment_studio,
            file = DemoSubjects.lighting.environmentPath(),
            swatchTop = Color(0xFFF2EFE8),
            swatchBottom = Color(0xFF6E6A63),
        ),
        EnvironmentOption(
            id = "studio-warm",
            label = R.string.ui_warm_studio,
            file = requireNotNull(DemoSubjects.lighting.environment?.alternate),
            swatchTop = Color(0xFFFFE7C2),
            swatchBottom = Color(0xFF4A3B2C),
        ),
        EnvironmentOption(
            id = "cloudy",
            label = R.string.ui_overcast,
            file = "environments/outdoor_cloudy_2k.hdr",
            swatchTop = Color(0xFFD6DEE8),
            swatchBottom = Color(0xFF7C8794),
        ),
        EnvironmentOption(
            id = "garden",
            label = R.string.ui_garden,
            file = "environments/chinese_garden_2k.hdr",
            swatchTop = Color(0xFFBFD4C4),
            swatchBottom = Color(0xFF4A5A46),
        ),
        EnvironmentOption(
            id = "sunset",
            label = R.string.demo_environment_sunset,
            // A real sunset (#4052). `sunset_2k.hdr` is an overcast seascape despite its name.
            file = "environments/sky_on_fire_2k.hdr",
            swatchTop = Color(0xFFFFB874),
            swatchBottom = Color(0xFF3A2A34),
        ),
        EnvironmentOption(
            id = "rooftop-night",
            label = R.string.ui_rooftop,
            file = "environments/rooftop_night_2k.hdr",
            swatchTop = Color(0xFF3C4A6B),
            swatchBottom = Color(0xFF14171F),
        ),
        EnvironmentOption(
            id = "night-sky",
            label = R.string.ui_night_sky_2,
            file = "environments/night_sky_2k.hdr",
            swatchTop = Color(0xFF1B2340),
            swatchBottom = Color(0xFF0B0F16),
        ),
    )

    /** The casting registry supplies the opening light; all swatches remain selectable. */
    val defaultEnvironment: EnvironmentOption
        get() = environments.first { it.file == DemoSubjects.lighting.environmentPath() }

    /** The environment the local reflection probe overrides with — deliberately unmissable. */
    const val PROBE_ENVIRONMENT_FILE: String = "environments/sunset_2k.hdr"

    /**
     * HDR whose sky matches the hour, so the Sun rig's skybox agrees with its sun.
     *
     * `DynamicSkyNode` drives a directional sun from the clock but paints no sky of its own; left
     * on the default neutral environment the scene reads as "noon" at every hour. Three buckets
     * is coarse and deliberately so — it covers the three states a viewer distinguishes at a
     * glance (night, golden hour, day) without pretending to a continuum the assets cannot serve.
     */
    fun skyEnvironmentFor(hour: Float): EnvironmentOption = when {
        hour < NIGHT_END_HOUR || hour >= NIGHT_START_HOUR ->
            environments.first { it.id == "night-sky" }
        hour < GOLDEN_MORNING_END_HOUR || hour >= GOLDEN_EVENING_START_HOUR ->
            environments.first { it.id == "sunset" }
        else -> environments.first { it.id == "cloudy" }
    }

    /** Short name of the period an hour falls in — the Sun rig's live readout. */
    fun periodLabel(hour: Float, strings: DemoStrings): String = when {
        hour < NIGHT_END_HOUR -> strings.get(R.string.demo_environment_night)
        hour < GOLDEN_MORNING_END_HOUR -> strings.get(R.string.ui_sunrise)
        hour < 11f -> strings.get(R.string.ui_morning)
        hour < 14f -> strings.get(R.string.ui_midday)
        hour < GOLDEN_EVENING_START_HOUR -> strings.get(R.string.ui_afternoon)
        hour < NIGHT_START_HOUR -> strings.get(R.string.ui_golden_hour)
        else -> strings.get(R.string.demo_environment_night)
    }

    /**
     * Where the day's three states begin and end. The readout, the sky and the fade all read these
     * numbers, so they cannot disagree.
     *
     * The evening boundary is 16 h, not 18 h, because `DynamicSkyNode`'s own colour ramp is visibly
     * golden from there, well before the sun reaches the horizon.
     */
    const val NIGHT_END_HOUR: Float = 5.5f
    const val GOLDEN_MORNING_END_HOUR: Float = 8f
    const val GOLDEN_EVENING_START_HOUR: Float = 16f
    const val NIGHT_START_HOUR: Float = 19.5f

    /** Every HDR the Sun rig's sky can show — kept resident while on Sun for smooth scrubbing. */
    val skyEnvironmentFiles: List<String>
        get() = listOf(4f, 7f, 12f).map { skyEnvironmentFor(it).file }

    /** The stage camera's far plane, in metres: matches the floor slab's half-length. */
    const val STAGE_FAR: Float = FLOOR_SIZE / 2f

    // ── Key light colour presets ─────────────────────────────────────────────────────────────

    /** A key-light colour, as both the UI swatch and the linear RGB Filament is given. */
    data class LightColor(
        @androidx.annotation.StringRes val label: Int,
        val swatch: Color,
        val r: Float,
        val g: Float,
        val b: Float,
    )

    /**
     * Four key colours spanning the range a set actually uses — tungsten to daylight to a gelled
     * accent — rather than a rainbow. Values are the linear multipliers, not sRGB: Filament takes
     * a linear colour, and the swatch beside it is the sRGB the user sees.
     */
    val keyColors: List<LightColor> = listOf(
        LightColor(R.string.ui_neutral, Color(0xFFFFF6E8), 1f, 0.97f, 0.92f),
        LightColor(R.string.ui_tungsten, Color(0xFFFFC169), 1f, 0.78f, 0.45f),
        LightColor(R.string.ui_daylight, Color(0xFFCFE0FF), 0.72f, 0.83f, 1f),
        LightColor(R.string.ui_magenta, Color(0xFFFF8FD0), 1f, 0.48f, 0.78f),
    )

    // ── Fog presets ──────────────────────────────────────────────────────────────────────────

    /** A fog colour preset for the Frame section. */
    data class FogColor(@androidx.annotation.StringRes val label: Int, val color: Color)

    val fogColors: List<FogColor> = listOf(
        FogColor(R.string.ui_mist, Color(0xFFCCDDFF)),
        FogColor(R.string.ui_warm_haze, Color(0xFFFFDDAA)),
        FogColor(R.string.ui_smoke, Color(0xFF8A8F98)),
    )

    // ── Intensities ──────────────────────────────────────────────────────────────────────────

    /** Key light default, candela. Reads as a firm key on the hero at [RIG_RADIUS]. */
    const val KEY_INTENSITY_DEFAULT: Float = 90_000f
    const val KEY_INTENSITY_MIN: Float = 10_000f
    const val KEY_INTENSITY_MAX: Float = 220_000f

    /** Fill and rim are expressed as a fraction of the key, so one slider keeps the rig in ratio. */
    const val FILL_RATIO: Float = 0.45f
    const val RIM_RATIO: Float = 0.85f

    /** Sun intensity, lux. Above Filament's 110 klx default so it reads against a bright sky. */
    const val SUN_INTENSITY: Float = 160_000f

    /** IBL intensity range for the Image rig, in lux. The library's balanced default is 10 klx. */
    const val IBL_INTENSITY_DEFAULT: Float = 10_000f
    const val IBL_INTENSITY_MIN: Float = 500f
    const val IBL_INTENSITY_MAX: Float = 60_000f

    // ── Camera exposure ──────────────────────────────────────────────────────────────────────

    /**
     * The exposure slider is a **multiplier on the library's own camera**, not an absolute value:
     * it keeps the aperture and shutter `DefaultCameraNode` ships (f/12, 1/200 s, ISO 200) and moves
     * **sensitivity** only. 1.0 is the SDK default, 0.25 two stops down, 3.0 a little over one and a
     * half stops up. `CameraComponent.setExposure(Float)` would pin f/1.0 and 1.2 s instead, about
     * seventeen thousand times more light.
     */
    const val CAMERA_APERTURE: Float = 12f
    const val CAMERA_SHUTTER_SPEED: Float = 1f / 200f
    const val CAMERA_BASE_ISO: Float = 200f

    const val EXPOSURE_DEFAULT: Float = 1f
    const val EXPOSURE_MIN: Float = 0.25f
    const val EXPOSURE_MAX: Float = 3f

    /** ISO for an exposure multiplier, clamped into the range Filament accepts (10…204 800). */
    fun sensitivityFor(exposure: Float): Float =
        (CAMERA_BASE_ISO * exposure).coerceIn(10f, 204_800f)

    /** Local reflection probe radius range, metres. */
    const val PROBE_ZONE_DEFAULT: Float = 2.5f
    const val PROBE_ZONE_MIN: Float = 0.5f
    const val PROBE_ZONE_MAX: Float = 6f

    private fun Float.toRadians(): Float = (this * PI_F / 180f)
}

private const val PI_F = 3.1415927f
