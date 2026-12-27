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

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 240" role="img" aria-label="Geospatial API coordinates localized through VPS into meter-scale ARCore world anchors" xmlns="http://www.w3.org/2000/svg"><rect x="18" y="34" width="166" height="172" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="101" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">WGS84 COORDS</text><text x="101" y="96" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">lat: 37.4220</text><text x="101" y="118" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">lon: -122.0841</text><text x="101" y="140" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">alt: 18.4 m</text><text x="101" y="182" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Terrain or rooftop</text><line x1="184" y1="120" x2="220" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="220,120 213.8,123.2 213.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="226" y="34" width="184" height="172" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="318" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">EARTH + VPS GATE</text><text x="318" y="96" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">Wait for accuracy</text><text x="318" y="122" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">TrackingState.TRACKING</text><text x="318" y="144" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">horizontalAcc &lt;= 5.0 m</text><text x="318" y="182" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Requires Street View VPS coverage</text><line x1="410" y1="120" x2="446" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="446,120 439.8,123.2 439.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="452" y="34" width="250" height="172" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="577" y="60" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">WORLD ANCHOR</text><text x="577" y="96" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">earth.createAnchor(lat, lon, alt, q)</text><text x="577" y="126" text-anchor="middle" fill="var(--text)" font-size="13" font-weight="600">AnchorNode -&gt; ModelNode</text><text x="577" y="152" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Locks outdoor 3D signage to buildings</text><text x="577" y="182" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">1 unit in SceneView = 1 meter</text></svg>
<p class="sv-shot-cap">ARCore Earth + Street View VPS localization pipeline converting WGS84 coordinates into a meter-scale AnchorNode.</p>
</div>

!!! tip "WGS84 altitude vs. mean sea level"
    Pass latitude and longitude in degrees and altitude in **meters above the WGS84 ellipsoid**—a height taken from a map may be measured above mean sea level instead. The identity quaternion (`0f, 0f, 0f, 1f`) aligns the model's axes with east, up, and south. This example waits for a horizontal accuracy estimate of `<= 5.0` meters; tighten or loosen that threshold to fit your target object.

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

Use a Terrain anchor when you know a location's coordinates but only its height relative to the ground, or a Rooftop anchor for a building (`0.0` places the anchor on the surface; ARCore falls back to terrain if no building exists at a Rooftop location).

!!! warning "Billed Google Cloud requests"
    Each `TerrainAnchorNode.resolve` or `RooftopAnchorNode.resolve` call triggers a billed Google Cloud request. Start **one request per placement**, keep its `Future`, cancel it when the placement leaves composition, and treat failures as explicit retries—retrying every frame can quickly exhaust your project quota. See [Geospatial usage quotas](https://developers.google.com/ar/develop/java/geospatial/api-usage-quota).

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

!!! info "Callback thread and session anchor limit"
    The resolve callback supplies a result state and a nullable node so you can report authorization, coverage, or service errors. Google documents the future's callback as invoked on the main thread, which is why this code updates Compose state directly. The `TerrainAnchorNode` and `RooftopAnchorNode` composables attach successful results to the scene and detach them on removal. ARCore allows up to **100 Terrain and Rooftop anchors combined per session**. See [ARCore futures](https://developers.google.com/ar/reference/java/com/google/ar/core/Future) and [Geospatial anchor types](https://developers.google.com/ar/develop/java/geospatial/anchors).

## Android checklist

- Enable the **ARCore API** in your Google Cloud project. For keyless authorization, register an Android OAuth client with your application ID and signing certificate's SHA-1, and add `com.google.android.gms:play-services-auth` (version 16 or later) to the app module, with the minification rules Google lists ([ARCore authorization](https://developers.google.com/ar/develop/authorization)). For API-key authorization, restrict the key to your Android app and the ARCore API, and set the application metadata `com.google.android.ar.API_KEY` to that key. [Geospatial setup](https://developers.google.com/ar/develop/java/geospatial/enable)
- Add `implementation("com.google.android.gms:play-services-location:{{ play_services_location_version }}")` to the app module. SceneView reports `ARSessionFailure.GooglePlayServicesLocationLibraryNotLinked` if it is missing.
- Declare `CAMERA`, `INTERNET`, `ACCESS_COARSE_LOCATION` and `ACCESS_FINE_LOCATION` under the `android.permission` namespace. Request camera access and both location permissions at runtime. Show Google's Geospatial data-use prompt and mount the scene after the user grants precise location. [Permissions and data use](https://developers.google.com/ar/develop/java/geospatial/enable)
- For an AR-required app, declare the `android.hardware.camera.ar` feature and `com.google.ar.core` application metadata with value `required`. `arsceneview` already declares it `optional`, so add `tools:replace="android:value"` on that `<meta-data>` (with `xmlns:tools` on `<manifest>`), or the manifest merger fails ([AR required setup](../quickstart.md#ar-manifest)). Use a Geospatial-capable device with Google Play Services for AR, internet access and an outdoor location where ARCore can localize.
- Put a binary glTF model in `app/src/main/assets/models/marker.glb`. Test with nearby coordinates. Check `earth.earthState` for service or authorization errors if tracking never starts.

See the [Android quickstart](../quickstart.md), [AR Compose codelab](../codelabs/codelab-ar-compose.md), [tap-to-place recipe](tap-to-place-ar-compose.md) and [plane detection](ar-plane-detection-compose.md).

## SceneView or raw ARCore?

Google's Geospatial service resolves the same coordinates and enforces the same permissions and quotas in either stack.

| What the app needs | Which API to use |
|---|---|
| Compose Geospatial AR with 3D model rendering | `ARSceneView` adds Filament to the APK and connects the camera background, lifecycle, frame updates, anchor poses, `TerrainAnchorNode` / `RooftopAnchorNode`, and glTF/PBR rendering directly to Compose. |
| Geospatial poses only, or existing OpenGL/Vulkan renderer | Raw ARCore avoids adding Filament. Rendering a model yourself requires supplying the rendering surface, drawing the camera background, updating the session each frame, converting anchor poses to model matrices, shading the glTF, and handling pause/resume. |

Reference implementation: [Google's Geospatial sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/geospatial_java).
