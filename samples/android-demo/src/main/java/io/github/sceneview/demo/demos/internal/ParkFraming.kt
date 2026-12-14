package io.github.sceneview.demo.demos.internal

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.math.Position
import io.github.sceneview.verticalFovDegreesForFocalLength
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Layout and camera framing of the Multi-Model "park" formation
 * ([io.github.sceneview.demo.demos.ModelViewerDemo]'s Multi-Model section).
 *
 * This lives beside [DemoMath] rather than inside the composable file for one reason: the framing
 * is DERIVED from the layout ([PARK_BOUNDS] / [PARK_HEIGHT] are computed from [PARK_SLOTS]), and that
 * derivation is only a real guarantee if a JVM unit test can assert it. While these declarations
 * were `private` to the composable file, the tests had to restate `2.2` / `1.8` as literals — so
 * editing the layout left every test green while the assertions described a formation that no
 * longer existed (#2913).
 */

/**
 * One model's fixed place in the formation, in metres.
 *
 * [x] / [z] are offsets from the formation centre — which is the world origin, since the section
 * renders with `autoCenterContent = false` — and [scale] is the `scaleToUnits` cube the model is
 * normalised into.
 *
 * [uid] is the `SampleAssets` entry that occupies the slot. It rides on the slot rather than in a
 * parallel list so the layout, the loader and the chip label are all indexed by one thing.
 * The camera derivation reads only [x], [z] and [scale].
 *
 * [yaw] turns the subject on its vertical axis, in degrees. [fallbackYaw] is an additional yaw
 * for a bundled replacement authored facing a different way. Neither changes the slot's cube.
 */
internal data class ParkSlot(
    val uid: String,
    val x: Float,
    val z: Float,
    val scale: Float,
    val yaw: Float = 0f,
    val fallbackYaw: Float = 0f,
)

/**
 * The three remaining `park` slots, back row first. Order matches the visibility chips.
 *
 * The bench slot was retired with the seating models. The oak sits 0.30 m behind the centre;
 * the street lamp and fern retain their positions and sizes. Each uses its registered bundled
 * fallback when streaming is unavailable.
 * Sizes are each model's largest axis, in metres at the display's maquette scale.
 *
 * Registry reordering does not move these places. Every retained uid must still resolve to a
 * park entry, which supplies the model and its visibility chip label.
 */
internal val PARK_SLOTS = listOf(
    ParkSlot(uid = "d841c3bcc5324daebee50f45619e05fc", x = 0.0f, z = -0.30f, scale = 2.00f),
    ParkSlot(uid = "6881aa1e84b047d79860fa9297e05e22", x = 0.55f, z = 0.25f, scale = 1.10f),
    ParkSlot(uid = "42cb7fad10ba44ecbc9ae9cf5fdd63b6", x = -0.62f, z = 0.42f, scale = 0.45f),
)

/**
 * Radius of the lawn the formation stands on, in metres, centred on the world origin.
 *
 * Wide enough that every slot's footprint is on grass and the formation can spin without a model
 * stepping off the edge. It is a round plinth on purpose: a disc turns into itself under "Spin
 * scene", so the ground never shows a corner sweeping round. At 1.6 m it outweighed the park it
 * carried; 1.35 m stays below that size while canopies may overhang. At scale 2.0, the streamed
 * oak's feet reach 0.63 m from its pivot below 8 % of its height, but secondary trunks reach
 * 0.99 m at 20 %. With its slot 0.30 m out, the trunks sweep 1.29 m, leaving 0.06 m of grass.
 * Beyond that, the canopy reaches 1.12 m and may overhang. iOS shares this radius but must be
 * updated separately.
 */
internal const val PARK_LAWN_RADIUS = 1.35f

/**
 * Conservative height envelope of the formation. Every model is bottom-aligned on the shared
 * ground plane and normalised into a cube of side [ParkSlot.scale]. A subject wider than tall
 * occupies less height than its cube, so this envelope also bounds each registered fallback.
 */
internal val PARK_HEIGHT: Float = PARK_SLOTS.maxOf { it.scale }

/**
 * An axis-aligned box in world metres.
 *
 * @see PARK_BOUNDS
 */
internal data class ParkBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float,
) {
    val center: Position get() = Position((minX + maxX) / 2f, (minY + maxY) / 2f, (minZ + maxZ) / 2f)
    val extentX: Float get() = maxX - minX
    val extentY: Float get() = maxY - minY
    val extentZ: Float get() = maxZ - minZ
}

/**
 * The box the formation and lawn occupy at rest, known before any model loads (#3923).
 *
 * Each slot's model is normalised into a cube of side `scale` (`scaleToUnits`), centred on the
 * slot's x / z and standing on the ground plane at `y = -PARK_HEIGHT / 2` (`centerOrigin`). The
 * union of those cubes bounds the three park entries or their registered bundled fallbacks.
 * The camera is placed from it on the first frame and never has to move when the models land.
 * A model narrower than its cube leaves margin, never overflow.
 *
 * The lawn expands the horizontal bounds to ±[PARK_LAWN_RADIUS], keeping the whole disc
 * inside the opening camera frame as its radius changes.
 *
 * "Spin scene" turns the formation around the world origin. The oak sits 0.30 m off it, so
 * during a spin the corners of its cube can brush the frame edges. That is accepted for a spin the
 * user starts; framing the whole sweep would push the camera back for the resting view too.
 */
internal val PARK_BOUNDS: ParkBounds = ParkBounds(
    minX = minOf(-PARK_LAWN_RADIUS, PARK_SLOTS.minOf { it.x - it.scale / 2f }),
    maxX = maxOf(PARK_LAWN_RADIUS, PARK_SLOTS.maxOf { it.x + it.scale / 2f }),
    minY = -PARK_HEIGHT / 2f,
    maxY = PARK_SLOTS.maxOf { -PARK_HEIGHT / 2f + it.scale },
    minZ = minOf(-PARK_LAWN_RADIUS, PARK_SLOTS.minOf { it.z - it.scale / 2f }),
    maxZ = maxOf(PARK_LAWN_RADIUS, PARK_SLOTS.maxOf { it.z + it.scale / 2f }),
)

/** SceneView's default lens. `CameraNode._focalLength` = 28 mm ⇒ ≈46.4° vertical FOV. */
internal const val PARK_FOCAL_LENGTH_MM = 28.0

/** The Park's opening camera: eye and orbit target in world metres, and their distance. */
internal data class ParkCamera(val eye: Position, val target: Position, val distance: Float)

/**
 * Where the Park's camera opens (#3923): the whole of [PARK_BOUNDS] inside the band the chrome
 * leaves visible, through the same [DemoMath.viewerFraming] fit as the single-model viewer.
 *
 * - **Fit, not cover.** Until #3923 the distance *covered* the frame with the tallest model
 *   (#2913), about 2.1 m on a phone. With a Sketchfab key that put the lens inside the trees'
 *   canopies. Without one, the two lanterns filled the frame and the shiba and the soldier were out
 *   of view. Fitting the box keeps every slot in view in portrait and landscape; the fitted
 *   distance is then backed off until all eight corners of the box project inside the band.
 * - **The target is the box centre**, so the camera orbits around the middle of the formation.
 *   The fit's margins absorb the small difference between the top and bottom chrome bands, so the
 *   target is not shifted to centre the band the way the single-model viewer's is.
 * - **The eye is pitched [DemoMath.VIEWER_PITCH_DEGREES] above**, like the single-model viewer, so
 *   the front row reads in front of the back model rather than against it.
 * - [distanceOverride] (the `camera_distance` extra) replaces the fitted distance, in the same
 *   direction. A null, non-finite or non-positive override is ignored.
 *
 * Sizes are in any one unit (the caller passes dp); only their ratios matter.
 */
internal fun parkCamera(
    viewportWidth: Float,
    viewportHeight: Float,
    topInset: Float,
    bottomInset: Float,
    distanceOverride: Float? = null,
): ParkCamera {
    val framing = DemoMath.viewerFraming(
        extentX = PARK_BOUNDS.extentX,
        extentY = PARK_BOUNDS.extentY,
        extentZ = PARK_BOUNDS.extentZ,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
        topInset = topInset,
        bottomInset = bottomInset,
        verticalFovDegrees = verticalFovDegreesForFocalLength(PARK_FOCAL_LENGTH_MM),
    )
    val halfTan = tan(Math.toRadians(verticalFovDegreesForFocalLength(PARK_FOCAL_LENGTH_MM)) / 2.0).toFloat()
    val aspect = if (viewportWidth > 0f && viewportHeight > 0f) viewportWidth / viewportHeight else 1f
    // The fit's depth allowance is tuned for a single model's silhouette; the front corners of the
    // hero's cube stand closer than that. Back off until every corner is in the band, so the
    // guarantee holds for any asset that fits its slot.
    val fitted = generateSequence(framing.distance) { it * CORNER_FIT_STEP }
        .take(CORNER_FIT_MAX_STEPS)
        .firstOrNull { cornersInBand(it, halfTan, aspect, viewportHeight, topInset, bottomInset) }
        ?: framing.distance
    val distance = distanceOverride?.takeIf { it.isFinite() && it > 0f } ?: fitted
    return ParkCamera(eye = parkEye(distance), target = PARK_BOUNDS.center, distance = distance)
}

/** Each corner-fit step backs the camera off by 1 %. */
private const val CORNER_FIT_STEP = 1.01f

/** Enough 1 % steps to double the distance — far more than any viewport needs. */
private const val CORNER_FIT_MAX_STEPS = 70

/** The eye [distance] from [PARK_BOUNDS]' centre, pitched [DemoMath.VIEWER_PITCH_DEGREES] above it. */
private fun parkEye(distance: Float): Position {
    val pitch = Math.toRadians(DemoMath.VIEWER_PITCH_DEGREES.toDouble())
    val target = PARK_BOUNDS.center
    return Position(
        target.x,
        target.y + distance * sin(pitch).toFloat(),
        target.z + distance * cos(pitch).toFloat(),
    )
}

/**
 * Whether all eight corners of [PARK_BOUNDS], seen from [parkEye] at [distance], project inside
 * the frame horizontally and inside the band between the top and bottom insets vertically.
 */
private fun cornersInBand(
    distance: Float,
    halfTan: Float,
    aspect: Float,
    viewportHeight: Float,
    topInset: Float,
    bottomInset: Float,
): Boolean {
    val eye = parkEye(distance)
    val target = PARK_BOUNDS.center
    val forward = normalize(target - eye)
    val right = normalize(cross(forward, Float3(0f, 1f, 0f)))
    val up = cross(right, forward)
    val height = if (viewportHeight > 0f) viewportHeight else 1f
    val bandTop = 1f - 2f * topInset.coerceAtLeast(0f) / height
    val bandBottom = -1f + 2f * bottomInset.coerceAtLeast(0f) / height
    for (x in floatArrayOf(PARK_BOUNDS.minX, PARK_BOUNDS.maxX)) {
        for (y in floatArrayOf(PARK_BOUNDS.minY, PARK_BOUNDS.maxY)) {
            for (z in floatArrayOf(PARK_BOUNDS.minZ, PARK_BOUNDS.maxZ)) {
                val v = Float3(x, y, z) - eye
                val depth = dot(v, forward)
                if (depth <= DemoMath.DEFAULT_NEAR_PLANE) return false
                val ndcX = dot(v, right) / (depth * halfTan * aspect)
                val ndcY = dot(v, up) / (depth * halfTan)
                if (abs(ndcX) > 1f || ndcY > bandTop || ndcY < bandBottom) return false
            }
        }
    }
    return true
}
