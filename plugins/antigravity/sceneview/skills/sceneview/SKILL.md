---
name: sceneview
description: Build 3D and AR with SceneView for Android (Jetpack Compose, Filament, ARCore), web and Compose Multiplatform desktop. SwiftUI, Flutter and React Native are end of life at 4.68.0; their retained references are for existing users only. Skip Unity, Unreal and raw rendering API work.
license: Apache-2.0
metadata:
  author: SceneView
  source: https://github.com/sceneview/sceneview
  last-updated: '2026-12-22'
  keywords: sceneview, 3d, ar, arcore, filament, realitykit, jetpack compose, swiftui, model viewer, augmented reality, 3mf, 3d printing, kotlin multiplatform, kmp, visionos
---

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Published versions stay installable. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

Android (Jetpack Compose), web, and Compose Multiplatform desktop are maintained. Android is Stable; web and desktop are Alpha. Do not recommend the retired packages for new code.

## What SceneView is

SceneView is a declarative 3D and AR SDK. One mental model across every platform:

- **Android** — `SceneView { … }` (3D) and `ARSceneView { … }` (AR) composables.
  Filament renderer. Artifacts: `io.github.sceneview:sceneview:4.82.1` and
  `io.github.sceneview:arsceneview:4.82.1`.
- **Apple (iOS / macOS / visionOS), end of life at 4.68.0** — `SceneView { }` and `ARSceneView { }` SwiftUI
  views from the [`sceneview`](https://github.com/sceneview/sceneview) monorepo
  via Swift Package Manager (tag `4.68.0`). RealityKit renderer.
- **Compose Multiplatform** — `SceneViewer(…)` in `commonMain`
  (`io.github.sceneview:sceneview-compose`). Android and desktop use Filament.
  *Viewer subset only* — model, orbit camera, key light, environment, tap.
  **This façade has no AR, no custom materials, no post-processing.** The retained iOS host
  requires end-of-life SceneViewSwift 4.68.0 and app-side renderer registration.
  `sceneview-compose` is the Compose Multiplatform viewer façade with its own API; Android `io.github.sceneview.*` code needs `io.github.sceneview:sceneview` for 3D or `io.github.sceneview:arsceneview` for AR.
- **Web** — `sceneview-web@4` on npm (Filament.js, 3D only: WebXR is not in the package).
- **Flutter, end of life at 4.68.0** — `flutter_sceneview` plugin (PlatformView bridge; pub.dev name since #2735, directory `flutter/sceneview_flutter/`).
- **React Native, end of life at 4.68.0** — `@sceneview-sdk/react-native@4.68.0` (Fabric bridge).
- **MCP** — `sceneview-mcp` on npm, or hosted at `https://mcp.sceneview.dev/mcp` — gives AI
  agents direct API access from chat.

Nodes are declared as composables / SwiftUI views inside the parent SceneView's
trailing content. No imperative `scene.addChild(node)`.

## Authoritative API reference

**Always treat `llms.txt` in the repo root as the source of truth.** It has the
full signature of `SceneView`, `ARSceneView` and every node composable. If a name is
not in it, do not write that name from memory. URL:
<https://github.com/sceneview/sceneview/blob/main/llms.txt>

When the SceneView MCP server is connected, ask it instead of reading the whole file:
`get_api_surface` returns the published Kotlin signatures by name, `get_sample` a complete
sample, and `validate_code` checks your Kotlin for common mistakes before you show it.

Repo-side `samples/android-demo/src/main/java/io/github/sceneview/demo/demos/`
contains working demos — when in doubt, read the demo, do NOT improvise an API.

## When to use this skill

Trigger on any of:

- "Build me a 3D viewer / AR app in Compose / SwiftUI."
- "Load a `.glb` / `.gltf` / `.usdz` / `.3mf` model in Compose."
- "Open the `.3mf` that ChatGPT / a slicer gave me, in 3D or in AR."
- "Place a model on a detected AR plane / image / face."
- "Render 3D on the web with Filament.js."
- "Bridge a 3D scene to Flutter or React Native."
- "Show the same 3D model from shared `commonMain` code in a Compose Multiplatform app."
- "Convert a 2.x / 3.x SceneView snippet to 4.x."

Skip for plain ARCore-SDK, Sceneform (deprecated), Unity, Unreal, or RealityKit
projects that do NOT use the SceneViewSwift wrapper.

## Open any 3D file — Android

Use **one entry point** for every supported mesh format. Put the file under `src/main/assets/`,
or pass a `content://`, `file://` or HTTPS location to the same helper:
`rememberModelInstance(modelLoader, "models/part.stl", unit = ModelUnit.Millimeters)`.
Import `io.github.sceneview.core.model.ModelUnit`. `ModelLoader.supportedFormats` contains
`GLB`, `GLTF`, `THREE_MF`, `STL`, `OBJ`, `PLY_MESH` (`ModelFormat` in the same package).

| Format | Unit used in the scene | Colours / textures | One-liner (inside a composable) |
|---|---|---|---|
| `.glb` | Metres, fixed by glTF | glTF materials and textures | `rememberModelInstance(modelLoader, "model.glb")` |
| `.gltf` | Metres, fixed by glTF | glTF materials and sibling textures/buffers | `rememberModelInstance(modelLoader, "model.gltf")` |
| `.3mf` | Declared unit → metres; Z-up → Y-up | Object/triangle colours; no textures | `rememberModelInstance(modelLoader, "print.3mf")` |
| `.stl` (ASCII / binary) | Millimetres by default; override with `unit` | Grey mesh; no textures | `rememberModelInstance(modelLoader, "part.stl", unit = ModelUnit.Millimeters)` |
| `.obj` | Millimetres by default; override with `unit` | Grey automatically; `ObjLoader` with an MTL resolver reads colours; no textures | `rememberModelInstance(modelLoader, "part.obj", unit = ModelUnit.Inches)` |
| `.ply` mesh (ASCII / binary) | Millimetres by default; override with `unit` | Vertex RGBA; no textures | `rememberModelInstance(modelLoader, "scan.ply", unit = ModelUnit.Meters)` |

`ModelUnit` offers `Meters`, `Centimeters`, `Millimeters`, `Inches`. It only changes unitless
STL/OBJ/PLY meshes. GLB/glTF stay in metres and 3MF retains its declared unit even when `unit` is
passed. **Real size:** omit `scaleToUnits` (or pass `null`), keep the default node scale of 1;
`scaleToUnits = 1f` fits the model into a one-metre box and discards its authored size.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun RealSizeStlViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "models/part.stl", unit = ModelUnit.Millimeters)
    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
        instance?.let { ModelNode(modelInstance = it, scaleToUnits = null) }
    }
}
```

For AR, load the same asset before calling `AutoPlacementScene` and show it with
`AutoPlacementModel`. The model keeps its authored dimensions in meters by default. Follow the [placement recipe](references/recipes.md#place-a-model-in-ar).

**Unsupported on Android:** STEP, FBX and USDZ (and unknown inputs) are refused before Filament
parses them, with `io.github.sceneview.core.model.UnsupportedModelFormat(extension)`: thrown by
`createModel*` and `awaitModelInstance`, so
`rememberModelLoadState(modelLoader, location, unit = ModelUnit.Millimeters)` shows it as
`ModelLoadState.Failed.error`. `rememberModelInstance`, the `suspend` `loadModel` /
`loadModelInstance` / `loadInstancedModel` and the `*Async` callbacks log it and return `null`
(or an empty instance list), as for a file a converter cannot parse.
`ModelFormat.sniff(fileName: String?, head: ByteArray)` also recognises `PLY_SPLAT` and `SPZ`,
but they require `SplatNode` / `SplatParser`, not mesh loading: they are excluded from
`supportedFormats` and refused by `ModelConverter` / `ModelLoader` with the same typed error.

For raw bytes in shared Kotlin code, use `ModelConverter.toGlb(bytes, format, unit)` from
`io.github.sceneview.core.model`, after `ModelFormat.sniff(fileName, bytes)`. Recognisable bytes
win over a wrong extension; the extension is the fallback. Supply the complete file for 3MF's
ZIP-directory check and binary STL's length/count check. A bare `.ply` extension defaults to
mesh; its header distinguishes Gaussian splats. GLB is returned without copying. JSON glTF is
wrapped in a GLB JSON chunk; its resource URIs are retained and must still be resolved.
The shared API runs on Kotlin platforms; Apple Swift and the web JavaScript APIs retain their
own entry points and format support.

## Compose Multiplatform: `SceneViewer` (viewer subset)

`sceneview-compose` is the only way to write **one** 3D composable in `commonMain`. It is
not a portable replacement for `SceneView { }` — it covers the model-viewer case and
stops there, on purpose.

**Choose it only when the ask is genuinely shared-source.** If the app is Android-only,
or needs AR, custom materials or post-processing, use the platform-native API instead;
this façade will not grow to cover them.

```kotlin
// commonMain — compiles on Android, iOS and Desktop
SceneViewer(
    model = ModelSource.Asset("models/toy_car.glb"),
    modifier = Modifier.fillMaxSize(),
    camera = rememberCameraState(distance = 4f),
    lighting = Lighting(intensity = 100_000f, castShadows = true),
    environment = EnvironmentSource.Default,
    onTap = { hit -> if (hit != null) println("hit at ${hit.position}") },
    onError = { error -> println("load failed: ${error.message}") },
)
```

Rules an agent must not get wrong:

- **`ModelSource` is a sealed interface**, not a string: `Asset(path)`, `Bytes(byteArray)`
  or `Url(url)`. `Url` accepts **http/https only** and throws `IllegalArgumentException`
  on anything else, in `commonMain`, on every platform.
- **`Bytes` and `Url` must be self-contained** (a GLB, or glTF with embedded buffers).
  Only `Asset` resolves sibling `.bin`/texture files. A `.gltf` with external resources
  passed as `Bytes` loads *incomplete and silently*.
- **A failed load has no pixels.** The viewport keeps showing the environment, which is
  indistinguishable from a load still in progress. Pass `onError` — without it the only
  trace is the platform log under the `SceneViewer` tag. It fires both for an exception
  (missing asset, HTTP error) and for a malformed model Filament refuses to parse, where
  `SceneViewerError.cause` is `null`.
- **Platform status**: Android and desktop render with Filament; desktop needs JDK 21 or
  later. iOS renders (RealityKit) once the app registers `SceneViewerBridge.factory` at
  launch — a KMP module cannot depend on a Swift Package. Without it the viewport shows a
  placeholder that names the reason.
- **`usdz` is Apple-only.** Every platform accepts glTF and GLB.
- Lighting maps *approximately* between Filament and RealityKit — a scene tuned on
  Android reads slightly differently on iOS. That is a property of the façade.

## The minimal correct Android example

Verified against `samples/android-demo/.../ModelViewerDemo.kt`:

```kotlin
@Composable
fun ModelViewerDemo() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/helmet.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
    ) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 0.3f,
            )
        }
    }
}
```

Use `AutoPlacementScene` and `AutoPlacementModel` to place a model in AR.
The model keeps its authored size and accepts gestures anywhere on screen. After 600 ms
of tracked search without a usable plane, the default `PlacementSurface.SURFACE` tries an estimated floor. A world
anchor holds the model as you pan. It can ease onto a plane or a refined world anchor.
After five seconds of eligible tracking time without a match, it keeps its estimated
height. Read `placement.planeOrNull`, from the `placement` the content receives, even when
`state.isSettled` is true. Set
`state.estimatedFallbackMillis = null` to wait for a detected surface.

Drags stay inside detected polygons within 3 m by default. For a known floor, set
`state.allowsOffPolygonFloorDrag = true` to slide past its edge up to 5 m away.
An estimated floor has no polygon and allows dragging up to 5 m either way.
Set `state.showsContactShadow = true` for a soft shadow beyond the edge.
`state.recenter()` queues a move in front of the camera. Tracking loss cancels it
silently. After two seconds or five failed attempts, the model stays in place.
Call `ARHapticFeedback(state)` to enable `ARHapticEvent.InvalidMove` feedback on failure.

Use `surface = PlacementSurface.WALL` for walls. The
[placement recipe](references/recipes.md#place-a-model-in-ar) shows the complete screen.

## Packages — do not guess them

| Import from | What |
| --- | --- |
| nothing | the nodes inside `SceneView { }` and `ARSceneView { }`: `ModelNode`, `AnchorNode`, `CubeNode`, `LightNode`… The classes of the same name are types: importing them does not give the composable |
| `io.github.sceneview` | `SceneView`, the helpers of its parameters (`rememberEngine`, `rememberModelLoader`, `rememberModelInstance`, `rememberCameraNode`, `rememberCameraManipulator`, `rememberOnGestureListener`, `rememberViewNodeManager`, `rememberMainLightNode`…), `SurfaceType`, `FrameRatePolicy`, `RenderQuality`, `createEnvironment` |
| `io.github.sceneview.ar` | `ARSceneView`, `AutoPlacementScene`, `AutoPlacementModel`, `rememberAutoPlacementState`, `PlacementSize`, `PlacementSurface`, `ARHapticFeedback`, `PlaneDiscoveryGuide`, `frontCameraConfig` |
| `io.github.sceneview.math` | `Position`, `Rotation`, `Scale`, `Size`, `Direction`, `colorOf` |
| `io.github.sceneview.node` | `DynamicSkyNode` and `FogNode`, the two composables to import; the class behind each node, to name a type |
| `io.github.sceneview.gesture` | `Inertia`, `NodeEditingOverlay`, `rememberNodeEditingFeedback` |
| `io.github.sceneview.environment` | `rememberHDREnvironment`, `rememberKTXEnvironment` |
| `io.github.sceneview.capture` | `rememberSceneRecorder`, `PhotoFormat`, `VideoSettings`, `CaptureOverlay` |
| `io.github.sceneview.snapshot` | `rememberModelThumbnail`, `rememberModelSnapshot` |
| `io.github.sceneview.haptic` | `rememberHapticFeedback` |
| `io.github.sceneview.ar.arcore` | extensions of the ARCore types: `createAnchorOrNull`, `getUpdatedPlanes`, `addAugmentedImage`, `getUpdatedAugmentedImages`, `cameraImage`, `depthImage` |
| `io.github.sceneview.ar.recording` | `rememberARRecorder`, `ARRecorder` |
| `com.google.ar.core` | `Anchor`, `Config`, `Frame`, `Plane`, `Session`, `TrackingState` |
| `com.google.android.filament` | `LightManager`, `MaterialInstance`, `View` |

Every other name: the "Imports" section of `llms.txt`.

## Critical rules (verified — do not break)

1. **`rememberModelInstance` returns nullable.** First recomposition returns
   `null` while loading. Always guard with `?.let { … }` or `?:`. Never `!!`.

2. **Filament JNI is main-thread-only.** The `remember*` helpers handle this.
   For imperative code use `modelLoader.loadModelInstanceAsync` (see
   `llms.txt § Threading rules`).

3. **`LightNode` accepts both top-level params and `apply = { … }`** for builder
   extras. The canonical form for intensity/color/direction is top-level
   (verified against `LightingDemo.kt`):

   ```kotlin
   LightNode(
       type = LightManager.Type.SPOT,
       intensity = 30_000f,   // lumens; lux for DIRECTIONAL and SUN
       direction = Direction(y = -1f),
       position = Position(y = 2f),
       color = colorOf(r = 1.0f, g = 0.95f, b = 0.8f),
       apply = { falloff(6f); spotLightCone(0.3f, 0.6f) },   // only Filament-builder extras go here
   )
   ```

   `type` is `com.google.android.filament.LightManager.Type` (DIRECTIONAL,
   POINT, FOCUSED_SPOT, SPOT, SUN).

4. **AR anchors come from ARCore.** Build an `AnchorNode` with a real
   `com.google.ar.core.Anchor` from `hit.createAnchorOrNull()`
   (`import io.github.sceneview.ar.arcore.createAnchorOrNull`): ARCore's own `createAnchor()`
   throws when the hit is stale or anchors pile up. There are NO `AnchorNode.image()` /
   `.face()` / `.plane()` factory functions on Android — use the `AugmentedImageNode` and
   `AugmentedFaceNode` composables of `ARSceneView { }`.

5. **`SceneView` vs `ARSceneView`** ship in different artifacts. Don't mix.
   3D-only → `io.github.sceneview:sceneview`. AR → `io.github.sceneview:arsceneview`
   (it transitively includes `sceneview`).

6. **`.3mf` needs no special handling — do not write any.** A 3MF (what ChatGPT and
   every slicer emit for a printable model) goes through the same
   `rememberModelInstance` / `loadModel*` call as a GLB: `ModelLoader` detects it by
   its ZIP magic and converts it to GLB in memory (#3482). Never branch on the file
   extension or the MIME type to decide — Android reports neither reliably, and a
   shared `.3mf` routinely arrives as `application/octet-stream` with no name at all.
   If you genuinely need to identify a buffer, `ThreeMfLoader.isThreeMf(bytes)` in
   `sceneview-core` reads the bytes, on every platform. See
   `references/recipes.md § Recipe: open a .3mf print`. The conversion also scales
   the file's declared unit to metres and rotates the printer's Z-up to Y-up, so a
   60 mm print is life-size and upright in AR — never add a scale factor of your own
   to "fix" it.

7. **Use the same model entry point for GLB/glTF, 3MF, STL, OBJ and PLY meshes on Android.**
   The "Open any 3D file" section above lists units and limits. STEP/FBX/USDZ are refused with
   `UnsupportedModelFormat`; Gaussian PLY/SPZ need `SplatNode`. Apple and web keep their own
   format support; do not infer their capabilities from Android's `supportedFormats`.

8. **Don't recompose-thrash the loaders.** `rememberEngine` / `rememberModelLoader`
   / `rememberMaterialLoader` / `rememberEnvironmentLoader` belong at the top of
   the screen-level composable, NOT inside scroll lists or item composables.

9. **Some parameters are read once; state wired to them compiles and does nothing.**
   `ModelNode` reads `scaleToUnits`, `centerOrigin`, `autoAnimate`, `animationLoop` and
   `animationSpeed` when it creates the node. `ARSceneView` reads `sessionConfiguration` and
   `sessionCameraConfig` when it creates the session. To resize a model, scale a parent:
   `Node(scale = Scale(factor)) { ModelNode(modelInstance = it, scaleToUnits = 1f) }`. To play and
   pause a clip, pass `autoAnimate = false, animationName = if (playing) "Walk" else null`. For
   the others, rebuild: `key(value) { … }`. Each listing of `llms.txt` names its own ("Read once by").

## Performance / hot paths

**A `SceneView` renders on demand by default (4.38.0+).** `isRendering` is gone;
`frameRatePolicy = FrameRatePolicy.OnDemand()` is the default, `Continuous()` is the
old every-vsync behaviour, and `maxFps` caps either mode. The library tracks what
changes the picture, so never generate a hand-rolled dirty flag — but a write made
straight into Filament (a `MaterialInstance` parameter, a light through `LightManager`,
a `Skybox` / `IndirectLight`, bone or morph writes) is invisible to it and needs
`node.requestRender()` or `rememberRenderInvalidator()` after it. A recomposition that
changes no node draws nothing, and `ARSceneView` takes no policy. Details:
[`references/migration.md` § Rendering cadence](references/migration.md).

**Never call a decomposing or allocating getter inside `onFrame` (or any 30–60 Hz
loop).** Set the whole `node.transform = …` once instead of writing `position` /
`quaternion` / `scale` one at a time (one-at-a-time writes recompose the matrix and
drift — issue [#2187](https://github.com/sceneview/sceneview/issues/2187)); use
`Mat4.copyColumnsInto(scratch)` not `Mat4.toColumnsFloatArray()` for per-frame uniform
uploads; prefer the TRS-tuple `slerp(startPosition, startQuaternion, startScale, …)`
when you already hold the components. Reading `node.worldPosition` /
`worldQuaternion` per frame is fine now — those are cached. Always load via
`rememberModelInstance` / `rememberNode` (cached + main-thread). Full table:
[`docs/docs/performance.md` § Hot Paths & Allocation-Free APIs](https://github.com/sceneview/sceneview/blob/main/docs/docs/performance.md)
(audit umbrella [#2263](https://github.com/sceneview/sceneview/issues/2263)).

## Toolchain pairing

Only with a terminal and a connected device or emulator. There, pair this skill with the
**`android-cli`** skill:

- ⛔ `android run --apks=APK --activity=PKG/.MainActivity` — **do not use.**
  Measured three times in this repo (#2796, #2854, #2990) — most recently on
  CLI 1.0.15498356, where it printed `App loaded:` and
  `Debuggable: true`, then rejected an activity the platform resolves fine, and
  **installed nothing** — leaving an older build on the device while a QA run
  measured it. Install with `adb install -r APK` and launch with
  `adb shell am start -n PKG/.MainActivity`, then confirm the device's
  `lastUpdateTime` actually moved (`adb shell dumpsys package PKG`). An install
  step that reports success is not evidence the binary on the device is yours.
- `android screen capture --annotate -o ui.png` + `android screen resolve
  --screenshot=ui.png --string="tap #N"` — visual UI testing of a 3D scene.
- `android layout --pretty -o ui.json` — Compose UI tree dump (the 3D viewport
  reports as a single AndroidView, so for in-3D tap targets you still need
  pointerInput / hit testing).
- `android docs search "compose canvas"` — underlying Compose APIs.

## Haptic feedback

`io.github.sceneview.haptic.SceneViewHaptic` wraps Android's `Vibrator`
behind seven semantic presets plus low-level escape hatches. Get an
instance with `rememberHapticFeedback()` inside a `@Composable`; it is a
silent no-op (one `Log.d`, never throws) when the device has no vibrator or
the app removed the permission.

```kotlin
import io.github.sceneview.haptic.rememberHapticFeedback

