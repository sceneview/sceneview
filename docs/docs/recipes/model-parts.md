---
# Generated from samples/recipes/model-parts.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/model-parts.md
title: "Tap a Part of a Model (Color Configurator)"
description: "Tell which part of a 3D model was tapped, change its color or material, and undo. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Tap a Part of a Model (Color Configurator)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Tell which part of a 3D model was tapped, change its color or material, and undo.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Select objects](https://sceneview.dev/open/?demo=picking-collision) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a 3D product configurator in Jetpack Compose: the user taps a part of a GLB model, sees its name, picks a color for that part only, and can undo.

</div>
<div class="sv-recipe-lead__media" markdown="1">

![A chair whose fabric has turned blue while its wood keeps its color](../assets/images/recipes/model-parts-light.webp){ .sv-theme-light width=640 height=480 }![A chair whose fabric has turned blue while its wood keeps its color](../assets/images/recipes/model-parts-dark.webp){ .sv-theme-dark width=640 height=480 }

The fabric after a tap, tinted blue. The wood keeps its color.
{ .sv-shot-cap }

</div>
</div>

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.84 or later: `onPartTap` and `ModelPart` do not exist before it.

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberModelInstance

@Composable
fun ChairConfigurator() {
    var selected by remember { mutableStateOf<ModelPart?>(null) }

    Column {
        SceneView(modifier = Modifier.weight(1f), stage = SceneStage.Studio) {
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f, onPartTap = { selected = it.part })
            }
        }
        Text(selected?.name ?: "Tap a part of the chair")
        Row {
            Button(onClick = { selected?.setColor(Color.Red) }) { Text("Red") }
            Button(onClick = { selected?.setColor(Color.Blue) }) { Text("Blue") }
            Button(onClick = { selected?.reset() }) { Text("Undo") }
        }
    }
}
```

## Key Points

- `onPartTap = { hit -> }` gives the part drawn under the finger, `hit.part`, found on the triangles of
  the model where its node and its animation have them, and the point touched, `hit.worldPosition`.
  A tap beside the model, or on another node in front, calls nothing
- A part is one glTF mesh primitive: a piece of mesh with one material. `part.name` is the name of
  its glTF node, `part.materialName` the name of its material
- A change stays on that part: the parts that share its material and the other instances of the model
  keep theirs. `reset()` gives the model's material back
- `setColor(color)` replaces the base color texture. `setColor(color, keepTexture = true)` multiplies
  it instead, which keeps the pattern and only darkens it
- For anything else, change a copy of its material, which `reset()` destroys:
  `part.copyMaterialInstance().setRoughnessFactor(0.1f)`. Or give it another one:
  `part.setMaterialInstance(materialLoader.createColorInstance(Color.Gray, metallic = 1f))`
- Without a tap, `modelNode.parts` lists them all. To color every part drawn with one material:
  `node.parts.filter { it.materialName == part.materialName }.forEach { it.setColor(Color.Red) }`
- Setting `onPartTap` has the file of the model read again in the background, for its triangles: about
  1.3 MB of Java heap for 100,000. So does a tap with the other models it may be on, which can hide
  this one. A tap that comes first is answered once they are read, at most 2 seconds later. An app
  that asks for no part pays nothing
- A model compressed with Draco or meshopt, or of more than a million triangles, is told by the box of
  each part: exact enough for parts that stand apart, not for one part inside another. So is a model
  asked about once the others keep 24 MB of triangles
- A model created from a `Buffer` cannot be read again, and is told by its boxes too: set
  `modelLoader.keepPartTriangles = true` before creating it. The log says when this is needed
- From a gesture or a ray of your own, such as a crosshair: `collisionSystem.nearestPart(motionEvent)`
  or `nearestPart(ray)`, which return the same `hit`. They do not wait for the triangles, read once a ray
  first meets the model: until then `hit.isExact` is `false`, and the part is told by its box

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-parts.md)
