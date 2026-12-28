# Recipe: Multi-Model Scene

**Intent:** "Display multiple 3D models in a single scene with different positions"

**Prompt:** "Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting."

**Demo:** `model-viewer`

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library, along with Rivet Anne desk and Rivet arc floor lamp (Amazon.com, CC BY 4.0).

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun MultiModelScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val table = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/rivet_anne_desk.glb")
    val lamp = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/rivet_arc_floor_lamp.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        chair?.let {
            ModelNode(modelInstance = it, scaleToUnits = 0.8f, position = Position(x = -0.5f))
        }
        table?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1.0f, position = Position(x = 0f))
        }
        lamp?.let {
            ModelNode(modelInstance = it, scaleToUnits = 0.6f, position = Position(x = 0.5f, y = 0.5f))
        }
    }
}
```

## iOS (SwiftUI)

```swift
@State private var chair: ModelNode?
@State private var table: ModelNode?
@State private var lamp: ModelNode?

SceneView { root in
    if let chair { root.addChild(chair.entity) }
    if let table { root.addChild(table.entity) }
    if let lamp { root.addChild(lamp.entity) }
}
.environment(.studio)
.cameraControls(.orbit)
.task {
    chair = try? await ModelNode.load("chair.usdz")
        .scaleToUnits(0.8)
        .position(.init(x: -0.5, y: 0, z: 0))
    table = try? await ModelNode.load("table.usdz")
        .scaleToUnits(1.0)
    lamp = try? await ModelNode.load("lamp.usdz")
        .scaleToUnits(0.6)
        .position(.init(x: 0.5, y: 0.5, z: 0))
}
```

## Web (`sceneview-web`)

```html
<canvas id="viewer" style="width:100%;height:100vh;display:block"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.85.0/sceneview-web.js"></script>
<script>
  sceneview.createViewer("viewer").then(async (viewer) => {
    const table = await viewer.addModelNode("https://sceneview.dev/models/platforms/rivet_anne_desk.glb");
    const chair = await viewer.addModelNode("https://sceneview.dev/models/platforms/SheenChair.glb");
    table.setPosition(0.6, 0, 0);
    chair.setPosition(-0.7, 0, 0);
    viewer.fitToModels();
  }).catch(console.error);
</script>
```

`viewer.loadModel(url)` centers and frames a model automatically. For separate positions,
use `addModelNode` as above. From 4.86 both accept STL, OBJ and PLY meshes in millimeters.
For a chair drawn in centimeters, use `await viewer.addModelNode("/models/chair.obj", "cm")`.
The desk GLB stays in meters.

## Key Points

- Each `rememberModelInstance` loads asynchronously — handle `null` with `?.let`
- Use `position` to offset models in 3D space (units are meters)
- Use `scaleToUnits` to normalize models to consistent sizes
- All models share the same engine, loader, and environment
