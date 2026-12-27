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
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/model-viewer-android-light.webp" width="540" height="1200" decoding="async" alt="Statue glTF model rendered in the Android Model Viewer demo in light and dark themes">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/model-viewer-android-dark.webp" width="540" height="1200" loading="lazy" decoding="async" alt="Statue glTF model rendered in the Android Model Viewer demo in light and dark themes">
<figcaption class="sv-shot-cap">Live Android Model Viewer demo in light and dark studio presets (the recipe snippet below loads ToyCar.glb).</figcaption>
</figure>
</div>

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

## Key concepts

| Concept | Android |
| --- | --- |
| Scene container | `SceneView { }` |
| Model loading | `rememberModelLoadState(loader, path)` or `rememberModelInstance(loader, path)` |
| Camera orbit | Built-in default on `SceneView` (or `rememberCameraManipulator()`) |
| Environment | `rememberEnvironment(environmentLoader) { ... }` |
| Scale to fit | `scaleToUnits = 1f` |
| Auto-animate | `autoAnimate = true` |
| Swap the model | state change (content is re-read) |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md)
