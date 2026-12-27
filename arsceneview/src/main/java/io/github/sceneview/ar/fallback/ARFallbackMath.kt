package io.github.sceneview.ar.fallback

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import dev.romainguy.kotlin.math.slerp
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.tan

// Everything ARFallbackSceneView computes, with no Android or Filament object in sight: orientation
// from the sensors, the lens field of view, the camera image mapping and where a touch lands on
// the floor. Pinned by the `Room*Test` JVM tests.
//
// Scene frame: +Y up, the floor is y = 0, the phone stays at (0, phoneHeight, 0). The camera looks
// down its own -Z with +Y up and +X right, like every Filament camera.

/** Height of the phone above the floor when nothing better is known, in meters. */
internal const val DEFAULT_PHONE_HEIGHT = 1.4f

/** Where the model first stands, as a ground distance from the person, in meters. */
internal const val FALLBACK_MIN_START_DISTANCE = 1f
internal const val FALLBACK_MAX_START_DISTANCE = 3.5f

/** The farthest floor point a touch can reach. Beyond it the ray grazes the floor. */
internal const val FALLBACK_MAX_DISTANCE = 8f

internal const val FALLBACK_MIN_SCALE = 0.1f
internal const val FALLBACK_MAX_SCALE = 10f

private val UP = Float3(0f, 1f, 0f)

// Android's rotation vectors use a world frame with X east, Y north, Z up. A quarter turn about
// X makes it the scene's: X east, Y up, Z south.
private val SENSOR_WORLD_TO_SCENE = Quaternion.fromAxisAngle(Float3(1f, 0f, 0f), -90f)

/**
 * The scene orientation of the *device* axes (X right, Y up, Z out of the screen, in the phone's
 * natural orientation) from an Android rotation vector `(x, y, z, w)`.
 */
internal fun deviceToScene(x: Float, y: Float, z: Float, w: Float): Quaternion =
    normalize(SENSOR_WORLD_TO_SCENE * Quaternion(x, y, z, w))

/**
 * The screen axes in device axes. `Display.getRotation()` of 90° is the phone turned a quarter
 * turn counter-clockwise: the screen's right is then the device's -Y and its up the device's +X.
 */
internal fun screenToDevice(displayRotationDegrees: Int): Quaternion =
    Quaternion.fromAxisAngle(Float3(0f, 0f, 1f), -displayRotationDegrees.toFloat())

/** The shortest rotation that takes unit vector [from] onto unit vector [to]. */
internal fun rotationBetween(from: Float3, to: Float3): Quaternion {
    val w = 1f + dot(from, to)
    if (w < 1e-6f) {
        // Opposite vectors: half a turn about any axis perpendicular to them.
        val axis = cross(from, if (kotlin.math.abs(from.x) < 0.9f) Float3(1f, 0f, 0f) else UP)
        return Quaternion.fromAxisAngle(normalize(axis), 180f)
    }
    val axis = cross(from, to)
    return normalize(Quaternion(axis.x, axis.y, axis.z, w))
}

/**
 * The compass bearing of a camera, in degrees about +Y: 0 when it faces the scene's -Z, positive
 * toward -X (a counter-clockwise turn seen from above). `null` when it cannot be told.
 *
 * The camera's forward axis gives the bearing. Only where it has none, within some 25° of
 * straight down or up, does the top of the screen take over, blended in so that the bearing
 * never jumps as the phone tilts down. Anywhere else the screen's up axis must not count: it
 * leans with the hand, and a phone aimed 45° down and rolled 5° read a bearing 2.9° off.
 */
internal fun headingDegrees(camera: Quaternion): Float? {
    val forward = camera * Float3(0f, 0f, -1f)
    val screenUp = camera * Float3(0f, 1f, 0f)
    // 0 up to 64° from the horizon, 1 from 78°.
    val t = ((kotlin.math.abs(forward.y) - 0.90f) / 0.08f).coerceIn(0f, 1f)
    val steep = t * t * (3f - 2f * t)
    val flat = hypot(forward.x, forward.z)
    val fx = if (flat > 1e-4f) forward.x / flat else 0f
    val fz = if (flat > 1e-4f) forward.z / flat else 0f
    val x = fx * (1f - steep) - forward.y * screenUp.x * steep
    val z = fz * (1f - steep) - forward.y * screenUp.z * steep
    if (hypot(x, z) < 1e-4f) return null
    return Math.toDegrees(atan2(-x, -z).toDouble()).toFloat()
}

