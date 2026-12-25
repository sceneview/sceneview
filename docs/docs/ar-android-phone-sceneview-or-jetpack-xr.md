---
title: "AR on an Android phone: SceneView or ARCore for Jetpack XR?"
description: "On a phone, ARCore for Jetpack XR gives you tracking and leaves the drawing to you. Compose for XR and SceneCore are for Android XR headsets and wired glasses. SceneView {{ sceneview_version }} tracks and draws in Jetpack Compose."
---

# AR on an Android phone: SceneView or ARCore for Jetpack XR?

## Answer

To show a 3D model in the room on an Android phone, use **SceneView** (`io.github.sceneview:arsceneview:{{ sceneview_version }}`): it draws the camera image and your glTF model in Jetpack Compose, with ARCore tracking.
**ARCore for Jetpack XR** also runs on phones, in developer preview, but it covers perception only: planes, anchors, depth, poses. Choose it when you want the same tracking code on Android XR devices and phones, and you bring your own renderer.
Google's **Jetpack Compose for XR** and **Jetpack SceneCore** do draw 3D models, on Android XR headsets and wired XR glasses, not on phones.

## What each library does on a phone

Releases and device support as of December 25, 2026.

| Library | On an Android phone | Draws the camera image and 3D models there? |
|---|---|---|
| **SceneView** (`arsceneview` {{ sceneview_version }}) | Yes, on [ARCore-supported phones](https://developers.google.com/ar/devices) with Android 7.0 or later | **Yes**, with Filament: camera image, planes, glTF, GLB, 3MF, OBJ, STL and PLY models |
| **ARCore for Jetpack XR** ([releases](https://developer.android.com/jetpack/androidx/releases/xr-arcore): 1.0.0 stable, 1.1.0-alpha03) | Yes, [in developer preview](https://developer.android.com/develop/xr/jetpack-xr-sdk/arcore/mobile), through Google Play Services for AR. No locally persistent anchors, face tracking or eye tracking on phones | **No**, perception only. You write or connect the renderer |
| **Jetpack Compose for XR** ([releases](https://developer.android.com/jetpack/androidx/releases/xr-compose): 1.0.0-rc02, 1.1.0-alpha01) | The app runs, but [`Subspace`](https://developer.android.com/reference/kotlin/androidx/xr/compose/spatial/Subspace.composable) renders nothing on phones and tablets | **No**, made for XR headsets and wired XR glasses |
| **Jetpack SceneCore** ([releases](https://developer.android.com/jetpack/androidx/releases/xr-scenecore): 1.0.1 stable, 1.1.0-alpha03) | Made for XR headsets and wired XR glasses | **No** |

Google's Scene Viewer, which opens a model in AR from a link or an intent, is another route on phones. It has been [closing as soon as it opens](web-ar-android.md) since late October 2026.

## Place a model on a phone with SceneView

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")
}
```

Your app needs `compileSdk = 37`, Kotlin 2.3+ and `minSdk` 24 ([requirements](quickstart.md#requirements)). The library declares the camera permission and marks ARCore as optional, and the AR screen asks for the camera itself.

```kotlin
package com.example.phonear

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun PhoneArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val car = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = car != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        car?.let {
            AutoPlacementModel(
                placement = placement,
                state = state,
                modelInstance = it,
                size = PlacementSize.FitInto(0.3f), // the longest side, in meters
            )
        }
    }
}
```

The car appears on the first surface ARCore finds, or on an estimated floor while it searches. One finger drags it, two fingers turn and resize it. To choose the spot with a tap instead, follow the [tap-to-place recipe](recipes/tap-to-place-ar-compose.md).

## Which one fits your app?

| Your app | Use |
|---|---|
| Shows products, furniture or any 3D model in the room, on phones, in Compose | **SceneView** |
| Targets Android XR first, shares its tracking code with phones, and has its own renderer | **ARCore for Jetpack XR**, with `androidx.xr.arcore:arcore-play-services` for phones |
| Already has a phone renderer in OpenGL ES or Vulkan, no headset planned | **ARCore directly** ([Google's Kotlin sample](https://github.com/google-ar/arcore-android-sdk/tree/main/samples/hello_ar_kotlin)) |
| Shows the same model on phones and on Android XR headsets | **SceneView on phones, Compose for XR on headsets.** [One GLB, two Compose screens](android-xr.md) |

SceneView does not render `Subspace` content on a headset. Its opt-in `@XrPreviewApi` nodes only place content on hand and face data from `androidx.xr.arcore`, and they are a preview ([phone and Jetpack XR bridge](recipes/android-mobile-jetpack-xr-bridge.md)).

## See also

- [Build an AR furniture placement app](recipes/ar-furniture-placement-compose.md): real sizes, a catalog, several pieces
- [Display a 3D model in an Android XR app](android-xr.md)
- [How do I use Filament in Jetpack Compose?](filament-jetpack-compose.md)
