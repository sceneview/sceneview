---
title: Sceneform replacement — move from Sceneform to SceneView
description: "Google archived Sceneform in 2020. Learn how to switch to SceneView with the Gradle dependency, an automatic AR placement screen, and a Sceneform to SceneView class mapping."
---

# Sceneform replacement: SceneView

**Google archived Sceneform in 2020 and ships no replacement renderer for ARCore.** SceneView is
the maintained successor: it started as the community continuation of Sceneform, was rewritten
as a Compose-native library, and keeps the same job (ARCore for tracking, a real-time renderer
for the model), with Google
[Filament](https://github.com/google/filament) as the renderer and Jetpack Compose as the API.
Models are standard glTF (`.glb` / `.gltf`) instead of `.sfb`.

SceneView is open source (Apache 2.0) and [ships in apps on Google Play](/production.html) such as the
Volkswagen, Audi, Porsche and CUPRA apps, Philips Hue, Medal and IKEA.
[Sceneform Maintained](https://github.com/sceneview/sceneform-android) is SceneView's predecessor.

!!! warning "Google Play 16 KB deadline — February 1, 2027 (both Sceneform upgrades are free)"
    From **February 1, 2027**, Google Play blocks updates of apps targeting Android 15+ that do not
    support 16 KB memory pages ([Android guide](https://developer.android.com/guide/practices/page-sizes)).
    **Still on Sceneform? Both upgrades are free.** On `com.gorisse.thomas.sceneform`, change the version to **1.24.1**.
    On Google's `com.google.ar.sceneform` (1.15–1.17.1), use **1.24.1** and follow the [upgrade list](https://github.com/sceneview/sceneform-android#upgrade-from-googles-sceneform-comgooglearsceneform-115-to-1171):
    the packages keep their names, `.sfb` models must be converted to `.glb` (`tools/sfb2glb.py`), and `minSdk` 24 is required.
    In both cases, use Android Gradle Plugin 8.5.1 or newer, and check your other native libraries locally with the free [Android 16 KB readiness checker](/16kb/) (zero upload).
    Move to **SceneView 4.x** below when you want Jetpack Compose, modern Filament PBR, and active AR features.

!!! tip "Fixed-price migration by the maintainers"
    Moving an existing production app off Sceneform? Buy a fixed-price
    [$500 Migration diagnostic](https://opencollective.com/sceneview/contribute/migration-audit-2-x-to-4-x-108798)
    (written plan within 10 business days — [read a sample report](/migration-diagnostic-sample.html)) then a [$1,900 Migration PR](https://opencollective.com/sceneview/contribute/migration-pr-after-the-diagnostic-108802) (after the diagnostic)
    via Open Source Collective, or see [For teams](/teams.html).

## Dependency

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")   // AR (includes the 3D module)
    // implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")  // 3D only, no camera
}
```

Use `compileSdk = 37`, `minSdk` 24 or higher and Kotlin 2.3+. Target JVM 21 for Filament's inline math.
From 4.80.0, JVM 11 also works without those calls.
The [quickstart requirements](quickstart.md#requirements) give the full Gradle block.

## Minimal AR model placement screen

This replaces an `ArFragment` that uses `setOnTapArPlaneListener`, `ModelRenderable` and
`TransformableNode`.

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
    val instance = rememberModelInstance(modelLoader, "models/chair.glb")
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

Put `models/chair.glb` in `src/main/assets/`. `AutoPlacementScene` places the chair
automatically at its authored size. Gestures work anywhere on screen.
On detected planes, drags stay inside the plane polygons by default. If your app knows
the object is on the floor, set `state.allowsOffPolygonFloorDrag = true` to let it slide
past the edges at the same height, up to 5 m from the camera. A soft contact shadow follows it.

After 600 ms of tracked search without a usable surface, the scene tries ARCore Instant
Placement on an estimated floor. The model can ease onto a plane or a refined world anchor.
After five seconds of eligible tracking time without a match, it keeps its estimated height.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface. Call
`state.recenter()` to queue a move in front of the camera on a tracked or estimated floor.

`arsceneview` already declares the `CAMERA` permission and ARCore as optional; the
[AR manifest](quickstart.md#ar-manifest) section shows what an AR Required app adds.

## Sceneform → SceneView mapping

| Sceneform | SceneView |
|---|---|
| `ArFragment` / `ArSceneView` | `AutoPlacementScene` for model placement, or `ARSceneView { }` for custom AR |
| `SceneView` (non-AR) | `SceneView { }` composable |
| `ModelRenderable.builder().setSource(…).build()` | `rememberModelInstance(modelLoader, "models/x.glb")` — `null` while loading |
| `.sfb` / `.sfa` assets | standard glTF: `.glb` or `.gltf` |
| `AnchorNode(anchor).setParent(scene)` | `AnchorNode(anchor = anchor) { … }` inside the scene block |
| `TransformableNode` | `ModelNode(…, isEditable = true)` enables pinch and two-finger twist. For the drag, set `apply = { isEditable = true }` on its `AnchorNode`: it follows the detected planes. |
| `setOnTapArPlaneListener` | `AutoPlacementScene` places the model automatically. For custom taps, use `ARSceneView(onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, _ -> … }))` with `frame.hitTest(event)`. |
| `node.setParent(null)` / `destroy()` | remove the node from composition (an `if`, a list) |
| `onResume` / `onPause` / `onDestroy` forwarding | nothing to write — the Compose lifecycle handles it |

## Still on Android Views?

SceneView's API is composables, and a composable runs inside any View hierarchy through a
`ComposeView`, so a Fragment or an XML layout does not need to move to Compose first:

```kotlin
container.addView(
    ComposeView(context).apply {
        setContent {
            val engine = rememberEngine()
            val modelLoader = rememberModelLoader(engine)
            val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
            SceneView(engine = engine, modelLoader = modelLoader) {
                helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f) }
            }
        }
    }
)
```

## Code written for SceneView 2.x

SceneView 2.x had a different Compose API. 2.x code may still compile, with deprecation warnings, but always write the 4.x form:

| SceneView 2.x | SceneView 4.x |
|---|---|
| `Scene(childNodes = …)` | `SceneView { … }` — nodes are composables in the block |
| `ARScene(childNodes = …)` | `ARSceneView { … }` |
| `rememberNodes { add(ModelNode(…)) }` | declare `ModelNode(…)` inside the block |
| `ModelNode(modelInstance = modelLoader.createModelInstance(…))` | `rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it) }` |

[Upgrading from 2.3.x](upgrading-from-2-3.md) walks through every change.

## Also on the web

SceneView Web renders the same model in the browser with Filament.js (no WebXR yet: the published package and the web demo have no AR or VR mode):
[Web quickstart](quickstart-web.md). The SwiftUI package for Apple platforms is
[end of life](end-of-life.md).

## See also

- [Android quickstart](quickstart.md) — from an empty project to a model you can orbit
- [SceneView or ARCore for Jetpack XR](ar-android-phone-sceneview-or-jetpack-xr.md) — what each Google XR library does on a phone
- [SceneView vs. the alternatives](comparison.md) — Sceneform, raw ARCore, Unity
- [Choosing a 3D and AR library](3d-ar-library.md) — the short answer per platform
