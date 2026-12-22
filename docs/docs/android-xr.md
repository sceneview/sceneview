---
title: "Display a 3D model in an Android XR spatial app with Compose"
description: "Use SpatialGltfModel in a Subspace on Android XR and SceneView {{ sceneview_version }} on a phone. Load one GLB in both Compose screens."
---

# Display a 3D model in an Android XR spatial app with Compose

## Answer

On an Android XR headset in Full Space, use Jetpack Compose for XR's experimental **`SpatialGltfModel` inside a `Subspace`**.
On a phone, **SceneView {{ sceneview_version }}** loads the same GLB with `rememberModelInstance` and renders it
with `ModelNode` in a Filament viewport. SceneView does not render native `Subspace` content or convert
its nodes into SceneCore entities.

The [mobile and Jetpack XR bridge](recipes/android-mobile-jetpack-xr-bridge.md) shows how to reuse
`SceneScope` code across phone 3D, phone AR and an experimental hand-position preview.
Embedding SceneView in a headset `SpatialPanel` remains unvalidated.

## One GLB, two Compose screens

Put a binary glTF file at `app/src/main/assets/models/helmet.glb`. Both loaders take the path
relative to `assets/`. For a single app targeting phones and headsets, enable Compose and add
these dependencies to `app/build.gradle.kts`. A headset-only app can omit SceneView and the phone viewer.
SceneView also needs the build settings listed in the quickstart's [Requirements](quickstart.md#requirements).

```kotlin
dependencies {
    implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
    implementation("androidx.xr.compose:compose:1.0.0-rc02")
    implementation("androidx.xr.scenecore:scenecore:1.0.1")
}
```

Call `ModelScreen()` from your activity's `setContent`. The first check identifies devices with XR
spatial APIs. The second checks whether the app can display 3D objects **in the current mode**.
This keeps a headset in Home Space from falling through to the phone viewer.

```kotlin
package com.example.viewer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.platform.LocalSpatialConfiguration
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.ExperimentalSpatialGltfModelApi
import androidx.xr.compose.subspace.SpatialGltfModel
import androidx.xr.compose.subspace.SpatialGltfModelSource
import androidx.xr.compose.subspace.rememberSpatialGltfModelState
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import java.nio.file.Paths

@OptIn(ExperimentalSpatialGltfModelApi::class)
@Composable
fun ModelScreen() {
    val asset = "models/helmet.glb"
    when {
        !LocalSpatialConfiguration.current.hasXrSpatialFeature -> PhoneModel(asset)
        LocalSpatialCapabilities.current.isContent3dEnabled -> Subspace {
            val source = remember(asset) {
                SpatialGltfModelSource.fromPath(Paths.get(asset))
            }
            val state = rememberSpatialGltfModelState(source)
            SpatialGltfModel(state = state)
        }
        else -> BasicText("Spatial 3D is currently unavailable.")
    }
}

@Composable
fun PhoneModel(asset: String) {
    SceneView(modifier = Modifier.fillMaxSize(), autoFitContent = true) {
        ModelContent(asset)
    }
}

@Composable
fun SceneScope.ModelContent(asset: String) {
    rememberModelInstance(modelLoader, asset)?.let { instance ->
        ModelNode(modelInstance = instance)
    }
}
```

- **Headset.** [`SpatialGltfModel`](https://developer.android.com/reference/kotlin/androidx/xr/compose/subspace/package-summary)
  loads the GLB asynchronously through SceneCore. If the model stays invisible, inspect
  `state.status` for `SpatialGltfModelStatus.Failed` and its `exception`. The [asset path](https://developer.android.com/reference/kotlin/androidx/xr/compose/subspace/SpatialGltfModelSource)
  must be relative.
- **Phone.** `SceneView` supplies `modelLoader` and `ModelNode` in its content scope.
  `autoFitContent` moves the camera to frame the model without rescaling it. The safe call skips
  the node during the initial load or after failure. Use `rememberModelLoadState` to distinguish
  those cases. For a [phone-only viewer](quickstart.md), keep `PhoneModel` and `ModelContent`
  with their imports and call `PhoneModel("models/helmet.glb")`. You can omit both XR dependencies.

## Launch in Full Space

For an APK distributed on the mobile track, declare the optional spatial feature under
`<manifest>` and the launch property inside your existing `<application>`. For a dedicated XR
release, set `android:required="true"`. See [Android XR project setup](https://developer.android.com/develop/xr/jetpack-xr-sdk/build-immersive).

```xml
<uses-feature android:name="android.software.xr.api.spatial" android:required="false" />

<application>
    <property android:name="android.window.PROPERTY_XR_ACTIVITY_START_MODE"
        android:value="XR_ACTIVITY_START_MODE_FULL_SPACE_MANAGED" />
    <!-- Keep your existing activity declarations here. -->
</application>
```

## What can I reuse with SceneView?

| Goal | What to share |
|---|---|
| Show a freestanding model in XR and inspect it on a phone | Share the GLB and the selected asset path. Each renderer loads its own model. |
| Place the same model on a table with a phone | Use [`AutoPlacementScene` with `AutoPlacementModel`](migration.md#from-placementscene-to-autoplacementscene) from `arsceneview`, which includes the 3D module. For legacy tap-to-place with [`PlacementScene`](recipes/tap-to-place-ar-compose.md), call `ModelContent(asset)` inside `AnchorNode`. |
| Preview a model at a tracked palm position | The [bridge recipe](recipes/android-mobile-jetpack-xr-bridge.md) maps a hand position from an app-owned Jetpack XR session into a SceneView viewport. The app supplies the coordinate mapping. |

### What has been tested?

The `arsceneview` module provides opt-in `XrHandNode` and `XrFaceNode` helpers in
`io.github.sceneview.ar.xr`. It declares ARCore for Jetpack XR as `compileOnly`.
Add the tracking dependency from the bridge recipe if you use these helpers. The GLB example above requires neither hand nor face tracking.
The [XR unit tests](https://github.com/sceneview/sceneview/tree/main/arsceneview/src/test/java/io/github/sceneview/ar/xr)
cover the missing-runtime check, hand skeleton math and face mesh math. The Android demo's
`ar-xr` screen draws static reference poses.

Live tracking and the hand-position preview remain unverified on a headset. SceneView rendering
inside a `SpatialPanel` has yet to be validated on the XR emulator or a headset. A panel hosts
2D UI. Placing a viewport there would still leave the model inside the panel.
`ARSceneView` uses mobile ARCore (`com.google.ar.core`) and does not provide XR passthrough.
