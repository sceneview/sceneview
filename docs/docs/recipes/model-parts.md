---
# Generated from samples/recipes/model-parts.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/model-parts.md
title: "Tap a Part of a Model"
description: "Tell which part of a 3D glTF model the user tapped, tint it, show its name and exact hit coordinates, and place a surface marker."
---

# Tap a Part of a Model

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">

Tell which part of a 3D glTF model the user tapped, tint it, show its name and exact hit coordinates, and place a surface marker.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Select objects](https://sceneview.dev/open/?demo=picking-collision) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose 3D viewer using SceneView that detects which part of a GLB model was tapped with `onPartTap`, tints that part with `setColor`, shows its name and exact 3D hit coordinates when `hit.isExact` is true, places a marker on the surface, and lets the user reset.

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
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import java.util.Locale

@Composable
fun TapModelPart() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = rememberModelLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    var selectedHit by remember { mutableStateOf<ModelPartHit?>(null) }
    var litPart by remember { mutableStateOf<ModelPart?>(null) }
    val markerMat = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF005BC1)) }
    DisposableEffect(markerMat) { onDispose { materialLoader.destroyMaterialInstance(markerMat) } }

    Box(Modifier.fillMaxSize()) {
        SceneView(Modifier.fillMaxSize(), engine = engine, materialLoader = materialLoader,
            modelLoader = modelLoader, renderInvalidator = renderInvalidator, stage = SceneStage.Studio,
            autoCenterContent = false) { // the marker goes where the finger met the model
            chair?.let {
                ModelNode(
                    modelInstance = it,
                    scaleToUnits = 1f,
                    onPartTap = { hit ->
                        if (litPart !== hit.part) litPart?.reset()
                        litPart = hit.part
                        hit.part.setColor(Color(0xFF005BC1))
                        selectedHit = hit
                        renderInvalidator.requestRender()
                    },
                )
            }
            selectedHit?.takeIf { it.isExact }?.let { hit ->
                TorusNode(
                    majorRadius = 0.045f,
                    minorRadius = 0.006f,
                    materialInstance = markerMat,
                    position = Position(hit.worldPosition.x, hit.worldPosition.y + 0.005f, hit.worldPosition.z),
                )
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val status = selectedHit?.let { hit ->
                val name = hit.part.name ?: hit.part.materialName ?: "Part"
                if (hit.isExact) {
                    val p = hit.worldPosition
                    String.format(Locale.US, "%s (%.2f, %.2f, %.2f)", name, p.x, p.y, p.z)
                } else {
                    name
                }
            } ?: "Tap any part"
            Surface(shape = MaterialTheme.shapes.small) {
                Text(status, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            if (selectedHit != null) {
                Button(onClick = {
                    litPart?.reset()
                    litPart = null
                    selectedHit = null
                    renderInvalidator.requestRender()
                }) { Text("Reset") }
            }
        }
    }
}
```

## Key Points

- `onPartTap = { hit -> }` gives the part drawn under the finger, `hit.part`, found on the triangles of
  the model where its node and its animation have them, and the point touched, `hit.worldPosition`.
  A tap beside the model, or on another node in front, calls nothing
- `hit.worldPosition` is in the world, `position` in the parent of the node. By default `SceneView`
  moves its content to center it, and the marker would move with it, 41 cm under the finger for this
  chair. With `autoCenterContent = false` the two are the same, and `SceneStage.Studio` frames the
  model where it stands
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

## See Also

- `docs/nodes.md` § `ModelNode` (`onPartTap`, `ModelPartHit`, `ModelPart`)
- `docs/recipes/product-page.md`

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-parts.md)
