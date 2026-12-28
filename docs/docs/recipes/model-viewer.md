---
# Generated from samples/recipes/model-viewer.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/model-viewer.md
title: "Display a 3D GLB model in Jetpack Compose (Model Viewer)"
description: "Show a 3D GLB or glTF model in Jetpack Compose that the user can orbit, zoom and pan, rendered by Google Filament."
---

# Display a 3D GLB model in Jetpack Compose (Model Viewer)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Show a 3D GLB or glTF model in Jetpack Compose that the user can orbit, zoom and pan, rendered by Google Filament.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Model Viewer](https://sceneview.dev/open/?demo=model-viewer) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose screen that loads and displays a 3D GLB model the user can orbit, zoom, and pan with touch gestures.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![A toy car on a red velvet cloth, standing on a plain studio background](../assets/images/recipes/model-viewer-light.webp){ .sv-theme-light width=640 height=480 }![A toy car on a red velvet cloth, standing on a plain studio background](../assets/images/recipes/model-viewer-dark.webp){ .sv-theme-dark width=640 height=480 }

A `ToyCar.glb` in `SceneStage.Studio`.
{ .sv-shot-cap }

</div>
</div>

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

## Key concepts

| Concept | Android |
| --- | --- |
| Scene container | `SceneView { }` |
| Model loading | `ModelNode(path)` from 4.88 or `rememberModelInstance(loader, path)` |
| Camera orbit | Built-in default on `SceneView` (or `rememberCameraManipulator()`) |
| Environment | `rememberEnvironment(environmentLoader) { ... }` |
| Scale to fit | `scaleToUnits = 1f` |
| Auto-animate | `autoAnimate = true` |
| Swap the model | state change (content is re-read) |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md)
