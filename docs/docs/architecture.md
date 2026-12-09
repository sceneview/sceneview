---
title: SceneView architecture — from Compose to Filament and ARCore
description: "How SceneView turns Jetpack Compose node composables into a Filament scene: the layers, the Compose-to-Filament bridge, threading, resource lifecycle, the render pipeline and module boundaries."
---

# Architecture

Android (Jetpack Compose), Android TV, web, and Compose Multiplatform desktop are maintained. Android is Stable; Android TV, web and desktop are Alpha.

How SceneView turns declarative UI composables into real-time 3D and AR experiences,
from your Kotlin code all the way down to the GPU.

SceneView renders with **Filament** on every maintained platform: Filament on Android and desktop, and Filament.js on the web. Shared logic (math, collision, geometry, animations) lives in
`sceneview-core` via Kotlin Multiplatform.

---

## The layer cake

SceneView is organized in layers: your app, the SceneView composables, the `SceneNodeManager`
bridge and the Filament renderer, with ARCore alongside Filament for AR and `sceneview-core`
underneath for shared math, collision and geometry.

```text
Jetpack Compose UI
  SceneView / ARSceneView
    SceneScope: composable nodes
      SceneNodeManager: syncs the nodes into the Filament scene
      Filament: rendering, materials, lighting
      ARCore: camera tracking, planes, anchors (AR only)
  sceneview-core: shared math, collision and geometry
```

**From top to bottom:**

| Layer | Role |
|---|---|
| **App** | Your composables, state, and business logic. You call `SceneView { }` or `ARSceneView { }` and declare nodes. |
| **SceneView composables** | `SceneView`, `ARSceneView`, `SceneScope`, `ARSceneScope`, and every node type (`ModelNode`, `LightNode`, `CubeNode`, etc.). These are `@Composable` functions that translate Compose state into scene-graph operations. |
| **SceneNodeManager** | A class that bridges the Compose snapshot world and the Filament scene graph. It adds/removes Filament entities as nodes enter and leave the Compose tree. |
| **Google Filament** | The C++ physically-based rendering engine, accessed through JNI. Owns the `Engine`, `Scene`, `View`, `Renderer`, and all GPU resources. |
| **ARCore** | Google's AR SDK. Provides camera pose, plane detection, anchors, image tracking, and light estimation. Only linked by the `arsceneview` module, which uses it alongside Filament. |
| **sceneview-core** | Kotlin Multiplatform module with the shared math, collision and geometry. |

---

## Compose to Filament bridge

The central challenge SceneView solves is keeping Compose's reactive, declarative model
in sync with Filament's imperative, mutable scene graph. Three mechanisms make this work.

### 1. Node enter/exit via `DisposableEffect`

Every node composable in `SceneScope` ends with a call to `NodeLifecycle`:

```kotlin
// Simplified from SceneScope.kt
@Composable
fun NodeLifecycle(node: Node, content: (@Composable NodeScope.() -> Unit)?) {
    DisposableEffect(node) {
        attach(node)          // adds to SnapshotStateList → triggers SceneNodeManager.addNode()
        onDispose {
            detach(node)      // removes from list → triggers SceneNodeManager.removeNode()
            node.destroy()    // releases Filament entity + components
        }
    }
    // child nodes compose inside a NodeScope tied to this parent
    if (content != null) {
        NodeScope(parentNode = node, scope = this).content()
    }
}
```

When a node composable enters the Compose tree, `DisposableEffect` fires and the node is
attached to a `SnapshotStateList`. A `LaunchedEffect` in the `SceneView` composable collects
changes to that list via `snapshotFlow` and calls `SceneNodeManager.addNode()` /
`removeNode()` to insert or remove entities from the Filament `Scene`.

When the composable leaves the tree, `onDispose` detaches the node synchronously (so the
Filament entity is gone before `node.destroy()` releases its material/mesh resources) and
then destroys it.

### 2. Property updates via keyed `DisposableEffect` (and `SideEffect`)

