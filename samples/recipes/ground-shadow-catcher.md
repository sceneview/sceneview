# Recipe: Ground Shadow Catcher (3D scene)

**Intent:** "Show a soft contact shadow under a model in a non-AR `SceneView`, without a visible floor"

**Prompt:** "Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor."

**Demo:** `none`

> **For one model in a screen, start with `SceneView(stage = SceneStage.Studio)`** (4.84): your background, a
> soft shadow and the framing, in one argument. From 4.88 it stays with your own light or camera. Use this
> recipe for a shadow with a direction.

A ground shadow makes a model read as *grounded* instead of floating in a void. In a 3D
scene you catch it with an **invisible flat quad** at the model's feet, rendered with a
shadow-only material — the quad writes just the shadow, never a visible surface.

> **An invisible catcher needs four settings**, the ones `arsceneview`'s
> `ShadowReceiverPlaneNode` uses for the AR case: it casts no shadow, it receives them, it is
> never culled, and its bounding box reaches the top of the model. A visible floor needs none of
> them: a plain `PlaneNode` receives shadows.

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Box as FilamentBox
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun GroundShadowViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")
    val shadowMaterial = remember(materialLoader) {
        // Shadow-only material from arsceneview: writes shadow without visible color.
        materialLoader.createInstance(materialLoader.createMaterial("materials/plane_renderer_shadow.filamat"))
    }

    SceneView(
        // Compose draws the background, and the shadow darkens it. The scene is see-through, on
        // a surface that also lets the app draw a label in front of the model.
        modifier = Modifier.fillMaxSize().background(Color.White),
        surfaceType = SurfaceType.TextureSurface,
        isOpaque = false,
        engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
    ) {
        model?.let { instance ->
            val he = instance.model.restPoseBoundingBox.halfExtent
            val planeSize = (maxOf(he[0], he[2]) * 6f).coerceAtLeast(1f)
            val halfHeight = he[1].coerceAtLeast(0.5f)

            LightNode(
                type = LightManager.Type.DIRECTIONAL,
                intensity = 80_000f,
                direction = Direction(-0.5f, -1f, -0.4f),
                apply = { castShadows(true) },
            )
            PlaneNode(
                size = Size(planeSize, 0f, planeSize), // XZ horizontal quad
                materialInstance = shadowMaterial,
                position = Position(0f, -he[1], 0f),
                apply = {
                    isShadowCaster = false
                    isShadowReceiver = true
                    setCulling(false)
                    axisAlignedBoundingBox = FilamentBox(0f, halfHeight, 0f, planeSize / 2f, halfHeight, planeSize / 2f)
                },
            )
            ModelNode(modelInstance = instance)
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
| Shadow surface | Invisible `PlaneNode` + shadow-only material | Automatic `GroundingShadowComponent` |
| Casting light | `LightNode(type = LightManager.Type.DIRECTIONAL, apply = { castShadows(true) })` | Scene environment light |
| Catcher settings | `isShadowCaster=false` · `isShadowReceiver=true` · `setCulling(false)` · a box up to the model's top | N/A (no catcher geometry) |
| Visible-through backdrop | `isOpaque = false`, with `surfaceType = SurfaceType.TextureSurface` if you draw in front of the scene | Native compositing |

> **Why the box matters.** Filament fits the shadow map to the bounds of what receives and casts
> shadows. The box of a flat quad has no height; a box from the floor to the model's top keeps the
> model inside that fit.
