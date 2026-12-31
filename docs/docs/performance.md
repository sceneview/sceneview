---
description: "Profile and optimize SceneView 3D and AR scenes on Android: per-frame allocations, model and texture budgets, lights, post-processing, Compose integration, AR callbacks and device tiers."
---

# Performance Guide

Ship smooth 60fps 3D and AR experiences on Android. This guide covers profiling,
asset optimization, scene tuning, Compose best practices, and device-tier strategies
for the SceneView SDK.

---

## Hot Paths & Allocation-Free APIs

A frequent performance bug in SceneView apps is that **getters that decompose a matrix
or allocate are easy to call once per frame by accident.** They cost almost nothing
when called occasionally, so the cost is invisible in code review — but in a
render-rate loop they melt your frame budget.

!!! danger "The rule"
    **Never call a decomposing or allocating getter inside `onFrame`,
    `onSessionUpdated`, an `update` closure, a `requestAnimationFrame` tick, or any
    other per-frame loop.** Read once, cache outside the loop, or use the
    allocation-free overload. While it renders, the frame loop runs at the display refresh
    rate, typically **60 to 120 times per second**: one stray `FloatArray(16)` there is
    60 to 120 garbage arrays per second per call site, and thousands once it sits inside a
    per-node loop.

### Why it matters

Three distinct failure modes, all from the same root cause:

- **Float drift.** Decomposing a matrix into components and recomposing it every
  frame is lossy. Individual `Node` TRS setters (`position`, `quaternion`, `scale`)
  update cached components directly without decomposing; by contrast, repeatedly
  writing a raw `node.transform` decomposes the matrix back into cached TRS
  components on each write, which can introduce polar-decomposition drift over
  many frames.
- **GC sawtooth.** Per-frame allocation produces the classic memory-profiler
  sawtooth: allocate → GC pause → jank. It is worst on **iOS Safari / mobile web**,
  where the JS heap is small and a collection mid-`rAF` drops a frame outright.
- **JNI / bridge thunks.** Each `Node` component setter pushes to Filament's
  `TransformManager` once; changing `position`, `quaternion`, and `scale`
  separately in the same tick issues three JNI calls instead of one.

### Cheat sheet — avoid in the hot path → use instead

=== "Android (Kotlin / Compose)"

    | Avoid per frame | Use instead | Why |
    |---|---|---|
    | Setting `node.position`, `node.quaternion`, and `node.scale` all separately in the same frame | Build a `Transform` (`Mat4`) and assign `node.transform = …` **once** when updating all three together (or stick to component setters when animating only one) | Each component setter pushes a separate JNI transform update; note that `node.transform = …` decomposes once to keep cached TRS in sync |
    | `Mat4.toColumnsFloatArray()` for a per-frame uniform / `TransformManager.setTransform` upload | `Mat4.copyColumnsInto(scratch)` into a reused `FloatArray(16)` (also `Mat3.copyColumnsInto`) | `toColumnsFloatArray()` allocates a fresh array every call |
    | `slerp(startTransform, endTransform, …)` when you already hold the TRS components | the TRS-tuple overload `slerp(startPosition, startQuaternion, startScale, …)` | The `Transform` overload runs **6 matrix decompositions** per call |
    | Re-loading a model / re-creating a node per recomposition | `rememberModelInstance(modelLoader, "models/x.glb")`, `rememberNode { … }` | They cache and marshal Filament JNI onto the main thread for you |

    `node.worldPosition` / `worldQuaternion` / `worldScale` / `worldRotation` are
    **now cached** — reading them per frame is fine. They invalidate
    automatically when the transform or parenting changes.

=== "AR (ARCore)"

    | Avoid per frame | Use instead | Why |
    |---|---|---|
    | `pose.transform` inside `onSessionUpdated` | `pose.toTransform(scratch)` with a reused `FloatArray(16)`, or `pose.position` / `pose.quaternion` / `PoseNode` setters | `Pose.transform` uses a `ThreadLocal` scratch buffer but still builds a new `Transform` (`Mat4`); `toTransform(scratch)` avoids the `ThreadLocal` lookup, and `PoseNode` setters avoid extra matrix work |
    | Allocating collections — `frame.getUpdatedPlanes().map { … }`, `listOf(...)`, `filter` — every frame | Hoist the references out of the callback; iterate without building new lists | `onSessionUpdated` runs every frame; per-frame collections are pure GC pressure |

    Anchor / `PoseNode` setters already do the matrix work internally — let them,
    rather than reading `pose.transform` yourself.

