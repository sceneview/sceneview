# Recipe: Editable Model (Drag, Rotate, Scale)

**Intent:** "Let the user drag, rotate, and scale a 3D model with gestures"

**Prompt:** "Show a 3D model in Jetpack Compose that the user can drag, rotate with two fingers, and pinch to scale, with visual editing feedback."

**Demo:** `camera-gestures`

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun EditableModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/chair.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/studio_2k.hdr")
                ?: createEnvironment(environmentLoader)
        },
    ) {
        model?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                // Enable gesture editing — drag, two-finger twist, and pinch scale
                isEditable = true,
            )
        }
    }
}
```

## iOS (SwiftUI)

```swift
@State private var model: ModelNode?

SceneView { root in
    if let model {
        root.addChild(model.entity)
    }
}
.environment(.studio)
.cameraControls(.orbit)
.task {
    model = try? await ModelNode.load("chair.usdz")
    model?.scaleToUnits(1.0)
    // Per-entity gestures (v4.2.0+) — the iOS equivalent of Android's isEditable:
    model?.entity
        .onDrag { translation in model?.position += translation }
        .onScale { factor in model?.scale *= SIMD3<Float>(repeating: factor) }
        .onRotate { angle in model?.rotation = simd_quatf(angle: angle, axis: [0, 1, 0]) }
}
```

## Key Points

- `isEditable = true` enables all gesture interactions on the node:
  - **Drag** (one finger) — translates the model in the camera plane
  - **Rotate** (two-finger twist) — rotates the model around its Y axis
  - **Scale** (pinch) — scales the model uniformly
- Camera orbit still works on empty areas of the viewport
- For AR scenes, use `isEditable = true` on `AnchorNode` children for real-world-aligned editing
- To limit gestures, configure `editableScaleRange` or handle `onGesture` callbacks
- `editableScaleRange` is a window on **absolute local scale** (default `0.1f..10.0f`),
  not a factor relative to the start scale — a model placed with `scaleToUnits` starts at
  a non-1 scale, so set the range around it: `editableScaleRange = scale.x * 0.5f..scale.x * 2f`

## Opt-in gesture feedback (Android)

Show live on-model feedback while the user manipulates the node — a selection ring, a
rotation ring with a signed angle readout shown only while twisting, a scale percentage badge that bounces at
`editableScaleRange` limits, and a contact shadow while dragging:

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.gesture.NodeEditingOverlay
import io.github.sceneview.gesture.rememberNodeEditingFeedback
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberView

@Composable
fun EditableModelWithOverlay() {
    val engine = rememberEngine()
    val view = rememberView(engine) // pass the SAME view to SceneView and NodeEditingOverlay
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/chair.glb")
    var modelNode by remember { mutableStateOf<ModelNodeImpl?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            view = view,
            modelLoader = modelLoader,
        ) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    isEditable = true,
                    apply = { modelNode = this },
                )
            }
        }
        modelNode?.let { node ->
            NodeEditingOverlay(
                state = rememberNodeEditingFeedback(node),
                view = view,
                modifier = Modifier.matchParentSize(),
                selected = true, // white ring, no badge, while no gesture is active
            )
        }
    }
}
```

Reading the gesture without the ready-made overlay: `rememberNodeEditingFeedback(node)`
exposes `activeKinds`, `yawDegrees` (full-turn safe — never read `node.rotation.y`, it
saturates at ±90°), `scalePercent`, `scaleLimit` / `scaleLimitHits` as Compose state; the
non-Compose hook is `node.addEditingListener(NodeEditingListener)`.
