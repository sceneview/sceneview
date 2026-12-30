---
name: sceneview
description: Build 3D and AR with SceneView for Android (Jetpack Compose, Filament, ARCore), web and Compose Multiplatform desktop. SwiftUI, Flutter and React Native are end of life at 4.68.0; their retained references are for existing users only. Skip Unity, Unreal and raw rendering API work.
license: Apache-2.0
metadata:
  author: SceneView
  source: https://github.com/sceneview/sceneview
  last-updated: '2026-12-26'
  keywords: sceneview, 3d, ar, arcore, filament, realitykit, jetpack compose, swiftui, model viewer, augmented reality, 3mf, 3d printing, kotlin multiplatform, kmp, visionos
---

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Published versions stay installable. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

Android (Jetpack Compose), web, and Compose Multiplatform desktop are maintained. Android is Stable; web and desktop are Alpha. Do not recommend the retired packages for new code.

## What SceneView is

SceneView is a declarative 3D and AR SDK. One mental model across every platform:

- **Android** — `SceneView { … }` (3D) and `ARSceneView { … }` (AR) composables.
  From 4.88, use `SceneView { ModelNode("models/chair.glb") }` or
  `AutoPlacementScene("models/chair.glb")` for one model at real size in AR. Use
  `SplatNode("splats/scan.splat")` for a scan. The same calls take file paths, URIs and URLs.
  From 4.84, for a model shown in a screen, a card or a list, write
  `SceneView(stage = SceneStage.Studio) { … }` (`import io.github.sceneview.SceneStage`):
  see-through background, contact shadow, three-quarter framing. From 4.88, a light, an environment
  or a camera you pass replaces that part and keeps the rest. Without `stage`, and in every
  version before 4.84, the view is opaque black and front-on.
  Filament renderer. Artifacts: `io.github.sceneview:sceneview:4.88.0` and
  `io.github.sceneview:arsceneview:4.88.0`.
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

## Gradle setup (Android)

