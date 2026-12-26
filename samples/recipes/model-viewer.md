# Recipe: Display a 3D GLB model in Jetpack Compose (Model Viewer)

**Intent:** "Show a 3D GLB or glTF model in Jetpack Compose that the user can orbit, zoom and pan, rendered by Google Filament"

**Prompt:** "Build a Jetpack Compose screen that loads and displays a 3D GLB model the user can orbit, zoom, and pan with touch gestures."

**Demo:** `model-viewer`

## Android (Kotlin + Jetpack Compose)

The hosted Toy Car (Guido Odendahl and Eric Chadwick, CC0 1.0) needs no local asset. To load your own GLB, put it in `src/main/assets/models/` and pass its asset path instead. To change Filament's materials or post-processing, or to weigh using Filament without SceneView, read [Filament in Jetpack Compose](https://sceneview.dev/docs/filament-jetpack-compose/).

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
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    val state = key(retry) { rememberModelLoadState(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb") }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // SceneView provides orbit, pinch-zoom, and two-finger pan by default.
        // The stage shows your screen behind the model, and a soft shadow under it.
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            stage = SceneStage.Studio,
        ) {
            if (state is ModelLoadState.Ready) {
                ModelNode(modelInstance = state.instance, scaleToUnits = 1f, autoAnimate = true)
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
| Model loading | `rememberModelLoadState(loader, path)` or `rememberModelInstance(loader, path)` | `ModelNode.load(path)` |
| Camera orbit | Built-in default on `SceneView` (or `rememberCameraManipulator()`) | `.cameraControls(.orbit)` |
| Environment | `rememberEnvironment(environmentLoader) { ... }` | `.environment(.studio)` |
| Scale to fit | `scaleToUnits = 1f` | `.scaleToUnits(1.0)` |
| Auto-animate | `autoAnimate = true` | `.playAllAnimations()` |
| Swap the model | state change (content is re-read) | `.contentID(_:)` — never `.id(_:)` |
