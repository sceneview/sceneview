package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings

/**
 * Maps an AR-session failure ([Throwable] from `ARSceneView.onSessionFailed`) to a
 * human-readable, honest, actionable status string for the demo UI (#2349).
 *
 * **Nothing here blames the cloud.** A missing or rejected ARCore Cloud key, an exhausted
 * quota and missing VPS coverage never throw: they come back as an `Earth` state or a
 * coverage answer, and have their own banner (`CloudServiceStatus`, #3262). On an emulator every
 * session fails with a `FatalException`: the AVD has no camera id `0` (#2754).
 *
 * Class names are matched by `simpleName` so the mapping holds even though the concrete
 * `com.google.ar.core.exceptions.*` types aren't all on the demo's compile classpath.
 *
 * @param error The throwable ARCore reported. `null` is tolerated (degenerate caller).
 * @return A user-facing sentence — never a bare exception class name.
 */
fun friendlyArSessionError(error: Throwable?, strings: DemoStrings): String {
    val simpleName = error?.javaClass?.simpleName.orEmpty()

    return when {
        // Geospatial asks for fine location when the session is configured. Tested before
        // "Security": FineLocationPermissionNotGrantedException does not carry that word.
        simpleName.contains("LocationPermission", ignoreCase = true) ->
            strings.get(R.string.ar_error_location)

        // Device / OS can't run this AR configuration at all.
        simpleName.contains("Unavailable", ignoreCase = true) ||
            simpleName.contains("Unsupported", ignoreCase = true) ->
            strings.get(R.string.ar_error_unsupported)

        // Camera couldn't be acquired (in use elsewhere, permission revoked mid-session).
        simpleName.contains("CameraNotAvailable", ignoreCase = true) ->
            strings.get(R.string.ar_error_camera)

        simpleName.contains("Security", ignoreCase = true) ->
            strings.get(R.string.ar_error_permission)

        // ARCore's own internal failure, or anything unknown: a native message is a diagnostic
        // detail, the user gets a next step.
        else -> strings.get(R.string.ar_error_start)
    }
}
