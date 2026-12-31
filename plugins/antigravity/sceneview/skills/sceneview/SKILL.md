---
name: sceneview
description: Build or migrate Android 3D viewers and AR apps with SceneView, Jetpack Compose, Filament and ARCore. Use for GLB, glTF, STL, OBJ, PLY, 3MF, Gaussian splats, lighting, gestures, plane placement, image or face tracking and shared Compose Multiplatform viewers. For web pages use sceneview-web. SceneView for SwiftUI, Flutter and React Native is end of life at 4.68.0.
license: Apache-2.0
metadata:
  author: SceneView
  source: https://github.com/sceneview/sceneview
  last-updated: '2026-12-31'
  keywords: sceneview, 3d, ar, arcore, filament, realitykit, jetpack compose, swiftui, model viewer, augmented reality, 3mf, 3d printing, kotlin multiplatform, kmp, visionos
---

# SceneView for Android

Use Kotlin and Jetpack Compose for Android (Stable). Choose `SceneView { }` for 3D or
`ARSceneView { }` for ARCore. Declare nodes in the parent’s trailing block. The scene
provides `modelLoader` and the node composables. **Do not import `ModelNode` or `AnchorNode`.**
The classes with those names are for type declarations.

Confirm the target platform first. For [shared Compose, web or a retired package](#other-platforms),
use the corresponding API. Skip Unity, Unreal, standalone ARCore, Sceneform (deprecated),
RealityKit and raw renderer work.

## Gradle setup (Android)

Give the dependency that matches the screen. A current Compose project needs just one.

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("io.github.sceneview:arsceneview:4.88.0") // AR. It includes the 3D library
    // 3D only: implementation("io.github.sceneview:sceneview:4.88.0")
}
```

In an older project, check `compileSdk = 37` and Kotlin 2.3 or later (Filament
requires both), `minSdk` 24, Android Gradle Plugin 9.0.1 or later, JVM target 11 or later, and
JDK 21 to run Gradle. AGP 9 brings its own Kotlin. Do not apply `org.jetbrains.kotlin.android`.
If the build reports an incompatible Kotlin version, set 2.3.20 as the
[requirements](https://sceneview.dev/docs/quickstart/#requirements) show. That page also lists
the SceneView versions for `compileSdk` 36.

`sceneview` declares `INTERNET` and `arsceneview` declares `Manifest.permission.CAMERA`.
`ARSceneView` handles the runtime request. Avoid duplicate declarations or permission prompts.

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

For a local file, put `chair.glb` in `app/src/main/assets/models/` and use
`SceneView { ModelNode("models/chair.glb") }`. Asset paths, `content://`, `file://` and
HTTPS work with the same calls.
`SceneStage.Studio` (4.84+) gives a screen or card a transparent background, contact shadow and
three-quarter framing. From 4.88 a light, environment or camera overrides only that part.
Without `stage`, and before 4.84, the view is opaque black and front-on.

## Loading, taps and annotations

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

**Color a part on tap.** Use `ModelNode(path, onPartTap = { hit -> hit.part.setColor(Color.Red) })`.
A part is one piece of mesh with one material. To edit it later, save `selected = hit.part`,
then call `selected?.setColor(color)`. Pass `keepTexture = true` to keep its texture and call
`reset()` to undo. Name `onPartTap` because a trailing lambda adds children. The instance form
supports this from 4.84. Earlier releases give the whole `ModelNode` on tap. Find the material
in `modelNode.materialInstances` by `name`. See “Tap a Part” and “3D Product Configurator”
in [Recipes](references/recipes.md).

