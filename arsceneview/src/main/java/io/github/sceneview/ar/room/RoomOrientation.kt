package io.github.sceneview.ar.room

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.ExperimentalSceneViewApi
import kotlin.math.sqrt

/**
 * What a [RoomSceneView] follows of the phone's motion. **None of these is AR tracking**: the
 * phone's position is never measured, so walking, crouching or stepping aside is not followed in
 * any mode, and the model's size on screen is only as right as the assumed phone height.
 *
 * Read it from [RoomSceneState.tracking] to word the screen honestly, or to log which phones get
 * which experience.
 */
@ExperimentalSceneViewApi
enum class RoomTracking {
    /**
     * Gyroscope, accelerometer and no compass: the model keeps its place on the floor while the
     * phone turns and tilts. Its bearing drifts slowly, a few degrees over minutes on a phone
     * that is not standing still; [RoomSceneState.recenter] puts it back in front.
     */
    Rotation,

    /**
     * No gyroscope: the model stands on the floor with the right perspective as the phone
     * tilts, but nothing tells which way the phone is turned, so the model stays in front of the
     * camera when the person turns around instead of staying in the room.
     */
    Tilt,

    /** No motion sensor is answering: the view is a fixed one, level, facing forward. */
    None,
}

/** The Android sensor types [chooseRoomSensor] picks from, by their `Sensor.TYPE_*` value. */
internal const val SENSOR_GYROSCOPE = 4
internal const val SENSOR_ROTATION_VECTOR = 11
internal const val SENSOR_GAME_ROTATION_VECTOR = 15

/**
 * The gyroscope-grade rotation sensor to listen to among the types a phone lists, or `null`:
 * the accelerometer alone, [RoomTracking.Tilt].
 *
 * The game rotation vector comes first: it fuses the gyroscope and the accelerometer without the
 * compass, so it does not jump when a magnet is near, and a room view has no use for north. A
 * plain rotation vector counts only when the phone lists a gyroscope: without one it is built
 * from the compass, which indoors lags and wanders too much to hold a model in place.
 */
internal fun chooseRoomSensor(available: Set<Int>): Int? = when {
    SENSOR_GAME_ROTATION_VECTOR in available -> SENSOR_GAME_ROTATION_VECTOR
    SENSOR_ROTATION_VECTOR in available && SENSOR_GYROSCOPE in available -> SENSOR_ROTATION_VECTOR
    else -> null
}

/**
 * How old the camera picture is when it is drawn, measured on each phone instead of assumed:
 * the time between the picture's own timestamp and the frame that showed it. Exposure, read-out,
 * the image processor and the queue to the screen add up to 30 ms on one phone and 120 ms on
 * another, and a model placed with the newest orientation runs ahead of the picture by that much
 * while the phone turns.
 *
 * Camera and motion sensors share a clock on most phones. Where they do not, the ages make no
 * sense and [DEFAULT_NANOS] stays.
 */
internal class RoomImageDelay {
    private val ages = LongArray(9)
    private var count = 0
    private var next = 0
    private var lastImageNanos = 0L
    private var lastFrameNanos = 0L

    var nanos = DEFAULT_NANOS
        private set

    /**
     * Call once per frame, before it is drawn.
     *
     * @param frameNanos now, on the motion sensors' clock (`SystemClock.elapsedRealtimeNanos()`).
     * @param imageNanos the timestamp of the camera picture the previous frame drew, 0 for none.
     * @return the delay to use for this frame.
     */
    fun onFrame(frameNanos: Long, imageNanos: Long): Long {
        if (imageNanos != 0L && imageNanos != lastImageNanos) {
            // A new picture was on screen in the previous frame: that frame's time gives its age.
            val age = lastFrameNanos - imageNanos
            if (lastFrameNanos != 0L && age in 1..MAX_NANOS) {
                ages[next] = age
                next = (next + 1) % ages.size
                if (count < ages.size) count++
                // The median: one late frame does not move it.
                if (count >= 3) nanos = ages.copyOf(count).apply { sort() }[count / 2]
            } else if (lastFrameNanos != 0L) {
                count = 0
                next = 0
                nanos = DEFAULT_NANOS
            }
            lastImageNanos = imageNanos
        }
        lastFrameNanos = frameNanos
        return nanos
    }

    companion object {
        /**
         * A camera preview is at least this late on any phone, so without a measure this removes
         * part of the model's lead without ever turning it into a lag.
         */
        const val DEFAULT_NANOS = 50_000_000L
        const val MAX_NANOS = 1_000_000_000L
    }
}

/**
 * Turns sensor samples into the camera orientation, and says which [RoomTracking] that
 * orientation is really worth. No Android object: fed by `RoomSensors`, driven by JVM tests.
 *
 * @param rotationSource [RoomTracking.Rotation] when a rotation sensor is listened to,
 *   [RoomTracking.None] without one.
 * @param imageDelayNanos how old the camera image on screen is ([RoomImageDelay]). The
 *   orientation of that moment is used, so the model does not run ahead of the picture while
 *   the phone turns.
 */
