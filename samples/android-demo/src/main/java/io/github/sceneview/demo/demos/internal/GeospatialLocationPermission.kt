package io.github.sceneview.demo.demos.internal

import android.Manifest

/** What the user lets the app know of where the device is. */
enum class LocationAccess {
    /** `ACCESS_FINE_LOCATION` is granted: the Geospatial session can be configured. */
    Precise,

    /** "Approximate" was chosen in the system dialog: a location, but not one Geospatial takes. */
    ApproximateOnly,

    /** No location at all. */
    Denied;

    /**
     * Whether the AR scene may be composed. Only with the precise location: without it
     * `Session.configure(GeospatialMode.ENABLED)` throws
     * `FineLocationPermissionNotGrantedException`.
     */
    val opensScene: Boolean get() = this == Precise
}

/**
 * The location request of the two Geospatial screens (anchors, Streetscape), and what its answer
 * means. Pure: no Android call, so it is checked on the JVM.
 */
object GeospatialLocationPermission {
    /**
     * Both location permissions, always asked together. Asked alone, `ACCESS_FINE_LOCATION` is
     * ignored by the system on some releases of Android 12: an app targeting API 31+ has to offer
     * the approximate location in the same request for the dialog to appear at all.
     */
    val REQUEST: Array<String>
        get() = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

    /** The access two grants add up to. */
    fun access(fine: Boolean, coarse: Boolean): LocationAccess = when {
        fine -> LocationAccess.Precise
        coarse -> LocationAccess.ApproximateOnly
        else -> LocationAccess.Denied
    }

    /**
     * The access a `RequestMultiplePermissions` [result] grants. A permission missing from it —
     * a request cancelled before the user answered comes back empty — is not granted.
     */
    fun answer(result: Map<String, Boolean>): LocationAccess = access(
        fine = result[Manifest.permission.ACCESS_FINE_LOCATION] == true,
        coarse = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true,
    )
}
