---
# Generated from samples/recipes/custom-geometry.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/custom-geometry.md
title: "Custom Geometry"
description: "Build a knotted ribbon from vertices and triangles and change its width as you drag. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Custom Geometry

Build a knotted ribbon from vertices and triangles and change its width as you drag.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Custom geometry](https://sceneview.dev/open/?demo=custom-geometry) in the Android demo app.

!!! example "Prompt for a coding agent"
    Draw a trefoil knot in Jetpack Compose with SceneView. Generate a ribbon mesh in Kotlin, give it smooth normals, and update its width with a slider without reloading the geometry.

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.86 or later for `rememberGeometry` and `GeometryNode` in the scene block.

Imagine wrapping a ribbon around a donut. It travels around the hole twice while winding around the tube three times. Drag the slider to widen the ribbon, then orbit to see where it crosses itself.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Position
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TrefoilRibbon() {
    val segments = 144
    var halfWidth by remember { mutableFloatStateOf(0.6f) }
    val vertices = remember(halfWidth) {
        (0 until segments).flatMap { i ->
            val t = 2f * PI.toFloat() * i / segments
            val radial = Position(cos(2f * t), sin(2f * t), 0f)
            listOf(-halfWidth, halfWidth).map { edge ->
                val angle = 3f * t + edge
                val normal = radial * cos(angle) + Position(z = sin(angle))
                Geometry.Vertex(position = radial * 0.36f + normal * 0.14f, normal = normal)
            }
        }
    }
    val indices = remember {
        (0 until segments).flatMap { i ->
            val a = 2 * i
            val b = 2 * ((i + 1) % segments)
            listOf(a, b, a + 1, a + 1, b, b + 1)
        }
    }

    Column(Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.weight(1f), stage = SceneStage.Studio) {
            val paint = remember(materialLoader) {
                materialLoader.createColorInstance(Color(0xFF1346D1)).apply { setDoubleSided(true) }
            }
            GeometryNode(geometry = rememberGeometry(vertices, indices), materialInstance = paint)
        }
        Slider(
            value = halfWidth, onValueChange = { halfWidth = it },
            valueRange = 0.1f..1.2f, modifier = Modifier.padding(16.dp),
        )
    }
}
```

## How the mesh changes

- Each step gives two vertices, one on each edge. Two triangles connect them to the next pair. The last pair wraps back to the first.
- The slider changes the angle from the center of the ribbon to each edge, in radians. A new vertex list with the same size and attributes lets `rememberGeometry` reuse its buffers. The indices stay fixed.
- `setDoubleSided(true)` shows the inside of the ribbon too. Without it, the side that turns away from the camera is not drawn.
- For a cube, sphere or cylinder, start with [built-in shapes](procedural-geometry.md).

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/custom-geometry.md)
