---
# Generated from samples/recipes/model-thumbnails.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/model-thumbnails.md
title: "Model Thumbnails"
description: "Show each GLB of a library as a transparent image in a Compose grid. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Model Thumbnails

Show each GLB of a library as a transparent image in a Compose grid.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Model thumbnails](https://sceneview.dev/open/?demo=model-thumbnails) in the Android demo app.

!!! example "Prompt for a coding agent"
    Show a grid of GLB thumbnails in Jetpack Compose with ModelThumbnail. Share one offscreen renderer and cache across the cells.

## Android (Kotlin + Jetpack Compose)

For a single asset, write `ModelThumbnail("models/chair.glb", contentDescription = "Chair")`.

```kotlin
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.snapshot.ModelThumbnail

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ModelGallery() {
    val models = listOf("SheenChair", "ToyCar", "threejs_robot_expressive", "triceratops_skeleton")
    LazyVerticalGrid(columns = GridCells.Fixed(2)) {
        items(models) { name ->
            ModelThumbnail("https://sceneview.dev/models/platforms/$name.glb", name, Modifier.aspectRatio(1f))
        }
    }
}
```

From 4.88, cells measure themselves and share a queue and cache. A cell leaving composition cancels its request.
Replace the defaults with `loading = { CircularProgressIndicator() }` and `error = { Text("No preview") }`.
To reuse an existing scene's loader, create `val shots = rememberModelSnapshot(engine, modelLoader = modelLoader)` above the grid and pass `snapshot = shots`.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-thumbnails.md)
