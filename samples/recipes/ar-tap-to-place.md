# Recipe: AR Placement (automatic)

**Intent:** "Place a 3D model on a real surface at its real size, without a tap"

**Prompt:** "Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it."

**Demo:** `ar-placement`

## Android (Kotlin + Jetpack Compose)

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARPlacement(modelUrl: String = AR_MODEL_URL) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, modelUrl)
    val state = rememberAutoPlacementState()

    // Detects a real surface, shows onboarding coaching, and places the model
    // at its authored size in meters with drag, twist-rotate, and pinch gestures.
    AutoPlacementScene(
        assetReady = model != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        model?.let { instance ->
            AutoPlacementModel(
                placement = placement,
                state = state,
                modelInstance = instance,
                size = PlacementSize.RealWorld,
            )
        }
    }
}

private const val AR_MODEL_URL = "https://sceneview.dev/models/platforms/SheenChair.glb"
```

## iOS (Swift + SwiftUI)

```swift
struct ARTapToPlace: View {
    @State private var model: ModelNode?

    var body: some View {
        ARSceneView(
            planeDetection: .horizontal,
            onTapOnPlane: { position, arView in
                guard let model else { return }
                let anchor = AnchorNode.world(position: position)
                anchor.add(model.entity)
                arView.scene.addAnchor(anchor.entity)
            }
        )
        .task {
            model = try? await ModelNode.load("models/chair.usdz")
                .scaleToUnits(0.5)
        }
    }
}
```

`AutoPlacementModel` starts all embedded animations on placement (its underlying ModelNode uses the default `autoAnimate = true`). For single-clip controls, use a custom anchored ModelNode.

## Key concepts

| Concept | Android | iOS |
|---|---|---|
| Placement container | `AutoPlacementScene`. For one object per tap, `ARSceneView`: see [tap to place](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/) | `ARSceneView { }` |
| Real-world sizing | `AutoPlacementModel(..., size = PlacementSize.RealWorld)` | Authored `.usdz` meters |
| Coaching & gestures | Built into `AutoPlacementScene` / `AutoPlacementModel` | `onTapOnPlane` callback |
| Custom manual AR | `ARSceneView { }` + `AnchorNode(anchor = a) { }` | `AnchorNode.world(position:)` |
| AR framework | ARCore | ARKit |
