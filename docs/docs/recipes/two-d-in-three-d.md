---
# Generated from samples/recipes/two-d-in-three-d.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/two-d-in-three-d.md
title: "Interactive Compose UI in 3D"
description: "Switch a sphere's material by tapping a Compose button in the 3D scene. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Interactive Compose UI in 3D

Switch a sphere's material by tapping a Compose button in the 3D scene.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Panels & media](https://sceneview.dev/open/?demo=two-d-in-three-d) in the Android demo app.

!!! example "Prompt for a coding agent"
    Use SceneView and Jetpack Compose to place a button above a 3D sphere, inside the scene. Tap the button to switch the sphere between blue and gold and drag to orbit.

## Android (Kotlin + Jetpack Compose)

The button lives in the scene. Orbit and it turns with the sphere. Tap it to change the finish.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberViewNodeManager

@Composable
fun FinishPicker() {
    val windowManager = rememberViewNodeManager()
    val density = LocalDensity.current.density
    val colors = MaterialTheme.colorScheme
    var golden by remember { mutableStateOf(false) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        viewNodeWindowManager = windowManager,
        stage = SceneStage.Studio,
    ) {
        val blue = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF1346D1)) }
        val gold = remember(materialLoader) {
            materialLoader.createColorInstance(Color(0xFFFFB443), metallic = 0.8f)
        }
        SphereNode(radius = 0.32f, materialInstance = if (golden) gold else blue)
        ViewNode(
            windowManager = windowManager,
            unlit = true,
            position = Position(y = 0.55f),
            scale = Scale(1f / density),
        ) {
            MaterialTheme(colorScheme = colors) {
                Button(onClick = { golden = !golden }, modifier = Modifier.size(160.dp, 56.dp)) {
                    Text(if (golden) "Use blue" else "Use gold")
                }
            }
        }
    }
}
```

## How the button works

- Give `SceneView` and `ViewNode` the same window manager. The node draws Compose in a separate window, so pass the screen's colors into it. `unlit` keeps the scene lights from tinting the button.
- At scale 1, 250 pixels span one meter. Dividing by the display density keeps the 160 dp button 0.64 meters wide on every screen.
- `ViewNode` forwards taps to the button. No tap coordinates to convert.
- To keep the button facing you, create `val camera = rememberCameraNode(engine)`, pass it to `SceneView` as `cameraNode` and to `ViewNode` as `cameraPositionProvider = { camera.worldPosition }`. The scene then has your camera instead of the stage.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/two-d-in-three-d.md)
