# Recipe: AR Placement (automatic or by tap)

**Intent:** "Place a 3D model on a real surface at its real size, automatically or with a tap"

**Prompt:** "Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it."

**Demo:** `ar-placement`

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.88 or later for `AutoPlacementScene(fileLocation)`.

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ar.AutoPlacementScene

@Composable
fun ARPlacement(modelUrl: String = "https://sceneview.dev/models/platforms/SheenChair.glb") {
    AutoPlacementScene(modelUrl)
}
```

This places the chair at its authored size. Drag to move it, twist to rotate and pinch to scale.
A model over 10 m initially fits into 1 m. Pass `size = PlacementSize.RealWorld` to keep even that size.
Pass `size = PlacementSize.FitInto(0.5f)` for a half-meter preview. The camera can start while
the file loads. Placement waits for a model. A failed first load offers a retry. Change the URL
to replace a placed chair only after the new model loads. Pass `onState` by name for `Loading`, `Available` or `is AssetLoadState.Failed` with `error`.
Removing the scene cancels the request without a final callback, so clear any separate loading indicator.

Use the trailing block to add a child to the placed model. For example, `AutoPlacementScene(modelUrl) { Hotspot(Position(y = 0.45f), "Seat") }` attaches a note in the model's coordinates. Import `io.github.sceneview.math.Position`.

To observe or control placement separately, keep `val state = rememberAutoPlacementState()` and pass `state = state`.
For custom sessions or walls, use the [full placement API](https://sceneview.dev/docs/cheatsheet/#automatic-placement-recommended).

### One chair per tap (Android 4.88)

For a chair exactly where the user taps, keep an anchor per chair. A tap on an existing chair
blocks placement behind it. Use the same model once per anchor. SceneView shares the file and
creates separate instances. The demo uses automatic placement.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView

@Composable
fun PlaceChairsByTap() {
    val anchors = remember { mutableStateListOf<Anchor>() }
    ARSceneView(
        // A chair on a wall would stick out of it.
        planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
        onSessionFailure = { anchors.clear() },
        onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } },
    ) {
        anchors.forEach { anchor ->
            key(anchor) {
                AnchorNode(anchor) {
                    ModelNode("https://sceneview.dev/models/platforms/SheenChair.glb")
                }
            }
        }
    }
}
```

`hit.createAnchorOrNull()` is a member of `ARTap`. It only anchors a tracked plane within five
meters, inside its polygon. No anchor is created on a miss, a drag, a long press, a depth point
or when tracking is lost. Move the phone until dots cover the floor, then tap. The first chair
appears once its file is there (4 MB). For a wall, leave `planeFindingMode` out and read
[`hit.plane?.type`](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/).
For the ARCore hit and plane together, use `onPlaneTap = { hit, plane -> … }` and import
`io.github.sceneview.ar.arcore.createAnchorOrNull`. Enable placement before the user taps.
Switching it on during the double-tap delay only affects future taps.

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
| Placement container | `AutoPlacementScene`. For one object per tap, `ARSceneView(onTap = …)`. See [tap to place](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/) | `ARSceneView { }` |
| Real-world sizing | `AutoPlacementScene(modelUrl, size = PlacementSize.RealWorld)` | Authored `.usdz` meters |
| Coaching & gestures | Built into `AutoPlacementScene` / `AutoPlacementModel` | `onTapOnPlane` callback |
| Custom manual AR | `ARSceneView { }` + `AnchorNode(anchor = a) { }` | `AnchorNode.world(position:)` |
| AR framework | ARCore | ARKit |
