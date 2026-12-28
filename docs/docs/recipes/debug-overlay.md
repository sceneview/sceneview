---
# Generated from samples/recipes/debug-overlay.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/debug-overlay.md
title: "Frame Rate and Node Count"
description: "Watch the frame rate and node count and see when rendering goes idle. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Frame Rate and Node Count

Watch the frame rate and node count and see when rendering goes idle.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Performance test](https://sceneview.dev/open/?demo=debug-overlay) in the Android demo app.

!!! example "Prompt for a coding agent"
    Show a live frame rate, frame time and node count with DebugOverlay inside a Jetpack Compose SceneView. Let the scene stop drawing when the camera rests.

## Android (Kotlin + Jetpack Compose)

Add `DebugOverlay()` inside `SceneView` or `ARSceneView`. Drag to orbit the chair, then let the camera settle.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProfiledScene() {
    SceneView(stage = SceneStage.Studio) {
        DebugOverlay()
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f)
        }
    }
}
```

From 4.88 the overlay counts content nodes, including children inside the model. Frame time is the interval between presented frames.
After 1.2 seconds without one it shows `idle` and sleeps until the next presentation. A live AR camera normally keeps drawing.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/debug-overlay.md)