Position, rotation, scale, visibility, and other node properties are pushed to the Filament
entity from an effect that runs on the main thread. **Every node composable** keys each
transform component on its scalar values, so the value is re-applied to the runtime node
**only when the declared value actually changes** — not on an unrelated recomposition:

```kotlin
// From SceneScope.Node()
val node = remember(engine) { Node(engine = engine).apply(apply) }
DisposableEffect(node, position.x, position.y, position.z) {
    node.position = position; onDispose {}
}
DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
    node.rotation = rotation; onDispose {}
}
DisposableEffect(node, scale.x, scale.y, scale.z) {
    node.scale = scale; onDispose {}
}
DisposableEffect(node, isVisible) { node.isVisible = isVisible; onDispose {} }
```

Keying on the components means a recomposition that did **not** change a transform leaves the
runtime node untouched — so a transform that a gesture or a frame-loop driver wrote directly on
the node survives the recomposition. The geometry and media nodes (`CubeNode`, `TextNode`, …) use this component-keyed idiom for their transforms too; their `SideEffect` now only carries diffed geometry/material updates (and idempotent text/bitmap setters).

Because these effects run on the main thread after composition, Filament's JNI calls (which
*must* happen on the main thread) are naturally satisfied.

### 3. Scene-level sync via `snapshotFlow`

The `SceneView` composable uses a `LaunchedEffect` that watches `scopeChildNodes` (a
`SnapshotStateList<Node>`) through `snapshotFlow`. Every time the Compose snapshot system
detects an add or remove, the diff is forwarded to `SceneNodeManager`:

```kotlin
LaunchedEffect(nodeManager) {
    var prevNodes = emptyList<Node>()
    snapshotFlow { scopeChildNodes.toList() }.collect { newNodes ->
        (prevNodes - newNodes.toSet()).forEach { nodeManager.removeNode(it) }
        (newNodes - prevNodes.toSet()).forEach { nodeManager.addNode(it) }
        prevNodes = newNodes
    }
}
```

`SceneNodeManager` itself is straightforward — it calls `scene.addEntities()` and
`scene.removeEntities()` on the Filament `Scene`, wires up child-node listeners, and
maintains an idempotent `managedNodes` set to prevent double-add/remove.

---

## Threading model

!!! danger "Main thread only"
    **All Filament JNI calls must execute on the main (UI) thread.** Calling
    `modelLoader.createModel*`, `materialLoader.*`, or any Filament API from a background
    coroutine can cause a native crash (often in `libfilament-jni.so`).

### How the threading works in practice

- **`Dispatchers.IO`**: read the file bytes (assets, network).
- **Main thread**, then:
    - `createModelInstance` (Filament JNI);
    - keyed `DisposableEffect` and `SideEffect` (property updates);
    - `withFrameNanos { }` (render loop).

**`rememberModelInstance`** demonstrates the correct pattern:

1. `produceState` launches on the main thread's coroutine context, keyed on the loader and
   the file location.
2. The suspend `modelLoader.loadModelInstance(fileLocation)` reads the bytes on
   `Dispatchers.IO`, converts other formats off the main thread, and makes the Filament
   `AssetLoader` calls back on `Main`.
3. A `DisposableEffect` destroys the model when the key changes or the composable leaves the
   composition.

```kotlin
// Simplified from SceneView.kt: the real overloads also take a ModelUnit and a resource resolver
@Composable
fun rememberModelInstance(modelLoader: ModelLoader, fileLocation: String): ModelInstance? {
    val instance = produceState<ModelInstance?>(initialValue = null, modelLoader, fileLocation) {
        // Bytes on IO, conversion off Main, Filament JNI back on Main
        value = modelLoader.loadModelInstance(fileLocation)
    }.value
    DisposableEffect(instance) {
        onDispose { instance?.let { modelLoader.destroyModel(it.model) } }
    }
    return instance
}
```

**The render loop** runs on `Main` via Compose's `withFrameNanos`, which is backed by
`Choreographer` frame callbacks. Under the default `FrameRatePolicy.OnDemand` it has two halves —
a parked half and a drawing half:

