---
# Generated from samples/recipes/debug-overlay.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/debug-overlay.md
title: "Frame Rate and Node Count"
description: "Watch the frame rate as you add 3D objects and see when rendering goes idle. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Frame Rate and Node Count

Watch the frame rate as you add 3D objects and see when rendering goes idle.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Performance test](https://sceneview.dev/open/?demo=debug-overlay) in the Android demo app.

!!! example "Prompt for a coding agent"
    Show a live frame rate, frame time and sphere count over a SceneView in Jetpack Compose. Switch between 27 and 125 spheres and let the scene stop drawing when the camera rests.

## Android (Kotlin + Jetpack Compose)

Drag to orbit the block, switch to 125 spheres and orbit again. Lift your finger and watch the frame rate change to `idle` once the camera settles.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.utils.DebugOverlay
import io.github.sceneview.utils.rememberDebugStats

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun SphereBenchmark() {
    val stats = rememberDebugStats()
    var side by remember { mutableIntStateOf(3) }
    val count = side * side * side

    Box(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            stage = SceneStage.Studio,
            onFrame = { stats.onFrame(it, nodeCount = count) },
        ) {
            val blue = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF1346D1)) }
            val middle = (side - 1) / 2f
            repeat(count) { i ->
                val x = i % side - middle
                val y = i / side % side - middle
                val z = i / (side * side) - middle
                SphereNode(
                    radius = 0.42f / side,
                    position = Position(x, y, z) / side.toFloat(),
                    materialInstance = blue,
                )
            }
        }
        DebugOverlay(stats, Modifier.padding(16.dp))
        Button(
            onClick = { side = if (side == 3) 5 else 3 },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) { Text(if (side == 3) "Show 125 spheres" else "Show 27 spheres") }
    }
}
```

## Reading the numbers

- `onFrame` reports presented frames. `DebugOverlay` reads the stats four times a second as a sibling of the scene. The counter lets the renderer sleep between gestures.
- You supply `nodeCount`. Here it counts just the spheres. The frame time measures the interval between presented frames, including any wait for the next one.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/debug-overlay.md)