/** A turn about the vertical. */
internal fun yaw(degrees: Float): Quaternion = Quaternion.fromAxisAngle(UP, degrees)

/** [camera] turned about the vertical so that it faces the scene's -Z, tilt and roll untouched. */
internal fun facingForward(camera: Quaternion): Quaternion =
    headingDegrees(camera)?.let { normalize(yaw(-it) * camera) } ?: camera

/**
 * The camera a gravity reading alone can give: tilt and roll are right, and it always faces the
 * scene's -Z since nothing says which way the phone is turned.
 *
 * @param up the direction opposite to gravity in *screen* axes (an accelerometer at rest reads
 *   it), any length. `null` is returned for a reading too small to have a direction.
 */
internal fun tiltCamera(up: Float3): Quaternion? {
    if (length(up) < 1e-3f) return null
    return facingForward(rotationBetween(normalize(up), UP))
}

/** How much of a new sample a first-order low-pass of time constant [tauSeconds] lets in. */
internal fun lowPass(dtSeconds: Float, tauSeconds: Float): Float = when {
    tauSeconds <= 0f || !dtSeconds.isFinite() || dtSeconds >= 1f -> 1f
    dtSeconds <= 0f -> 0f
    else -> 1f - exp(-dtSeconds / tauSeconds)
}

/**
 * The last second of orientations at 100 Hz, to read the one the camera image on screen was
 * taken with: the picture reaches the screen tens of milliseconds after the sensor sample does.
 */
internal class ARFallbackOrientationHistory(private val capacity: Int = 128) {
    private val times = LongArray(capacity)
    private val values = arrayOfNulls<Quaternion>(capacity)
    private var count = 0
    private var next = 0

    val latestNanos: Long? get() = if (count == 0) null else times[(next + capacity - 1) % capacity]

    fun clear() {
        count = 0
        next = 0
    }

    fun add(timestampNanos: Long, value: Quaternion) {
        // A clock that steps back (sensor restarted) makes the old samples meaningless.
        latestNanos?.let { if (timestampNanos <= it) clear() }
        times[next] = timestampNanos
        values[next] = value
        next = (next + 1) % capacity
        if (count < capacity) count++
    }

    /** The orientation at [timestampNanos], interpolated, or the nearest end of the history. */
    fun at(timestampNanos: Long): Quaternion? {
        if (count == 0) return null
        var newer = (next + capacity - 1) % capacity
        if (timestampNanos >= times[newer]) return values[newer]
        repeat(count - 1) {
            val older = (newer + capacity - 1) % capacity
            if (timestampNanos >= times[older]) {
                val span = (times[newer] - times[older]).toFloat()
                val t = if (span <= 0f) 1f else (timestampNanos - times[older]) / span
                return normalize(slerp(values[older]!!, values[newer]!!, t))
            }
            newer = older
        }
        return values[newer]
    }
}

/** A unit ray through the pixel ([x], [y]) of a [width] × [height] view, in scene axes. */
internal fun pixelRay(
    x: Float,
    y: Float,
    width: Int,
    height: Int,
    verticalFovDegrees: Float,
    camera: Quaternion,
): Float3 {
    val halfHeight = tan(Math.toRadians(verticalFovDegrees / 2.0)).toFloat()
    val halfWidth = halfHeight * width / height
    val ndcX = 2f * x / width - 1f
    val ndcY = 1f - 2f * y / height
    return normalize(camera * Float3(ndcX * halfWidth, ndcY * halfHeight, -1f))
}

/**
 * Where a ray leaving the phone meets the floor, or `null` when it points at or above the
 * horizon. A point farther than [maxDistance] is brought back to it along the same bearing.
 */
internal fun floorPoint(
    direction: Float3,
    phoneHeight: Float,
    maxDistance: Float = FALLBACK_MAX_DISTANCE,
): Float3? {
    if (direction.y > -1e-3f) return null
    val t = phoneHeight / -direction.y
    val x = direction.x * t
    val z = direction.z * t
    val distance = hypot(x, z)
    val k = if (distance > maxDistance) maxDistance / distance else 1f
    return Float3(x * k, 0f, z * k)
}

/**
 * Where the model stands before any touch: on the floor straight ahead of the camera, where the
 * center of the screen meets the floor, kept between [FALLBACK_MIN_START_DISTANCE] and
 * [FALLBACK_MAX_START_DISTANCE] so it is in the picture whether the phone is held up or aimed down.
 */