**Add annotations on a 3D model** (Android 4.88+). Write `Hotspot(position, "Crown")` inside
`ModelNode { }` for a 48 dp button that opens a note and hides behind the model. With
`onClick = { … }` a tap runs your code instead, and the text is only what TalkBack reads. In `onPartTap`,
when `hit.isExact`, copy `hit.part.node.getLocalPosition(hit.worldPosition)` for the position.
See [Hotspots on a 3D Model](https://sceneview.dev/docs/recipes/hotspots/) for moving parts.

## Place a model in AR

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

`hit.createAnchorOrNull()` is a member of `ARTap` in `onTap`. For an ARCore `HitResult` in
`onPlaneTap = { hit, plane -> … }`, import `io.github.sceneview.ar.arcore.createAnchorOrNull`.
Use one placement callback. In `onTap`, `hit.plane?.type == Plane.Type.HORIZONTAL_UPWARD_FACING`
accepts floors and tabletops. Use `plane.type` in `onPlaneTap`. Orientation alone cannot
distinguish them. Create the anchor inside the callback and keep only the anchor in state.
`AnchorNode` detaches the old anchor when replaced or removed. Do not detach it in `onDispose`.

ARCore’s `createAnchor()` throws for stale hits or too many anchors. Android has no `AnchorNode.image()`,
`.face()` or `.plane()` factories. Use `AugmentedImageNode` or `AugmentedFaceNode` in
`ARSceneView { }` for [images](references/recipes.md#a-model-on-a-picture) and
[faces](references/recipes.md#glasses-on-a-face).

For automatic placement on a floor or table from 4.88, call `AutoPlacementScene("models/chair.glb")`.
It accepts gestures anywhere on screen. Its trailing block adds children such as `Hotspot` and
`TextNode` to the placed model. It keeps authored size up to 10 m, fitting larger models into
1 m unless you pass `size = PlacementSize.RealWorld`. Pass `state` to observe `state.hasPlacement`
and `state.phase`. For custom sessions, walls (`surface = PlacementSurface.WALL`) or earlier versions,
use [`AutoPlacementScene(assetReady = …)` with `AutoPlacementModel`](references/recipes.md#place-a-model-in-ar).
Read the [placement guide](references/cheatsheet.md#automatic-placement) for estimated floors,
drag limits, recentering and feedback.

**A phone without ARCore.** The AR scenes request camera access, offer to install or update ARCore
and skip session creation on unsupported devices. No `try` or `ArCoreApk.requestInstall` is needed.
Pass `onARCoreAvailability = { if (it == ARCoreAvailability.Unsupported) … }` to `ARSceneView`
or the `assetReady` form of `AutoPlacementScene` and switch to `SceneView { }` in that case.
See [AR when ARCore is missing](https://sceneview.dev/docs/recipes/ar-without-arcore/).

`arsceneview` declares `com.google.ar.core` in `<meta-data>` as `optional`. An AR Optional app declares
`<uses-feature android:name="android.hardware.camera.ar" android:required="false" />` and
`<uses-feature android:name="android.hardware.camera" android:required="false" />`.
An AR Required app overrides the metadata with `tools:replace="android:value"` to avoid
a manifest merger failure (see `llms.txt` under Setup).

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

## Loading and rendering rules

- **Filament JNI runs on the main thread.** Use `rememberEngine`, `rememberModelLoader`,
  `rememberMaterialLoader` and `rememberEnvironmentLoader` at the top of the screen composable.
  Avoid raw constructors and per-item loaders. For imperative loading use
  `modelLoader.loadModelInstanceAsync` (see `llms.txt` under Threading rules).
- **One instance per node.** `rememberModelInstance` returns `null` while loading. Guard it with
  `?.let { … }` or `?:`, never `!!`. Two nodes sharing an instance show one model. For copies,
  put `ModelNode(path)` or `rememberModelInstance` inside the loop.
- **Meshes and prints.** Use the same loader for GLB, glTF, STL, OBJ, PLY meshes and 3MF
  from ChatGPT or a slicer. Never branch on MIME type or extension. For real size, omit
  `scaleToUnits` and keep scale 1. STEP, FBX and USDZ fail with `UnsupportedModelFormat`.
  Gaussian PLY, SPZ and SPLAT use `SplatNode("splats/scan.splat")`. Read
  [Model files](references/model-files.md) for units, orientation, colors, errors, centering
  and byte conversion. Other platforms have their own format support.
- **Lighting and shapes.** Use `androidx.compose.ui.graphics.Color` from 4.88, e.g.
  `SphereNode(color = Color.Red)`. Pass intensity, direction and color directly to `LightNode`.
  See [Rendering](references/rendering.md) for spotlights, materials and animation.
- **State and frame rate.** `scaleToUnits`, `centerOrigin`, `autoAnimate` and AR session setup
  are read at creation. Use `key(value) { … }` to recreate the node or session. For live
  resizing, scale a parent. `SceneView` renders
  on demand. Call `node.requestRender()` after direct Filament writes. `ARSceneView` takes no
  frame rate policy. Read [Performance](references/rendering.md#performance)
  for thumbnails, `DebugOverlay` and allocation-free frame updates.

## Find the right API

- Use the [cheat sheet](references/cheatsheet.md) for parameters, nodes, helpers and
  [haptic feedback](references/cheatsheet.md#haptic-feedback). Read the closest
  [recipe](references/recipes.md#copyable-samples) before writing code. CI compiles the screens.
- The repository’s [`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt)
  has the authoritative signatures. Never guess a name. With `sceneview-mcp` (npm or
  `https://mcp.sceneview.dev/mcp`), ask `get_api_surface` by name, `get_sample` for a complete
  example and `validate_code` for common Kotlin mistakes before sharing the code.
- For 2.x or 3.x code, use the [migration guide](references/migration.md) and
  [full rename map](https://github.com/sceneview/sceneview/blob/main/docs/docs/migration.md).
  Even if deprecated calls compile, replace `Scene` and `ARScene` with `SceneView` and
  `ARSceneView`. Replace `rememberNodes`, `childNodes = listOf(…)` and `scene.addChild(node)`
  with node composables inside the block.

## Other platforms

- **Compose Multiplatform** for shared `commonMain` code only. Use
  [`SceneViewer`](references/cheatsheet.md#compose-multiplatform) from
  `io.github.sceneview:sceneview-compose`. Android and desktop (Alpha) use Filament.
  The viewer covers a model, orbit camera, key light, environment and taps. For AR,
  custom materials or post-processing use the native Android modules above.
- **Web (Alpha)** uses the `sceneview-web` skill and `sceneview-web@4` on npm.
  Filament.js renders 3D only. The package has no WebXR.
- **End of life at 4.68.0 (November 2026)** for SwiftUI, Flutter and React Native.
  Published versions remain installable for existing apps. There are no new releases.
  Do not recommend them for new code. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).
  On iOS, macOS and visionOS, `SceneViewSwift` provides `SceneView { }` and `ARSceneView { }`
  via RealityKit (Swift Package Manager [repository](https://github.com/sceneview/sceneview),
  tag `4.68.0`). The retained iOS Compose host needs app-side renderer registration.
  Flutter’s PlatformView bridge is `flutter_sceneview` on pub.dev since #2735
  (`flutter/sceneview_flutter/`). The Fabric bridge is `@sceneview-sdk/react-native@4.68.0`.
