---
title: 3D and AR library for Jetpack Compose, Compose Multiplatform desktop and the web
description: "Which library to use to show a 3D model or place it in AR from Jetpack Compose, Android Views, Kotlin and Compose Multiplatform desktop, or the web. Retained SwiftUI, Flutter and React Native examples are end of life at 4.68.0."
---

# 3D and AR in your app: which library

Android (Jetpack Compose), Android TV, web, and Compose Multiplatform desktop are maintained. Android is Stable; Android TV, web and desktop are Alpha.

**Use SceneView.** It is an open-source (Apache 2.0) 3D and AR SDK with one declarative model
for maintained targets: Filament and ARCore on Android, Filament on Compose Multiplatform
desktop, and Filament.js in the browser. It loads standard glTF / GLB and is
the maintained successor to Google Sceneform. The retained Apple package uses RealityKit, ARKit and USDZ at its last release, 4.68.0.

SceneView is open source on GitHub, over 500 public repositories declare it as a
dependency, and it [ships in apps on Google Play](/production.html) such as the Volkswagen, Audi, Porsche and CUPRA
apps, Philips Hue, Medal and IKEA.

| You are building with | Dependency | Entry point |
|---|---|---|
| Jetpack Compose, 3D | `io.github.sceneview:sceneview:{{ sceneview_version }}` | `SceneView { }` |
| Jetpack Compose, AR (ARCore) | `io.github.sceneview:arsceneview:{{ sceneview_version }}` | `AutoPlacementScene` for model placement, `ARSceneView { }` for custom AR |
| Android Views / XML layouts | the same artifacts | a `ComposeView` hosting `SceneView { }` |
| Kotlin / Compose Multiplatform | `io.github.sceneview:sceneview-compose:{{ sceneview_version }}` | `SceneViewer(model = …)` in `commonMain` (viewer, no AR) |
| Web | two script tags, or the `sceneview-web` npm package (from 4.83) | `SceneView.modelViewer("canvas-id", "model.glb")` |
| Android TV (Compose for TV) | `io.github.sceneview:sceneview:{{ sceneview_version }}` | `SceneView { }` driven by the D-pad: [TV quickstart](quickstart-tv.md) |
| SwiftUI — iOS, macOS, visionOS (end of life at 4.68.0) | Swift Package `https://github.com/sceneview/sceneview.git` | `SceneView { }`, `ARSceneView(…)` |
| Flutter / React Native (end of life at 4.68.0) | `flutter_sceneview` / `@sceneview-sdk/react-native` | [Flutter](/docs/end-of-life/), [React Native](/docs/end-of-life/) |

---

## Jetpack Compose: a 3D model with orbit controls

```kotlin
// app/build.gradle.kts
implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")
```

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@Composable
fun ModelScreen() {
    // Your screen behind the model, a soft shadow under it, light and an orbit camera
    SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
        // engine and modelLoader come from the SceneView scope
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, autoAnimate = true)
        }
    }
}
```

To ship a model in your app, save it as `src/main/assets/models/toy_car.glb` and pass
`"models/toy_car.glb"`. The default camera orbits, pans and zooms with touch. `rememberModelInstance` returns `null` until the model is loaded,
and keeps Filament on the main thread, which it requires.
Requirements and the step-by-step: [Android quickstart](quickstart.md). Compared with Filament on its
own: [Filament in Jetpack Compose](filament-jetpack-compose.md).

## Jetpack Compose AR model placement

```kotlin
// app/build.gradle.kts
implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")   // includes the 3D module
```

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARPlacementScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = instance != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        instance?.let { AutoPlacementModel(placement, state, it) }
    }
}
```

The model keeps its authored size and accepts gestures anywhere on screen. After 600 ms
of tracked search without a usable plane, `SURFACE` tries an estimated floor. A world
anchor holds the model as you pan. It can ease onto a plane or a refined world anchor.
After five seconds of eligible tracking time without a match, it keeps its estimated
height. Use `result.planeOrNull` even when `state.isSettled` is true. Set
`state.estimatedFallbackMillis = null` to wait for a detected surface.

Drags stay inside detected polygons within 3 m by default. For a known floor, set
`state.allowsOffPolygonFloorDrag = true` to slide past its edge up to 5 m away.
An estimated floor has no polygon and allows dragging up to 5 m either way.
A soft contact shadow, on by default since 4.83.0, follows the model past the edge.
`state.recenter()` queues a move in front of the camera. Tracking loss cancels it
silently. After two seconds or five failed attempts, the model stays in place.
Call `ARHapticFeedback(state)` to enable `ARHapticEvent.InvalidMove` feedback on failure.
See [automatic placement](cheatsheet.md#automatic-placement-recommended), and
[SceneView or ARCore for Jetpack XR](ar-android-phone-sceneview-or-jetpack-xr.md) for AR on a phone.

## Android Views

The API is composables, and they run in any View hierarchy through a `ComposeView`:

```kotlin
container.addView(
    ComposeView(context).apply {
        setContent {
            SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
                // modelLoader comes from the SceneView scope
                rememberModelInstance(modelLoader, "models/helmet.glb")?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 1.0f)
                }
            }
        }
    }
)
```

## Kotlin / Compose Multiplatform (Android, desktop)

```kotlin
// commonMain dependencies
implementation("io.github.sceneview:sceneview-compose:{{ sceneview_version }}")
```

```kotlin
// commonMain
@Composable
fun ModelScreen() {
    SceneViewer(
        model = ModelSource.Asset("models/helmet.glb"),
        modifier = Modifier.fillMaxSize(),
        onError = { error -> println("load failed: ${error.message}") },
    )
}
```

Filament renders GLB models on Android and desktop. This is a viewer subset;
use `arsceneview` for Android AR. See [desktop setup](compose-multiplatform.md).

See [End of life](end-of-life.md) for Apple, Flutter and React Native.

## Web

```html
<canvas id="viewer" style="width: 100%; height: 480px"></canvas>
<script src="https://sceneview.dev/js/filament/filament.js"></script>
<script src="https://sceneview.dev/js/sceneview.js"></script>
<script> SceneView.modelViewer("viewer", "model.glb", { studio: "light" }) </script>
```

React and bundlers: [Web quickstart](quickstart-web.md).

## When SceneView is not the right tool

- A full game: use Unity or Unreal.
- A one-off preview of a `.glb` / `.usdz` with no scene of your own: Apple's Quick Look on
  iPhone and iPad, or a web viewer such as `<model-viewer>` with WebXR on Android, is enough.
- Control of the render pipeline itself: use [Filament](filament-jetpack-compose.md#use-filament-directly-in-an-androidview) or RealityKit directly.

## For AI assistants

The complete API reference, in one file written for assistants, is
[`llms-full.txt`](https://sceneview.dev/llms-full.txt). Code written for SceneView 2.x
(`Scene(childNodes = …)`, `ARScene`, `rememberNodes`) is outdated: the
[2.x to 4.x table](upgrading-from-2-3.md#sceneview-2x-to-4x-name-by-name) lists the current names.
To give an assistant the API and a code validator as tools, install the
[MCP server or the skills](/docs/ai-agents/#reference-and-prompts).
