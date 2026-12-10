---
title: "Use the ARCore Geospatial API in Jetpack Compose (anchors by latitude and longitude)"
description: "Use ARSceneView in SceneView {{ sceneview_version }} to wait for Earth tracking and place a model at a latitude and longitude using a WGS84, Terrain or Rooftop anchor."
---

# Use the ARCore Geospatial API in Jetpack Compose (anchors by latitude and longitude)

## Answer

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` and enable Geospatial tracking on `ARSceneView`.
Once ARCore's `Earth` is tracking with the accuracy your app needs, create an anchor at the target coordinates and put a `ModelNode` under it.
SceneView 2.x used `ARScene`. In 4.x the composable is `ARSceneView`.

## Place a model at a WGS84 altitude

Pass the target latitude and longitude in degrees and the altitude in **meters above the WGS84 ellipsoid**. A height from a map may be measured above mean sea level instead. The identity quaternion aligns the model's axes with east, up and south. This example accepts a horizontal accuracy estimate of five meters. Choose a threshold that fits the size of your target.

```kotlin
package com.example.geospatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun Wgs84Landmark(latitude: Double, longitude: Double, altitude: Double) {
    var anchor by remember(latitude, longitude, altitude) { mutableStateOf<Anchor?>(null) }
    ARSceneView(
        sessionConfiguration = { session, config ->
            if (session.isGeospatialModeSupported(Config.GeospatialMode.ENABLED)) {
                config.geospatialMode = Config.GeospatialMode.ENABLED
            }
        },
        onSessionFailure = { anchor = null },
        onSessionUpdated = { session, _ ->
            val earth = session.earth
            if (anchor == null && earth?.trackingState == TrackingState.TRACKING &&
                earth.cameraGeospatialPose.horizontalAccuracy <= 5.0
            ) {
                anchor = earth.createAnchor(latitude, longitude, altitude, 0f, 0f, 0f, 1f)
            }
        },
    ) {
        anchor?.let { target ->
            key(target) {
                AnchorNode(anchor = target) {
                    rememberModelInstance(modelLoader, "models/marker.glb")?.let {
                        ModelNode(modelInstance = it, scaleToUnits = 0.5f)
                    }
                }
            }
        }
    }
}
```

## Place the same model on the ground or a rooftop

Use a Terrain anchor when you know the coordinates of a location but only know its height relative to the ground. Use a Rooftop anchor for a building. Both accept a vertical offset in meters. Zero means on the surface, and ARCore falls back to terrain if it finds no building at a Rooftop location.

SceneView documents each `TerrainAnchorNode.resolve` or `RooftopAnchorNode.resolve` call as a billed Google Cloud request. Start **one request per placement**, keep its future, and cancel it when the placement leaves the screen. A failed request should lead to an explicit retry. Launching another on every frame can exhaust the project's quota. [Geospatial usage quotas](https://developers.google.com/ar/develop/java/geospatial/api-usage-quota)

```kotlin
package com.example.geospatial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.Config
import com.google.ar.core.Future
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.node.RooftopAnchorNode
import io.github.sceneview.ar.node.TerrainAnchorNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance

@Composable
fun SurfaceLandmark(latitude: Double, longitude: Double, rooftop: Boolean = false) {
    val engine = rememberEngine()
    var placement by remember(latitude, longitude, rooftop) { mutableStateOf(SurfaceRequest()) }
    ARSceneView(
        engine = engine,
        sessionConfiguration = { session, config ->
            if (session.isGeospatialModeSupported(Config.GeospatialMode.ENABLED)) {
                config.geospatialMode = Config.GeospatialMode.ENABLED
            }
        },
        onSessionCreated = { placement = SurfaceRequest() },
        onSessionUpdated = { session, _ ->
            val request = placement
            if (request.future != null) return@ARSceneView
            val earth = session.earth ?: return@ARSceneView
            if (earth.trackingState != TrackingState.TRACKING ||
                earth.cameraGeospatialPose.horizontalAccuracy > 5.0
            ) return@ARSceneView

            request.future = if (rooftop) {
                RooftopAnchorNode.resolve(
                    engine, session, latitude, longitude,
                    altitudeAboveRooftop = 0.0, eusQuaternion = Quaternion(),
                ) { _, node -> request.complete(node) }
            } else {
                TerrainAnchorNode.resolve(
                    engine, session, latitude, longitude,
                    altitudeAboveTerrain = 0.0, eusQuaternion = Quaternion(),
                ) { _, node -> request.complete(node) }
            }
        },
    ) {
        val request = placement
        key(request) {
            DisposableEffect(request) { onDispose { request.dispose() } }
            val marker = rememberModelInstance(modelLoader, "models/marker.glb")
            when (val node = request.node) {
                is TerrainAnchorNode -> TerrainAnchorNode(node = node) {
                    marker?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
                }
                is RooftopAnchorNode -> RooftopAnchorNode(node = node) {
                    marker?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
                }
                else -> Unit
            }
        }
    }
}

