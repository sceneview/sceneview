---
title: "3D Product Configurator on Android (Jetpack Compose)"
description: "Let people tap a part of a 3D model and choose its color in Jetpack Compose, with undo. Also finishes, glTF material variants, studio lighting and AR."
---

# How do I build a 3D product configurator on Android?

Load the product as a GLB file, give `ModelNode` an `onPartTap`, and set a color on the part it gives you. `hit.part` is the part under the finger, the seat and not the whole chair. `hit.part.setColor(color)` changes that part only, and `hit.part.reset()` gives it its own material back.

Add `io.github.sceneview:sceneview:{{ sceneview_version }}`. The light, the camera gestures and the cleanup of the model when the screen closes are included.

## Let people tap a part and choose its color

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberModelInstance

@Composable
fun ProductConfigurator() {
    var selected by remember { mutableStateOf<ModelPart?>(null) }

    Column {
        SceneView(modifier = Modifier.weight(1f), stage = SceneStage.Studio) {
            // Your own file: "models/chair.glb", in src/main/assets/models/.
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f, onPartTap = { hit -> selected = hit.part })
            }
        }
        Text(selected?.name ?: "Tap a part of the chair", Modifier.padding(16.dp))
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            swatches.forEach { color ->
                Box(Modifier.size(48.dp).background(color, CircleShape).clickable { selected?.setColor(color) })
            }
            Button(onClick = { selected?.reset() }) { Text("Undo") }
        }
    }
}

private val swatches = listOf(Color(0xFFEADBC0), Color(0xFF1F4E79), Color(0xFFB3261E), Color(0xFF2E7D32))
```

- **The chair stands in your screen.** With `stage = SceneStage.Studio`, your background shows behind it and a soft shadow lies under it. A scene that passes its own `environment`, lights or camera is not staged: it renders what you set.
- **A part is a piece of mesh with one material.** `part.name` is the name of its node in Blender, `part.materialName` the name of its material. To let people change the legs one by one, export four objects.
- **A color replaces the texture of the part.** To keep the grain of the wood under the color, call `setColor(color, keepTexture = true)`: the color then multiplies the texture, so it suits a light one.
- **The part is found on its triangles**, moved and animated as it is on screen. In a file compressed with Draco or meshopt, or above a million triangles, SceneView uses the box of each part, and `hit.isExact` is `false`.
- **Glass counts as a part.** The finger meets the glass of a watch before its dial. To reach what is behind, choose it by name: `val dial = hit.part.node.parts.find { it.name == "Watch Face" }`.
- **Without a tap**, `modelNode.parts` lists the parts, for a list or tabs of your own. With a crosshair, `collisionSystem.nearestPart(ray)` gives the same `hit`.

`onPartTap` came with SceneView 4.84. The recipe [Tap a part of a model](recipes/model-parts.md) has every detail of it.

## Change the finish of a part: metal, gloss, another material

`part.copyMaterialInstance()` gives the part a copy of its material, which you can change without touching the other parts:

```kotlin
import io.github.sceneview.material.setMetallicFactor
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.node.ModelPart

fun ModelPart.polishedMetal() {
    copyMaterialInstance().apply {
        setMetallicFactor(1f)
        setRoughnessFactor(0.15f)
    }
}
```

`part.setMaterialInstance(materialLoader.createColorInstance(Color.Gray, metallic = 1f))` gives it a material of yours. `reset()` undoes both.

The recipe [3D product configurator](recipes/product-configurator.md) puts it all in one screen: a watch whose parts take a color or an enamel, its four editions, and a reset. It is also the **Configurator** screen of the [Android demo app](https://sceneview.dev/open/?demo=product-configurator).

## Change every part of a material, from your own state

When a choice is about a material and not about a part, "oak or walnut" for all the wood, write the material by its name. This also works before 4.84:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.material.setMetallicFactor
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.math.Position
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberModelInstance

@Composable
fun WoodAndMetalConfigurator(paleOak: Boolean, brassHardware: Boolean) {
    var modelNode by remember { mutableStateOf<ModelNode?>(null) }

    LaunchedEffect(modelNode, paleOak, brassHardware) {
        modelNode?.materialInstances?.flatten()?.forEach { material ->
            when (material.name) {
                // The `else` values are the ones of the file, already linear: no toLinearSpace().
                "wood Brown" -> {
                    val tint = if (paleOak) colorOf(Color(0xFFEADBC0)).toLinearSpace()
                    else colorOf(0.14f, 0.07f, 0.01f)
                    material.setBaseColorFactor(tint)
                    material.setRoughnessFactor(if (paleOak) 0.25f else 1f)
                }

                "metal" -> {
                    val finish = if (brassHardware) colorOf(Color(0xFFE5C158)).toLinearSpace()
                    else colorOf(0.28f, 0.26f, 0.23f)
                    material.setBaseColorFactor(finish)
                    material.setMetallicFactor(1f)
                    material.setRoughnessFactor(if (brassHardware) 0.15f else 0.3f)
                }
            }
        }
    }

    SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1f,
                centerOrigin = Position(0f, -1f, 0f),
                apply = { modelNode = this },
            )
        }
    }
}
```