```kotlin
LaunchedEffect(engine, renderer, view, scene) {
    while (true) {
        when {
            // Parked: suspends on the snapshot, schedules nothing, and is resumed by the
            // apply that publishes the next change. Not a `delay(16)` poll.
            !shouldRender.value && frameRateGate.isSettled -> awaitRenderingEnabled(shouldRender)

            else -> withFrameNanos { frameTimeNanos ->
                // all of this executes on Main, on every tick, whatever the policy
                modelLoader.updateLoad()
                nodes.forEach { it.onFrame(frameTimeNanos) }
                // only the GPU submit is gated
                if (frameRateGate.shouldRender(active = isSceneFrameActive(/* pull sources */), frameTimeNanos = frameTimeNanos)) {
                    if (renderer.beginFrame(swapChain, frameTimeNanos)) {
                        renderer.render(view)
                        renderer.endFrame()
                    }
                    frameRateGate.didRender(frameTimeNanos)
                }
            }
        }
    }
}
```

Two kinds of source feed the gate, and the split is the whole design:

- **Push** — one-shot events that call `requestRender()` once and are done: a touch, a node
  transform write, a node attached or detached, a surface created or resized, a lifecycle resume,
  `Node.requestRender()` / `RenderInvalidator.requestRender()`.
- **Pull** — *states* that stay true across many frames and send no event of their own, asked once
  per tick: a gesture in flight, a camera manipulator still moving or still owing frames, a playing
  animation, a decoding video, an unfinished async load, an active mirrorer, a pending auto-fit.

Only the gate's dirty flag is snapshot state; the settle window (`owesSettle`, deadline, and
minimum presented-frame floor) uses plain non-snapshot fields. Making them
observable too would apply a snapshot 60 times a second on every rendering scene, which is exactly
the cost this design exists to remove.

`FrameRatePolicy.Continuous` short-circuits both halves — the loop never parks and the gate always
says yes — which is the pre-4.38.0 behaviour verbatim.

!!! tip "Safe async loading for imperative code"
    Outside of composables, use `modelLoader.loadModelAsync(fileLocation) { model -> ... }` (or `loadModelInstanceAsync`).
    File I/O runs off the main thread, and the callback is delivered on `Dispatchers.Main`, so it is safe for Filament calls.

---

## Resource lifecycle

The Android engine and resource helpers below register a `RememberObserver` when they
acquire a resource during composition. Compose calls `onForgotten` on removal or
`onAbandoned` if it discards the composition before applying its effects. Both callbacks run
the resource's cleanup.

### Engine and loaders

| Resource | Created by | Cleanup |
|---|---|---|
| Engine and EGL context | `rememberEngine()` | Releases the composition's reference. The default engine stays alive for reuse. A custom engine and its context are destroyed once the backend is idle. |
| Model loader | `rememberModelLoader(engine)` | Releases models and gltfio resources after pending loads settle. |
| Material loader | `rememberMaterialLoader(engine)` | Cancels pending loads and destroys owned material instances and materials. |
| Environment loader | `rememberEnvironmentLoader(engine)` | Releases environments and defers GPU prefilter teardown until the backend is idle. |
| Renderer, view, scene | `rememberRenderer(engine)`, `rememberView(engine)`, `rememberScene(engine)` | Releases the renderer once the backend is idle, destroys the view with its SDK color grading, and destroys the scene. |

### Nodes

Every node composable calls `NodeLifecycle`, which:

1. **On enter:** attaches the node to the scene via `SceneNodeManager.addNode()`.
2. **On exit:** detaches the node synchronously, then calls `node.destroy()` which releases
   the Filament entity and all associated components (transform, renderable, light, etc.).

### Model instances

`rememberModelInstance` returns `null` while loading and a `ModelInstance` once ready. It
destroys the underlying `Model` via `modelLoader.destroyModel(it.model)` when the location
changes or the composable leaves the tree; `ModelLoader` also tracks and destroys any remaining
registered models when the loader itself is disposed.

!!! info "No manual cleanup needed"
    If you use the composable API (`SceneView { }` + node composables), you never need to call
    `destroy()` yourself. Resource cleanup follows the Compose tree automatically.

