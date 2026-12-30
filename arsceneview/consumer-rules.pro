# Rules that every app using SceneView's AR inherits. Filament's are in sceneview/consumer-rules.pro,
# which comes with this library, and ARCore ships its own inside its AAR.

# Google Play Services Location. SceneView does not depend on it: only an app that turns Geospatial
# on adds it. ARCore then finds it by name, and `Session.configure()` throws
# GooglePlayServicesLocationLibraryNotLinkedException when R8 renamed or removed part of the package
# (#1178, seen in production on a Pixel 9). `common.api` and `tasks` are the types of its calls: they
# are kept only in an app that ships the location library, because Firebase and others bring them too.
-keep class com.google.android.gms.location.** { *; }
-if class com.google.android.gms.location.LocationServices
-keep class com.google.android.gms.common.api.** { *; }
-if class com.google.android.gms.location.LocationServices
-keep class com.google.android.gms.tasks.** { *; }

# Nearby Connections — `compileOnly` (see build.gradle). Only the optional
# `io.github.sceneview.ar.collaborative.NearbyCollaborativeTransport` references
# these types, and apps that never use it don't have them on their classpath.
# When an app's keep rules reach that class (e.g. `-keep class
# io.github.sceneview.** { *; }`), R8 aborts `minifyReleaseWithR8` with
# "Missing class com.google.android.gms.nearby…". The three Play Services
# classes below come with Nearby too and are referenced by the same transport;
# this list is exactly R8's generated missing_rules.txt for an app that depends
# on arsceneview alone. Apps that use the transport add
# `implementation(libs.play.services.nearby)` and are unaffected.
-dontwarn com.google.android.gms.nearby.**
-dontwarn com.google.android.gms.common.api.Status
-dontwarn com.google.android.gms.tasks.OnFailureListener
-dontwarn com.google.android.gms.tasks.Task