internal fun startFloorPoint(camera: Quaternion, phoneHeight: Float): Float3 {
    val heading = Math.toRadians((headingDegrees(camera) ?: 0f).toDouble())
    val center = floorPoint(camera * Float3(0f, 0f, -1f), phoneHeight, Float.MAX_VALUE)
    val distance = (center?.let { hypot(it.x, it.z) } ?: FALLBACK_MAX_START_DISTANCE)
        .coerceIn(FALLBACK_MIN_START_DISTANCE, FALLBACK_MAX_START_DISTANCE)
    return Float3(-kotlin.math.sin(heading).toFloat() * distance, 0f, -kotlin.math.cos(heading).toFloat() * distance)
}

/** The turn about +Y that makes a model standing at [position] show its front (+Z) to the phone. */
internal fun facingPhoneDegrees(position: Float3): Float =
    if (hypot(position.x, position.z) < 1e-4f) 0f
    else Math.toDegrees(atan2(-position.x, -position.z).toDouble()).toFloat()

/** What the lens and the sensor say about the camera, from `CameraCharacteristics`. */
internal data class ARFallbackLens(
    /** `LENS_INFO_AVAILABLE_FOCAL_LENGTHS[0]`, in millimeters. */
    val focalLengthMm: Float,
    /** `SENSOR_INFO_PHYSICAL_SIZE`, in millimeters: the size of the whole pixel array. */
    val sensorWidthMm: Float,
    val sensorHeightMm: Float,
    /** `SENSOR_INFO_PIXEL_ARRAY_SIZE`. */
    val pixelArrayWidth: Int,
    val pixelArrayHeight: Int,
    /** `SENSOR_INFO_ACTIVE_ARRAY_SIZE`: the part of the pixel array a full image comes from. */
    val activeArrayWidth: Int,
    val activeArrayHeight: Int,
    /** `SENSOR_ORIENTATION`: the clockwise turn that sets the image upright on a phone held naturally. */
    val sensorOrientation: Int,
)

/** A usual main camera, 26 mm in 35 mm terms on a 4:3 sensor: about 67° on the long side. */
internal val TYPICAL_LENS = ARFallbackLens(26f, 34.6f, 26f, 0, 0, 0, 0, 90)

/**
 * [lens] when its figures describe a plausible phone camera, else [TYPICAL_LENS] with the
 * same orientation: some phones report a zero focal length or a sensor size in the wrong unit,
 * and a field of view built on that would draw the model several times too big or too small.
 */
internal fun plausibleLens(lens: ARFallbackLens?): ARFallbackLens {
    val orientation = lens?.sensorOrientation ?: TYPICAL_LENS.sensorOrientation
    val typical = TYPICAL_LENS.copy(sensorOrientation = orientation)
    if (lens == null) return typical
    val sizes = listOf(lens.focalLengthMm, lens.sensorWidthMm, lens.sensorHeightMm)
    if (sizes.any { !it.isFinite() || it <= 0f }) return typical
    val longSide = fovDegrees(maxOf(lens.sensorWidthMm, lens.sensorHeightMm), lens.focalLengthMm)
    // A main camera covers 60° to 85° on its long side. Under 50° the figures are those of a
    // telephoto or are wrong: the Android emulator reports 35° for a camera that shows 62°.
    return if (longSide in 50f..125f) lens else typical
}

/**
 * How the camera image fills the view.
 *
 * @property verticalFovDegrees the field of view the view's height really covers.
 * @property horizontalFovDegrees the field of view the view's width really covers.
 * @property uv six numbers `a, b, c, d, e, f`: a point of the view at (`sx`, `sy`), both from 0
 *   at the top left to 1, shows the camera buffer at
 *   (`a·sx + b·sy + c`, `d·sx + e·sy + f`), from 0 at the buffer's first row and column.
 */
internal class ARFallbackImageMapping(
    val verticalFovDegrees: Float,
    val horizontalFovDegrees: Float,
    val uv: FloatArray,
)

/**
 * Maps a [streamWidth] × [streamHeight] camera stream onto a [viewWidth] × [viewHeight] view it
 * fills without stretching, and measures the field of view that is left on screen.
 *
 * Three crops come one after the other: the active array inside the pixel array, the stream
 * inside the active array (a 16:9 stream drops rows of a 4:3 sensor), then the view inside the
 * stream. Each one narrows the field of view, so the lens' nominal figure is never the answer.
 */