---

## Scene rendering pipeline

Every frame follows this sequence:

```text
 1.  Compose recomposition
     └─ keyed DisposableEffect / SideEffect pushes changed node properties to Filament entities

 2.  Choreographer frame callback (withFrameNanos)
     ├─ modelLoader.updateLoad()         ← finishes async resource loads
     ├─ node.onFrame(frameTimeNanos)     ← per-node frame tick (animations, etc.)
     ├─ CameraManipulator.update()       ← orbit/pan/zoom from gestures
     │   └─ cameraNode.transform = ...   ← updates Filament camera transform
     ├─ renderer.beginFrame / render / endFrame
     │   └─ Filament PBR pipeline:
     │       ├─ Shadow map passes
     │       ├─ Color pass (PBR shading, IBL, fog)
     │       └─ Post-processing (tone mapping, FXAA, bloom)
     └─ onFrame callback                 ← user-supplied per-frame hook (fires when a frame was presented)

 3.  Result composited onto SurfaceView or TextureView
```

For AR scenes (`ARSceneView`), step 2 additionally:

- Calls `session.update()` to get the latest ARCore `Frame`.
- Updates the camera projection and view matrix from the ARCore `Camera` pose.
- Runs `LightEstimator` to adjust the main light and environment from the real-world
  lighting conditions.
- Feeds the camera texture stream to `ARCameraStream` for the passthrough background.

---

## Module boundaries

On Android, the core SDK is split across Gradle modules with a strict dependency direction:

| Module | Contains | Depends on |
|---|---|---|
| `sceneview-core/` | KMP shared math, collision, geometry, animations, mesh format parsers | No Android/Filament dependency |
| `sceneview/` | `SceneView`, `SceneScope`, `SceneNodeManager`, `Node`, `ModelNode`, `LightNode` and the other base nodes, `ModelLoader`, engine utilities, `CollisionSystem`, `CameraManipulator` | `sceneview-core/` (no ARCore dependency) |
| `arsceneview/` | `ARSceneView`, `ARSceneScope`, `ARCameraNode`, `AnchorNode`, `PoseNode`, `AugmentedImageNode`, `TrackableNode`, `ARSession`, `ARCameraStream`, `LightEstimator`, `PlaneRenderer` | `sceneview/` and the ARCore SDK |

### `sceneview/` — pure 3D

Contains everything needed for 3D rendering without AR: the `SceneView` composable,
`SceneScope` DSL, all base node types, model/material/environment loaders, the collision
system, gesture detectors, and camera manipulation. Has **zero dependency on ARCore**.

Artifact: `io.github.sceneview:sceneview`

### `arsceneview/` — AR layer

Depends on `sceneview/` and adds:

- **`ARSceneView`** composable — manages the ARCore `Session` lifecycle, camera stream, and
  light estimation.
- **`ARSceneScope`** — extends `SceneScope` with AR-specific node composables like
  `AnchorNode`, `PoseNode`, `AugmentedImageNode`, `HitResultNode`,
  `AugmentedFaceNode`, `CloudAnchorNode`, and `TrackableNode`.
- **`ARCameraNode`** — syncs the Filament camera with the ARCore camera pose **and projection**
  each frame. Both are owned by ARCore and re-derived from the physical camera's intrinsics, so
  unlike a plain `CameraNode` its `focalLength` has no effect and `updateProjection()` restores
  ARCore's matrix rather than building one from a lens. `near` / `far` are honored.
- **`ARSession`**, **`ARCameraStream`**, **`LightEstimator`**, **`PlaneRenderer`** —
  ARCore integration utilities.

Artifact: `io.github.sceneview:arsceneview`

!!! note "Scope inheritance"
    `ARSceneScope` extends `SceneScope`, so all base node composables (`ModelNode`,
    `LightNode`, `CubeNode`, etc.) are available inside `ARSceneView { }` blocks. AR-specific
    nodes are only available at the `ARSceneScope` level, not inside nested `NodeScope`
    child blocks.

---

## Retired platforms

See [End of life](end-of-life.md) for Apple, Flutter and React Native support.
