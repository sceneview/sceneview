package io.github.sceneview.compose

import dev.romainguy.kotlin.math.Float3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val ORBIT_DEGREES_PER_PIXEL = 0.3f

private const val DEG_TO_RAD = (PI / 180.0).toFloat()

/** Orbits by a one-finger or mouse drag of ([dx], [dy]) pixels. */
internal fun CameraState.orbitBy(dx: Float, dy: Float) {
    azimuth -= dx * ORBIT_DEGREES_PER_PIXEL
    elevation += dy * ORBIT_DEGREES_PER_PIXEL
}

/** Where this camera stands, in world space. */
internal fun CameraState.orbitEye(): Float3 = orbitEyePosition(target, distance, azimuth, elevation)

/**
 * Eye position for a spherical orbit around [target].
 *
 * [azimuthDegrees] is yaw about +Y, [elevationDegrees] pitch about the local X,
 * both in degrees. Matches the mapping [CameraState] documents.
 */
internal fun orbitEyePosition(
    target: Float3,
    distance: Float,
    azimuthDegrees: Float,
    elevationDegrees: Float,
): Float3 {
    val azimuthRad = azimuthDegrees * DEG_TO_RAD
    val elevationRad = elevationDegrees * DEG_TO_RAD
    val horizontal = distance * cos(elevationRad)
    return Float3(
        x = target.x + horizontal * sin(azimuthRad),
        y = target.y + distance * sin(elevationRad),
        z = target.z + horizontal * cos(azimuthRad),
    )
}
