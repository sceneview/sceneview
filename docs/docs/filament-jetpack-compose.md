---
title: "How do I use Filament in Jetpack Compose?"
description: "Google Filament has no Compose API of its own. SceneView {{ sceneview_version }} runs it behind a SceneView composable and leaves its objects open to you. When to host Filament's ModelViewer in an AndroidView instead."
---

# How do I use Filament in Jetpack Compose?

## Answer

Add **SceneView** (`io.github.sceneview:sceneview:{{ sceneview_version }}`) and declare your models inside its `SceneView { }` composable: it runs Google Filament for you, from glTF loading to surface lifecycle, and still hands you the Filament `Engine`, `View` and `MaterialInstance`.
Filament itself has no Compose API. If you need to own the render loop, or already share a Filament renderer across platforms, host Filament's `ModelViewer` or your own renderer in an `AndroidView`.

## Run Filament in Compose with SceneView

SceneView {{ sceneview_version }} brings Filament 1.77.3 as a regular Gradle dependency (`filament-android`, `gltfio-android`, `filament-utils-android`). Your app needs `compileSdk = 37`, Kotlin 2.3+ and `minSdk` 24 ([requirements](quickstart.md#requirements)).

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
}
```

This screen loads a hosted GLB, shows its progress and offers a retry. One finger orbits, a pinch zooms and two fingers pan.

```kotlin
package com.example.filamentcompose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader

@Composable
fun FilamentModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    val state = key(retry) {
        rememberModelLoadState(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            stage = SceneStage.Studio,
        ) {
            if (state is ModelLoadState.Ready) {
                ModelNode(modelInstance = state.instance, scaleToUnits = 1.0f, autoAnimate = true)
            }
        }
        when (state) {
            is ModelLoadState.Loading -> CircularProgressIndicator()
            is ModelLoadState.Failed -> Button(onClick = { retry++ }) { Text("Retry") }
            is ModelLoadState.Ready -> Unit
        }
    }
}
```

For a model shipped in the app, put it in `src/main/assets/models/` and pass `"models/your_model.glb"`. The same loader reads `.gltf`, `.3mf`, `.stl`, `.obj` and `.ply`, and it re-encodes WebP textures, which Filament's published Android libraries do not decode.

## Change Filament objects yourself

Create the `Engine`, the `View` or the `Scene` with `rememberEngine()`, `rememberView(engine)` and `rememberScene(engine)`, pass them to `SceneView`, and set any Filament property on them. This screen changes the car's materials and the bloom of the view.

```kotlin
package com.example.filamentcompose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView

@Composable
fun FilamentTuningScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val invalidator = rememberRenderInvalidator()
    val instance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")
    var car by remember { mutableStateOf<ModelNode?>(null) }
    var bloom by remember { mutableFloatStateOf(0.1f) }

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            view = view,
            renderInvalidator = invalidator,
        ) {
            instance?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1.0f, apply = { car = this })
            }
        }
        Button(
            enabled = car != null,
            onClick = {
                car?.let { node ->
                    // glTF factors are linear, Compose colors are sRGB.
                    val tint = colorOf(Color(0xFFC2410C)).toLinearSpace()
                    node.materialInstances.flatten().forEach { it.setBaseColorFactor(tint) }
                    node.requestRender()
                }
            },
        ) { Text("Tint the car") }
        Slider(value = bloom, onValueChange = { bloom = it })
    }

    LaunchedEffect(view, bloom) {
        view.bloomOptions = view.bloomOptions.apply {
            enabled = true
            strength = bloom
        }
        invalidator.requestRender()
    }
}
```

!!! warning "Ask for a frame after you write to Filament"
    `SceneView` stops drawing when nothing moves. It sees a node's position or scale change, not a write to a Filament object. Call `node.requestRender()` after changing a material, and `invalidator.requestRender()` after changing the `View` or the `Scene`.

    `SceneView` also applies its `renderQuality` preset when it starts. Set `View` options in a `LaunchedEffect` placed after it, as above, not while creating the view.

## Use Filament directly in an AndroidView

Google's `filament-utils-android` includes [`ModelViewer`](https://github.com/google/filament/blob/main/android/filament-utils-android/src/main/java/com/google/android/filament/utils/ModelViewer.kt). It takes a `SurfaceView` or a `TextureView`, creates the engine, the swap chain, the camera and the main light, loads one glTF model and handles orbit gestures. Around it, a Compose app provides:

1. **The view.** Create the `SurfaceView` in an `AndroidView`, call `Utils.init()` first, and forward touch events to `ModelViewer`.
2. **The frames.** Post a `Choreographer` callback that calls `ModelViewer.render`, and stop it when the screen pauses or leaves the composition. Skipping frames while nothing moves is up to you.
3. **The lighting.** Load an `IndirectLight` and a `Skybox`, typically from KTX files made with Filament's `cmgen`.
4. **The engine's lifetime.** `ModelViewer` creates an `Engine` unless you pass one. Share one engine between your screens rather than creating one for each: `rememberEngine()` does it for you in SceneView.

Start from [Google's Android samples](https://github.com/google/filament/tree/main/android/samples) and the [current Filament release](https://github.com/google/filament/releases).

## SceneView or Filament directly?

| Need | SceneView | Filament directly |
|---|---|---|
| **Show glTF models in a Compose screen** | One composable. Several models, lights and Compose panels in the same scene | `ModelViewer` in an `AndroidView`, one model at a time, or your own scene |
| **Draw only when something changes** | Built in | Yours to write |
| **AR on a phone** | [`arsceneview`](ar-android-phone-sceneview-or-jetpack-xr.md) draws the camera image and tracks with ARCore | You connect ARCore to Filament yourself |
| **Your own render loop or multi-pass pipeline** | Not the right level | **Better fit** |
| **One renderer for Android, iOS, desktop and web** | Android and [web](quickstart-web.md), plus an [alpha desktop viewer](compose-multiplatform.md) | **Better fit**, in C++ with a host per platform |
| **Newest Filament features** | Arrive when SceneView updates its Filament version | **First**, with each release |
| **Dependencies** | Filament plus SceneView's nodes, loaders and math | Filament only |
| **`minSdk`** | 24 | 21 |

## See also

- [Android quickstart](quickstart.md): the full Gradle setup
- [Display a 3D GLB model in Jetpack Compose](recipes/model-viewer.md): the viewer as a recipe
- [AR on an Android phone: SceneView or ARCore for Jetpack XR?](ar-android-phone-sceneview-or-jetpack-xr.md)
- [3D in Kotlin and Compose Multiplatform](compose-multiplatform.md)