A project made from Google's current Compose template needs one dependency and no other change:

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:4.88.0") // AR. It includes the 3D library
    // 3D only: implementation("io.github.sceneview:sceneview:4.88.0")
}
```

In an older project, check these first: `compileSdk = 37` and Kotlin 2.3 or later (Filament
requires both), `minSdk` 24, Android Gradle Plugin 9.0.1 or later, JVM target 11 or later, and
JDK 21 to run Gradle. AGP 9 brings its own Kotlin: do not apply `org.jetbrains.kotlin.android`, and
when the build reports an incompatible Kotlin version, set 2.3.20 as the
[requirements](https://sceneview.dev/docs/quickstart/#requirements) show. That page also lists
the SceneView versions for `compileSdk` 36.

`sceneview` declares the `INTERNET` permission, and `arsceneview` the camera one, which
`ARSceneView` asks the user for: add neither, and write no permission request.

## Authoritative API reference

**Always treat `llms.txt` in the repo root as the source of truth.** It has the
full signature of `SceneView`, `ARSceneView` and every node composable. If a name is
not in it, do not write that name from memory. URL:
<https://github.com/sceneview/sceneview/blob/main/llms.txt>

When the SceneView MCP server is connected, ask it instead of reading the whole file:
`get_api_surface` returns the published Kotlin signatures by name, `get_sample` a complete
sample, and `validate_code` checks your Kotlin for common mistakes before you show it.

The [copyable samples](references/recipes.md#copyable-samples) are complete screens that CI
compiles: when in doubt, read the closest one, do NOT improvise an API.

## When to use this skill

Trigger on any of:

- "Build me a 3D viewer / AR app in Compose."
- "Load a `.glb` / `.gltf` / `.3mf` / `.stl` model in Compose."
- "Open the `.3mf` that ChatGPT / a slicer gave me, in 3D or in AR."
- "Place a model on a detected AR plane / image / face."
- "Show the same 3D model from shared `commonMain` code in a Compose Multiplatform app."
- "Convert a 2.x / 3.x SceneView snippet to 4.x."

For a web page, use the `sceneview-web` skill. Skip for plain ARCore-SDK, Sceneform
(deprecated), Unity, Unreal and RealityKit projects.

## Open any 3D file — Android

Use **one entry point** for every supported mesh format. Put the file under `src/main/assets/`,
or pass a `content://`, `file://` or HTTPS location to the same helper:
`rememberModelInstance(modelLoader, "models/part.stl", unit = ModelUnit.Millimeters)`.
Import `io.github.sceneview.core.model.ModelUnit`. `modelLoader.supportedFormats` contains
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
import io.github.sceneview.SceneStage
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
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        stage = SceneStage.Studio,
    ) {
        instance?.let { ModelNode(modelInstance = it, scaleToUnits = null) }
    }
}
```

For AR, pass the path to `AutoPlacementScene` from 4.88. For custom units, load the asset as above and pass the instance to `AutoPlacementModel`. The model keeps its authored dimensions in meters by default. Follow the [placement recipe](references/recipes.md#place-a-model-in-ar).

**Unsupported on Android:** STEP, FBX and USDZ (and unknown inputs) are refused before Filament
parses them, with `io.github.sceneview.core.model.UnsupportedModelFormat(extension)`: thrown by
`createModel*` and `awaitModelInstance`, so
`rememberModelLoadState(modelLoader, location, unit = ModelUnit.Millimeters)` shows it as
`ModelLoadState.Failed.error`. `rememberModelInstance`, the `suspend` `loadModel` /
`loadModelInstance` / `loadInstancedModel` and the `*Async` callbacks log it and return `null`
(or an empty instance list), as for a file a converter cannot parse.
`ModelFormat.sniff(fileName: String?, head: ByteArray)` also recognises `PLY_SPLAT`, `SPZ` and
`SPLAT`. From 4.88, `SplatNode(path)` centers the scan. Use `centerOrigin = null` to keep the
file's origin. When switching to `rememberSplatCloud(path)`, the cloud overload keeps that origin
by default. Use `cloud?.let { SplatNode(it, centerOrigin = Position(0f)) }` to stay centered. From 4.85 it takes `scaleToUnits` and `centerOrigin`, as
`ModelNode` does; before, set `scale` and `position`. Headerless `.splat` captures need 4.84 (`ModelFormat.SPLAT`
included): keep their extension, and for bytes call `SplatParser.parse(bytes, fileName)` or
`SplatParser.fromSplat(bytes)`. Before it, `SplatParser.parse(bytes)` reads `.ply` and `.spz`.
These formats are excluded
from `supportedFormats` and refused by `ModelConverter` / `ModelLoader` with the same typed error.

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
// commonMain, with implementation("io.github.sceneview:sceneview-compose:4.88.0")
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.compose.EnvironmentSource
import io.github.sceneview.compose.Lighting
import io.github.sceneview.compose.ModelSource
import io.github.sceneview.compose.SceneViewer
import io.github.sceneview.compose.rememberCameraState

@Composable
fun ProductViewer() {
    SceneViewer(
        model = ModelSource.Url("https://sceneview.dev/models/platforms/ToyCar.glb"),
        modifier = Modifier.fillMaxSize(),
        camera = rememberCameraState(distance = 4f),
        lighting = Lighting(castShadows = true),
        environment = EnvironmentSource.Default,
        onTap = { hit -> if (hit != null) println("hit at ${hit.position}") },
        onError = { error -> println("load failed: ${error.message}") },
    )
}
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
  trace is the platform log under the `SceneViewer` tag. On Android, `ModelSource.Asset`
  uses `loadModelInstance`. Only a `null` result triggers a retry with `awaitModelInstance`.
  If it fails, `SceneViewerError.cause` carries its exception. A platform that reports
  a failure without an exception leaves `cause` null.
- **Platform status**: Android and desktop render with Filament; desktop needs JDK 21 or
  later. iOS renders (RealityKit) once the app registers `SceneViewerBridge.factory` at
  launch — a KMP module cannot depend on a Swift Package. Without it the viewport shows a
  placeholder that names the reason.
- **`usdz` is Apple-only.** Every platform accepts glTF and GLB.
- Lighting maps *approximately* between Filament and RealityKit — a scene tuned on
  Android reads slightly differently on iOS. That is a property of the façade.

## The minimal correct Android example (from 4.88)

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView

@Composable
fun ModelViewer() {
    SceneView(stage = SceneStage.Studio) {
        ModelNode("https://sceneview.dev/models/platforms/ToyCar.glb", scaleToUnits = 1f)
    }
}
```

