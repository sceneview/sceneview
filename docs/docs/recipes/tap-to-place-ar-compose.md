---
title: "How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?"
description: "Use PlacementScene in SceneView {{ sceneview_version }} to hit-test a tap against a detected ARCore plane and display a GLB at the resulting anchor in Jetpack Compose."
---

# How do I implement tap-to-place AR (place a 3D model on a detected plane) on Android with Kotlin?

## Answer

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` and use `PlacementScene` in your Compose screen.
Set `instantPlacement = false` to wait for a detected plane. In `onPlaced`, put your model inside an `AnchorNode` at the tap.
SceneView 2.x called the underlying composable `ARScene`. In 4.x it is `ARSceneView`, and you declare nodes in its content block.

## Minimal tap-to-place with `PlacementScene`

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
- Declare `android.permission.CAMERA`, `<uses-feature android:name="android.hardware.camera.ar" />`, and `<meta-data android:name="com.google.ar.core" android:value="required" />` (or `"optional"`), plus request runtime camera permission before mounting the AR composable.
- For an AR-optional app, also set `android:required="false"` on the camera AR feature and provide a fallback on unsupported devices.

See the [Android quickstart](../quickstart.md), [AR Compose codelab](../codelabs/codelab-ar-compose.md), [plane detection](ar-plane-detection-compose.md) and [Geospatial anchors](arcore-geospatial-compose.md).

## SceneView or raw ARCore?

`PlacementScene` owns the camera background, frame loop, hit tests and session lifecycle. Its anchor node applies the pose to the model, and Filament loads and renders the glTF materials.

Choose raw ARCore if you already render with OpenGL or Vulkan. You can reuse your surface, glTF loader and PBR renderer. Starting from scratch means hosting a `GLSurfaceView` or `SurfaceView`, drawing the camera background, updating the session each frame, converting the anchor pose to a model matrix, and handling pause and resume. SceneView adds the Filament renderer to the APK. [Google's Hello AR Kotlin sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin)
