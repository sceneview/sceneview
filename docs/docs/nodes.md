---
title: SceneView nodes reference — ModelNode, AnchorNode, LightNode and every node composable
description: "Every node composable of SceneView and ARSceneView on Android: what it is, its parameters, a copy-paste example and the traps around lifecycle, recomposition and threading."
---

# SceneView nodes — complete reference

A scannable, AI-first reference for every node type exposed by `SceneView` and `ARSceneView` on Android. Each section answers four questions:

1. **What is it?** — one line
2. **Signature** — the composable parameters (source of truth: `SceneScope.kt` / `ARSceneScope.kt`)
3. **Copy-paste example** — a complete, runnable snippet
4. **Gotchas** — lifecycle, recomposition, threading traps

All examples assume you are inside a `SceneView { … }` or `ARSceneView { … }` block (for AR nodes). Import the `io.github.sceneview.*` / `io.github.sceneview.ar.*` packages as needed.

Artifact versions: `io.github.sceneview:sceneview:4.76.0` and `io.github.sceneview:arsceneview:4.76.0`.

---

## Table of contents

**Scene composables**

- [SceneView](#sceneview) — the entry-point composable
- [ARSceneView](#arsceneview) — the AR entry point

**Common lifecycle / helpers**

- [Threading rule — Filament JNI is main-thread only](#threading-rule)
- [Loading models: `rememberModelInstance`](#remembermodelinstance)
- [Creating materials: `materialLoader.*`](#materialloader)
- [Recomposition model: component-keyed transforms (`DisposableEffect`) + diffed props (`SideEffect`)](#recomposition-model)

**Standard nodes**

- [ModelNode](#modelnode) — glTF/GLB models with animations
- [LightNode](#lightnode) — directional, point, spot, sun
- [SecondaryCamera](#secondarycamera-formerly-cameranode) — secondary cameras (PiP, CCTV, etc.); formerly `CameraNode`
- [ViewNode](#viewnode) — Compose UI on a 3D plane

**Procedural geometry**

- [CubeNode](#cubenode) — box
- [SphereNode](#spherenode) — sphere
- [CylinderNode](#cylindernode) — cylinder
- [PlaneNode](#planenode) — quad / plane
- [LineNode](#linenode) — line segment
- [PathNode](#pathnode) — polyline
- [Tube / TubeNode](#tube-tubenode) — visible strokes, per-point radii and round caps
- [GeometryNode](#geometrynode) — caller-built geometry with live bounds
- [MeshNode](#meshnode) — custom triangle mesh

**Content nodes**

- [TextNode](#textnode) — camera-facing text label
- [ImageNode](#imagenode) — textured quad
- [VideoNode](#videonode) — video texture
- [BillboardNode](#billboardnode) — always-face-camera
- [ReflectionProbeNode](#reflectionprobenode) — local reflections

**AR-only nodes**

- [AnchorNode](#anchornode) — ARCore anchor
- [PoseNode](#posenode) — raw `Pose`
- [HitResultNode](#hitresultnode) — follow hit test
- [AugmentedImageNode](#augmentedimagenode) — track a detected image
- [AugmentedFaceNode](#augmentedfacenode) — face tracking
- [CloudAnchorNode](#cloudanchornode) — host/resolve cloud anchors
- [StreetscapeGeometryNode](#streetscapegeometrynode) — Geospatial building meshes

**Composition & state**

- [Nesting and coordinate spaces](#nesting-and-coordinate-spaces)
- [Changing node parameters reactively](#reactive-params)
- [Destroying nodes — it is automatic](#auto-destroy)
- [Editing imperatively with `apply { … }`](#imperative-apply)
- [Common mistakes](#common-mistakes)

---

## SceneView

`SceneView` is the Composable that hosts a Filament scene. All other node composables are declared inside its trailing content block. (`Scene { }` is the pre-v3.6 name and still works as a `@Deprecated` alias.)

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val materialLoader = rememberMaterialLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    viewNodeWindowManager = rememberViewNodeManager(), // only needed if you use ViewNode
    cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 0f, 4f)
    },
    mainLightNode = rememberMainLightNode(engine),
    environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment("environments/studio_small.hdr")
            ?: createEnvironment(environmentLoader)
    }
) {
    // ─ nodes go here ─
    rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
        ModelNode(modelInstance = instance, scaleToUnits = 1f)
    }
}
```

**Gotchas**

- All heavy resources (`Engine`, `ModelLoader`, `MaterialLoader`) are **expensive** and must be `remember`'d across recompositions. Always use the `rememberXxx` helpers.
- `cameraNode` needs a start position — if you forget it, the camera is at the origin looking straight down and you see nothing.
- `mainLightNode` defaults to a sensible directional light; if you pass `null`, you'll only see anything with unlit materials.
- `viewNodeWindowManager` is **required** if and only if you use [`ViewNode`](#viewnode). Without it, `ViewNode` renders a black rectangle.

---

## ARSceneView

Same idea as `SceneView`, but backed by ARCore. Adds camera feed, trackables, session lifecycle, and the AR-only node composables. (`ARScene { }` is the pre-v3.6 name and still works as a `@Deprecated` alias.)

```kotlin
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    viewNodeWindowManager = rememberViewNodeManager(),
    sessionConfiguration = { session, config ->
        config.depthMode =
            if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                Config.DepthMode.AUTOMATIC
            else
                Config.DepthMode.DISABLED
        config.instantPlacementMode = Config.InstantPlacementMode.DISABLED
        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
    },
    onSessionUpdated = { session, frame ->
        // fires every frame with the latest Frame
    }
) {
    HitResultNode(xPx = centerX, yPx = centerY) {
        CubeNode(size = Float3(0.1f))
    }
}
```

---

## Threading rule

**Filament JNI calls must run on the Android main thread.** This includes:

- `modelLoader.createModel*`
- `materialLoader.create*`
- anything that touches `Engine`, `Scene`, `View`, `Renderer`, or a `*Node`

Violating this rule causes silent crashes (SIGSEGV in `libfilament.so`) or opaque "invalid engine" errors.

### Safe patterns

- **In composables** → `rememberModelInstance(...)` / `rememberMaterialLoader(...)`. These are main-thread by construction.
- **In imperative code** → `modelLoader.loadModelInstanceAsync(...) { instance -> /* callback on main */ }`.
- **In a coroutine** → wrap with `withContext(Dispatchers.Main) { ... }` — don't call Filament from `Dispatchers.IO`.

---

## rememberModelInstance

```kotlin
val instance = rememberModelInstance(modelLoader, "models/helmet.glb")
instance?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
```

- Returns `null` while the first load is in progress — **always handle the null case**.
- Triggers recomposition when ready.
- When the location changes, the *previous* instance is returned until the new one is ready (`produceState` retains its last value), so a `null`-based loading state does not fire during a switch. Wrap the call in `key(location) { rememberModelInstance(...) }` to observe `null` during the switch ([#3900](https://github.com/sceneview/sceneview/issues/3900)).
- Automatically disposed when the composable leaves the tree.
- File path is relative to `src/main/assets/`.
- For remote URLs (or `file://` / `content://`), use `rememberModelInstance(modelLoader, fileLocation = "https://…")`. A positional location with a scheme is routed to the same overload.

---

## materialLoader

```kotlin
val redMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(Color(1f, 0f, 0f, 1f))
}
CubeNode(materialInstance = redMaterial)
```

Common factory methods on `MaterialLoader`:

| Method | Purpose |
|---|---|
| `createColorInstance(color, metallic, roughness, reflectance)` | Solid PBR color |
| `createColorInstance(color, unlit = true)` | Unlit flat color (no lighting needed) |
| `createTextureInstance(texture, ...)` | Textured PBR material |
| `createImageInstance(texture, sampler)` | Unlit image on a quad |
| `createVideoInstance(texture, chromaKeyColor?)` | Video texture, optional chroma key |

**Gotcha:** material instances are owned by the `MaterialLoader` and destroyed when the composable tree disposes. Don't cache them across `Scene` recompositions — use `remember(materialLoader)`.

---

## Recomposition model

All node composables share the same skeleton — a `remember`'d node impl, effects that
push declarative params to that runtime node, and `NodeLifecycle` to attach/dispose.

**Every node composable** pushes each transform component (`position` / `rotation` /
`scale`) through a **component-keyed `DisposableEffect`**, so a component is re-applied
to the runtime node **only when its declared value actually changes**:

```kotlin
val node = remember(engine, /* stable id */) {
    // Constructor — runs ONCE per unique id. Heavy work goes here.
    NodeImpl(engine = engine, /* initial params */).apply { /* apply block */ }
}
// Keyed on the scalar components: the body re-runs ONLY when a declared component changes.
DisposableEffect(node, position.x, position.y, position.z) {
    node.position = position; onDispose {}
}
DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
    node.rotation = rotation; onDispose {}
}
// … scale, isVisible, isEditable keyed the same way
NodeLifecycle(node, content) // attaches to scene + disposes on leave
```

Because the effect body runs only when a declared component changes, a **bare** recomposition
(one where `rotation` never changed) never re-applies the declared value — so a rotation a
gesture (`NodeGestureDelegate`) or a frame-loop driver (physics, animation, camera-follow) wrote
directly on the runtime node **survives** the recomposition. Reverting this back to an unkeyed
`SideEffect` reintroduces [#2639](https://github.com/sceneview/sceneview/issues/2639) (a
gesture-rotated model snapping back to its declared rotation) — the geometry/media nodes
(`CubeNode`, `CylinderNode`, `ConeNode`, `TorusNode`, `CapsuleNode`, `PlaneNode`, `ImageNode`,
`BillboardNode`, `TextNode`, `VideoNode`, `LineNode`, `PathNode`, `ShapeNode`, plus `LightNode`'s
position) carried exactly that unkeyed idiom until
[#2653](https://github.com/sceneview/sceneview/issues/2653) migrated them. The keys are the
individual scalar components, not the `Float3` wrapper.

**Non-transform parameters** still flow through an unkeyed `SideEffect`, which is correct for
them — geometry and material changes are **diffed** against the previous value before doing any
work, and text/bitmap props are cheap idempotent setters:

```kotlin
SideEffect {
    // Runs every recomposition, but only acts on change: geometry/material diffing.
    if (listOf(size, center) != prevGeometry.value) {
        node.updateGeometry(center = center, size = size)
        prevGeometry.value = listOf(size, center)
    }
    if (materialInstance != null && materialInstance != prevMaterial.value) {
        node.setMaterialInstanceAt(0, materialInstance)
        prevMaterial.value = materialInstance
    }
}
```

Key consequences:

- **A declared `position` / `rotation` / `scale` is applied only when it actually changes** — on
  every node composable, a runtime transform a gesture or frame driver wrote is not clobbered by
  an unrelated recomposition (#2639, #2653).
- **Changing geometry parameters (`size`, `radius`, `stacks`, …) triggers `updateGeometry()`** under the hood — a O(vertex count) rebuild. Cheap for small meshes, not free.
- **The collision shape follows the geometry.** `updateGeometry()` re-derives `collisionShape` from the new bounding box, so a resized node picks at the size it renders at (#3194). If you assign `node.collisionShape` yourself, that collider is yours and is never overwritten — including a deliberate `null`, which keeps the node unpickable. Call `updateCollisionShape()` to hand it back to the automatic refresh.
- **Changing the `modelInstance` reference rebuilds the node** — use the same instance when toggling props.
- **Never call `node.destroy()` manually** — let the composable's `NodeLifecycle` do it.

---

## ModelNode

glTF/GLB models with optional animation playback.

### Signature

```kotlin
ModelNode(
    modelInstance: ModelInstance,
    autoAnimate: Boolean = true,
    animationName: String? = null,
    animationLoop: Boolean = true,
    animationSpeed: Float = 1f,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = null,
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    isEditable: Boolean = false,
    apply: ModelNodeImpl.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Example

```kotlin
val instance = rememberModelInstance(modelLoader, "models/helmet.glb")
var walking by remember { mutableStateOf(false) }

instance?.let {
    ModelNode(
        modelInstance = it,
        // Fit the model into a 1m cube regardless of its original size
        scaleToUnits = 1f,
        // Pivot at the bottom (feet) instead of geometric center. centerOrigin composes
        // additively with position below — the model is bottom-aligned AND placed at z = -2.
        centerOrigin = Position(x = 0f, y = -1f, z = 0f),
        // Reactive animation switch
        autoAnimate = false,
        animationName = if (walking) "Walk" else "Idle",
        animationLoop = true,
        animationSpeed = 1f,
        position = Position(0f, 0f, -2f)
    )
}
```

### Gotchas

- **`scaleToUnits` and `scale` are mutually exclusive.** When `scaleToUnits != null`, the `scale` parameter is **ignored** — the model's scale is computed from its bounding box.
- **Switching animations:** provide `animationName` as reactive state, set `autoAnimate = false`. The previous animation is stopped automatically when `animationName` changes.
- **`centerOrigin` convention:** the bounding-box point selected by the normalized origin (`-1..1` per axis, `0` = AABB center) lands on the node origin, whatever the asset's authored pivot. `null` keeps the model's authored pivot, `Position(0,0,0)` centers the bounding box on the node origin, `Position(0,-1,0)` bottom-aligns (the model sits on the origin). Composes **additively** with `position` — the alignment offset (`-(center + origin * halfExtent) * scale`) is added to `position`, so a non-zero `centerOrigin` takes effect even when `position` keeps its default, and the two can be combined (bottom-align *and* place at a point). Applied once on creation (not reactive, like `scaleToUnits`).
- **`autoAnimate = true` ignores `animationName`** — the code explicitly ORs the two to avoid double-playing.

---

## LightNode

Directional, point, spot, or sun lights. At least one light is required for PBR materials to be visible.

### Signature

```kotlin
LightNode(
    type: LightManager.Type,
    intensity: Float? = null,
    direction: Direction? = null,
    position: Position = Position(0f),
    apply: LightManager.Builder.() -> Unit = {},
    nodeApply: LightNodeImpl.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Examples

**Simple directional fill light:**

```kotlin
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    intensity = 100_000f,          // lux for directional/sun
    direction = Direction(0f, -1f, -1f)
)
```

**Spot light with shadow falloff:**

```kotlin
LightNode(
    type = LightManager.Type.SPOT,
    position = Position(0f, 3f, 0f),
    direction = Direction(0f, -1f, 0f),
    apply = {
        intensity(50_000f)         // candela for point/spot
        color(1f, 0.95f, 0.9f)
        falloff(10f)
        spotLightCone(innerAngle = 0.1f, outerAngle = 0.5f)
        castShadows(true)
    }
)
```

### Gotchas

- **`apply` is a named parameter, NOT a trailing lambda.** `LightNode { … }` will not compile — the trailing lambda is `content` (child nodes), not `apply`.
- **Intensity units differ by type:** `DIRECTIONAL` / `SUN` are lux, `POINT` / `SPOT` are candela. A 100 000 candela spot will blow out your scene; a 100 000 lux sun is correct daylight.
- **`direction` only matters for directional-style lights.** Ignored by `POINT`.
- **No visible light = black PBR models.** Either add a `LightNode`, an indirect `Environment`, or switch your material to `createColorInstance(..., unlit = true)`.

---

## SecondaryCamera (formerly CameraNode)

Secondary cameras inside the scene (e.g. a picture-in-picture CCTV view, a mirror, a portal). The main camera is configured at `SceneView` level via `rememberCameraNode`. The composable takes only `apply` and `content`: set the transform and the projection inside `apply`. `CameraNode(apply, content)` still compiles but is deprecated in favour of `SecondaryCamera` — it never becomes the active rendering camera.

```kotlin
SecondaryCamera(
    apply = {
        position = Position(0f, 2f, 0f)
        rotation = Rotation(x = -90f)
        // Filament perspective projection: vertical FOV in degrees, aspect, near, far
        setProjection(
            fovInDegrees = 60.0,
            aspect = 16.0 / 9.0,
            near = 0.05,
            far = 100.0,
            direction = Camera.Fov.VERTICAL
        )
    }
)
```

---

## ViewNode

Renders a Jetpack Compose UI onto a flat plane in 3D space. Great for in-world labels, info cards, and HUDs.

!!! tip "The rendered UI is interactive"

    A `ViewNode` draws its Compose content into a texture, so Android never dispatches
    touches to it. The node forwards them itself: the scene's picking hit is converted to a
    view pixel and the whole `DOWN → MOVE → UP` stream is dispatched into the embedded
    hierarchy, so `Button.onClick`, press states, ripples and inner scrolling work
    ([#2845](https://github.com/sceneview/sceneview/issues/2845)).

    As on screen, a gesture the content **consumes** never reaches the scene gesture
    listener or the camera manipulator — and a Material `Surface`/`Card` consumes touches
    even with nothing clickable inside. Anything it does not consume still falls through to
    picking: `onSingleTapUp = { _, node -> if (node is ViewNode) … }`. Pass
    `apply = { isTouchForwardingEnabled = false }` for a decorative overlay that must never
    steal a gesture.

    One limitation: the quad is double-sided and the material un-mirrors its UVs on the back
    face, so a `ViewNode` orbited from behind reads correctly on screen while a touch picked
    there lands on the horizontally mirrored pixel. Detecting the facing needs the camera,
    which the touch callback does not receive — do not rely on back-face interaction.

### Signature

```kotlin
ViewNode(
    windowManager: ViewNode.WindowManager,
    unlit: Boolean = false,
    invertFrontFaceWinding: Boolean = false,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    cameraPositionProvider: (() -> Position)? = null,
    apply: ViewNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
    viewContent: @Composable () -> Unit
)
```

`position`, `rotation`, `scale`, `isVisible`, `cameraPositionProvider` and `viewContent` follow
recomposition. `unlit` and `invertFrontFaceWinding` are read once, when the node is created, and
`apply` runs once at the same moment. At `scale = Scale(1f)` the quad measures 1 m per 250 px of
content, so a card usually wants a `scale` well under 1.

### Facing the camera

Pass `cameraPositionProvider`, the parameter [BillboardNode](#billboardnode) and
[TextNode](#textnode) take, with the same meaning: the card turns to face the position you
return — yaw and pitch, never roll — and follows an orbiting camera, a moving card and a rotating
parent by itself.

```kotlin
val windowManager = rememberViewNodeManager()
val cameraNode = rememberCameraNode(engine)

SceneView(engine = engine, cameraNode = cameraNode, viewNodeWindowManager = windowManager) {
    ViewNode(
        windowManager = windowManager,
        position = Position(0f, 0.4f, 0f),
        scale = Scale(0.12f),
        cameraPositionProvider = { cameraNode.worldPosition }
    ) {
        Card(Modifier.size(300.dp, 156.dp)) { Text("Visor") }
    }
}
```

`rotation` is ignored while a provider is set and applies again when it goes back to `null`. For
an upright card that only turns about the vertical axis, report the camera levelled with it:
`{ cameraNode.worldPosition.copy(y = 0.4f) }`.

A card beside the model, off the view axis, faces the eye at an angle to the screen and reads as
a parallelogram. To keep it parallel to the screen — a rectangle — report a point offset from the
card the way the camera is offset from its orbit target:
`{ card.worldPosition + (cameraNode.worldPosition - target) }`, `card` being the node kept from
`apply`. The 2D in 3D demo's Inspect card does this.

### Example

```kotlin
val windowManager = rememberViewNodeManager()

SceneView(
    modifier = Modifier.fillMaxSize(),
    viewNodeWindowManager = windowManager, // ⚠️ required
    // …
) {
    ViewNode(
        windowManager = windowManager,
        unlit = true,
        position = Position(0f, 1.5f, -2f)
    ) {
        Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Text(
                text = "Hello from 3D!",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}
```

### Gotchas

- **You MUST pass `viewNodeWindowManager = rememberViewNodeManager()` to `SceneView` / `ARSceneView`.** Without it, the off-screen window is never attached → `Layout.onLayout` never fires → surface stays at 0×0 → Filament renders a black rectangle. Fixed in v4.0.0 by wiring the manager into the lifecycle observer, but the parameter is still required.
- **Use `unlit = true` for readable text.** Under PBR lighting, Compose UI gets shaded by scene lights and may look dim or color-shifted.
- **ViewNode is relatively expensive.** Each instance allocates a `SurfaceTexture`, a `FrameLayout`, and a ComposeView. Reuse or pool them if you need many.
- **One contact point is forwarded, not several.** The off-screen window keeps
  `FLAG_NOT_TOUCHABLE`, so Android never dispatches to it and the node forwards touches
  itself — from the scene's picking hit, which is a single ray per event. Taps, presses and
  one-finger scrolling are exact; a pinch or a two-finger drag inside the content is not,
  and the intermediate samples of a batched fast scroll are relocated with the event rather
  than re-picked one by one. Single-pointer widgets are the supported surface.

---

## CubeNode

A box with independent width × height × depth.

### Signature

```kotlin
CubeNode(
    size: Size = Cube.DEFAULT_SIZE,
    center: Position = Cube.DEFAULT_CENTER,
    materialInstance: MaterialInstance? = null,
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    apply: CubeNodeImpl.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Example — resize from state

```kotlin
var height by remember { mutableFloatStateOf(1f) }
val redMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(Color(1f, 0f, 0f, 1f))
}

CubeNode(
    size = Size(x = 1f, y = height, z = 1f),
    materialInstance = redMaterial,
    position = Position(0f, 0f, -3f)
)
```

Changing `height` triggers `updateGeometry()` — the mesh is rebuilt in-place, no allocation churn in the scene graph.

### Gotchas

- The **geometry rebuild** (on `size` / `center` changes) runs on the main thread. Smooth at 60 FPS for small cubes; don't drive it from a physics loop for hundreds of nodes.
- `materialInstance = null` uses a default opaque grey — good for quick prototyping, not for production.
- Procedural geometry nodes **do not share material instances by default** — creating N cubes with `createColorInstance(red)` makes N material instances. `remember` the instance yourself and pass it to all nodes.

---

## SphereNode

```kotlin
SphereNode(
    radius: Float = Sphere.DEFAULT_RADIUS,
    center: Position = Sphere.DEFAULT_CENTER,
    stacks: Int = Sphere.DEFAULT_STACKS,   // horizontal subdivisions
    slices: Int = Sphere.DEFAULT_SLICES,   // vertical subdivisions
    materialInstance: MaterialInstance? = null,
    // …transform params…
)
```

Low-poly: `stacks = 8, slices = 8`. Smooth: `stacks = 32, slices = 32`. Changes to `stacks` / `slices` rebuild the mesh.

---

## CylinderNode

```kotlin
CylinderNode(
    radius: Float,
    height: Float,
    center: Position = Cylinder.DEFAULT_CENTER,
    sideCount: Int = 24,                   // polygon resolution
    materialInstance: MaterialInstance? = null,
    // …transform params…
)
```

---

## ConeNode

A cone pointing upward along the Y-axis with a circular base cap.

```kotlin
ConeNode(
    radius: Float = 1.0f,                 // base radius
    height: Float = 2.0f,
    center: Position = Position(0f),
    sideCount: Int = 24,                   // polygon resolution
    materialInstance: MaterialInstance? = null,
    // …transform params…
)
```

Useful for arrows, indicators, or procedural trees.

---

## TorusNode

A donut (torus) shape defined by a major radius (ring centre) and minor radius (tube thickness).

```kotlin
TorusNode(
    majorRadius: Float = 1.0f,             // centre-to-tube distance
    minorRadius: Float = 0.3f,             // tube thickness
    center: Position = Position(0f),
    majorSegments: Int = 32,               // ring resolution
    minorSegments: Int = 16,               // tube cross-section resolution
    materialInstance: MaterialInstance? = null,
    // …transform params…
)
```

---

## CapsuleNode

A cylinder with hemispherical caps — the canonical physics collision shape.
Total height = `height + 2 * radius`.

```kotlin
CapsuleNode(
    radius: Float = 0.5f,                 // hemisphere + tube radius
    height: Float = 2.0f,                 // cylinder section only
    center: Position = Position(0f),
    capStacks: Int = 8,                    // hemisphere subdivision
    sideSlices: Int = 24,                  // circumference resolution
    materialInstance: MaterialInstance? = null,
    // …transform params…
)
```

---

## PlaneNode

A flat quad. Useful as a ground plane, a billboard surface, or a drop shadow.

```kotlin
PlaneNode(
    size: Size = Size(x = 1f, y = 1f),
    center: Position = Position(0f),
    normal: Direction = Direction(y = 1f), // face direction
    materialInstance: MaterialInstance? = null,
    // …transform params…
)
```

`normal = Direction(0f, 1f, 0f)` → horizontal (ground). `Direction(0f, 0f, 1f)` → vertical (wall).

---

## LineNode

A single line segment between two 3D points.

```kotlin
LineNode(
    start = Position(0f, 0f, 0f),
    end   = Position(1f, 0f, 0f),
    materialInstance = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Red, unlit = true)
    }
)
```

Use an unlit material — lines have no real surface normals, so PBR shading renders them black.

---

## PathNode

A polyline defined by a list of points. Closed by default if `points.first() == points.last()`.

```kotlin
PathNode(
    points = listOf(
        Position(0f, 0f, 0f),
        Position(1f, 0f, 0f),
        Position(1f, 1f, 0f),
        Position(0f, 1f, 0f),
    ),
    materialInstance = /* unlit line material */
)
```

---

## Tube / TubeNode

Android's `TubeNode` sweeps a real triangle mesh along at least two `points`. Use it for visible
strokes and routes; `LineNode` and `PathNode` rasterize at one device pixel.

```kotlin
// Inside SceneView { } or ARSceneView { }; materialInstance is caller-owned.
TubeNode(
    points = listOf(Position(0f, 0f, 0f), Position(0.2f, 0.1f, 0f), Position(0.4f, 0f, 0f)),
    radii = listOf(0.01f, 0.025f, 0.01f),
    capStyle = Tube.CapStyle.Round,
    capacity = 256,
    materialInstance = paint,
)
```

Import `io.github.sceneview.geometries.Tube` and `io.github.sceneview.math.Position`.
`radii: List<Float>?` must have exactly one non-negative radius per point; `null` uses the
uniform `radius` (default `0.02f` metres). `capStyle` is `None`, `Flat` (default) or `Round`
(hemispheres); closed tubes ignore caps. `caps: Boolean` remains a deprecated alias for
`None` / `Flat`. `radialSegments` defaults to 8 and must be at least 3.

`capacity = 0` allocates exactly the point count. A positive capacity reserves at least that
many points. Appending within it reuses both GPU buffers and draws only the live index range;
exceeding it grows to at least twice the previous capacity. Reserved buffers never shrink.
Bounds follow every update, including in-place updates, so culling stays correct.

The imperative geometry uses the same options:
`Tube.Builder().points(points).radii(radii).capStyle(Tube.CapStyle.Round).capacity(256).build(engine)`;
call `tube.update(engine, points = nextPoints, radii = nextRadii)` to grow it. Build and update
on the main thread. `TubeNode` creates and owns its geometry, and borrows its material.
These additions target Android; they do not change the web or retained Apple APIs.

---

## GeometryNode

Android's `SceneScope.GeometryNode` draws a caller-built `Geometry` with one material across
all its submeshes. It follows `geometry.update(...)` automatically: the buffers, live index
ranges, bounding box and derived collider are rebound after every update, including buffer
replacements and updates made outside recomposition. Culling and shadows remain available.
It accepts `position`, `rotation`, `scale`, `apply` and child `content`, like other nodes.

**Ownership:** the composable owns only its node. It borrows the geometry, its buffers and
the material. Removing or replacing it never destroys those resources. The caller releases
them after their last user has left composition. The imperative class
`io.github.sceneview.node.GeometryNode` retains its existing geometry ownership.

```kotlin
// Inside SceneView { }. Imports: androidx.compose.runtime.*,
// io.github.sceneview.geometries.Tube, io.github.sceneview.safeDestroyGeometry.
val tube = remember(engine) {
    Tube.Builder().points(points).radii(radii)
        .capStyle(Tube.CapStyle.Round).capacity(256).build(engine)
}
// Declare cleanup before the borrowing node so the node is disposed first.
DisposableEffect(tube) { onDispose { engine.safeDestroyGeometry(tube) } }
SideEffect { tube.update(engine, points = points, radii = radii) }
GeometryNode(geometry = tube, materialInstance = paint)
```

`points` and `radii` above are matching immutable lists supplied by state; `paint` is a
caller-managed `MaterialInstance`. Build, update and destroy on the main thread. Several
GeometryNode composables can share a geometry; one update refreshes all of them.

---

## MeshNode

Arbitrary mesh from Filament vertex / index buffers. Use this when none of the procedural helpers fit — e.g. generating marching-cubes output. Build the buffers with `Geometry.Builder` from plain `Geometry.Vertex(position, normal, uvCoordinate, color)` records.

```kotlin
val geometry = remember(engine) {
    Geometry.Builder(RenderableManager.PrimitiveType.TRIANGLES)
        .vertices(myVertices)                 // List<Geometry.Vertex>
        .indices(myIndices)                   // List<Int>, 3 per triangle
        .build(engine)
}
// MeshNode does NOT own buffers it was handed: free them yourself. Declare this BEFORE the
// MeshNode so it is disposed after it.
DisposableEffect(geometry) { onDispose { engine.safeDestroyGeometry(geometry) } }

MeshNode(
    primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
    vertexBuffer = geometry.vertexBuffer,
    indexBuffer = geometry.indexBuffer,
    boundingBox = geometry.boundingBox,       // without it: no culling, no shadows
    materialInstance = myMaterial
)
```

`MeshNode` keeps the buffers and initial bounding box it was given. Use the borrowing
`GeometryNode(geometry = geometry, materialInstance = myMaterial)` composable when geometry
changes: it follows updated bounds and buffer replacements automatically.

**When to use MeshNode vs CubeNode / SphereNode:**

- Static primitives → use the dedicated procedural nodes. They update efficiently when params change.
- Procedural shapes you generate at runtime → `GeometryNode` + your own geometry.
- Imported GLTF content → **never** `MeshNode`. Use `ModelNode` with `rememberModelInstance`, which handles skinning, animations, PBR materials, and texture loading for you.

---

## TextNode

A one-line text label. The text is drawn with Android `Canvas` into a bitmap — centred, on a
rounded background — and shown on a flat quad that can turn toward the camera.

### Signature

```kotlin
TextNode(
    text: String,
    fontSize: Float = 48f,                 // pixels in the label bitmap, not metres
    textColor: Int = android.graphics.Color.WHITE,
    backgroundColor: Int = 0xCC000000.toInt(),
    typeface: android.graphics.Typeface = android.graphics.Typeface.DEFAULT_BOLD,
    widthMeters: Float = 0.6f,
    heightMeters: Float = 0.2f,
    position: Position = Position(x = 0f),
    scale: Scale = Scale(1f),
    cameraPositionProvider: (() -> Position)? = null,
    apply: TextNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Example

```kotlin
val cameraNode = rememberCameraNode(engine)

SceneView(engine = engine, cameraNode = cameraNode) {
    TextNode(
        text = "Hello, SceneView!",
        typeface = Typeface.create("serif", Typeface.ITALIC),
        position = Position(0f, 1.5f, -2f),
        cameraPositionProvider = { cameraNode.worldPosition }
    )
}
```

### Gotchas

- **It faces the camera only when given a `cameraPositionProvider`.** Without one the label
  keeps its parent's orientation. There is no `rotation` parameter.
- **`text`, `fontSize`, `textColor`, `backgroundColor`, `typeface`, `position`, `scale` and
  `cameraPositionProvider` follow recomposition.** `widthMeters` and `heightMeters` are read
  once, when the node is created.
- **The size of the label is `widthMeters` × `heightMeters`**, not `fontSize`: the bitmap is
  512 × 128 px and is stretched over the quad, so keep the 4:1 ratio or the glyphs deform.

For multi-line or styled text, prefer [ViewNode](#viewnode) with a `Text()` inside — it supports typography, rich formatting, layout.

---

## ImageNode

A textured quad. Three overloads exist — `bitmap: Bitmap`, `imageFileLocation: String` (path under `src/main/assets/`), or `@DrawableRes imageResId: Int`. None loads from a URL: decode remote images into a `Bitmap` yourself.

```kotlin
ImageNode(
    bitmap = myBitmap,
    size = Size(x = 1f, y = 0.5f),
    position = Position(0f, 1f, -2f)
)
```

---

## VideoNode

Plays a video onto a 3D quad. Supports optional chroma keying (green-screen removal).

```kotlin
VideoNode(
    videoPath = "videos/promo.mp4", // under assets/, or an https://, file:// or content:// location
    autoPlay = isPlaying,           // reactive: true plays, false pauses
    size = Size(x = 1.6f, y = 0.9f),
    chromaKeyColor = android.graphics.Color.GREEN, // optional green-screen key
    position = Position(0f, 1f, -2f),
    onError = { cause -> videoError = cause }      // missing file, unsupported codec, broken stream
)
```

The video is prepared off the main thread: the node appears once it is ready, and until then, or
if it fails, it emits nothing. To show a placeholder and a fallback, hold the player yourself —
`rememberMediaPlayer` returns where it stands:

```kotlin
when (val video = rememberMediaPlayer("videos/promo.mp4")) {
    is MediaPlayerState.Ready -> VideoNode(player = video.player, position = Position(0f, 1f, -2f))
    is MediaPlayerState.Failed -> ImageNode(bitmap = unavailableStill, position = Position(0f, 1f, -2f))
    MediaPlayerState.Preparing -> ImageNode(bitmap = loadingStill, position = Position(0f, 1f, -2f))
}
```

The player is released when the location changes and when the call leaves the composition. Both
APIs are `@ExperimentalSceneViewApi`.

!!! warning "Never prepare a player inside `remember { }`"
    `MediaPlayer.create(…)` and `MediaPlayer.prepare()` parse the file on the calling thread: in
    `remember { }` that is the main thread, during composition. `VideoNode(player = …)` takes a
    player you prepared with `prepareAsync()`.

---

## BillboardNode

A bitmap on a flat quad that turns toward the camera — an [ImageNode](#imagenode) that
re-orients itself every frame. It faces the camera only when given a `cameraPositionProvider`.
[TextNode](#textnode) is a `BillboardNode` whose bitmap is rendered from a string.

```kotlin
val cameraNode = rememberCameraNode(engine)

SceneView(engine = engine, cameraNode = cameraNode) {
    BillboardNode(
        bitmap = markerBitmap,
        widthMeters = 0.4f,
        heightMeters = 0.4f,
        position = Position(0f, 2f, 0f),
        cameraPositionProvider = { cameraNode.worldPosition }
    )
}
```

### What "facing the camera" means

The same on `BillboardNode`, `TextNode` and [ViewNode](#viewnode), which all take
`cameraPositionProvider: (() -> Position)? = null`:

- **A full look-at.** The front of the quad points at the position you return and its top edge
  stays toward world `+Y`: it yaws and pitches, and never rolls.
- **Yaw only**, for an upright sign: report the camera levelled with the node,
  `{ cameraNode.worldPosition.copy(y = signHeight) }`.
- **It follows the camera, the node and its parent.** A label on a turntable keeps facing you.
- **It follows recomposition.** Swap the provider, or pass `null` to stop turning: the node stays
  as it was last turned. The node class exposes the same thing as a `cameraPositionProvider`
  property.
- **While it is set, the node owns its orientation.** A `rotation` or `quaternion` written by
  hand is overwritten. Set the provider through the parameter, not inside `apply`.
- **It costs nothing while nothing moves**: a `FrameRatePolicy.OnDemand` scene still parks.

---

## ReflectionProbeNode

Overrides the scene's indirect light (IBL) with a baked `Environment` inside a spherical zone. With `radius = 0f` (the default) the probe is global and always active; otherwise it applies only while `cameraPosition` is within `radius` metres of `position`.

When several zones hold the camera, the highest `priority` wins (on a tie, the probe added most recently). When none does, the scene goes back to its current environment, so a dark/light toggle made while a probe was active is honoured. Environment changes never override an active probe.

In `ARSceneView`, a probe overrides the entire estimated IBL without blending. Estimates keep updating the fallback: leaving the zone restores the latest estimate, or the base environment before the first estimate (reset on environment change). Directional-light estimation continues independently ([#4939](https://github.com/sceneview/sceneview/issues/4939)). A light the app writes directly to `scene.indirectLight` is restored after a probe cycle, until a new environment or AR estimate supersedes it.

```kotlin
val scene = rememberScene(engine)
val probeEnv = rememberEnvironment(environmentLoader) {
    environmentLoader.createHDREnvironment("environments/office.hdr")
        ?: createEnvironment(environmentLoader)
}
val cameraNode = rememberCameraNode(engine)
var cameraPos by remember { mutableStateOf(Position()) }

SceneView(
    engine = engine,
    scene = scene,
    cameraNode = cameraNode,
    onFrame = { cameraPos = cameraNode.worldPosition }
) {
    ReflectionProbeNode(
        filamentScene = scene,          // the same Filament Scene passed to SceneView
        environment = probeEnv,
        position = Position(0f, 1f, 0f),
        radius = 3f,
        cameraPosition = cameraPos
    )
}
```

---

## AnchorNode

Follows a fixed ARCore `Anchor`. Once placed, the node stays pinned to that real-world spot across frames, plane updates, and loop closures.

### Example — tap a plane to drop a model

```kotlin
var anchors by remember { mutableStateOf(listOf<Anchor>()) }
val drone = rememberModelInstance(modelLoader, "models/drone.glb")
// Latest ARCore Frame: a plain holder, not state, so it does not recompose every frame.
val latestFrame = remember { arrayOfNulls<Frame>(1) }

ARSceneView(
    modifier = Modifier.fillMaxSize(),
    onSessionUpdated = { _, frame -> latestFrame[0] = frame },
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { motionEvent, node ->
            if (node == null) { // empty space, not a placed model
                val hit = latestFrame[0]?.hitTest(motionEvent)?.firstOrNull {
                    val tr = it.trackable
                    tr is Plane && tr.isPoseInPolygon(it.hitPose)
                }
                hit?.createAnchor()?.let { newAnchor ->
                    anchors = anchors + newAnchor
                }
            }
        }
    ),
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    }
) {
    anchors.forEach { anchor ->
        AnchorNode(anchor = anchor) {
            drone?.let { ModelNode(modelInstance = it, scaleToUnits = 0.3f) }
        }
    }
}
```

### Recomposition & AR state — the correct pattern

AR composables are driven by `Frame` updates that fire **60 times per second**. Dumping that into `mutableStateOf` naively would recompose the whole scene 60 times/s.

**Rules:**

1. **Store anchors / trackables in a `mutableStateListOf<Anchor>` or a `MutableState<Set<Anchor>>`,** not individual fields. Append only when a new anchor is created (tap event), not every frame.
2. **Let `AnchorNode.updateAnchorPose = true` (the default)** handle per-frame pose updates — the transform flows through Filament's `TransformManager` without triggering Compose recomposition.
3. **Avoid reading `frame.trackables` inside a composable body.** Read them inside `onSessionUpdated` or `onFrame` callbacks and only update state when something genuinely changes.

```kotlin
// ✅ Good — only appends, rare recompositions
var anchors by remember { mutableStateOf(listOf<Anchor>()) }

// ❌ Bad — triggers recomposition on every frame
var frame by remember { mutableStateOf<Frame?>(null) }
onSessionUpdated = { _, f -> frame = f }
```

---

## PoseNode

Like `AnchorNode` but follows a raw `Pose` instead of an ARCore-persisted anchor. Cheaper (no anchor allocation), but the pose is **not drift-corrected** across loop closures.

```kotlin
PoseNode(
    pose = hitResult.hitPose,
    onPoseChanged = { newPose -> /* … */ }
) {
    CubeNode(size = Float3(0.05f))
}
```

Use for ephemeral indicators (hit test cursor, preview) — upgrade to `AnchorNode` only when the user commits.

---

## HitResultNode

Raycasts each frame at the given view coordinates and moves to the intersection. Perfect for "placement cursors" in the center of the screen.

```kotlin
HitResultNode(
    xPx = viewWidth / 2f,
    yPx = viewHeight / 2f,
    planeTypes = setOf(Plane.Type.HORIZONTAL_UPWARD_FACING),
    point = false,
    depthPoint = true
) {
    CubeNode(size = Float3(0.05f))
}
```

### Custom hit test

```kotlin
HitResultNode(
    hitTest = { frame ->
        frame.hitTest(centerX, centerY).firstOrNull {
            (it.trackable as? Plane)?.type == Plane.Type.HORIZONTAL_UPWARD_FACING
        }
    }
)
```

---

## AugmentedImageNode

Tracks a detected `AugmentedImage` from ARCore's image database.

```kotlin
var detected by remember { mutableStateOf<List<AugmentedImage>>(emptyList()) }

ARSceneView(
    sessionConfiguration = { session, config ->
        config.augmentedImageDatabase = AugmentedImageDatabase(session).apply {
            addImage("cover", coverBitmap)
        }
    },
    onSessionUpdated = { _, frame ->
        val imgs = frame.getUpdatedTrackables(AugmentedImage::class.java)
            .filter { it.trackingState == TrackingState.TRACKING }
            .toList()
        if (imgs != detected) detected = imgs
    }
) {
    detected.forEach { image ->
        AugmentedImageNode(
            augmentedImage = image,
            applyImageScale = true          // scale to match the real image's physical size
        ) {
            drone?.let { ModelNode(modelInstance = it, scaleToUnits = 0.3f) }
        }
    }
}
```

**Gotcha:** update `detected` only when the list **actually changed** (the `if (imgs != detected)` guard). Frames may re-emit the same image on every update — assigning the same value still notifies `State` observers.

---

## AugmentedFaceNode

Front-camera face tracking (iOS-like FaceID style overlays). Renders the ARCore `AugmentedFace` mesh (vertices, normals, texture coordinates), updated every frame.

```kotlin
AugmentedFaceNode(
    augmentedFace = face,
    meshMaterialInstance = faceMaterial,  // optional; e.g. a textured overlay material
    computeTangents = true                // set false for an unlit material
)
```

---

## CloudAnchorNode

Hosts an anchor to the ARCore Cloud (returns a cloud anchor ID) or resolves a previously hosted one. Requires an ARCore Cloud Anchor API key. The composable always takes a local `anchor`; hosting is an explicit `host(session, ttlDays)` call (`ttlDays` in `1..365`), and `onHosted` receives the ID **and** the `CloudAnchorState`.

```kotlin
import com.google.ar.core.Frame
import com.google.ar.core.Session

var arSession by remember { mutableStateOf<Session?>(null) }
var latestFrame by remember { mutableStateOf<Frame?>(null) }
var hostStatus by remember { mutableStateOf<String?>(null) }
val cloudNode = remember {
    java.util.concurrent.atomic.AtomicReference<
        io.github.sceneview.ar.node.CloudAnchorNode?
    >(null)
}

// ARSceneView parameter — keeps the session and the latest frame:
//   onSessionUpdated = { session, frame -> arSession = session; latestFrame = frame }

// Inside ARSceneView { } (ARSceneScope):
CloudAnchorNode(
    anchor = localAnchor,
    onHosted = { cloudAnchorId, state ->
        hostStatus = if (cloudAnchorId != null && !state.isError) {
            saveCloudId(cloudAnchorId)
            "Anchor hosted"
        } else {
            "Hosting failed: $state"
        }
    },
    apply = { cloudNode.set(this) }
)

// Regular Compose UI, outside ARSceneView (e.g. a Box overlay on top of it):
Button(onClick = {
    val session = arSession ?: return@Button
    val cameraPose = latestFrame?.camera?.pose ?: return@Button
    if (session.estimateFeatureMapQualityForHosting(cameraPose) ==
        Session.FeatureMapQuality.INSUFFICIENT
    ) {
        hostStatus = "Move around to capture more of the scene"
    } else {
        hostStatus = "Hosting…"
        cloudNode.get()?.host(session, ttlDays = 7)
    }
}) { Text("Host anchor") }
hostStatus?.let { Text(it) }
```

Do not start hosting while feature-map quality is `INSUFFICIENT`: tell the user to move around
instead. There is no future to keep or cancel: `host()` cancels the node's previous request, and
the node cancels an in-flight request when it leaves composition.

Or on the resolving side — resolve the ID to an `Anchor` first, then declare the node:

```kotlin
var resolved by remember { mutableStateOf<Anchor?>(null) }
DisposableEffect(arSession, savedCloudId) {
    val future = arSession?.resolveCloudAnchorAsync(savedCloudId) { anchor, state ->
        if (!state.isError) resolved = anchor
    }
    onDispose { future?.cancel() }
}
// In the ARSceneView content:
resolved?.let { anchor ->
    CloudAnchorNode(anchor = anchor, cloudAnchorId = savedCloudId) { /* place content */ }
}
```

`CloudAnchorNode.resolve(engine, session, cloudAnchorId) { state, node -> }` is the imperative equivalent: it returns a `ResolveCloudAnchorFuture` and delivers a ready `CloudAnchorNode` (or `null` on error) to the callback.

---

## StreetscapeGeometryNode

Geospatial building and terrain meshes from ARCore's Streetscape Geometry API. Each detected building or terrain patch becomes a node with its real-world shape.

```kotlin
// Inside ARSceneView with Geospatial mode enabled
streetscapeGeometries.forEach { geom ->
    StreetscapeGeometryNode(
        streetscapeGeometry = geom,
        meshMaterialInstance = buildingMaterial
    )
}
```

Requires `config.streetscapeGeometryMode = StreetscapeGeometryMode.ENABLED` and VPS coverage.

---

## Nesting and coordinate spaces

**Every node transform is local.** When a node has a parent, its `position` / `rotation` / `scale` are expressed in the parent's local space, and the final world transform is computed by multiplying up the chain:

```
worldTransform(child) = worldTransform(parent) * localTransform(child)
```

### Example — a light bolted to a model

```kotlin
ModelNode(
    modelInstance = ship,
    scaleToUnits = 1f,
    position = Position(0f, 0f, -2f)
) {
    // This light is a CHILD of the ship. Its position (0, 2, 0) is 2m ABOVE
    // the ship in the ship's LOCAL space — if the ship moves or rotates, the
    // light moves with it.
    LightNode(
        type = LightManager.Type.POINT,
        position = Position(0f, 2f, 0f),
        apply = { intensity(30_000f); color(1f, 0.8f, 0.5f) }
    )
    // This label follows the ship too, and turns toward the camera.
    TextNode(
        text = "SS SceneView",
        position = Position(0f, 2.5f, 0f),
        cameraPositionProvider = { cameraNode.worldPosition }
    )
}
```

### Coordinate conventions

- Y is up. X is right. **Z is toward the viewer** (right-handed, like OpenGL and Filament).
- Rotations are Euler angles in **degrees**.
- Distance units are **meters** — this matters for AR, where models must match real-world scale.

### Useful conversions

```kotlin
// Local ↔ world on any node
val worldPos = node.worldPosition
val worldRot = node.worldRotation
val worldTr  = node.worldTransform

// Setting a child to a specific world position, ignoring the parent transform:
child.worldPosition = Position(5f, 0f, 0f)
```

---

## Reactive params

Every visual parameter that is **stored as state on the node impl** (position, rotation, scale, visibility, color, intensity, …) can be driven directly by Compose state, and none of these reallocate the node. Transform components (`position` / `rotation` / `scale`) on every node composable are pushed through **component-keyed `DisposableEffect`s** — applied only when the declared value changes (see [Recomposition model](#recomposition-model)) — while non-transform parameters flow through `SideEffect` (diffed for geometry/material, idempotent for text/bitmap props).

```kotlin
var glowing by remember { mutableStateOf(false) }

LightNode(
    type = LightManager.Type.POINT,
    intensity = if (glowing) 80_000f else 20_000f,
    position = Position(0f, 2f, 0f)
)

Button(onClick = { glowing = !glowing }) { Text("Toggle glow") }
```

Procedural geometry parameters also work from state. A radius, size or centre change reuses
its buffers. Changing tessellation (`SphereNode(stacks, slices)`, `CylinderNode(sideCount)`,
`ConeNode(sideCount)`, `TorusNode(majorSegments, minorSegments)`,
`CapsuleNode(capStacks, sideSlices)`), growing `PathNode(points)` or `TubeNode(points)`,
or adding `ShapeNode(color)` rebuilds buffers when their counts or attribute layout change.
The library rebinds every node sharing the geometry and updates primitive ranges and bounds.
`TubeNode(capacity = ...)` reuses its buffers while the live point count fits the reservation.
Drive these parameters directly from state; no `key` or node recreation is needed.

---

## Auto-destroy

Nodes are destroyed automatically when they leave the composition tree. You never need to call `node.destroy()` yourself.

```kotlin
if (showCube) {
    CubeNode(size = Size(1f))  // when showCube → false, the cube is destroyed
}
```

Destruction releases:

- Filament entities and renderables
- Geometry buffers created by the node (caller-supplied GeometryNode geometry is borrowed)
- Default material instances (if `materialInstance = null`)
- ViewNode: `SurfaceTexture`, `Surface`, `FrameLayout`

Material instances you created yourself via `materialLoader.create*` are destroyed with the `MaterialLoader` when the scene disposes.

---

## Imperative apply

Every node composable has an `apply` parameter — a lambda with the impl class as receiver, invoked **once** at construction. Use it for settings that don't have a top-level composable parameter.

```kotlin
ModelNode(
    modelInstance = ship,
    animationName = "Idle",        // declarative: plays and loops one named animation
    apply = {
        // Direct access to ModelNodeImpl members
        isShadowReceiver = true
        isShadowCaster = true
        // `animator` (Filament gltfio Animator) and playAnimation(...) are also available here
    }
)
```

For `LightNode`, `apply` is `LightManager.Builder.() -> Unit` — you configure the Filament light at build time:

```kotlin
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    apply = {
        intensity(110_000f)
        color(1f, 0.95f, 0.9f)
        castShadows(true)
        direction(0f, -1f, -0.5f)
    }
)
```

---

## Common mistakes

| Mistake | Symptom | Fix |
|---|---|---|
| `LightNode { intensity(…) }` using trailing lambda | Won't compile | Use `apply = { intensity(…) }` |
| Forgetting `viewNodeWindowManager` on `SceneView` | ViewNode renders a black rectangle | Pass `viewNodeWindowManager = rememberViewNodeManager()` |
| No light + PBR material | Everything renders black | Add a `LightNode`, or an `Environment`, or switch to `createColorInstance(..., unlit = true)` |
| Creating material instances inline | Leaks, slow recomposition | `remember(materialLoader) { materialLoader.create*(…) }` |
| Calling `modelLoader.createModel*` from `Dispatchers.IO` | Native crash | Use `rememberModelInstance(...)` or `withContext(Dispatchers.Main)` |
| Storing `Frame` in `mutableStateOf` for AR | 60 FPS recomposition | Store only derived facts (`anchors`, `detectedImages`) and diff before assign |
| `ModelNode(scaleToUnits = 1f, scale = Scale(2f))` | `scale` is silently ignored | Pick one — they are mutually exclusive |
| Using `MeshNode` for loaded glTF content | No animations, no PBR textures | Use `ModelNode` with `rememberModelInstance` |
| Not handling `rememberModelInstance` returning `null` | Conditional branches crash at launch | Use `?.let { }` or `if (instance != null)` guards |
| Showing a loading state on `null` and switching locations | No loading gap — the previous instance is returned until the new one loads ([#3900](https://github.com/sceneview/sceneview/issues/3900)) | Wrap the call in `key(location) { rememberModelInstance(...) }` so `null` is observed during the switch |
| glTF with WebP-encoded textures (`EXT_texture_webp`) | Model loads/animates but renders untextured; Logcat shows `Missing texture provider for image/webp` | Android and the web build both convert embedded WebP textures automatically, and Android also converts separate `.webp` files beside a `.gltf` — the message survives only for those on the web; re-encode them to PNG/JPEG/KTX2 ([#2305](https://github.com/sceneview/sceneview/issues/2305), [#3085](https://github.com/sceneview/sceneview/issues/3085), [details](troubleshooting.md#model-loads-but-renders-untextured-webp-textures)) |
| Calling `node.destroy()` manually | Use-after-free, crashes on recomposition | Let the composable own the lifecycle |

---

## See also

- [`llms.txt`](../../llms.txt) — the machine-readable API surface consumed by `sceneview-mcp`
- [`DESIGN.md`](https://github.com/sceneview/sceneview/blob/main/DESIGN.md) — the design system for any UI around a `Scene`
- [Samples](samples.md) — runnable apps for every platform
- [sceneview-mcp](https://www.npmjs.com/package/sceneview-mcp) — MCP server that exposes this reference to any MCP client
