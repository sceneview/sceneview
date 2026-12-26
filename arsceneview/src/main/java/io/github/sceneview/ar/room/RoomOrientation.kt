package io.github.sceneview.ar.room

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.inverse
import dev.romainguy.kotlin.math.normalize
import dev.romainguy.kotlin.math.slerp
import io.github.sceneview.ExperimentalSceneViewApi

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
     * Accelerometer and compass, no gyroscope: the model keeps its place while the phone turns,
     * but its bearing follows the compass, which is slow and bends near metal, speakers and
     * chargers. Expect it to lag and to wander by several degrees indoors.
     */
    Compass,

    /**
     * Accelerometer only: the model stands on the floor with the right perspective as the phone
     * tilts, but nothing tells which way the phone is turned, so the model stays in front of the
     * camera when the person turns around instead of staying in the room.
     */
    Tilt,

    /** No motion sensor is answering: the view is a fixed one, level, facing forward. */
    None;

    /** `true` when the model keeps its place in the room while the phone turns left and right. */
    val holdsBearing: Boolean get() = this == Rotation || this == Compass
}

/** The Android sensor types [chooseRoomSensor] picks from, by their `Sensor.TYPE_*` value. */
internal const val SENSOR_ACCELEROMETER = 1
internal const val SENSOR_GYROSCOPE = 4
internal const val SENSOR_ROTATION_VECTOR = 11
internal const val SENSOR_GAME_ROTATION_VECTOR = 15
internal const val SENSOR_GEOMAGNETIC_ROTATION_VECTOR = 20

/** The rotation sensor to listen to and what it is worth, or `null`: the accelerometer alone. */
internal class RoomSensorChoice(val type: Int, val tracking: RoomTracking)

/**
 * Picks the best orientation source among the sensor types a phone lists.
 *
 * The game rotation vector comes first: it fuses the gyroscope and the accelerometer without the
 * compass, so it does not jump when a magnet is near, and a room view has no use for north. A
 * plain rotation vector is trusted as gyroscope-grade only when the phone lists a gyroscope:
 * some phones without one build it from the compass.
 */
internal fun chooseRoomSensor(available: Set<Int>): RoomSensorChoice? = when {
    SENSOR_GAME_ROTATION_VECTOR in available ->
        RoomSensorChoice(SENSOR_GAME_ROTATION_VECTOR, RoomTracking.Rotation)
    SENSOR_ROTATION_VECTOR in available && SENSOR_GYROSCOPE in available ->
        RoomSensorChoice(SENSOR_ROTATION_VECTOR, RoomTracking.Rotation)
    SENSOR_GEOMAGNETIC_ROTATION_VECTOR in available ->
        RoomSensorChoice(SENSOR_GEOMAGNETIC_ROTATION_VECTOR, RoomTracking.Compass)
    SENSOR_ROTATION_VECTOR in available ->
        RoomSensorChoice(SENSOR_ROTATION_VECTOR, RoomTracking.Compass)
    else -> null
}

/**
 * Turns sensor samples into the camera orientation, and says which [RoomTracking] that
 * orientation is really worth. No Android object: fed by `RoomSensors`, driven by JVM tests.
 *
 * @param rotationSource what the rotation sensor being listened to gives when it answers:
 *   [RoomTracking.Rotation], [RoomTracking.Compass], or [RoomTracking.None] without one.
 * @param imageDelayNanos how old the camera image on screen is taken to be. The orientation of
 *   that moment is used, so the model does not run ahead of the picture while the phone turns.
 */
internal class RoomOrientationTracker(
    private val rotationSource: RoomTracking = RoomTracking.None,
    private val imageDelayNanos: Long = DEFAULT_IMAGE_DELAY_NANOS,
) {
    private val history = RoomOrientationHistory()
    private var smoothedRotation: Quaternion? = null
    private var lastRotationNanos = 0L
    private var hasRotation = false

    private var gravity: Float3? = null
    private var lastGravityNanos = 0L

    /** The turn about the vertical that [recenter] asked for, applied to rotation-vector poses. */
    private var bearingOffset: Quaternion? = null

    /** A rotation vector sample `(x, y, z, w)` at [timestampNanos] (`SensorEvent.timestamp`). */
    fun onRotationVector(x: Float, y: Float, z: Float, w: Float, timestampNanos: Long) {
        if (rotationSource == RoomTracking.None) return
        if (!(x.isFinite() && y.isFinite() && z.isFinite() && w.isFinite())) return
        var sample = deviceToScene(x, y, z, w)
        if (rotationSource == RoomTracking.Compass) {
            // The compass shakes by a degree or more on its own: smooth it, at the cost of lag.
            val previous = smoothedRotation
            if (previous != null && hasRotation) {
                val dt = (timestampNanos - lastRotationNanos) / 1e9f
                sample = normalize(slerp(previous, sample, lowPass(dt, COMPASS_TAU_SECONDS)))
            }
        }
        smoothedRotation = sample
        lastRotationNanos = timestampNanos
        hasRotation = true
        history.add(timestampNanos, sample)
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
            hasRotation && (gravity == null ||
                lastGravityNanos - lastRotationNanos < SILENT_SENSOR_NANOS) -> rotationSource
            gravity != null -> RoomTracking.Tilt
            else -> RoomTracking.None
        }

    /**
     * The camera orientation in the scene for a screen turned by [displayRotationDegrees]
     * (`Display.getRotation()` × 90), or `null` before the first sample.
     */
    fun camera(displayRotationDegrees: Int): Quaternion? {
        val screen = screenToDevice(displayRotationDegrees)
        return when (tracking) {
            RoomTracking.Rotation, RoomTracking.Compass -> {
                // A smoothed compass already runs behind the picture: delay only the gyroscope.
                val delay = if (rotationSource == RoomTracking.Rotation) imageDelayNanos else 0L
                val device = history.at(lastRotationNanos - delay) ?: return null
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
        /**
         * A camera preview is at least this late on any phone: exposure, read-out, the image
         * processor and one screen refresh. Real figures are higher and differ per phone, so
         * this removes part of the lead without ever turning it into a lag.
         */
        const val DEFAULT_IMAGE_DELAY_NANOS = 50_000_000L
        const val GRAVITY_TAU_SECONDS = 0.15f
        const val COMPASS_TAU_SECONDS = 0.25f
        const val SILENT_SENSOR_NANOS = 1_000_000_000L
    }
}