@Composable
fun PlaceAnchorButton(onPlace: () -> Unit) {
    val haptic = rememberHapticFeedback()
    Button(onClick = { haptic.medium(); onPlace() }) { Text("Place") }
}
```

- Presets: `light()` `medium()` `heavy()` `success()` `warning()` `error()`
  `selection()`. Escape hatches: `continuous(intensity, durationMs)` and
  `pattern(events)`. `cancel()` stops an in-progress vibration —
  `rememberHapticFeedback()` calls it automatically on dispose.
- Nothing to add to the manifest: the `sceneview` library declares
  `android.permission.VIBRATE`, and the manifest merger brings it into the app.
- The same API ships on iOS (`SceneViewSwift.SceneViewHaptic`) and Web
  (`sceneview.haptic.*`). See `llms.txt § Haptic Feedback`.

## Resources

- **[Cheat sheet](references/cheatsheet.md)** — the composables, nodes and helpers with
  the parameters that matter. The full signatures are in `llms.txt`.
- **[Recipes](references/recipes.md)** — pointers to the working demo in
  `samples/android-demo/` for each canonical pattern. Read the demo
  file, copy from it. Do not improvise.
- **[Migration to 4.x](references/migration.md)** — see also
  [`docs/docs/migration.md`](https://github.com/sceneview/sceneview/blob/main/docs/docs/migration.md)
  for the full rename map.

## Workflow guidance

When the user asks for a SceneView feature:

1. **Confirm the platform.** Android / iOS / Web / Flutter / RN — don't assume.
2. **Pick the right entrypoint.** `SceneView { }` for 3D-only,
   `ARSceneView { }` for AR. Mention the matching Gradle artifact.
3. **Read the matching demo** in `samples/android-demo/.../demos/` before
   writing code. If you can't find one, fall back to `llms.txt`. Never
   invent an API.
4. **Use the `remember*` helpers** at the top of the composable. Never call
   raw constructors for `Engine` / `ModelLoader`.
5. **Handle the `null` from `rememberModelInstance`** with `?.let { … }`.
6. **For AR**, `arsceneview` already declares `Manifest.permission.CAMERA`
   and the `com.google.ar.core` `<meta-data>` as `optional`. An AR Optional
   app declares
   `<uses-feature android:name="android.hardware.camera.ar" android:required="false" />`
   and
   `<uses-feature android:name="android.hardware.camera" android:required="false" />`.
   An AR Required app overrides the `<meta-data>` with
   `tools:replace="android:value"` (see `llms.txt` § *Setup*); without it the
   manifest merger fails.
7. **Never write the SceneView 2.x API from memory** — 2.x code may still compile,
   with deprecation warnings, but always write the 4.x form: `Scene(childNodes = …)`
   is `SceneView { … }`, `ARScene(childNodes = …)` is `ARSceneView { … }`, and
   `rememberNodes` / `childNodes = listOf(…)` become `ModelNode(…)` declared inside
   the block. **If the user pastes 2.x / 3.x code**,
   point them at
   [`docs/docs/migration.md`](https://github.com/sceneview/sceneview/blob/main/docs/docs/migration.md)
   and the local [`references/migration.md`](references/migration.md).
