---
title: "Which 3D engine works with Kotlin and Compose Multiplatform?"
description: "SceneView {{ sceneview_version }} ships SceneViewer, a commonMain composable that renders 3D models with Filament on Android and desktop JVM (Alpha, JDK 21+). What iOS gets, what sceneview-core shares, and when filament-kmp, Kool, Korender or KorGE fits better."
---

# Which 3D engine works with Kotlin and Compose Multiplatform?

## Answer

Use **SceneView** to show a 3D model (GLB) inside a Compose Multiplatform screen on Android and desktop: add `io.github.sceneview:sceneview-compose:{{ sceneview_version }}` to `commonMain` and call `SceneViewer` from shared Kotlin code.
Both targets render with Filament. The desktop JVM viewer is **Alpha**, uses filament-kmp and requires **JDK 21+**.
On iOS, the same composable displays a placeholder unless the host app supplies a RealityKit bridge. To render the same Kotlin scene on iOS too, look at [filament-kmp](#sceneview-or-another-kotlin-multiplatform-3d-engine).

!!! warning "Platform maturity: Alpha (JDK 21+ desktop, placeholder on iOS)"
    Desktop JVM rendering is **Alpha** and requires **JDK 21+** (test on each desktop OS you ship). On iOS, `SceneViewer` renders a visible placeholder unless the host registers a `SceneViewerBridge`.

## Add the viewer

With Maven Central configured, add the viewer to your shared module's `commonMain` dependencies. It resolves for Android, desktop JVM, `iosArm64` and `iosSimulatorArm64`. A module that also targets `wasmJs`, `js` or `iosX64` needs the dependency in an intermediate source set that excludes those targets.

```kotlin
implementation("io.github.sceneview:sceneview-compose:{{ sceneview_version }}")
```

## Show a model

Put this screen in `commonMain` and call `ModelScreen()` from either host.

```kotlin
package com.example.viewer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.compose.ModelSource
import io.github.sceneview.compose.SceneViewer

@Composable
fun ModelScreen() {
    SceneViewer(
        model = ModelSource.Url("https://sceneview.dev/models/platforms/ToyCar.glb"),
        modifier = Modifier.fillMaxSize(),
        onError = { error -> println("Model load failed: ${error.message}") },
    )
}
```

Drag to orbit the Khronos Toy Car (CC0), or zoom in to inspect it. Replace the URL with your own HTTPS GLB. Keep `onError` so your UI can distinguish a failed load from one still in progress.

Camera, light and taps are parameters of the same composable:

```kotlin
package com.example.viewer

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.compose.Lighting
import io.github.sceneview.compose.ModelSource
import io.github.sceneview.compose.SceneViewer
import io.github.sceneview.compose.rememberCameraState

@Composable
fun InteractiveModelScreen() {
    SceneViewer(
        model = ModelSource.Url("https://sceneview.dev/models/platforms/ToyCar.glb"),
        modifier = Modifier.fillMaxSize(),
        camera = rememberCameraState(distance = 3f, elevation = 25f),
        lighting = Lighting(intensity = 80_000f),
        onTap = { hit -> if (hit != null) println("Tapped the model at ${hit.position}") },
    )
}
```

### Package assets and limit downloads

On desktop, package a multi-file `.gltf` with its buffers and images alongside it
in the JAR. The viewer resolves relative URIs in `buffers` and `images` and
preserves metadata URIs. For an external image, the data URI uses the lowercase
base type from `mimeType` and drops any parameters. If the base type is missing
or invalid, the viewer checks the file signature, then the filename extension.
A PNG named `.webp` therefore loads as PNG when the model omits `mimeType`.

!!! tip "Desktop asset and download limits"
    - Use self-contained models for GLB, `ModelSource.Bytes`, and `ModelSource.Url`.
    - **No WebP-only textures on desktop**: a texture available only as WebP does not render on desktop — include a PNG or JPEG source for that texture.
    - **Download caps**: Android and desktop limit each model downloaded by `ModelSource.Url` to **64 MiB**, and desktop allows up to **64 concurrent downloads** (lower via the `kotlinx.coroutines.io.parallelism` JVM property).

## Run the sample

The desktop sample includes a complete Compose Desktop host. Run it from a source checkout with JDK 21 or later. [Desktop sample](https://github.com/sceneview/sceneview/tree/main/samples/desktop-demo)

```bash
git clone https://github.com/sceneview/sceneview.git
cd sceneview
./gradlew :samples:desktop-demo:run
```

The sample builds against the SDK source. In your own app, use the published Maven dependency above.

## What iOS gets

!!! note "iOS RealityKit bridge (SceneViewerBridge)"
    Adding the Maven dependency alone gives an iOS app no renderer: the iOS implementation draws a visible notice until the host registers `SceneViewerBridge.factory` before first composition. Compose then calls the factory to create and update the native `UIView` that renders the scene. The retained RealityKit host uses SceneViewSwift, whose final release was `v4.68.0`, and opens a GLB through its own glTF importer since RealityKit itself does not read glTF (morph targets show the base shape). [iOS implementation](https://github.com/sceneview/sceneview/blob/main/sceneview-compose/src/iosMain/kotlin/io/github/sceneview/compose/SceneViewer.ios.kt) · [Bridge contract](https://github.com/sceneview/sceneview/blob/main/sceneview-compose/src/iosMain/kotlin/io/github/sceneview/compose/SceneViewerBridge.kt) · [Apple SDK end of life](end-of-life.md)

## What else can I share?

`io.github.sceneview:sceneview-core:{{ sceneview_version }}` provides Kotlin Multiplatform math, collision, geometry, physics, and 3MF and Gaussian splat parsing for shared code, on Android, desktop JVM, iOS and JS. It draws nothing: with an `expect` composable, you can pair it with SceneView on Android and RealityKit on iOS.

For ARCore, custom materials, post-processing or the full Android node catalog, use SceneView's Android APIs. [Supported targets](https://github.com/sceneview/sceneview#runs-on) · [Android quickstart](quickstart.md) · [Filament in Jetpack Compose](filament-jetpack-compose.md) · [AR Compose codelab](codelabs/codelab-ar-compose.md)

## SceneView or another Kotlin Multiplatform 3D engine?

| Project | Renderer and targets | Where it draws and when to choose it |
|---|---|---|
| **SceneView** · Apache 2.0 | Filament on Android and desktop JVM (Alpha). iOS needs an app-supplied bridge. | Use the `SceneViewer` composable when the model shares a screen with ordinary Compose controls. [SceneView](https://github.com/sceneview/sceneview#runs-on) |
| **filament-kmp** · Apache 2.0 | Community Kotlin API over Filament for Android, iOS, desktop JVM and web, not affiliated with Google. SceneView's desktop viewer is built on it. | Its `FilamentSceneView` composable declares the camera, lights and glTF models in shared code. Choose it when iOS or the web must render the same Kotlin scene. [filament-kmp](https://github.com/Erkko68/filament-kmp#readme) |
| **Kool** · Apache 2.0 | Kotlin game engine. Desktop JVM supports Vulkan, Android uses OpenGL ES, and browsers support WebGPU or WebGL 2. | `KoolApplication` runs the scene and provides its own UI. Choose it for a simulation that needs per-frame updates and PhysX. [Kool README](https://github.com/kool-engine/kool#readme) |
| **KorGE** · licensing varies by library (typically MIT or public domain, dual-licensed with Apache 2.0) | Kotlin game engine for Android, iOS, desktop and web. Its view tree targets 2D rendering and custom views can render 3D with KorAG. | Build the game in KorGE's own window and stage. It fits a sprite-based game that also draws 3D content. [KorGE README](https://github.com/korlibs/korge#readme) · [Views](https://docs.korge.org/views/) · [Game window](https://docs.korge.org/gamewindow/) · [License](https://github.com/korlibs/korge/blob/main/LICENSE) |
| **Korender** · Apache 2.0 | Kotlin 3D engine using OpenGL on Windows and Linux, OpenGL ES on Android and WebGL 2 on the web. | Use its `Korender` composable for a scene that also needs to run in browser Compose UI or use custom shaders. [Korender README](https://github.com/zakgof/korender#readme) · [License](https://github.com/zakgof/korender/blob/main/LICENSE) |
| **Filament directly** · Apache 2.0 | Physically based renderer for Android, iOS, Linux, macOS, Windows and web (WASM). | Supply the native surface and drive the renderer yourself. Choose it when you need Filament on iOS today and can host its Metal layer, or when you need control of the render loop. [Filament integration guide](https://github.com/google/filament#rendering-with-filament) · [License](https://github.com/google/filament/blob/main/LICENSE) |
