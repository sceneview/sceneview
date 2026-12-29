# Recipe: Ground Shadow Catcher (3D scene)

**Intent:** "Cast a shadow from a directional light in `SceneView` without showing a floor"

**Prompt:** "Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor."

**Demo:** `none`

For a soft shadow directly under a model, use `SceneView(stage = SceneStage.Studio)`.
This example casts the helmet's shadow to one side. Change `lightDirection` to move it.

## Android (Kotlin + Jetpack Compose)

Use SceneView 4.88 or later to keep the stage's background and framing with your own light.
The ground fits the helmet when it loads. It follows the lowest visible shadow caster
and fades out at the edges. Use `ShadowGround(position = Position(0f))` to anchor the floor
during a jump. Pass `size = Size(10f, 0f, 10f)` for a fixed span at the origin.
Place the model in `src/main/assets/models/helmet.glb`.

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun GroundShadowViewer() {
    val engine = rememberEngine()
    SceneView(
        modifier = Modifier.fillMaxSize().background(Color.White),
        engine = engine,
        // ShadowGround catches the light's shadow, so turn off the stage's contact shadow.
        stage = SceneStage(groundShadow = false),
        mainLightNode = rememberMainLightNode(engine) {
            lightDirection = Direction(-0.5f, -1f, -0.4f)
            intensity = 80_000f
        },
    ) {
        ShadowGround()
        rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1f,
                centerOrigin = Position(y = -1f), // Rest the base on the ground at y = 0.
            )
        }
    }
}
```

## iOS (Swift + SwiftUI)

RealityKit renders the contact shadow itself: there is no catcher geometry.
Attach a `GroundingShadowComponent` to the model (SceneViewSwift does this automatically for
placed models).

```swift
struct GroundShadowViewer: View {
    @State private var model: ModelNode?

    var body: some View {
        SceneView { root in
            if let model { root.addChild(model.entity) }
        }
        .cameraControls(.orbit)
        .environment(.studio)
        .task {
            model = try? await ModelNode.load("models/helmet.usdz")
            // RealityKit adds GroundingShadowComponent(castsShadow: true) — no catcher quad.
        }
    }
}
```

## Key concepts

| Concept | Android (Filament) | iOS (RealityKit) |
|---|---|---|
| Shadow surface | `ShadowGround()` receives the shadow and stays out of the camera fit | Automatic `GroundingShadowComponent` |
| Casting light | `rememberMainLightNode(engine)` creates a directional light that casts shadows | Scene environment light |
| Backdrop | `SceneStage(groundShadow = false)` shows the Compose background and frames the model | Native compositing |