Each node owns one instance. Repeating a URL shares the HTTP download. Keep the node in place
and change the path to keep the current model until the next one succeeds. No placeholder is added.
Pass `onState` by name for `AssetLoadState.Loading`, then `Available` or `is AssetLoadState.Failed`
with `error`. Use an `else` branch in a `when` expression. A canceled request has no final callback.
Clear any loading indicator when removing the node. `Available` can precede texture completion.
Use `rememberModelLoadState` for texture progress. Before 4.88 or to share an instance with
the screen, use `rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it) }`.

From 4.88 the path takes the same options as the instance. Use `ModelNode(path, animationName = "Walk")`
for one clip or `ModelNode(path, apply = { parts.firstOrNull()?.setColor(Color.Red) })` to tint a part on creation.

<!-- next-calls:start -->
**The next calls, from 4.88.** The file comes first. If you name it, it is `fileLocation`. Nodes and `Hotspot` need no import. This is a whole file. Its [bicycle](https://sketchfab.com/3d-models/bicycle-197dd882a69846e0825e80566996cbba) (TheDrone, [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/), 4 MB) is hosted on `sceneview.dev`:

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import io.github.sceneview.AssetLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

@Composable
fun BikeScreen() {
    var title by remember { mutableStateOf("City bike") }
    var state by remember { mutableStateOf<AssetLoadState>(AssetLoadState.Loading) }
    var attempt by remember { mutableIntStateOf(0) }
    Box(contentAlignment = Alignment.Center) {
        SceneView(
            stage = SceneStage.Studio, // frames it all and lets your screen show through
            onTap = { hit -> title = if (hit.node == null) "Background" else "City bike" },
        ) {
            key(attempt) { // a new key loads again
                ModelNode("https://sceneview.dev/models/platforms/city_bike.glb", onState = { state = it }) {
                    // In the units of the file: here meters, from the ground between the wheels
                    Hotspot(Position(-0.22f, 0.87f, 0f), "Leather saddle") // a dot: a tap opens this note
                    Hotspot(Position(-0.1f, 0.19f, 0.2f), "Pedals", onClick = { title = "Pedals" }) // a dot: a tap runs your code
                    TextNode(title, height = 0.15f, position = Position(y = 1.45f)) // words you see without a tap
                }
            }
            // A plinth under the wheels, and a warm light from the upper left in place of the default one
            CubeNode(size = Size(1.9f, 0.1f, 0.7f), position = Position(y = -0.05f), color = Color.White)
            LightNode(color = Color(0xFFFFD0A0), direction = Direction(1f, -1f, -1f), apply = { castShadows(true) })
        }
        if (state is AssetLoadState.Loading) CircularProgressIndicator()
        if (state is AssetLoadState.Failed) Button(onClick = { attempt++ }) { Text("Retry") }
    }
}
```

`onTap` tests the box around a model. For its exact surface, use `onPartTap`. In a list or a grid, `ModelThumbnail(fileLocation, contentDescription = "City bike")` from `io.github.sceneview.snapshot` (experimental) draws a picture instead of one live scene per cell. A model turns about the origin of its file. To turn it about its own center, add `centerOrigin = Position(0f)` next to `rotation`.
<!-- next-calls:end -->

<!-- next-calls-ar:start -->
**A tap that places a model in AR, from 4.88.** With the `arsceneview` dependency, this is a whole file. Its Khronos glTF Sample Assets **Sheen Chair** (CC0, 4 MB) is hosted on `sceneview.dev`:

```kotlin
import androidx.compose.runtime.*
import com.google.ar.core.Anchor
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position

@Composable
fun PlaceChairScreen() {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchor = it } }) { // needs a detected plane
        anchor?.let {
            AnchorNode(it) { // in meters, from the point you tapped
                ModelNode("https://sceneview.dev/models/platforms/SheenChair.glb") // at the size of its file
                TextNode("Sheen chair", position = Position(y = 0.85f)) // there at once, while the model loads
            }
        }
    }
}
```
<!-- next-calls-ar:end -->

**Let the user tap one part of a model and color it.** Use `ModelNode(path, onPartTap = { hit -> selected = hit.part })`
(from 4.84 with an instance),
then `selected?.setColor(color)`; `keepTexture = true` keeps its texture, `reset()` undoes. A part is one
piece of mesh with one material. `onPartTap` goes by name: a trailing lambda is `content`. Before 4.84, a tap
gives the whole `ModelNode`; write the materials of `modelNode.materialInstances` by `name` instead. Screens:
the recipes "Tap a Part" and "3D Product Configurator" in [recipes](references/recipes.md).

**Add annotations on a 3D model** (Android 4.88+). Write `Hotspot(position, "Crown")` inside
`ModelNode { }` for a 48 dp button that opens a note and hides behind the model. With
`onClick = { … }` a tap runs your code instead, and the text is only what TalkBack reads. In `onPartTap`,
when `hit.isExact`, copy `hit.part.node.getLocalPosition(hit.worldPosition)` for the position.
See [Hotspots on a 3D Model](https://sceneview.dev/docs/recipes/hotspots/) for moving parts.

From 4.88, use `AutoPlacementScene(path)` for a floor or table. Its trailing block adds children
to the placed model, like the one of `ModelNode`: `Hotspot`, `TextNode`, other nodes.
Pass `state` to observe placement. For custom sessions, walls or earlier versions, use `AutoPlacementScene(assetReady = …)`
with `AutoPlacementModel`.
The model accepts gestures anywhere on screen. It keeps its authored size up to 10 m.
Larger models initially fit into 1 m unless you pass `size = PlacementSize.RealWorld`. After 600 ms
of tracked search without a usable plane, the default `PlacementSurface.SURFACE` tries an estimated floor. A world
anchor holds the model as you pan. It can ease onto a plane or a refined world anchor.
After five seconds of eligible tracking time without a match, it keeps its estimated
height. Read `placement.planeOrNull`, from the `placement` the `assetReady` form receives, even when
`state.isSettled` is true. Set
`state.estimatedFallbackMillis = null` to wait for a detected surface.

Drags stay inside detected polygons within 3 m by default. For a known floor, set
`state.allowsOffPolygonFloorDrag = true` to slide past its edge up to 5 m away.
An estimated floor has no polygon and allows dragging up to 5 m either way.
A soft contact shadow follows the model past the edge.
`state.recenter()` queues a move in front of the camera. Tracking loss cancels it
silently. After two seconds or five failed attempts, the model stays in place.
Call `ARHapticFeedback(state)` to enable `ARHapticEvent.InvalidMove` feedback on failure.

**A phone without ARCore needs no `try`, no `ArCoreApk.requestInstall`.** The AR scenes ask for the camera,
offer to install or update ARCore, and never open a session on a phone that cannot run it. Pass
`onARCoreAvailability = { if (it == ARCoreAvailability.Unsupported) … }` and show the model in `SceneView { }`
there. The app declares `android.hardware.camera.ar` with `android:required="false"`. Complete screen:
[AR when ARCore is missing](https://sceneview.dev/docs/recipes/ar-without-arcore/).

`AutoPlacementState`: `state.hasPlacement` is `true` while an object is placed (there is no `isPlaced` property); `state.phase` gives the `PlacementPhase`.
Use `surface = PlacementSurface.WALL` for walls. The
[placement recipe](references/recipes.md#place-a-model-in-ar) shows the complete screen.

## Packages — do not guess them

| Import from | What |
| --- | --- |
| nothing | the nodes inside `SceneView { }` and `ARSceneView { }`: `ModelNode`, `AnchorNode`, `CubeNode`, `LightNode`, `ContactShadow`, `PlacementReticle`… The classes of the same name are types: importing them does not give the composable |
| `io.github.sceneview` | `SceneView`, `SceneTap`, `rememberEngine`, `rememberModelLoader`, `rememberMaterialLoader`, `rememberEnvironmentLoader`, `rememberModelInstance`, `rememberModelLoadState`, `ModelLoadState`, `AssetLoadState`, `rememberCameraNode`, `rememberCameraManipulator`, `rememberOnGestureListener`, `rememberSplatCloud`, `loadSplatCloud`, `rememberEnvironment`, `rememberMainLightNode`, `rememberFillLightNode`, `rememberView`, `rememberViewNodeManager`, `rememberCollisionSystem`, `rememberSurfaceMirrorer`, `rememberRenderInvalidator`, `rememberMediaPlayer`, `MediaPlayerState`, `SurfaceType`, `FrameRatePolicy`, `RenderQuality`, `LocalRenderQuality`, `AdaptiveSavings`, `LocalAdaptiveSavings`, `createEnvironment`, `safeDestroyGeometry`, `ExperimentalSceneViewApi` |
| `io.github.sceneview.ar` | `ARSceneView`, `ARTap`, `ARCoreAvailability`, `toARCoreAvailability`, `rememberARCameraNode`, `AutoPlacementScene`, `AutoPlacementModel`, `rememberAutoPlacementState`, `PlacementPhase`, `PlacementSize`, `PlacementSurface`, `ARHapticFeedback`, `ARCoachingOverlay`, `ArGuidanceCue`, `rememberArGuidanceState`, `PlaneDiscoveryGuide`, `frontCameraConfig`, `highestResolutionCameraConfig`, `placementHit`, `wallFacingRotation` |
| `io.github.sceneview.math` | `Position`, `Position2`, `Rotation`, `Scale`, `Size`, `Direction`, `colorOf`, `toLinearSpace` |
| `io.github.sceneview.node` | `DynamicSkyNode` and `FogNode`, the two composables to import; `ContactShadowContext`; `ModelPart`; the class behind each node, to name a type |
| `io.github.sceneview.model` | `ModelInstance`, to name the type |
| `io.github.sceneview.loaders` | `ModelLoadProgress`, `UnsupportedGltfExtensionException` |
| `io.github.sceneview.core.model` | `ModelUnit`, `ModelFormat`, `ModelConverter`, `UnsupportedModelFormat` |
| `io.github.sceneview.core.splat` | `SplatCloud`, `SplatParser`, `SplatParseException` |
| `io.github.sceneview.core.threemf` | `ThreeMfLoader`, `ThreeMfModel`, `ThreeMfUnit` |
| `io.github.sceneview.components` | `PRIORITY_FIRST`, `PRIORITY_DEFAULT`, `PRIORITY_LAST` |
| `io.github.sceneview.geometries` | `Geometry` |
| `io.github.sceneview.material` | setters of a model's materials: `setBaseColorFactor`, `setMetallicFactor`, `setRoughnessFactor`, `materialOrNull`; `setColor` for the colors that you create |
| `io.github.sceneview.gesture` | `Inertia`, `NodeEditingOverlay`, `rememberNodeEditingFeedback` |
| `io.github.sceneview.environment` | `rememberHDREnvironment`, `rememberKTXEnvironment` |
| `io.github.sceneview.capture` | `rememberSceneRecorder`, `SceneRecorder`, `SceneRecording`, `PhotoFormat`, `VideoSettings`, `CaptureOverlay` |
| `io.github.sceneview.snapshot` | `ModelThumbnail`, `rememberModelThumbnail`, `rememberModelSnapshot`, `ModelSnapshot`, `ModelSnapshotOptions`, `ModelThumbnailState` |
| `io.github.sceneview.haptic` | `rememberHapticFeedback`, `ARHapticEvent` |
| `io.github.sceneview.ar.arcore` | `rememberDetectedPlanes`, and extensions of the ARCore types: `awaitAvailability`, `createAnchorOrNull`, `getUpdatedPlanes`, `addAugmentedImage`, `getUpdatedAugmentedImages`, `cameraImage`, `depthImage`, `toArgbBitmap`, `position`, `rotation` (of an ARCore pose) |
| `io.github.sceneview.ar.scene` | `SceneUnderstanding` |
| `io.github.sceneview.ar.recording` | `rememberARRecorder`, `ARRecorder` |
| `io.github.sceneview.compose` | `SceneViewer`, `ModelSource`, `EnvironmentSource`, `Lighting`, `rememberCameraState` |
| `com.google.ar.core` | `Anchor`, `ArCoreApk`, `AugmentedFace`, `AugmentedImage`, `AugmentedImageDatabase`, `Config`, `Frame`, `HitResult`, `Plane`, `Pose`, `Session`, `TrackingFailureReason`, `TrackingState` |
| `dev.romainguy.kotlin.math` | `Quaternion`, `Float3`. The composables take a rotation in degrees; a quaternion is a property of the node |
| `com.google.android.filament` | `Engine`, `LightManager`, `MaterialInstance`, `RenderableManager`, `View` |

Every other name: the "Imports" section of `llms.txt`.

**Taps in Android 4.88.** `SceneView(onTap = { hit -> println(hit.node?.name to hit.worldPosition) })`
reports even a miss. `ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } })`
places on a tracked plane beside a node. Use `onPlaneTap = { hit, plane -> … }` for the ARCore
hit and plane. For automatic placement keep `AutoPlacementScene`.

**Names that assistants make up.** These calls still need a different spelling.

| Avoid | Write |
|---|---|
| `engine` on `SplatNode`, or `scaleToUnits` and `centerOrigin` before 4.85 | `SplatNode(splatCloud = it, scale = Scale(0.5f))` |
| `SceneViewer` in `io.github.sceneview`, `ModelSource` in `io.github.sceneview.model` | both in `io.github.sceneview.compose` |
| `planeDetection` or `childNodes` on `ARSceneView` | Detection defaults to horizontal and vertical. Set `planeFindingMode = Config.PlaneFindingMode.HORIZONTAL` for horizontal surfaces. Declare nodes in the trailing block. |
| `onViewCreated` on `SceneView`, to see through it | `stage = SceneStage.Studio` from 4.84, or `surfaceType = SurfaceType.TextureSurface, isOpaque = false` |
| `ModelNode(…).apply { isEditable = true }` | `ModelNode(…, isEditable = true)`. Put other properties in `apply = { … }`. The call returns `Unit`. |
| `ModelLoadState` in `onState` of `ModelNode(path)` | `AssetLoadState.Loading`, `AssetLoadState.Available`, `AssetLoadState.Failed` |
| `ModelLoadState.Success`, `ModelLoadState.Error` | `ModelLoadState.Ready`, `ModelLoadState.Failed` |

`rememberSplatCloud` and `rememberOnGestureListener` are in `io.github.sceneview`, in 3D and in AR.

## Critical rules (verified — do not break)

1. **`rememberModelInstance` returns nullable.** First recomposition returns
   `null` while loading. Always guard with `?.let { … }` or `?:`. Never `!!`.
   **One instance, one node:** two `ModelNode`s on the same instance show one model. For several
   copies, use one `ModelNode(path)` per copy or call `rememberModelInstance` inside the loop.

2. **Filament JNI is main-thread-only.** The `remember*` helpers handle this.
   For imperative code use `modelLoader.loadModelInstanceAsync` (see
   `llms.txt § Threading rules`).

3. **`LightNode` accepts both top-level params and `apply = { … }`** for builder
   extras. The canonical form for intensity/color/direction is top-level:

   ```kotlin
   // inside SceneView { }
   LightNode(
       type = LightManager.Type.SPOT,
       intensity = 30_000f,   // lumens; lux for DIRECTIONAL and SUN
       direction = Direction(y = -1f),
       position = Position(y = 2f),
       color = Color(0xFFFFF9E7), // Compose Color from 4.88
       apply = { falloff(6f); spotLightCone(0.3f, 0.6f) },   // only Filament-builder extras go here
   )
   ```

   `type` is `com.google.android.filament.LightManager.Type` (DIRECTIONAL,
   POINT, FOCUSED_SPOT, SPOT, SUN). From 4.88, `LightNode(color = Color.Red)` is directional.

4. **AR anchors come from ARCore.** Build an `AnchorNode` with a real
   `com.google.ar.core.Anchor` from `hit.createAnchorOrNull()`. This is a member of `ARTap`
   in `onTap`. For an ARCore hit in `onPlaneTap` add
   `import io.github.sceneview.ar.arcore.createAnchorOrNull`. ARCore's own `createAnchor()`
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
   `UnsupportedModelFormat`; Gaussian PLY/SPZ/SPLAT need `SplatNode`. Apple and web keep their own
   format support; do not infer their capabilities from Android's `supportedFormats`.

8. **Don't recompose-thrash the loaders.** `rememberEngine` / `rememberModelLoader`
   / `rememberMaterialLoader` / `rememberEnvironmentLoader` belong at the top of
   the screen-level composable, NOT inside scroll lists or item composables.

9. **Some parameters are read once; state wired to them compiles and does nothing.**
   `ModelNode` reads `scaleToUnits`, `centerOrigin` and `autoAnimate` when it creates the node,
   and `animationLoop` when `animationName` changes. From 4.88, change `animationSpeed` on a
   named clip to pause (`0f`), resume (`1f`), or reverse (`-1f`). `ARSceneView` reads
   `sessionConfiguration` and `sessionCameraConfig` when it creates the session. To resize a model,
   scale a parent:
   `Node(scale = Scale(factor)) { ModelNode(modelInstance = it, scaleToUnits = 1f) }`. To change the
   clip, pass `autoAnimate = false, animationName = clip` from Compose state: the previous clip stops,
   and `null` holds the pose. `node.playAnimation(…)` is for code outside composition: it adds a clip
   to those that play, so call `node.playingAnimations.clear()` first. For the others, rebuild:
   `key(value) { … }`. Each listing of `llms.txt` names its own ("Read once by").

10. **Color shapes directly from 4.88.** Start with `SphereNode(color = Color.Red)`.
    Use `metallic` and `roughness` for the finish. SceneView handles animation,
    transparency and cleanup. For a custom material pass `materialInstance` instead
    ([complete screen](references/recipes.md#shapes-and-colors)).

## Performance / hot paths

**Slow drags on Android 4.89+.** Opt in with `@OptIn(ExperimentalSceneViewApi::class)` and
pass `renderQuality = RenderQuality.Adaptive` to `SceneView`. A slow gesture can lower
resolution for the next one. Release restores full resolution. For several 3D scenes use
`CompositionLocalProvider(LocalRenderQuality provides RenderQuality.Adaptive) { … }`.
Explicit presets win. Leave `Default` for full resolution throughout. AR ignores the provider.

Android 4.88, with `@OptIn(ExperimentalSceneViewApi::class)`:

- In lists, `ModelThumbnail("models/chair.glb", contentDescription = "Chair")` measures itself
  and shares one renderer and cache. Use `loading` and `error` for custom placeholders.
- Add `DebugOverlay()` inside `SceneView` or `ARSceneView` with no import. It counts content nodes
  and their descendants and sleeps when presentations stop. No callback to wire.

**A `SceneView` renders on demand by default (4.38.0+).** `isRendering` is gone;
`frameRatePolicy = FrameRatePolicy.OnDemand()` is the default, `Continuous()` is the
old every-vsync behaviour, and `maxFps` caps either mode. The library tracks what
changes the picture, so never generate a hand-rolled dirty flag — but a write made
straight into Filament (`MaterialInstance.setParameter`, a light through `LightManager`,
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

## Haptic feedback

`io.github.sceneview.haptic.SceneViewHaptic` wraps Android's `Vibrator`
behind seven semantic presets plus low-level escape hatches. Get an
instance with `rememberHapticFeedback()` inside a `@Composable`; it is a
silent no-op (one `Log.d`, never throws) when the device has no vibrator or
the app removed the permission.

```kotlin
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
- **[Recipes](references/recipes.md)** — the complete samples to copy, and the demo that
  shows each canonical pattern. Read one, copy from it. Do not improvise.
- **[Migration to 4.x](references/migration.md)** — see also
  [`docs/docs/migration.md`](https://github.com/sceneview/sceneview/blob/main/docs/docs/migration.md)
  for the full rename map.

## Workflow guidance

When the user asks for a SceneView feature:

1. **Confirm the platform.** Android, shared Compose Multiplatform code or the web — don't assume.
2. **Pick the right entrypoint.** `SceneView { }` for 3D-only,
   `ARSceneView { }` for AR. Mention the matching Gradle artifact.
3. **Read the matching sample** in [Recipes](references/recipes.md) before
   writing code. If you can't find one, fall back to `llms.txt`. Never
   invent an API.
4. **Use the `remember*` helpers** at the top of the composable. Never call
   raw constructors for `Engine` / `ModelLoader`.
5. **Use `ModelNode(path)` from 4.88.** When using `rememberModelInstance`, guard the result with `?.let { … }`.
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