- **These setters take linear colors.** Write `colorOf(composeColor).toLinearSpace()`. A `baseColorFactor` read in the glTF file is already linear: `colorOf(r, g, b)`. `part.setColor(color)` does this for you.
- **To go back, write the values of the file.** In `SheenChair.glb`, `wood Brown` is `[0.14, 0.07, 0.01]` with a roughness of `1.0`, and `metal` is `[0.28, 0.26, 0.23]` with `0.3`.
- **The color multiplies the texture.** A pale tint on a neutral wood grain looks natural. A tint on a vivid texture, or on a fabric with `KHR_materials_sheen`, mixes the two colors: replace the texture with `setBaseColorMap(texture)`, or export variants.

## Switch the variants of the file, with studio light and a shadow

When the artist made the versions in the file (`KHR_materials_variants`; the Sheen Chair has `Mango Velvet` and `Peacock Velvet`), `instance.materialVariantNames` lists them, and `instance.applyMaterialVariant(index)` switches. Call `requestRender()` after it: the scene may be asleep.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

// rememberEnvironment(environmentLoader, url) is experimental.
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun VariantConfigurator(modelUrl: String, selectedVariant: String?) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    // Another modelUrl: the product on screen stays until the next one is loaded, then it is freed.
    val instance = rememberModelInstance(modelLoader, modelUrl)
    var modelNode by remember { mutableStateOf<ModelNode?>(null) }

    LaunchedEffect(instance, selectedVariant, modelNode) {
        val index = instance?.materialVariantNames?.indexOf(selectedVariant) ?: -1
        if (index >= 0) {
            instance?.applyMaterialVariant(index)
            modelNode?.requestRender()
        }
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        // Your own HDR or 360° photo, in src/main/assets/environments/. Until it is loaded, the built-in light.
        environment = rememberEnvironment(environmentLoader, "environments/studio_2k.hdr"),
    ) {
        ContactShadow(size = Size(1.6f, 0f, 1.6f), context = ContactShadowContext.TableTop)
        instance?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = 1f,
                centerOrigin = Position(0f, -1f, 0f),
                apply = { modelNode = this },
            )
        }
    }
}
```

A variant replaces the material of the parts it covers, and with it a color set on them. Apply the variant first, then the colors of the parts.

Do not wrap the scene in `key(modelUrl)`: the whole 3D surface would be built again, with an empty view between two products.

## Show the product in the room

Pass the same model to `AutoPlacementScene` and `AutoPlacementModel` ([AR placement](recipes/ar-tap-to-place.md)), and plan for the phones [without ARCore](recipes/ar-without-arcore.md).

## On the web (Alpha)

With `sceneview-web`, the same recoloring by material name runs in the browser, on Filament too:

```js
const viewer = await SceneView.modelViewer("stage", "https://sceneview.dev/models/platforms/SheenChair.glb", {
  studio: "light",
});
console.log(viewer.getMaterialNames());
viewer.setMaterial("wood Brown", { baseColor: "#EADBC0", roughness: 0.25 });
viewer.setMaterial("metal", { baseColor: "#E5C158", metallic: 1.0, roughness: 0.15 });
```

## See also

- [Tap a part of a model](recipes/model-parts.md): the shortest version, and what each call does
- [3D product configurator](recipes/product-configurator.md): colors, enamel, variants and reset in one screen
- [Product page](recipes/product-page.md): a 3D hero that turns as the page scrolls, and "View in your space"
- [Filament vs SceneView in Jetpack Compose](filament-jetpack-compose.md)
- [Web quickstart](quickstart-web.md)
