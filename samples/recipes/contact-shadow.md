# Recipe: Contact Shadow (procedural, works on walls)

**Intent:** "Ground an object against a surface — including a wall — with a soft contact shadow, without a shadow-casting light aimed at that surface."

**Prompt:** "Display a wall-mounted 3D TV model in Jetpack Compose with a soft procedural contact shadow behind it on the wall."

**Demo:** `contact-shadow-preview`

A model without a shadow reads as floating. On a **floor**, `ShadowReceiverPlane` catches a
*real* cast shadow — but it needs a light pointing at the floor. Indoors that light comes from
the ceiling: it faces the floor and merely *grazes* a wall, so a TV mounted flat against a wall
casts essentially nothing onto it and still reads as floating.

`ContactShadow` sidesteps the light entirely. It draws its own elliptical gradient **in the
shader** — no shadow map, no light dependency, deterministic at any angle and any surface
orientation. It is the procedural equivalent of the per-context shadow textures Amazon "AR View"
bakes into its app, done in-shader so no texture ships. It lives in `sceneview` (not
`arsceneview`): nothing about it is AR-specific, and a plain 3D scene grounds a model the same way.

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun WallMountedTv() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val tv = rememberModelInstance(modelLoader, "models/tv.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        // Your wall-mounted model, placed at the wall pose.
        tv?.let { ModelNode(modelInstance = it, position = Position(x = 0f, y = 1.3f, z = -2.0f)) }

        // Procedural grounding pool: wide, faint haze pushed below the panel,
        // where a grazing ceiling light leaves a soft shadow on the wall.
        ContactShadow(
            size = Size(x = 2.4f, y = 1.6f, z = 0f),   // XY quad (z = 0) -> a WALL
            context = ContactShadowContext.Wall,
            normal = Direction(z = 1f),                // faces +Z, matching the XY quad
            position = Position(x = 0f, y = 1.3f, z = -1.99f),
        )
    }
}
```

**Pick the context, not the numbers.** `ContactShadowContext` carries the gradient shape for
each situation — you rarely tune anything by hand:

| Context | Shape | When |
|---|---|---|
| `Floor` | centered, dense, round | object resting on the floor (light faces the surface) |
| `Wall` | fainter, wider-than-tall, pushed *below* | flat-mounted TV / framed art / mirror (light grazes the surface) |
| `TableTop` | tight, crisp | small object close to a table or shelf |

`intensity` overrides the peak opacity if you need to; everything else follows the context.
When you need an explicit metric outline and fade width (for example, a circular foot or a wide
rectangular base), pass `footprint = ContactShadowFootprint(halfU, halfV, fade, cornerRadius)` —
the shader then evaluates that metric rounded-rectangle SDF in place of the context's UV ellipse,
and scaling the node scales the footprint with it without rebuilding the mesh.

**Match `size` to `normal` — the one real footgun.** `Plane` does **not** rotate its geometry to
match its `normal` parameter, so the quad's plane is decided by which `size` component is zero:

| Surface | `size` | Plane | `normal` |
|---|---|---|---|
| Floor / tabletop | `Size(x, 0f, z)` | XZ | `Direction(y = 1f)` |
| Wall | `Size(x, y, 0f)` | XY | `Direction(z = 1f)` |

The node lifts itself off the surface along `normal` (5 mm, to avoid z-fighting), so a mismatched
`size` / `normal` pair either z-fights with the wall or floats visibly off it. Size the quad
generously — the gradient fades out well before the edge.

## iOS (Swift + SwiftUI)

RealityKit has its **own** grounding shadow — a projected `GroundingShadowComponent`, toggled
with `ARSceneView(groundingShadows:)` (on by default for placed models):

```swift
ARSceneView(groundingShadows: true)   // projected grounding shadow, on by default
```

That is a different mechanism: a real *projected* shadow whose look still depends on the scene
lighting — **not** this procedural, light-independent, per-context pool. So the Android
`ContactShadow` API is **not mirrored on iOS yet**; use the native `groundingShadows` toggle there.

## When to use which

| Need | Use |
|---|---|
| A **real** shadow with correct light-driven shape on a **floor** | `ShadowReceiverPlane` — see [Ground Shadow Catcher](ground-shadow-catcher.md) |
| Grounding that survives **any** light direction — always on a **wall**, cheap deterministic fallback elsewhere | `ContactShadow` |

They compose: nothing stops a floor from catching a real shadow while a wall gets a procedural
one. The non-AR `ContactShadowPreviewDemo` (runs on any emulator, no ARCore) makes the value
visible: two identical unbranded ceramic vessels (and wall clocks in **Wall** mode) sit side by
side at the same height and distance across switchable **Floor**, **Table**, and **Wall** stages —
the left anchored by a deep contact shadow (`ContactShadowFootprint` on Floor/Table, and the
`ContactShadowContext.Wall` preset on Wall) while the right stays unshadowed. Dragging the inline
**Lift** bar or tapping the stage lifts and drops both models together so the shadow's spread,
drift, and touchdown lock can be felt directly.

> **Platform status.** `ContactShadow` is an Android API.
