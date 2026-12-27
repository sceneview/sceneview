---
# Generated from samples/recipes/product-configurator.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/product-configurator.md
title: "3D Product Configurator"
description: "Build a 3D product configurator in Jetpack Compose: tap a part to change its color or finish, and switch the glTF variants."
---

# 3D Product Configurator

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Build a 3D product configurator in Jetpack Compose: tap a part to change its color or finish, and switch the glTF variants.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Configurator](https://sceneview.dev/open/?demo=product-configurator) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a 3D product configurator in Jetpack Compose with SceneView: load a hosted GLB model, let the user tap a part via ModelNode.onPartTap, customize its color, metallic roughness finish, or custom MaterialInstance, switch KHR_materials_variants editions, and reset parts safely.
</div>
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/product-configurator-android-light.webp" width="540" height="1200" decoding="async" alt="ChronographWatch.glb inside the Android Product Configurator demo with Case and Brushed Titanium material swatches">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/product-configurator-android-dark.webp" width="540" height="1200" loading="lazy" decoding="async" alt="ChronographWatch.glb inside the Android Product Configurator demo with Case and Brushed Titanium material swatches">
<figcaption class="sv-shot-cap">ChronographWatch.glb configured in real time via per-part material swatches, metallic finishes, and glTF editions.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.84 or later: `onPartTap`, `ModelPart`, and `ModelPartHit` do not exist before it.

Chronograph Watch by Darmstadt Graphics Group GmbH (Eric Chadwick), CC-BY 4.0, is loaded from the SceneView model library. There is no permission to add: the library declares `INTERNET`.

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalSceneViewApi::class, ExperimentalLayoutApi::class)
@Composable
fun ProductConfigurator() {
    val engine = rememberEngine()
    // Declare materialLoader before modelLoader / rememberModelInstance so Compose destroys
    // the model before materialLoader frees any custom MaterialInstance on exit.
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/ChronographWatch.glb",
    )
    // Built-in studio light; or pass a 360° photo / HDR URL: rememberEnvironment(environmentLoader, url).
    val environment = rememberEnvironment(environmentLoader)
    var watchNode by remember { mutableStateOf<ModelNode?>(null) }
    var selected by remember { mutableStateOf<ModelPart?>(null) }
    val customMaterials = remember(model) { mutableMapOf<ModelPart, MaterialInstance>() }

    fun resetPart(part: ModelPart) {
        part.reset() // Always unbind custom enamel from the renderable before destroying it.
        customMaterials.remove(part)?.let(materialLoader::destroyMaterialInstance)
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
                    onPartTap = { hit ->
                        // The glass is what the finger meets first: the dial is under it.
                        val dial = hit.part.node.parts.find { it.name == "Watch Face" }
                        if (hit.isExact) selected = if (hit.part.name == "Glass Face") dial else hit.part
                    },
                    apply = { if (watchNode !== this) watchNode = this },
                )
            }
        }
        Text(selected?.name ?: "Tap a part", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Button(onClick = {
                selected?.let { part ->
                    resetPart(part)
                    part.setColor(Color(0xFF1346D1))
                    part.copyMaterialInstance().apply {
                        setMetallicFactor(0.94f)
                        setRoughnessFactor(0.25f)
                    }
                }
            }) { Text("Cobalt") }
            Button(onClick = {
                selected?.let { part ->
                    resetPart(part)
                    val enamel = materialLoader.createColorInstance(
                        color = Color(0xFFD9AA4E),
                        metallic = 0.04f,
                        roughness = 0.09f,
                        reflectance = 0.85f,
                    )
                    part.setMaterialInstance(enamel)
                    customMaterials[part] = enamel
                }
            }) { Text("Enamel") }
            OutlinedButton(onClick = { selected?.let(::resetPart) }) { Text("Reset") }
        }
        val variants = model?.materialVariantNames?.toList().orEmpty()
        if (variants.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                variants.forEachIndexed { index, name ->
                    OutlinedButton(onClick = {
                        watchNode?.parts?.forEach(::resetPart)
                        model?.applyMaterialVariant(index)
                        watchNode?.requestRender()
                    }) { Text(name) }
                }
            }
        }
    }
}
```

## Key Points

- `onPartTap = { hit -> }` returns `hit.part`, `hit.worldPosition`, and `hit.isExact`; when `hit.isExact` is `false` the pick fell back to part bounding boxes (for example on a `Buffer` model without `modelLoader.keepPartTriangles = true`, a Draco/meshopt mesh, or past the 24 MB triangle cap), so checking `hit.isExact` avoids selecting an enclosing part like the watch case
- `part.setColor(color)` swaps albedo color while leaving sibling parts and other instances untouched; pass `keepTexture = true` to multiply and keep printed patterns
- `part.copyMaterialInstance()` clones only the selected primitive's glTF PBR material so `setMetallicFactor`, `setRoughnessFactor`, and `setClearCoatFactor` preserve normal maps (like carbon weave)
- Track custom `MaterialInstance`s per `ModelPart` and call `part.reset()` before destroying a replaced material or switching from a custom `createColorInstance` material back to `copyMaterialInstance()`; declare `rememberMaterialLoader` before `rememberModelInstance` so Compose tears down the model before freeing custom materials on exit
- `model.materialVariantNames` and `model.applyMaterialVariant(index)` replace the materials on every primitive covered by that `KHR_materials_variants` edition — reset per-part overrides first, then customize individual parts on the chosen edition
- `rememberEnvironment(environmentLoader)` provides neutral studio lighting with no extra files; pass any equirectangular 360° JPEG, PNG, WebP, or HDR URL to `rememberEnvironment(environmentLoader, url)` to light reflections off the main thread
- Reference demo: [`ProductConfiguratorDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ProductConfiguratorDemo.kt) (demo id `product-configurator`)

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-configurator.md)
