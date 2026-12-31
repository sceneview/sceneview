# Recipe: Display a 3D GLB model in Jetpack Compose (Model Viewer)

**Intent:** "Show a 3D GLB or glTF model in Jetpack Compose that the user can orbit, zoom and pan, rendered by Google Filament"

**Prompt:** "Build a Jetpack Compose screen that loads and displays a 3D GLB model the user can orbit, zoom, and pan with touch gestures."

**Demo:** `model-viewer`

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.88 or later for `ModelNode(fileLocation)`.

The hosted Toy Car (Guido Odendahl and Eric Chadwick, CC0 1.0) needs no local asset. To load your own GLB, put it in `src/main/assets/models/` and pass its asset path instead. To change Filament's materials or post-processing, or to weigh using Filament without SceneView, read [Filament in Jetpack Compose](https://sceneview.dev/docs/filament-jetpack-compose/).

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView

@Composable
fun ModelViewer() {
    SceneView(stage = SceneStage.Studio) {
        ModelNode("https://sceneview.dev/models/platforms/ToyCar.glb", scaleToUnits = 1f)
    }
}
```

Studio frames the car and adds a contact shadow. Drag to orbit, pinch to zoom and use two fingers to pan. Change the path without wrapping the call in `key(path)` to keep the current car until the next file loads.

### Show a loading indicator and offer a retry

A node adds no placeholder. `Loading` starts a request. `Available` means the model can appear while textures are still decoding. `Failed.error` carries the cause. The loader logs a summary, but the original exception can contain a private URL. Choose a message based on its type.

The indicator here leaves with the node. If the screen keeps it separately, clear it when removing the node. A canceled request has no final callback. Only a deliberate retry changes the key here. For texture progress use [`rememberModelLoadState`](https://sceneview.dev/docs/quickstart/#loading-state-and-errors).

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.AssetLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView

@Composable
fun ModelWithRetry(path: String) {
    var retry by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<AssetLoadState>(AssetLoadState.Loading) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(stage = SceneStage.Studio) {
            key(retry) { ModelNode(path, onState = { state = it }) }
        }
        when (val request = state) {
            AssetLoadState.Loading -> CircularProgressIndicator()
            is AssetLoadState.Failed -> Button(onClick = { retry++ }) {
                Text(if (request.error is java.io.IOException) "Retry loading" else "Retry")
            }
            else -> Unit
        }
    }
}
```

## iOS (Swift + SwiftUI)

```swift
struct ModelViewer: View {
    @State private var model: ModelNode?

    var body: some View {
        SceneView { root in
            if let model {
                root.addChild(model.entity)
            }
        }
        .cameraControls(.orbit)
        .environment(.studio)
        // Required, not optional polish (v4.26.0+). The content closure runs
        // ONCE, when the scene is created — at which point `model` is still
        // `nil`, because the load below has not finished. Without a
        // `.contentID(_:)` that changes when the model lands, the closure never
        // runs again and the viewer stays empty forever.
        .contentID(model == nil ? "loading" : "helmet")
        .task {
            var node = try? await ModelNode.load("models/helmet.usdz")
            node = node?.scaleToUnits(1.0)
            node?.playAllAnimations()
            model = node
        }
    }
}
```

### Swapping the model

Change `.contentID(_:)` — **never** SwiftUI's `.id(_:)`, and never wrap the
`SceneView` in an `if let model` that unmounts it while the next one loads. Both
change the view's *identity*, so SwiftUI discards the `RealityView` and builds a
new one, and on iOS 26 Simulator a re-created `RealityView` intermittently
renders nothing at all — no model, and no skybox either — permanently
([#3008](https://github.com/sceneview/sceneview/issues/3008)). Put the spinner in
an overlay so the scene never leaves the tree:

```swift
struct ModelSwitcher: View {
    let paths: [String]
    @State private var selected = 0
    @State private var model: ModelNode?
    /// Monotonic, so the id changes even if two picks resolve to the same name.
    @State private var loadCount = 0

    var body: some View {
        ZStack {
            SceneView { root in
                guard let model else { return }     // scene stays mounted
                root.addChild(model.entity)
            }
            .cameraControls(.orbit)
            .environment(.studio)
            .contentID(model == nil ? nil : loadCount)

            if model == nil { ProgressView() }      // spinner as an OVERLAY
        }
        .task(id: selected) {
            model = nil
            let node = try? await ModelNode.load(paths[selected])
            model = node?.scaleToUnits(1.0)
            loadCount += 1
        }
    }
}
```

The id has to change **every time the closure would build something different**,
including "still loading" → "loaded" — hence the `Optional`. On each change the
previous content is removed (its gesture handlers unregistered first, so it
deallocates instead of leaking) and the auto-framing pass is re-armed for the new
model. Android needs none of this: its DSL content is re-read on recomposition,
so `modelInstance` changing is an ordinary state change.

## Key concepts

| Concept | Android | iOS |
|---|---|---|
| Scene container | `SceneView { }` | `SceneView { }` |
| Model loading | `ModelNode(path)` from 4.88 or `rememberModelInstance(loader, path)` | `ModelNode.load(path)` |
| Camera orbit | Built-in default on `SceneView` (or `rememberCameraManipulator()`) | `.cameraControls(.orbit)` |
| Environment | `rememberEnvironment(environmentLoader) { ... }` | `.environment(.studio)` |
| Scale to fit | `scaleToUnits = 1f` | `.scaleToUnits(1.0)` |
| Auto-animate | `autoAnimate = true` | `.playAllAnimations()` |
| Swap the model | state change (content is re-read) | `.contentID(_:)` — never `.id(_:)` |