=== "KMP collision (sceneview-core)"

    | Avoid per frame | Use instead | Why |
    |---|---|---|
    | A fresh `Ray(origin, direction)` per pick/cast | Reuse one `Ray` and `setOrigin(...)` / `setDirection(...)` | Each `Ray` and each `getOrigin()` / `getDirection()` returns a **new `Vector3` copy** |
    | Allocating per triangle in a mesh-intersection loop | Reuse scratch `Vector3` / arrays across the loop | Triangle loops run thousands of iterations per cast |

=== "Web (Filament.js)"

    | Avoid per frame | Use instead | Why |
    |---|---|---|
    | Fresh `[x, y, z]` / `float3(...)` / mat4 array literals every `requestAnimationFrame` tick | Preallocate scratch arrays once and **mutate in place** before the call | Filament.js reads the array synchronously, so reuse is safe; fresh literals = GC sawtooth on Safari |

    SceneView's own `OrbitCameraController` already does this — it keeps
    `eyeScratch` / `centerScratch` / `upScratch` and rewrites them per frame instead
    of allocating. Follow the same pattern in your render loop.

### One-line takeaway

> Per-frame code reads cached values (the `world*` getters are cached) and writes whole
> transforms. If a getter returns a fresh array or object, or decomposes a matrix
> (`pose.transform`), hoist it out of the loop or use its allocation-free overload.

---

## Measuring Performance

Before optimizing, measure. Guessing where time is spent leads to wasted effort.

### Frame budget

At 60fps your app has **16.6ms per frame** for everything: CPU logic, GPU rendering,
Compose layout, and ARCore tracking. Anything over that budget causes dropped frames
and visible jank.

!!! info "The 16.6ms rule"
    60fps = 1000ms / 60 = **16.6ms per frame**. That includes CPU work, GPU rendering,
    and any Compose recomposition. Aim for headroom — target **12ms** so spikes don't
    push you over.

### Android Studio Profiler

Use the built-in profiler in Android Studio to identify bottlenecks:

- **CPU Profiler** — look for long `onFrame` or `onSessionUpdated` calls, excessive
  allocations, or blocking I/O on the main thread.
- **Android GPU Inspector (AGI)**, a separate tool — GPU-bound frames and fragment shader
  cost. The **Debug GPU overdraw** developer option does not cover the 3D scene: it colors
  Android views, not what Filament draws.
- **Memory Profiler** — watch for repeated allocations each frame (GC pauses cause
  jank). Look for leaked `ModelInstance` or `Material` objects.

### In-app frame stats

From 4.88, put `DebugOverlay()` inside either scene block. The example uses the
scope member directly. Your app can keep its own frame callback.

```kotlin
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProfiledScene() {
    SceneView(Modifier.fillMaxSize()) {
        DebugOverlay()
        // nodes here
    }
}
```

