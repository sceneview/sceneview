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
<div class="sv-recipe-lead__media" markdown="1">

![A cylinder, a cube and a sphere in the same blue-gray, with their shadows on a light floor](../assets/images/recipes/procedural-geometry.webp){ width=640 height=481 }

Three shapes and a floor, with no model file.
{ .sv-shot-cap }

</div>
</div>

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.88 or later. Start with `SphereNode(color = Color.Red)`. Animate the color or change its alpha freely. SceneView manages the material.
Omit subdivision counts to let spheres, cylinders, cones and tori adapt as the camera moves.
For a hexagonal post, use `CylinderNode(sideCount = 6, color = Color.Red)`.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

@Composable
fun ProceduralScene() {
    SceneView(Modifier.fillMaxSize()) {
        val steel = Color(0xFF607D8B)
        PlaneNode(
            size = Size(x = 4f, y = 0f, z = 4f),
            color = Color(0xFFCFD8DC), roughness = 0.8f,
            position = Position(y = -0.5f),
        )
        CubeNode(size = Size(0.5f), color = steel, metallic = 0.2f)
        SphereNode(radius = 0.3f, color = steel, metallic = 0.2f, position = Position(x = 1f))
        CylinderNode(radius = 0.2f, height = 0.8f, color = steel, metallic = 0.2f, position = Position(x = -1f))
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
| Material | `SphereNode(color = color)` |
| Mesh generation | Filament VertexBuffer |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/procedural-geometry.md)