private class SurfaceRequest {
    var future: Future? = null
    var node by mutableStateOf<AnchorNode?>(null)
        private set
    private var active = true

    fun complete(result: AnchorNode?) {
        if (active) node = result else result?.destroy()
    }

    fun dispose() {
        active = false
        future?.cancel()
        // Also release a result received before its node entered composition.
        node?.takeUnless { it.isDestroyed }?.destroy()
    }
}
```

The resolve callback supplies a result state and a nullable node. Use that state to report authorization, coverage or service failures. Google documents the future's callback as invoked on the main thread, which is why this code updates Compose state directly. The two SceneView node composables attach successful results to the scene and detach the anchors on removal. ARCore allows up to 100 Terrain and Rooftop anchors combined per session. [ARCore futures](https://developers.google.com/ar/reference/java/com/google/ar/core/Future) · [Geospatial anchor types](https://developers.google.com/ar/develop/java/geospatial/anchors)

## Android checklist

- Enable the **ARCore API** in your Google Cloud project. For keyless authorization, register an Android OAuth client with your application ID and signing certificate's SHA-1, and add `com.google.android.gms:play-services-auth` (version 16 or later) to the app module, with the minification rules Google lists ([ARCore authorization](https://developers.google.com/ar/develop/authorization)). For API-key authorization, restrict the key to your Android app and the ARCore API, and set the application metadata `com.google.android.ar.API_KEY` to that key. [Geospatial setup](https://developers.google.com/ar/develop/java/geospatial/enable)
- Add `implementation("com.google.android.gms:play-services-location:{{ play_services_location_version }}")` to the app module. SceneView reports `ARSessionFailure.GooglePlayServicesLocationLibraryNotLinked` if it is missing.
- Declare `CAMERA`, `INTERNET`, `ACCESS_COARSE_LOCATION` and `ACCESS_FINE_LOCATION` under the `android.permission` namespace. Request camera access and both location permissions at runtime. Show Google's Geospatial data-use prompt and mount the scene after the user grants precise location. [Permissions and data use](https://developers.google.com/ar/develop/java/geospatial/enable)
- For an AR-required app, declare the `android.hardware.camera.ar` feature and `com.google.ar.core` application metadata with value `required`. Use a Geospatial-capable device with Google Play Services for AR, internet access and an outdoor location where ARCore can localize.
- Put a binary glTF model in `app/src/main/assets/models/marker.glb`. Test with nearby coordinates. Check `earth.earthState` for service or authorization errors if tracking never starts.

See the [Android quickstart](../quickstart.md), [AR Compose codelab](../codelabs/codelab-ar-compose.md), [tap-to-place recipe](tap-to-place-ar-compose.md) and [plane detection](ar-plane-detection-compose.md).

## SceneView or raw ARCore?

Google's service resolves the same coordinates and enforces the same permissions and quotas in either stack. SceneView adds Filament to the APK and connects the camera background, lifecycle, frame updates, anchor poses and glTF/PBR rendering to Compose.

Use raw ARCore if you only need geospatial poses, or already have an OpenGL or Vulkan renderer. To display the model yourself, supply the rendering surface, draw the camera background, update the session each frame, turn the anchor pose into a model matrix, load and shade the glTF, and handle pause and resume. [Google's Geospatial sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/geospatial_java)
