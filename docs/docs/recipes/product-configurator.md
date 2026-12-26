---
# Generated from samples/recipes/product-configurator.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/product-configurator.md
title: "3D Product Configurator"
description: "Build a 3D product configurator in Jetpack Compose where tapping a part changes its color or material finish and a 360 image lights the model. A complete Jetpack Compose sample for SceneView {{ sceneview_version }}, imports included."
---

# 3D Product Configurator

Build a 3D product configurator in Jetpack Compose where tapping a part changes its color or material finish and a 360 image lights the model.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Product Configurator](https://sceneview.dev/open/?demo=product-configurator) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a 3D product configurator in Jetpack Compose with SceneView: light a GLB model with a 360 environment image, distinguish a tapped part via ModelNode.onPartTap, customize its color, metallic roughness finish, or material instance, switch KHR_materials_variants editions, and reset parts.

## Android (Kotlin + Jetpack Compose)

Chronograph Watch by Darmstadt Graphics Group GmbH (Eric Chadwick), CC-BY 4.0, is configured per part with `onPartTap`, `copyMaterialInstance`, `setMaterialInstance`, and `reset`, and lit by a 360° image via `rememberEnvironment`.

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.android.filament.MaterialInstance
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.material.setMetallicFactor
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProductConfigurator() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val model = rememberModelInstance(modelLoader, "models/khronos_chronograph_watch.glb")
    // Light the product with an equirectangular 360 photo (JPEG/PNG/WebP) or HDR studio map.
    val environment = rememberEnvironment(environmentLoader, "environments/studio_showroom_light_2k.hdr")
    var selected by remember { mutableStateOf<ModelPart?>(null) }
    var customMaterial by remember { mutableStateOf<MaterialInstance?>(null) }

    DisposableEffect(materialLoader) {
        onDispose { customMaterial?.let(materialLoader::destroyMaterialInstance) }
    }

    Column(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            environmentLoader = environmentLoader,
            environment = environment,
        ) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1f,
                    onPartTap = { part, _ -> selected = part },
                )
            }
        }
        Text(selected?.name ?: "Tap a part", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                selected?.let { part ->
                    part.setColor(Color(0xFF1346D1))
                    part.copyMaterialInstance().apply {
                        setMetallicFactor(0.94f)
                        setRoughnessFactor(0.25f)
                    }
                }
            }) { Text("Brushed Cobalt") }
            Button(onClick = {
                selected?.let { part ->
                    val enamel = materialLoader.createColorInstance(
                        color = Color(0xFFD9AA4E),
                        metallic = 0.04f,
                        roughness = 0.09f,
                        reflectance = 0.85f,
                    )
                    part.setMaterialInstance(enamel)
                    customMaterial?.let(materialLoader::destroyMaterialInstance)
                    customMaterial = enamel
                }
            }) { Text("Gold Enamel") }
            Button(onClick = {
                selected?.reset()
                customMaterial?.let(materialLoader::destroyMaterialInstance)
                customMaterial = null
            }) { Text("Reset") }
        }
    }
}
```

## Key Points

- `onPartTap = { part, worldPosition -> }` returns the exact `ModelPart` (one glTF primitive) and 3D hit position under the finger so UI selection state stays synced with 3D picking
- `part.setColor(color)` swaps albedo color while leaving sibling parts and other instances untouched; pass `keepTexture = true` to multiply and keep printed patterns
- `part.copyMaterialInstance()` clones only the selected primitive's glTF PBR material so `setMetallicFactor`, `setRoughnessFactor`, and `setClearCoatFactor` preserve normal maps (like carbon weave)
- `part.setMaterialInstance(...)` swaps in a custom Filament `MaterialInstance` (for example from `materialLoader.createColorInstance(...)`), while `part.reset()` restores the original material and frees copies
- `model.materialVariantNames` and `model.applyMaterialVariant(index)` apply full authored `KHR_materials_variants` editions on top of per-part editing
- `rememberEnvironment(environmentLoader, url)` accepts any equirectangular 360° JPEG, PNG, WebP, or HDR studio map and loads reflections off the main thread
- Reference demo: [`ProductConfiguratorDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ProductConfiguratorDemo.kt) (demo id `product-configurator`)

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-configurator.md)
