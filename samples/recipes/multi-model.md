# Recipe: Multi-Model Scene

**Intent:** "Display multiple 3D models in a single scene with different positions"

**Prompt:** "Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting."

**Demo:** `model-viewer`

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun MultiModelScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val chair = rememberModelInstance(modelLoader, "models/chair.glb")
    val table = rememberModelInstance(modelLoader, "models/table.glb")
    val lamp = rememberModelInstance(modelLoader, "models/lamp.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/studio_2k.hdr")
                ?: createEnvironment(environmentLoader)
        },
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
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.82.1/sceneview-web.js"></script>
<script>
  sceneview.createViewer("viewer").then(async (viewer) => {
    const table = await viewer.addModelNode("models/table.glb");
    const chair = await viewer.addModelNode("models/chair.glb");
    table.setPosition(0.5, 0, 0);
    chair.setPosition(-0.5, 0, 0);
    viewer.fitToModels();
  }).catch(console.error);
</script>
```

`viewer.loadModel(url)` suits a single model: it takes no position, and centers what it loads.

## Key Points

- Each `rememberModelInstance` loads asynchronously — handle `null` with `?.let`
- Use `position` to offset models in 3D space (units are meters)
- Use `scaleToUnits` to normalize models to consistent sizes
- All models share the same engine, loader, and environment
