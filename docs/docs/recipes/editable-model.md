---
# Generated from samples/recipes/editable-model.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/editable-model.md
title: "Editable Model (Drag, Rotate, Scale)"
description: "Let the user drag, rotate, and scale a 3D model with gestures. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Editable Model (Drag, Rotate, Scale)

<div class="sv-recipe-lead" markdown="1">
<div class="sv-recipe-lead__meta" markdown="1">
Let the user drag, rotate, and scale a 3D model with gestures.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Camera & object controls](https://sceneview.dev/open/?demo=camera-gestures) in the Android demo app.

!!! example "Prompt for a coding agent"
    Show a 3D model in Jetpack Compose that the user can drag, rotate with two fingers, and pinch to scale, with visual editing feedback.
</div>
<figure class="sv-recipe-lead__media">
    <img class="sv-theme-light" src="/docs/assets/images/recipes/camera-gestures-light.webp" width="540" height="1170" decoding="async" alt="Camera and object controls screen on Android showing Sofa with Move mode and preset viewpoints">
    <img class="sv-theme-dark" src="/docs/assets/images/recipes/camera-gestures-dark.webp" width="540" height="1170" loading="lazy" decoding="async" alt="Camera and object controls screen on Android showing Sofa with Move mode and preset viewpoints">
<figcaption class="sv-shot-cap">Object transform gestures and camera preset framing captured from the Camera & Gestures demo.</figcaption>
</figure>
</div>

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun EditableModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    val floor = remember(materialLoader) { materialLoader.createColorInstance(Color.LightGray) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        // Looks down on the floor: a drag needs to see the surface it slides on.
        cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(0f, 1.5f, 3f)),
    ) {
        // A drag slides the model over the shape of its parent: here, the floor.
        PlaneNode(size = Size(x = 4f, z = 4f), materialInstance = floor) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    isEditable = true, // pinch to scale, two-finger twist to turn
                    apply = { isPositionEditable = true }, // one-finger drag, off by default
                )
            }
        }
    }
}
```

## Key Points

- `isEditable = true` turns on **pinch to scale** and **two-finger twist to rotate**
- **One-finger drag** needs two more things: `apply = { isPositionEditable = true }`, and a parent
  with a surface. The drag slides the node over the collision shape of its **parent** (`PlaneNode`,
  `CubeNode`…) and puts the node's origin under the finger. At the root of `SceneView { }` the
  node takes the drag and does not move
- In AR, the anchor takes the drag and follows the detected planes:
  `AnchorNode(anchor, apply = { isEditable = true }) { ModelNode(…) }`. Leave
  `isPositionEditable` off on the model inside it
- A touch that starts on an editable model never moves the camera; elsewhere the camera orbits
- To limit the gestures, set `editableScaleRange`, or return `false` from the node's `onMove`,
  `onRotate` or `onScale`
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
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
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

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/editable-model.md)