The counter includes content nodes and their descendants, including the nodes of a model.
It excludes the view's own lights, camera and stage. Frame time measures the interval between
presented frames. For GPU time use [Android GPU Inspector](https://developer.android.com/agi).

The overlay refreshes at 4 Hz while drawing. After 1.2 seconds without a presentation it
shows `idle` and sleeps until another frame arrives. A live AR camera usually keeps presenting.
On a transparent scene use `SurfaceType.TextureSurface` to keep Compose visible over the scene.
For a custom display use `DebugOverlay { stats -> Text("${stats.nodeCount} nodes") }`.

!!! tip "Quick frame-time check"
    Use `adb shell dumpsys gfxinfo <package>` for a quick frame-time histogram
    without any code changes. It counts the Android UI frames only: with the default
    `SurfaceType.Surface`, the 3D frames are drawn outside them, so use `DebugOverlay` for those.

---

## Model Optimization

Models are usually the biggest performance lever. A poorly optimized model can
single-handedly destroy your frame rate.

### Polygon count

| Target | Triangle budget |
|---|---|
| Interactive objects | < 100K triangles |
| Hero/showcase models | < 200K triangles (high-end only) |
| Background/environment | < 50K triangles |

!!! warning "Triangles add up fast"
    A single model might be 50K triangles, but if you have 10 in the scene that is
    500K — well beyond mobile budgets. Always count **total scene triangles**.

**Reduction tools:**

- **Blender** — Decimate modifier (collapse or un-subdivide)
- **meshoptimizer** — `meshopt_simplify` for automated LOD generation
- **gltfpack** — CLI tool that simplifies, compresses, and optimizes glTF/GLB files

Use **LOD (Level of Detail)** when available: show high-poly when the camera is close,
swap to low-poly at distance. This cuts the triangle count of distant objects.

### Textures

Textures consume the most GPU memory and bandwidth on mobile.

| Rule | Recommendation |
|---|---|
| Format | **KTX2** with Basis Universal compression |
| Max size | **2048x2048** for mobile (1024x1024 for low-end) |
| Mipmaps | Always enable for objects viewed at varying distances |
| Channels | Use single-channel textures for roughness/metallic, not full RGBA |

!!! tip "KTX2 saves memory and load time"
    KTX2 with Basis Universal (ETC1S or UASTC) compresses textures 4-8x compared to
    raw PNG/JPEG, and they stay compressed in GPU memory. Convert with
    `toktx --t2 --bcmp input.png output.ktx2`.

### File size

Smaller files mean faster loading and less memory pressure:

| Target | Size |
|---|---|
| Interactive models | < 10MB |
| Hero/showcase models | < 50MB |
| Quick-load previews | < 2MB |

**Optimization checklist:**

- [x] Use **GLB** (binary glTF) instead of glTF + separate .bin/.png files
- [x] Compress geometry with **Draco or meshopt**, not both: `gltfpack` writes meshopt and cannot read Draco-compressed input
- [x] Strip unused animations, blend shapes, and extra UV sets
- [x] Run `gltfpack` on the uncompressed GLB as a final optimization pass

```bash
# Example: optimize a model with gltfpack
gltfpack -i model.glb -o model_optimized.glb -tc -cc -si 0.5
# -tc = KTX2 (BasisU) textures, -cc = meshopt compression with a higher ratio, -si = simplification ratio
```

---

## Scene Optimization

### Limit draw calls

Each visible node typically generates one or more draw calls. On mobile, aim for
**fewer than 100 draw calls** per frame.

- **Fewer separate nodes** = fewer draw calls. Merge static geometry in your 3D
  tool before export.
- **Use instancing** for repeated objects (trees, rocks, particles). Filament
  supports GPU instancing for identical meshes.
- **Frustum culling** is automatic in Filament — objects outside the camera view
  are not rendered. But they still cost CPU time if they exist as nodes.

!!! example "Merge before export"
    If you have 50 static building meshes in Blender, join them into one object
    before exporting to GLB. This turns 50 draw calls into 1.

### Lights

Lights are one of the most expensive parts of a scene. Each additional light
increases per-fragment shading cost.

| Light type | Cost | Recommendation |
|---|---|---|
| Directional (sun) | Low | Use 1 as your main light |
| Point / Spot | Medium | Limit to 2-3 total |
| Shadow-casting | High | Limit to 1-2 lights with shadows |

```kotlin
val mainLight = rememberMainLightNode(engine) {
    intensity = 20_000f
    // Shadows on the main light only
}
```

!!! tip "Use IBL instead of many point lights"
    Image-Based Lighting (IBL) from an HDR environment map provides realistic ambient
    lighting at nearly zero per-frame cost. One directional light + IBL covers most
    use cases better than 5+ point lights.

```kotlin
// Decoded off the main thread; null while it loads, or if the file is missing
val environment = rememberHDREnvironment(environmentLoader, "environments/studio.hdr")
    ?: rememberEnvironment(environmentLoader)
```

### Post-processing

Post-processing effects look great but eat into your frame budget:

| Effect | Relative cost | Notes |
|---|---|---|
| Bloom | Medium | Acceptable on mid-tier and above |
| Depth of Field | Medium | Use sparingly, mainly for screenshots |
| SSAO | High | Most expensive — skip on low-end devices |
| Anti-aliasing (FXAA) | Low | Cheap, usually worth enabling |

Measure the real cost on your target devices with Android GPU Inspector.

!!! warning "SSAO on budget devices"
    Screen-Space Ambient Occlusion is the most expensive post-process effect. On
    low-end devices it can take a large share of the 16.6ms frame budget on its own.
    Disable it on devices below your mid-tier threshold.

### Adaptive quality on Android (4.89, experimental)

If turning a model feels slow, try `SceneView(renderQuality = RenderQuality.Adaptive)`.
Each scene starts at `Default` and measures the time between frames it presents under the
finger. After two or more slow intervals, the next touch can start at 67% resolution on each
axis, then 50% if still slow. These are trial settings. If the scene spends most of its time
on geometry, drawing fewer pixels may save little. The scene goes back to the last useful
setting if the trials save less than 15%.

The resolution stays steady through the gesture. After release it moves halfway back, then
returns to full on the second presented frame. Lighting and antialiasing stay the same,
including 4× MSAA on a see-through stage. A camera path or a shadow finishing in the background
cannot trigger a reduction on its own. The target is 30 fps or a lower `maxFps` you set.

To share the preset, provide it above the scenes that should use it.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.LocalRenderQuality
import io.github.sceneview.RenderQuality
import io.github.sceneview.SceneView

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProductViewer() {
    CompositionLocalProvider(LocalRenderQuality provides RenderQuality.Adaptive) {
        SceneView(frameRatePolicy = FrameRatePolicy.OnDemand(maxFps = 30)) { /* Your nodes */ }
    }
}
```

An explicit `renderQuality` wins. `ARSceneView` ignores the provider. Software rendering and
direct `view.applyRenderQuality` calls skip adaptation.

When a visible `SplatNode` adjusts its own detail, the whole scene stays at full resolution.
Otherwise the scan could spend the savings on extra splats that slow the scene down again
on release. This also applies to the comparisons below. Small scans drawn in full and scans
with `adaptiveDetail = false` leave resolution control to `Adaptive`.

For a comparison, leave `Adaptive` selected and provide `LocalAdaptiveSavings` alongside
`LocalRenderQuality`. Try one setting at a time, keeping the same stage, model and camera.
All four names come from `io.github.sceneview`.

| Provide with `LocalAdaptiveSavings provides …` | During the touch |
|---|---|
| `AdaptiveSavings(resolutionScale = 0.67f)` or `AdaptiveSavings(resolutionScale = 0.5f)` | Fixed scale |
| `AdaptiveSavings(hardShadows = true)` | PCF for cast shadows. The stage's contact shadow stays in place. |
| `AdaptiveSavings(noAmbientOcclusion = true)` | SSAO off |
| `AdaptiveSavings(noAntiAliasing = true)` | FXAA or the stage's MSAA off |
| `null` | Learn from the preceding gestures |

Use `RenderQuality.Default` for the baseline. Let uploads and the ground shadow finish first.
Keep the scene mounted across three short drags per setting. Record `SceneView`'s `onFrame`
intervals for each drag separately and check the first two frames after release. A whole-run
FPS average includes the idle gaps. Avoid writing Compose state from the observer. In debug
builds `adb logcat -s SceneView` shows which options changed.

---

## Compose Integration

SceneView is a Jetpack Compose library, so Compose performance rules apply directly.

### Avoid unnecessary recompositions

Recomposition during rendering can cause frame drops. Follow these rules:

```kotlin
// BAD — allocates a fresh Position on every recomposition and prevents Compose skipping
SceneView(/* ... */) {
    ModelNode(
        modelInstance = model,
        position = Position(0f, 1f, 0f)  // new object every recomposition!
    )
}

// GOOD — stable reference across recompositions
val position = remember { Position(0f, 1f, 0f) }

SceneView(/* ... */) {
    ModelNode(
        modelInstance = model,
        position = position
    )
}
```

!!! danger "No allocations in the composition body"
    Avoid allocating new `Position`, `Rotation`, or `Scale` objects directly inside
    `SceneView { }` without `remember`. Each recomposition allocates a fresh `Float3`
    instance and prevents Compose from skipping unchanged subtrees.

**Key rules:**

- Use `remember` for stable `Position`, `Rotation`, and `Scale` references
- Use `key` on model instances to avoid unnecessary reload when list order changes
- Use `derivedStateOf` when computing values from other state

### Share the Engine and loaders

With default factories, `rememberEngine()` already shares a single process-wide Filament
`Engine` across screens. Avoid passing custom per-screen `engineCreator` factories, and
hoist `ModelLoader`, `MaterialLoader`, and `EnvironmentLoader` when sharing cached assets
across destinations:

```kotlin
// At the app/activity level
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val materialLoader = rememberMaterialLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

// Share across all scenes via CompositionLocal or parameter passing
SceneView(engine = engine, modelLoader = modelLoader, /* ... */) { }
```

!!! failure "One Engine per app — not per screen"
    Creating multiple `Engine` instances via custom factories wastes GPU memory and can cause
    crashes on devices with limited resources. Rely on `rememberEngine()`'s shared default or
    create one engine at the top level and pass it down.

### The first 3D frame

Part of what the first `rememberEngine()` and `rememberModelLoader()` do inside their
composition can run on a background thread instead: loading Filament's native
libraries, initializing the GPU driver, creating the shared EGL context, and building
the Basis Universal tables gltfio's texture loader needs. `EngineWarmUp` does it;
`rememberEngine()` then takes the prepared context. The `Engine` itself is still built
on the main thread: Filament ties an engine to the thread that creates it. To build the
tables, the warm-up creates a short-lived engine of its own on its thread (no-op
backend) and destroys it there. On a Pixel 7a this took a 3D board's first frame from
238 to 184 ms.

It is **opt-in**, because every launch that runs it pays for it — about 60–80 ms of
background CPU, the GPU driver loaded, one small EGL context held — even a launch that
never shows 3D. Start it where a 3D screen is likely to follow, from any thread:

```kotlin
EngineWarmUp.start()   // when the user heads for the 3D screen, or in Application.onCreate()
```

or at app startup without code, by listing its initializer in your manifest:

```xml
<provider
    android:name="androidx.startup.InitializationProvider"
    android:authorities="${applicationId}.androidx-startup"
    android:exported="false"
    tools:node="merge">
    <meta-data
        android:name="io.github.sceneview.EngineWarmUpInitializer"
        android:value="androidx.startup" />
</provider>
```

Started at app startup, the warm-up competes with your app's own startup. With a 3D
first screen, measured over 14 cold starts each on a Pixel 10 Pro XL, the 3D frame fell
from 194 to 151 ms but time to first frame rose from 134 to 149 ms. On a Pixel 7a,
the 3D frame went from 238 to 184 ms and time to first frame from 140 to 145 ms, within
noise. If the 3D screen is not the first one, start the warm-up once the first frame is
drawn rather than in `Application.onCreate()`.

A prepared context that no engine takes within 5 seconds is released; the libraries
and tables stay loaded.

`rememberModelLoader(engine)` defers gltfio's resource loader, material provider
and asset loader until the first model or direct access. A synchronous call to
`createModelInstance`, `createModel` or `createInstancedModel` during initial
composition still pays for that setup and glTF parsing before the first frame,
even inside `remember { }`. Use
`rememberModelInstance` or the suspending `loadModelInstance` / `loadInstancedModel`
to let the scene draw while the model loads.

`rememberMaterialLoader(engine)` creates its own
[ubershader provider](https://google.github.io/filament/dup/gltfio.html)
on the main thread during composition. Its cost also appears in an empty scene.

#### Trace a slow first screen on Android

Record a [system trace](https://developer.android.com/topic/performance/tracing/custom-events)
of a profileable release build. Start recording before navigation and include your
app's package in [Perfetto's `atrace_apps`](https://perfetto.dev/docs/getting-started/atrace#recording-the-trace).

1. Open a screen with only `SceneView { }` in a fresh process. Leave and reopen it
   in the same process with the shared engine and libraries already loaded.
2. Repeat in another fresh process with a local `ModelNode("models/chair.glb")`.
   Keep the same device, build settings and warm-up policy across runs.
3. Find the longest gap between UI frames during navigation. Search for `SceneView.`
   on the main thread. Each parent includes its nested sections. Count that time only once.

| Section after `SceneView.` | What it measures |
|---|---|
| `acquireEngine` | Look for `loadLibraries`, the warm-up handoff (`takeEglContext`), its fallback (`createEglContext`) and `createEngine`. A retained engine skips creation. |
| `modelLoader` | Creating the Kotlin `ModelLoader`. |
| `resourceLoader` | On first use, a wait for the warm-up thread's texture tables can precede `createResourceLoader`. |
| `materialLoader`, `materialProvider`, `bundledMaterial` | Creating the loader includes its ubershader provider. Bundled materials load on demand. |
| `view`, `environmentLoader`, `environment` | Look inside for `colorGrading`, the default lighting file read (`readIbl`) and the Filament call that consumes it (`createIbl`). |
| `renderer`, `scene`, `camera`, `mainLight`, `fillLight` | Creating the other default scene objects. |
| `createSwapChain`, `resizeFence` | Connecting the surface and waiting for pending backend work. The initial size also triggers a resize. |
| `createAsset`, `asyncBeginLoad` | Creating a model and starting its resource load. The first `createAsset` can include `modelProvider`. |

`ARSceneView` shares the engine, loader, surface and submission sections. Its own view,
environment and camera have none.

For each `SceneRenderer`, `SceneView.firstSubmit` starts after the first successful
`beginFrame` and ends when `endFrame` returns. Filament can accept two frames
while the GPU is still working on the first. Compare submissions with a screen
recording or the surface's presentation track. Measure time to visible content
and time to the fully textured model separately.

With `EngineWarmUp`, check `loadLibraries`, `warmEglContext` and `warmTextureTables`
on the warm-up thread for overlap with main-thread waits. Check the scheduling
track to distinguish CPU work from time waiting to run. For gaps outside these
sections, use [composition tracing](https://developer.android.com/develop/ui/compose/tooling/tracing)
and sampled call stacks to investigate Compose work and class loading.

### Lazy loading

Load models on-demand rather than all at startup:

```kotlin
// rememberModelInstance loads asynchronously and returns null while loading
val model = rememberModelInstance(modelLoader, "models/character.glb")

SceneView(/* ... */) {
    if (model != null) {
        ModelNode(modelInstance = model)
    } else {
        // Show a placeholder while loading
        CubeNode(materialInstance = placeholderMaterial)
    }
}
```

- `rememberModelInstance` handles async loading and main-thread marshaling correctly
- Show placeholder geometry (a simple cube or spinner) while the model loads
- For imperative code outside Compose, use `modelLoader.loadModelInstanceAsync`

!!! warning "Threading: Filament calls must be on the main thread"
    Never call `modelLoader.createModel*` or `materialLoader.*` from a background
    coroutine. `rememberModelInstance` handles this automatically. For imperative
    code, use `loadModelInstanceAsync`.

### Idle scenes stop rendering by themselves

**Since 4.38.0 this is the default and there is nothing to configure.** A `SceneView` used to
render every vsync for as long as it was composed, whether or not anything had changed: Compose's
frame clock does not idle on its own, so a screen showing a static model — a product viewer nobody
is touching, a board game between turns — kept the GPU drawing an identical frame 60 or 120 times
a second. On devices whose Choreographer keeps ticking a visually static UI that is a measurable
source of battery drain and thermal throttling.

`frameRatePolicy` now decides when a frame is submitted, and it defaults to
`FrameRatePolicy.OnDemand()`:

```kotlin
SceneView { /* … */ }                                            // OnDemand() — the default
SceneView(frameRatePolicy = FrameRatePolicy.Continuous()) { }     // a frame every vsync
SceneView(frameRatePolicy = FrameRatePolicy.Continuous(30)) { }   // a steady 30 fps
SceneView(frameRatePolicy = FrameRatePolicy.OnDemand(30)) { }     // on demand, never above 30 fps
```

Under `OnDemand` the library tracks what makes the picture change, so the call site computes
nothing. It holds full cadence while **any** of these is true — a touch in flight, a camera
manipulator still coasting or easing, a playing glTF animation, a smooth transform, a `VideoNode`
or `ViewNode` whose surface just received a frame, a sorting `SplatNode`, an async model or
environment load
(`ModelLoader.isLoading`), an active `surfaceMirrorer`, a pending auto-center or auto-fit —
and it wakes on every one-shot change: a node added, moved or removed, a surface resize, a
lifecycle resume. A **recomposition is not one of them**: an invalidation comes from the thing
that changed, not from the fact that the composable ran again — so a counter that writes Compose
state from `onFrame` recomposes once per submitted frame and measures its own work.
Once everything stops it draws a short tail of settle frames
(Filament finalizes texture uploads, IBL and shadow work across several frames) and then **parks**:
the loop suspends on the snapshot rather than polling, so an idle scene schedules no work at all —
no GPU frame *and* no periodic CPU wake-up.

The wake-up is immediate, not one poll tick later: the snapshot apply that publishes the change
resumes the loop directly, so a touch on a parked scene reaches the screen on the next vsync.

Pausing all clips or hiding a model lets an otherwise idle scene sleep. A hidden model catches
up to the elapsed animation time on its first visible frame. Playback continues while hidden
if the file contains lights or the scene uses one of its cameras. An app's `node.onFrame`
callback still asks for frames even when the node is hidden.

!!! warning "Direct Filament edits are the one thing `OnDemand` cannot see"
    Setting a `MaterialInstance` parameter with Filament's own `setParameter`, changing a light
    through `LightManager`, or otherwise mutating a Filament object happens **below** the library's
    bookkeeping. Nothing in the scene graph changed, so nothing invalidates and your edit is not
    drawn. Say so explicitly:

    ```kotlin
    // From a node you already hold:
    node.requestRender()

    // From anywhere else — and before any PixelCopy / screenshot of the surface:
    val invalidator = rememberRenderInvalidator()
    SceneView(renderInvalidator = invalidator) { /* … */ }
    // later, after the edit
    materialInstance.setParameter("baseColorFactor", 1f, 0f, 0f, 1f)
    invalidator.requestRender()
    ```

!!! warning "`onFrame` cannot be what keeps the loop awake"
    It fires once per **submitted** frame, after `endFrame`. The image can appear later. A callback
    that advances an animation clock or steps a simulation and relies on nothing but its own next
    invocation stops the first time the scene parks, and never restarts — the screen freezes on
    open, with a perfectly correct first frame. A node, a light or, from 4.83.1, a material it
    changes asks for one more frame, but the first half second without a change ends that too. A screen that drives motion states it
    (`FrameRatePolicy.Continuous()` while it runs, `OnDemand()` when it pauses) and takes a rising
    edge on the flag that decides, because flipping that flag on a parked loop otherwise changes a
    value nobody is reading. A change the *user* just made is applied **outside** `onFrame` and
    followed by `requestRender()`: written inside, it lands in the next frame, which under
    `OnDemand` never comes.

    A **new or resized surface** is *not* one of these cases: a swap chain is created empty, so
    first attach, app foregrounded, foldable folded or unfolded and split-screen resize all
    present a frame before the loop parks again. You never have to handle a configuration change
    yourself.

!!! info "Migrating from `isRendering`"
    `isRendering: Boolean` is **removed**, with no deprecated overload.
    `isRendering = true` becomes `frameRatePolicy = FrameRatePolicy.Continuous()`. Everything
    else — the `isDirty` state, the `dirtyToken`, the `LaunchedEffect { delay(200) }` window the
    old parameter needed — is now the library's job: **delete it**, do not translate it.

Without a surface, both `SceneView` and `ARSceneView` finish pending resource destruction and
wait for the next surface. With a surface, `ARSceneView` keeps up with the live camera and
takes **no** `frameRatePolicy` parameter. It skips the GPU submit when ARCore returns a duplicate
`Frame.timestamp` **and** nothing in the virtual scene changed. The ARCore session is still
updated every vsync, so tracking, anchors and plane detection are unaffected. What this removes
is the duplicate frame drawn when ARCore returns the same image twice, which is what happens
whenever the loop outruns the camera.

---

## AR-Specific Optimization

AR adds the camera feed and ARCore tracking to your frame budget, leaving less room
for rendering.

### Camera frame processing

`onSessionUpdated` runs **every single frame**. Any work you do here directly
impacts frame rate.

```kotlin
ARSceneView(
    // ...
    onSessionUpdated = { session, frame ->
        // OK once per frame: it returns a new collection, so call it once and reuse the result
        val planes = frame.getUpdatedPlanes()

        // SLOW: don't do this!
        // val bitmap = frame.acquireCameraImage().toBitmap()  // allocation + conversion
    }
)
```

!!! danger "Keep allocations to the minimum in onSessionUpdated"
    This callback runs on every display refresh, typically 60 to 120 times per second.
    Every allocation here adds GC pressure and can drop frames. Cache references outside
    the callback and reuse them.

**Rules for `onSessionUpdated`:**

- Keep allocations to the minimum: one `getUpdatedPlanes()` call per frame is fine, no
  `map`, `filter` or `listOf` on top of it
- Cache plane and anchor references outside the callback
- If you need heavy processing (image analysis, ML), dispatch to a background
  thread and read results on the next frame

### Plane rendering

The AR plane renderer draws detected surfaces with a semi-transparent overlay.
This causes **GPU overdraw** — especially problematic when multiple planes overlap.

```kotlin
ARSceneView(
    planeRenderer = !objectPlaced,  // disable after placement to reduce overdraw
    // ...
)
```

!!! tip "Disable planes after placement"
    Once the user has placed an object, disable `planeRenderer`. This removes
    overdraw from plane visualization and the cost of drawing the planes. The depth that
    hides the marks behind real objects stays on until the session closes. If your app does
    not need it, pass `planeDepthOcclusion = false` as well.

---

## Device Tiers

Not all Android devices are equal. Adapt your scene complexity based on hardware
capability.

| Tier | Example devices | Triangle budget | Post-processing | Shadows |
|---|---|---|---|---|
| **High** | Pixel 8 Pro, Samsung S24, OnePlus 12 | 200K triangles | Full (Bloom, SSAO, DoF) | 2 shadow-casting lights |
| **Mid** | Pixel 6a, Samsung A54, Pixel 7 | 100K triangles | Basic (Bloom only) | 1 shadow-casting light |
| **Low** | Older budget phones, 2GB RAM devices | 50K triangles | None | No shadows |

### Detecting device tier

```kotlin
fun getDeviceTier(context: Context): DeviceTier {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE)
        as ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)

    val totalRamGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)

    return when {
        totalRamGb >= 8.0 -> DeviceTier.HIGH
        totalRamGb >= 4.0 -> DeviceTier.MID
        else -> DeviceTier.LOW
    }
}

