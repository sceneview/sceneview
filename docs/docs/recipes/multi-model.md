---
# Generated from samples/recipes/multi-model.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/multi-model.md
title: "Multi-Model Scene"
description: "Display multiple 3D models in a single scene with different positions. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Multi-Model Scene

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Display multiple 3D models in a single scene with different positions.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Model Viewer](https://sceneview.dev/open/?demo=model-viewer) in the Android demo app.

!!! example "Prompt for a coding agent"
    Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![An orange chair, a wooden desk and a floor lamp side by side in one scene](../assets/images/recipes/multi-model.webp){ width=640 height=480 }

Three GLB files in one `SceneView`.
{ .sv-shot-cap }

</div>
</div>

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library, along with Rivet Anne desk and Rivet arc floor lamp (Amazon.com, CC BY 4.0).

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun MultiModelScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val table = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/rivet_anne_desk.glb")
    val lamp = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/rivet_arc_floor_lamp.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        chair?.let {
            ModelNode(modelInstance = it, scaleToUnits = 0.8f, position = Position(x = -0.5f))
        }
        table?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f, position = Position(x = 0f))
        }
        lamp?.let {
            ModelNode(modelInstance = it, scaleToUnits = 0.6f, position = Position(x = 0.5f, y = 0.5f))
        }
    }
}
```

## Web (`sceneview-web`)

```html
<canvas id="viewer" style="width:100%;height:100vh;display:block"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@{{ filament_web_version }}/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@{{ sceneview_version }}/sceneview-web.js"></script>
<script>
  sceneview.createViewer("viewer").then(async (viewer) => {
    const table = await viewer.addModelNode("https://sceneview.dev/models/platforms/rivet_anne_desk.glb");
    const chair = await viewer.addModelNode("https://sceneview.dev/models/platforms/SheenChair.glb");
    table.setPosition(0.6, 0, 0);
    chair.setPosition(-0.7, 0, 0);
    viewer.fitToModels();
  }).catch(console.error);
</script>
```

`viewer.loadModel(url)` centers and frames a model automatically. For separate positions,
use `addModelNode` as above. From 4.86 both accept STL, OBJ and PLY meshes in millimeters.
For a chair drawn in centimeters, use `await viewer.addModelNode("/models/chair.obj", "cm")`.
The desk GLB stays in meters.

## Key Points

- Each `rememberModelInstance` loads asynchronously — handle `null` with `?.let`
- Use `position` to offset models in 3D space (units are meters)
- Use `scaleToUnits` to normalize models to consistent sizes
- All models share the same engine, loader, and environment

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/multi-model.md)
