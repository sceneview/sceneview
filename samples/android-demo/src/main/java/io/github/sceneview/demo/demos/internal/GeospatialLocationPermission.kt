package io.github.sceneview.demo.demos.internal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager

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
 * means.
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

    fun readAccess(context: Context): LocationAccess {
        fun granted(permission: String) =
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

        return access(
            fine = granted(Manifest.permission.ACCESS_FINE_LOCATION),
            coarse = granted(Manifest.permission.ACCESS_COARSE_LOCATION),
        )
    }

    /** An interrupted request can omit grants. Read the current pair if either is missing. */
    fun answer(result: Map<String, Boolean>, readAccess: () -> LocationAccess): LocationAccess {
        val fine = result[Manifest.permission.ACCESS_FINE_LOCATION] ?: return readAccess()
        val coarse = result[Manifest.permission.ACCESS_COARSE_LOCATION] ?: return readAccess()
        return access(fine, coarse)
    }
}
