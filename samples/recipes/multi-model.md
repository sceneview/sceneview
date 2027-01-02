# Recipe: Multi-Model Scene

**Intent:** "Display multiple 3D models in a single scene with different positions"

**Prompt:** "Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting."

**Demo:** `model-viewer`

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.88 or later for loading models by path.

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library, along with Rivet Anne desk and Rivet arc floor lamp (Amazon.com, CC BY 4.0).

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position

@Composable
fun MultiModelScene() {
    val models = "https://sceneview.dev/models/platforms"
    SceneView(stage = SceneStage.Studio) {
        ModelNode("$models/SheenChair.glb", scaleToUnits = 0.8f, position = Position(x = -0.5f))
        ModelNode("$models/rivet_anne_desk.glb", scaleToUnits = 1f)
        ModelNode("$models/rivet_arc_floor_lamp.glb", scaleToUnits = 0.6f, position = Position(x = 0.5f, y = 0.5f))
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
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.89.0/sceneview-web.js"></script>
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

- Each `ModelNode(path)` owns its instance. Repeat the same URL for several copies with independent transforms and a shared download.
- Use `position` to offset models in 3D space (units are meters)
- Use `scaleToUnits` to normalize models to consistent sizes
- All models share the same engine, loader, and environment