internal class RoomOrientationTracker(
    private val rotationSource: RoomTracking = RoomTracking.None,
    var imageDelayNanos: Long = RoomImageDelay.DEFAULT_NANOS,
) {
    private val history = RoomOrientationHistory()
    private var lastRotationNanos = 0L
    private var hasRotation = false
    private var firstRotationNanos = 0L
    private var isRotationSettled = false

    private var gravity: Float3? = null
    private var lastGravityNanos = 0L

    /** The turn about the vertical that [recenter] asked for, applied to rotation-vector poses. */
    private var bearingOffset: Quaternion? = null

    /** A rotation vector sample `(x, y, z, w)` at [timestampNanos] (`SensorEvent.timestamp`). */
    fun onRotationVector(x: Float, y: Float, z: Float, w: Float, timestampNanos: Long) {
        if (rotationSource == RoomTracking.None) return
        if (!(x.isFinite() && y.isFinite() && z.isFinite() && w.isFinite())) return
        val sample = deviceToScene(x, y, z, w)
        if (!hasRotation) firstRotationNanos = timestampNanos
        lastRotationNanos = timestampNanos
        hasRotation = true
        history.add(timestampNanos, sample)
        if (!isRotationSettled) isRotationSettled = isSettled(sample, timestampNanos)
    }

    /**
     * A fusion that has just started can say anything for its first samples: where the sensor
     * service computes it (Android's own fusion, on phones whose hardware has none), it starts
     * flat and takes a moment to find the vertical. A model placed from such a sample ends up
     * beside the person. The orientation is believed once its vertical is the accelerometer's,
     * or after [SETTLE_NANOS] on a phone whose two sensors never agree.
     */
    private fun isSettled(sample: Quaternion, timestampNanos: Long): Boolean {
        if (timestampNanos - firstRotationNanos > SETTLE_NANOS) return true
        val measured = gravity ?: return false
        val length = sqrt(measured.x * measured.x + measured.y * measured.y + measured.z * measured.z)
        if (length < 1f) return false
        // The scene's up, seen from the device, against what the accelerometer calls up.
        val up = inverse(sample) * Float3(0f, 1f, 0f)
        val cosine = (up.x * measured.x + up.y * measured.y + up.z * measured.z) / length
        return cosine > SETTLED_COSINE
    }

    /** An accelerometer sample, in m/s² on the device axes, at [timestampNanos]. */
    fun onAcceleration(x: Float, y: Float, z: Float, timestampNanos: Long) {
        if (!(x.isFinite() && y.isFinite() && z.isFinite())) return
        val sample = Float3(x, y, z)
        val previous = gravity
        gravity = if (previous == null) sample else {
            // A hand that moves the phone adds its own acceleration to gravity. The low-pass
            // keeps the slow part, which is gravity, and makes the tilt settle in a few tenths
            // of a second after a move.
            val k = lowPass((timestampNanos - lastGravityNanos) / 1e9f, GRAVITY_TAU_SECONDS)
            previous + (sample - previous) * k
        }
        lastGravityNanos = timestampNanos
    }

    /**
     * What the orientation is worth right now. A rotation sensor that is listed but silent, which
     * happens (the accelerometer of the same phone keeps answering), counts for nothing: the
     * view falls back to [RoomTracking.Tilt] rather than freeze while claiming more.
     */
    val tracking: RoomTracking
        get() = when {
            hasRotation && isRotationSettled && (gravity == null ||
                lastGravityNanos - lastRotationNanos < SILENT_SENSOR_NANOS) -> rotationSource
            gravity != null -> RoomTracking.Tilt
            else -> RoomTracking.None
        }

    /**
     * The camera orientation in the scene for a screen turned by [displayRotationDegrees]
     * (`Display.getRotation()` × 90), or `null` before the first sample.
     *
     * @param nowNanos now on the sensors' clock, when known: the picture's moment is counted
     *   back from it. Without it, or with a sensor on another clock, from the last sample.
     */
    fun camera(displayRotationDegrees: Int, nowNanos: Long = 0L): Quaternion? {
        val screen = screenToDevice(displayRotationDegrees)
        return when (tracking) {
            RoomTracking.Rotation -> {
                val now = if (nowNanos - lastRotationNanos in 0..SILENT_SENSOR_NANOS) nowNanos else lastRotationNanos
                val device = history.at(now - imageDelayNanos) ?: return null
                val camera = normalize(device * screen)
                // The sensors' own bearing means nothing to a room: the first pose faces -Z.
                val offset = bearingOffset
                    ?: headingDegrees(camera)?.let(::yaw)?.let(::inverse)?.also { bearingOffset = it }
                    ?: return camera
                normalize(offset * camera)
            }
            RoomTracking.Tilt -> gravity?.let { tiltCamera(inverse(screen) * it) }
            RoomTracking.None -> null
        }
    }

    /** Makes the direction the phone faces now the scene's forward again. */
    fun recenter() {
        bearingOffset = null
    }

    companion object {
        const val GRAVITY_TAU_SECONDS = 0.15f
        const val SILENT_SENSOR_NANOS = 1_000_000_000L
        const val SETTLE_NANOS = 2_000_000_000L

        /** 8°: more than a moving hand adds to gravity, far less than a fusion that is lost. */
        const val SETTLED_COSINE = 0.990f
    }
}