internal fun fallbackImageMapping(
    lens: ARFallbackLens,
    streamWidth: Int,
    streamHeight: Int,
    displayRotationDegrees: Int,
    viewWidth: Int,
    viewHeight: Int,
): ARFallbackImageMapping {
    val activeWidthMm = lens.sensorWidthMm * fraction(lens.activeArrayWidth, lens.pixelArrayWidth)
    val activeHeightMm = lens.sensorHeightMm * fraction(lens.activeArrayHeight, lens.pixelArrayHeight)
    val streamAspect = streamWidth.toFloat() / streamHeight
    val streamWidthMm: Float
    val streamHeightMm: Float
    if (streamAspect >= activeWidthMm / activeHeightMm) {
        streamWidthMm = activeWidthMm
        streamHeightMm = activeWidthMm / streamAspect
    } else {
        streamHeightMm = activeHeightMm
        streamWidthMm = activeHeightMm * streamAspect
    }
    // The clockwise turn that sets the buffer upright on the screen as it is held now.
    val turn = ((lens.sensorOrientation - displayRotationDegrees) % 360 + 360) % 360
    val sideways = turn % 180 != 0
    val imageWidthMm = if (sideways) streamHeightMm else streamWidthMm
    val imageHeightMm = if (sideways) streamWidthMm else streamHeightMm
    val viewAspect = viewWidth.toFloat() / viewHeight
    val shownWidthMm: Float
    val shownHeightMm: Float
    if (viewAspect >= imageWidthMm / imageHeightMm) {
        shownWidthMm = imageWidthMm
        shownHeightMm = imageWidthMm / viewAspect
    } else {
        shownHeightMm = imageHeightMm
        shownWidthMm = imageHeightMm * viewAspect
    }
    val fx = shownWidthMm / imageWidthMm
    val fy = shownHeightMm / imageHeightMm
    // Upright image point (ix, iy) = (0.5 + (sx - 0.5)·fx, 0.5 + (sy - 0.5)·fy), then the turn
    // back to the buffer's own rows and columns.
    val x0 = 0.5f - fx / 2f
    val y0 = 0.5f - fy / 2f
    val uv = when (turn) {
        90 -> floatArrayOf(0f, fy, y0, -fx, 0f, 1f - x0)
        180 -> floatArrayOf(-fx, 0f, 1f - x0, 0f, -fy, 1f - y0)
        270 -> floatArrayOf(0f, -fy, 1f - y0, fx, 0f, x0)
        else -> floatArrayOf(fx, 0f, x0, 0f, fy, y0)
    }
    return ARFallbackImageMapping(
        verticalFovDegrees = fovDegrees(shownHeightMm, lens.focalLengthMm),
        horizontalFovDegrees = fovDegrees(shownWidthMm, lens.focalLengthMm),
        uv = uv,
    )
}

private fun fraction(part: Int, whole: Int): Float =
    if (part <= 0 || whole <= 0) 1f else (part.toFloat() / whole).coerceAtMost(1f)

private fun fovDegrees(sizeMm: Float, focalLengthMm: Float): Float =
    Math.toDegrees(2.0 * atan(sizeMm / (2.0 * focalLengthMm))).toFloat()

/**
 * The stream size that leaves the most camera pixels on a view of [viewLongSide] × [viewShortSide]
 * once cropped to fill it, among [sizes] (width, height) no larger than 1920 × 1080: an entry
 * phone decodes that at 30 images a second, and a bigger preview only costs it frames.
 */
internal fun chooseStreamSize(
    sizes: List<Pair<Int, Int>>,
    viewLongSide: Int,
    viewShortSide: Int,
): Pair<Int, Int>? {
    val usable = sizes.filter { (w, h) -> w > 0 && h > 0 }
    val capped = usable.filter { (w, h) -> maxOf(w, h) <= 1920 && minOf(w, h) <= 1080 }
    if (capped.isEmpty()) return usable.minByOrNull { (w, h) -> w.toLong() * h }
    val viewAspect = maxOf(viewLongSide, viewShortSide).toFloat() /
        minOf(viewLongSide, viewShortSide).coerceAtLeast(1)
    fun shownPixels(size: Pair<Int, Int>): Float {
        val long = maxOf(size.first, size.second).toFloat()
        val short = minOf(size.first, size.second).toFloat()
        return if (viewAspect >= long / short) long * (long / viewAspect) else short * (short * viewAspect)
    }
    return capped.maxWithOrNull(
        compareBy<Pair<Int, Int>> { shownPixels(it) }.thenBy { -it.first.toLong() * it.second }
    )
}
