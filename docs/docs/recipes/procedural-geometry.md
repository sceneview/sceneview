---
# Generated from samples/recipes/procedural-geometry.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/procedural-geometry.md
title: "Procedural Geometry"
description: "Create 3D shapes without any model files. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Procedural Geometry

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Create 3D shapes without any model files.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Built-in shapes](https://sceneview.dev/open/?demo=geometry) in the Android demo app.

!!! example "Prompt for a coding agent"
    Render a 3D cube, sphere, cylinder, and floor plane in a Jetpack Compose screen using procedural geometry and colored materials.
</div>
<figure class="sv-recipe-lead__media">
    <img src="/docs/assets/images/recipes/geometry-android-dark.webp" width="540" height="1152" decoding="async" alt="All seven Geometry Primitives rendered live on Android with shape filter pills">
<figcaption class="sv-shot-cap">All seven built-in primitives (Cube, Sphere, Cylinder, Cone, Torus, Capsule, Plane) sharing PBR materials.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

@Composable
fun ProceduralScene() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val shapeMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFF607D8B), metallic = 0.2f, roughness = 0.4f)
    }
    val floorMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color(0xFFCFD8DC), metallic = 0f, roughness = 0.8f)
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        materialLoader = materialLoader,
    ) {
        PlaneNode(
            size = Size(x = 4f, y = 0f, z = 4f),
            materialInstance = floorMaterial,
            position = Position(y = -0.5f),
        )
        CubeNode(size = Size(0.5f), materialInstance = shapeMaterial)
        SphereNode(radius = 0.3f, materialInstance = shapeMaterial, position = Position(x = 1f))
        CylinderNode(radius = 0.2f, height = 0.8f, materialInstance = shapeMaterial, position = Position(x = -1f))
    }
}
```

## Key concepts

| Concept | Android |
| --- | --- |
| Cube | `CubeNode(size = Size(0.5f))` |
| Sphere | `SphereNode(radius = 0.3f)` |
| Cylinder | `CylinderNode(radius, height)` |
| Plane | `PlaneNode(size = Size(x = 1f, z = 1f))` |
| Material | `materialLoader.createColorInstance(color)` |
| Mesh generation | Filament VertexBuffer |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/procedural-geometry.md)
