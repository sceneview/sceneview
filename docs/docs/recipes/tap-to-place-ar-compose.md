---
title: "Tap to place a 3D model with ARCore in Jetpack Compose"
description: "Use PlacementScene in SceneView {{ sceneview_version }} to hit-test a tap against a detected ARCore plane and display a GLB at the resulting anchor in Jetpack Compose."
---

# Tap to place a 3D model with ARCore in Jetpack Compose

## Answer

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` and use the legacy `PlacementScene` for manual tap-to-place. For automatic placement with `AutoPlacementScene`, follow the [placement migration guide](../migration.md#from-placementscene-to-autoplacementscene).
Set `instantPlacement = false` to wait for a detected plane. In `onPlaced`, put your model inside an `AnchorNode` at the tap.
Do not use `arsceneview:2.2.1` or older: it pulls Filament 1.52, and Google Play blocks app updates that ship it from 1 February 2027 (16 KB memory pages).
SceneView 2.x called the underlying composable `ARScene`. In 4.x it is `ARSceneView`, and you declare nodes in its content block.

!!! note "Upgrading from SceneView 2.x?"
    SceneView 4.x renames `ARScene` to `ARSceneView` (and `Scene` to `SceneView`) and declares child nodes inside the composable content block. See the [Migration guide](../migration.md).

## Minimal tap-to-place with `PlacementScene`

<figure class="sv-shot-box">
<img src="/docs/assets/images/recipes/ar-tap-to-place-ready-placed.webp" width="1000" height="1111" loading="lazy" decoding="async" alt="AR placement flow from Getting ready floor scan on the left to anchored sneaker on the right">
<figcaption class="sv-shot-cap">Waiting for plane tracking on the left; anchored true-scale model with Recenter active after placement on the right.</figcaption>
</figure>

Move the phone until the reticle finds a surface, then tap it. Each successful tap gets its own anchor and model instance. Leaving `instantPlacement` at its default of `true` also allows approximate placement before ARCore finds a plane.

```kotlin
package com.example.placement

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Suppress("DEPRECATION")
@Composable
fun TapToPlaceArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        instantPlacement = false,
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                rememberModelInstance(modelLoader, "models/model.glb")?.let {
                    ModelNode(modelInstance = it)
                }
            }
        },
    )
}
```

The center reticle belongs to manual `PlacementScene`. After placement, it hides within
15 cm of a visible anchor and returns when aimed elsewhere. The plane marks fade and
return during a drag. With `planeRenderer = true` and no session callback, supported
devices keep depth active for the marks throughout the session, even while the marks
are hidden. Set `planeRenderer = false` from the start to disable both the marks and their depth request.

## Multi-anchor hit-testing with `ARSceneView`

Use `ARSceneView` when you need to keep or remove individual placements. Its `placementHit` helper runs the hit test at the tap's pixel coordinates and checks that the hit lies inside a tracked plane's polygon.

```kotlin
package com.example.placement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.placementHit
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun RecommendedFurnitureArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val anchors = remember { mutableStateListOf<Anchor>() }
    var frame by remember { mutableStateOf<Frame?>(null) }
    ARSceneView(
        engine = engine,
        modelLoader = modelLoader,
        onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
        onSessionPaused = { frame = null },
        onSessionFailure = {
            frame = null
            anchors.clear()
        },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { e, tappedNode ->
                val latest = frame ?: return@rememberOnGestureListener
                if (tappedNode != null) return@rememberOnGestureListener
                placementHit(latest, e.x, e.y, instantPlacement = false)
                    ?.createAnchorOrNull()?.let { anchors.add(it) }
            }
        ),
    ) {
        anchors.forEach { anchor ->
            key(anchor) {
                AnchorNode(anchor) {
                    rememberModelInstance(modelLoader, "models/model.glb")?.let {
                        ModelNode(modelInstance = it)
                    }
                }
            }
        }
    }
}
```

## Android project checklist

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
}
```

- Place your 3D file at `app/src/main/assets/models/model.glb` (or pass a public `https://` GLB URL directly to `rememberModelInstance`).
- Declare `android.permission.CAMERA` and `<uses-feature android:name="android.hardware.camera.ar" />`, and request the camera permission at runtime before mounting the AR composable.
- For an AR-required app, set `<meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />`. `arsceneview` already declares it `optional`, so without `tools:replace` (and `xmlns:tools` on `<manifest>`) the manifest merger fails. Keep `optional` for AR-optional apps. ([AR required setup](../quickstart.md#ar-manifest))
- For an AR-optional app, also set `android:required="false"` on the camera AR feature and provide a fallback on unsupported devices.

See the [Android quickstart](../quickstart.md), [AR Compose codelab](../codelabs/codelab-ar-compose.md), [plane detection](ar-plane-detection-compose.md) and [Geospatial anchors](arcore-geospatial-compose.md).

## SceneView or raw ARCore?

| What the app needs | Which API to use |
|---|---|
| Compose AR screen with glTF/PBR rendering | `PlacementScene` and `ARSceneView` own the camera background, frame loop, hit tests, session lifecycle, anchor node poses, and Filament glTF PBR rendering. SceneView adds Filament to the APK. |
| Existing OpenGL or Vulkan renderer | Raw ARCore lets you reuse your own rendering surface, glTF loader, and PBR renderer. Starting from scratch means hosting a `GLSurfaceView` or `SurfaceView`, drawing the camera background, updating the session each frame, converting the anchor pose to a model matrix, and handling pause and resume. |

Reference implementation: [Google's Hello AR Kotlin sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin).
