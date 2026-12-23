---
title: "Codelab: Your first 3D scene with SceneView"
description: "Build a 3D model viewer with SceneView and Jetpack Compose step by step: glTF loading, HDR lighting, orbit camera, gestures and a Compose overlay."
---

# Codelab: Your first 3D scene with SceneView

**Time:** ~25 minutes

**Level:** Beginner (requires Kotlin + Jetpack Compose basics)

**What you'll build:** A 3D model viewer with orbit camera, HDR lighting, and a double-tap-to-scale gesture

![Android 3D model viewer](/assets/demos/android-demo-1.jpg)
{ .guide-portrait }

---

## Step 1 — What you'll build

By the end of this codelab, you will have a fully working 3D scene that:

- Loads a glTF 3D model asynchronously
- Renders it with physically-based HDR lighting
- Responds to orbit/zoom/pan gestures
- Scales the model on double-tap
- Overlays standard Compose UI on top of the 3D viewport

This is based on the 3D tab in the `android-demo` sample from the SceneView repository, built from scratch step by step.

**No 3D experience required.** If you know Compose, you already know most of this.

---

## Step 2 — Setup

### Add the dependency

In your module's `build.gradle`:

```kotlin
dependencies {
    implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
}
```

Sync Gradle.

### Add a 3D model asset

Create `app/src/main/assets/models/` and put a `.glb` file inside it.

For this codelab, use the **Toy Car** from the Khronos glTF sample assets (CC0):

- Download: [ToyCar.glb](https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/ToyCar/glTF-Binary/ToyCar.glb)
- Save as: `app/src/main/assets/models/toy_car.glb`

### Add an HDR environment

Download a sky HDR for ambient lighting:

