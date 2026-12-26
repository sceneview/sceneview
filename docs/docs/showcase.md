---
description: "Why SceneView for 3D and AR on Android: composable nodes, Filament rendering, ARCore integration and AI tooling, with the code for a model viewer and AR placement."
---

# Why SceneView

SceneView is an open-source Compose-native 3D and AR library for Kotlin.
It delivers Filament's physically-based rendering and ARCore's full AR capabilities through
a declarative API that developers already understand. Android (Jetpack Compose), Android TV, web, and Compose Multiplatform desktop are maintained. Android is Stable; Android TV, web and desktop are Alpha.

---

## The pitch in 10 seconds

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    stage = SceneStage.Studio,
) {
    helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 1.0f, autoAnimate = true) }
}
```

That's a complete 3D viewer: the model loads, stands in your screen on a soft shadow, and orbits,
zooms and pans under your fingers. Same Kotlin you write every day.

---

## What makes SceneView different

### Compose-native — not a wrapper

SceneView's scene graph **is** the Compose tree. The Compose runtime owns it.

- `if/else` controls whether nodes exist
- `State<T>` drives animations, positions, visibility
- `LaunchedEffect` and `DisposableEffect` work inside scenes
- Nesting nodes = nesting `Column { Row { Text() } }`

### Zero boilerplate lifecycle

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val model = rememberModelInstance(modelLoader, "models/product.glb")
// All resources destroyed automatically when composable leaves the tree
```

No `onPause`/`onResume` dance. No `destroy()` calls. No leaked Filament objects.

### Thread safety by default

Filament requires all JNI calls on the main thread. `rememberModelInstance` handles the
IO-to-main-thread transition automatically. You never think about it.

### Gesture handling built in

`ModelNode` supports pinch-to-scale and two-finger-rotate when `isEditable = true` (plus drag-to-move over the surface of its parent node with `apply = { isPositionEditable = true }`).
The camera orbits on drag, zooms on pinch and pans with two fingers by default, with no code.
Pass `cameraManipulator = rememberCameraManipulator(…)` only to change its settings, or `null` to turn it off.

### Multi-platform trajectory

Android, Android TV, web and the Compose Multiplatform desktop viewer (`sceneview-compose`)
are maintained; Android XR is an opt-in preview (hand and face tracking), outside the supported platforms. SceneViewSwift (iOS, macOS,
visionOS), Flutter and React Native are end of life at 4.68.0, with no new releases.

### AI-assisted development

SceneView ships with an MCP server (`sceneview-mcp`) and a machine-readable
[API reference](https://sceneview.dev/llms-full.txt). Assistants that use them work from the current API, and the server's
`validate_code` tool flags outdated patterns before you run the code.

---

## Composable node types

| Category | Nodes |
|---|---|
| **Models** | `ModelNode` — glTF/GLB with animations, gestures, scaling |
| **Geometry** | `CubeNode`, `SphereNode`, `CylinderNode`, `PlaneNode` — no asset files needed |
| **Lighting** | `LightNode` (sun, point, spot, directional), `DynamicSkyNode`, `ReflectionProbeNode` |
| **Atmosphere** | `FogNode` — distance/height fog driven by Compose state |
| **Media** | `ImageNode`, `VideoNode` (with chromakey), `ViewNode` (any Composable in 3D) |
| **Text** | `TextNode`, `BillboardNode` — camera-facing labels and UI callouts |
| **Drawing** | `TubeNode` — routes, measurements, finger drawing, animated paths |
| **Physics** | `PhysicsNode` — rigid body simulation, collision, gravity |
| **AR** | `AnchorNode`, `HitResultNode`, `AugmentedImageNode`, `AugmentedFaceNode`, `CloudAnchorNode`, `StreetscapeGeometryNode` |
| **Structure** | `Node` (grouping/pivots), `SecondaryCamera`, `MeshNode` |

---

## Production rendering — Google Filament

Built on [Filament](https://github.com/google/filament), Google's open-source
physically-based rendering engine.

- Physically-based rendering (PBR) with metallic/roughness workflow
- HDR environment lighting (IBL) from `.hdr` and `.ktx` files
- Dynamic shadows, reflections, ambient occlusion
- Post-processing: bloom, depth-of-field, SSAO, fog

---

## Full ARCore integration

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val sofa = rememberModelInstance(modelLoader, "models/sofa.glb")
var anchor by remember { mutableStateOf<Anchor?>(null) }

ARSceneView(
    engine = engine,
    modelLoader = modelLoader,
    planeRenderer = true,
    onSessionUpdated = { _, frame ->
        if (anchor == null) { // place once on the first floor plane, then keep that anchor
            anchor = frame.getUpdatedPlanes()
                .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                ?.let { it.createAnchorOrNull(it.centerPose) }
        }
    }
) {
    anchor?.let { a ->
        AnchorNode(anchor = a) {
            sofa?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
        }
    }
}
```

- Plane detection (horizontal + vertical) with persistent mesh rendering
- Image detection and tracking (`AugmentedImageNode`)
- Face mesh tracking and augmentation (`AugmentedFaceNode`)
- Cloud anchors for cross-device persistence (`CloudAnchorNode`)
- Environmental HDR — real-world light estimation
- Streetscape geometry — city-scale 3D building meshes
- Geospatial API support — place content at lat/long coordinates

---

## Real-world use cases

### E-commerce: a product viewer

Replace a static `Image()` with a `SceneView {}` on your product detail page:

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)

SceneView(
    modifier = Modifier.fillMaxWidth().height(300.dp),
    engine = engine,
    modelLoader = modelLoader,
    stage = SceneStage.Studio,
) {
    rememberModelInstance(modelLoader, "models/shoe.glb")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f)
    }
}
```

### Furniture & interior design

Let customers see how a sofa looks in their living room. Tap to place, pinch to resize,
rotate with two fingers. Compose UI floats alongside via `ViewNode`.

### Education & training

Interactive 3D anatomy models, molecular structures, mechanical assemblies — controlled
by standard Compose sliders, buttons, and state.

### Data visualization

3D bar charts, globes, network graphs. The data is Compose `State` — update it and
the visualization updates with it.

### Social & communication

`AugmentedFaceNode` for face filters and effects. Apply materials to the face mesh,
attach 3D objects to landmarks. Front-camera AR.

---

## At a glance

| Metric | Value |
|---|---|
| **Rendering** | Google Filament — PBR |
| **AR backend** | ARCore |
| **Platforms** | Android (stable); Android TV, web and desktop (alpha) |
| **Setup** | 1 Gradle line, 0 XML |
| **Model viewer** | 6 lines of Kotlin (above) |
| **AR placement** | About 20 lines of Kotlin (above) |
| **License** | Apache 2.0 |
