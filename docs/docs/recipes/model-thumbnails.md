---
# Generated from samples/recipes/model-thumbnails.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/model-thumbnails.md
title: "Model Thumbnails"
description: "Render two views of each GLB as transparent images in a Compose grid. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Model Thumbnails

Render two views of each GLB as transparent images in a Compose grid.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Model thumbnails](https://sceneview.dev/open/?demo=model-thumbnails) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose gallery of GLB thumbnails with SceneView. Share one offscreen renderer across the grid, show each model from two angles, and handle loading and failed previews in each cell.

## Android (Kotlin + Jetpack Compose)

The second row shows the same models from the other side. All four cells share one `ModelSnapshot` and its memory cache.

```kotlin
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.rememberEngine
import io.github.sceneview.snapshot.ModelSnapshotOptions
import io.github.sceneview.snapshot.ModelThumbnailState
import io.github.sceneview.snapshot.rememberModelSnapshot
import io.github.sceneview.snapshot.rememberModelThumbnail

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ModelGallery() {
    val engine = rememberEngine()
    val snapshot = rememberModelSnapshot(engine)
    val base = "https://sceneview.dev/models/platforms"

    LazyVerticalGrid(columns = GridCells.Fixed(2)) {
        for (yaw in listOf(30f, 210f)) {
            items(listOf("ToyCar", "SheenChair")) { name ->
                BoxWithConstraints(Modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
                    val thumbnail = rememberModelThumbnail(
                        snapshot, "$base/$name.glb", size = maxWidth,
                        options = ModelSnapshotOptions(yawDegrees = yaw),
                    )
                    when (thumbnail) {
                        ModelThumbnailState.Loading -> CircularProgressIndicator()
                        is ModelThumbnailState.Ready -> Image(thumbnail.bitmap, "$name at $yaw degrees")
                        is ModelThumbnailState.Failed -> Text("No preview for $name")
                    }
                }
            }
        }
    }
}
```

## Keeping the grid light

- Create the engine and snapshot once above the grid. The snapshot queues requests and renders one model at a time. Each cell displays an ordinary Compose image.
- `maxWidth` requests a square bitmap at the cell's display size. Changing the angle, size or file gives a different cache entry.
- The hosted [Toy Car](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/ToyCar) and [Sheen Chair](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/SheenChair) are CC0. To load your own files, use an asset path such as `"models/chair.glb"`.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-thumbnails.md)