- Download: [Industrial Sunset 02 (Pure Sky) on Poly Haven](https://polyhaven.com/a/industrial_sunset_02_puresky) (2K HDR, free)
- Or use any equirectangular `.hdr` file
- Save as: `app/src/main/assets/environments/sky_2k.hdr`

---

## Step 3 — The empty SceneView

Create `ModelViewerScreen.kt`:

```kotlin
@Composable
fun ModelViewerScreen() {
    SceneView(modifier = Modifier.fillMaxSize())
}
```

Run the app. You'll see a black rectangle — that's the Filament viewport with no content.

This is your empty 3D canvas. Let's add things to it.

---

## Step 4 — Add remembered resources

Every Filament resource in SceneView is a `remember`-ed value. Add them above the `SceneView` call:

```kotlin
@Composable
fun ModelViewerScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    )
}
```

`rememberEngine()` acquires a process-wide shared Filament engine and EGL context (kept alive across screens; passing a custom `eglContextCreator` or `engineCreator` opts out and destroys it on disposal). The other `remember*` resources (loaders, environments, nodes) are destroyed automatically when this composable leaves the tree — you never call `destroy()` yourself.

---

## Step 5 — Load a model

```kotlin
@Composable
fun ModelViewerScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // Loads asynchronously on IO, creates Filament assets on Main.
    // Returns null while loading, non-null when ready.
    val modelInstance = rememberModelInstance(modelLoader, "models/toy_car.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        // The model only exists in the scene when it's loaded.
        // When null, this block doesn't execute — no node, no problem.
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f   // fit into a 1-meter cube
            )
        }
    }
}
```

Run the app. The model will appear (after a brief load) in the center of the scene.

The model is already lit by SceneView's default directional lights and neutral IBL environment. In the next step you'll customize the lighting with a brighter sun and an HDR sky.

---

## Step 6 — Add lighting

### Direct light (the sun)

```kotlin
SceneView(
    // ...
    mainLightNode = rememberMainLightNode(engine) {
        intensity = 20_000.0f // the default is 10,000
    }
) {
    // ...
}
```

### HDR environment lighting

```kotlin
val studioLight = rememberEnvironment(environmentLoader) // the built-in light
// null while it loads, or if the file is missing
val sky = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")

SceneView(
    // ...
    environment = sky ?: studioLight,
) {
    // ...
}
```

Run again. The model is now lit with physically-based rendering — specular highlights, ambient occlusion, reflections driven by the HDR sky.

---

## Step 7 — Camera position

The default camera starts at `(0, 0.4, 2.75)` looking at the origin. You can override its starting position explicitly:

```kotlin
SceneView(
    // ...
    cameraNode = rememberCameraNode(engine) {
        position = Position(z = 2.5f)
    }
) {
    // ...
}
```

`Position(z = 2.5f)` places the camera 2.5 meters in front of the model.

---

## Step 8 — Add orbit camera interaction

Orbit, zoom, and pan gestures are enabled by default (starting from `cameraNode`'s position). To configure the manipulator explicitly, pass `rememberCameraManipulator(...)` — include `orbitHomePosition` so it matches your `cameraNode` position instead of resetting to `(0, 0, 1)`:

```kotlin
SceneView(
    // ...
    cameraManipulator = rememberCameraManipulator(
        orbitHomePosition = Position(z = 2.5f)
    )
) {
    // ...
}
```

Run the app. You can now:

- **One-finger drag** → orbit around the model
- **Pinch** → zoom in/out
- **Two-finger drag** → pan

That's the complete camera interaction system.

---

## Step 9 — Add a gesture listener

Add double-tap-to-scale:

```kotlin
SceneView(
    // ...
    onGestureListener = rememberOnGestureListener(
        onDoubleTap = { _, node ->
            node?.apply { scale *= 2.0f }
        }
    )
) {
    // ...
}
```

`node` is the `ModelNode` that was tapped. `scale *= 2.0f` doubles its size in all three axes. Note that the default camera manipulator also toggles close-up/home on double-tap (`isDoubleTapZoomEnabled = true` by default); set `isDoubleTapZoomEnabled = false` on the manipulator if you want double-tap to only scale the model.

---

## Step 10 — Overlay Compose UI

`SceneView` renders on a `SurfaceView` by default, which sits *behind* the Compose layer. Standard Compose composables placed *after* `SceneView` in a `Box` appear on top:

```kotlin
Box(modifier = Modifier.fillMaxSize()) {
    SceneView(modifier = Modifier.fillMaxSize(), /* ... */) {
        // 3D content
    }

    // This Text is in the Compose layer, on top of the 3D scene
    Text(
        text = "Double-tap to scale",
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 24.dp)
            .background(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                shape = MaterialTheme.shapes.small
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium
    )
}
```

No special APIs needed. The 3D scene is just a composable inside a `Box`.

---

## Step 11 — Complete code

The whole screen as one file, imports included:

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ModelViewerScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val modelInstance = rememberModelInstance(modelLoader, "models/toy_car.glb")
    val studioLight = rememberEnvironment(environmentLoader)
    val sky = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            environment = sky ?: studioLight,
            mainLightNode = rememberMainLightNode(engine) { intensity = 20_000.0f },
            cameraNode = rememberCameraNode(engine) { position = Position(z = 2.5f) },
            cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = Position(z = 2.5f)
            ),
            onGestureListener = rememberOnGestureListener(
                onDoubleTap = { _, node -> node?.apply { scale *= 2.0f } }
            )
        ) {
            modelInstance?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
            }
        }

        Text(
            text = "Double-tap to scale",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
                .background(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.small
                )
                .padding(horizontal = 16.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
```

The composable is under 50 lines: a 3D model viewer with orbit camera, HDR lighting and gestures.

---

## Step 12 — What's next?

- **Add AR** → See the [AR codelab](codelab-ar-compose.md) — same pattern, `ARSceneView` instead of `SceneView`
- **Add geometry** → Try `CubeNode`, `SphereNode`, `CylinderNode` in the scene block
- **Embed in a screen** → Replace any `Image()` in your app with this `Box` wrapping a `SceneView`
- **Explore samples** → The [samples page](../samples.md) covers the Android, Web, Desktop, and Android TV demos and code recipes
- **Read the API docs** → [API reference](https://sceneview.dev/api/sceneview/latest/sceneview/) (generated from the KDoc) or the [`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt) machine-readable reference
- **Building for iOS?** → See [End of life](/docs/end-of-life/) for the archived v4.68.0 SwiftUI codelab and RealityKit source
