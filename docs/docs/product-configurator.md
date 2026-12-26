---
description: Build a 3D product configurator in Android Jetpack Compose with SceneView (4.83.1 and later) — modify part colors, textures, metallic/roughness finishes, KHR_materials_variants, studio lighting, and AR placement.
---

# How do I build a 3D product configurator on Android?

Use `io.github.sceneview:sceneview:{{ sceneview_version }}` with glTF/GLB assets. Capture a reference to `ModelNode`, modify named entries in `modelNode.materialInstances` via typed PBR setters (`setBaseColorFactor`, `setMetallicFactor`, `setRoughnessFactor`, `setBaseColorMap`), or switch baked `KHR_materials_variants` with `applyMaterialVariant`.

SceneView already provides neutral studio IBL, a two-light key/fill rig, and Filament PBR Neutral tone mapping out of the box, and cleans up native `ModelInstance` allocations when Compose leaves composition.

## Change one part's color, metallic, and roughness (4.83.1 and later)

In **4.83.1 and later**, typed writers in `io.github.sceneview.material` (`setBaseColorFactor`, `setMetallicFactor`, `setRoughnessFactor`, `setBaseColorMap`) automatically schedule SceneView's next rendered frame without a manual `requestRender()` call:

```kotlin
// Gradle dependency:
// implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
fun ProductPartConfigurator(paleOak: Boolean, brassHardware: Boolean) {
    var modelNode by remember { mutableStateOf<ModelNode?>(null) }

    LaunchedEffect(modelNode, paleOak, brassHardware) {
        modelNode?.materialInstances?.flatten()?.forEach { material ->
            when (material.name) {
                "wood Brown" -> {
                    val tint = if (paleOak) Color(0xFFEADBC0) else Color(0xFFFFFFFF)
                    material.setBaseColorFactor(colorOf(tint).toLinearSpace())
                    material.setRoughnessFactor(if (paleOak) 0.25f else 0.70f)
                }

                "metal" -> {
                    val finish = if (brassHardware) Color(0xFFE5C158) else Color(0xFF444850)
                    material.setBaseColorFactor(colorOf(finish).toLinearSpace())
                    material.setMetallicFactor(1f)
                    material.setRoughnessFactor(if (brassHardware) 0.15f else 0.35f)
                }
            }
        }
    }

    SceneView(modifier = Modifier.fillMaxSize()) {
        rememberModelInstance(modelLoader, "models/SheenChair.glb")?.let { instance ->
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

### Important PBR rules for recoloring glTF models

- **Convert Compose `Color` to linear space:** glTF / Filament shaders multiply in linear RGB, so wrap every `Color` in `colorOf(composeColor).toLinearSpace()`.
- **`baseColorFactor` multiplies `baseColorMap`:** tinting a neutral wood grain (`#EADBC0`) keeps natural grain detail, whereas tinting an already vivid colored texture or a material using `KHR_materials_sheen` shifts the final color. For completely different fabrics or textures, swap the texture via `setBaseColorMap(texture)` or export `KHR_materials_variants`.
- **Inspect part meshes too:** if one material name is shared across multiple nodes, walk `modelNode.renderableNodes` and match `renderableNode.name`.

## Switch `KHR_materials_variants`, studio lighting, and `ContactShadow`

When artists author distinct finishes in Blender (`Oak`, `Walnut`, `Velvet Blue`), read `instance.materialVariantNames`, call `instance.applyMaterialVariant(index)`, and wake the frame with `modelNode?.requestRender()`. Wrap dynamic SKU loads in `key(modelUrl)` so the previous model's GPU resources are destroyed immediately:

```kotlin
@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun VariantStudioConfigurator(modelUrl: String, selectedVariant: String?) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val studioEnv = rememberHDREnvironment(environmentLoader, "environments/studio_2k.hdr")
        ?: rememberEnvironment(environmentLoader)

    key(modelUrl) {
        val instance = rememberModelInstance(modelLoader, modelUrl)
        var modelNode by remember { mutableStateOf<ModelNode?>(null) }

        LaunchedEffect(instance, selectedVariant, modelNode) {
            if (instance != null && selectedVariant != null) {
                val index = instance.materialVariantNames.indexOf(selectedVariant)
                if (index >= 0) {
                    instance.applyMaterialVariant(index)
                    modelNode?.requestRender()
                }
            }
        }

        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            environment = studioEnv,
        ) {
            ContactShadow(
                size = Size(1.6f, 0f, 1.6f),
                context = ContactShadowContext.TableTop,
            )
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
}
```

## Part selection limits in 4.83.1 and later

In **4.83.1 and later**, `onSingleTapConfirmed` identifies the tapped `ModelNode`, not an individual sub-mesh or primitive inside a single `.glb` file. Build part tabs, chips, or swatches in Compose UI keyed to your glTF material names (`modelNode.materialInstances`) or child `renderableNodes`.

## Web configurator API (Alpha)

With `sceneview-web`, reuse the same Filament PBR material parameters and lighting presets in the browser:

```js
const viewer = await SceneView.modelViewer("stage", "/models/SheenChair.glb", {
  studio: "light",
});
console.log(viewer.getMaterialNames());
viewer.setMaterial("wood Brown", { baseColor: "#EADBC0", roughness: 0.25 });
viewer.setMaterial("metal", { baseColor: "#E5C158", metallic: 1.0, roughness: 0.15 });
```

## See also

- [Product configurator answer page](https://sceneview.dev/product-configurator.html)
- [Commerce product page recipe](recipes/product-page.md)
- [Filament vs SceneView in Jetpack Compose](filament-jetpack-compose.md)
- [Web quickstart](quickstart-web.md)
