# Recipe: Ground Shadow Catcher (3D scene)

**Intent:** "Show a soft contact shadow under a model in a non-AR `SceneView`, without a visible floor"

**Prompt:** "Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor."

**Demo:** `none`

A ground shadow makes a model read as *grounded* instead of floating in a void. In a 3D
scene you catch it with an **invisible flat quad** at the model's feet, rendered with a
shadow-only material — the quad writes just the shadow, never a visible surface.

> ⚠️ **The flat-quad trap (#2620 / #2699).** A flat (zero-Y) shadow *receiver* is a known
> foot-gun on real Filament Level-2+ devices: the geometry-derived bounding box has a **zero
> Y half-extent**, and that degenerate volume crashes the cascaded-shadow-map build on-device
> the first frame a caster overlaps it. The FL1 SwiftShader emulator never exercises that
> path, so it passes emulator QA and only bites a real user. Harden every flat catcher with
> the four calls below — the same recipe `arsceneview`'s `ShadowReceiverPlaneNode` uses for
> the AR case.

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.google.android.filament.Box as FilamentBox
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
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
        modifier = Modifier.fillMaxSize(),
        engine = engine, modelLoader = modelLoader, materialLoader = materialLoader,
        isOpaque = false, // composite shadow over the background behind SceneView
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

RealityKit renders the contact shadow itself — no catcher geometry, and no flat-quad trap.
Attach a `GroundingShadowComponent` to the model (SceneViewSwift does this automatically for
placed models); there is nothing to harden.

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
| Flat-quad hardening | `isShadowCaster=false` · `isShadowReceiver=true` · `setCulling(false)` · non-degenerate AABB | N/A (no catcher geometry) |
| Visible-through backdrop | `isOpaque = false` | Native compositing |

> **Why the AABB matters.** Filament culls and focuses the shadow cascade from renderable
> bounds. A flat quad's auto-derived box is degenerate in Y; overriding it with a box that
> spans floor → model top keeps the cascade build valid on-device (#2620) *and* keeps the
> caster inside the receiver's shadow-focus region. `arsceneview`'s `ShadowReceiverPlaneNode`
> bakes this same recipe in for the AR case — this recipe is its non-AR equivalent (#2699).