enum class DeviceTier { HIGH, MID, LOW }
```

!!! note "RAM is a proxy, not a guarantee"
    Total RAM is a rough proxy for device capability. For more accurate tiering,
    also consider GPU model (`GLES20.glGetString(GLES20.GL_RENDERER)`), Android
    version, and the [Android Performance Tuner](https://developer.android.com/games/sdk/performance-tuner)
    library.

### Applying tiers

```kotlin
val tier = remember { getDeviceTier(context) }

SceneView(
    engine = engine,
    modelLoader = modelLoader,
    // ...
) {
    // Adjust quality based on tier
    val modelPath = when (tier) {
        DeviceTier.HIGH -> "models/character_high.glb"
        DeviceTier.MID -> "models/character_mid.glb"
        DeviceTier.LOW -> "models/character_low.glb"
    }

    val model = rememberModelInstance(modelLoader, modelPath)
    if (model != null) {
        ModelNode(modelInstance = model)
    }
}
```

---

## Performance Checklist

Use this checklist before shipping:

- [ ] **Profile first** — measured with Android Studio Profiler, not guessing
- [ ] **Models** — all models under 100K triangles (per model), total scene under 200K
- [ ] **Textures** — KTX2 compressed, max 2048x2048, mipmaps enabled
- [ ] **File size** — GLB format, geometry compressed (Draco or meshopt), under 10MB for interactive models
- [ ] **Draw calls** — under 100 per frame, static geometry merged
- [ ] **Lights** — 1 directional + IBL, max 2-3 additional point/spot lights
- [ ] **Shadows** — limited to 1-2 shadow-casting lights
- [ ] **Post-processing** — adapted to device tier, SSAO disabled on low-end
- [ ] **Compose** — no allocations in composition body, `remember` for stable refs
- [ ] **Idle scenes** — leave `frameRatePolicy` at its `OnDemand` default; call
      `requestRender()` after any direct Filament edit the scene graph cannot see
- [ ] **Engine** — single shared Engine, ModelLoader, and MaterialLoader
- [ ] **AR callbacks** — no allocations in `onSessionUpdated`
- [ ] **Plane renderer** — disabled after object placement
- [ ] **Device tiers** — different asset quality levels for high/mid/low devices
