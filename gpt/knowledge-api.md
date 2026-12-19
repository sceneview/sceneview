<!--
  GENERATED FILE — DO NOT EDIT.
  Source of truth: /llms.txt  (SceneView 4.82.1)
  Regenerate:      node tools/generate-gpt-knowledge.js
  Drift is caught in CI (ci.yml -> repo-hygiene). Edit llms.txt instead.
  See issue #2724.
-->

# SceneView — API Reference

> Composables, node types, resource loading, camera, math, and per-platform APIs.
> Auto-generated from `llms.txt` (SceneView 4.82.1). This is a slice of the machine-readable API reference — the same content an AI reads to generate SceneView code.

## Docs

Every page below is also served as Markdown: replace the trailing `/` with `.md` (`https://sceneview.dev/docs/nodes.md`). Fetch the one page you need instead of this whole file.

- [Quickstart (Android)](https://sceneview.dev/docs/quickstart/): add the dependency and render a first model with Jetpack Compose
- [Quickstart (Apple)](https://sceneview.dev/docs/quickstart-ios/): retained documentation for end-of-life SceneViewSwift 4.68.0
- [Quickstart (Web)](https://sceneview.dev/docs/quickstart-web/): Kotlin/JS and Filament.js — Alpha
- [Nodes reference](https://sceneview.dev/docs/nodes/): every node composable, its signature, and the mistakes it invites
- [API cheatsheet](https://sceneview.dev/docs/cheatsheet/): the declarative API on one page
- [Model formats](https://sceneview.dev/docs/formats/): glTF, GLB, USDZ, and what converts into what
- [Platforms](https://sceneview.dev/docs/platforms/): what each target supports and how mature it is
- [Recipes](https://sceneview.dev/docs/recipes/): task-shaped answers to "I want to…"
- [Tap to place a 3D model in AR](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/): legacy `PlacementScene` or `ARSceneView` + `placementHit`, and when raw ARCore fits better
- [Detect and visualize ARCore planes](https://sceneview.dev/docs/recipes/ar-plane-detection-compose/): `planeFindingMode`, `planeRenderer`, `rememberDetectedPlanes`, a custom `PlaneNode` per plane
- [ARCore Geospatial anchors by latitude and longitude](https://sceneview.dev/docs/recipes/arcore-geospatial-compose/): WGS84, Terrain and Rooftop anchors in Compose, setup and billing
- [AR furniture placement app](https://sceneview.dev/docs/recipes/ar-furniture-placement-compose/): real-size GLB furniture, a Compose catalog, dragging, rotation, contact shadows, and when Unity + AR Foundation or raw ARCore fits better (Google's Scene Viewer closes on open since late October 2026)
- [AR product viewer: Unity or native?](https://sceneview.dev/docs/recipes/ar-product-viewer-unity-or-native/): SceneView `AutoPlacementScene` in Compose, the Scene Viewer intent (closes on open since late October 2026), and when Unity + AR Foundation or raw ARCore fits better
- Copyable samples (compiled in CI):
  <!-- recipes-index:start -->
  - [Animated Model with Controls](https://github.com/sceneview/sceneview/blob/main/samples/recipes/animated-model.md): Display an animated 3D GLB model in Jetpack Compose with a button to stop and restart its animations. (demo: `animation-physics`)
  - [AR Face Filter](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-face.md): Build an Android AR face filter screen in Jetpack Compose using the front camera and ARCore face mesh tracking to render a translucent lit mask on the user's face. (demo: `ar-face`)
  - [AR Tap-to-Place](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-tap-to-place.md): Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it. (demo: `ar-placement`)
  - [Blender → SceneView Asset Pipeline](https://github.com/sceneview/sceneview/blob/main/samples/recipes/blender-to-sceneview.md): Export a 3D model from Blender as a GLB file and display it in an interactive Jetpack Compose viewer.
  - [AR Camera Exposure](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-exposure.md): Build an Android AR camera screen in Jetpack Compose with a slider to adjust the camera preview exposure at runtime.
  - [Contact Shadow (procedural, works on walls)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/contact-shadow.md): Display a wall-mounted 3D TV model in Jetpack Compose with a soft procedural contact shadow behind it on the wall. (demo: `contact-shadow-preview`)
  - [Editable Model (Drag, Rotate, Scale)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/editable-model.md): Show a 3D model in Jetpack Compose that the user can drag, rotate with two fingers, and pinch to scale, with visual editing feedback. (demo: `camera-gestures`)
  - [Environment Lighting (HDR/IBL)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/environment-lighting.md): Render a 3D GLB model in Jetpack Compose lit by an HDR environment map for reflections and a shadow-casting directional light. (demo: `lighting`)
  - [Ground Shadow Catcher (3D scene)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ground-shadow-catcher.md): Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor.
  - [Model Viewer](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md): Build a Jetpack Compose screen that loads and displays a 3D GLB model the user can orbit, zoom, and pan with touch gestures. (demo: `model-viewer`)
  - [Multi-Model Scene](https://github.com/sceneview/sceneview/blob/main/samples/recipes/multi-model.md): Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting. (demo: `model-viewer`)
  - [Physics Simulation](https://github.com/sceneview/sceneview/blob/main/samples/recipes/physics.md): Build a Jetpack Compose 3D scene where tapping drops spheres that fall under gravity and bounce off a floor. (demo: `rolling-balls`)
  - [Point & Ask — explain what the camera sees (on-device AI)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/point-and-ask.md): Build an offline Android AR screen in Jetpack Compose where tapping captures the camera frame and asks on-device Gemini Nano to describe what the camera sees. (demo: `point-and-ask`)
  - [Procedural Geometry](https://github.com/sceneview/sceneview/blob/main/samples/recipes/procedural-geometry.md): Render a 3D cube, sphere, cylinder, and floor plane in a Jetpack Compose screen using procedural geometry and colored materials. (demo: `geometry`)
  - [Product Page (3D Hero + View in Your Space AR)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-page.md): Build an e-commerce product page in Jetpack Compose with a 3D GLB hero that orbits as the user scrolls, product details below it, and a View in your space button that switches to AR placement. (demo: `product-page`)
  - [3D Text Labels](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md): Place floating 3D text labels in a Jetpack Compose 3D scene that always turn to face the camera as the user orbits. (demo: `two-d-in-three-d`)
  <!-- recipes-index:end -->
- [“View in your space” does not open AR on Android](https://sceneview.dev/docs/web-ar-android/): Google's Scene Viewer closes on open since late October 2026 (model-viewer issue 5210), including Shopify's built-in AR button; WebXR in Chrome still works; `ar-modes="webxr quick-look"` and in-app placement as fixes
- [3D in Compose Multiplatform](https://sceneview.dev/docs/compose-multiplatform/): `SceneViewer` in `commonMain`, Filament on Android and desktop (Alpha), what iOS gets, and Kool, KorGE, Korender or Filament compared
- [Display a 3D model in an Android XR spatial app with Compose](https://sceneview.dev/docs/android-xr/): use Jetpack XR’s experimental `SpatialGltfModel` in a `Subspace` on the headset and SceneView `ModelNode` for the same GLB on a phone. SceneView has no native `Subspace` renderer. Hosting its viewport in a `SpatialPanel` remains unvalidated.
- [Which 3D & AR library](https://sceneview.dev/docs/3d-ar-library/): the dependency and a minimal working example per platform — Compose, Views, Compose Multiplatform, SwiftUI, web
- [Sceneform replacement](https://sceneview.dev/docs/sceneform-replacement/): moving from Sceneform, class by class, and from SceneView 2.x code
- [Migration guide](https://sceneview.dev/docs/migration/): every breaking change between SceneView versions
- [Troubleshooting](https://sceneview.dev/docs/troubleshooting/): symptom, cause, fix
- [FAQ](https://sceneview.dev/docs/faq/): the questions that come back

## Reference

- [Full API reference](https://sceneview.dev/llms-full.txt): this file — setup, composables, every node type, threading rules, recipes
- [API index](https://sceneview.dev/llms.txt): quick links and a compact overview (~15 kB)
- [Generated API docs — 3D](https://sceneview.dev/api/sceneview/latest/sceneview/): Dokka output for `sceneview`
- [Generated API docs — AR](https://sceneview.dev/api/sceneview/latest/arsceneview/): Dokka output for `arsceneview`

## Working with an AI assistant

- [Use SceneView with your AI coding agent](https://sceneview.dev/docs/ai-agents/): one-step install for Claude Code, Codex, Cursor, Gemini CLI, and any AGENTS.md tool
- [Use SceneView with AI assistants](https://sceneview.dev/docs/ai-context/): how to hand this file to any assistant, and how to install the MCP server
- [AI-assisted development](https://sceneview.dev/docs/ai-development/): the prompts and workflows that produce code which compiles
- [Open a 3D model by link](https://sceneview.dev/view): to show a user a model without writing code, link to `https://sceneview.dev/view?url=<URL-encoded https link to a .glb, .gltf or .3mf>`, optionally `&usdz=<URL-encoded .usdz>` for AR on iPhone; the file loads straight from its host, which must send CORS headers (GitHub raw links do)

## Optional

- [Architecture](https://sceneview.dev/docs/architecture/): how the renderer, the node graph and Compose fit together
- [Performance](https://sceneview.dev/docs/performance/): frame budget, quality levels, what costs what
- [Testing](https://sceneview.dev/docs/testing/): testing a scene without a device
- [Integrations](https://sceneview.dev/docs/integrations/): Sketchfab, Rerun.io and other outside pieces
- [Sourced December 2026 comparison](https://sceneview.dev/docs/comparison/#by-the-numbers-as-of-december-2026) covering Sceneform, Filament, ARCore, Unity as a Library, and Rajawali.
- [Samples](https://sceneview.dev/docs/samples/): the demo apps and what each one shows
- [Community](https://sceneview.dev/docs/community/): where to ask
- [SceneView for teams](https://sceneview.dev/teams.html): for a company whose app ships SceneView — upgrades from 2.x, blocking crash fixes and custom 3D/AR features done with the maintainers, scoped and quoted per request, invoiced by Open Source Collective; contact hello@sceneview.dev
- [Changelog](https://sceneview.dev/docs/changelog/): what changed, release by release

## Website

The home page carries live 3D, but every word on it is static HTML: an agent reading `https://sceneview.dev/` without JavaScript or WebGL gets the whole page.

- [Home](https://sceneview.dev/): what SceneView is (an open source Android SDK for 3D and AR in Jetpack Compose), the copyable Gradle dependency, one interactive model next to the Compose code that produces it, browser demos, apps built with SceneView, apps in production, SceneView for Teams and Sponsors
- [Playground](https://sceneview.dev/playground.html): inspect a sample or open your own GLB, glTF or 3MF model in the browser, rendered by the web SDK
- [Production](https://sceneview.dev/production.html): apps whose public builds include SceneView, with the evidence for each; not endorsements
- [Sponsors](https://sceneview.dev/sponsors.html): how SceneView is funded (Open Collective, GitHub Sponsors); every transaction is public
- [Asset credits](https://sceneview.dev/credits.html): author and license of every 3D model the demos and the site use
- Apps built with SceneView by its maintainers: [3D AR Viewer](https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera) (open GLB, STL and OBJ files and place them in AR at real size; [page](https://thomasgorisse.github.io/arcamera/)), [Will It Fit](https://play.google.com/store/apps/details?id=com.gorisse.thomas.willitfit) (check furniture dimensions in a 3D room, then in AR; [page](https://thomasgorisse.github.io/willitfit/)), [SceneView for Shopify](https://sceneview.dev/shopify/) (turns product photos into 3D and AR views for a Shopify store)

---

## Start here — complete Android screens

These examples compile as they are against `io.github.sceneview:arsceneview:4.82.1` (CI builds every
Kotlin block of this file). Put the `.glb` under `src/main/assets/models/`.

**A 3D model the user turns with a finger.** The default camera orbits on one-finger drag, zooms on
pinch and pans on two-finger drag: no gesture code is needed.
```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ModelViewerScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        // ModelNode is a member of this block: no import for it
        // null while the file loads, then the model appears
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1f)
        }
    }
}
```

**Loading state and errors.**

`rememberModelInstance` returns `null` while loading or after a failure; use
`rememberModelLoadState` to tell them apart. Keep the scene visible and overlay its status.
Incrementing `retry` changes the composition `key` and starts a fresh load of the same path;
recomposition alone does not retry.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberModelLoadState

@Composable
fun ModelViewerWithLoading() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var retry by remember { mutableIntStateOf(0) }
    val state = key(retry) { rememberModelLoadState(modelLoader, "models/helmet.glb") }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            if (state is ModelLoadState.Ready) {
                ModelNode(modelInstance = state.instance, scaleToUnits = 1f, autoAnimate = true)
            }
        }
        when (state) {
            is ModelLoadState.Loading -> CircularProgressIndicator()
            is ModelLoadState.Failed -> Button(onClick = { retry++ }) { Text("Load failed. Retry") }
            is ModelLoadState.Ready -> Unit
        }
    }
}
```

### AR model placement

`AutoPlacementScene` places the model automatically at its authored size and accepts gestures
anywhere on screen. After 600 ms of tracked search without a usable surface, `SURFACE`
tries an estimated floor. If no floor height is known, it assumes 1.3 m below the camera.
The model can ease onto a detected plane or a refined world anchor.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface.

Drags stay inside detected polygons within 3 m by default. On a known floor, set
`state.allowsOffPolygonFloorDrag = true` to slide past the edges up to 5 m away and
`state.showsContactShadow = true` for a soft shadow beyond the edge. Estimated floors
allow dragging up to 5 m regardless of the flag.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARPlacementScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "models/toy_car.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = instance != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        instance?.let { AutoPlacementModel(placement, state, it) }
    }
}
```
Nothing else is needed: the AR screen asks for the camera permission itself (and shows its own
card after a denial), and checks that ARCore is installed. The manifest choices are in Setup above.

---

## Open any 3D file — Android

Use **one entry point** for every supported mesh format. Put the file under `src/main/assets/`,
or pass a `content://`, `file://` or HTTPS location to the same helper:
`rememberModelInstance(modelLoader, "models/part.stl", unit = ModelUnit.Millimeters)`.
Import `io.github.sceneview.core.model.ModelUnit`. `ModelLoader.supportedFormats` contains
`GLB`, `GLTF`, `THREE_MF`, `STL`, `OBJ`, `PLY_MESH` (`ModelFormat` in the same package).

| Format | Unit used in the scene | Colors / textures | One-liner (inside a composable) |
|---|---|---|---|
| `.glb` | Meters, fixed by glTF | glTF materials and textures | `rememberModelInstance(modelLoader, "model.glb")` |
| `.gltf` | Meters, fixed by glTF | glTF materials and sibling textures/buffers | `rememberModelInstance(modelLoader, "model.gltf")` |
| `.3mf` | Declared unit → meters; Z-up → Y-up | Object/triangle colors; no textures | `rememberModelInstance(modelLoader, "print.3mf")` |
| `.stl` (ASCII / binary) | Millimeters by default; override with `unit` | Gray mesh; no textures | `rememberModelInstance(modelLoader, "part.stl", unit = ModelUnit.Millimeters)` |
| `.obj` | Millimeters by default; override with `unit` | Gray automatically; `ObjLoader` with an MTL resolver reads colors; no textures | `rememberModelInstance(modelLoader, "part.obj", unit = ModelUnit.Inches)` |
| `.ply` mesh (ASCII / binary) | Millimeters by default; override with `unit` | Vertex RGBA; no textures | `rememberModelInstance(modelLoader, "scan.ply", unit = ModelUnit.Meters)` |

`ModelUnit` offers `Meters`, `Centimeters`, `Millimeters`, `Inches`. It only changes unitless
STL/OBJ/PLY meshes. GLB/glTF stay in meters and 3MF retains its declared unit even when `unit` is
passed. **Real size:** omit `scaleToUnits` (or pass `null`), keep the default node scale of 1;
`scaleToUnits = 1f` fits the model into a one-meter box and discards its authored size.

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

For AR, load the same instance before calling `AutoPlacementScene` and pass it to
`AutoPlacementModel(placement, state, instance)`. The model keeps its authored dimensions in meters by default.
See the [automatic placement recipe](#automatic-placement-recommended).

**Unsupported on Android:** STEP, FBX and USDZ (and unknown inputs) are refused before Filament
parses them, with `io.github.sceneview.core.model.UnsupportedModelFormat(extension)`: thrown by
`createModel*` / `createModelInstance*` and `awaitModelInstance`, so
`rememberModelLoadState(modelLoader, location, unit = ModelUnit.Millimeters)` shows it as
`ModelLoadState.Failed.error`. `rememberModelInstance`, the `suspend` `loadModel` /
`loadModelInstance` / `loadInstancedModel` and the `*Async` callbacks log it and return `null`
(an empty list for the instanced loads), as they do for a file a converter cannot parse (an HTML
error page saved as `.stl`).
`ModelFormat.sniff(fileName: String?, head: ByteArray)` also recognizes `PLY_SPLAT` and `SPZ`,
but they require `SplatNode` / `SplatParser`, not mesh loading: they are excluded from
`supportedFormats` and refused by `ModelConverter` / `ModelLoader` with the same typed error.

For raw bytes in shared Kotlin code, use `ModelConverter.toGlb(bytes, format, unit)` from
`io.github.sceneview.core.model`, after `ModelFormat.sniff(fileName, bytes)`. Recognizable bytes
win over a wrong extension; the extension is the fallback. Supply the complete file for 3MF's
ZIP-directory check and binary STL's length/count check. A bare `.ply` extension defaults to
mesh; its header distinguishes Gaussian splats. GLB is returned without copying. JSON glTF is
wrapped in a GLB JSON chunk; its resource URIs are retained and must still be resolved.
The shared API runs on Kotlin platforms; Apple Swift and the web JavaScript APIs retain their
own entry points and format support (see their sections below).

## Android camera permission recovery

`resolveCameraPermissionRecovery`, `ARCameraPermissionRecovery` and
`ARCameraPermissionState.recovery` are `@ExperimentalSceneViewApi`. Opt in where you use
them with `@OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)`: the recovery
policy may evolve. The legacy boolean constructor and `permanentlyDenied` remain stable.

The built-in camera card and the Android demo share `resolveCameraPermissionRecovery(rationaleBefore, rationaleAfter, elapsedMs, earlierUnexplainedRefusals)` in `io.github.sceneview.ar`. Call it only after a refused request. The rationale parameters have Android's `shouldShowRequestPermissionRationale(CAMERA)` meaning (`true` recommends a rationale), the inverse of `ARPermissionHandler.shouldShowPermissionRationale()`. Pass monotonic elapsed milliseconds and the number of earlier consecutive answers with no rationale flag; reset that count on a grant or a raised rationale flag. The timing threshold and refusal heuristic may evolve; use the returned enum instead of duplicating them.

`ARCameraPermissionState.recovery` is the single source of truth for custom overlays: `Request` offers **Allow camera**, `SettingsWithRequest` makes **Open settings** primary and keeps **Allow camera** as a secondary action with neutral copy, and `Settings` offers settings alone. Repeated Back dismissals and fast answers are ambiguous, so neither removes the request action nor claims camera access was turned off. Only a raised rationale flag falling after refusal selects settings alone. This policy is Android-specific; other platforms use their native permission flow.

The original three-argument state constructor and `permanentlyDenied` getter remain available. That legacy boolean conservatively recommends settings for both `SettingsWithRequest` and `Settings` (`recovery != Request`), as does `ARCore.onCameraPermissionDenied`; it does not prove a permanent denial. Use `ARSceneView.onCameraPermissionStateChanged` for the complete state, including `null` after a grant read on return from settings. Direct `ARCore` hosts retain their existing denial and grant callbacks; the scene's internal recovery property and callback are not added to the public API.

## Android overlay and transient-message coordination

`io.github.sceneview.ar.LocalAROverlayVisibility` is an `@ExperimentalSceneViewApi`
Compose local with type `ProvidableCompositionLocal<((Boolean) -> Unit)?>`, default
`null`; opt in with `@OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)`.
Provide a stable listener above `ARSceneView` or standalone SDK overlays to defer
snackbars while an SDK card is shown. These centered cards emit `true` on
entering composition and `false` on leaving: coaching cards (including their exit
transition), the camera permission card, the ARCore availability card and the
"camera in use" card `ARSceneView` shows while another scene holds the camera.
Count these balanced events when several cards may coexist; the "Surface found" pill
and the plane-discovery tips card emit none. Replacing the listener releases every card from the old one before
registering it with the new one. Removing a `SnackbarHost` while the count is
positive keeps its queued message from timing out before it can be shown. This
contract is Android-specific; other platforms use native overlay lifecycles.
Existing overlay signatures are unchanged.

## Core Composables

### SceneView — 3D viewport

Full signature:
```kotlin
@Composable
fun SceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean = true,
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(), // render-on-demand by default — see note below
    renderInvalidator: RenderInvalidator? = null,   // escape hatch for changes made below the library (direct Filament edits)
    renderQuality: RenderQuality = RenderQuality.Default,   // Cinematic / Default / Performance — see "Render Quality"
    autoCenterContent: Boolean = true,   // library-level auto-center — see note below
    autoFitContent: Boolean = false,     // auto-frame camera to content — see "Auto-fit camera framing"
    framingPadding: Float = DEFAULT_FRAMING_PADDING,   // 0.15 — air around auto-fit content, additive fraction (NOT iOS's multiplier)
    fitMode: FitMode? = null, // null = coverage-aware Silhouette + clip/composed envelope, Corners otherwise
    animationEnvelope: AnimationEnvelope? = null, // world-space poses overriding the automatic envelope
    contentPadding: PaddingValues = PaddingValues(0.dp),   // animate this, never resize the composable
    clipToContentPadding: Boolean = false,                 // opaque cover only: skip hidden pixels
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader, isOpaque = isOpaque),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),  // dual-light default — soft opposite fill
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? = remember { createDefaultCameraManipulator(eyePosition = cameraNode.worldPosition) },  // starts at cameraNode's position, read once, never rebuilt
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,   // In-app video recording (no MediaProjection) — see "Capture the scene"
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null, // observes presented frames; does not keep the loop awake
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null, // drives animation; keeps OnDemand awake until null
    disallowParentIntercept: Boolean = false, // true keeps drags from a scrolling/draggable Compose parent (Android)
    content: (@Composable SceneScope.() -> Unit)? = null
)
```

**Default look (premium product shot):** soft DPCF shadows from a high key light (`DEFAULT_MAIN_LIGHT_DIRECTION`, above and slightly right-front, so the shadow pools under the model) + a fill from upper-left-back, SSAO at MEDIUM quality with bilateral upsampling, bloom 0.10, FXAA — `RenderQuality.Default`; override with `renderQuality = RenderQuality.Performance` / `Cinematic`, your own `mainLightNode`, or `view.*` options. **Defaults changed in v4.0.10+:** shadows ON (mainLight + fillLight), SSAO + bloom enabled, neutral exposure (~1.0), dual-light setup out-of-the-box. Tone mapper: Khronos PBR Neutral (#4595 — identity up to 0.76, so base colors display as authored; `rememberARView` keeps Filmic). Old look: `view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)`. No more "flat-lit chrome look" — drop a model in and it renders cinematic by default.

**`frameRatePolicy` (default `FrameRatePolicy.OnDemand()`, v4.38.0+ / #3108) — breaking change:** it replaces the `isRendering: Boolean` parameter, which is **removed, with no deprecated overload**. Before v4.38.0 a `SceneView` drew every vsync for as long as it was composed, whether or not anything had changed; a static 3D screen therefore kept the GPU redrawing an identical frame 60 or 120 times a second, which reads to the user as battery drain and thermal throttling on devices whose Choreographer keeps ticking a visually static UI.

Three policies:

- **`FrameRatePolicy.OnDemand()`** (default) — draw while something is happening, then park. The library tracks the change itself, so there is nothing to compute at the call site: a touch in flight, a camera manipulator still coasting or easing, a playing glTF animation, a smooth transform, a decoding video, a `ViewNode`, a sorting `SplatNode`, an async model or environment load, an active `surfaceMirrorer`, a pending auto-center/auto-fit, a non-null `onAnimationFrame` driver, a node added / moved / removed, a visibility, geometry or material change, a surface resize, a lifecycle resume. While any of those holds, the scene renders at the display's full cadence and votes for the display's maximum refresh rate; once they all stop it draws a short tail of settle frames and then **parks** — the loop suspends on the snapshot instead of polling, so an idle scene schedules no work at all, and the frame-rate vote is withdrawn so a variable-refresh-rate panel can drop to its idle mode.
- **`FrameRatePolicy.Continuous()`** — the pre-v4.38.0 behavior verbatim: a frame every vsync, display-max vote held the whole time. Use it when the scene is driven by something the library cannot see and you do not want to invalidate by hand (an external simulation writing into Filament each frame, a custom `Renderer` hook, a texture updated off-thread).
- **`maxFps`** — an optional ceiling on **either** mode (`OnDemand(maxFps = 30)`, `Continuous(maxFps = 30)`), never a mode of its own: the type asks two independent questions, *when* may a frame be drawn and *how fast at most*. A capped scene never presents faster than `maxFps` and votes for `maxFps` rather than the display maximum (never above what the panel can do) — for a deliberate cadence, e.g. a 30 fps product turntable on a 120 Hz panel. A cap can only be met on a whole number of vsyncs, so the requested period is rounded **up** to whole vsyncs of the real display: `maxFps = 90` on a 120 Hz panel therefore runs at 60, because 90 is not reachable there and 120 would break the promise. `maxFps` is `null` (the display's cadence, the default) or strictly positive (`require` at construction).

**Read this before generating any code that changes a scene at runtime — it is the one way `OnDemand` goes wrong, and it fails silently.** Nothing crashes, logs or throws: the screen keeps showing the previous frame, and the user reads it as a dead control.

- **Every public mutator of a SceneView type asks for its own frame.** `lightNode.intensity`, `.color`, `.lightDirection`, `.falloff`, `.isShadowCaster`, `setIntensityCandela`, `setSpotLightCone`; `cameraNode.setExposure(…)`, `setProjection`, `setLensProjection`, `focusDistance`, `lookAt`, `projectionTransform`; a node's `transform` / `position` / `quaternion` / `scale`, `isVisible`, `materialInstance`, `setMaterialInstanceAt`, `setGeometry`, `setPriority`, `setCulling`, `setLayerMask`, `setMorphWeights`, `setBonesAsMatrices`, `axisAlignedBoundingBox`, shadow and blend-order flags. Do **not** generate a `requestRender()` after these, and do not reach for `Continuous()` to make them show — they invalidate on their own (`Component.onComponentChanged()`).
- **Nothing written on a raw Filament object does.** The library hands the object out and never sees it again, so no bookkeeping is left to observe the write. Exhaustively: a `MaterialInstance` parameter written with `setParameter`; a light property written through `LightManager`; a `Skybox` or `IndirectLight` assigned or mutated (`intensity`, `setRotation`) straight on the Filament `Scene`; morph-target weights and bone transforms written through `RenderableManager`; an external `Stream` (camera, video) pushing content; runtime `View` options (bloom, AO, dynamic resolution, blend mode) on a `View` you own. **If the type you are writing to is in `com.google.android.filament`, emit a `requestRender()`.**

Both escape hatches are main-thread and fire-and-forget, so before a `PixelCopy` or screenshot you request the frame and then wait for your next `onFrame`:

```kotlin
// From a node you hold:
node.requestRender()

// From anywhere else — a material or IBL edit, or right before a PixelCopy / screenshot:
val invalidator = rememberRenderInvalidator()
SceneView(renderInvalidator = invalidator) { /* … */ }
// later
indirectLight.intensity = 30_000f
invalidator.requestRender()
```

Measured on a parked demo screen (#3718): dragging an *Environment rotation* slider 302° → 100° and an *Exposure* slider 1.00 → 2.72 produced **0** frames and left the viewport lit the old way. Both writes went into an `IndirectLight`. This is the single most likely defect in generated `OnDemand` code.

**`ARSceneView` has no `frameRatePolicy` parameter and never parks** — do not generate one. A live camera feed is never idle. Its loop skips only the GPU submit, on a vsync where ARCore returns a duplicate `Frame.timestamp` and nothing in the virtual scene changed; `session.update()` runs every vsync, so tracking, anchors and plane detection are unaffected.

**A `ViewNode` and a `VideoNode` are driven from outside the library** — an Android `View` hierarchy redrawing on its own schedule, a `MediaPlayer` decoding — so neither can be tracked through the scene graph. Both report themselves active from the one observable fact, every buffer their `SurfaceTexture` receives: an animating view or a playing video holds the full cadence, a finished view or a paused video parks with the rest of the scene (a paused player's **seek** or frame-step is one such buffer, and it is drawn). Neither is "permanently active" — do not generate a warning saying a `ViewNode` costs a screen its idle saving.

**Drive animations with `SceneView(onAnimationFrame = …)`; observe presentations with `onFrame`.**
A non-null `onAnimationFrame: ((Long) -> Unit)?` wakes a parked `OnDemand` scene and keeps it active
without `requestRender()` or a switch to `Continuous()`. Pass `null` to let the settle tail finish
and park again. Subscribing queues a frame so a short animation's final edits still reach the
surface if the callback is cleared before the FPS cap permits presentation.
The callback runs before scene updates on every render-loop tick with a ready
surface, including ticks the GPU declines to present; `maxFps` still caps presentation. Mutating
Compose state here is supported; direct node writes can affect the same frame, while Compose
changes reach nodes after recomposition. `onFrame` stays a pure observer called only after a
presented frame and never keeps the scene awake. The existing overload is retained for binary
compatibility and hidden from source calls. This callback is Android `SceneView`-specific: `ARSceneView` uses
its ARCore session loop, and other platforms have separate render loops and callback APIs.

**A camera pose written from `onFrame` is overwritten on the next frame while a `cameraManipulator` is installed:** the loop updates the manipulator, calls its `getTransform()` exactly once, passes that pose through the camera-swap continuity resolver, and applies the resolved transform when it differs from `cameraNode.transform`. Pass `cameraManipulator = null` while a script owns the camera (as `applyCinematicOrbit` requires), or install a manipulator whose `getTransform()` returns the scripted pose—for example, a wrapper around the default manipulator that returns `cameraNode.transform` while the script owns it.

**`SceneView(onFrame = …)` and `node.onFrame = { … }` are opposites, despite the name.** `SceneView`'s runs *after* its frame was presented and holds the loop open for nothing — it is an observer. `Node.onFrame` runs *before* the frame is drawn and **pins the loop**: `Node.isFrameActive` reads a non-null slot as a standing request for a frame every tick, because it is a driver (`PhysicsNode` steps its simulation there) and a driver that only runs when a frame happens could never produce the first one. So `node.onFrame = null` is how a node stops asking, and a transform written in it is on screen in the same frame, not one late. Do not generate a `node.onFrame` that merely observes — hold the value in Compose state instead, or the scene never parks. The library's own per-frame work does not use that slot and pins nothing: `BillboardNode` and `TextNode` re-orient only when the camera actually moved, a settled `PhysicsNode` reports itself idle, `rememberModelAnimationState` observes for free.

A **new or resized surface** (first attach, app foregrounded, foldable folded/unfolded, split-screen resize) holds no pixels of its own, so the library always presents into it before parking again — you never have to handle a configuration change yourself. An **async model load** finalizes correctly too: `ModelLoader.isLoading` is one of the tracked sources, because Filament finishes texture uploads from inside the frame loop. Do not generate `modelLoader.progress < 1f` for this: `progress` reports Filament's progress over the last async resource load and is **0**, not 1, for a loader that was never asked for one — a procedural scene would read as "still loading" forever and never park.

Migration from `isRendering`:

```kotlin notest before/after comparison table — the left column is the removed API and does not compile by design
// Before                                    // After
SceneView(isRendering = true)  { }           SceneView(frameRatePolicy = FrameRatePolicy.Continuous()) { }
SceneView(isRendering = isDirty) { }         SceneView { }   // OnDemand is the default — delete the dirty-tracking
```

The whole `isDirty` / `dirtyToken` / `LaunchedEffect(delay(200))` pattern the old parameter required is now the library's job: **delete it**, do not translate it.

**`autoCenterContent` (default `true`):** all DSL `content` nodes are parented to an intermediate content-root node which the library translates once — on the first frame their union bounding box is non-empty — so the content centroid lands on the **world origin** and renders centered without per-node `ModelNode(centerOrigin = …)`. It lands on the origin, **not** on the camera manipulator's `targetPosition` — the two coincide only for the default target, which is why the camera-to-subject distance is `\|orbitHomePosition\|` (see \"Camera\"). Lights / camera are `SceneView` parameters (never DSL children) so they stay put. Pass `autoCenterContent = false` for scenes with intentional off-center placement — authored world positions then survive. Mirrors the iOS `autoCenterContent` modifier.

Minimal usage:
```kotlin
@Composable
fun My3DScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(),
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                ?: createEnvironment(environmentLoader)
        },
        mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f }
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
        }
    }
}
```

### ARSceneView — AR viewport

Full signature:
```kotlin
@Composable
fun ARSceneView(
    modifier: Modifier = Modifier,
    surfaceType: SurfaceType = SurfaceType.Surface,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    sessionFeatures: Set<Session.Feature> = setOf(),
    playbackDataset: File? = null,                 // Replay an MP4 recorded via ARRecorder. See "AR Recording & Playback".
    playbackDatasetUri: android.net.Uri? = null,   // Scoped-storage replay (content:// or file://) — mutually exclusive with playbackDataset (#1845).
    sessionCameraConfig: ((Session) -> CameraConfig)? = ::highestResolutionCameraConfig,  // Picks the highest-res 30fps BACK config so ARRecorder records at full resolution (#1065). Pass null for ARCore's stock default, ::frontCameraConfig for Augmented Faces, or `cameraConfigFilter { ... }` for a DSL-built selector (#1733).
    flashMode: Config.FlashMode = Config.FlashMode.OFF,  // SceneView passes OFF/TORCH changes directly to ARCore (#1732).
    // Before offering TORCH, check CameraCharacteristics.FLASH_INFO_AVAILABLE for session.cameraConfig.cameraId.
    // ARCore's setFlashMode has no effect on devices without flash hardware.
    // Typed Config.*Mode DSL params (#1766) — applied BEFORE sessionConfiguration so the callback still wins. All reactive.
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode: Config.DepthMode? = null,  // Visible marks request supported AUTOMATIC only with no mode or sessionConfiguration.
    instantPlacementMode: Config.InstantPlacementMode = Config.InstantPlacementMode.DISABLED,
    geospatialMode: Config.GeospatialMode = Config.GeospatialMode.DISABLED,                    // Needs Cloud key + ACCESS_FINE_LOCATION.
    streetscapeGeometryMode: Config.StreetscapeGeometryMode = Config.StreetscapeGeometryMode.DISABLED,  // Needs geospatialMode = ENABLED.
    cloudAnchorMode: Config.CloudAnchorMode = Config.CloudAnchorMode.DISABLED,                 // Needs Cloud key.
    augmentedFaceMode: Config.AugmentedFaceMode = Config.AugmentedFaceMode.DISABLED,           // Needs Session.Feature.FRONT_CAMERA.
    imageStabilizationMode: Config.ImageStabilizationMode = Config.ImageStabilizationMode.OFF,
    semanticMode: Config.SemanticMode = Config.SemanticMode.DISABLED,
    updateMode: Config.UpdateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE,
    focusMode: Config.FocusMode = Config.FocusMode.AUTO,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,  // Escape hatch — runs AFTER all typed params above.
    planeRenderer: Boolean = true,  // The one plane renderer (#4307): dots on floors, dashes on walls, rings on ceilings. false FADES the surfaces out; detection, hit tests and gestures keep working. Planes draw only if this AND sceneUnderstanding.planeVisualization are true when sceneUnderstanding is non-null; null = planeRenderer decides alone (#5134).
    sceneUnderstanding: SceneUnderstanding? = null,  // v4.10.0+ — grouped occlusion/lighting/physics/planeVisualization (#1767, RealityKit parity). null = use the individual flags. Never turns planes back on over planeRenderer = false.
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    view: View = rememberARView(engine),
    renderQuality: RenderQuality? = null,   // v4.19.0+ (#2524) — one-line preset; NULLABLE: null keeps createARView's camera-feed-tuned defaults (no SSAO/bloom). Pass Performance/Cinematic to opt in. Preserves Filmic with luminance scaling (EVILS).
    isOpaque: Boolean = true,
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberAREnvironment(engine),
    mainLightNode: LightNode? = rememberMainLightNode(engine),
    fillLightNode: LightNode? = rememberFillLightNode(engine),  // v4.3.0+ — dual-light AR baseline; pass null for single-light
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    cameraExposure: Float? = null,  // Filament absolute exposure scale (1.0 ≈ ISO 100). NOT EV stops; negative = black framebuffer (#1179). Prefer null.
    emissiveFollowsLightEstimate: Boolean = true,  // ENVIRONMENTAL_HDR: glTF emissive glow follows the room (x0.2..1 of the authored KHR_materials_emissive_strength, #4950). false if you set emissiveStrength yourself.
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionFailed: ((exception: Exception) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,  // Typed sealed-class equivalent — see "Error Handling" (#1759).
    onPlaybackFailed: ((exception: Exception) -> Unit)? = null,       // Dataset-replay failures (bad MP4 path / unreadable dataset) — see "AR Recording & Playback".
    onConfigDowngraded: ((downgrade: ARConfigDowngrade) -> Unit)? = null,  // A requested capability was silently downgraded — see "ARConfigDowngrade" (#2096).
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onTrackingFailureChanged: ((trackingFailureReason: TrackingFailureReason?) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,   // In-app video recording of the composited AR scene — see "Capture the scene"
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    permissionHandler: ARPermissionHandler? = null,   // omit for auto-detect from ComponentActivity; passing null explicitly SKIPS permission checks
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,   // inside a NavHost with transitions pass rememberHostLifecycle() — see the note below
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = { ARCameraPermissionOverlay(it) },   // Built-in "Camera access needed" card; null draws nothing.
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = { ARCoreAvailabilityOverlay(it) },  // Built-in "ARCore missing / couldn't start AR" card; null draws nothing.
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,   // Non-null = ARCore cannot serve the session; null = it can again.
    onCameraPermissionStateChanged: ((state: ARCameraPermissionState?) -> Unit)? = null,  // Non-null = session held back until the camera is granted (same instance the overlay gets: recovery, permanentlyDenied, request(), openSettings()); null = granted, AR starting. Hide your own loading chrome while non-null, or it covers the card (#4452). Not called once the scene leaves composition.
    planeDepthOcclusion: Boolean = true,  // Hide marks behind real objects. false from the start also keeps implicit depth off.
    content: (@Composable ARSceneScope.() -> Unit)? = null
)
```

**Note — the display stays on while `ARSceneView` is composed (#4392).** An AR session is used
without touching the screen, so the composable sets `keepScreenOn` on its host view and hands
the previous value back when it leaves the composition. Nothing to add in app code; a 3D
`SceneView` leaves the display timeout alone.

**Note — AR screen inside a `NavHost`: pass `lifecycle = rememberHostLifecycle()`.** By default
`ARSceneView` follows `LocalLifecycleOwner`, which inside a `NavHost` is the destination: it leaves
`RESUMED` when the exit transition *starts*, so the camera stops and its last image stays frozen on
screen for the whole transition. A view whose camera stopped presents nothing more: while another
`ARSceneView` holds the camera, its nodes keep ticking but are not drawn.
`rememberHostLifecycle()` (opt-in, `io.github.sceneview.ar`) returns the host ACTIVITY's
lifecycle: the session runs while the composable is in the composition and the activity is
resumed, pauses when the activity pauses, and is closed on disposal. Do not add your own
`session.pause()` on navigation.

```kotlin
@Composable
fun ArDestination() {   // the content of a NavHost `composable("ar") { ArDestination() }`
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        lifecycle = rememberHostLifecycle(),
    )
}
```

Keep the default where the host keeps the AR screen composed but not visible (a `ViewPager2`
page, a screen under a full-screen `dialog()` destination): with `rememberHostLifecycle()` the
camera would stay on there. Two `ARSceneView`s resumed at once share the single camera: the one
that resumed last runs; the other shows the built-in **Camera in use** card (in light and dark
themes), rather than an unexplained black or frozen view. The card clears and the waiting view
resumes automatically when the holder is disposed, paused or fails to resume. A camera turn
yielded to another scene is not a failure and does not call `onSessionFailed` / `onSessionFailure`.
Known limit: on a predictive back gesture from one AR screen to another, the screen under the
finger waits for the camera until the gesture ends.

**Note — `renderQuality` on `ARSceneView` is NULLABLE (#2524, v4.19.0+).** Unlike the 3D
`SceneView` (where it defaults to `RenderQuality.Default`), the AR composable defaults
`renderQuality` to **`null`** so existing AR scenes keep the camera-feed-tuned defaults from
`createARView` (minimal post-processing — no SSAO/bloom — over the live feed, soft DPCF shadows).
A preset never turns SSAO or bloom on over the camera feed either. Pass a preset
explicitly to opt in, e.g. `ARSceneView(renderQuality = RenderQuality.Performance) { }` for
battery-sensitive overlays. The luminance-scaled Filmic AR tone mapper that round-trips the camera background
(#1434) survives every preset. You can still tune imperatively via
`view.applyRenderQuality(...)` on the `rememberARView(engine)` instance (see "Render Quality").
If you set a custom Filmic `ColorGrading` on an AR view, add `.luminanceScaling(true)` to its builder or camera colors will drift.

Minimal usage:
```kotlin
@Composable
fun MyARScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        // Typed Config.*Mode DSL params (#1766) — preferred over a sessionConfiguration callback
        // for the common cases. Each is reactive; flipping them via Compose state recomposes
        // the AR session config.
        depthMode = Config.DepthMode.AUTOMATIC,
        instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP,
        // Rear camera: SceneView passes the selected light estimation mode to ARCore unchanged
        // (default ENVIRONMENTAL_HDR since v4.3.0). To opt out, uncomment the callback below.
        // Front camera: ARSession.configure always disables light estimation after the callback.
        // sessionConfiguration = { _, config -> config.lightEstimationMode = Config.LightEstimationMode.DISABLED },
        onSessionCreated = { session -> /* ARCore session ready */ },
        onSessionResumed = { session -> /* session resumed */ },
        onSessionFailed = { exception -> /* ARCore init error — show fallback UI */ },
        onSessionUpdated = { session, frame -> /* per-frame AR logic */ },
        onTrackingFailureChanged = { reason -> /* camera tracking lost/restored */ }
    ) {
        // ARSceneScope DSL here — AnchorNode, AugmentedImageNode, etc.
    }
}
```

### Tracking-failure messages (user-facing strings)

`TrackingFailureReason` carries the *why* of a tracking loss — surface it to the user with an actionable hint, not a silent black screen. This snippet is self-contained (the `android-demo` sample ships the same mapping, backed by string resources, as `demo/common/TrackingFailureMessages.kt` — copy that file if you want string resources):

```kotlin
var failure by remember { mutableStateOf<TrackingFailureReason?>(null) }

ARSceneView(
    modifier = Modifier.fillMaxSize(),
    onTrackingFailureChanged = { failure = it },
)

// In a status banner — map every reason to an actionable hint:
val hint = when (failure) {
    TrackingFailureReason.BAD_STATE -> "AR session error — try restarting"
    TrackingFailureReason.INSUFFICIENT_LIGHT -> "Not enough light — try a brighter area"
    TrackingFailureReason.EXCESSIVE_MOTION -> "Moving too fast — slow down"
    TrackingFailureReason.INSUFFICIENT_FEATURES -> "Not enough detail — point at a more textured surface"
    TrackingFailureReason.CAMERA_UNAVAILABLE -> "Camera unavailable — close other camera apps"
    TrackingFailureReason.NONE, null -> null
}
Text(hint ?: "Point your camera at a flat surface")
```

| Reason                     | User-facing hint                                          |
|----------------------------|-----------------------------------------------------------|
| `BAD_STATE`                | AR session error — try restarting the demo                |
| `INSUFFICIENT_LIGHT`       | Not enough light — try a brighter area                    |
| `EXCESSIVE_MOTION`         | Moving too fast — slow down                               |
| `INSUFFICIENT_FEATURES`    | Not enough detail — point at a more textured surface      |
| `CAMERA_UNAVAILABLE`       | Camera unavailable — close other camera apps              |
| `NONE` / `null`            | (helper returns `null` — caller picks the idle hint)      |

Ported from arcore-android-sdk's `common/helpers/TrackingStateHelper.java`.

### PlaneDiscoveryGuide — plane-discovery onboarding overlay (#2241, v4.19+)

The built-in, user-tested onboarding for the "move your phone until a plane is found" phase —
a port of ARCore Elements' `PlaneDiscoveryGuide` state machine. Prefer it over hand-rolling
banners from `onTrackingFailureChanged`: it layers the timed hand-hint, help affordance and
contextual failure copy for you, and auto-dismisses on the first tracked plane.

Timeline (defaults, all tunable via `PlaneDiscoveryGuideDurations`): 0–3 s silent → animated
hand hint + "Move your phone to find a surface" pill → "Need help?" button at 8 s (built-in tip
card, or your `onHelp`) → 750 ms fade-out latched on the first tracked plane (never re-onboards
within the session). While tracking is lost with an actionable reason it shows the contextual
copy from the table above instead.

`PlaneDiscoveryGuide` is a `BoxScope` composable — declare it as a SIBLING of `ARSceneView`
inside a `Box`, feeding it plain booleans (no ARCore objects → previewable without a session):

```kotlin
var cameraReady by remember { mutableStateOf(false) }
var isTracking by remember { mutableStateOf(false) }
var anyPlaneTracked by remember { mutableStateOf(false) }
var failure by remember { mutableStateOf<TrackingFailureReason?>(null) }

Box {
    ARSceneView(
        onSessionUpdated = { session, frame ->
            cameraReady = true
            isTracking = frame.camera.trackingState == TrackingState.TRACKING
            anyPlaneTracked = session.getAllTrackables(Plane::class.java)
                .any { it.trackingState == TrackingState.TRACKING }
        },
        onTrackingFailureChanged = { failure = it },
    ) { /* nodes */ }

    PlaneDiscoveryGuide(
        cameraReady = cameraReady,
        isTracking = isTracking,
        anyPlaneTracked = anyPlaneTracked,
        trackingFailureReason = failure,
        // Default 16 dp — a gutter sized for a screen whose bottom is empty. If your own
        // chrome occupies the bottom, name the band it must clear (#3735).
        bottomClearance = 96.dp + 8.dp,
    )
}
```

Hoisted-state escape hatch: drive `rememberPlaneDiscoveryGuideState()` yourself and render
`PlaneDiscoveryGuideOverlay(phase = state.phase, durations = state.durations, …)` — pass the
STATE's durations, not a fresh copy, or the visual fade desynchronizes from the state machine.

Platform matrix: **iOS** (end of life at 4.68.0) — use `ARSceneView(showCoachingOverlay: true)` (Apple's first-party
`ARCoachingOverlayView` IS the onboarding; no port needed). **Web** — not available.

With `AutoPlacementScene`, don't add `PlaneDiscoveryGuide`: its built-in `ARCoachingOverlay`
(`coaching = true`, the default) is the animated onboarding — see "Automatic placement".

### Scene Understanding — grouped AR rendering flags

`SceneUnderstanding` (`io.github.sceneview.ar.scene.SceneUnderstanding`, v4.10.0+, #1767) groups four scattered AR rendering flags into a single discoverable knob — mirrors RealityKit's `ARView.environment.sceneUnderstanding.options`. Pass it via `ARSceneView(sceneUnderstanding = ...)`; null (default) keeps every individual flag at its current default.

```kotlin
data class SceneUnderstanding(
    val occlusion: Boolean = true,        // ARCameraStream.isDepthOcclusionEnabled
    val lighting: Boolean = true,         // LightEstimator.isEnabled
    val physics: Boolean = false,         // Reserved — Scene Semantics / Mesh, #1760/#1761
    val planeVisualization: Boolean = true // ANDed with ARSceneView's planeRenderer (see rule below)
)
```

`SceneUnderstanding.Full` and `SceneUnderstanding()` enable the camera occlusion flag, lighting and plane visualization. Model occlusion also requires explicit session depth. `Minimal` enables only lighting. `None` turns all three flags off.

```kotlin
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    depthMode = Config.DepthMode.AUTOMATIC,
    sceneUnderstanding = SceneUnderstanding.Full,
) { /* ... */ }
```

Equivalent fine-grained mutation (still works — `sceneUnderstanding` is purely additive):

```kotlin
val cameraStream = rememberARCameraStream(materialLoader)
SideEffect { cameraStream.isDepthOcclusionEnabled = true }
ARSceneView(
    cameraStream = cameraStream,
    depthMode = Config.DepthMode.AUTOMATIC,
    planeRenderer = true,
) { /* ... */ }
```

When `sceneUnderstanding` is non-null, `occlusion` and `lighting` override `cameraStream.isDepthOcclusionEnabled` and `lightEstimator.isEnabled` on every recomposition. When null, the individual flags retain their pre-#1767 defaults verbatim.

**Plane visibility rule (#5134):** planes are drawn only when `planeRenderer` AND `sceneUnderstanding.planeVisualization` are both `true` (when `sceneUnderstanding` is non-null; null = `planeRenderer` decides alone). Either one set to `false` hides them; neither turns them back on over the other. Turning occlusion on never brings planes back:

```kotlin
var showPlanes by remember { mutableStateOf(false) }
ARSceneView(
    depthMode = Config.DepthMode.AUTOMATIC,
    sceneUnderstanding = SceneUnderstanding(occlusion = true), // planeVisualization stays true
    planeRenderer = showPlanes, // the runtime toggle: false keeps planes hidden
) { /* ... */ }
```

`SceneUnderstanding.Minimal` / `.None` hide planes on their own (`planeVisualization = false`). To toggle planes at runtime, drive `planeRenderer` and leave `planeVisualization` at its default.

### GroundContact — depth occlusion with custom placement (Android)

`AutoPlacementModel` registers its surface contact automatically. With custom `AutoPlacementScene`
content or your own placement, contact shadow or ring, call `ARSceneScope.GroundContact` in the
`ARSceneView` content block. It draws nothing: it registers the contact disc used by the bundled depth and
people occlusion materials to keep surface depth noise from cutting the shadow, ring and feet.

Signature: `@Composable fun ARSceneScope.GroundContact(center: () -> Position?, radius: Float, normal: Direction = Direction(y = 1f))`.
This is a scope member and needs no import. The center provider runs on the main thread each
rendered frame, after nodes move; return `null` while nothing is placed or the node is invalid.
Leaving the composition removes the contact. Recomposition updates the provider, radius and normal.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.scene.SceneUnderstanding
import io.github.sceneview.math.Position
import com.google.ar.core.Config

@Composable
fun CustomPlacementOcclusion(contactCenter: () -> Position?, ringRadius: Float) {
    ARSceneView(
        depthMode = Config.DepthMode.AUTOMATIC,
        sceneUnderstanding = SceneUnderstanding(occlusion = true),
        planeRenderer = false, // occlusion does not force planes on: this keeps them hidden (#5134)
    ) {
        // Declare your custom placement nodes here too.
        GroundContact(center = contactCenter, radius = ringRadius)
    }
}
```

Pass the **world-space supporting surface** center and normal, including for nodes parented to
an `AnchorNode`; local coordinates and the model's bounding-box center are wrong. If its origin is on the
floor, `center = { node.takeUnless { it.isDestroyed }?.worldPosition }` follows it without
recomposition. Radius is in world meters: include any scale applied by the placement hierarchy.
The normal defaults to +Y (floor); supply the world-space surface normal for a wall or slope.
Invalid values (non-finite coordinates, non-positive radius or zero normal) suspend that contact.

Only the valid contact nearest the camera is used per frame. The band tolerates up to 10 cm of
surface depth noise inside its disc and fades out to zero at 1.5 times the radius. Real geometry
sufficiently in front still occludes. This does not turn on depth capture or occlusion; use the
configuration above on a depth-capable device. Custom camera materials need `groundContact`
and `groundNormal` parameters. Other platforms use different occlusion pipelines; this API is
specific to Android's ARCore/Filament camera stream.

### Plane rendering — one renderer, one mark per surface type (#4307)

`ARSceneView(planeRenderer = true)` (the default) draws every surface ARCore tracks with a field of soft, world-anchored marks, and **the mark says what the surface is** (`Plane.type`):

| `Plane.type`                 | role             | mark                                   |
|------------------------------|------------------|----------------------------------------|
| `HORIZONTAL_UPWARD_FACING`   | floor, table     | round white dots, the strongest        |
| `VERTICAL`                   | wall             | upright blue dashes on staggered rows  |
| `HORIZONTAL_DOWNWARD_FACING` | ceiling          | hollow warm rings, the quietest        |

Shape differs as well as color, so a wall reads as a wall in a dark room, in daylight and for a color-blind user. Default plane visuals draw only light marks: `surfaceAlpha = 0`, `contrast = 0`, and `PlaneRenderer.isShadowReceiver = false`. There is no polygon fill, dark halo or automatic shadow catcher. Focus brightens the marks themselves, leaving the gaps clear. A new surface is revealed by a front sweeping out from its center; the floor under the center of the screen is highlighted by brightness only; marks fade at the surface's edges and with distance. Small slivers are not drawn until they grow (walls under 0.40 m × 0.20 m, horizontals under 0.20 m × 0.10 m), and only `TRACKING` planes with `subsumedBy == null` are drawn. Invalid planes are removed every frame, including during the visibility fade. Geometry and discovery are refreshed from all session planes at 10 Hz, so an update between polls is not lost.

Marks are spaced 0.10 m apart on orthonormal axes along each surface, including tilted planes; floor dots have a 0.009 m radius. Focus and reveal never change their dimensions. The mesh and its feather stay inside the tracked convex polygon; nearer dots naturally appear larger in perspective. No reticle ring is drawn by the plane material.

`ARSceneView` and its deprecated `ARScene` alias use available `AUTOMATIC` or `RAW_DEPTH_ONLY`
depth to hide plane marks behind nearer objects. Marks draw normally until depth is available.
When both `depthMode` and `sessionConfiguration` are omitted, supported devices request
`AUTOMATIC` once `planeRenderer`, `sceneUnderstanding.planeVisualization` (if supplied)
and `planeDepthOcclusion` allow marks, and keep it until the session closes: hiding the marks
later only stops drawing them. Depth costs compute and battery. Pass `planeDepthOcclusion = false`
from the start to keep it off.

**A depth mode that runs stays in ARCore while the camera runs.** Depth turns on at once, but changing
it or turning it off live can kill the process (a signal in `libarcore_c.so`, thread `ms_depth`). So
SceneView leaves ARCore in its mode until the session resumes from a pause of at least a second, or
closes. Meanwhile `session.config.depthMode` reads what you asked for, with `depthMode` or in
`sessionConfiguration`:
- `DISABLED`: SceneView and its nodes stop using depth at once. ARCore still computes it, and your
  own `frame.hitTest` can still return a `DepthPoint`: keep the `Plane` hits.
- `AUTOMATIC` after `RAW_DEPTH_ONLY`: SceneView uses raw depth. Your own
  `frame.acquireDepthImage16Bits()` throws `IllegalStateException`; `frame.depthImage()` returns
  `null`, and `frame.rawDepthImage()` works.

To switch for good at once, give the view a new session:
`key(depthMode) { ARSceneView(depthMode = depthMode) { … } }`. Older versions can crash on any of
these switches, and 4.81.0 and 4.82.0 made one on their own when the marks were hidden: update, or
pass `planeDepthOcclusion = false`.

A `sessionConfiguration` callback starts with the typed mode or `DISABLED` and has the final
say. If the callback only configures unrelated features, pass `depthMode = Config.DepthMode.AUTOMATIC`
to keep depth available. Hiding marks leaves explicitly configured depth alone.

**Hit tests share the ARCore session.** Even implicit depth can add `DepthPoint` results to
`frame.hitTest(x, y)`. For plane placement, use `frame.hitTest(x, y).firstOrNull { it.trackable is Plane }`
and check tracking and polygon bounds. The default drag handler skips implicit depth hits.
Pass `depthMode = Config.DepthMode.DISABLED` to avoid depth hits.

**Model occlusion requires an explicit depth mode** plus `sceneUnderstanding = SceneUnderstanding(occlusion = true)`
or `cameraStream.isDepthOcclusionEnabled = true`. Implicit depth feeds only the plane material,
even with `SceneUnderstanding.Full` or a custom camera stream whose flag is already on.

```kotlin
// Depth-occluded plane dots on supported devices; models keep their existing occlusion behavior.
ARSceneView { /* AR nodes */ }
// Opt out without starting depth when the app has not requested it.
ARSceneView(planeDepthOcclusion = false) { /* AR nodes */ }
// Keep explicitly requested depth for hit tests, but opt out of the plane material's depth test.
ARSceneView(depthMode = Config.DepthMode.AUTOMATIC, planeDepthOcclusion = false) { /* AR nodes */ }
```

The opt-out is reactive and is also exposed as `PlaneRenderer.isDepthOcclusionEnabled` for
imperative renderer owners. It does not bypass camera-stream occlusion if the app separately
enabled that for all content (`sceneUnderstanding = SceneUnderstanding(occlusion = true)` or
`cameraStream.isDepthOcclusionEnabled = true`). This API is Android-specific: other maintained
platforms do not use ARCore's plane renderer.

`PlacementScene` and surface `AutoPlacementScene` follow the same implicit rule and leave
model occlusion off. On supported devices, `PlacementScene` with `planeRenderer = true` and no
`sessionConfiguration` keeps ARCore depth active for the whole session, so even after the
marks fade, depth processing consumes battery and raw `frame.hitTest(x, y)` can return
`DepthPoint` hits. To skip this request, set `planeRenderer = false` or keep the marks and leave
`config.depthMode` disabled in `sessionConfiguration`. Wall placement explicitly requests
depth for wall hit tests even with the guide hidden.

There is no second renderer and no version switch. Since 4.57.0 `planeRendererVersion` is **deprecated and ignored** (both values draw with `PlaneRenderer`): omit it. `PlaneRendererV2` and `PlaneVisualizerV2` are deprecated aliases of `PlaneRenderer` and `PlaneVisualizer`, and `PlaneRendererBase` is deprecated: write the new names. The textured grid is gone: `PlaneRenderer.planeTexture` is a deprecated 1 × 1 placeholder that nothing samples, `MATERIAL_TEXTURE` and `MATERIAL_COLOR` are no longer material parameters (tint with `MATERIAL_GRID_TINT`), and `maxHitTestPerSecond` is now `maxUpdatesPerSecond`.

**After placement — fade the surfaces, keep the object editable.** The placement scenes fade
planes out over about 0.4 s immediately after placement and restore them while dragging.
For a custom `ARSceneView`, drive the flag as below. `planeRenderer = false` fades the surfaces out; plane *detection* keeps running, so an editable `AnchorNode` still drags, twists, pinches and re-anchors exactly as before:

```kotlin
var anchor by remember { mutableStateOf<Anchor?>(null) }
var moving by remember { mutableStateOf(false) }

ARSceneView(
    planeDepthOcclusion = false, // No depth for the marks: saves compute and battery.
    modifier = Modifier.fillMaxSize(),
    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    // Surfaces while scanning, and again for the length of a drag.
    planeRenderer = anchor == null || moving,
    onGestureListener = rememberOnGestureListener(
        onMoveBegin = { _, _, node -> if (node != null) moving = true },
        onMoveEnd = { _, _, _ -> moving = false },
    ),
) {
    anchor?.let { placed ->
        AnchorNode(anchor = placed, apply = { isEditable = true }) {
            // ModelNode(...) — drag moves it along the surfaces, twist turns it, pinch scales it.
        }
    }
}
```

Never remove the node, drop `isEditable` or tear the session down to "hide the planes": that is what freezes the placed object. Occluding virtual content behind real geometry is a separate topic (depth occlusion, `sceneUnderstanding`), not something the plane marks do.

Showcase demo: `sceneview://demo/ar-surfaces` (the retired `ar-plane-renderer-v2` id still resolves to it).

### ARFogNode — environment-aware AR fog (v4.10.0+, #1717)

`ARFogNode` (`io.github.sceneview.ar.node.ARFogNode`) blends the live camera passthrough toward a fog color using the ARCore depth image, so distant real-world geometry fades into a colored haze while near surfaces stay crisp. It applies to the **real world** — pair it with a `FogNode` to fog **virtual** geometry consistently.

Inspired by ARCore Depth Lab's *AR Fog* sample. Opt-in, off by default; collapses to a no-op when `enabled = false` (no shader cost).

```kotlin
ARSceneView(
    cameraStream = rememberARCameraStream(materialLoader, creator = {
        createARCameraStream(materialLoader).apply { isDepthOcclusionEnabled = true }
    }),
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    },
) {
    ARFogNode(
        cameraStream = cameraStream,
        density = 0.08f,          // 1/m, range [0, 1]
        start = 0.5f,             // metres — closer than this stays crisp
        end = 6.0f,               // metres — fully fogged past this distance
        color = Color(0xFFCCDDFF),
        enabled = true,
    )
    // Match the same haze on virtual geometry:
    FogNode(view = view, density = 0.08f, color = Color(0xFFCCDDFF))
}
```

**Requirements:**
- `Config.DepthMode.AUTOMATIC` (or `RAW_DEPTH_ONLY`) and `cameraStream.isDepthOcclusionEnabled = true`. Without depth pixels the per-pixel fog factor has nothing to drive it.
- Devices without Depth API support fall back to virtual-only `FogNode` cleanly — surface that to your user with `session.isDepthModeSupported(...)`.

**Parameter parity with `FogNode`:** `density`, `color`, `enabled` carry the same meaning as the virtual `FogNode` defaults so the same numbers fog both real and virtual content visually. `start`/`end` are AR-only — Filament's volumetric fog (`FogNode`) bakes them differently.

**Shader formula** (pure-Kotlin reference: `computeARFogFactor`): `factor = 1 - exp(-density * max(depth - start, 0))`, clamped to `[0, 1]`. Depth pixels with `depth_mm == 0` (ARCore "no depth available") produce `factor = 0` so the camera passthrough stays crisp on regions the depth API can't see.

---

## SceneScope — Node DSL

All content inside `SceneView { }` or `ARSceneView { }` is a `SceneScope`. Available properties:
- `engine: Engine`
- `modelLoader: ModelLoader`
- `materialLoader: MaterialLoader`
- `environmentLoader: EnvironmentLoader`

### Node — empty pivot/group
```kotlin
@Composable fun Node(
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    isEditable: Boolean = false,
    apply: Node.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Usage — group nodes:
```kotlin
SceneView(...) {
    Node(position = Position(y = 1f)) {
        ModelNode(modelInstance = instance, position = Position(x = -1f))
        CubeNode(size = Size(0.1f), position = Position(x = 1f))
    }
}
```

### ModelNode — 3D model
```kotlin
@Composable fun ModelNode(
    modelInstance: ModelInstance,
    autoAnimate: Boolean = true,
    animationName: String? = null,
    animationLoop: Boolean = true,
    animationSpeed: Float = 1f,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    isEditable: Boolean = false,
    apply: ModelNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Key behaviors:
- `scaleToUnits`: uniformly scales to fit within a cube of this size (meters). `null` = original size.
- `centerOrigin`: aligns the model's bounding box with the node origin — the AABB point selected by the normalized origin (`-1..1` per axis, `0` = AABB center) lands on the node origin, whatever the asset's authored pivot. `Position(0,0,0)` = center model. `Position(0,-1,0)` = center horizontal, bottom-aligned (model sits on the origin). `null` = keep the authored pivot. Composes **additively** with `position` — the alignment offset (`-(center + origin * halfExtent) * scale`) is added to `position`, so a non-zero `centerOrigin` takes effect even when `position` is left at its default, and the two can be combined (bottom-align *and* place at a point). Applied once on creation (not reactive, like `scaleToUnits`).
- `autoAnimate = true` + `animationName = null`: plays ALL animations.
- `animationName = "Walk"`: plays only that named animation (stops previous). Reactive to Compose state.
- **One `ModelInstance` per `ModelNode`.** Two nodes on one instance move the same entities and draw a ghost; SceneView logs a warning when it sees it. For several copies, call `rememberModelInstance` once per node, or `modelLoader.createInstancedModel(assetFileLocation, count)` and give each node its own element of the list.

Reactive animation example:
```kotlin
var isWalking by remember { mutableStateOf(false) }

SceneView(...) {
    instance?.let {
        ModelNode(
            modelInstance = it,
            autoAnimate = false,
            animationName = if (isWalking) "Walk" else "Idle",
            animationLoop = true,
            animationSpeed = 1f
        )
    }
}
// When animationName changes, the previous animation stops and the new one starts.
```

ModelNode class properties (available via `apply` block):
- `renderableNodes: List<RenderableNode>` — submesh nodes
- `lightNodes: List<LightNode>` — embedded lights
- `cameraNodes: List<CameraNode>` — embedded cameras
- `boundingBox: Box` — model AABB in its rest pose, skinning included (= `model.restPoseBoundingBox`, #4949)
- `worldSize: Size` — width, height, depth in world meters: authored bounds × `worldScale`
  (parents included, rotation ignored); a 1 m glTF loaded without `scaleToUnits` reports 1 m
- `worldBoundingBox: Box` — world-space AABB of the authored bounds after `worldTransform`;
  its lowest Y is the floor contact, its X/Z extent the footprint
- `animationCount: Int`
- `isShadowCaster: Boolean`
- `isShadowReceiver: Boolean`
- `materialVariantNames: List<String>`
- `skinCount: Int`, `skinNames: List<String>`
- `playAnimation(index: Int, speed: Float = 1f, loop: Boolean = true)`
- `playAnimation(name: String, speed: Float = 1f, loop: Boolean = true)`
- `stopAnimation(index: Int)`, `stopAnimation(name: String)`
- `setAnimationSpeed(index: Int, speed: Float)`
- `scaleToUnitCube(units: Float = 1.0f)`
- `centerOrigin(origin: Position = Position(0f, 0f, 0f))` — cross-platform parity: iOS
  `ModelNode.centerOrigin(normalized:)`, Web `NodeHandle.centerOrigin(x, y, z)` (#2763),
  identical `-(center + origin * halfExtent) * scale` formula on all three.
- `onFrameError: ((Exception) -> Unit)?` — callback for frame errors (default: logs via Log.e)
- `isModelDestroyed: Boolean` — `true` once the model was destroyed (`ModelLoader.destroyModel`,
  `clear`, or a `rememberModelInstance` that left the composition first). Also on the model and the
  instance: `Model.isDestroyed`, `ModelInstance.isDestroyed`.

**After the model is destroyed:** gltfio frees the asset, its instance and its animator without
clearing their handles, so the node guards each of its members that reaches them.
- Do nothing: the node's frame, `stopAnimation`, the `ModelNode` composable (the node leaves the
  scene), `rememberModelAnimationState` (reads idle), the scene inspector and the editing overlay.
- Throw `IllegalStateException` instead of a native crash: `boundingBox`, `halfExtent`, `extents`,
  `center`, `size`, `worldSize`, `worldBoundingBox`, `scaleToUnitCube`, `centerOrigin`,
  `animationCount`, `playAnimation`, `setAnimationSpeed`, `skinCount`, `skinNames`,
  `materialVariantNames`, `attachSkin`, `detachSkin`, `getJointCount`; on the sub-nodes, `ChildNode.name` (read once, when the sub-node is built),
  `ChildNode.extras`, `ChildNode.morphTargetNames` and `RenderableNode.getMaterialInstanceAt`; the
  `ModelNode` constructor and the `ModelInstance.materialInstances` extension.
- Not guarded: `node.model`, `node.animator` and gltfio's own members
  (`FilamentInstance.getMaterialInstances()`) — never call them after the destroy. The renderable
  state (`materialInstances`, `setMaterialInstance`, `isShadowCaster`, `isShadowReceiver`,
  `setMorphWeights`, `setLayerVisible`, `setLayerMask`, `setPriority`, `setCulling`,
  `setScreenSpaceContactShadows`, `setBlendOrder`, `setGlobalBlendOrderEnabled`, and the same on the
  sub-nodes) goes through the engine's managers by entity: Filament ignores a write to a destroyed
  entity and answers a read with its default, but an entity id the engine has since reused is not
  detected — except by the reads that go through `RenderableNode.getMaterialInstanceAt` (the
  `materialInstances` getter), which throw.

Check `isModelDestroyed` first when the model's lifetime is not yours.

### LightNode — light source
**CRITICAL: `apply` is a named parameter (`apply = { ... }`), NOT a trailing lambda.**

```kotlin
@Composable fun LightNode(
    type: LightManager.Type,
    intensity: Float? = null,              // lux (directional/sun) or candela (point/spot)
    direction: Direction? = null,          // for directional/spot/sun
    position: Position = Position(x = 0f),
    color: Color? = null,                  // linear RGB light colour (null = white)
    apply: LightManager.Builder.() -> Unit = {},   // advanced: falloff, spotLightCone, sunAngularRadius, etc.
    nodeApply: LightNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

`LightManager.Type` values: `DIRECTIONAL`, `POINT`, `SPOT`, `FOCUSED_SPOT`, `SUN`.

```kotlin
SceneView(...) {
    // Simple — use explicit params (recommended):
    LightNode(
        type = LightManager.Type.SUN,
        intensity = 100_000f,
        direction = Direction(0f, -1f, 0f),
        apply = { castShadows(true) }
    )
    // Advanced — use apply for full Builder access:
    LightNode(
        type = LightManager.Type.SPOT,
        intensity = 50_000f,
        position = Position(2f, 3f, 0f),
        apply = { falloff(5.0f); spotLightCone(0.1f, 0.5f) }
    )
}
```

**Shadow options on Filament 1.77.x (Android):** do not pass `shadowOptions(LightManager.ShadowOptions().apply { … })` to the builder. In the Java bindings of Filament 1.77, `ShadowOptions()` starts with every field at 0 (`mapSize` and the `transform` quaternion included) and the setter reorders the quaternion (google/filament#10565, fixed in 1.79), so the directional shadow disappears. Build the light with `castShadows(true)` only, then read the native options back, change the fields you need and write them: `lightManager.setShadowOptions(i, lightManager.getShadowOptions(i).apply { mapSize = 2048 })`. `Renderer.FrameRateOptions()` and `Renderer.DisplayInfo()` also start at 0 in 1.77: read the current value from the renderer before changing it. `Engine.isValid` is a SceneView extension that replaces the `Engine.isValid()` method removed in 1.77.

### CubeNode — box geometry
```kotlin
@Composable fun CubeNode(
    size: Size = Cube.DEFAULT_SIZE,        // Size(1f, 1f, 1f)
    center: Position = Cube.DEFAULT_CENTER, // Position(0f, 0f, 0f)
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: CubeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### SphereNode — sphere geometry
```kotlin
@Composable fun SphereNode(
    radius: Float = Sphere.DEFAULT_RADIUS,  // 1.0f
    center: Position = Sphere.DEFAULT_CENTER,
    stacks: Int = Sphere.DEFAULT_STACKS,    // 24
    slices: Int = Sphere.DEFAULT_SLICES,    // 24
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: SphereNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### CylinderNode — cylinder geometry
```kotlin
@Composable fun CylinderNode(
    radius: Float = Cylinder.DEFAULT_RADIUS, // 1.0f
    height: Float = Cylinder.DEFAULT_HEIGHT, // 2.0f
    center: Position = Cylinder.DEFAULT_CENTER,
    sideCount: Int = Cylinder.DEFAULT_SIDE_COUNT, // 24
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: CylinderNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### ConeNode — cone geometry
```kotlin
@Composable fun ConeNode(
    radius: Float = Cone.DEFAULT_RADIUS,           // 1.0f
    height: Float = Cone.DEFAULT_HEIGHT,           // 2.0f
    center: Position = Cone.DEFAULT_CENTER,
    sideCount: Int = Cone.DEFAULT_SIDE_COUNT,      // 24
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: ConeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### TorusNode — torus (donut) geometry
```kotlin
@Composable fun TorusNode(
    majorRadius: Float = Torus.DEFAULT_MAJOR_RADIUS,   // 1.0f (ring centre)
    minorRadius: Float = Torus.DEFAULT_MINOR_RADIUS,   // 0.3f (tube thickness)
    center: Position = Torus.DEFAULT_CENTER,
    majorSegments: Int = Torus.DEFAULT_MAJOR_SEGMENTS,  // 32
    minorSegments: Int = Torus.DEFAULT_MINOR_SEGMENTS,  // 16
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: TorusNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### CapsuleNode — capsule (cylinder + hemisphere caps)
```kotlin
@Composable fun CapsuleNode(
    radius: Float = Capsule.DEFAULT_RADIUS,         // 0.5f
    height: Float = Capsule.DEFAULT_HEIGHT,         // 2.0f (cylinder section; total = h + 2r)
    center: Position = Capsule.DEFAULT_CENTER,
    capStacks: Int = Capsule.DEFAULT_CAP_STACKS,    // 8
    sideSlices: Int = Capsule.DEFAULT_SIDE_SLICES,  // 24
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: CapsuleNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### PlaneNode — flat quad
```kotlin
import io.github.sceneview.geometries.Plane // the geometry, not com.google.ar.core.Plane
import io.github.sceneview.node.PlaneNode   // the 3D quad node, not io.github.sceneview.ar.node.PlaneNode

@Composable fun PlaneNode(
    size: Size = Plane.DEFAULT_SIZE,
    center: Position = Plane.DEFAULT_CENTER,
    normal: Direction = Plane.DEFAULT_NORMAL,
    uvScale: UvScale = UvScale(1.0f),
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: PlaneNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Geometry nodes — material creation
Geometry nodes accept `materialInstance: MaterialInstance?`. Create materials via `materialLoader`:
```kotlin
SceneView(...) {
    val redMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Red, metallic = 0f, roughness = 0.6f)
    }
    // Unlit (flat colour, ignores scene lighting) — for HUD overlays, debug
    // gizmos, billboards, stylized rendering. No metallic/roughness/reflectance.
    val unlitGreen = remember(materialLoader) {
        materialLoader.createUnlitColorInstance(Color.Green)
    }
    CubeNode(size = Size(0.5f), center = Position(0f, 0.25f, 0f), materialInstance = redMaterial)
    SphereNode(radius = 0.3f, materialInstance = blueMaterial)
    CylinderNode(radius = 0.2f, height = 1.0f, materialInstance = greenMaterial)
    ConeNode(radius = 0.3f, height = 0.8f, materialInstance = yellowMaterial)
    TorusNode(majorRadius = 0.5f, minorRadius = 0.15f, materialInstance = purpleMaterial)
    CapsuleNode(radius = 0.2f, height = 0.6f, materialInstance = orangeMaterial)
    PlaneNode(size = Size(5f, 5f), materialInstance = greyMaterial)
}
```

### ImageNode — image on plane (3 overloads)
```kotlin
import io.github.sceneview.geometries.Plane // the geometry defaults, not com.google.ar.core.Plane

// From Bitmap
@Composable fun ImageNode(
    bitmap: Bitmap,
    size: Size? = null,      // null = auto from aspect ratio
    center: Position = Plane.DEFAULT_CENTER,
    normal: Direction = Plane.DEFAULT_NORMAL,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: ImageNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// From asset file path
@Composable fun ImageNode(
    imageFileLocation: String,
    size: Size? = null,
    center: Position = Plane.DEFAULT_CENTER,
    normal: Direction = Plane.DEFAULT_NORMAL,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: ImageNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// From drawable resource
@Composable fun ImageNode(
    @DrawableRes imageResId: Int,
    size: Size? = null,
    center: Position = Plane.DEFAULT_CENTER,
    normal: Direction = Plane.DEFAULT_NORMAL,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: ImageNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### TextNode — 3D text label (faces camera)
```kotlin
@Composable fun TextNode(
    text: String,
    fontSize: Float = 48f,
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
Reactive: `text`, `fontSize`, `textColor`, `backgroundColor`, `typeface`, `position`, `scale` and
`cameraPositionProvider` update on recomposition. `widthMeters` and `heightMeters` are read
**once**, when the node is created — a later value is ignored. The label is drawn into a
512 × 128 px bitmap; for another resolution build the node class yourself
(`io.github.sceneview.node.TextNode(…, bitmapWidth, bitmapHeight)`).
`typeface` takes any `android.graphics.Typeface`, e.g. `Typeface.create("serif", Typeface.ITALIC)`.
The label turns toward the camera **only** when `cameraPositionProvider` is given
(`cameraPositionProvider = { cameraNode.worldPosition }`); without one it keeps the orientation
of its parent. There is no `rotation` parameter. See "Facing the camera" below.

### BillboardNode — always-facing-camera sprite
```kotlin
@Composable fun BillboardNode(
    bitmap: Bitmap,
    widthMeters: Float? = null,
    heightMeters: Float? = null,
    position: Position = Position(x = 0f),
    scale: Scale = Scale(1f),
    cameraPositionProvider: (() -> Position)? = null,
    apply: BillboardNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Reactive: `position`, `scale` and `cameraPositionProvider` update on recomposition; a new `bitmap`
rebuilds the node. Without a `cameraPositionProvider` it is a plain image quad that keeps its parent's orientation.
Sizing preserves the bitmap aspect ratio when only one dimension is supplied: `widthMeters` alone
derives the height, and `heightMeters` alone derives the width. Supplying both uses both exact
dimensions; supplying neither keeps the `ImageNode` default (the width/height vector normalized to unit length).

#### Facing the camera — `cameraPositionProvider` on `BillboardNode`, `TextNode` and `ViewNode`
One parameter, one meaning on the three: `cameraPositionProvider: (() -> Position)? = null`.
- `null` (default): the node does not turn. Nothing faces the camera unless you ask.
- Set: a **full look-at**. The front of the quad points at the position you return and its top
  edge stays toward world `+Y` — yaw and pitch, never roll. Pass
  `{ cameraNode.worldPosition }` with the `cameraNode` you gave `SceneView`.
- Yaw only (an upright sign): level the reported position with the node,
  `{ cameraNode.worldPosition.copy(y = signHeight) }`.
- Parallel to the screen (a card off the view axis that must stay a rectangle, where facing the
  eye shows a parallelogram): report a point offset from the node the way the camera is offset
  from what it looks at, `{ node.worldPosition + (cameraNode.worldPosition - target) }`.
- It follows the camera, the node **and its parent**: a label on a turntable keeps facing you.
- Reactive: swap it or set it to `null` on recomposition, or through the node's
  `cameraPositionProvider` property. `null` stops the turning and leaves the node as last turned.
- While it is set the node owns its orientation: a `rotation` or `quaternion` written by hand is
  overwritten. Set the provider through the parameter, not inside `apply`.
- Free while nothing moves: it does not keep a `FrameRatePolicy.OnDemand` scene awake.

### SplatNode — 3D Gaussian Splatting (radiance-field captures) (#2646)
Renders a `SplatCloud` (the KMP data model: flat `positions`/`scales`/`rotations`/`colors`/`opacities`
arrays) as camera-facing gaussian discs — instanced quads, per-splat data in RGBA16F textures,
premultiplied-alpha blending. Clouds above 32767 splats (Filament's instance cap) are split into multiple draws internally.
```kotlin
@Composable fun SplatNode(
    splatCloud: SplatCloud,          // io.github.sceneview.core.splat.SplatCloud (must be non-empty)
    cameraPositionProvider: (() -> Position)? = null,  // null = sort for the scene camera (default)
    splatCount: Int = splatCloud.count,  // render only the first N texels — LOD / reveal hook
    shownSplats: BooleanArray? = null,   // false = splat hidden, without rebuilding the node; pass a new array, applied at the next sort
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: SplatNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// Loads a .spz (v2–v4) or .ply off the main thread. null while loading or if it can't be read.
// fileLocation: asset path ("splats/scan.spz"), absolute path, or file:// content:// http(s):// URI
@Composable fun rememberSplatCloud(fileLocation: String): SplatCloud?
// Builds a cloud from your own arrays; creator runs again when a key changes.
@Composable fun rememberSplatCloud(vararg keys: Any?, creator: () -> SplatCloud): SplatCloud
```

Usage:
```kotlin
val cloud = rememberSplatCloud("splats/scan.spz")   // SplatCloud? — null while loading
SceneView {
    cloud?.let { SplatNode(splatCloud = it) }        // re-sorts off the main thread as the camera moves
}
```

Each splat renders as an oriented ellipse: its rotation and 3-axis scale are projected to a
screen-space 2D covariance, as in the reference 3DGS renderer. Color is SH degree 0 only, and it
displays as stored (the material cancels the View's tone mapping). The back-to-front sort follows
the scene camera by itself, in `SceneView` and `ARSceneView` alike; pass `cameraPositionProvider`
only to sort for another viewpoint. Build a `SplatCloud` from arrays, or parse a file with
the KMP `SplatParser.fromPly(bytes)` / `.fromSpz(bytes)` / `.parse(bytes)` (auto-detect) in
`io.github.sceneview.core.splat`. `.spz` versions 2 and 3 (gzip) and 4 (ZSTD streams, the
current Niantic format) are all read, in pure Kotlin on every target.

**Web (#2646 P2):** the same rendering ships in `sceneview-web` (Kotlin/JS + Filament.js, WebGL2).
Plain JS: `viewer.addSplatNode(url)` (`.ply` / `.spz`) → `Promise<NodeHandle>`. Kotlin/JS:
`SceneView.addSplatNode(url, onLoaded = …)` or `addSplatNode(splatCloud)` for an already-parsed
cloud. Splats are oriented ellipses with the Android projection (#4046) and display the stored
color on the bundle's Filmic view; a cloud holds at most 2^24 splats (above that the promise
rejects / `onError` fires with the limit in the message). The painter's sort re-runs on camera
motion automatically (the web node feeds it the live camera position). iOS is tracked
separately under #2646.

### VideoNode — video on 3D plane
```kotlin
// Simple — a path or a URL (recommended):
@ExperimentalSceneViewApi
@Composable fun VideoNode(
    videoPath: String,              // "videos/promo.mp4" (assets), or https:// file:// content://
    autoPlay: Boolean = true,       // reactive: true plays, false pauses
    isLooping: Boolean = true,      // reactive
    chromaKeyColor: Int? = null,
    size: Size? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    onError: ((Exception) -> Unit)? = null,   // missing file, unsupported codec, broken stream
    apply: VideoNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// Advanced — bring your own MediaPlayer:
@Composable fun VideoNode(
    player: MediaPlayer,   // already prepared
    chromaKeyColor: Int? = null,
    size: Size? = null,    // null = auto-sized from video aspect ratio
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: VideoNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// The player both overloads are built on:
@ExperimentalSceneViewApi
@Composable fun rememberMediaPlayer(
    fileLocation: String,           // assets path, or a location with a scheme
    isLooping: Boolean = true,
    autoPlay: Boolean = true
): MediaPlayerState

sealed interface MediaPlayerState {
    data object Preparing : MediaPlayerState
    class Ready(val player: MediaPlayer) : MediaPlayerState
    class Failed(val cause: Exception) : MediaPlayerState   // FileNotFoundException, MediaPlayerException(what, extra), …
}
```

The video is prepared off the main thread (`prepareAsync`), never during composition. The node
appears once the video is prepared; until then, and if it fails, `VideoNode(videoPath)` emits
nothing — pass `onError` to hear about a failure (called once, on the main thread; also logged
once under the `MediaPlayerState` tag). The player is released when the location changes and when
the call leaves the composition: never release it yourself, never keep it past that point.

Usage (simple):
```kotlin
var videoError by remember { mutableStateOf<Exception?>(null) }

SceneView {
    VideoNode(
        videoPath = "videos/promo.mp4",
        position = Position(z = -2f),
        onError = { cause -> videoError = cause }   // render your own message from this state
    )
}
```

Usage (a placeholder while it prepares, a fallback when it fails):
```kotlin
@Composable
fun PromoVideo(loadingStill: Bitmap, unavailableStill: Bitmap) {
    SceneView {
        when (val video = rememberMediaPlayer("https://example.com/promo.mp4")) {
            is MediaPlayerState.Ready -> VideoNode(player = video.player, position = Position(z = -2f))
            is MediaPlayerState.Failed -> ImageNode(bitmap = unavailableStill, position = Position(z = -2f))
            MediaPlayerState.Preparing -> ImageNode(bitmap = loadingStill, position = Position(z = -2f))
        }
    }
}
```

Never call the blocking `MediaPlayer.prepare()` or `MediaPlayer.create(…)` inside `remember { }`:
both parse the file on the main thread, during composition. A streamed URL needs the
`android.permission.INTERNET` permission.

### ViewNode — Compose UI in 3D
**Requires `viewNodeWindowManager` on the parent `SceneView`.**
```kotlin
@Composable fun ViewNode(
    windowManager: ViewNode.WindowManager,
    unlit: Boolean = false,
    invertFrontFaceWinding: Boolean = false,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),              // the quad is 1 m per 250 px of content at scale 1
    isVisible: Boolean = true,
    cameraPositionProvider: (() -> Position)? = null,  // set = the quad faces this position
    apply: ViewNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
    viewContent: @Composable () -> Unit    // the Compose UI to render
)
```
Reactive: `position`, `rotation`, `scale`, `isVisible`, `cameraPositionProvider` and `viewContent`
update on recomposition. `unlit` and `invertFrontFaceWinding` are read **once**, when the node is
created, and `apply` runs once at the same moment. `rotation` is ignored while
`cameraPositionProvider` is set and applies again when it goes back to `null` — same semantics as
`BillboardNode` and `TextNode`, see "Facing the camera" above.

Usage:
```kotlin
val windowManager = rememberViewNodeManager()
SceneView(viewNodeWindowManager = windowManager) {
    ViewNode(windowManager = windowManager) {
        Card { Text("Hello 3D World!") }
    }
}
```

Three gotchas that bite every `ViewNode`:

- **`viewContent` composes in its own off-screen window, so it inherits NONE of
  your `CompositionLocal`s** — `MaterialTheme`, `LocalContentColor`, your own
  locals. Without re-applying them inside, a themed card silently falls back to
  Material 3 defaults and stops matching the rest of your UI. Wrap the content:
  `ViewNode(windowManager) { MyAppTheme { Card { … } } }`.
- **The window is `WRAP_CONTENT`**, so the content is measured `AT_MOST(display)`:
  `fillMaxWidth()` resolves to the whole display width and puts a meters-wide quad
  in the scene — it does not collapse to zero. Give the content an explicit size
  (`Modifier.width(320.dp)`).
- **One `WindowManager` sizes itself to its LARGEST child.** When several
  `ViewNode`s share one manager, every quad is re-measured to the biggest content,
  so a node whose content grows silently resizes and shifts all the others (a
  streaming text panel drags its neighbors around while it types). Give every node
  sharing a manager the same explicit size — width *and* height — or give each node
  its own manager, at the cost of one system window per node.
- **The rendered UI IS interactive**: a tap the content consumes never reaches the scene, a
  drag started on the card still orbits the camera — see immediately below.

**The rendered UI IS interactive** (since #2845). A `ViewNode` draws its Compose content into a
texture, so Android never dispatches touches to it; instead the node converts the scene's picking
hit into a view pixel and forwards the whole `DOWN → MOVE → UP` stream into the embedded
hierarchy. `Button.onClick`, press states, ripples and inner scrolling all work:
```kotlin
val windowManager = rememberViewNodeManager()
var tapCount by remember { mutableStateOf(0) }
SceneView(viewNodeWindowManager = windowManager) {
    ViewNode(windowManager = windowManager) {
        Button(onClick = { tapCount++ }) { Text("Tapped $tapCount times") }
    }
}
```

Two consequences to keep in mind:

- **A consumed tap never reaches the scene; a drag does.** Like a view on screen, a tap the
  embedded hierarchy consumes is invisible to `onGestureListener` and to the camera manipulator —
  and a Material `Surface`/`Card` consumes touches even when nothing inside is clickable. Once the
  pointer passes the touch slop (or a second finger lands) the card gets `ACTION_CANCEL` and the
  scene takes the gesture, so a drag that starts on a card orbits the camera (#4033). Content
  that wants the drag — a scrolling list, a slider — keeps it: Compose claims it through
  `requestDisallowInterceptTouchEvent`. An event the content does **not** consume falls through
  untouched, so picking still works: `onSingleTapUp = { _, node -> if (node is ViewNode) … }`.
- **Opt out with `apply = { isTouchForwardingEnabled = false }`** for a purely decorative overlay
  whose quad must never steal a gesture.
- **The quad is double-sided, the touch mapping is not.** The material un-mirrors its UVs on the
  back face, so a `ViewNode` orbited from behind still reads correctly on screen while a touch
  picked there lands on the horizontally mirrored pixel. Detecting the facing needs the camera,
  which the touch callback does not receive. Do not rely on back-face interaction.

### LineNode — single line segment

> **Draws a 1-device-pixel hairline.** Mobile GL/Vulkan backends expose no line width, so at
> phone density this is effectively invisible. Use it for debug gizmos; for a stroke a user has
> to see, use `TubeNode` below.

```kotlin
@Composable fun LineNode(
    start: Position = Line.DEFAULT_START,
    end: Position = Line.DEFAULT_END,
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: LineNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### PathNode — polyline through points

> Same 1-pixel caveat as `LineNode`. Use `TubeNode` for a visible polyline.

```kotlin
@Composable fun PathNode(
    points: List<Position> = Path.DEFAULT_POINTS,
    closed: Boolean = false,
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: PathNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### TubeNode — polyline with a real width

The visible alternative to `LineNode` / `PathNode`: sweeps a circular cross-section of `radius`
meters along `points`, so a line is ordinary lit geometry — it has a width, catches light,
occludes correctly and anti-aliases. Frames are rotation-minimizing (parallel transport), so the
tube does not spin at inflection points, and a `closed` loop's residual twist is spread over the
rings so the seam has no crease.

```kotlin
@Composable fun TubeNode(
    points: List<Position> = Tube.DEFAULT_POINTS,
    radius: Float = Tube.DEFAULT_RADIUS,          // metres — 0.02 default
    radialSegments: Int = Tube.DEFAULT_RADIAL_SEGMENTS,  // 8
    closed: Boolean = false,                      // join the last point back to the first
    capStyle: Tube.CapStyle = Tube.CapStyle.Flat, // None | Flat (disc) | Round (hemisphere); ignored when closed
    radii: List<Float>? = null,                   // one radius per point, metres; null = `radius` everywhere
    capacity: Int = 0,                            // 0 = exactly points.size; > 0 = reserve max(capacity, points.size)
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: TubeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Changing `points` or `radius` **without changing the point count** re-uploads into the buffers the
tube already owns, so animating a path frame by frame is affordable. Changing the count rebuilds
them — keep sample counts constant across curve types if you switch shapes at runtime.

`caps: Boolean` still compiles as a deprecated alias (`true` = `Flat`, `false` = `None`).

**A stroke that grows** (finger drawing, a trail, a route being recorded) passes a `capacity`.
One rule: `capacity = 0` (the default) is the old exact-size behavior, buffers sized to
`points.size`; any positive value reserves `max(capacity, points.size)` points. While
`points.size <= capacity` an update rewrites the same vertex buffer, never touches the index
buffer, and only the live part is drawn (the renderable's index range and bounding box follow
every update). Past the capacity the tube reallocates once, to `max(points.size, 2 × capacity)`;
reserved buffers never shrink.

```kotlin
import kotlin.math.PI
import kotlin.math.sin

// A brush stroke: thick in the middle, tapering to round ends, growing without reallocating.
val paint = remember(materialLoader) { materialLoader.createColorInstance(colorOf(r = 0.96f, g = 0.36f, b = 0.16f)) }
val stroke = List(40) { i -> Position(x = i * 0.01f, y = 0.05f * sin(i * 0.2f)) }
val widths = List(stroke.size) { i -> 0.004f + 0.006f * sin(PI.toFloat() * i / (stroke.size - 1)) }
TubeNode(
    points = stroke,
    radii = widths,                               // one per point, metres
    radialSegments = 12,
    capStyle = Tube.CapStyle.Round,
    capacity = 256,                               // room to grow before any reallocation
    materialInstance = paint
)
```

The exact-size rule above holds for every geometry node (`SphereNode`, `PathNode`, `ShapeNode`, `GeometryNode`, …):
an update that keeps the vertex count, the per-submesh index counts and the attribute layout
(normals / UVs / colors present or not) rewrites the existing buffers; anything else — more
`slices`, one more path point, a shape gaining a `color` — allocates new buffers, re-points every
node bound to that `Geometry` and destroys the old ones right after. Both are safe; only the second
allocates. Both go through the same one-upload-in-flight rule (see "Custom geometry" threading
below): a rebuild asked for while the previous upload is still with Filament waits for it, and
until it goes out `vertexBuffer`, `indexBuffer`, `primitivesOffsets` and `boundingBox` keep
describing the buffers still on screen — `vertices` and `primitivesIndices` are already the new
ones. A `Geometry` passed to several `GeometryNode`s is shared: one `geometry.update(...)`
updates them all, and it is destroyed with the last node bound to it. An update with no vertex, or
a path with fewer than 2 points, throws `IllegalArgumentException`.

### MeshNode — custom geometry
```kotlin
@Composable fun MeshNode(
    primitiveType: RenderableManager.PrimitiveType,
    vertexBuffer: VertexBuffer,
    indexBuffer: IndexBuffer,
    boundingBox: Box? = null,
    materialInstance: MaterialInstance? = null,
    apply: MeshNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Build the buffers with `Geometry.Builder`, which takes plain `Geometry.Vertex(position, normal, uvCoordinate, color)` records — generate them however you like:
```kotlin
SceneView(...) {
    val vertices = remember(resolution) { myGenerator(resolution) }   // List<Geometry.Vertex>
    // Key the Geometry on the vertex COUNT, not on the values: same count = same buffers.
    // MeshNode borrows the buffers and is NOT re-pointed if an update replaces them, so a
    // count change must build a new Geometry (as here). Prefer GeometryNode otherwise.
    val geometry = remember(engine, resolution) {
        Geometry.Builder(RenderableManager.PrimitiveType.TRIANGLES)
            .vertices(vertices)
            .indices(myIndices(resolution))          // List<Int>, 3 per triangle
            .build(engine)
    }
    // Animate by rewriting the existing buffers — no reallocation, no leak.
    SideEffect { geometry.update(engine, vertices) }
    // MeshNode does NOT own buffers it was handed: free them yourself. Destruction is
    // immediate, so declare this BEFORE the MeshNode — it is then disposed after it.
    DisposableEffect(geometry) { onDispose { engine.safeDestroyGeometry(geometry) } }

    MeshNode(
        primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
        vertexBuffer = geometry.vertexBuffer,
        indexBuffer = geometry.indexBuffer,
        boundingBox = geometry.boundingBox,
        materialInstance = material,
    )
}
```
Vertices are pure data and can be generated on any thread; `Geometry.Builder.build` / `Geometry.update` are Filament JNI calls and must run on the **main thread**. `Geometry.update` is safe to call every frame, even while no frame is being presented, whether or not the update changes the vertex or index count: a geometry keeps one upload in flight — a rewrite of its buffers or a rebuild of them — and only the latest state set while Filament has not consumed it (the raw `VertexBuffer.setVertices` / `IndexBuffer.setIndices` extensions have no such bound). The upload in flight is not recalled, so after two updates before a frame, that frame may show the first and the next one the latest. To change vertices and indices together, pass both to one `update(engine, vertices, primitivesIndices)` — they are uploaded together; `setVertices` then `setPrimitivesIndices` are two updates and can show one frame of new vertices on old indices. The lists are copied during the call, so a `MutableList` can be reused afterwards. Pass `PrimitiveType.LINES` with an edge index list to draw the same vertices as a wireframe. Full worked example: `CustomGeometryDemo.kt` (a runtime-generated torus knot with live segment / twist / ripple controls).

When the topology changes at runtime, hand the `Geometry` to a `GeometryNode` instead of lending its buffers to a `MeshNode`: the node owns it, follows every `geometry.update(...)` — buffer rebuilds included — and destroys it for you.
```kotlin
val material = materialLoader.createColorInstance(Color.Red)
val sphere = Sphere.Builder().stacks(8).slices(8).build(engine)   // one submesh per stack
val striped = GeometryNode(
    engine = engine,
    geometry = sphere,                         // owned by the nodes bound to it from here on
    materialInstances = List(sphere.primitivesOffsets.size) { material },  // one per submesh…
)
val merged = GeometryNode(engine, sphere, materialInstance = material)     // …or one for all
sphere.update(engine, stacks = 32, slices = 32)   // rebuilds the buffers, re-points both nodes
```
`GeometryNode`'s primary constructor takes `mergePrimitives: Boolean` (last parameter): `false` draws the geometry's natural submeshes with one material each, `true` draws every submesh as a single primitive with one material — the single-`materialInstance` constructor sets it for you. Those are the two supported layouts; any other `primitivesOffsets` throws `IllegalArgumentException`. Adding a submesh on a natural-layout node rebuilds its Filament renderable (new submeshes take the last material; a skinning buffer or `InstanceBuffer` set outside `builderApply` is not carried over). `RenderableNode.setGeometry(other)` destroys the geometry it replaces once no other node uses it.

### ShapeNode — 2D polygon shape
```kotlin
@Composable fun ShapeNode(
    polygonPath: List<Position2> = listOf(),
    polygonHoles: List<Int> = listOf(),
    delaunayPoints: List<Position2> = listOf(),
    normal: Direction = Shape.DEFAULT_NORMAL,
    uvScale: UvScale = UvScale(1.0f),
    color: Color? = null,
    materialInstance: MaterialInstance? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: ShapeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Renders a triangulated 2D polygon in 3D space. Supports holes, Delaunay refinement, and vertex colors.

### PhysicsNode — simple rigid-body physics
```kotlin
@Composable fun PhysicsNode(
    node: Node,
    restitution: Float = 0.6f,
    linearVelocity: Position = Position(0f, 0f, 0f),
    floorY: Float = 0f,
    radius: Float = 0f,
    floorProvider: FloorProvider? = null,  // dynamic floor source — e.g. rememberDepthCollider() (AR)
    gravity: Position = Position(0f, PhysicsBody.GRAVITY, 0f)  // acceleration vector, m/s²
)
```
Attaches gravity + floor bounce to an existing node. Does NOT add the node to the scene — the node
must already exist. Uses Euler integration at 9.8 m/s² with configurable restitution and floor.
Note: a `mass` overload exists but is `@Deprecated` — gravity is mass-independent, so `mass` is
a no-op until a force/impulse API lands.

`gravity` is a full vector in the node's parent frame, live across recompositions (`PhysicsBody.gravity`
is also settable directly). Tilt it to make bodies roll down a slope: rotate the tray's pivot node for
the visuals and give the bodies that same gravity rotated by the pivot's **inverse** rotation — the
floor stays a flat plane in the simulation, which is what this engine models. A body never falls asleep
while its gravity has a horizontal component. The pure-Kotlin core mirrors this as
`PhysicsState(gravity = ...)` in `io.github.sceneview.physics`.

```kotlin
import dev.romainguy.kotlin.math.transpose
import dev.romainguy.kotlin.math.rotation as rotationMatrix

// A tray tipped 20° towards the viewer. The pivot node rotates the visuals; gravity is rotated by
// the pivot's INVERSE (a rotation matrix is orthonormal, so transpose == inverse), which is what
// makes the ball roll downhill while the simulation still sees a flat floor plane.
SceneView {
    val tilt = Rotation(x = 20f, y = 0f, z = 0f)
    val g = transpose(rotationMatrix(tilt.toQuaternion())) * Float4(0f, PhysicsBody.GRAVITY, 0f, 0f)
    val ball = remember(engine) { SphereNode(engine, radius = 0.08f) }
    Node(rotation = tilt) {
        PhysicsNode(node = ball, radius = 0.08f, floorY = -0.5f, gravity = Position(g.x, g.y, g.z))
    }
}
```

```kotlin
SceneView {
    val sphere = remember(engine) { SphereNode(engine, radius = 0.15f) }
    PhysicsNode(node = sphere, restitution = 0.7f, linearVelocity = Position(0f, 3f, 0f), radius = 0.15f)
}
```

### DynamicSkyNode — time-of-day sun lighting

```kotlin
@Composable fun SceneScope.DynamicSkyNode(
    timeOfDay: Float = 12f,          // 0-24: 0=midnight, 6=sunrise, 12=noon, 18=sunset
    turbidity: Float = 2f,           // atmospheric haze [1.0, 10.0]
    sunIntensity: Float = 110_000f   // lux at solar noon
)
```

Creates a SUN light whose color, intensity and direction update with `timeOfDay`.
Sun rises at 6h, peaks at 12h, sets at 18h. Color: cool blue (night) → warm orange (horizon) → white-yellow (noon).

```kotlin
SceneView {
    DynamicSkyNode(timeOfDay = 14.5f)
    ModelNode(modelInstance = instance!!)
}
```

### SecondaryCamera — secondary camera (formerly CameraNode)
```kotlin
@Composable fun SecondaryCamera(
    apply: CameraNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
**Note:** Does NOT become the active rendering camera. The main camera is set via `SceneView(cameraNode = ...)`.
`CameraNode()` composable is deprecated — use `SecondaryCamera()` instead.

### ReflectionProbeNode — local IBL override
```kotlin
@Composable fun ReflectionProbeNode(
    filamentScene: FilamentScene,
    environment: Environment,
    position: Position = Position(0f, 0f, 0f),
    radius: Float = 0f,       // 0 = global (always active)
    priority: Int = 0,
    cameraPosition: Position = Position(0f, 0f, 0f)
)
```
Pass the same `scene` as `SceneView(scene = …)` and drive `cameraPosition` from `onFrame`
(`cameraNode.worldPosition`). All probes of a scene are resolved together on every change:
- among the probes whose zone holds the camera, the highest `priority` wins; on a tie, the probe
  added most recently wins (one that leaves the composition and comes back counts as new);
- with no active probe (camera outside every local zone, or the last probe removed), the scene
  shows its `SceneView(environment = …)` light again — the current one, even if it changed
  meanwhile;
- a new scene environment (dark/light toggle, `environment.copy(skybox = …)`) never
  overrides an active probe; a destroyed light is never handed back.
- in `ARSceneView`, a probe overrides the entire estimated IBL without blending. Estimates keep
  updating the fallback: leaving the zone restores the latest estimate, or the base environment
  before the first estimate (reset on environment change). Directional-light estimation continues
  independently (#4939);
- a light written directly to `scene.indirectLight` is restored after a probe cycle, until a new
  environment or AR estimate supersedes it. A released environment no longer owns the fallback.

---

## ARSceneScope — AR Node DSL

`ARSceneScope` extends `SceneScope` with AR-specific composables. All `SceneScope` nodes (ModelNode, CubeNode, etc.) are also available.

### Automatic placement (recommended)

`AutoPlacementScene` places one object per request. With camera tracking active, it checks
the center ray, then visible plane centers inside their polygons, at 0.25–3 m. The default
`SURFACE` flow looks for upward-facing horizontal planes. With instant placement enabled,
it tries an estimated floor after 600 ms of tracked search without a usable plane.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface. The `WALL`
flow waits for a wall.

A world anchor holds the estimate when you pan away. The model eases onto a detected
plane under the object or a refined world anchor. If neither is available after five
seconds of eligible tracking time, the object stays at its guessed height. Gestures, interrupted
moves, camera or anchor tracking loss, session pauses and frame gaps over 250 ms do not
count. Both a refined world anchor and a timed-out estimate have
`state.isEstimated == true` and `state.isSettled == true`.
Only `result.planeOrNull != null` confirms a measured plane. `result.plane` throws for
an estimate, even in `SURFACE`. `onPlaced` fires once. Read `result.anchor` at
the point of use because refinement, dragging and Recenter can replace it.

Call `state.recenter()` to queue a move in front of the camera on a tracked or estimated
floor. A center hit must match the tracked floor height. With instant placement disabled,
Recenter requires a floor hit. The call returns `true` when queued and `false` for walls,
without camera tracking or without a placement.
Losing camera tracking cancels a queued move. If the request expires after two seconds
or fails five attempts, the object stays put. Call `ARHapticFeedback(state)` to enable
`ARHapticEvent.InvalidMove` feedback on failure.

An estimated floor has no polygon and allows dragging up to 5 m away. On detected
horizontal planes, drags stay inside polygons and within 3 m by default. If the host
knows the object stands on the floor, it can set `state.allowsOffPolygonFloorDrag = true`.
An eligible floor drag can then slide beyond the polygon at the object's height, up to 5 m
away. The object must be on the lowest tracked upward-facing plane at least 1 m below
the camera. Lost or subsumed planes cannot validate a move. A low table can look like
the floor until ARCore tracks the actual floor. Set `state.showsContactShadow = true`
for a soft shadow beyond the polygon, where the plane cannot catch a cast shadow.

Automatic placement has no reticle. The marks appear during discovery and adjustment,
then fade over about 0.4 s from placement or release. The white footprint ring appears
only during adjustment. Use `state.guide.dimensions` to show dimension marks for 3 s after
landing and while selected or moving. Set `state.alwaysShowsDimensions = true` to keep
them visible or `state.showsPlaneGuide = false` to hide the surface marks.
By default, drag, twist and pinch can start anywhere in `AutoPlacementScene`. Double-tap anywhere to toggle between 100% and the last resized scale.

**Session hooks.** For an animated `NavHost` destination, pass
`lifecycle = rememberHostLifecycle()` to keep the camera live through the exit transition.
`onSessionUpdated` receives the frame after placement processing.

The Cloud Anchors demo disables estimated placement and instant placement. It only maps
and hosts a settled, detected surface (`state.isSettled && !state.isEstimated`). This example
disables both fallbacks and adds a resolved anchor independently in
`sceneContent`. Configure Cloud Anchor authentication before using this callback.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.AutoPlacementState
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun CloudPlacementScreen(resolvedAnchor: Anchor?, onFrame: (Frame) -> Unit) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "models/chair.glb")
    val state = remember { AutoPlacementState().apply { estimatedFallbackMillis = null } }

    AutoPlacementScene(
        assetReady = instance != null,
        state = state,
        engine = engine,
        modelLoader = modelLoader,
        lifecycle = rememberHostLifecycle(),
        sessionConfiguration = { _, config ->
            config.cloudAnchorMode = Config.CloudAnchorMode.ENABLED
            config.instantPlacementMode = Config.InstantPlacementMode.DISABLED
        },
        onSessionUpdated = { _, frame -> onFrame(frame) },
        sceneContent = {
            resolvedAnchor?.let { AnchorNode(anchor = it) }
        },
    ) { placement ->
        instance?.let { AutoPlacementModel(placement, state, it) }
    }
}
```

The main overload forwards `cameraStream`, `surfaceType`, `isOpaque`,
`sessionConfiguration`, `onSessionCreated`, `onSessionResumed`, `onSessionPaused`,
`onSessionUpdated`, `onSessionFailure`, and `lifecycle` to `ARSceneView`. Its `sceneContent`
slot is composed whether or not automatic placement succeeds; use it for independent anchors
or markers. For a Compose background behind the AR viewport, use
`surfaceType = SurfaceType.TextureSurface` with `isOpaque = false`.

Surface placement uses `Config.InstantPlacementMode.LOCAL_Y_UP`. An `InstantPlacementPoint`
can refine an estimate without requesting the Depth API. Gestures and Recenter leave both
session modes unchanged.

For surface placement, passing `sessionConfiguration` gives the callback control of depth.
Set `config.depthMode = Config.DepthMode.AUTOMATIC` there if needed. Model occlusion also
requires `cameraStream.isDepthOcclusionEnabled = true`. Without a callback, keeping
`state.showsPlaneGuide = true` requests supported depth for the marks throughout placement.
When the last marks fade, sampling stops. ARCore depth stays enabled between gestures
without occluding the model.
Set `state.showsPlaneGuide = false` from the start to skip this request: turning it off later only
hides the marks. Wall placement requests depth for wall hits by default.

**Coaching overlay (on by default).** `AutoPlacementScene(coaching = true)` draws
`ARCoachingOverlay` — the Android twin of Apple's `ARCoachingOverlayView`: a card just above
the center with a phone sweeping over a surface drawn in perspective (a wall for
`PlacementSurface.WALL`), a two-line instruction under it ("Move your phone slowly" / "Point it
at the floor or a table"), and a reason chip when ARCore says why tracking struggles ("Too
dark", "Too fast", "Low detail"). When the object is placed the card steps aside for a small
"Surface found" pill under the center, so the landing object is never hidden. Limited tracking
reads "Keep looking around"; a placed anchor that relocalizes reads "Point back at your
object". It is silent when a card of yours is due (`NO_SURFACE`, `RECOVERY_FAILED`,
`CAMERA_ERROR`). Hide your own status pills while it shows, and pass the height of your own
bottom chrome so the card and the pill stay above it. `coachingContentPadding` also applies
to the built-in camera-permission and ARCore-failure cards, even with `coaching = false`.
Direct `ARSceneView` hosts can pass `contentPadding: PaddingValues` to
`ARCameraPermissionOverlay` and `ARCoreAvailabilityOverlay` in their overlay slots. These
Android-only ARCore cards keep a preferred margin in addition to the host padding. In a short
remaining band their vertical margin and padding yield to preserve the recovery action.
`AutoPlacementScene.onCameraPermissionStateChanged` forwards the same nullable
`ARCameraPermissionState` as `ARSceneView`: non-null means the permission card is up, `null`
means camera access is granted. This observer is required by a separate overload and follows
the existing callbacks; the original overload retains every positional callback and the content argument.
Track it separately from placement phase and ARCore availability;
a refusal can precede session creation and leave both of those unchanged:

```kotlin
val placement = rememberAutoPlacementState()
val guidance = rememberArGuidanceState(placement, PlacementSurface.SURFACE, trackingFailureReason = failure)
Box(Modifier.fillMaxSize()) {
    AutoPlacementScene(
        assetReady = model != null,
        state = placement,
        coachingContentPadding = PaddingValues(bottom = dockHeight), // coaching = true by default
    ) { … }
    if (!guidance.isCoaching) MyStatusPill(placement.phase)   // one voice at a time
}
```

`guidance.cue` is an `ArGuidanceCue`: `NONE`, `INITIALIZING` (only after 500 ms),
`SCAN`, `SURFACE_FOUND` (held 1 000 ms after a new placement), `TRACKING_LIMITED`,
`RELOCALIZING`; `guidance.hint` is the `ArTrackingHint` behind the chip. Persistent
`BAD_STATE` and `CAMERA_UNAVAILABLE` reasons make `ARCoachingOverlay(guidance)` show recovery
advice (restart the AR view or close the other camera app), with the same 700 ms debounce
and 1 500 ms minimum hold as the movement hints. These are Android ARCore reasons; iOS delegates coaching to Apple's
`ARCoachingOverlayView` and reports session failures separately through `onSessionEvent`.
The public `ArTrackingHint` keeps its four movement-advice cases (`NONE`, `TOO_DARK`,
`TOO_FAST`, `LOW_DETAIL`); `guidance.hint` remains `NONE` for camera/internal errors.
Their debounced reasons travel internally to the state-based overlay, so existing exhaustive
`when` expressions keep compiling and running unchanged. Placement wrappers and the demo
pass the whole `guidance` state. To silence the overlay while another card is visible, use
`ARCoachingOverlay(guidance, cue = ArGuidanceCue.NONE)`; omitting `cue` uses `guidance.cue`.
The override preserves the exit fade and leaves the guidance state unchanged. With no movement advice,
`guidance.hint` is also `NONE`, and
`guidance.scanLingering` turns the second line into "Try a brighter spot with more texture"
after a long scan. For a custom look pass `coaching = false` and draw from `guidance.cue`, or
render `ARCoachingOverlay(guidance, contentPadding = …)` yourself in any `Box`. Next to your own
`ARSceneView`, feed it from the frame — name the arguments, three booleans in a row swap
without a compiler error:

```kotlin
var cameraReady by remember { mutableStateOf(false) }
var isTracking by remember { mutableStateOf(false) }
var planeFound by remember { mutableStateOf(false) }
var failure by remember { mutableStateOf<TrackingFailureReason?>(null) }
// Set from ARSceneView(onSessionUpdated = { _, frame -> … }, onTrackingFailureChanged = { failure = it }).
val guidance = rememberArGuidanceState(
    cameraReady = cameraReady,
    isTracking = isTracking,
    surfaceFound = planeFound,
    trackingFailureReason = failure,
)
// Then, in the Box that holds the ARSceneView: ARCoachingOverlay(guidance)
```

The `sceneview_*` strings in `arsceneview` include French translations. Host apps can exclude
French by listing only the languages they support in `localeFilters`. They can also override
these strings in their own `res/values-fr/`.

The stateless overload, for previews and screenshot tests, is
`ARCoachingOverlay(cue, surface, modifier, hint, scanLingering, contentPadding)`. The placed
model grows in from 55 % over 260 ms and shrinks away on tracking loss (opaque glTF materials
cannot fade).
`placement.hasCameraFrame` is true from the first camera frame, tracked or not — key a
"starting camera" cover on it, not on `INITIALIZING`.
`placement.floorHeight` is the lowest tracked upward plane's world Y (`null` until one is
tracked): content placed on a table that must stand on the floor drops by
`floorHeight - pose.ty()`.

`AutoPlacementModel` keeps the model in contact with the surface as it rotates and scales.
By default, `scaleToUnits` is `null` and the model keeps its authored dimensions in meters
(**Actual size**). If the longest side exceeds 10 m, as when a file uses centimeters by
mistake, the default fits it into 1 m. Pass `size = PlacementSize.RealWorld` to keep even
large models at actual size. For a 30 cm preview, pass `size = PlacementSize.FitInto(0.3f)`
or `scaleToUnits = 0.3f`. This preview size was the default through 4.72.

Scale limits are 25–400% of the base size by default.
Set `AutoPlacementState.scaleRange` (default `0.25f..4f`) to widen them, e.g. `0.25f..16f` for a
1:16 miniature that may be pinched up to real size. `AutoPlacementState.cameraHeight` is the
tracked camera's world height in meters (`null` until it tracks).

Pass either `size` or `scaleToUnits`. The fit uses the longest authored axis before
`assetRotation`. The bottom-center stays on the contact point.

- `state.baseSize` gives the width, height and depth in meters of the axis-aligned box
  after `assetRotation` at 100% scale. A 1 m cube at `FitInto(1f)` turned 45° about Y
  measures about 1.41 × 1 × 1.41 m. The value is `null` until the frame after the model
  appears and for empty assets.
- `state.placedSize` is `baseSize * scaleFactor` and follows the pinch.
- `state.isAtRealWorldSize` is true at exactly 100% of authored size, with
  `PlacementSize.RealWorld` or the default when the 10 m rule does not apply.

Let the user pick
a size with `state.baseSize?.let { state.scaleTo(2f / it.y) }` (2 m tall). `scaleTo` clamps to
`scaleRange` (25–400 % by default) without notice and does nothing while `allowsScaling` is
`false`: a 0.3 m preview asked for 2 m needs ×6.7 and stops at 1.2 m, so widen `scaleRange`
(e.g. `0.25f..16f`) first.
For content that must stay at real size (furniture, a pool, a shed), set
`placement.allowsScaling = false` — `remember { AutoPlacementState().apply { allowsScaling = false } }`:
the pinch, the double-tap and `scaleTo` stop resizing it, drag and twist still move and turn
it, and an object already resized animates back to 100 % (Quick Look's
`allowsContentScaling = false`, Scene Viewer's `resizable=false`).

For asynchronous selection, call `placement.selectModel()` before loading and attach
only while `placement.acceptsAsset(ticket)` is true. Keep the previous rendered model
until its replacement succeeds. Observe `placement.phase`; use `requestPlacement()`,
`resetPlacement(nowMillis)` and `keepScanning(nowMillis)` for explicit actions. Reset
removes the wrapper-owned anchor without restarting the camera. Interruption freezes
manipulation and recovers the existing placement; it does not arm a new request.
`onARCoreAvailability`, `onTrackingFailureChanged`, and `onSessionFailed` expose
capability, tracking, and camera failures. A refused camera is explained by
`ARSceneView`'s own card and the wrappers silence their coaching while it is up; on a
bare `ARSceneView`, `onCameraPermissionStateChanged` is the matching signal (non-null
while the session waits for the camera) — hide your own loading chrome on it. Copy,
permissions and asset selection belong
to the app. Semantic AR haptics ship in the SDK and are **opt-in**: add
`ARHapticFeedback(placement)` next to the scene (Swift: `.arHapticFeedback(controller)`)
— see *Haptic Feedback › Semantic AR events*. A pinch snaps to exactly 100 % within
±4 %, with a short elastic rebound, on both platforms.

States match Swift's `ARPlacementPhase`: `INITIALIZING`, `SCANNING`, `NO_SURFACE`,
`PLACED`, `ADJUSTING`, `TRACKING_LOST`, `RECOVERING`, `RECOVERY_FAILED`, `CAMERA_ERROR`.
The no-surface and recovery deadlines are both ten seconds. A controller manages one
object; repeated requests while placed are ignored. Multi-object hosts explicitly own
separate requests/controllers; tapping empty space never places.

**Manual placement.** `PlacementScene` and `WallPlacementScene` are deprecated with a
warning. Existing flows that need multiple objects placed by tap can keep using them.
See [From PlacementScene to AutoPlacementScene](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene).

### Direct wall placement

Pass `surface = PlacementSurface.WALL` to place on a wall without a tap. The scene uses
`HORIZONTAL_AND_VERTICAL` plane finding and requests `DepthMode.AUTOMATIC` where supported.
It accepts vertical planes (including hits up to 1 m outside the polygon), depth hits on
upright surfaces, and walls inferred from the floor–wall seam. Read `result.planeOrNull` when
you need the current plane. It returns `null` for depth hits, inferred walls and estimated floors. Reading
`result.plane` in those cases throws.

The 600 ms estimated-floor fallback and `recenter()` apply only to horizontal placement.
New plane detections leave the object in place. Drag it to another valid wall or reset
explicitly. Tracking loss retains the placement for recovery.

Author wall models with **+Y up and +Z front** (or supply `assetRotation`).
`AutoPlacementModel` puts the bounding box's back and bottom at the contact pivot and
faces its front toward the camera side of the wall, even if the detected normal points
away. Drag projects the grab offset onto the destination wall and checks the polygon
when the wall has one. Twist rotates in the wall plane. Pinch preserves contact within
`scaleRange` (25–400% of the base size by default).
The anchor frame retains the Android surface convention: +Y is the wall normal and
−Z points up. `directWallPose(point, normal, towardViewer)` is an additive pure helper
returning the authored +Y-up/+Z-front frame at the exact wall point; it requires a finite
normal with a nonzero horizontal component. Legacy `wallAnchorPose`, `wallFacingRotation`,
`floorWallSeam` and `WallPlacementPhase` keep their floor/seam semantics unchanged.

For procedural geometry, `AutoPlacementNode(result, placement) { opacity -> … }` uses
that same gesture hierarchy. Supply content already sized (demo: 0.3 m longest dimension),
with bottom at y=0 and back at z=0. Mark selectable children editable, but disable their
individual position/rotation/scale editing so gestures reach the contact pivot. Apply
`opacity` to transparent materials for the 300 ms placement/tracking fade.
Pass its box, `AutoPlacementNode(result, state, size = Size(w, h, d)) { opacity -> … }`
(meters, bottom at y=0, centered on X and Z), to get the same adjustment ring and optional
contact shadow as `AutoPlacementModel` (#5209). Enable the latter with `state.showsContactShadow = true`.

**Dimension marks.** `SceneScope.DimensionMarks(size, format = { m -> "${(m * 100).roundToInt()} cm" })`
(`io.github.sceneview`, 3D and AR) draws width (front), depth (right) and height (corner) lines,
floor lines on a dark edging, with tags on an 88 % dark background. Pass `facing = { cameraPosition }`
so tags turn to the camera, and `clearance = DimensionTagClearance(screenY, bottomLimit, topLimit)`
so a tag hides under your own chrome. In AR show them while `state.guide.dimensions`; set
`state.alwaysShowsDimensions = true` when the size is the answer (a furniture fit).

Selected-object accessibility alternatives share the gesture constraints:
`placement.moveBy(x, y)` moves in meters right/up on a wall, `rotateBy(degrees)` twists
around its normal, and `scaleTo(factor)` changes its base-size multiplier.
`scaleFactor` is observable. Keep these controls in a sheet, with **Reset placement**.
`playbackDataset` is forwarded by the Android wall demo; a floor-only replay does not
validate wall placement.

| Wall-demo rendering | Android | iOS |
|---|---|---|
| TV geometry and size | Two boxes, 0.3 m preview | Same dimensions and material parameters |
| Contact | Back/bottom pivot on the real wall | Same |
| Wall contact shading | Disabled in the demo; no procedural shadow blob | No wall shadow; RealityKit grounding shadows project downward |
| Reveal / tracking loss | 300 ms opacity fade | 300 ms opacity fade |

Native renderer lighting can differ. The demo does not claim physically identical
wall shadows, and never substitutes a synthetic pool for renderer shading.

### PlacementScene — manual placement (legacy)

Use `AutoPlacementScene`. `PlacementScene` remains available for products that need several
objects placed by tap. It creates one anchor per successful tap and provides plane rendering, an optional
coaching overlay, the center-screen reticle and ground shadows. Pass the anchor's content in the
named `onPlaced` argument. The separate `content` block receives a `PlacementController`.
See [From PlacementScene to AutoPlacementScene](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene).

This legacy example sets `instantPlacement = false` so taps only place models on detected planes.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.PlacementScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Suppress("DEPRECATION")
@Composable
fun TapToPlaceArScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    PlacementScene(
        modifier = Modifier.fillMaxSize(),
        instantPlacement = false,
        engine = engine,
        modelLoader = modelLoader,
        onPlaced = { anchor ->
            AnchorNode(anchor = anchor) {
                rememberModelInstance(modelLoader, "models/model.glb")?.let {
                    ModelNode(modelInstance = it)
                }
            }
        },
    )
}
```

Signature:
```kotlin
@Composable fun PlacementScene(
    modifier: Modifier = Modifier,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    planeRenderer: Boolean = true,
    planeFindingMode: Config.PlaneFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    instantPlacement: Boolean = true,        // place before a plane converges (ArFragment parity)
    showReticle: Boolean = true,             // hide within 15 cm of a visible AnchorNode after placement
    reticleColor: Color = RETICLE_TINT,      // achromatic on-ar-scrim white; opacity + center dot vary searching/hit/locked
    reticleStyle: PlacementReticleStyle = PlacementReticleStyle.RING,  // RING (default) or DISC
    fadePlaneOnFirstPlacement: Boolean = true,  // restore the grid during a drag, then fade it again
    coaching: Boolean = false,               // opt-in ARCoachingOverlay onboarding card
    groundShadows: Boolean = true,           // keep one catcher per plane, including during drags and with a permanent grid
    playbackDataset: File? = null,
    sessionConfiguration: ((Session, Config) -> Unit)? = null,
    surfaceMirrorer: SurfaceMirrorer? = null, // pass rememberSceneRecorder().surfaceMirrorer
                                               // to record camera + virtual content
    coachingBottomClearance: Dp = 16.dp,     // gap kept under the coaching card — raise it by the
                                             // height of your own bottom bar so the card is not
                                             // hidden behind it (#3735)
    onPlaced: @Composable ARSceneScope.(anchor: Anchor) -> Unit,   // required — what to place
    content: (@Composable ARSceneScope.(controller: PlacementController) -> Unit)? = null,
)
```

The optional `content` block receives a `PlacementController` — call `controller.clear()` to
detach every placed anchor (e.g. a "Clear All" button), or read `controller.count` /
`controller.anchors` to drive a placement counter. Both are Compose-observable.

`PlacementScene` accepts plane hits (inside the polygon) and — when `instantPlacement = true` —
instant-placement hits. Plane hits always win; the instant fallback is only consulted when no
plane answered, and it comes from `Frame.hitTestInstantPlacement` at a 1 m approximate distance
(`Frame.hitTest` never returns an `InstantPlacementPoint` — the trap #3571 fixed). A successful
placement fires a `LongPress` haptic, so a tap that lands feels different from a tap that misses.
An `AnchorNode` declared in `onPlaced` holds its physical drop location through an independent
world anchor while an instant-placement point has only approximate depth. Its numerical pose
can still change as ARCore corrects world coordinates. Once ARCore reports `FULL_TRACKING`, it
blends between the held and refined anchors' current poses over 300 ms, then follows normal
tracking corrections. The temporary world anchor is detached after refinement or when the
placement is moved, replaced, cleared, or disposed. This applies to the anchors
created by `PlacementScene`; an `Anchor` passed directly to `ARSceneView`'s `AnchorNode` does not
carry its source trackable and retains the usual anchor-following behavior.

The manual `PlacementScene` reticle requires a measured viewport and a tracking camera.
It defaults to a ring, hides within 15 cm of a visible `AnchorNode` after placement and
returns when aimed elsewhere. The distance follows the anchor through a drag. A custom
model offset can shift the visible object away from the anchor. Pass `showReticle = false`
for a custom cursor. With coaching enabled, use `coachingBottomClearance` to leave space
for a bottom bar.

### Placement bounds fit — does the object fit on the tracked surface? (#3446)

`io.github.sceneview.ar.placementBoundsFit` checks the projection of the **whole transformed
bounding box** inside a convex plane polygon, including rotation, scale, authored center offsets
and the height of a tilted model. A hit inside a plane or inside its rectangular extents does
not establish that the model fits.

```kotlin
fun placementBoundsFit(
    boundsCenter: Position,          // model-local authored box centre
    boundsHalfExtent: Size,          // HALF-side lengths, in the same coordinates
    modelToPlane: Transform,        // complete model-local → plane-local affine transform
    planePolygon: FloatArray,       // plane-local [x0, z0, x1, z1, …], metres, either winding
): PlacementBoundsFit?

fun Plane.placementBoundsFit(
    bounds: com.google.android.filament.Box,
    modelTransform: Transform,      // complete model-local → WORLD transform
): PlacementBoundsFit?
```

`PlacementBoundsFit.fits` includes boundary contact with a 0.00001 m (10 micrometer) numerical
tolerance for pose/transform roundoff. `marginMeters` stays unrounded, so a tiny negative margin
within that tolerance still fits. It is the smallest inward
distance from the projected box to any polygon edge's supporting line: positive clearance,
zero contact, negative greatest perpendicular overhang. It is not the translation needed to
make the object fit or a Euclidean distance to a corner. `null` means no verdict (untracked
plane, missing/invalid/degenerate/nonconvex polygon or bounds, non-affine transform). Flat
models and duplicate/collinear polygon vertices are supported, with the same 10 micrometer
tolerance for polygon convexity roundoff. The plane adapter follows `subsumedBy` to the
current top plane before reading its tracking state, pose and polygon.

For a plane hit, import `io.github.sceneview.ar.placementBoundsFit` and
`io.github.sceneview.ar.arcore.transform`, plus `io.github.sceneview.model.restPoseBoundingBox`, then call
`(hit.trackable as? Plane)?.placementBoundsFit(modelInstance.model.restPoseBoundingBox, hit.hitPose.transform)`
for an unscaled model. For a rendered model, pass that model node's `worldTransform` to account
for its final scale, asset rotation and pivot corrections. Re-evaluate when the model or plane
changes; instant/depth hits have no plane polygon and cannot confirm a fit. This checks the
**tracked surface coverage**, not room height, support or collisions, and leaves the app's
placement gate and copy to the app.

This ARCore-specific addition provides geometry helpers toward the bounds-check portion of
#3446, alongside the public `AutoPlacementState`, scale detent, `UsableSurfacePolicy` and
plane-first `placementHitSource`. It adds no bounds-check composable; no production code in
this repository calls the new API yet, and ARMV integration remains to be implemented.
Scope is Android/ARCore for this `arsceneview` follow-up; other platforms need their native
plane-polygon adapters. All existing placement signatures remain available.

### WallPlacementScene — manual wall placement (legacy)

For automatic wall placement, pass `surface = PlacementSurface.WALL` to `AutoPlacementScene`.
`WallPlacementScene` remains available for apps that place several objects by tap with
an explicit floor-relative mount height. Orientation follows the wall, height follows
`floorY + mountHeight` once the floor is known (the hit height until then), and
`onSeamChanged` exposes the tracked floor–wall edge.
See [From PlacementScene to AutoPlacementScene](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene).

Signature:
```kotlin
@Composable fun WallPlacementScene(
    modifier: Modifier = Modifier,
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    mountHeight: Float = 1.2f,                   // anchor height above the floor (base-on-floor:
                                                 // pass the object half-height; hung: center height)
    planeRenderer: Boolean = true,
    onSeamChanged: ((FloorWallSeam?) -> Unit)? = null,   // live floor↔wall edge — draw the guide
    onPhaseChanged: ((WallPlacementPhase) -> Unit)? = null, // FINDING_FLOOR→FINDING_WALL→ALIGNING_EDGE→PLACED
    playbackDataset: File? = null,
    sessionConfiguration: ((Session, Config) -> Unit)? = null,
    onPlaced: @Composable ARSceneScope.(anchor: Anchor) -> Unit,
    content: (@Composable ARSceneScope.(controller: PlacementController) -> Unit)? = null,
)
```

It enables `HORIZONTAL_AND_VERTICAL` plane finding and accepts vertical-plane hits up to
1 m beyond the polygon and depth hits on upright surfaces where supported. It shares
`PlacementController` with `PlacementScene` (`controller.clear()` /
`controller.count`). The placement math is exposed as pure functions for custom flows:
`wallFacingRotation(wallNormal)`, `roomFacingNormal(wallNormal, towardViewer)` (flips an ARCore
plane normal toward the camera — its sign is not guaranteed), `floorWallSeam(wallNormal, wallPoint,
floorY)`, `wallAnchorPose(wallHit, wallNormal, floorY, mountHeight)`. This first increment surfaces the seam +
phase via callbacks so an app draws its own guide; an in-scene 3D seam line and a gizmo/D-pad
fine-adjust UI are tracked follow-ups on #2740.

**⚠️ Important nesting rule:** AR composables (`AnchorNode`, `CloudAnchorNode`, `AugmentedImageNode`, etc.) can only be declared at the `ARSceneView { }` root level — they are NOT available inside `Node { content }` or other node's `content` blocks. To nest models under an anchor, use `AnchorNode(anchor) { ModelNode(...) }` — the `content` block of `AnchorNode` provides a regular `NodeScope`.

**⚠️ ARCore Cloud API key — required for `CloudAnchorNode`, `StreetscapeGeometryNode`, and any `Config.GeospatialMode.ENABLED` session.** When generating code that uses these features, you MUST include both:

1. The manifest meta-data:
```xml
<meta-data
    android:name="com.google.android.ar.API_KEY"
    android:value="${arcoreApiKey}" />
```
2. The `manifestPlaceholders["arcoreApiKey"] = ...` injection in `app/build.gradle` (read from env var `ARCORE_API_KEY` or `local.properties` — never hardcoded).
3. `<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />` and a runtime `RequestMultiplePermissions` flow asking for `CAMERA + ACCESS_FINE_LOCATION` BEFORE mounting `ARSceneView`. Geospatial throws `FineLocationPermissionNotGrantedException` otherwise.

Plain plane-finding / hit-testing / face mesh / image detection does NOT require the API key — only Cloud Anchors / Geospatial / Streetscape do. Setup guide with Cloud Console steps: `samples/android-demo/ARCORE_CLOUD_SETUP.md`.

### AnchorNode — pin to real world
```kotlin
@Composable fun AnchorNode(
    anchor: Anchor,
    updateAnchorPose: Boolean = true,
    visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onAnchorChanged: ((Anchor) -> Unit)? = null,
    onUpdated: ((Anchor) -> Unit)? = null,
    apply: AnchorNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Usage:
```kotlin
var anchor by remember { mutableStateOf<Anchor?>(null) }
ARSceneView(
    onSessionUpdated = { _, frame ->
        if (anchor == null) {
            anchor = frame.getUpdatedPlanes()
                .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                ?.let { plane -> plane.createAnchorOrNull(plane.centerPose) }
        }
    }
) {
    anchor?.let { a ->
        AnchorNode(anchor = a) {
            ModelNode(modelInstance = instance!!, scaleToUnits = 0.5f, isEditable = true)
        }
    }
}
```

### PoseNode — position at ARCore Pose
```kotlin
@Composable fun PoseNode(
    pose: Pose = Pose.IDENTITY,
    visibleCameraTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    onPoseChanged: ((Pose) -> Unit)? = null,
    apply: PoseNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### HitResultNode — surface cursor (2 overloads)

**Recommended — screen-coordinate hit test** (most common for placement cursors):
```kotlin
@Composable fun HitResultNode(
    xPx: Float,                         // screen X in pixels (use viewWidth / 2f for center)
    yPx: Float,                         // screen Y in pixels (use viewHeight / 2f for center)
    planeTypes: Set<Plane.Type> = Plane.Type.entries.toSet(),
    point: Boolean = false,             // plane-only by default (#1891)
    depthPoint: Boolean = false,        // plane-only by default (#1891)
    instantPlacementPoint: Boolean = false,
    minCameraDistance: Float? = 0.3f,   // defensive floor — rejects hits closer than 30 cm
    // ... other filters with sensible defaults ...
    apply: HitResultNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

**Defaults are plane-only ([#1891](https://github.com/sceneview/sceneview/issues/1891)).**
Depth / feature-point hits before motion-stereo convergence return positions extremely
close to the camera (often <10 cm), which causes a child placement disc to render as a
fullscreen overlay that blanks the camera feed on session start. Opt each filter back
in explicitly once your scene is tracking-stable (e.g. `point = true, depthPoint = true`
inside a "Free placement" toggle). `minCameraDistance` is a defensive camera-to-hit
floor in meters — pass `null` to disable.

**Custom hit test** (full control):
```kotlin
@Composable fun HitResultNode(
    hitTest: HitResultNode.(Frame) -> HitResult?,
    apply: HitResultNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Typical center-screen placement cursor:
```kotlin
ARSceneView(modifier = Modifier.fillMaxSize()) {
    // Place a cursor at screen center — plane-only, hidden until motion stereo converges
    HitResultNode(xPx = viewWidth / 2f, yPx = viewHeight / 2f) {
        CubeNode(size = Size(0.05f))  // small indicator cube
    }
}
```

**Rate-limit the ARCore hit test (perf, [#2328](https://github.com/sceneview/sceneview/issues/2328)).**
`refreshIntervalMs` (default `0` = `Frame.hitTest` every frame) throttles the raycast the same
way `PointCloudNode` / `DepthMeshNode` rate-limit their rebuilds: a positive value (e.g. `100`
= 10 Hz) keeps the node's last pose between hit tests, cutting hit-test load on scenes with
several cursors. Since [#3391](https://github.com/sceneview/sceneview/issues/3391) it is a
first-class parameter on **`HitResultNode`, `ReticleNode` and `PlacementReticle`** alike —
constructors and composables:
```kotlin
HitResultNode(xPx = viewWidth / 2f, yPx = viewHeight / 2f, refreshIntervalMs = 100L) {
    CubeNode(size = Size(0.05f))
}
```
It stays a writable `var` afterwards and the composables re-apply it on recomposition without
re-creating the node, so it is safe to drive from state (e.g. 10 Hz on low battery, every
frame while the user is actively aiming).

### ReticleNode — manual-placement reticle with auto-hide

`ReticleNode` is a **thin wrapper** over `HitResultNode` for "tap to place" UX. It is a
`HitResultNode` subclass — it delegates the screen-coordinate hit test (including the
plane-only defaults and the 30 cm `minCameraDistance` floor) to `HitResultNode` and
adds only the `onHitResultChanged` callback. **Auto-hide on no-hit comes for free**:
a `null` hit clears the trackable, so a child marker stops rendering with no manual
visibility juggling. Use `ReticleNode` when you want a one-call callback on every hit
change (to drive an "aim at a surface" hint and capture the last-known hit on
tap-to-place); use `HitResultNode` directly otherwise. New in v4.x (#1882).

```kotlin
@Composable fun ReticleNode(
    xPx: Float,                                                // screen X (usually viewWidth / 2f)
    yPx: Float,                                                // screen Y (usually viewHeight / 2f)
    planeTypes: Set<Plane.Type> = Plane.Type.entries.toSet(),
    point: Boolean = false,                                    // plane-only by default (#1891)
    depthPoint: Boolean = false,                               // plane-only by default (#1891)
    instantPlacementPoint: Boolean = false,                    // off by default — visible markers stick to real geometry
    trackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    pointOrientationModes: Set<Point.OrientationMode> = setOf(Point.OrientationMode.ESTIMATED_SURFACE_NORMAL),
    planePoseInPolygon: Boolean = true,
    minCameraDistance: Float? = 0.3f,                          // 30 cm floor — hits closer are dropped (#1891)
    minCameraDistanceFromPlane: Pair<Camera, Float>? = null,   // legacy plane-only gate
    predicate: ((HitResult) -> Boolean)? = null,
    onHitResultChanged: ((HitResult?) -> Unit)? = null,        // null when the ray misses every trackable
    refreshIntervalMs: Long = 0L,                              // 0 = hit test every frame; >0 rate-limits (100 = 10 Hz) (#3391)
    apply: ReticleNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null        // visual marker (e.g. a thin disc)
)
```

A reticle is on screen for the whole placement flow, which makes it the node most likely to
want a hit-test ceiling. `refreshIntervalMs` is forwarded straight to
`HitResultNode.refreshIntervalMs` (#3391): between hit tests the reticle keeps its last pose
and the inherited smooth-transform easing still runs every frame, so the marker keeps gliding
rather than stepping.

Typical "what-you-see-is-what-you-get" placement:
```kotlin
var reticleHit by remember { mutableStateOf<HitResult?>(null) }
val placedAnchors = remember { mutableStateListOf<Anchor>() }
val reticleMaterial = remember(materialLoader) {
    materialLoader.createUnlitColorInstance(Color.Cyan)
}
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { _, _ ->
            // The model lands exactly where the user saw the reticle.
            reticleHit?.createAnchor()?.let { placedAnchors.add(it) }
        }
    )
) {
    ReticleNode(
        xPx = viewWidth / 2f,
        yPx = viewHeight / 2f,
        onHitResultChanged = { reticleHit = it }
    ) {
        // Visual marker — a thin cyan disc parallel to the detected surface.
        CylinderNode(radius = 0.04f, height = 0.002f, materialInstance = reticleMaterial)
    }
}
```

### PlacementReticle — smoothed placement cursor (#2241, v4.19+)

`ReticleNode`'s Sprint-1 upper layer — a port of ARCore Depth Lab's `OrientedReticle`. Same
auto-hide + change-callback contract, plus: **orientation smoothing** (per-frame slerp toward
the hit's surface normal, default `0.75` — kills the disc jitter as ARCore refines the normal;
`1.0f` = raw) and **depth-capable acceptance** (`depthPoint = true` lands on arbitrary geometry;
requires session depth, which defaults to `AUTOMATIC` on supported devices with plane depth enabled). Ships a built-in thin cyan disc when `content` is null.

```kotlin
var reticleHit by remember { mutableStateOf<HitResult?>(null) }
ARSceneView(
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { _, _ -> reticleHit?.createAnchor()?.let { /* place */ } }
    )
) {
    PlacementReticle(
        xPx = viewWidth / 2f,
        yPx = viewHeight / 2f,
        onHitResultChanged = { reticleHit = it },
    )
}
```

Semantics: `snapToPlane = true` (default) is plane-only (#1891 contract);
`snapToPlane = false` is FREE PLACEMENT — feature-point hits accepted, plane hits still
in-polygon. Project acceptance policies (max distance, custom rules) go through `predicate`
(construction-time). The smoothing knob, the callback and `refreshIntervalMs` are all
live-updatable on recomposition.

`PlacementReticle(..., refreshIntervalMs = 100)` rate-limits the ARCore hit test to 10 Hz
(#3391; `0`, the default, hit-tests every frame). The two rates are independent: the
orientation smoothing keeps running every frame, so a throttled reticle still eases toward
each new hit rather than stepping to it.

Platform matrix: **iOS** (end of life at 4.68.0) — ships (v4.20+, #894): `ARSceneView(showPlacementReticle: true)` runs
the tap-to-place raycast every frame and drives a surface-snapped disc (orientation slerp `0.75`,
hidden while the ray misses); tap-to-place itself already ships. **Web** — not available.

### ShadowReceiverPlane — invisible AR shadow catcher (#2241, v4.19+)

An invisible surface bound to a detected `Plane` that renders NOTHING except the darkening of
shadows cast onto it — placed models read as grounded on the real floor instead of floating.
Filament `shadowMultiplier` material (the AR shadow-catcher feature; port of Depth Lab's
`ShadowReceiverMeshShader`). Follows the plane's center pose and refined extents; receives
shadows, never casts; `shadowIntensity` in `0..1` (default 0.6 = Depth Lab) tunable live.

```kotlin
ARSceneView(
    planeRenderer = true, // Optional discovery marks. Shadows work with either value.
    onSessionCreated = { arSession = it },
) {
    val detectedPlanes by rememberDetectedPlanes(session = arSession)
    detectedPlanes.forEach { plane ->
        key(plane) { ShadowReceiverPlane(plane = plane) }
    }
    // Placed ModelNodes cast the shadow (castShadows defaults on).
}
```

In a plain `ARSceneView`, marks no longer receive shadows. To restore light-driven shadows,
declare one `ShadowReceiverPlane` per tracked plane as above. Its lifetime is independent of
the marks. `PlacementScene(groundShadows = true)` already keeps one per plane, even while
dragging or with `fadePlaneOnFirstPlacement = false`. Adding a second receiver can cause
z-fighting and double-darken the shadow (#2657).

Shadows require a shadow-casting directional light — `ARSceneView`'s default
`ENVIRONMENTAL_HDR` light estimation provides one; diagnose the estimated main light's
`isShadowCaster` before suspecting the catcher. This is NOT a plane visualization (no grid,
no fill — that is `PlaneNode`, which carries no shadow receiver); declare `PlaneNode` and
`ShadowReceiverPlane` on the same plane if you want a visible overlay and grounded shadows.

`AutoPlacementScene` also provides these receivers by default after placement, including
during adjustment. The separate bounds-based pool is **off by default**. Set
`state.showsContactShadow = true` for a soft shadow under floor or tabletop placements.
It follows the model beyond the plane polygon and never appears on walls.

Platform matrix: **iOS** (end of life at 4.68.0) — ships (v4.20+, #894): entities placed synchronously in `onTapOnPlane`
get `GroundingShadowComponent(castsShadow: true)` automatically (RealityKit renders the contact
shadow itself — no catcher geometry; opt out with `ARSceneView(groundingShadows: false)`;
async-anchored content sets the component itself). **Web** — not available.

**Non-AR 3D scenes** want the same contact shadow under a model but have no ARCore `Plane` to
bind to. Catch it with a plain `PlaneNode` at the model's feet using the shadow-only material,
and apply the SAME flat-quad hardening `ShadowReceiverPlaneNode` uses — a flat (zero-Y) shadow
receiver otherwise crashes the FL2+ cascaded-shadow build on-device (the FL1 emulator never hits
it, #2620/#2699):

```kotlin
val planeSize = 2f            // quad side, ≈2× the model footprint
val groundY = 0f              // world-space floor height
val halfHeight = 0.5f         // half the model's height, for the AABB top

PlaneNode(
    size = Size(x = planeSize, y = 0f, z = planeSize),   // XZ quad, never XY
    materialInstance = shadowMaterial,                   // materials/plane_renderer_shadow.filamat
    position = Position(y = groundY),
    apply = {
        isShadowCaster = false
        isShadowReceiver = true
        setCulling(false)                                // zero-thickness quad → skip culling
        axisAlignedBoundingBox = FilamentBox(            // non-degenerate: floor → model top
            0f, halfHeight, 0f, planeSize / 2f, halfHeight, planeSize / 2f,
        )
    },
)
```

Full recipe (Android + iOS): `samples/recipes/ground-shadow-catcher.md`.

### ContactShadow — procedural grounding pool, works on walls (#2740)

`ShadowReceiverPlane` catches a **real** shadow, so it needs a shadow-casting light pointing at
the surface. Indoors that light comes from the ceiling: it faces the floor and merely *grazes* a
wall, so a TV mounted flat against a wall casts essentially nothing onto it and reads as
floating. `ContactShadow` instead draws its own elliptical gradient in the shader — no shadow
map, no light dependency, deterministic at any angle, on any surface orientation. Same trade
Amazon "AR View" makes with its baked per-context shadow textures, done procedurally so no
texture ships.

It lives in `sceneview` (not `arsceneview`) — nothing about it is AR-specific, and a plain 3D
scene grounds a model exactly the same way.

```kotlin
ContactShadow(
    size = Size(x = 2.4f, y = 1.6f, z = 0f),   // XY quad → a WALL
    context = ContactShadowContext.Wall,
    normal = Direction(z = 1f),
    position = Position(x = 0f, y = 1.3f, z = -1.99f),
)
```

**Pick the context, not the numbers.** `ContactShadowContext` carries the gradient shape for each
situation: `Floor` (centered, dense — light faces the surface), `Wall` (fainter, wider than tall,
pushed *below* the object — light grazes the surface), `TableTop` (tight and crisp — the object
sits close). `intensity` overrides the peak opacity if you need to.

**Rectangular object? Pass a footprint.** An ellipse fitted to a sofa leaves its corners bare
and fades proportionally per axis. `footprint = ContactShadowFootprint(halfU, halfV, fade,
cornerRadius)` draws a rounded rectangle instead: full `intensity` inside, faded to nothing
`fade` beyond its outline on every side. Values are in the node's units (meters at scale 1),
the rectangle is centered on the quad (the context's center offset does not apply), and
`cornerRadius` up to the smaller half-extent rounds it towards a disc. Make the quad at least
`2 × (half + fade)` per axis. `null` (the default) keeps the context's ellipse.
`ContactShadowNode.footprint` sets the same thing imperatively.

```kotlin
ContactShadow(
    size = Size(2.5f, 0f, 1.2f),                // floor quad: u = X, v = Z
    intensity = 0.4f,
    footprint = ContactShadowFootprint(halfU = 1.1f, halfV = 0.47f, fade = 0.12f),
    position = Position(x = 0f, y = 0f, z = -1.5f),
)
```

**Match `size` to `normal`.** `Plane` does NOT rotate its geometry to match its `normal`
parameter, so the quad's plane is decided by which `size` component is zero:

| Surface | `size` | Plane | `normal` |
|---|---|---|---|
| Floor / tabletop | `Size(x, 0f, z)` | XZ | `Direction(y = 1f)` |
| Wall | `Size(x, y, 0f)` | XY | `Direction(z = 1f)` |

Getting this pair wrong is the one real footgun: the node lifts itself off the surface along
`normal`, so a mismatched pair either z-fights with the wall or floats visibly off it. Size the
quad generously — the gradient fades out well before the edge.

Use `ShadowReceiverPlane` when you want a **real** shadow with correct light-driven shape on a
floor; use `ContactShadow` when you need grounding that survives any light direction — always on
a wall, and as a cheap deterministic fallback elsewhere. They compose: nothing stops a floor from
catching a real shadow while a wall gets a procedural one.

Platform matrix: **iOS** (end of life at 4.68.0) — mirrored by SceneViewSwift's `ContactShadowNode` (same
`ContactShadowContext` presets, `intensity` 0–1, horizontal or vertical quad;
`ContactShadowNode.under(model)` / `ModelNode.withContactShadow()` fit it to a model), and in AR
by `ARSceneView.placementShadow(.contact(...))`; RealityKit's `GroundingShadowComponent` stays
the AR default. **Web** — not available. Non-AR preview
demo (runs on any emulator, no ARCore): `ContactShadowPreviewDemo`.

### Depth hit test — place on any real surface

`HitResultNode` / `Frame.hitTest` resolve only against **detected planes / feature points**.
`Frame.hitTestDepth` instead raycasts the **ARCore depth image**, so it lands on *any* real-world
geometry (a sofa, a slope, a cluttered desk) without waiting for a plane to grow there — and it
returns the **surface normal**, so a placed object can be aligned to whatever it lands on.

Requires the session depth mode set to `Config.DepthMode.AUTOMATIC` or `RAW_DEPTH_ONLY`.
Returns `null` when depth is unavailable (not supported, not yet computed, camera not tracking,
or no valid depth at that pixel). Cheap enough for tap-driven placement — do not call it per-pixel.

**Threading:** call from the AR frame / GL-main thread — typically from
`onSessionUpdated`, `onFrame` or a UI gesture callback that already runs there.
The extension calls `Frame.acquireDepthImage16Bits()` and **must not** be invoked
from a background coroutine. See also: `DepthMeshNode` (depth → renderable mesh)
and `rememberDepthCollider` (depth → physics collider).

**Cross-platform:** Android-only. The iOS counterpart is `ARView.raycast(from:allowing:.any)` — see [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/main/docs/docs/cheatsheet-ios.md) (#1813). Web tracked in #1778.

```kotlin
data class DepthHitResult(
    val position: Position,   // world-space point on the real surface
    val normal: Direction,    // unit surface normal, facing the camera
    val distance: Float       // camera-to-point distance, meters
)

// Single result (not a list) — depth at one pixel is unique, unlike Frame.hitTest's ray cast.
fun Frame.hitTestDepth(xPx: Float, yPx: Float): DepthHitResult?
```

```kotlin
var latestFrame: Frame? = null
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    sessionConfiguration = { session, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    },
    onSessionUpdated = { _, frame -> latestFrame = frame },
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { e, _ ->
            latestFrame?.hitTestDepth(e.x, e.y)?.let { hit ->
                // hit.position / hit.normal — place & orient a node on the real surface
            }
        }
    )
)
```

### DepthHitResultNode — Compose-idiomatic depth-hit placement

For continuous, declarative placement against any real-world surface, use `DepthHitResultNode` —
the depth-image mirror of `HitResultNode`. Each frame it re-runs `Frame.hitTestDepth` at the
configured pixel and moves to the resulting world-space point. When depth is unavailable, the
node keeps its last known pose (same fallback contract as `HitResultNode`).

```kotlin
@Composable fun ARSceneScope.DepthHitResultNode(
    xPx: Float,
    yPx: Float,
    apply: DepthHitResultNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
)
```

```kotlin
ARSceneView(
    sessionConfiguration = { _, config -> config.depthMode = Config.DepthMode.AUTOMATIC }
) {
    DepthHitResultNode(xPx = viewWidth / 2f, yPx = viewHeight / 2f) {
        CubeNode(size = Float3(0.05f))
    }
}
```

### Depth visualization — false-color depth overlay

ARCore's depth image is an 8-bit-millimeter signal that's normally invisible. Calling
`Frame.acquireDepthImage16Bits()` returns a `Y_16` image (little-endian, row-strided) where
each pixel is depth in millimeters (`0` = "no data"). Turning that into a false-color overlay
is a stock recipe for "is depth working on this device?" debugging — see the
`ar-depth-visualization` demo for the canonical implementation in the sample app: it copies
the 16-bit buffer into an ARGB bitmap with a 3-segment red→yellow→green→cyan→blue ramp
(near = warm, far = cool), draws it as an `Image` overlay above the `ARSceneView`, and uses
a Compose `Slider` for `alpha` to blend camera ↔ depth from 0 to 1.

```kotlin notest app-side pattern — depthBufferToArgb is demo code (ar-depth-visualization), not SDK API
// Acquire and colorize a depth frame; render via Image(alpha = blend).
onSessionUpdated = { _, frame ->
    val depthImage = runCatching { frame.acquireDepthImage16Bits() }.getOrNull() ?: return@onSessionUpdated
    val plane = depthImage.planes[0]
    // ARCore hands the depth image out in the landscape CAMERA SENSOR frame, which does
    // not follow the display: blitting it straight to a portrait overlay puts it 90° off
    // the camera feed (#3184). Turn it by the display rotation while colorizing.
    val rotation = displayRotationToDegrees(display.rotation) // ROTATION_0 -> 90
    val pixels = depthBufferToArgb(
        depthBytes = plane.buffer,
        width = depthImage.width,
        height = depthImage.height,
        rowStrideBytes = plane.rowStride,
        rotationDegrees = rotation,
    )
    // The bitmap must be allocated at the ROTATED size — the source dimensions are
    // swapped on a quarter turn.
    // Upload pixels into a recycled Bitmap; close the depth image when done.
    depthImage.close()
}
```

Rules of thumb: the depth image is typically ~240×180 — far smaller than the camera feed,
so `ContentScale.Crop` upscaling is correct. It arrives in sensor orientation, so rotate it
to the display before drawing it over the camera feed, and size the bitmap to the rotated
dimensions. Pixels with depth `0` should render fully
transparent (no datum) instead of mapping to the near color. Always show a "warming up"
banner until the first depth frame lands and an explicit "depth not supported" banner when
`Session.isDepthModeSupported(...)` returns `false` — never leave the user staring at a
black screen.

The same sensor-frame caveat applies to any CPU-image consumer that draws in 2D (an ML
bounding box, a custom overlay). It does **not** apply when you unproject depth into 3D
with `camera.imageIntrinsics` — `DepthMeshNode` and the raw-depth point cloud are
orientation-independent for that reason.

### ML depth — metric depth without ARCore's Depth API (`MlDepthSession`)

On a phone where `Session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)` is `false`,
`MlDepthSession` (package `io.github.sceneview.ar.depth`, in `arsceneview`) produces metric
depth from a monocular network: it runs a `MonocularDepthEstimator` on the CPU camera image,
off the render thread, and scales the network's relative inverse depth to meters with a
robust fit `1/z = s·d + t` on ARCore's own plane samples and feature points. The runtime
lives in a separate module, `arsceneview-depth-ml` (LiteRT 2.3.0, in the repo, not yet on
Maven Central): `DepthAnythingV2Estimator` runs Depth Anything V2 **Small** (Apache-2.0;
Base/Large/Giant are CC-BY-NC — never ship them). `arsceneview` itself never depends on
LiteRT. iOS has the same pipeline (`ARDepthFrame.Source.ml`, see the SceneViewSwift section).

```kotlin notest needs the unpublished arsceneview-depth-ml module, absent from the snippets-check classpath
val context = LocalContext.current
val mlDepth = remember { MlDepthSession(DepthAnythingV2Estimator(context), context = context) }
DisposableEffect(mlDepth) { onDispose { mlDepth.close() } }
ARSceneView(
    // Nothing reads ARCore's own depth here: keep it off (the ML fit uses planes + points).
    depthMode = Config.DepthMode.DISABLED,
    onSessionUpdated = { session, frame -> mlDepth.onSessionUpdated(session, frame) },
)
val depth by mlDepth.depthFrames.collectAsState()   // ArDepthFrame?, Source.Ml
val state by mlDepth.state.collectAsState()          // MlDepthState
depth?.depthMetersAt(x, y)                            // metres, NaN where none
```

Public API (exact signatures):

```kotlin notest signature listing; the depth-ml types are not on the snippets-check classpath
// arsceneview — io.github.sceneview.ar.depth
class MlDepthSession(
    estimator: MonocularDepthEstimator,  // owned: closed by close(), on the worker
    targetHz: Float = 5f,                // max maps per second
    context: Context? = null,            // thermal status only (API 29+)
) : Closeable {
    val depthFrames: StateFlow<ArDepthFrame?>  // null while no valid map; buffers pooled
    val state: StateFlow<MlDepthState>
    fun onSessionUpdated(session: Session, frame: Frame)  // render thread, every frame
    override fun close()
}
sealed interface MlDepthState {
    data object Preparing                                   // download + compile
    data class WaitingForAnchors(val anchors: Int)          // nothing published
    data class Running(val stats: MlDepthStats)
    data object Throttled                                   // thermal SEVERE
    data class Failed(val error: Throwable)                 // load error, or 3 failed runs in a row
}
data class MlDepthStats(val lastInferenceMs: Float, val medianInferenceMs: Float,
    val publishedHz: Float, val anchors: Int, val inliers: Int,
    val rmsRelativeError: Float, val holding: Boolean)
class ArDepthFrame(val timestampNs: Long, val width: Int, val height: Int,
    val millimetres: ShortBuffer, val confidence: ByteBuffer?, val intrinsics: DepthIntrinsics,
    val cameraPose: Pose, val source: ArDepthFrame.Source) {
    enum class Source { Native, Ml }      // iOS: ARDepthFrame.Source.native / .ml
    fun depthMetersAt(x: Int, y: Int): Float
    fun confidenceAt(x: Int, y: Int): Float
}
data class DepthIntrinsics(val fx: Float, val fy: Float, val cx: Float, val cy: Float)
interface MonocularDepthEstimator : Closeable {
    enum class OutputKind { AffineInverse, Metric }
    val inputWidth: Int; val inputHeight: Int; val outputWidth: Int; val outputHeight: Int
    val outputKind: OutputKind
    fun warmUp()                                   // blocking; called on the worker
    fun estimate(rgb: ByteArray, out: FloatArray)  // RGB interleaved in, row-major floats out
}

// arsceneview-depth-ml — io.github.sceneview.ar.depth.ml
class DepthAnythingV2Estimator(
    context: Context,
    model: ModelSource = ModelSource.DepthAnythingV2Small,
    backend: Backend = Backend.Cpu,         // enum class Backend { Cpu, Gpu } — GPU runs FP32
    numThreads: Int = 4,
    onDownloadProgress: (Float) -> Unit = {},
) : MonocularDepthEstimator
sealed interface ModelSource {
    data class Asset(val path: String)
    data class LocalFile(val file: File)
    data class Url(val url: String, val sha256: String, val sizeBytes: Long,
        val fileName: String = url.substringAfterLast('/'))
    companion object { val DepthAnythingV2Small: Url }   // pinned HF revision 178427e
}
object ModelDownloader {
    fun ensure(source: ModelSource.Url, directory: File, onProgress: (Float) -> Unit = {}): File
    fun sha256(file: File): String
}
```

Prerequisites: an ARCore session that tracks planes and feature points (the default
`planeFindingMode` is fine); the fit refuses until it has **≥ 12 consistent anchors spanning
≥ ×1.5 in depth**, then holds the last scale for up to 5 maps — no depth is ever published
without metric support. `INTERNET` (merged from the module manifest) for the first download.
`ArDepthFrame` is in the camera **sensor** orientation and tagged with the pose of the image
it came from: unproject with `frame.cameraPose`, never the current pose.

Cost: a one-time **27.7 MB** download into `noBackupFilesDir/sceneview-depth-ml/`, checked
against its SHA-256 (concurrent loads share one download). LiteRT native code per ABI:
arm64-v8a ≈ 9.4 MB, x86_64 ≈ 12.2 MB, armeabi-v7a ≈ 6.3 MB (GPU accelerator included);
an AAB serves one ABI.
The network input is **518×686** (H×W, the whole CPU image stretched), output 518×686
inverse depth. Inference runs at ≤ 5 Hz on one worker thread, halves at thermal MODERATE,
pauses at SEVERE and skips frames while the camera holds still; expect each map to be
100–300 ms old. Read `MlDepthStats.medianInferenceMs` for the device's real figure.

### Raw depth point cloud — accumulated depth visualization

`Config.DepthMode.RAW_DEPTH_ONLY` gives access to raw per-pixel depth **plus** a companion
confidence image. Unprojecting each high-confidence depth pixel into world space, accumulating
the points across frames into a bounded buffer, and rendering them as small colored points
yields a "what does the device actually see" scan view — useful for evaluating depth coverage
or as a building block for reconstruction tooling. See the `ar-raw-depth-point-cloud` demo:
the depth + confidence images are fetched on every frame, points below the confidence
threshold are dropped, the rest are unprojected with the depth-image intrinsics and shown in
a Compose overlay. A confidence slider lets the user watch noise drop out as the threshold
rises.

Notes: raw depth is computed asynchronously and may not be available every frame
(`acquireRawDepthImage16Bits()` returns `null` if not yet ready — handle it). Per-pixel
unprojection requires the depth-image intrinsics (`Frame.getCameraTextureIntrinsics()` or
the depth-image dimensions divided over the camera intrinsics). Cap the accumulated cloud at
a few thousand points or the UI thread chokes — Depth Lab's `RAW_DEPTH_ONLY` resolution is
~160×120 which is already ~19 200 points per frame.

### Low-level helpers — direct ARCore access

Thin Kotlin wrappers around raw ARCore APIs that apps reach for repeatedly (#1771). Each is
1–5 LOC and additive — the underlying ARCore call works just the same. Use these for
custom occlusion / physics raycasts / ML pipelines / orientation-aware UI placement.

```kotlin
// HitResult — distance is already accessible as a Kotlin synthetic property from
// HitResult.getDistance(). Documented here for parity with the rest of this section.
val hitDistance: Float = hitResult.distance   // camera-to-hit distance, meters

// Camera — displayOrientedPose accounts for current device orientation (use for
// rendering / billboard UI), whereas .pose is the raw sensor pose (use for IMU work).
val pose: Pose = camera.displayOrientedPose
```

```kotlin
// Camera intrinsics — focal length + principal point + image dimensions for either
// the GPU texture stream (default) or the CPU image stream. Used by ML pipelines that
// project 2D detections back into 3D world coords via the pinhole model.
data class CameraIntrinsicsSnapshot(
    val focalLength: Float2,              // fx, fy in pixels
    val principalPoint: Float2,           // cx, cy in pixels
    val imageWidth: Int,
    val imageHeight: Int
)
fun Camera.intrinsics(useTexture: Boolean = true): CameraIntrinsicsSnapshot

// Plane — polygon outline (plane-local X-Z coords) + subsumedBy (the surviving plane
// when ARCore merges two overlapping planes; re-anchor your nodes when non-null).
val Plane.polygon: FloatBuffer            // [x1, z1, x2, z2, ...] — owned by ARCore, don't retain
val Plane.subsumedBy: Plane?              // null if this plane is still alive

// Frame — public depth-image accessors (caller-owned — close in use { }).
// Requires Config.DepthMode set; return null until the camera tracks and ARCore has depth.
fun Frame.depthImage(): Image?                 // smoothed full-res 16-bit depth, AUTOMATIC only (else null)
fun Frame.rawDepthImage(): Image?              // unsmoothed 16-bit depth
fun Frame.rawDepthConfidenceImage(): Image?    // Y8 confidence map matching rawDepthImage()

// Frame — Scene Semantics accessors (#1730). Requires Config.SemanticMode.ENABLED.
// Outdoor only — the 12-class ML model has no indoor training data. Caller-owned Images
// (close in use { }) for the per-pixel rasters; semanticLabelFraction is a cheap
// GPU-backed query returning 0f when semantics not yet available.
fun Frame.semanticImage(): Image?                              // R8 — per-pixel label ordinal
fun Frame.semanticConfidenceImage(): Image?                    // R8 — per-pixel 0..255 confidence
fun Frame.semanticLabelFraction(label: SemanticLabel): Float   // 0f..1f — pixel-share for `label`

// Frame — CPU camera image (YUV_420_888). Caller-owned — close in use { } — the pool is only
// ~2–3 slots deep; leaking a handle for 3 frames throws ResourceExhaustedException. Resolution
// follows the active CameraConfig (see cameraConfigFilter DSL below). Returns null only on the
// first frame after resume or while paused. The standard ARCore entry-point for ML Kit / OpenCV
// pipelines. (#1733)
fun Frame.cameraImage(): Image?

// Detector output -> camera CPU image pixel, the pixel `camera.imageIntrinsics` describes.
// Feed it the size of the unrotated CPU image and the clockwise rotation handed to the vision
// API (ML Kit reports in the rotated image). Pure Kotlin, safe to keep while the detector runs.
// To place a result: capture camera.pose + camera.imageIntrinsics with the image, cast a world
// ray from that pose through detectorPixelToImagePixel(x, y), then
// frame.hitTest(origin, 0, direction, 0) on any later frame.
class CameraImageSize(val width: Int, val height: Int)          // image pixels, never a view size
class CameraImagePoint(val x: Float, val y: Float)              // value equality
class DetectorImageMapping(
    val imageSize: CameraImageSize,                             // unrotated CPU image
    val inputRotationDegrees: Int,                              // 0, 90, 180 or 270
) {
    val detectorWidth: Int                                      // rotated output width
    val detectorHeight: Int
    fun detectorPixelToImagePixel(x: Float, y: Float): CameraImagePoint
}

// ArCoreApk — suspend-friendly availability check (the sync variant can ANR briefly).
suspend fun ArCoreApk.awaitAvailability(context: Context): ArCoreApk.Availability
```

**Usage**:

```kotlin
// Gate placement on distance — the live Frame arrives via onSessionUpdated
ARSceneView(
    onSessionUpdated = { _, frame ->
        frame.hitTest(xPx, yPx)
            .firstOrNull { it.distance < 2f }   // accept hits within 2 m only
            ?.createAnchorOrNull()
            ?.let { /* place node */ }
    }
)

// Project a 2D ML detection into 3D using a known depth
val pxX = 320f; val pxY = 240f   // detection center, camera-image pixels
val depthMeters = 1.5f           // known depth at that pixel
val k = camera.intrinsics(useTexture = false)
val xWorld = (pxX - k.principalPoint.x) * depthMeters / k.focalLength.x
val yWorld = (pxY - k.principalPoint.y) * depthMeters / k.focalLength.y

// Custom depth occlusion (caller-owned image, use { } closes it)
ARSceneView(
    onSessionUpdated = { _, frame ->
        frame.depthImage()?.use { depth ->
            // sample depth.planes[0].buffer (DEPTH16 16-bit per pixel)
        }
    }
)

// Non-blocking ARCore availability probe
var showArEntryButton by remember { mutableStateOf(false) }
LaunchedEffect(Unit) {
    val availability = ArCoreApk.getInstance().awaitAvailability(context)
    if (availability.isSupported) showArEntryButton = true
}
```

```kotlin notest external ML Kit dependency (com.google.mlkit) — not on the SDK classpath
// ML Kit object detection on the CPU image — see ARMLObjectLabelDemo
// (samples/android-demo/.../demos/ARMLObjectLabelDemo.kt) for the full pattern:
// throttled per-frame dispatch, anchor de-dup, label bitmap caching, anchor cleanup.
onSessionUpdated = { _, frame ->
    val cameraImage = frame.cameraImage() ?: return@onSessionUpdated
    val rotation = mapDisplayRotationDegrees(context.display.rotation)
    val input = InputImage.fromMediaImage(cameraImage, rotation)
    detector.process(input)
        .addOnSuccessListener { results -> /* spawn anchors; close image */ }
        .addOnFailureListener { /* close image */ }
}
```

### CameraConfig selection — `cameraConfigFilter { … }` DSL

ARCore's `Session.getSupportedCameraConfigs(filter)` returns every `CameraConfig` matching a
filter (facing direction, FPS, depth-sensor usage, stereo-camera usage). `ARSceneView` ships
two ready-to-use selectors — `::highestResolutionCameraConfig` (the default, BACK + 30 FPS) and
`::frontCameraConfig` (FRONT, for Augmented Faces) — and a DSL builder for everything else
(#1733, #1772):

```kotlin
import io.github.sceneview.ar.arcore.cameraConfigFilter
import com.google.ar.core.CameraConfig

// 60 FPS BACK config, depth sensor required (S20 Ultra / Pixel 4 XL / etc.):
ARSceneView(
    sessionCameraConfig = cameraConfigFilter {
        facing = CameraConfig.FacingDirection.BACK
        targetFps = setOf(CameraConfig.TargetFps.TARGET_FPS_60)
        depthSensor = setOf(CameraConfig.DepthSensorUsage.REQUIRE_AND_USE)
    },
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    },
) { /* DSL */ }
```

All four DSL fields default to `null` ("don't filter on this axis"). Among matching configs the
selector picks the **highest-resolution** one (same policy as `highestResolutionCameraConfig`),
falling back to `session.cameraConfig` when no match exists so session creation never crashes.
Programmer errors (`emptySet()` on any of the three enum knobs) `throw IllegalArgumentException`
from `cameraConfigFilter` builder at session start — surfaced, not silently degraded to the
session default (which on some devices is the FRONT camera, a privacy concern when back-only
was requested) (#1844, #1845).

Available knobs:

```kotlin
class CameraConfigFilterBuilder {
    var facing: CameraConfig.FacingDirection?                // BACK / FRONT
    var targetFps: Set<CameraConfig.TargetFps>?              // {TARGET_FPS_30}, {TARGET_FPS_60}, or both
    var depthSensor: Set<CameraConfig.DepthSensorUsage>?     // {REQUIRE_AND_USE} / {DO_NOT_USE} / both
    var stereoCamera: Set<CameraConfig.StereoCameraUsage>?   // {REQUIRE_AND_USE} / {DO_NOT_USE} / both
}
fun cameraConfigFilter(block: CameraConfigFilterBuilder.() -> Unit): (Session) -> CameraConfig
```

Pair this with `frame.cameraImage()` (above) for custom CV pipelines: a 60 FPS / low-res config
keeps the ML model fed with fresh frames while leaving CPU headroom for inference.

### Camera config swap mid-session (back ↔ front)

`sessionCameraConfig` is **reactive** — changing it (e.g. flipping from a BACK config to
`::frontCameraConfig` to enter Augmented Faces) is applied to the live `Session`. ARCore
accepts this, but it forces a camera-pipeline restart with real, visible side effects:

- A frame drop / black flash while the new camera opens.
- Total loss of tracking — all `Anchor`s become invalid, planes and the world coordinate
  frame are re-acquired from scratch, and newly found planes will not line up with the
  pre-swap world.
- Depth-buffer format changes — front-camera configs do not expose ARCore Depth, so any
  `depthMode` / occlusion path silently downgrades when the session moves to FRONT.

**Recommended pattern — wrap the whole `ARSceneView` in `key(...)` and show a spinner**
so Compose rebuilds the session cleanly instead of mutating it live:

```kotlin
@Composable
fun CameraSwapDemo() {
    var useFrontCamera by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        // Re-keying on the facing direction tears down + rebuilds the session — the
        // boring, correct way to swap cameras. The lambda below toggles a spinner.
        key(useFrontCamera) {
            ARSceneView(
                sessionFeatures = if (useFrontCamera) {
                    setOf(Session.Feature.FRONT_CAMERA)
                } else {
                    emptySet()
                },
                // BACK uses the default highestResolutionCameraConfig; FRONT needs
                // ::frontCameraConfig or the session stays on the back camera.
                sessionCameraConfig = if (useFrontCamera) ::frontCameraConfig else null,
                sessionConfiguration = { _, config ->
                    config.augmentedFaceMode = if (useFrontCamera) {
                        Config.AugmentedFaceMode.MESH3D
                    } else {
                        Config.AugmentedFaceMode.DISABLED
                    }
                },
                // First frame of the rebuilt session — the swap is done.
                onSessionUpdated = { _, _ -> switching = false }
            ) { /* nodes */ }
        }
        Button(onClick = { switching = true; useFrontCamera = !useFrontCamera }) {
            Text(if (useFrontCamera) "Use back camera" else "Use front camera")
        }
        // Cover the black flash with a loading spinner.
        if (switching) CircularProgressIndicator(Modifier.align(Alignment.Center))
    }
}
```

### Raw depth point cloud — confidence-filtered visualization

`Config.DepthMode.RAW_DEPTH_ONLY` exposes raw per-pixel depth **plus** a companion
single-channel **confidence image** (`Frame.acquireRawDepthConfidenceImage()` — 0 = unreliable,
255 = high confidence). Combining the two yields a "what does the device actually see" cloud
that you can filter to drop noise at object edges. See the `ar-raw-depth-point-cloud` demo
for the canonical implementation in the sample app: it acquires both images per frame, walks
the raw-depth buffer at a configurable sub-sample stride, drops every pixel below the
confidence threshold, false-colors the survivors with a warm-near / cool-far ramp, and
renders them as a screen-space cloud over the live camera feed using a Compose `Canvas`. A
`Slider` exposes the confidence threshold so the user can watch the noise drop out in real
time.

```kotlin
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.RAW_DEPTH_ONLY
    },
    onSessionUpdated = { _, frame ->
        val depthImage = runCatching { frame.acquireRawDepthImage16Bits() }.getOrNull()
        val confidenceImage = runCatching { frame.acquireRawDepthConfidenceImage() }.getOrNull()
        if (depthImage != null && confidenceImage != null) {
            try {
                // depthImage.planes[0] is Y_16 (LE); confidenceImage.planes[0] is 1-byte/pixel.
                // Filter, colorize, and feed to a Compose Canvas overlay or a Filament POINTS mesh.
            } finally {
                depthImage.close()
                confidenceImage.close()
            }
        }
    },
)
```

Notes: `acquireRawDepthImage16Bits()` may return `null` for the first few frames after a
session start (depth is computed asynchronously) — handle it. Raw depth typically runs at
`~160×120`, which is already ~19 200 candidate points per frame — sub-sample with a stride of
2 or 3, and cap the cloud to a few thousand points so a Compose `Canvas` redraw stays under
the 16 ms frame budget at 60 fps. Always show an explicit "depth not supported" banner when
`Session.isDepthModeSupported(...)` is false — never leave the user staring at a black screen.

### DepthMeshNode — reify ARCore depth as a renderable Filament mesh

`rememberDepthMesh()` + `DepthMeshNode` turn the live ARCore environment depth image into an
actual Filament mesh in the scene, with **edge-discontinuity culling** so triangles don't stretch
across depth jumps. This is the foundational primitive that unblocks: shadows cast by virtual
objects onto the real world, scan / pulse / x-ray materials over real geometry, and depth-driven
physics colliders.

Requires the session depth mode set to `Config.DepthMode.AUTOMATIC` or `RAW_DEPTH_ONLY`. The mesh
stays empty until depth is available and the camera is tracking. The rebuild is costly — it runs
on an interval (default 200 ms / 5 Hz), not every frame.

**Threading:** the rebuild reads `Frame.acquireDepthImage16Bits()` and updates Filament — both
must run on the AR frame / GL-main thread. The composable handles this for you (the internal
`LaunchedEffect` posts the work to the right thread); **do not** call `node.rebuild()` or
`node.latestSnapshot` consumers from a background coroutine. See also: `Frame.hitTestDepth`
(raycast against the same depth image) and `rememberDepthCollider` (depth → physics collider).

**Cross-platform:** Android-only. iOS equivalent is `ARMeshAnchor` via `ARWorldTrackingConfiguration.sceneReconstruction = .mesh` (LiDAR-only). SceneViewSwift: pass `ARSessionConfiguration(sceneReconstruction: .mesh)` to `ARSceneView`, or call `SceneReconstructionNode.enableReconstruction(in:)` on a bare `ARView` (see "iOS: ARSceneView (low-level / manual placement)") — see [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/main/docs/docs/cheatsheet-ios.md) (#1813). Web tracked in #1778.

```kotlin
@Composable fun ARSceneScope.rememberDepthMesh(
    refreshIntervalMs: Long = 200L,            // min ms between rebuilds; 5 Hz by default
    stride: Int = 4,                            // pixel stride between vertices (higher = coarser)
    edgeThresholdMeters: Float = 0.10f,         // depth-jump above which triangles are culled
    materialInstance: MaterialInstance? = null, // e.g. a transparent shadow-receiver material
    builder: RenderableManager.Builder.() -> Unit = {},
    onMeshRebuilt: ((DepthMeshSnapshot) -> Unit)? = null,
): DepthMeshNode

@Composable fun ARSceneScope.DepthMeshNode(
    node: DepthMeshNode,
    apply: DepthMeshNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
)

data class DepthMeshSnapshot(
    val positions: FloatArray,   // camera-space, flat-packed [x0,y0,z0, x1,y1,z1, ...]
    val indices: IntArray,       // triangle indices (3 ints per triangle)
    val width: Int,              // grid width in vertices
    val height: Int,             // grid height in vertices
    val worldTransform: Transform, // camera pose at rebuild time
    val timestampMs: Long,
)
```

```kotlin
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    }
) {
    val depthMesh = rememberDepthMesh()  // 5 Hz refresh, stride 4, 10 cm edge threshold
    DepthMeshNode(depthMesh)             // attaches it to the scene as a renderable
}
```

The `onMeshRebuilt` callback (and `node.latestSnapshot`) expose the freshly-computed vertex /
index buffers in camera space so downstream consumers — a depth-driven physics collider, a
debug-overlay point cloud, an exporter — can read the geometry without poking Filament
internals.

### PointCloudNode — render ARCore feature points as a scene point cloud

`rememberPointCloud()` + `PointCloudNode` render ARCore's live tracking feature points
(`Frame.acquirePointCloud()`) as a real Filament `POINTS` primitive in the 3D scene — the
SceneView equivalent of AR Foundation's `ARPointCloudManager`. Use it for debug overlays,
"scanning" feedback, procedural-art demos, or surfacing tracking quality to the user.

The points are the **sparse, world-space** feature points ARCore uses for motion tracking
(distinct from the dense *depth image* sampled by `DepthMeshNode`). Each point carries a
`[0, 1]` confidence value; points below `confidenceThreshold` are filtered out. The node stays
at the scene origin since the points are already in world space.

**Threading:** the per-frame update reads `Frame.acquirePointCloud()` and uploads Filament
buffers on the AR frame / GL-main thread. The composable handles this for you; do not poke the
node from a background coroutine.

**Point size:** Filament renders `POINTS` at a fixed 1-pixel size with the default unlit
material — variable per-point size needs a custom `gl_PointSize` shader and is a deliberate
non-goal. Color is fully configurable via `materialInstance` (use
`materialLoader.createUnlitColorInstance(...)`).

**Cross-platform:** Android-only. iOS equivalent is `ARPointCloud` from `ARFrame.rawFeaturePoints`.

```kotlin
@Composable fun ARSceneScope.rememberPointCloud(
    confidenceThreshold: Float = 0.2f,          // min ARCore confidence in [0, 1]
    refreshIntervalMs: Long = 0L,               // 0 = rebuild every frame; >0 rate-limits (e.g. 200 = 5 Hz)
    materialInstance: MaterialInstance? = null, // e.g. createUnlitColorInstance(Color.Cyan)
    builder: RenderableManager.Builder.() -> Unit = {},
    onPointCloudUpdated: ((pointCount: Int) -> Unit)? = null,
): PointCloudNode

@Composable fun ARSceneScope.PointCloudNode(
    node: PointCloudNode,
    apply: PointCloudNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
)
```

```kotlin
val materialLoader = rememberMaterialLoader(engine)
ARSceneView(modifier = Modifier.fillMaxSize()) {
    val pointCloud = rememberPointCloud(
        materialInstance = materialLoader.createUnlitColorInstance(Color.Cyan),
    )
    PointCloudNode(pointCloud)
}
```

### rememberDepthCollider — bounce virtual bodies off the real world

`rememberDepthCollider()` builds a static physics collider from the live ARCore depth mesh so
`PhysicsNode` bodies bounce off the **real** floor / table / wall (Depth Lab "Collider", #1713).
Thin physics wrapper over `DepthMeshNode` (#1739) — same edge-discontinuity culling, no curtain
triangles across depth jumps. See also: `DepthMeshNode` (the underlying renderable mesh) and
`Frame.hitTestDepth` (single-ray raycast against the same depth image).

**Cross-platform:** Android-only. iOS equivalent rebuilds `CollisionComponent`s per `ARMeshAnchor` (LiDAR-only, requires Scene Reconstruction). SceneViewSwift: pass `ARSessionConfiguration(sceneReconstruction: .mesh)` to `ARSceneView`, or call `SceneReconstructionNode.enableReconstruction(in:)` on a bare `ARView` (see "iOS: ARSceneView (low-level / manual placement)") — see [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/main/docs/docs/cheatsheet-ios.md) (#1813). Web tracked in #1778.

```kotlin
@Composable fun ARSceneScope.rememberDepthCollider(
    refreshIntervalMs: Long = 200L,  // mesh rebuild rate; 200 ms = 5 Hz
    stride: Int = 4,                 // pixel stride between depth samples
    edgeThresholdMeters: Float = 0.10f,
    renderMesh: Boolean = false,     // also render the underlying mesh (debug / shadow receiver)
): DepthCollider
```

`DepthCollider` implements `FloorProvider` — pass it as the `floorProvider` parameter on
`PhysicsNode`:

```kotlin
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
    }
) {
    val depthCollider = rememberDepthCollider(refreshIntervalMs = 200L)
    val ballMaterial = remember(materialLoader) { materialLoader.createColorInstance(Color.Red) }
    var ballNode by remember { mutableStateOf<SphereNode?>(null) }
    SphereNode(
        radius = 0.05f,
        materialInstance = ballMaterial,
        position = Position(0f, 0.5f, -0.3f),
        apply = { ballNode = this },
    )
    ballNode?.let { node ->
        PhysicsNode(
            node = node,
            restitution = 0.7f,
            radius = 0.05f,
            floorY = -1f,                 // fallback if depth unavailable
            floorProvider = depthCollider, // bounce off real geometry when depth is on
        )
    }
}
```

Optional region-near-bodies culling reduces the per-frame, per-body triangle test set when many
bodies are clustered and the mesh is dense:
```kotlin
depthCollider.setBodiesRegion(
    centres = floatArrayOf(node.worldPosition.x, node.worldPosition.y, node.worldPosition.z),
    padding = 0.3f,
)
```

`floorYAt(x, y, z, radius)` returns the world-space Y of the highest depth-mesh triangle under
the body's XZ, or `null` when no surface is available — `PhysicsBody` then falls back to its
static `floorY` plane. Requires `Config.DepthMode.AUTOMATIC` (or `RAW_DEPTH_ONLY`); without it
the collider stays empty.

### AR depth-of-field — Filament bokeh driven by ARCore depth (#1716)

`arDepthOfField(view, camera, options)` turns on Filament's native depth-of-field post-pass and
points its focus distance at any meters value — tapping a near object throws the far background
out of focus and vice-versa, because `ARCameraStream`'s depth-occlusion material already writes
real-world depth into Filament's z-buffer (`gl_FragDepth` in `camera_stream_depth.mat`). Filament
samples the same z-buffer for DoF, so the bokeh blur kicks in for both the virtual scene and the
camera background without any new render pass — no `.filamat` recompile required.

Inspired by Google's [arcore-depth-lab](https://github.com/googlesamples/arcore-depth-lab)
"Depth-of-Field" sample.

**Hard requirements** (callers must satisfy both, otherwise the effect degrades silently):
1. Explicitly set `depthMode` to `AUTOMATIC` or `RAW_DEPTH_ONLY`. Implicit plane depth cannot
   blur the camera background.
2. `ARCameraStream.isDepthOcclusionEnabled = true` (that's the flag that swaps in the
   `gl_FragDepth`-writing camera material — see "Depth occlusion" for the longer story).

**Off by default; zero cost when disabled.** Filament fully skips the DoF post-pass when
`View.DepthOfFieldOptions.enabled` is `false`, which is the state `arDepthOfField` lands in when
`ARDepthOfFieldOptions.enabled = false`. No measurable frame-budget impact on disabled frames.

**Cross-platform:** Android-only. iOS equivalent is `RealityKit`'s camera DoF via
`PerspectiveCameraComponent.depthOfFieldOptions` — porting tracked in the iOS parity umbrella.
Web tracked separately.

```kotlin
data class ARDepthOfFieldOptions(
    val focusDepth: Float,             // meters; pair with Frame.depthFocusDistance() for tap-to-focus
    val blurStrength: Float = 1.0f,    // 0 = effectively off, 1 = stock cinematic, clamped to [0, 8]
    val enabled: Boolean = true,
)

@Composable fun arDepthOfField(
    view: View,
    camera: CameraComponent,
    options: ARDepthOfFieldOptions,
)

// Returns the real-world distance from the camera to the tapped pixel, or null when depth
// is unavailable. Internally Frame.hitTestDepth(...) — same requirements.
fun Frame.depthFocusDistance(xPx: Float, yPx: Float): Float?
```

Typical tap-to-focus loop:

```kotlin
var focusDepth by remember { mutableStateOf(1.0f) }
var blurStrength by remember { mutableStateOf(2.0f) }
var latestFrame by remember { mutableStateOf<Frame?>(null) }

val view = rememberARView(engine)
val cameraNode = rememberARCameraNode(engine)

arDepthOfField(
    view = view,
    camera = cameraNode,
    options = ARDepthOfFieldOptions(focusDepth, blurStrength),
)

ARSceneView(
    modifier = Modifier.fillMaxSize(),
    view = view,
    cameraNode = cameraNode,
    sessionConfiguration = { _, config -> config.depthMode = Config.DepthMode.AUTOMATIC },
    cameraStream = rememberARCameraStream(materialLoader = materialLoader, creator = {
        createARCameraStream(materialLoader).apply { isDepthOcclusionEnabled = true }
    }),
    onSessionUpdated = { _, frame -> latestFrame = frame },
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { e, _ ->
            latestFrame?.depthFocusDistance(e.x, e.y)?.let { focusDepth = it }
        }
    )
)
```

`blurStrength` maps to Filament's `View.DepthOfFieldOptions.cocScale` (identity at `1.0`), so
existing Filament tuning advice (cocScale, ring counts, max-CoC bounds) still applies — drop in
`view.depthOfFieldOptions = view.depthOfFieldOptions.apply { … }` alongside `arDepthOfField` for
fine-grained control. See the `ar-depth-of-field` demo for the canonical wiring.

### Scene Semantics — per-pixel outdoor classification (#1730)

ARCore's Scene Semantics labels every pixel of an **outdoor** camera frame with one of 12 classes
through an on-device ML model (`UNLABELED`, `SKY`, `BUILDING`, `TREE`, `ROAD`, `SIDEWALK`,
`TERRAIN`, `STRUCTURE`, `OBJECT`, `VEHICLE`, `PERSON`, `WATER`). The AI-first use case is
semantic placement rules — "place models only on `TERRAIN`, never on `SKY`/`PERSON`/`VEHICLE`" —
that an assistant can generate without reading per-pixel rasters.

```kotlin
import com.google.ar.core.Config
import com.google.ar.core.SemanticLabel
import io.github.sceneview.ar.arcore.semanticImage
import io.github.sceneview.ar.arcore.semanticConfidenceImage
import io.github.sceneview.ar.arcore.semanticLabelFraction

ARSceneView(
    sessionConfiguration = { session, config ->
        // Capability gate — the on-device ML model ships only on a subset of Google Play
        // Services for AR devices. ARSceneView's internal resolveSemanticMode gate applies
        // the same fallback if you forget to test for support yourself.
        if (session.isSemanticModeSupported(Config.SemanticMode.ENABLED)) {
            config.semanticMode = Config.SemanticMode.ENABLED
        }
    },
    onSessionUpdated = { _, frame ->
        // Cheap GPU-backed query — answers "is there a lot of sky / road / terrain in view?"
        // without acquiring the per-pixel raster.
        val groundFraction = frame.semanticLabelFraction(SemanticLabel.TERRAIN)
        if (groundFraction > 0.3f) { /* enough ground in view to place a model */ }

        // Per-pixel raster (R8, label ordinal per pixel, UNLABELED = 0 … WATER = 11 —
        // decode with `SemanticLabel.values()[byte.toInt() and 0xFF]`).
        // Caller-owned Image — close in `use { }` or ARCore will throw ResourceExhausted
        // after 2-3 leaked frames. Returns null while semantics are warming up.
        frame.semanticImage()?.use { image -> /* walk image.planes[0].buffer */ }

        // Per-pixel confidence (R8, 0..255). Same lifecycle as semanticImage().
        frame.semanticConfidenceImage()?.use { image -> /* filter low-confidence pixels */ }
    },
)
```

**Outdoor only.** The model has no indoor training data — pointing at a living room returns
mostly `UNLABELED`. **Support-gated.** `Session.isSemanticModeSupported()` is the canonical
probe; on unsupported devices `ARSceneView` silently downgrades to `DISABLED` rather than
throwing. **`semanticLabelFraction` returns 0f** when semantics are disabled or not yet
available — making "place on TERRAIN" rules naturally wait for the first usable frame.

**Visualizing the segmentation (#1868).** To render the per-pixel labels as a tinted overlay
instead of just reading them, use the built-in `semantics_overlay.filamat` material. Upload the
`semanticImage()` R8 raster into a Filament `R8` `Texture`, then paint a quad with the overlay
material instance — the shader maps each of the 12 label ordinals to a fixed color (`UNLABELED`,
ordinal `0`, stays transparent):

```kotlin
import io.github.sceneview.material.setSemanticsOpacity

// `opacity` blends camera (0f) ↔ semantic overlay (1f); re-upload the texture each frame.
val overlay = materialLoader.createSemanticsOverlayInstance(semanticTexture, opacity = 0.6f)
overlay.setSemanticsOpacity(blendSlider)   // MaterialInstance.setSemanticsTexture also exists
```

Each class then shows its documented sRGB color, so a legend built from those colors matches it, provided the instance is carried by a node of the `Scene`/`ARScene` (e.g. `PlaneNode(materialInstance = overlay)`): the node sets the inverse of that view's tone mapper.

The label texture is sampled at the nearest texel, clamped at the edges, by default
(`setSemanticsTexture(texture, sampler = …)`). A texel is a class number, not a color: never
filter it, or every boundary between two classes is painted with the classes numbered between.

Sample: `ARSceneSemanticsDemo` (Android demo registry id `ar-scene-semantics`) — a camera ↔
semantic blend slider over the overlay material, plus the top-3 label HUD.

### People Occlusion — virtual content hides behind real people (#1761)

`ARCameraStream.isPersonOcclusionEnabled = true` occludes virtual objects behind **real
people** using the Scene Semantics `PERSON`-class segmentation mask — the flagship
cross-ecosystem AR effect (ARKit `ARFrame.segmentationBuffer`, AR Foundation
`AROcclusionManager`, Niantic Lightship). When a real person walks in front of a placed
virtual object, the object is correctly hidden.

Enabling it selects the `camera_stream_person_occlusion.filamat` camera material — a strict
superset of the depth-occlusion material: it keeps the depth path (static real-world geometry
still occludes) and additionally pushes the camera fragment to the near clip plane wherever
the per-frame `PERSON` mask is set. People occlusion therefore **implies depth occlusion**.

```kotlin
import com.google.ar.core.Config
import io.github.sceneview.ar.createARCameraStream
import io.github.sceneview.ar.rememberARCameraStream

ARSceneView(
    sessionConfiguration = { session, config ->
        // People occlusion is driven by Scene Semantics — enable it (support-gated).
        if (session.isSemanticModeSupported(Config.SemanticMode.ENABLED)) {
            config.semanticMode = Config.SemanticMode.ENABLED
        }
        // Keep depth on so static geometry still occludes (the people material needs it).
        if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
            config.depthMode = Config.DepthMode.AUTOMATIC
        }
    },
    cameraStream = rememberARCameraStream(materialLoader = materialLoader, creator = {
        createARCameraStream(materialLoader).apply { isPersonOcclusionEnabled = true }
    }),
)
// Imperative toggle also works: cameraStream.isPersonOcclusionEnabled = true
```

**Requirements & honest limits.** Requires `Config.SemanticMode.ENABLED` — SceneView does NOT
auto-enable it. Scene Semantics is ARCore's only segmentation surface and carries real limits:
**outdoor scenes only** (the on-device model has no indoor training data; devices without the
model silently no-op), **coarse resolution** (the mask is typically 256×144, so the cutout
edge is blockier than ARKit's dedicated person model), and a **frame or two of latency** on
fast motion. For a hard cutout against authored geometry use `createOcclusionInstance()`
instead.

Sample: `ARPeopleOcclusionDemo` (Android demo registry id `ar-people-occlusion`) — place a
model, walk a person in front of it; a HUD shows the live `PERSON`-pixel fraction.

### Occluder meshes — content dug into the real ground or cut into a wall

An occluder mesh is geometry you model yourself with `materialLoader.createOcclusionInstance()`
— not the real-world mesh ARKit reconstructs for its occlusion. It writes depth and no color.
In AR, set `ARCameraStream.isOccluderMeshEnabled = true` so the camera feed is drawn **first**:
the mesh then shows the camera image through it and hides only the virtual content behind it.
Without the flag the feed is drawn last, at the far plane, and the mesh leaves a black hole.

For content below the ground (a pool, a pit, a trench), wrap it in an open-topped **hull**
just outside its walls. Every line of sight that enters the ground outside the opening meets
the hull first, so the real ground stays on screen there; through the opening, the content
shows.

```kotlin
import io.github.sceneview.ar.camera.ARCameraStream

val cameraStream = rememberARCameraStream(materialLoader) {
    createARCameraStream(materialLoader).apply { isOccluderMeshEnabled = true }
}
val occluder = remember(materialLoader) { materialLoader.createOcclusionInstance() }
// In the ARSceneView content, under the same anchor as the dug-in content:
MeshNode(
    primitiveType = RenderableManager.PrimitiveType.TRIANGLES,
    vertexBuffer = hull.vertexBuffer, indexBuffer = hull.indexBuffer,
    materialInstance = occluder,
    apply = {
        setPriority(ARCameraStream.OCCLUDER_PRIORITY) // after the feed, before the content
        isTouchable = false                           // taps reach the ground behind it
    },
)
```

Leave `isDepthOcclusionEnabled` off for content below the ground: ARCore's depth is the ground
surface, which is in front of everything dug under it, so it would hide the content. Depth and
people occlusion already draw the feed first, so the flag changes nothing while either is on.
Cost: one full-screen overdraw. Pair it with `allowsScaling = false` (see *Automatic
placement*) when the size is the point.

Sample: `ARPoolDemo` (Android demo registry id `ar-pool`) — an in-ground pool at real size,
dug into the lawn.

### AugmentedImageNode — image tracking
```kotlin
@Composable fun AugmentedImageNode(
    augmentedImage: AugmentedImage,
    applyImageScale: Boolean = false,
    visibleTrackingMethods: Set<TrackingMethod> = setOf(TrackingMethod.FULL_TRACKING, TrackingMethod.LAST_KNOWN_POSE),
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onTrackingMethodChanged: ((TrackingMethod) -> Unit)? = null,
    onUpdated: ((AugmentedImage) -> Unit)? = null,
    apply: AugmentedImageNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### RuntimeAugmentedImageDatabase — register reference images on-device at runtime
```kotlin
// Grows an AugmentedImageDatabase at runtime — no pre-bundled `arcoreimg` database needed.
@Composable fun rememberRuntimeAugmentedImageDatabase(): RuntimeAugmentedImageDatabase

class RuntimeAugmentedImageDatabase {
    val size: Int
    val imageNames: List<String>
    fun bind(session: Session)                          // call from onSessionCreated
    fun unbind()                                        // call from onSessionPaused/teardown
    fun applyTo(config: Config, session: Session)       // MAIN thread — call from sessionConfiguration
    suspend fun addImage(name: String, bitmap: Bitmap,  // bitmap must be ARGB_8888
                         widthInMeters: Float? = null): AddImageResult
    suspend fun clear()
}
// addImage runs ARCore feature extraction off the main thread, then re-applies the session
// config ON the main thread itself. Returns a typed result:
sealed class AddImageResult { object Added; object LowQuality; data class Error(val cause: Throwable) }

// Grab the live AR camera frame as an upright ARGB_8888 bitmap (run OFF the main thread):
fun Frame.captureCameraBitmap(jpegQuality: Int = 90): Bitmap?
fun Image.toArgbBitmap(rotationDegrees: Int = 0, jpegQuality: Int = 90): Bitmap?
```
Usage — capture a photo on-device and start tracking it (closes #1553):
```kotlin
val runtimeDb = rememberRuntimeAugmentedImageDatabase()
var latestFrame: Frame? = null
ARSceneView(
    sessionConfiguration = { session, config -> runtimeDb.applyTo(config, session) },
    onSessionCreated = { runtimeDb.bind(it) },
    onSessionUpdated = { _, frame -> latestFrame = frame }
) { /* AugmentedImageNode per detected image */ }
// From a "Capture" button:
scope.launch {
    val photo = withContext(Dispatchers.Default) { latestFrame?.captureCameraBitmap() }
    when (runtimeDb.addImage("snapshot", photo!!)) {
        is AddImageResult.Added      -> { /* now tracked */ }
        is AddImageResult.LowQuality -> { /* show retry hint — textured, high-contrast scene needed */ }
        is AddImageResult.Error      -> { /* show error */ }
    }
}
```
Sample: `ARImageDemo` (Android demo registry id `ar-image`) — "Capture this view" button.

### AugmentedFaceNode — face mesh
```kotlin
@Composable fun AugmentedFaceNode(
    augmentedFace: AugmentedFace,
    meshMaterialInstance: MaterialInstance? = null,
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((AugmentedFace) -> Unit)? = null,
    apply: AugmentedFaceNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Body tracking — BodyPose + Joint (image-space, MediaPipe Pose) (#1763)
ARCore has **no native body-tracking API** (unlike ARKit's `ARBodyTrackingConfiguration`
+ `BodyTrackedEntity`). SceneView's Android body-tracking path feeds the AR CPU camera
image to Google's on-device **MediaPipe Pose Landmarker** and exposes the result through
two renderer-agnostic value types in `io.github.sceneview.ar.body`:

```kotlin notest type-shape listing — mirrors the shipped io.github.sceneview.ar.body types (RawLandmark is nested in the real BodyPose)
// 17 ARKit-parity joint names (ARSkeleton.JointName upper tier) — reads the same on
// Android and SceneViewSwift. ROOT/SPINE/NECK are synthesised midpoints.
enum class Joint { ROOT, SPINE, NECK, HEAD,
    LEFT_SHOULDER, LEFT_ELBOW, LEFT_HAND, RIGHT_SHOULDER, RIGHT_ELBOW, RIGHT_HAND,
    LEFT_HIP, LEFT_KNEE, LEFT_FOOT, RIGHT_HIP, RIGHT_KNEE, RIGHT_FOOT }

// One detected pose. x/y are normalised [0,1] in IMAGE space; z is a RELATIVE depth.
data class BodyPose(val landmarks: Map<Joint, BodyLandmark>) {
    val isTracked: Boolean
    operator fun get(joint: Joint): BodyLandmark?
    companion object {
        fun fromMediaPipeLandmarks(landmarks: List<RawLandmark>?): BodyPose
    }
}
data class BodyLandmark(val joint: Joint, val x: Float, val y: Float, val z: Float,
                        val inFrameLikelihood: Float)

// Bone topology for drawing a skeleton overlay.
val SKELETON_BONES: List<Pair<Joint, Joint>>
```

**⚠️ Parity caveat — read before relying on this.** This is **image-space** tracking, not
ARKit's world-anchored 3D skeleton. `x`/`y` are normalized pixel coordinates and `z` is a
relative depth with no absolute scale or AR-world anchoring. It is ideal for 2D skeleton
overlays, fitness/gesture detection and on-screen AR filters, but is **not** a drop-in
replacement for `BodyTrackedEntity` — you cannot reliably weld a 3D model to a limb in
world space from MediaPipe landmarks. The MediaPipe runtime + `.task` model are a
**sample-only dependency**: the published `arsceneview` artifact carries only the
`BodyPose` / `Joint` value types, not `com.google.mediapipe`. See the `ar-body-tracker`
demo for the full camera-feed → `BodyPose` → skeleton-overlay pipeline.

### CloudAnchorNode — cross-device persistent anchors
```kotlin
@Composable fun CloudAnchorNode(
    anchor: Anchor,
    cloudAnchorId: String? = null,
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((Anchor?) -> Unit)? = null,
    onHosted: ((cloudAnchorId: String?, state: Anchor.CloudAnchorState) -> Unit)? = null,
    apply: CloudAnchorNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// Imperative host call with explicit ttl (1..365 days, ARCore persistence limit):
cloudAnchorNode.host(session, ttlDays = 7) { cloudAnchorId, state ->
    if (cloudAnchorId != null && !state.isError) {
        // Persist the ID locally so we can re-resolve across launches:
        registry.add(CloudAnchorEntry(
            name = "Living room marker",
            cloudAnchorId = cloudAnchorId,
            hostedAtEpochMs = System.currentTimeMillis(),
            ttlDays = 7
        ))
    }
}

// host / resolve return the underlying ARCore Future — cancel pending requests on dispose
// to avoid running the network round-trip (and accruing Google Cloud billing) after the
// user has navigated away. (#1768)
val future: HostCloudAnchorFuture = cloudAnchorNode.host(session, ttlDays = 1)
DisposableEffect(cloudAnchorNode) { onDispose { future.cancel() } }

val resolveFuture: ResolveCloudAnchorFuture = CloudAnchorNode.resolve(
    engine, session, cloudAnchorId
) { state, node -> /* ... */ }
DisposableEffect(cloudAnchorId) { onDispose { resolveFuture.cancel() } }
```

**Persistence — `ttlDays`.** `CloudAnchorNode.host(session, ttlDays = 1)` accepts any value in `CloudAnchorNode.TTL_DAYS_RANGE` (= `1..365`, inclusive). Values outside this range throw `IllegalArgumentException`. Pick a short ttl for ephemeral collaborative sessions, a longer one (e.g. 7..30) for "leave behind" multi-day experiences.

**Privacy disclosure (required).** ARCore Cloud Anchors upload feature points from the user's surroundings to Google. Surface a clear in-app disclosure and link to the ARCore data policy (https://developers.google.com/ar/data-privacy) before hosting.

**Cross-platform:** iOS ships the **Future + cancel-on-dispose lifecycle** as `SceneViewSwift.CloudAnchorNode.host(ttlDays:completion:operation:)` / `.resolve(cloudAnchorId:completion:operation:)`, each returning a cancelable `CloudAnchorFuture` — cancel it from SwiftUI `.onDisappear` (the analog of Android's `DisposableEffect { onDispose { future.cancel() } }`), #1859. To keep the core library dependency-free, the actual `GARSession.hostCloudAnchor` round-trip (Google's `arcore-ios-sdk` Swift Package) is supplied by the app through the `operation` closure; `CloudAnchorFuture` owns only the portable, single-fire cancellation gate (never fires after `cancel()`/dealloc). See [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/main/docs/docs/cheatsheet-ios.md) (#1813). Web has no Cloud Anchor runtime.

### CloudAnchorRegistry — local persistence helper for hosted Cloud Anchor IDs

The library does NOT manage Cloud Anchor lifetime — that lives server-side on Google's ARCore API. But apps that host long-ttl anchors typically want a small client-side index keyed by a user-meaningful name so the IDs can be passed back to `CloudAnchorNode.resolve(...)` on the next launch. `CloudAnchorRegistry` is exactly that helper.

```kotlin
data class CloudAnchorEntry(
    val name: String,
    val cloudAnchorId: String,
    val hostedAtEpochMs: Long,
    val ttlDays: Int                       // validated against 1..365 at construction
) {
    fun isExpired(now: Long = System.currentTimeMillis()): Boolean
    val expiresAtEpochMs: Long
}
```

```kotlin
interface CloudAnchorRegistry {
    fun add(entry: CloudAnchorEntry)        // insert or replace by name
    fun remove(name: String): Boolean
    fun get(name: String): CloudAnchorEntry?
    fun list(): List<CloudAnchorEntry>
    fun clear()
    fun purgeExpired(now: Long = System.currentTimeMillis()): Int
}
```

Default implementation — SharedPreferences-backed, non-blocking writes (`apply()`):

```kotlin notest type-shape listing — the real class implements every CloudAnchorRegistry member and the secondary constructor delegates internally
class SharedPreferencesCloudAnchorRegistry(
    prefs: SharedPreferences
) : CloudAnchorRegistry {
    constructor(context: Context, prefsName: String = "sceneview_cloud_anchors")
}
```

**Re-resolve across launches:**
```kotlin
val registry = SharedPreferencesCloudAnchorRegistry(context)
registry.list().filterNot { it.isExpired() }.forEach { entry ->
    CloudAnchorNode.resolve(engine, session, entry.cloudAnchorId) { state, node -> /* attach */ }
}
```

Threading: safe to call from the main thread — `SharedPreferences.edit().apply()` is non-blocking.

### Collaborative AR — multi-user sessions (`io.github.sceneview.ar.collaborative`)

Two or more devices see the **same** anchored content and each other's live camera poses.

**ARCore reality check.** ARCore has NO `collaborationData` / `ParticipantManager` (unlike ARKit's `ARSession.collaborationData`). Its entire shared-AR story is Cloud Anchors. SceneView's collaborative layer is therefore built on the two pieces that DO exist: a shared coordinate frame via the existing `CloudAnchorNode` (one device hosts, every other resolves the same id), plus a **pluggable transport** relaying app state. SceneView does NOT pick a networking stack — it ships the interface plus an in-process reference impl.

```kotlin
// Pluggable network layer — app supplies one, or uses the loopback reference impl.
interface CollaborativeTransport {
    val localPeerId: String
    val peers: StateFlow<Set<String>>                 // remote peers, never includes self
    fun send(message: ByteArray)                      // non-blocking — may be called from the render loop
    fun incoming(handler: (peerId: String, ByteArray) -> Unit): AutoCloseable
    fun close()
}
```

```kotlin
// In-process reference transport — always available, no networking, no permissions.
// Perfect for unit tests + single-device demos. Swap for Nearby Connections /
// Firebase / WebRTC in production.
val hub = LoopbackCollaborativeTransport.LoopbackHub()
val transport = hub.join("my-peer-id")               // join one per simulated device

// Orchestrator over CloudAnchorNode + the transport. Mirrors RerunBridge:
// supervisor IO scope, non-blocking outbox, lifecycle-bound remember* helper.
@Composable fun rememberCollaborativeSession(
    transport: CollaborativeTransport,
    displayName: String = transport.localPeerId,
    poseRateHz: Int = 10,                             // camera-pose broadcast rate
    closeTransportOnDispose: Boolean = true
): CollaborativeSession

class CollaborativeSession {
    val participants: List<Participant>               // Compose-observable, remote peers only
    val placedNodes: List<PlacedNode>                 // every peer's placed objects, shared-anchor space
    val sharedAnchorNode: CloudAnchorNode?            // the shared coordinate frame
    val sharedCloudAnchorId: String?

    fun start()
    fun stop()
    fun host(session: Session, anchor: Anchor, engine: Engine,
             ttlDays: Int = 1, name: String = "session",
             onHosted: ((cloudAnchorId: String?, success: Boolean) -> Unit)? = null)
    fun resolve(engine: Engine, session: Session, cloudAnchorId: String,
                onResolved: ((node: CloudAnchorNode?) -> Unit)? = null)
    fun onFrame(frame: Frame)                         // call from onSessionUpdated — broadcasts camera pose
    fun broadcastLocalPose(relativePose: Pose)        // same rate limit as onFrame — for non-ARCore hosts
    fun placeNode(nodeKey: String, modelKey: String,
                  translation: FloatArray, quaternion: FloatArray,
                  scale: FloatArray = floatArrayOf(1f, 1f, 1f))
    fun removeNode(nodeKey: String)                   // removes it on every peer; no-op if the key is not placed
}
```

**Usage** — one device hosts the shared anchor, the rest resolve it; every device broadcasts its camera pose each frame and mirrors `placedNodes`:

```kotlin
@Composable
fun MultiplayerARScreen() {
    val transport = remember { LoopbackCollaborativeTransport.LoopbackHub().join("me") }
    val session = rememberCollaborativeSession(transport, displayName = "Alice")
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        onSessionUpdated = { _, frame -> session.onFrame(frame) },
    ) {
        // Parent collaborative content to session.sharedAnchorNode (the shared
        // Cloud Anchor) and reconcile your scene against session.placedNodes
        // and session.participants every frame.
    }
}
```

- **Wire format** — `CollaborativeWireFormat`: JSON-lines (`hello` / `anchor` / `pose` / `node` / `remove` / `bye`), pure Kotlin, zero new runtime deps, fully unit-tested. A `node` line ends with a `clock` counter and a `remove` line carries one. Peers on 4.53.0 and older interoperate both ways: they ignore `clock`, drop `remove` lines as an unknown type, and their `node` lines, which have no `clock`, are applied in arrival order. All transforms are in the shared anchor's local space so they are comparable across devices.
- **Conflict policy** — a node key holds one `PlacedNode`, the last write to that key, and "last" is the same on every current-version device: each `placeNode` / `removeNode` carries a per-key counter, set above every counter the writer has seen for that key and never below its wall clock in milliseconds, and equal counters are settled by the greater peer id. A remote counter more than 24 hours ahead of both the receiver's clock and the current key version is rejected, so an untrusted `Long.MAX_VALUE` cannot lock the key. Two peers writing the *same* key at the same moment end on the same node whatever order the lines arrive in. `placeNode` on an existing key moves that node, including one a peer placed. `removeNode(nodeKey)` removes a node on every peer, whoever placed it: a placement written before the removal and delivered after it does not bring the node back, and a later `placeNode` places it again. Tombstones remain capped at `MAX_NODES`; evicted removals advance a constant-space `(counter, peer id)` high-water mark that blocks older late placements, at the cost of rejecting a genuinely old first placement for a different key after heavy removal churn (a current wall-clock write succeeds). Stale poses are dropped by epoch.
- **Join and restart lifecycle** — a peer joining late sees only writes made after it joined; existing anchors and nodes are not replayed, unchanged from earlier releases. Full late-join synchronization is tracked in [#4435](https://github.com/sceneview/sceneview/issues/4435). `start()` after `stop()` creates fresh participants, nodes, anchor state, queues, and coroutine scope while keeping the transport open. Pending Cloud Anchor host and resolve callbacks are bound to that runtime generation, so a completion from before `stop()` cannot change the restarted session. `stop()` destroys the shared anchor node and its children and resets `sharedAnchorNode` to `null`; resolved anchors are detached, while anchors supplied to `host()` remain caller-owned.
- **Threading** — `host`/`resolve`/`stop` are main-thread only (ARCore + Filament JNI). `onFrame`/`broadcastLocalPose`/`placeNode`/`removeNode` never block, so they are safe in the AR render callback. Camera poses are limited to `poseRateHz` for `onFrame` and `broadcastLocalPose` alike: the first goes out at once, then one per interval, and the newest pose held back is sent when the interval ends — the pose a device stops on always arrives (`poseRateHz = 0` sends every pose). A placement or removal, the anchor id and the hello are never dropped by a later line of another kind. All merge work runs on a supervisor IO scope, one message at a time, in arrival order.
- **Privacy** — the shared anchor is an ARCore Cloud Anchor; the same disclosure requirement as `CloudAnchorNode.host` applies (feature points uploaded to Google).

- **Production transport — `NearbyCollaborativeTransport`** (`io.github.sceneview.ar.collaborative`). A real peer-to-peer `CollaborativeTransport` backed by Google's Nearby Connections API — offline, same-room, no backend, no API keys. Uses the `P2P_CLUSTER` strategy (every device advertises *and* discovers, so N peers form one mesh) and frames messages as the same JSON-lines wire format. `LoopbackCollaborativeTransport` stays the unit-test / single-device transport; this is the cross-device one. Play Services Nearby is a `compileOnly` dependency of `arsceneview` (same pattern as `androidx.xr.arcore`) — an app that uses this class adds `implementation("com.google.android.gms:play-services-nearby:19.3.0")` itself, and must request the nearby-device runtime permissions (`NearbyCollaborativeTransport.REQUIRED_PERMISSIONS_API_31_PLUS` / `REQUIRED_PERMISSIONS_PRE_API_31`) before `start()`.

```kotlin
// After the nearby-device permissions are granted:
val transport = NearbyCollaborativeTransport(context, serviceId = "my.ar.app")
val session = CollaborativeSession(transport, displayName = "Alice")
transport.start()   // begin advertising + discovering
session.start()
// teardown: session.stop(); transport.close()
```

**Trust model & hardening:** by default the transport auto-accepts every device advertising the same `serviceId` (the id is broadcast in cleartext — a rendezvous key, not a secret). For a real trust boundary pass the optional `shouldAcceptConnection: (peerId, authenticationDigits) -> Boolean` constructor parameter and compare the digits out of band; returning `false` rejects the connection before any payload flows. Defense in depth is built in: inbound messages are bound to the *connection-bound* transport peer id (a body claiming another `peer` is dropped as spoofed; a second live connection claiming an already-connected peer id is rejected — but peer ids are self-advertised names, so real identity assurance still requires the digits comparison), `CollaborativeState` rosters are capped (`MAX_PARTICIPANTS` = 64, `MAX_NODES` = 1024, overridable via its constructor), and `PlacedNode.modelKey` arrives from an untrusted peer — validate it against an allow-list, never use it directly in an asset path.

**Cross-platform:** Android-only today. The `CollaborativeTransport` abstraction maps cleanly onto RealityKit's `MultipeerConnectivityService` on iOS — the interface shape is kept cross-platform-friendly. The Collaborative mode of the `ar-cloud-anchor` sample demo (the retired `ar-collaborative` deep link opens it) proves the full sync end-to-end on one device via the loopback transport.

### TrackableNode — generic trackable
```kotlin
@Composable fun <T : Trackable> TrackableNode(
    trackable: T,
    visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((T) -> Unit)? = null,
    apply: TrackableNode<T>.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### PlaneNode — detected plane + lifecycle (AR Foundation `ARPlaneManager` parity, #1774)

A node anchored to a detected ARCore `Plane`. It follows the plane's `centerPose` every frame so child content rides the plane as ARCore refines its extents. Pair it with `rememberDetectedPlanes` — the SceneView equivalent of AR Foundation's `ARPlaneManager.planesChanged` — to declare one node per detected plane reactively, with no `frame.getUpdatedTrackables(Plane::class.java)` loop.

```kotlin
import io.github.sceneview.ar.node.PlaneNode  // the AR trackable node, not io.github.sceneview.node.PlaneNode

@Composable fun ARSceneScope.PlaneNode(
    plane: Plane,
    visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((Plane) -> Unit)? = null,
    apply: PlaneNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// ARPlaneManager.planesChanged equivalent — live State + add/update/remove callbacks.
@Composable fun rememberDetectedPlanes(
    session: Session?,
    onAdded: ((List<Plane>) -> Unit)? = null,
    onUpdated: ((List<Plane>) -> Unit)? = null,
    onRemoved: ((List<Plane>) -> Unit)? = null
): State<List<Plane>>
```

`rememberDetectedPlanes` re-reads `session.getAllTrackables(Plane::class.java)` each Compose frame (`withFrameNanos`, main thread), filters to `TrackingState.TRACKING`, and fires the three callbacks on every change. A plane subsumed into a larger coplanar one (`Plane.subsumedBy`) naturally surfaces through `onRemoved`.

```kotlin
var detectedCount by remember { mutableStateOf(0) }
val markerMat = remember(materialLoader) { materialLoader.createColorInstance(Color.Cyan) }
ARSceneView(onSessionCreated = { arSession = it }) {
    val planes by rememberDetectedPlanes(
        session = arSession,
        onAdded = { added -> detectedCount += added.size }
    )
    planes.forEach { plane ->
        PlaneNode(plane = plane) {
            CubeNode(size = Size(0.08f), materialInstance = markerMat)
        }
    }
}
```

`PlaneNode` exposes `type` (`Plane.Type`), `extentX`, `extentZ`. Its visibility also requires
`subsumedBy == null`, even if ARCore has not changed its tracking state yet; setting
`isVisible = true` cannot resurrect a subsumed plane. Demo: `samples/android-demo/.../ARPlaneNodeDemo.kt`.

### `Frame.hasUpdatedTrackable` — did ARCore refine *this* trackable this frame?

```kotlin notest function-signature reference notation, not statements — an `inline`/`reified` declaration cannot be emitted as a local function
inline fun <reified T : Trackable> Frame.hasUpdatedTrackable(trackable: T): Boolean
```

Membership works because `TrackableBase` overrides `equals`/`hashCode` on the native handle — ARCore
hands out a **fresh** wrapper per frame, so reference identity would always be false.

**One trackable per frame, not a loop.** Every call re-acquires the whole updated set from ARCore and
builds a fresh Java wrapper per trackable, each of which overrides `finalize()` to release its native
reference. Calling it once per plane inside `onSessionUpdated` turns 8 planes at 60 fps into ~3 800
finalizable objects a second. Hoist the collection instead:

```kotlin
val planes: List<Plane> = TODO()

// ✅ one acquisition per frame, then a cheap set lookup per plane
val updated = frame.getUpdatedPlanes()
val refreshed = planes.filter { it in updated }

// ❌ the same answer, but one full acquisition per plane per frame
val refreshedSlowly = planes.filter { frame.hasUpdatedTrackable(it) }
```

### Geospatial accessors — `rememberCameraGeospatialPose`, `rememberEarthState`, `awaitVpsAvailability`

Composable State + suspend helpers around ARCore's Geospatial API (#1769). Lets apps read the live device lat/lng/altitude, observe the `Earth.EarthState`, and gate Terrain anchor placement on actual VPS coverage — all from regular Compose code.

```kotlin
// Camera lat/lng/altitude — re-read each frame, null until Earth is TRACKING.
@Composable fun rememberCameraGeospatialPose(session: Session?): State<GeospatialPose?>

// Snapshot every field of a GeospatialPose into a data class (the raw GeospatialPose handle
// becomes invalid as soon as the next frame advances — snapshot to retain).
data class GeospatialPoseSnapshot(
    val latitude: Double, val longitude: Double, val altitude: Double,
    val heading: Double,
    val horizontalAccuracy: Double, val verticalAccuracy: Double,
    val orientationYawAccuracy: Double
)
fun GeospatialPose.snapshot(): GeospatialPoseSnapshot

// EarthState as Compose State — react in UI to ERROR_NOT_AUTHORIZED (missing Cloud key),
// ERROR_RESOURCE_EXHAUSTED (out of quota), ERROR_APK_VERSION_TOO_OLD, etc.
@Composable fun rememberEarthState(session: Session?): State<Earth.EarthState?>

// VPS availability — single Cloud round-trip, surfaces "is Terrain anchor placement viable
// at this lat/lng" so apps don't fire ResolveAnchorOnTerrainFuture into the void.
suspend fun Session.awaitVpsAvailability(latitude: Double, longitude: Double): VpsAvailability
```

```kotlin
ARSceneView(
    sessionConfiguration = { _, config ->
        config.geospatialMode = Config.GeospatialMode.ENABLED
    },
    onSessionCreated = { arSession = it },
) {
    val pose by rememberCameraGeospatialPose(arSession)
    val state by rememberEarthState(arSession)

    LaunchedEffect(arSession) {
        val available = arSession?.awaitVpsAvailability(48.8584, 2.2945)
        if (available == VpsAvailability.AVAILABLE) {
            // place Terrain anchor at the Eiffel Tower
        }
    }
}
```

Requires `Config.GeospatialMode.ENABLED`, the ARCore Cloud API key + `ACCESS_FINE_LOCATION` permission documented in the API key warning above. `rememberCameraGeospatialPose` returns `null` until ARCore acquires a GPS lock (the EarthState transitions to `ENABLED` *and* `Earth.trackingState` reaches `TRACKING`); `rememberEarthState` surfaces every error code so the UI can show the right "missing Cloud key" / "out of quota" / "APK too old" message rather than a generic spinner.

### TerrainAnchorNode — Geospatial anchor pinned to ground at lat/lng

**Async resolve, then a composable.** Pin a node to Google's outdoor terrain at any GPS coordinate. No plane detection required — works wherever VPS / Street View has coverage. `TerrainAnchorNode.resolve(engine, session, …)` calls Google Cloud and **every call is a billed request**: start it once (never once per frame from `onSessionUpdated`), keep the returned future in remembered state, cancel it on dispose, and destroy a node that resolves after the screen was left.

```kotlin
import android.os.Handler
import android.os.Looper
import io.github.sceneview.ar.node.TerrainAnchorNode

// engine = rememberEngine(), modelLoader = rememberModelLoader(engine), as everywhere above.
val signpost = rememberModelInstance(modelLoader, "models/signpost.glb")
val mainHandler = remember { Handler(Looper.getMainLooper()) }
var anchorNode by remember { mutableStateOf<TerrainAnchorNode?>(null) }
// The request state is remembered: it is what stops a second resolve() from starting.
var request by remember { mutableStateOf<ResolveAnchorOnTerrainFuture?>(null) }
var screenActive by remember { mutableStateOf(true) }

DisposableEffect(Unit) {
    onDispose {
        screenActive = false
        request?.cancel() // a pending resolve stops billing (#1768)
    }
}

ARSceneView(
    engine = engine,
    modelLoader = modelLoader,
    sessionConfiguration = { _, config -> config.geospatialMode = Config.GeospatialMode.ENABLED },
    onSessionUpdated = { session, _ ->
        val earth = session.earth
        if (request == null && earth != null && earth.trackingState == TrackingState.TRACKING) {
            request = TerrainAnchorNode.resolve(
                engine = engine,
                session = session,            // resolve reads session.earth itself
                latitude = 48.8584,           // Eiffel Tower
                longitude = 2.2945,
                altitudeAboveTerrain = 1.5,   // metres above terrain (0 = on the ground)
                // East-up-south rotation. Identity = the model faces north (fine for a
                // signpost). To face the user: earth.getGeospatialPose(pose).eastUpSouthQuaternion.
                eusQuaternion = Quaternion(),
            ) { state, resolved ->
                // Not guaranteed to run on the main thread: hop before touching state.
                mainHandler.post {
                    if (screenActive && state == TerrainAnchorState.SUCCESS && resolved != null) {
                        anchorNode = resolved
                    } else {
                        resolved?.destroy() // resolved after the screen was left: never add it
                    }
                }
            }
        }
    },
) {
    anchorNode?.let { anchor ->
        // The composable owns the node from here: destroyed (anchor detached) on dispose.
        TerrainAnchorNode(node = anchor) {
            signpost?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
        }
    }
}
```

To resolve again (new coordinates, a "Clear" button): cancel `request`, then set `request` and `anchorNode` back to `null`.

Requires:
- `Config.GeospatialMode.ENABLED`
- ARCore Cloud API key (see API key warning above)
- `ACCESS_FINE_LOCATION` permission
- Internet connection (resolve calls Google Cloud)
- Outdoor environment with VPS / Street View coverage

100-anchor cap per session (Terrain + Rooftop combined). Demo: `samples/android-demo/.../ARGeospatialAnchorsDemo.kt` (Terrain and Rooftop, with a request generation so a late callback after "Clear" destroys its node).

### RooftopAnchorNode — Geospatial anchor pinned to a building rooftop

Same pattern as `TerrainAnchorNode` above — resolve once, remembered future, cancel on dispose, main-thread hop, destroy a late node — but the altitude is interpreted relative to the rooftop of the building at the given lat/lng (or the terrain if no building is detected). Only the call and the types differ:

```kotlin
import android.os.Handler
import android.os.Looper
import io.github.sceneview.ar.node.RooftopAnchorNode

val mainHandler = remember { Handler(Looper.getMainLooper()) }
var anchorNode by remember { mutableStateOf<RooftopAnchorNode?>(null) }
var request by remember { mutableStateOf<ResolveAnchorOnRooftopFuture?>(null) }
var screenActive by remember { mutableStateOf(true) }
DisposableEffect(Unit) {
    onDispose {
        screenActive = false
        request?.cancel()
    }
}

ARSceneView(
    engine = engine,
    sessionConfiguration = { _, config -> config.geospatialMode = Config.GeospatialMode.ENABLED },
    onSessionUpdated = { session, _ ->
        val earth = session.earth
        if (request == null && earth != null && earth.trackingState == TrackingState.TRACKING) {
            request = RooftopAnchorNode.resolve(
                engine = engine,
                session = session,
                latitude = 48.8738,           // Arc de Triomphe
                longitude = 2.2950,
                altitudeAboveRooftop = 0.0,
                eusQuaternion = Quaternion(),
            ) { state, resolved ->
                mainHandler.post {
                    if (screenActive && state == RooftopAnchorState.SUCCESS && resolved != null) {
                        anchorNode = resolved
                    } else {
                        resolved?.destroy()
                    }
                }
            }
        }
    },
) {
    anchorNode?.let { anchor ->
        RooftopAnchorNode(node = anchor) {
            ModelNode(modelInstance = modelInstance, scaleToUnits = 1f)
        }
    }
}
```

Same requirements as `TerrainAnchorNode`. Demo: `samples/android-demo/.../ARGeospatialAnchorsDemo.kt`.

### StreetscapeGeometryNode — building / terrain mesh (filtered)

Renders an ARCore Geospatial **Streetscape Geometry** mesh — full polygonal buildings and terrain meshes that the device's tracker reconstructs around the user. Requires `Config.GeospatialMode.ENABLED` + `Config.StreetscapeGeometryMode.ENABLED` and the same Cloud API key + location permission as `TerrainAnchorNode` (see the API key warning above).

```kotlin
@Composable fun StreetscapeGeometryNode(
    streetscapeGeometry: StreetscapeGeometry,
    types: Set<StreetscapeGeometry.Type> = setOf(StreetscapeGeometry.Type.BUILDING, StreetscapeGeometry.Type.TERRAIN),  // #1772
    minQuality: StreetscapeGeometry.Quality = StreetscapeGeometry.Quality.NONE,  // NONE < BUILDING_LOD_1 < BUILDING_LOD_2 (#1772)
    meshMaterialInstance: MaterialInstance? = null,
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((StreetscapeGeometry) -> Unit)? = null,
    apply: StreetscapeGeometryNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Pass `types = setOf(StreetscapeGeometry.Type.BUILDING)` to drop the (often noisy) ground terrain in dense urban scenes. Pass `minQuality = StreetscapeGeometry.Quality.BUILDING_LOD_2` to render only the higher-LOD buildings and save a frame-rate cliff on low-end devices. The filter is a no-op early-return on the composable side, so unmatched geometries never allocate Filament buffers.

`StreetscapeGeometryNode.meshNode` is `MeshNode?`: it is `null` while ARCore reports an empty mesh, and it is replaced when the geometry's vertex or index count changes. Use `meshNode?.` and style the mesh through `meshMaterialInstance` (re-applied on every rebuild), not by mutating `meshNode` (#4260).

```kotlin
onSessionUpdated = { _, frame ->
    geometries = frame.getUpdatedTrackables(StreetscapeGeometry::class.java).toList()
}

ARSceneView(...) {
    geometries.forEach { geo ->
        StreetscapeGeometryNode(
            streetscapeGeometry = geo,
            types = setOf(StreetscapeGeometry.Type.BUILDING),
            minQuality = StreetscapeGeometry.Quality.BUILDING_LOD_2,
            meshMaterialInstance = buildingMat
        )
    }
}
```

Demo: the **Streetscape** mode of the `ar-geospatial-anchors` card (`samples/android-demo/.../ARSceneGeometryDemo.kt`), with its "Colour buildings & terrain" switch off. Setup guide (Cloud project + API key): `samples/android-demo/ARCORE_CLOUD_SETUP.md`.

### SceneMeshNode — classified building / terrain mesh (ARKit ARMeshAnchor parity)

A `StreetscapeGeometryNode` subclass that exposes a unified `MeshClassification` enum for every face of the underlying mesh, providing ARKit `ARMeshAnchor` parity on Android. On ARCore the label is coarse (one classification per geometry — `TERRAIN` or `BUILDING`); on ARKit it is per-face (fine-grained indoor labels). The `onClassifiedFace` callback uses the same per-face signature on both platforms so classification-driven rendering code compiles unchanged.

`MeshClassification` values: `FLOOR`, `WALL`, `CEILING`, `TABLE`, `SEAT`, `WINDOW`, `DOOR`, `TERRAIN`, `BUILDING`, `UNLABELED`.

```kotlin
@Composable fun SceneMeshNode(
    streetscapeGeometry: StreetscapeGeometry,
    types: Set<StreetscapeGeometry.Type> = setOf(StreetscapeGeometry.Type.BUILDING, StreetscapeGeometry.Type.TERRAIN),
    minQuality: StreetscapeGeometry.Quality = StreetscapeGeometry.Quality.NONE,
    meshMaterialInstance: MaterialInstance? = null,
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((StreetscapeGeometry) -> Unit)? = null,
    onClassifiedFace: ((faceIndex: Int, classification: MeshClassification) -> Unit)? = null,
    apply: SceneMeshNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Use `SceneMeshNode` instead of `StreetscapeGeometryNode` when you need per-face classification for color coding, physics layer masks, or audio-zone filters. Use `onClassifiedFace` to build a per-face map at construction time (called once, not every frame):

```kotlin
val classificationColors = mapOf(
    MeshClassification.TERRAIN to terrainMat,
    MeshClassification.BUILDING to buildingMat,
)

ARSceneView(...) {
    geometries.forEach { geo ->
        SceneMeshNode(
            streetscapeGeometry = geo,
            meshMaterialInstance = classificationColors[geo.type.toMeshClassification()]
        )
    }
}
```

Demo: the **Streetscape** mode of the `ar-geospatial-anchors` card (`samples/android-demo/.../ARSceneGeometryDemo.kt`), with its "Colour buildings & terrain" switch on (the default). Turning the switch off renders the same trackables through the raw `StreetscapeGeometryNode`, so the two are one tap away from each other.

### Geospatial Depth — extend environment depth accuracy to ~65 m

Standard ARCore motion-stereo depth (`Config.DepthMode.AUTOMATIC`) is reliable to roughly **8 m**. When the session also has Geospatial enabled, ARCore **automatically** fuses motion depth with Streetscape Geometry + device sensors and extends accurate depth out to **~65 m** — essential for outdoor or large-scale AR (placing virtual signage on a far building façade, occluding a virtual character behind a distant wall, depth-aware hit-tests across a city block). This is the **Geospatial Depth** feature shipped in ARCore 1.54.

There is **no separate `Config.GeospatialDepthMode` knob** — the fusion is opt-in by enabling all three modes together:

```kotlin
ARSceneView(
    sessionConfiguration = { _, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC          // motion-stereo depth (always required)
        config.geospatialMode = Config.GeospatialMode.ENABLED   // unlocks the Geospatial fusion
        config.streetscapeGeometryMode = Config.StreetscapeGeometryMode.ENABLED  // far-field mesh source
    }
) { /* … */ }
```

Once the three modes are on **and** the Earth state has reached `TrackingState.TRACKING` with VPS coverage, every `Frame.acquireDepthImage16Bits()` call returns a depth image where pixels beyond ~8 m carry valid values out to ~65 m. **No API change** is required from app code — `ARCameraStream` depth occlusion, `Frame.hitTestDepth` (#1712), `DepthMeshNode` and `rememberDepthCollider` all benefit transparently from the extended range. Outside VPS-covered areas (no Streetscape geometry available), depth falls back to motion-stereo and the ~8 m cap re-applies.

Requirements:
- ARCore Cloud API key + `ACCESS_FINE_LOCATION` permission (same as the rest of the Geospatial API — see the API key warning above).
- Device with a back-facing camera config that supports `DepthMode` (most ARCore-supported devices since 2020).
- A VPS-covered location (city centers of supported regions: https://developers.google.com/ar/develop/geospatial).

See #1731.

---

## Jetpack XR Extensions (preview, Android XR only)

The `arsceneview` module provides opt-in `XrHandNode` and `XrFaceNode` helpers for data from **ARCore for Jetpack XR** (`androidx.xr.arcore`). The app supplies the Jetpack XR session and handles permissions and tracking loss. Mobile `ARSceneView` uses a separate ARCore session (`com.google.ar.core`).

**Preview.** The [mobile and Jetpack XR bridge](https://sceneview.dev/docs/recipes/android-mobile-jetpack-xr-bridge/) reuses a `SceneScope` function for phone 3D, phone AR and an experimental Filament preview at a mapped palm position. The preview has not been tested on a headset. See [#1738](https://github.com/sceneview/sceneview/issues/1738).

`arsceneview` declares the tracking dependency as `compileOnly`. Add it in the XR app module or variant that uses these helpers, matching `jetpackXrArCore` in `gradle/libs.versions.toml`:

```kotlin
dependencies {
    implementation("androidx.xr.arcore:arcore:1.1.0-alpha02")
}
```

### XrFeatures — classpath check

```kotlin
import android.content.Context
import io.github.sceneview.ar.xr.XrFeatures

fun hasXrRuntimeClasses(context: Context): Boolean = XrFeatures.isAvailable(context)
```

This checks whether the process can load `androidx.xr.runtime.Session`. A phone app bundling Compose for XR can also return `true`. Check device capabilities separately and use the tracking helpers only with the ARCore for Jetpack XR dependency and a valid session.

### XrHandNode — hand tracking

`XrHandNode` reads joint positions from an `androidx.xr.arcore.Hand` and updates one child node per `XrHandJoint`. The composable's content attaches to the hand root. For a particular joint, use `jointNode(joint)` on the imperative node or map the position as in the bridge recipe.

**Preview API.** Every `XrHandNode` symbol carries `@XrPreviewApi` (a `@RequiresOptIn` marker) because `androidx.xr.arcore` is pre-stable — opt in with `@OptIn(XrPreviewApi::class)`.

Declarative form (a `@Composable SceneScope` extension — usable inside `SceneView { }` / `ARSceneView { }`):

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.ar.xr.XrHandNode
import io.github.sceneview.ar.xr.XrHandedness
import io.github.sceneview.ar.xr.XrPreviewApi
import androidx.xr.arcore.Hand

@OptIn(XrPreviewApi::class)
@Composable
fun HandSkeleton(session: androidx.xr.runtime.Session) {
    SceneView {
        XrHandNode(hand = Hand.right(session), handedness = XrHandedness.RIGHT) {
            // Content here attaches to the hand root.
        }
    }
}
```

The composable calls `update()` in a `SideEffect` when it recomposes. The host must drive updates. For frame updates independent of recomposition, collect `Hand.state` on the main dispatcher and call `handNode.update()` on the imperative node.

**Threading:** `XrHandNode.update()` writes only Filament `Node` transforms (no JNI resource creation) but, like every node mutation, MUST run on the main thread. Drive it from a Compose effect on `Dispatchers.Main`.

**Pure joint math** (`XrHandSkeleton`) is JVM-testable and runtime-free: `XrHandSkeleton.BONES` (the bone topology), `boneLength`, `boneMidpoint`, `lerp`, `totalBoneLength`, `trackedJointCount`. The `XrHandJoint` / `XrHandedness` enums and `XrHandSkeleton` carry no `androidx.xr.arcore` dependency, so they are safe to use on a phone-only build.

The Hands mode of the `ar-xr` demo draws a static reference hand skeleton. It does not exercise live tracking.

### XrFaceNode — face tracking

`XrFaceNode` reads region positions from an `androidx.xr.arcore.Face`. It exposes one child node per named anchor region (`XrFaceRegion`: `CENTER`, `NOSE_TIP`, `FOREHEAD_LEFT`, `FOREHEAD_RIGHT`) whose transform follows the live pose: anchor glasses to `NOSE_TIP`, a hat above the forehead. Use `regionNode(region)` on the imperative node to access a specific child. Mesh data is optional: `XrFaceMeshData` carries the decoded dense mesh as flat arrays: `vertices` (`FloatArray`, XYZ), `normals` (`FloatArray?`, `null` when the frame has none) and `indices` (`IntArray`, triangles). The app creates its own renderable geometry on the main thread.

**Preview API.** Every `XrFaceNode` symbol carries `@XrPreviewApi` (a `@RequiresOptIn` marker) because `androidx.xr.arcore` is pre-stable — opt in with `@OptIn(XrPreviewApi::class)`.

Declarative form (a `@Composable SceneScope` extension — usable inside `SceneView { }` / `ARSceneView { }`):

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.ar.xr.XrFaceNode
import io.github.sceneview.ar.xr.XrPreviewApi
import androidx.xr.arcore.Face

@OptIn(XrPreviewApi::class)
@Composable
fun FaceOverlay(session: androidx.xr.runtime.Session) {
    SceneView {
        XrFaceNode(face = Face.getUserFace(session)) {
            // Content here attaches to the face root.
        }
    }
}
```

The composable calls `update()` in a `SideEffect` when it recomposes. The host must drive updates. For frame updates independent of recomposition, collect `Face.state` on the main dispatcher and call `faceNode.update()` on the imperative node.

**Threading:** `XrFaceNode.update()` writes only Filament `Node` transforms and decodes the mesh into plain arrays (no JNI resource creation) but, like every node mutation, MUST run on the main thread.

**Pure mesh math** (`XrFaceMesh`) is JVM-testable and runtime-free: `XrFaceMesh.isValid` (buffer-layout sanity check), `vertexAt`, `centroid`, `extent`, `regionDistance`, `lerp`, `trackedRegionCount`. The `XrFaceRegion` enum, `XrFaceMeshData` and `XrFaceMesh` carry no `androidx.xr.arcore` dependency, so they are safe on a phone-only build. The Face mode of the `ar-xr` demo draws a static reference face mesh. It does not exercise live tracking.

**Cross-platform parity:** hand tracking on visionOS is covered by `HandTrackingProvider` in `SceneViewSwift`, face mesh by `ARFaceTrackingConfiguration`; web covers WebXR `hand-tracking` under issue #1778. Updates to `docs/docs/cheatsheet-ios.md` mirror this section ([#1904](https://github.com/sceneview/sceneview/issues/1904)).

---

## Node Properties & Interaction

All composable node types share these properties (settable via `apply` block or the parameters):

```kotlin
// Transform
node.position = Position(x = 1f, y = 0f, z = -2f)  // meters
node.rotation = Rotation(x = 0f, y = 45f, z = 0f)   // degrees
node.scale    = Scale(x = 1f, y = 1f, z = 1f)
node.quaternion = Quaternion(...)
node.transform  = Transform(position, quaternion, scale)

// World-space transforms (read/write)
node.worldPosition, node.worldRotation, node.worldScale, node.worldQuaternion, node.worldTransform

// Visibility
node.isVisible = true       // also hides all children when false

// Interaction
node.isTouchable = true
node.isEditable = true      // pinch-scale, drag-move, two-finger-rotate
node.isPositionEditable = false   // requires isEditable = true
node.isRotationEditable = true    // requires isEditable = true
node.isScaleEditable = true       // requires isEditable = true
node.editableScaleRange = 0.1f..10.0f
node.scaleGestureSensitivity = 0.5f

// Smooth transform
node.isSmoothTransformEnabled = false
node.smoothTransformSpeed = 5.0f

// Hit testing
node.isHittable = true

// Naming
node.name = "myNode"

// Orientation
node.lookAt(targetWorldPosition, upDirection)
node.lookTowards(lookDirection, upDirection)

// Animation utilities (on any Node)
node.animatePositions(...)
node.animateRotations(...)
```

`rotation` and `worldRotation` use one Euler convention: degrees, ZYX order. Each getter reads
`toEulerAngles()` of `quaternion` / `worldQuaternion` and each setter writes
`Quaternion.fromEuler(value)`, so a node with no parent reads the same angles through both, and
`node.worldRotation = node.worldRotation` leaves it where it is. Y is the middle angle and stays
within ±90°: a 120° yaw reads `Rotation(180f, 60f, 180f)`, the same orientation. To read a heading,
compare orientations or interpolate, use `quaternion` / `worldQuaternion`.

Through 4.53.0 the `worldRotation` getter used another convention (YXZ, yaw sign negated, Y within
±180°): `rotation = Rotation(y = 30f)` read `worldRotation.y == -30f`. Code that negated
`worldRotation.y` to compensate must drop the negation.

### Editable nodes — Sceneform `TransformableNode` parity

SceneView's gesture-editing API is the direct replacement for Sceneform's
`TransformableNode`. It is already shipped on every `Node` (and therefore every
`ModelNode`) — there is no separate node type to instantiate, you just flip flags:

```kotlin
ModelNode(
    modelInstance = instance,
    scaleToUnits = 0.5f,
    isEditable = true,              // master switch — enables drag / pinch / twist
    apply = {
        // Per-axis locks — each one ALSO requires isEditable = true to take effect.
        isPositionEditable = true   // one-finger drag moves the node
        isRotationEditable = true   // two-finger twist rotates the node
        isScaleEditable = true      // pinch scales the node
        editableScaleRange = 0.1f..10.0f   // clamp pinch-to-scale (default 0.1..10)
        scaleGestureSensitivity = 0.5f     // 0 = no scaling, 1 = raw pinch factor
    }
)
```

Key facts an AI codegen pass must get right:

- `isEditable = false` (the default) makes the node a pure observed object — all three
  per-axis gestures are blocked regardless of the sub-flags.
- The three sub-flags (`isPositionEditable` / `isRotationEditable` / `isScaleEditable`)
  are gated: their getter returns `isEditable && field`, so setting `isRotationEditable
  = true` while `isEditable = false` still yields `false`. Default sub-flag values:
  position `false`, rotation `true`, scale `true`.
- When a touch lands on an editable node, the camera orbit/pan/zoom manipulator is
  skipped for the duration of that touch — otherwise the same drag would move the node
  AND orbit the camera.
- These are plain `Node` properties, not composable parameters — to change them
  reactively after creation, re-push them from a `LaunchedEffect` keyed on the new
  values (the `apply` block runs only once at node creation).
- A flick **coasts** after release (`Node.editingInertia`, default `Inertia.Default`): a
  drag keeps sliding along the surface it was dragged on and stops where that surface ends
  (an AR object stays on its plane), a twist keeps turning, a pinch keeps growing until
  `editableScaleRange`. `onMoveEnd` / `onRotateEnd` / `onScaleEnd` and the editing
  listeners' `onEditingEnd` fire **once the node is at rest**, so an `AnchorNode` re-anchors
  where the coast ended. `editingInertia = Inertia.None` stops the node dead on release; a
  new touch always stops a coast.

The `camera-gestures` demo in `samples/android-demo` is the canonical end-to-end
example. Its dock's **Move** item flips `isEditable` on whichever subject currently has
focus, so the same drag / twist / pinch moves the object instead of the camera — in the
same scene, next to the camera it competes with for the gesture — and the SDK's on-model
affordances are drawn over it.

### On-model gesture feedback (opt-in)

Nothing is drawn on an editable node unless the app asks for it. Two layers:

```kotlin
val engine = rememberEngine()
val view = rememberView(engine)          // hoist it and pass the SAME view to the scene
Box {
    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, view = view, /* … */)
    modelNode?.let { node ->
        NodeEditingOverlay(
            state = rememberNodeEditingFeedback(node),
            view = view,
            modifier = Modifier.matchParentSize(),
            selected = node == selectedNode,
        )
    }
}
```

`NodeEditingOverlay` draws the ready-made visuals: a selection ring at the node's base
(ring only, no badge at rest), a rotation ring with a live sweep arc and a signed
rotation-delta badge shown and announced only during the two-finger twist, a scale
percentage badge that bounces at the `editableScaleRange` bounds, and a contact shadow
while dragging. TalkBack hears the badges in coarse steps (15°, 10 %), not every degree, then
the exact value once when the gesture ends. To localize what it says, override the string
resources `sceneview_editing_rotation_description` ("Rotation %1$s degrees", `%1$s` a signed
whole number such as "+15") and `sceneview_editing_scale_description` ("Scale %1$d percent")
in your app's `res/values-<lang>/strings.xml`.

To build custom feedback instead, read `rememberNodeEditingFeedback(node)` directly —
it is snapshot state, so a composable reading it recomposes live during the gesture:
`isPressed` / `isArmed` (finger down, gesture not yet identified), `activeKinds`,
`yawDegrees`, `rotationDeltaDegrees`, `scalePercent`, `scaleLimit`, `scaleLimitHits`,
`isGrowing`, `moveWorldPosition`. Outside Compose, register a
`NodeEditingListener` with `node.addEditingListener(…)` — any number of listeners can
attach without taking the single-slot `onMove` / `onRotate` / `onScale` callbacks.

Key facts an AI codegen pass must get right:

- Pass the **same** Filament `View` to the scene and the overlay; the overlay projects
  world → screen through it. Hoist it with `rememberView` / `rememberARView`.
- Register the feedback on the node the gestures actually **edit**. When a `ModelNode`
  is parented under an `AnchorNode` and the anchor owns the drag (`isPositionEditable`
  defaults to `false` on a plain `Node`), observe both.
- `yawDegrees` comes from an `atan2` extraction, not `node.rotation.y` — the Euler
  decomposition saturates at ±90° on the Y axis.
- `scaleLimit` is non-null exactly while `editableScaleRange` is rejecting updates. That
  range is a window on **absolute** local scale, so a model placed with `scaleToUnits`
  can start outside it and never respond to a pinch at all — see `NodeScaleEdit`.

The non-AR `gesture-feedback-preview` demo exercises every state on any emulator.

---

## Resource Loading

### rememberModelInstance (composable, async)
```kotlin
// Load from local asset
@Composable
fun rememberModelInstance(
    modelLoader: ModelLoader,
    assetFileLocation: String
): ModelInstance?

// Load from any location (local asset, file path, or HTTP/HTTPS URL)
@Composable
fun rememberModelInstance(
    modelLoader: ModelLoader,
    fileLocation: String,
    resourceResolver: (resourceFileName: String) -> String = { ModelLoader.getFolderPath(fileLocation, it) }
): ModelInstance?

// Same, choosing the unit of a unitless STL/OBJ/PLY mesh (GLB/glTF stay metres, 3MF keeps its own)
@Composable
fun rememberModelInstance(
    modelLoader: ModelLoader,
    fileLocation: String,
    unit: ModelUnit?,                    // io.github.sceneview.core.model.ModelUnit
    resourceResolver: (String) -> String = { ModelLoader.getFolderPath(fileLocation, it) }
): ModelInstance?
```
Returns `null` while loading, recomposes when ready. **Always handle the null case.** All three overloads share one body: a failed load is `null` and logged (a file in no supported format under the `ModelLoader` tag, with the `UnsupportedModelFormat` message); the instance is returned before its textures finish decoding.
For a UI that distinguishes loading from failure and offers retry, use `rememberModelLoadState`
as in **Start here** above.

**Lifecycle & ownership:** the composable owns the produced `ModelInstance` and its backing glTF `Model`. When the path key changes, the previous `Model` is destroyed (after any consuming `ModelNode` has detached its renderables) and the new asset is loaded; the `Model` is also destroyed on leave-composition. `ModelLoader` does NOT dedupe by path — each call is a fresh GPU allocation, not a cache hit. Never hold a swapped-out instance; for manual lifetime control use `ModelLoader.loadModelInstanceAsync` + `ModelLoader.destroyModel`.

**While a location switch loads:** the returned value is `null` only for the *first* load of a given key. When `assetFileLocation`/`fileLocation` changes, `produceState` retains the last value, so the previous `ModelInstance` is returned until the new one is ready — a caller that shows a loading state on `null` sees no loading gap during a switch. To observe `null` during the switch, wrap the call in `key(location) { rememberModelInstance(...) }` (the Animation & Physics sample does this) ([#3900](https://github.com/sceneview/sceneview/issues/3900)).

On Android, the `fileLocation` overload downloads HTTP(S) URLs with `HttpURLConnection` on `Dispatchers.IO`. For a custom client, set `io.github.sceneview.utils.FileLoader.httpFetcher` to a `FileLoader.HttpFetcher { url, onProgress -> … }` that returns a `ByteArray` or throws on failure. It runs only on cache misses. Report progress with `onProgress?.invoke(fraction)` when the size is known.

Load a remote model with the default client like this:
```kotlin
val model = rememberModelInstance(modelLoader, "https://example.com/model.glb")
```
A positional string resolves to the `assetFileLocation` overload; any location with a scheme (`https://`, `file://`, `content://`) is forwarded to `fileLocation`, so this call loads the URL either way. A remote URL needs `<uses-permission android:name="android.permission.INTERNET" />`.

### rememberModelLoadState (composable, progress + error)
```kotlin
@Composable
fun rememberModelLoadState(
    modelLoader: ModelLoader,
    fileLocation: String,
    resourceResolver: (resourceFileName: String) -> String = { ModelLoader.getFolderPath(fileLocation, it) }
): ModelLoadState

// Same, choosing the unit of a unitless STL/OBJ/PLY mesh
@Composable
fun rememberModelLoadState(
    modelLoader: ModelLoader,
    fileLocation: String,
    unit: ModelUnit?,
    resourceResolver: (resourceFileName: String) -> String = { ModelLoader.getFolderPath(fileLocation, it) }
): ModelLoadState

sealed interface ModelLoadState {
    data class Loading(val progress: ModelLoadProgress) : ModelLoadState
    data class Ready(val instance: ModelInstance) : ModelLoadState   // textures final, unless none progressed for 10 s (logged)
    data class Failed(val error: Throwable) : ModelLoadState
}
```
Use this for loading and error UI for any model, including large or generated ones. It exposes
the failure cause instead of leaving an empty scene. The **Loading state and errors** variant in
**Start here** also shows retry: wrap the call in `key(retry)` and increment it from a button.
```kotlin
when (val state = rememberModelLoadState(modelLoader, "https://example.com/generated.glb")) {
    is ModelLoadState.Loading -> LinearProgressIndicator(progress = { state.progress.fraction })
    is ModelLoadState.Ready -> SceneView(modelLoader = modelLoader) { ModelNode(modelInstance = state.instance) }
    is ModelLoadState.Failed -> Text(
        if (state.error is UnsupportedGltfExtensionException) "Unsupported model format" else "Could not load"
    )
}
```
Same ownership as `rememberModelInstance`: the composable destroys the `Model` when the location changes or on leave-composition. Unlike it, a location change goes back to `Loading`.

### ModelLoader (imperative)
```kotlin
class ModelLoader(engine: Engine, context: Context) {
    // GLB, GLTF, THREE_MF, STL, OBJ, PLY_MESH (io.github.sceneview.core.model.ModelFormat)
    val supportedFormats: Set<ModelFormat>

    // Every create*/load* below also has an overload taking `unit: ModelUnit?` right after the
    // location/buffer (e.g. `loadModelInstance(fileLocation, unit)`), for unitless STL/OBJ/PLY.
    // Any other input (STEP, FBX, USDZ, splat PLY/SPZ, bytes and extension unrecognised) is
    // refused before any native call: create* and awaitModelInstance throw UnsupportedModelFormat,
    // the null-returning load* and *Async calls log it and return `null`.

    // Synchronous — MUST be called on main thread
    fun createModelInstance(assetFileLocation: String): ModelInstance
    fun createModelInstance(buffer: Buffer): ModelInstance
    fun createModelInstance(@RawRes rawResId: Int): ModelInstance
    fun createModelInstance(file: File): ModelInstance

    // releaseSourceData (default true): frees the raw buffer after Filament parses the model.
    // Set to false only when you need to re-instantiate the same model multiple times.
    fun createModel(assetFileLocation: String, releaseSourceData: Boolean = true): Model
    fun createModel(buffer: Buffer, releaseSourceData: Boolean = true): Model
    fun createModel(@RawRes rawResId: Int, releaseSourceData: Boolean = true): Model
    fun createModel(file: File, releaseSourceData: Boolean = true): Model

    // Async — safe from any thread. `null` when the file cannot be read or parsed, or is in no
    // supported format (logged); awaitModelInstance below throws the typed error instead.
    suspend fun loadModel(fileLocation: String): Model?
    fun loadModelAsync(fileLocation: String, onResult: (Model?) -> Unit): Job      // never throws: onResult(null)
    suspend fun loadModelInstance(fileLocation: String): ModelInstance?
    fun loadModelInstanceAsync(fileLocation: String, onResult: (ModelInstance?) -> Unit): Job

    // Returns once every texture is final (or after 10 s without texture progress, logged); throws on failure (never null)
    suspend fun awaitModelInstance(
        fileLocation: String,
        resourceResolver: (String) -> String = { getFolderPath(fileLocation, it) },
        onProgress: (ModelLoadProgress) -> Unit = {}   // called on the main thread
    ): ModelInstance

    companion object {
        val SUPPORTED_GLTF_EXTENSIONS: Set<String>   // what SceneView's Android loader can honour in extensionsRequired
        fun getFolderPath(baseFileName: String, resourceFileName: String): String
    }
}

data class ModelLoadProgress(val stage: Stage, val fraction: Float) {   // fraction 0..1, monotonic
    enum class Stage { Reading, Creating, Textures }
}
class UnsupportedGltfExtensionException(val extensions: List<String>) : IllegalArgumentException()
```

**Large / AI-generated GLBs (5–60 MB, 4K textures):** in the `suspend`/`Async` loaders, file reading, WebP/3MF conversion and the `extensionsRequired` scan run off the main thread; the synchronous `createModel*` methods run that conversion and scan on the calling thread (the main one), so prefer the async loaders for such files. Either way, only Filament's `createAsset` (tens of ms for 500k triangles) runs on main, then gltfio decodes textures on its JobSystem and `updateLoad()` (called by `SceneView` every frame) finalizes them. A local file or asset is read into one array of its size (Java heap peak ≈ file size, not twice); an `http(s)` download, or a `content://` stream that does not report its length, still grows and copies its buffer, up to about twice the file size. `loadModelInstance` returns before the textures are final (`modelLoader.isLoading`, `modelLoader.progress`); `awaitModelInstance` returns after, reporting `Reading` → `Creating` → `Textures` progress on the main thread.

**Unsupported required extension:** a model whose `extensionsRequired` names an extension SceneView's Android loader cannot honour (e.g. `EXT_texture_avif`, `KHR_meshopt_compression`) is found before any Filament call: `awaitModelInstance` throws `UnsupportedGltfExtensionException` and `rememberModelLoadState` gives `Failed`; every other load (`create*`, `load*`, `load*Async`, `rememberModelInstance`) logs it and loads the model as before, without what the extension carries (untextured for AVIF). Strict loads refuse models that require `KHR_materials_dispersion`, `KHR_materials_specular` or `KHR_materials_volume`, and every Android load that accepts the model strips those extensions. gltfpack `-mi` output requires `EXT_mesh_gpu_instancing`, which gltfio does not read: re-export without `-mi`. Re-export with PNG/JPEG/KTX2 textures or `EXT_meshopt_compression`.

**Failures:** a `load*Async` that fails (missing file, a `.gltf` whose `.bin` cannot be read, unreachable URL, unparsable payload) calls `onResult(null)` (an empty list for `loadInstancedModelAsync`) on the main thread and logs a `Log.w` under the `ModelLoader` logcat tag (`rememberModelInstance` for that composable); it never crashes the app. A missing texture (e.g. a `.gltf` image that cannot be resolved) is logged and the model loads without it; `awaitModelInstance` returns anyway, and after 10 s without texture progress returns the model as loaded, logged. The synchronous `createModel*` / `createInstancedModel` throw `IllegalArgumentException` (model destroyed, logged) when a `.bin` cannot be resolved; a texture that fails to resolve is logged and skipped. `clear()` cancels the running loads and leaves the loader reusable; only `destroy()` ends it. Before any native call, a glTF that a release build of Filament would abort on is refused the same way (`IllegalArgumentException` listing every reason, thrown by `awaitModelInstance` too; `null` from `loadModel`): an accessor, buffer view or sparse index past its buffer or at a negative offset (an external `.bin` or `data:` buffer shorter than declared included), a buffer cgltf cannot load (a `.glb` whose BIN chunk is missing or shorter than buffer 0, a `data:` buffer that is not valid base64 or holds a JSON escape, which cgltf decodes raw, an absolute `://` buffer URI), a buffer view reading a buffer cgltf leaves without data (no `uri` other than buffer 0 of a `.glb`, an empty `uri`, a percent-encoded `uri` that decodes to bytes no resource can be fed under or to the same name as another buffer `uri`, the fallback buffer of a `KHR_meshopt_compression` view, which the cgltf of Filament 1.77.3 does not parse), an index past the vertex count (when its bytes are in the `.glb` or an external `.bin`), an animation sampler whose keyframe times are in no buffer view, attributes or morph targets that disagree on their vertex count, indices that are not tightly packed unsigned integers, a drawn skin over 256 joints, animated morph weights over 256 targets, a drawn texture larger than the GPU supports, a JSON too large or too deeply nested to parse. A file the check cannot read is refused as `malformed glTF: <reason>`, never thrown. A percent-encoded buffer `uri` (`my%20model.bin`) is fed to gltfio under its raw name and under the name cgltf decodes it to (unless another resource has that name: cgltf then reads that one, whose length is checked; or two buffer `uri`s decode to it, as `a%20b.bin` and `a%20%62.bin` do: neither is fed under it, and a view reading either is refused; images are fed under their raw `uri` only), so it no longer loads without geometry; the resolver receives the raw `uri`. It loads when the resolver serves the decoded name (`file://` and `http(s)` loads, or a custom resolver); the asset and `File` resolvers open the literal encoded name, and fail when no file has it: `IllegalArgumentException` from `createModel*`, `null` from `loadModel`. A `uri` that decodes to bytes no resource can be fed under (not UTF-8, a NUL, a character outside the BMP) is refused when a buffer view reads it. A sampler whose output count does not match its keyframes is not refused: gltfio's `Animator` checks it in every build and leaves the model's animations off. Unused skins, images and fallback images are not counted. Each embedded `data:` URI is cut to its first 64 KiB before the JSON is parsed, so the check costs a few hundred KiB of heap whatever the size of the embedded data. Not covered: indices, sparse indices and images stored in a `data:` buffer, `EXT_meshopt_compression` buffer views, a `data:` URI whose header escapes its comma, a buffer `uri` containing a JSON escape (`\uXXXX`, `\/`), which is checked on its unescaped form while cgltf sees the raw string, an `EXT_meshopt_compression` fallback buffer whose `uri` is empty or cannot be fed, a raw (not percent-encoded) `uri` holding a character outside the BMP, which JNI feeds under a name cgltf does not look up, iridescence and anisotropy textures (never decoded by gltfio), a texture that fails to decode in `updateLoad()`, an accessor without a buffer view whose `count` is too large to allocate, an unused accessor with an unknown `componentType`, a sampler whose keyframe times have no buffer view when another animation fails gltfio's checks, an external buffer that cannot be read before the load, WebP image sizes. Once the `ModelLoader` or its `Engine` is destroyed, `createModel*` / `createInstancedModel` / `createInstance` throw `IllegalStateException`; `updateLoad()`, `progress`, `isLoading` and `destroyModel` make no native call. Off the main thread, `progress` and `isLoading` return the last value read on it.

**WebP textures:** every entry point above re-encodes `EXT_texture_webp` textures to PNG
before Filament sees them, because Filament's Android build ships no `image/webp` decoder (#2305):
embedded ones in the model itself, separate `.webp` files beside a `.gltf` once the resolver has read
them (one that cannot be decoded is logged by name and left untextured). Only the URIs the glTF
declares as WebP images are converted, never a buffer, and at most 256 images per model, embedded
and external together: the rest keep WebP, are not decoded, and are reported in one log line.
The cost is one decode + PNG encode per WebP texture — on the calling thread for the synchronous
`createModel*` methods, off the main thread for the `suspend`/`Async` ones. A model with no WebP
texture is passed through untouched.

### 3MF — open a printable model (`.3mf`) (#3482)

**Every loader entry point above also accepts a `.3mf` file. There is no separate API.** 3MF is what
ChatGPT, every slicer and every image-to-print flow emit for a printable model; SceneView detects the
payload by its ZIP magic and converts it to GLB in memory before Filament sees it, so the format is
one more thing you can pass to the code you already write:

```kotlin
// A 3MF shared into your app (ChatGPT, Files, a slicer) — this is the whole of it.
@Composable
fun PrintViewer(uri: Uri) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    SceneView(modifier = Modifier.fillMaxSize()) {
        rememberModelInstance(modelLoader, uri.toString())?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 0.3f)
        }
    }
}
```

Works identically in AR, including an anchored `ModelNode` in `ARSceneView { … }`, because by
the time a node sees it, a 3MF *is* a glTF model.

**What conversion does, and why each part matters:**
- **Millimeters → meters.** 3MF carries real-world size (`unit="millimeter"` unless stated
  otherwise). A 60 mm print becomes 0.06 scene units, so AR placement is life-size without a magic
  number. Pass `scaleToUnits` on the node if you want it framed to a fixed size instead.
- **Z-up → Y-up.** 3MF uses the printer's build-plate axes; glTF and SceneView use Y-up. The print
  stands upright instead of lying on its back.
- **Flat normals.** 3MF stores no normals. Faces are de-indexed and given per-face normals, which is
  what a printed part actually looks like — a smoothed normal would round over the facets the slicer
  will extrude.
- **Colors.** `<basematerials>` and the materials extension's `<colorgroup>` become one glTF
  material per color, per object *and* per triangle. Materials are `doubleSided`, because generated
  3MF meshes are often inconsistently wound and a one-sided print renders inside-out.

Conversion happens off the main thread for `loadModel*` / `rememberModelInstance(fileLocation)`, and
on the calling thread for the synchronous `createModel*` overloads. A payload that is not a ZIP
costs a 4-byte comparison.

**On the web it is the same story — no new call:**
```js
// `sceneview-web` sniffs the payload it fetched, so a .3mf URL goes where a .glb URL goes.
sceneview.modelViewer("canvas", "print.3mf").catch(error => {
  console.error("Could not load print", error);
  error.viewer?.dispose();
});
```

When you already have the bytes of a dropped file, you can convert it to GLB directly.

```js
const buffer = await file.arrayBuffer();
if (sceneview.isThreeMf(buffer)) {
  try {
    const glb = sceneview.threeMfToGlb(buffer); // Uint8Array, self-contained GLB
    const url = URL.createObjectURL(new Blob([glb], { type: "model/gltf-binary" }));
    await sceneview.modelViewer("canvas", url).finally(() => URL.revokeObjectURL(url));
  } catch (error) {
    console.error("Could not open 3MF", error);
    error.viewer?.dispose();
  }
}
```
`isThreeMf` detects the model part without decompressing it and never throws. Even after detection
succeeds, `threeMfToGlb` throws if the 3MF is unreadable or its uncompressed model part exceeds
the web limit of 128 MiB. Both functions take an `ArrayBuffer` or any `ArrayBufferView`.

**Direct access (all platforms — Android, iOS, web; `sceneview-core`, no platform dependency):**
```kotlin
import io.github.sceneview.core.threemf.ThreeMfLoader

// isThreeMf is a cheap sniff — ZIP magic plus a 3D/3dmodel.model part — so it is safe to call on
// any buffer before deciding what to do with it. toGlb returns a self-contained GLB.
fun asGlb(bytes: ByteArray): ByteArray =
    if (ThreeMfLoader.isThreeMf(bytes)) ThreeMfLoader.toGlb(bytes) else bytes

// parse() instead, when you want the file's own data rather than a renderable model.
fun triangleCount(bytes: ByteArray): Int = ThreeMfLoader.parse(bytes).triangleCount
```
`ThreeMfModel` keeps the file's own frame — `unit: ThreeMfUnit` (with `.meters`), `objects`
(`ThreeMfObject`: `mesh`, `components`, `color`), `items` (build-plate placements, each a 16-float
column-major matrix), `objectsById`, `triangleCount`. Meshes are `positions` (xyz triplets),
`indices` and an optional per-triangle `triangleColors` packed `0xRRGGBBAA`. Every failure — not a
ZIP, no model part, malformed XML, an out-of-range vertex index — is a `ThreeMfParseException`.
Unrecognized 3MF extensions (slice, beamlattice, production) are skipped, never rejected: an
unknown extension must not stop a print from being previewed.

Android's loader reads glTF/GLB, 3MF, STL, OBJ + MTL, and PLY. PLY supports ASCII and both binary
endiannesses, optional vertex normals and RGBA colors, and fan-triangulates polygon faces (#3487).
The Android demo is an “Open with” target for `.3mf`, `.glb`, `.gltf`, `.stl`, `.obj`, and `.ply`.

### MaterialLoader
```kotlin
class MaterialLoader(engine: Engine, context: Context) {
    // PBR color material — MUST be called on main thread
    fun createColorInstance(
        color: Color,
        metallic: Float = 0.0f,    // 0 = dielectric, 1 = metal
        roughness: Float = 0.4f,   // 0 = mirror, 1 = matte
        reflectance: Float = 0.5f  // Fresnel reflectance
    ): MaterialInstance

    // Unlit (flat) color material — ignores scene lighting (no PBR)
    // Use for HUD overlays, debug visualizations, billboards, stylized rendering.
    fun createUnlitColorInstance(color: Color): MaterialInstance

    // Also accepts:
    fun createColorInstance(color: androidx.compose.ui.graphics.Color, ...): MaterialInstance
    fun createColorInstance(color: Int, ...): MaterialInstance
    fun createUnlitColorInstance(color: androidx.compose.ui.graphics.Color): MaterialInstance
    fun createUnlitColorInstance(color: Int): MaterialInstance

    // Invisible depth-writing material — punches the depth buffer, emits no colour.
    // RealityKit `OcclusionMaterial` / Sceneform `makeOcclusionMaterial` parity.
    // Use for virtual aquarium walls, window/door cutouts on photogrammetry, proxy
    // walls that should hide virtual content behind them without rendering themselves.
    // For AR depth from the camera image, use ARCameraStream.isDepthOcclusionEnabled
    // instead (per-pixel depth from ARCore, not a static mesh).
    fun createOcclusionInstance(): MaterialInstance

    // Scene Semantics overlay material (#1868) — colour-codes ARCore's 12-class
    // per-pixel outdoor segmentation. `semanticTexture` is an R8 Texture holding
    // the `Frame.semanticImage()` label ordinals; `opacity` blends 0f..1f.
    // Pair with MaterialInstance.setSemanticsTexture / setSemanticsOpacity.
    fun createSemanticsOverlayInstance(
        semanticTexture: Texture, opacity: Float = 1.0f
    ): MaterialInstance

    // Texture material
    fun createTextureInstance(texture: Texture, ...): MaterialInstance

    // Custom .filamat material
    fun createMaterial(assetFileLocation: String): Material
    fun createMaterial(payload: Buffer): Material
    suspend fun loadMaterial(fileLocation: String): Material?
    fun createInstance(material: Material): MaterialInstance
}
```

**Read an instance's `Material` with `materialOrNull`, never `.material`.** Since Filament 1.77,
`MaterialInstance.getMaterial()` returns `null` for every instance read back from a native pointer
(a model's `getMaterialInstances()`, `getMaterialInstanceAt`, the glTF ubershader instances), so
`materialInstance.material.hasParameter(...)` throws a `NullPointerException`.
`io.github.sceneview.material.materialOrNull` answers for every instance `ModelLoader` and
`MaterialLoader` create, and returns `null` for one made elsewhere or already destroyed:

```kotlin
import io.github.sceneview.material.materialOrNull

modelInstance.getMaterialInstances()
    .filter { it.materialOrNull?.hasParameter("emissiveStrength") == true }
    .forEach { it.setParameter("emissiveStrength", 4f) }
```

### EnvironmentLoader
```kotlin
class EnvironmentLoader(engine: Engine, context: Context) {
    // HDR environment — MUST be called on main thread
    fun createHDREnvironment(
        assetFileLocation: String,
        indirectLightSpecularFilter: Boolean = true,
        // v4.3.0 (#1124): override the v4.1.0-balanced 10k IBL default (#1075)
        // without copying the buffer-loading boilerplate.
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        createSkybox: Boolean = true
    ): Environment?

    fun createHDREnvironment(buffer: Buffer, ...): Environment?
    fun createHDREnvironment(rawResId: Int, ...): Environment?
    fun createHDREnvironment(file: File, ...): Environment?
    suspend fun loadHDREnvironment(url: String, ...): Environment?

    // KTX1 environment (precompiled cmgen output — separate IBL + skybox files).
    // Also accepts (iblBuffer, skyboxBuffer), (iblRawResId, skyboxRawResId), (iblFile, skyboxFile).
    fun createKTX1Environment(iblAssetFile: String? = null, skyboxAssetFile: String? = null): Environment
    suspend fun loadKTX1Environment(iblUrl: String? = null, skyboxUrl: String? = null): Environment

    fun createEnvironment(
        indirectLight: IndirectLight? = null,
        skybox: Skybox? = null,
        sphericalHarmonics: FloatArray? = null
    ): Environment
}
```

The cubemaps behind an environment belong to it. Filament frees neither with the `IndirectLight` or
`Skybox` that samples it, so `EnvironmentLoader.destroyEnvironment` and
`Engine.safeDestroyEnvironment` release them after the light and the skybox — which is what every
`remember*Environment` helper calls on disposal and on a key change. Every loader factory (KTX and
HDR), `createEnvironment(environmentLoader)` and `createAREnvironment` hand their cubemaps over for
you.

Building the `IndirectLight` from a `KTX1Loader` bundle yourself? Pass the bundle's cubemap in
`textures`, or one cubemap stays on the GPU each time the environment is rebuilt:

```kotlin
import com.google.android.filament.utils.KTX1Loader
import io.github.sceneview.utils.readBuffer

val environment = rememberEnvironment(engine) {
    val bundle = KTX1Loader.createIndirectLight(
        engine,
        context.assets.readBuffer("environments/studio_ibl.ktx"),
    )
    createEnvironment(
        engine = engine,
        indirectLight = bundle.indirectLight,
        // Ownership moves to the environment: destroyed with it, after the light.
        textures = listOfNotNull(bundle.cubemap),
    )
}
```

`environment.copy(skybox = other)` shares the Filament handles and owns no texture: destroy the
environment it was copied from, never the copy.

---

## Remember Helpers Reference

The `remember*` helpers create and memoize Filament objects, destroying scene resources on disposal.
Most are default parameter values in `SceneView`/`ARSceneView` — call them explicitly only when sharing resources or customizing.

**`rememberEngine()` lifetime (Android):** with its default `eglContextCreator` and `engineCreator`,
every call acquires the same process-wide Filament engine, created lazily on the main thread.
Each composition releases its reference on disposal; the engine and its EGL context remain alive
even when the reference count reaches zero. Some Adreno drivers leak a KGSL draw context for each
new EGL context that renders to a window surface, exhausting the driver after about 200 screen
opens (#5202). Reusing the engine avoids that context churn for both SurfaceView and TextureView.
Views (including their SDK color gradings), renderers, swap chains, scenes, loaders, models,
materials, environments and nodes still release their own resources when they leave composition.
Do not call `destroy()` or `safeDestroy()` on the default engine. Passing either custom factory,
for example `rememberEngine(engineCreator = { createEngine(it) })`, opts that call into a separate
owned engine and EGL context, released with the existing backend-idle teardown on disposal.
Resources can be shared between scenes using the default engine, but their owning helpers must
outlive all consumers. This lifetime change applies to Android; other platforms keep their own
engine lifecycle.

**Ownership on key change:** the keyed async loaders destroy the **previously produced** object automatically. `rememberHDREnvironment` and `rememberKTXEnvironment` retain that previous environment while its replacement loads, then publish the complete skybox + indirect-light pair together and destroy the replaced resources; rapid changes cancel or discard superseded results, so the latest request wins without a black frame. They return `null` only during the first load (or if that initial load fails); a failed replacement keeps the current environment. `rememberModelInstance` still returns `null` for a new path while it loads. Never keep a reference to a swapped-out `ModelInstance`/`Environment`; re-read the helper's return value instead. For objects you manage yourself, use the imperative loaders (`loadModelInstanceAsync`, `createHDREnvironment`) and call `destroyModel`/`destroyEnvironment` when done. `destroyModel` is safe at any point of a load, including while the textures are still decoding: it cancels that model's pending texture load first, so no app-side `resourceLoader.asyncCancelLoad()` is needed.

| Helper | Returns | Purpose |
|--------|---------|---------|
| `rememberEngine()` | `Engine` | Shared per process by default, retained at zero users; either custom creator opts into an owned engine |
| `rememberModelLoader(engine)` | `ModelLoader` | Loads glTF/GLB models |
| `rememberMaterialLoader(engine)` | `MaterialLoader` | Creates material instances |
| `rememberEnvironmentLoader(engine)` | `EnvironmentLoader` | Loads HDR/KTX environments |
| `rememberModelInstance(modelLoader, path)` | `ModelInstance?` | Async model load — null while loading |
| `rememberEnvironment(environmentLoader, isOpaque)` | `Environment` | IBL + skybox environment |
| `rememberEnvironment(environmentLoader) { ... }` | `Environment` | Custom environment from lambda |
| `rememberEnvironment(environmentLoader, key = hdrPath) { ... }` | `Environment` | Pass `key` when the factory depends on a changing value (e.g. an HDR path from a slider) — the lambda is otherwise memoized once and the skybox never swaps |
| `rememberHDREnvironment(environmentLoader, "env.hdr")` | `Environment?` | `@ExperimentalSceneViewApi` — async HDR load from assets; `null` only on the initial load, then retains the current environment until a path replacement is fully ready |
| `rememberKTXEnvironment(environmentLoader, iblAssetFile, skyboxAssetFile)` | `Environment?` | `@ExperimentalSceneViewApi` — async pre-filtered KTX1 IBL/skybox load; retains the current environment until both replacement resources are ready |
| `rememberCameraNode(engine) { ... }` | `CameraNode` | Custom camera with apply block |
| `rememberMainLightNode(engine) { ... }` | `LightNode` | Primary directional light (key) with apply block — shadows ON by default; apply block is reactive (re-runs on recomposition, so Compose-state-driven intensity/direction/color update live) |
| `rememberFillLightNode(engine) { ... }` | `LightNode` | Soft fill light opposite the main light — lifts shadows so models don't look flat; apply block is reactive (same as `rememberMainLightNode`) |
| `rememberCameraManipulator(orbitRadius, targetPosition?, inertia?, key?)` | `CameraManipulator?` | Orbit/pan/zoom camera controller, distance-first (recommended): the camera starts `orbitRadius` meters from the target along the default 3/4 viewing angle — `orbitRadius = 2.78f` is the stock framing. Keyed on `orbitRadius`, `targetPosition` and `key`: a new value rebuilds the manipulator and `SceneView` glides the camera there (~0.6 s) instead of cutting — derive the radius once, don't animate it. Change `key` to reset the view (rebuild at the starting framing, camera glides back). Optional `inertia` (default `Inertia.Default`; `Inertia.None` = no coast). See "Camera" |
| `rememberCameraManipulator(orbitHomePosition?, targetPosition?, inertia?, key?)` | `CameraManipulator?` | Same, with an explicit eye position. `orbitHomePosition` is the camera's **absolute** eye position, never an offset from `targetPosition`; under the default `autoCenterContent = true` the subject is framed from `\|orbitHomePosition\|` — see "Camera". Keyed on `orbitHomePosition`, `targetPosition` (by value) and `key`, like the `orbitRadius` overload; never pass a live value such as `cameraNode.worldPosition`. `creator` is not a key — change `key` to apply a new one. Name kept as-is (not `eyePosition`) to stay binary-compatible on major version 4 |
| `rememberOnGestureListener(...)` | `OnGestureListener` | Gesture callbacks for tap/drag/pinch |
| `rememberViewNodeManager()` | `ViewNode.WindowManager` | Required for ViewNode composables |
| `rememberSceneRecorder()` | `SceneRecorder` | Photo (PixelCopy, JPEG/PNG) and MP4 video (1080p30, optional mic, time limit, watermark) of the rendered scene — pass `recorder.surfaceMirrorer` to the scene (see "Capture the scene") |
| `rememberSurfaceMirrorer()` | `SurfaceMirrorer` | Lower level: mirror frames to your own encoder surface, no MediaProjection (see "Capture the scene") |
| `rememberView(engine)` | `View` | Filament view (one per viewport), PBR Neutral tone mapper; disposal frees the view and the `ColorGrading` it built, never one you set (#5232) |
| `rememberARView(engine)` | `View` | AR-tuned view (Filmic with luminance scaling, paired with the camera materials' inverse, #1434, #5435); disposal frees it like `rememberView` |
| `rememberRenderer(engine)` | `Renderer` | Filament renderer (one per window) |
| `rememberScene(engine)` | `Scene` | Filament scene graph |
| `rememberCollisionSystem(view)` | `CollisionSystem` | Hit-testing system |
| `rememberNode(engine) { ... }` | `Node` | Generic node with apply block |
| `rememberMediaPlayer(fileLocation, isLooping = true, autoPlay = true)` | `MediaPlayerState` | `@ExperimentalSceneViewApi`. Auto-lifecycle video player, prepared off the main thread: `Preparing`, then `Ready(player)` or `Failed(cause)` |
| `rememberModelSnapshot(engine, maxCacheBytes?, modelLoader?)` | `ModelSnapshot` | `@ExperimentalSceneViewApi`. Off-screen thumbnail renderer: one queue, one cache, destroyed on disposal. Share one per screen; pass the scene's `modelLoader` when there is one (see "Render a model thumbnail to a Bitmap") |
| `rememberModelThumbnail(snapshot, fileLocation, size, options?)` | `ModelThumbnailState` | `@ExperimentalSceneViewApi`. A GLB's thumbnail on a transparent background: `Loading`, then `Ready(bitmap)` or `Failed(reason)`; `bitmapOrNull()` for the image alone |

**AR-specific helpers** (from `arsceneview` module):

| Helper | Returns | Purpose |
|--------|---------|---------|
| `rememberARCameraNode(engine)` | `ARCameraNode` | AR camera (pose **and projection** updated by ARCore each frame) |
| `rememberARCameraStream(materialLoader)` | `ARCameraStream` | Camera feed background texture |
| `rememberAREnvironment(engine)` | `Environment` | No-skybox environment for AR |

**SceneView 2.x compatibility only (#5216):** `rememberNodes { … }`, `Scene(childNodes = …)` and `ARScene(childNodes = …)` exist as deprecated shims so that 2.x code still compiles, with a deprecation warning that names the 4.x form. Never write them: 2.x code may still compile, with deprecation warnings, but always write the 4.x form — nodes declared in the `SceneView { }` / `ARSceneView { }` block.

**Calls AI assistants commonly generate (#5633):** `ModelNode.stopAnimation()` with no argument and `createKTX1Environment(iblFileLocation = …, skyboxFileLocation = …)` were never part of a published SceneView API. `ModelNode.stopAnimation()` is now a deprecated member and needs no import. The KTX1 call remains a deprecated extension, reachable through the import the IDE offers (`import io.github.sceneview.createKTX1Environment`). Never write them: write `playingAnimations.clear()` (or `stopAnimation(index)` / `stopAnimation(name)`) and `createKTX1Environment(iblAssetFile = …, skyboxAssetFile = …)`.

**NOTE:** There is no `rememberMaterialInstance` in the published SceneView SDK — create materials with `materialLoader.createColorInstance(...)` inside a `remember` block. (The demos use a sample-only helper of that name from `samples/common`; in your own code copy this pattern, not the helper.)
```kotlin
val mat = remember(materialLoader) {
    materialLoader.createColorInstance(Color.Red, metallic = 0f, roughness = 0.4f)
}
```

---

## Camera

```kotlin
// Orbit / pan / zoom (default) — say the DISTANCE you want. The camera starts
// `orbitRadius` metres from the target along the default 3/4 angle (slightly above,
// looking down). With the default target this is exactly the camera-to-subject distance.
SceneView(cameraManipulator = rememberCameraManipulator(orbitRadius = 4.5f))

// Or an explicit eye position. `orbitHomePosition` is the camera's ABSOLUTE eye position, not
// an offset from `targetPosition`. This example targets the origin, where the two readings
// coincide — which is exactly why the trap below goes unnoticed. Framed from |(0,2,4)| ≈ 4.47 m.
SceneView(cameraManipulator = rememberCameraManipulator(
    orbitHomePosition = Position(x = 0f, y = 2f, z = 4f),
    targetPosition = Position(x = 0f, y = 0f, z = 0f)
))

// Both overloads are keyed on their inputs: a new radius, eye or target rebuilds the
// manipulator and SceneView glides the camera there (~0.6 s). `key` rebuilds it on demand —
// "double-tap to reset the view", no `key { }` block needed. Double-tap also zooms in by
// default (#3608): turn that off on the manipulator, or the zoom starts before the reset glide.
var resets by remember { mutableIntStateOf(0) }
SceneView(
    cameraManipulator = rememberCameraManipulator(orbitRadius = 4.5f, key = resets).apply {
        (this as? CameraGestureDetector.DefaultCameraManipulator)?.isDoubleTapZoomEnabled = false
    },
    onGestureListener = rememberOnGestureListener(onDoubleTap = { _, _ -> resets++ }),
)

// Custom camera position
SceneView(cameraNode = rememberCameraNode(engine) {
    position = Position(x = 0f, y = 2f, z = 5f)
    lookAt(Position(0f, 0f, 0f))
})

// Main light shortcut (apply block is LightNode.() -> Unit)
SceneView(mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f })

// Dual-light default — fill light is added automatically; override or disable:
SceneView(
    mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f },
    fillLightNode = rememberFillLightNode(engine) { intensity = 30_000f }, // softer fill
    // fillLightNode = null,  // disable fill light entirely
)
```

### Camera gestures

**Inside an Android Compose scrollable, pager or bottom sheet:** opt in with
`SceneView(disallowParentIntercept = true)` so drags starting on either surface type stay with
the scene. It requests touch priority on `ACTION_DOWN` and releases it after `ACTION_UP` or
`ACTION_CANCEL`. The default is `false`, so an embedded viewer still lets its parent scroll.
Changes to the option apply to the next touch stream. This Android View/Compose interop option
is specific to `SceneView` (the deprecated `Scene` alias does not take it); other platforms do not
use this interception protocol.

Touches on an `isEditable = true` node go to the node instead of the camera, including camera
double-tap zoom. Set `isEditable = false` on a display-only subject if dragging it should orbit
the camera. `disallowParentIntercept` changes parent interception, not this node/camera isolation.

One finger orbits, two fingers pan, a pinch dollies — and since 4.36.0 a **double-tap zooms in**
and a **two-finger tap zooms out**, animated over 300 ms, the same convention as Google Maps and
Photos (#3608). Both taps are on by default in `SceneView` / `ARSceneView` (and their deprecated `Scene` / `ARScene` aliases), are clamped by
the same min/max distance factors as the pinch, and leave `onSingleTapConfirmed`, node picking and
a consumer's own `onDoubleTap` untouched — the camera and the listener both see the event.

Repeated double-taps do not dead-end: once the camera sits on the closest allowed distance, the
next double-tap cycles back to the framing the scene was homed at.

A tap is not an orbit (#3641): one finger only starts orbiting once it has traveled
`CameraGestureDetector.orbitTouchSlop` pixels — the platform touch slop, which `SceneView` sets
from `ViewConfiguration.scaledTouchSlop`. A fingertip reports a few sub-pixel moves during any
tap; without the slop each of them called `grabBegin`, which canceled the double-tap zoom it had
just started and handed any idle camera animation over to the user on a mere touch. A custom
manipulator can therefore treat `grabBegin` as "the user is really dragging". Set the property
to `0f` on a hand-built detector to get the old third-move behavior back.

```kotlin
// Opt out, or re-tune the step, on the default manipulator:
val manipulator = rememberCameraManipulator(orbitRadius = 3f)
(manipulator as? CameraGestureDetector.DefaultCameraManipulator)?.apply {
    isDoubleTapZoomEnabled = false          // default true
    doubleTapZoomFactor = 2f                // distance ratio per tap (must be > 1)
    doubleTapZoomDurationSeconds = 0.3f     // 0 = instantaneous
}
SceneView(cameraManipulator = manipulator)
```

A custom `CameraGestureDetector.CameraManipulator` gets the gesture through
`doubleTapZoom(x, y, zoomIn)` (default implementation: **no-op**), with `x`/`y` in Filament's
bottom-left origin. The default being a no-op means a scene that supplies its own manipulator
gets no zoom until it overrides that method — the math is public so it does not have to be
reinvented:

```kotlin notest members of a custom CameraManipulator, not standalone declarations
override fun doubleTapZoom(x: Int, y: Int, zoomIn: Boolean) {
    zoomTarget = zoomedDistanceForDoubleTap(   // io.github.sceneview.gesture
        distance = currentDistance, homeDistance = fitDistance, zoomIn = zoomIn,
        minDistance = fitDistance * 0.25f, maxDistance = fitDistance * 10f,
    )
    zoomStart = currentDistance; zoomElapsed = 0f
}

override fun update(deltaTime: Float) {          // already ticked every frame
    zoomElapsed += deltaTime
    applyDistance(animatedZoomDistance(zoomStart, zoomTarget, zoomElapsed / 0.3f))
}
``` Note that with an ORBIT manipulator the zoom is centred on the orbit pivot,
not anchored under the finger: Filament's `OrbitManipulator::scroll` moves the eye along the gaze
and ignores `x`/`y`.

### Gesture inertia

Every gesture that moves something coasts after the finger lifts, like a list fling: camera
orbit, pan and pinch-zoom, and the drag / twist / pinch of an editable node (AR objects
included). The release velocity is measured over the last 100 ms of the gesture (zero if the
finger rested 40 ms before lifting), then decays exponentially with a 0.35 s time constant,
integrated exactly so the coast is the same at any frame rate. A slow, deliberate drag stops
where it is left; a new touch stops any coast on the spot; a pinch coast stops at the zoom or
scale limit.

```kotlin
// Default: the camera coasts.
SceneView(cameraManipulator = rememberCameraManipulator(orbitRadius = 3f))
// A camera that stops dead on release.
SceneView(cameraManipulator = rememberCameraManipulator(orbitRadius = 3f, inertia = Inertia.None))
// A longer, floatier coast.
SceneView(
    cameraManipulator = rememberCameraManipulator(
        orbitRadius = 3f,
        inertia = Inertia(timeConstantSeconds = 0.6f),
    )
)
```

- `inertia` is applied to the stock `CameraGestureDetector.DefaultCameraManipulator` (also
  settable as its `inertia` property); changing it does not rebuild the manipulator. A custom
  manipulator gets `stopInertia()` on every touch-down (default no-op) and owns its own coast.
- Node editing reads `Node.editingInertia` on the node that owns the edit — see "Editable nodes".
- `InertiaTracker` (`sceneview-core`, package `io.github.sceneview.gesture`) is the shared
  math: `addSample` the cumulative position, `release` on finger up, `advance(dt, out)` per
  frame.

### How far `orbitHomePosition` actually puts the camera

Getting this wrong is a factor-of-2 framing bug, and every example above hides it because
they all target the origin (#2873).

- `orbitHomePosition` is the eye's **absolute world position**. Filament's `OrbitManipulator`
  assigns it verbatim (`mEye = mProps.orbitHomePosition`) — it is never re-based on
  `targetPosition`.
- `targetPosition` is the orbit pivot and the initial look-at point (default: the origin). It
  does **not** set the distance.
- **Omitting `orbitHomePosition` does not give you Filament's `(0, 0, 1)` default.** `SceneView`'s
  own default manipulator (the `cameraManipulator` argument left out) starts at the camera node's
  position — `(0, 0.4, 2.75)`, i.e. ≈ 2.78 m, for the default `CameraNode` — and reads it once.
  Don't pass `orbitHomePosition = cameraNode.worldPosition` yourself: the manipulator is keyed on
  `orbitHomePosition`, that value changes on every orbit, and each recomposition would rebuild the
  manipulator under the user's finger (#4838).
- Under `SceneView`'s default `autoCenterContent = true`, the DSL content is translated so its
  bounding-box center lands on the **world origin**. So the distance the subject is framed from
  is **`|orbitHomePosition|`** — the coordinates you gave your nodes do not survive, and
  `targetPosition` does not enter into it.

```kotlin
// WRONG reading: "the camera sits 2.7 m from the row at z = -1.5".
// The nodes are auto-centred onto the origin first, so this frames from
// |(0, 0.2, 1.2)| ≈ 1.22 m — half the intended distance.
rememberCameraManipulator(
    orbitHomePosition = Position(0f, 0.2f, 1.2f),
    targetPosition = Position(0f, 0f, -1.5f)
)

// RIGHT: say the distance. `orbitRadius` places the eye that far from the target
// (the origin, where the auto-centred subject is) along the default 3/4 angle.
rememberCameraManipulator(orbitRadius = 2.7f)

// Equivalent with an explicit eye: a vector of that LENGTH.
rememberCameraManipulator(orbitHomePosition = Position(0f, 0.2f, 2.7f))  // ≈ 2.71 m

// Or opt out of auto-centring, and authored world positions survive: the framing
// distance becomes |orbitHomePosition − contentCentre|.
SceneView(autoCenterContent = false, cameraManipulator = rememberCameraManipulator(
    orbitHomePosition = Position(0f, 0.2f, 1.2f),
    targetPosition = Position(0f, 0f, -1.5f)
))
```

There is no built-in gesture that returns the camera to `orbitHomePosition` — the built-in
double-tap *zooms in* (see "Camera gestures" below). Wire a reset with `key`:
`rememberCameraManipulator(orbitHomePosition = …, key = resets)` and `resets++` in `onDoubleTap`
(or a button) rebuild the manipulator at that eye, and the camera glides back (#4838). On a
double-tap, set `isDoubleTapZoomEnabled = false` on the `DefaultCameraManipulator` first, as in
the example above, so the zoom and the reset do not fight.

### Auto-fit camera framing

Library-level helper (`io.github.sceneview`, #1439) that frames a model so it fills the
viewport regardless of its intrinsic glTF size — no per-model `scaleToUnits` tuning.

```kotlin
// Pure trigonometry — bounds + camera projection → orbit distance. Each FOV axis is
// fitted with its OWN half-angle (#3426), so a tall subject on a portrait viewport is
// no longer pushed back by a width constraint it never hits. Yaw-invariant by default:
// it frames the box's sweep about world +Y, so an orbiting or auto-rotating camera
// never clips — set `azimuthInvariant = false` for a static head-on scene that should
// not pay for a rotation it never performs.
fun fitDistanceForBounds(
    bounds: Aabb, verticalFovDegrees: Double, aspect: Double,
    padding: Float = DEFAULT_FRAMING_PADDING,           // 0.15 = 15% breathing room
    elevationDegrees: Double = DEFAULT_FRAMING_ELEVATION_DEGREES,  // 0.0 = level with the target
    azimuthInvariant: Boolean = true
): Float
```

Before v4.34.0 this fitted the content bounding *sphere* — half the AABB's space diagonal —
and charged both axes the worse of the two. The result was never wrong, only always too far;
the new fit is never further and up to 2× closer for tall or compact subjects. Same fix as
iOS #3383.

Usage:

```kotlin
// Helpers: Filament Box → Aabb, focal length → vertical FOV.
val bounds = modelInstance.model.restPoseBoundingBox.toAabb()  // skinning included
val vfov = verticalFovDegreesForFocalLength(28.0)   // ≈ 46.4°

// Reposition the camera in one call (main thread — reads/writes Filament state):
cameraNode.frameToContent(modelNode)            // measures the node subtree's bounds
cameraNode.frameToBounds(bounds)                // explicit bounds
cameraNode.fitDistanceForContent(modelNode)     // just the distance, no reposition

// Easiest path — let SceneView drive it. `autoFitContent` moves the camera so the
// content fills the viewport; re-frames when an async model grows the union bounds
// and latches once they settle. Applies only when there is no camera manipulator
// (an active orbit manipulator owns the camera transform every frame).
SceneView(autoFitContent = true, cameraManipulator = null) {
    rememberModelInstance(modelLoader, "models/bee.glb")?.let {
        ModelNode(modelInstance = it)   // null while loading — always handle it
    }
}

// Per-scene air around the content (v4.27.0+, #2946). `framingPadding` is the same
// additive fraction as `frameToContent(padding = …)`: 0.15 (default) = 15% more
// distance, 0 = tangent, clamped to >= 0. It is NOT iOS's `framingMargin` multiplier —
// `margin == 1 + padding`, so iOS `.framingMargin(1.15)` is `framingPadding = 0.15f`.
SceneView(autoFitContent = true, framingPadding = 0.05f, cameraManipulator = null) { … }

// Manual guard for a custom frame loop (diagonal-stability gated — #1596):
val fitState = remember { SceneAutoFitState() }
SceneView(onFrame = { fitState.maybeFit(cameraNode, contentRoot) }) { }
```

`autoFitContent` defaults to `false` (callers that position the camera explicitly keep
control). iOS already auto-frames from `visualBounds` (#1026 / #1391).

### Content padding — keep the subject in the area a panel leaves free

`SceneView(contentPadding = …)` (#4310) declares the part of the surface that something
drawn above it covers — a bottom sheet, a side panel, a title bar. The visible rectangle
becomes the camera's viewport: the optical center moves to its center and the lens field
of view spans it. The surface is **not** resized (the scene still draws under the panel),
the camera pose and the user's orbit are **not** touched, and pixels stay square. The
mapping is linear in the padding, so animating the padding with the panel's own curve
makes the subject follow the panel. **To change the visible area, keep SceneView full size and
animate `contentPadding`; never resize the composable for a full-screen toggle or animated bar.**

Add `clipToContentPadding = true` only when opaque UI covers every padded pixel. Filament then
renders only `Viewport(left, bottom, width - left - right, height - top - bottom)`; dynamic
resolution applies to that rectangle. Camera scaling/shift become identity and projection/framing
use its aspect. Outside pixels are undefined. No additional per-frame clear is introduced.
Turning clipping off restores the original full-surface scaling/shift behavior; zero padding
restores the full viewport in either mode.

```kotlin
import androidx.compose.animation.core.animateDpAsState

var sheetOpen by remember { mutableStateOf(false) }
// The subject stays centred in what the sheet leaves free, and follows it as it slides.
val covered by animateDpAsState(if (sheetOpen) 320.dp else 0.dp)
SceneView(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = covered),
) { }

// Opt-in, only when an opaque surface covers every padded pixel (no scrim, no rounded
// corners showing the scene through): the GPU then skips the hidden pixels.
SceneView(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = covered),
    clipToContentPadding = true,
) { }

// Imperative form, in pixels of the surface (what the composable sets for you):
cameraNode.contentPadding = ViewportPadding(bottom = 1200f)
```

Rules:

- **Picking follows the padding.** `Camera.viewToRay` / `viewToWorld` / `worldToView` and
  `View.screenToRay` go through the projection that is drawn (lens × scaling × shift),
  so a touch on the shifted subject hits it. Filament's own `getProjectionMatrix` /
  `getCullingProjectionMatrix` leave `setScaling` / `setShift` out — read
  `Camera.renderedProjectionTransform` / `renderedCullingProjectionTransform` instead.
- **The subject gets smaller** by `visibleHeight / height`: the padding centers, it does
  not re-pose. When the bounds are known, win the size back with a fit (below) at the
  visible area's aspect — `CameraNode.getViewPortAspect()` returns it once a padding is set.
- **Without clipping, a tenth of the view always stays visible.** Two opposite edges that add up to more
  than 90 % of the surface are both reduced in proportion — a sheet dragged over the
  whole view leaves a small picture, never a degenerate projection. Negative and
  non-finite values read as `0`. With clipping, padding is rounded to pixels, constrained to the
  surface, and the visible rectangle is clamped to at least 1 × 1 instead.
- **Coordinates keep their contract with clipping.** Touch/screen helpers take full SceneView
  pixels, top-left origin. Camera helpers retain normalized full-view coordinates, bottom-left
  origin. Both account for the viewport offset; do not subtract padding yourself.
- **Left at its default, the parameter writes nothing**: a `cameraNode.contentPadding`
  you set by hand is kept. Once the parameter is non-zero it owns the value, follows it
  back down to zero, and resets it when the camera leaves the `SceneView`.
- **Your own projection is kept across a padding — not across a resize.** A padding
  rebuilds the default lens only. After `setProjection(fov, …)` the field of view, near,
  far and direction you set are kept (the aspect follows the visible area only if you
  passed the viewport's own); an orthographic, lens or custom projection is left exactly
  as set and only scaled and shifted. `updateProjection()` hands the camera back to the
  default lens, and `SceneView` calls it whenever the view changes size (first layout,
  rotation, split-screen) — as it did before `contentPadding` existed. Set your
  projection again after a resize.
- With `autoFitContent = true` the fit runs again when the padding changes, once it has
  stopped moving.
- A camera whose `setScaling` / `setShift` you drive yourself is left alone until a
  padding is set on it.
- **Not in AR.** `ARSceneView` takes no content padding and `ARCameraNode.contentPadding`
  ignores what is written to it: the AR projection is the device camera's and has to
  stay aligned with the camera feed. Clipping is also ignored for an AR camera, so its viewport
  stays full size. The Compose Multiplatform façade exposes neither option; this is Android-only.
- **Recording captures the padded picture.** `SurfaceMirrorer` (and the recorder built on
  it) mirrors the view as drawn — subject shifted and scaled, at the surface's size by default.
  With clipping enabled it mirrors the visible rectangle, letterboxed into the destination.
- iOS twin: `.contentInsets(_:)` on SceneViewSwift's `SceneView` (#4317), in points, with
  the same contract and the same 10 % floor.

### Fit to bounds — frame a box under a given angle

`fitDistanceForBounds` answers "how far" for a subject that may turn. `fitCameraToBounds`
(#4310) fits the box **as seen from one direction**, corner by corner, and also answers
"aimed where" — after a perspective projection the center of a box is not the center of
its picture. The box needs no model behind it: a board, a room or a solar system declares
the volume worth framing as an `Aabb`.

```kotlin
// Pure maths, JVM-testable. `direction` runs from the camera towards the subject.
// Returns `CameraFit(eye, target)` — `distance` is the orbit radius — or null when the
// bounds are empty / non-finite.
fun fitCameraToBounds(
    bounds: Aabb,
    direction: Position = Position(0f, 0f, -1f),
    verticalFovDegrees: Double, aspect: Double,
    widthFill: Float = DEFAULT_FRAMING_FILL,    // 0.8 — share of the half-width the box may span
    heightFill: Float = DEFAULT_FRAMING_FILL,
    fitMode: FitMode = FitMode.Corners,
    animationEnvelope: AnimationEnvelope? = null
): CameraFit?
```

Usage:

```kotlin
val board = Aabb(center = Position(0f, -0.5f, 0f), halfExtent = Position(0.9f, 0.1f, 0.9f))

// On a camera: its own lens, its current look direction, the visible area's aspect.
// Main thread — reads/writes Filament state.
cameraNode.fitToBounds(board)?.let { cameraNode.frame(it) }

// With an orbit manipulator, hand the fit to the manipulator instead of posing the camera:
val fit = checkNotNull(
    fitCameraToBounds(
        bounds = board,
        direction = Position(0f, -0.64f, -0.77f),   // looking 40° down
        verticalFovDegrees = verticalFovDegreesForFocalLength(28.0),
        aspect = 0.8
    )
)
val manipulator = rememberCameraManipulator(orbitHomePosition = fit.eye, targetPosition = fit.target)
```

On the axis that binds, the projected box spans exactly `±widthFill` (or `±heightFill`)
of the half-view; on the other it is centered and spans less. The camera is assumed
upright (world `+Y` up); looking straight down, "right" is world `+X`.

**Silhouette framing (Android, #5032).** `FitMode.Corners` is the default for
every raw-box entry point and keeps the existing fit unchanged. Use `FitMode.Silhouette` for a **character or
creature seen at three quarters from above**: the near bottom corner of its box can
sit far below its feet, leaving unnecessary space. Silhouette fits six probes: the
four endpoints shared by the horizontal mid-lines of the side faces, plus the
centers of the top and bottom faces. It fits those probes, not the actual mesh.
**Do not use it for boxy products with geometry in the corners: it can crop them.**
The fit only applies at the requested viewing direction, not throughout an orbit.

```kotlin
// A 1.8 m character standing on the floor.
val characterBounds = Aabb(center = Position(0f, 0.9f, 0f), halfExtent = Position(0.3f, 0.9f, 0.2f))

cameraNode.fitToBounds(characterBounds, fitMode = FitMode.Silhouette)
    ?.let { cameraNode.frame(it) }

SceneView(
    autoFitContent = true,
    fitMode = FitMode.Silhouette,
    cameraManipulator = null
) { /* Character or creature nodes. */ }
```

`fitCameraToBounds`, `CameraNode.fitToBounds` and `CameraNode.frameToBounds` accept
`fitMode: FitMode = FitMode.Corners`. `SceneView` (and its deprecated `Scene` alias) and
both `SceneAutoFitState.maybeFit` overloads accept `fitMode: FitMode? = null` (automatic, below). `frameToBounds` retains its
historical yaw-invariant swept-box distance in Corners mode without an envelope;
Silhouette or an explicit envelope uses the
directional probe fit, converting padding to `1 / (1 + max(0, padding))` fill.
Auto-fit uses the camera's current direction in Silhouette mode and re-arms when
`fitMode` or `animationEnvelope` changes.

**Automatic auto-fit for animated characters (Android, #5032).** With `autoFitContent = true`
and `fitMode = null` (the default), auto-fit uses `FitMode.Silhouette` plus the envelope of
the playing clip (all clips sampled separately when none is playing, at most the last 8,
24 samples each) when every
model in the content is **fully skinned and animated** (every mesh has a skin,
`skinCount > 0`, `animationCount > 0`) and nothing else renders. Any static model, rigid part
or geometry in the content keeps `FitMode.Corners`; purely static content retains its historical
swept-box framing. The explicit envelope API samples rigid renderable origins beside joints. When
several clips contribute channels, auto-fit samples their composed transforms; a later clip that
writes every earlier channel replaces that retained clip. Paused entries do not replace the last
pose actually written. Unsupported relevant channels (including animated morph weights and rigid
rotation or scale) select
`FitMode.Corners` and retain the measured pose alongside the sampled envelope. Pass
`fitMode = FitMode.Corners` to opt out; pass an explicit `animationEnvelope` to replace the
computed one.

```kotlin
// A rigged, animated character: Silhouette + its clips' envelope, nothing to configure.
SceneView(autoFitContent = true, cameraManipulator = null) {
    rememberModelInstance(modelLoader, "models/fox.glb")?.let { ModelNode(modelInstance = it) }
}
```

**Animation envelopes (Android, #5032).** For a skinned character, call
`Model.animationEnvelope(clip: Int = 0, samples: Int = 24)`, the overload taking
`clip: String`, or `Model.animationEnvelope(clips: Collection<Int>, samples: Int = 24)`
for several clips (poses kept separate, rest box once). Import `io.github.sceneview.model.animationEnvelope`. The result is
an `AnimationEnvelope` with `poses: List<Box>` and `bounds: Box`. It keeps the rest
box and each sampled pose separate: a head and tail reaching their extremes at different
times must not become one imaginary silhouette. `bounds` is only their union for measuring size.
The single-clip integer and name overloads are also available directly as
`modelInstance.animationEnvelope(...)` and `modelNode.animationEnvelope(...)`; the latter still
returns model-space poses, so transform them by `modelNode.worldTransform` before camera framing.

```kotlin
import io.github.sceneview.FitMode
import io.github.sceneview.fitToBounds
import io.github.sceneview.frame
import io.github.sceneview.model.animationEnvelope
import io.github.sceneview.model.model
import io.github.sceneview.toAabb

// After the model has loaded. Sampling is pure Kotlin and may run on Dispatchers.Default.
val envelope = modelInstance.model.animationEnvelope(clip = "Run", samples = 24)

// Main thread: read the model node's transform AFTER positioning/scaling/centering it.
val worldEnvelope = envelope.transformed(modelNode.worldTransform)
cameraNode.fitToBounds(
    bounds = worldEnvelope.bounds.toAabb(),
    fitMode = FitMode.Silhouette,
    animationEnvelope = worldEnvelope
)?.let { cameraNode.frame(it) }
```

All the framing entry points above also accept `animationEnvelope: AnimationEnvelope? = null`.
It replaces the single `bounds` argument for fitting: Silhouette fits every pose's six probes,
Corners fits every pose's eight corners. The union box's probes are never used. Camera helpers
and auto-fit expect **world-space** poses; the pure function accepts any shared coordinate space.
An explicit auto-fit envelope describes the entire subject; other scene nodes are not added to it.

```kotlin
import io.github.sceneview.FitMode
import io.github.sceneview.model.animationEnvelope
import io.github.sceneview.model.model

// The envelope includes the model node's final transform. Keep that transform stable.
val worldEnvelope = modelInstance.model.animationEnvelope(clip = "Run")
    .transformed(modelNode.worldTransform)
SceneView(
    autoCenterContent = false,
    autoFitContent = true,
    fitMode = FitMode.Silhouette,
    animationEnvelope = worldEnvelope,
    cameraManipulator = null
) { /* The character at the same world transform used above. */ }
```

`ModelLoader` keeps node transforms, animation input/output arrays and at most one local point
per joint. It releases the source mesh and texture buffers. Sampling happens
only on request, with 2–120 evenly spaced times (including both endpoints), and the last eight
clip/sample-count results per model are cached. The rest box is always included as a separate pose.
LINEAR rotations use shortest-path slerp; STEP and CUBICSPLINE use glTF interpolation.

The flesh margin on each face is `max(0, rest mesh overhang beyond rest joints)`, added to that
face of every sampled joint box. The box also follows the farthest vertex weighted solely to each
joint when readable. This captures moving tips such as wing feathers that rotate beyond the rest
margin. Other vertices, morphs and extrema between samples may still escape the box.
Unknown clips, absent skins/animations, or unreadable inputs fall back to the
rest-pose box. Sparse, meshopt-compressed and embedded data-URI animation accessors currently
fall back too. Automatic selection applies to `autoFitContent` as described above.

This step is Android-only because it uses Android's glTF load lifecycle and existing rest-pose
bounds. Web and other platforms keep their existing APIs pending their own parser integration
and visual validation.

### Cinematic camera — shots, transitions, paths, reveal, tour (`io.github.sceneview.camera`)

Camera *moves* as a cinematographer calls them, pure Kotlin and JVM-tested (#4631). A
`CameraShot` is an orbit around a target — azimuth from `+Z` towards `+X`, elevation above
the horizon, distance — not an eye position, so two shots of one subject interpolate on an
arc *around* it, never through it. Every move is a function of time: the same shot lands at
30, 60 or 120 Hz, and a stalled frame advances by at most 50 ms (runs long, never jumps).

```kotlin
import io.github.sceneview.camera.*

val home = CameraShot(target = Position(0f, 0.8f, 0f), azimuthDegrees = 35f, elevationDegrees = 32f, distance = 4f)
val plan = home.copy(elevationDegrees = 84f)          // same room, seen as a floor plan
val eye = home.eye                                     // derived; CameraShot.lookingAt(eye, target) inverts it

// One animator owns the camera. Wrap any gesture manipulator with it: while a move plays the
// camera is the animator's; the first touch interrupts and the gesture takes over without a cut.
val animator = remember { CameraAnimator(initial = home) }
SceneView(
    cameraManipulator = rememberCinematicCameraManipulator(animator, inner = rememberCameraManipulator(orbitRadius = 4f)),
) { … }

LaunchedEffect(model) { animator.play(CameraPath.reveal(home)) }   // the entrance: high, wide, 75° round, cranes onto home in 2.8 s
Button(onClick = { animator.flyTo(plan) }) { Text("Plan") }        // 700 ms, ease-expressive, no cut
Button(onClick = { animator.play(CameraPath.tour(home)) }) { Text("Tour") }   // one slow lap, 18 s, loops seamlessly
Button(onClick = { animator.flyTo(otherRoom) })                     // another subject: pulls back at mid-flight (fly-over), lands exactly
```

- `CameraTransition(from, to, durationSeconds, easing = CameraEasing.Expressive, flyOver = 0.5f)`
  and the pure `cameraTransition(from, to, progress)` for a scroll or slider. `flyOver` adds
  that share of the targets' separation to the distance at mid-flight (sine bump, exact ends);
  `0f` is a straight carry. `CameraEasing.Expressive` is DESIGN.md's `cubic-bezier(0.2, 0, 0, 1)`.
- `CameraPath(keyframes, easing, shortestArc = true, loop = false)` — Catmull-Rom over the
  orbit parameters: the camera passes each `CameraKeyframe(shot, seconds)` on time with
  continuous velocity across it. `shortestArc` unwraps azimuths the short way; a full turn is
  spelled `azimuthDegrees + 360f` with it off. Builders: `reveal(home)`, `tour(around, turns)`,
  `through(shots, secondsPerShot)`. A looping path's azimuth keeps counting (`home + 720°` on
  lap two); `CameraShot.normalizeDegrees` wraps it for display.
- `CameraAnimator`: `play(path, onFinished)`, `flyTo(to, durationSeconds = 0.7f)` from
  wherever the camera is, `snapTo`, `advance(dt): CameraShot`, `interrupt(): CameraShotVelocity`.
  Without a `SceneView`, drive it yourself: `cameraNode.transform = animator.advance(dt).transform()`.
- Hand-off: an inner manipulator that implements `CameraShotSink` gets `takeOver(shot, velocity)`
  on the first touch and carries on at that speed; any other manipulator (the default orbit one
  included) gets a 350 ms glide from the move's last frame onto its own pose.

**Pose keyframes — `CameraPosePath` and `CameraPathPlayer`.** Where `CameraPath` keys orbit
parameters, `CameraPosePath` keys free camera poses (`CameraPose(position, quaternion)`), so a
move can be a straight line through space — a tracking shot, a dolly — not only an arc around a
subject. Both implement `CameraTimeline` (`durationSeconds`, `loop`, `poseAt(seconds)`), a
pure function of time: the same time always gives the same pose, which is what a scrubber and
a fixed-step offline render rely on. The pose API is `@ExperimentalSceneViewApi` (opt in with
`@OptIn(ExperimentalSceneViewApi::class)`); `CameraPath` stays stable, and so does reading a
`CameraTimeline`'s `durationSeconds` and `loop`, but calling its `poseAt` requires the opt-in, and
so does implementing one (`@SubclassOptInRequired`).

```kotlin
val path = remember(bounds, aspect) {                  // remember it: a new path per composition is wasted work
    CameraPosePath.orbit(                              // one turn, framed from the subject's box and the FOV
        bounds = bounds,
        verticalFovDegrees = verticalFovDegreesForFocalLength(28.0),
        aspect = aspect,                               // the 3D view's width / height
        durationSeconds = 12f,
    )
}
val player = rememberCameraPathPlayer(path)            // play(), pause(), toggle(), restart(), seekTo(s), speed, loop
SceneView(
    cameraNode = cameraNode,
    cameraManipulator = null,                          // the path owns the camera
    frameRatePolicy = FrameRatePolicy.Continuous(),
    onFrame = { nanos -> cameraNode.applyPose(player.advanceFrame(nanos)) },
) { … }
Slider(value = player.progress, onValueChange = { player.seekTo(it * player.durationSeconds) })
```

- `CameraPosePath(keyframes, interpolation = CatmullRom, easing = CameraEasing.Linear,
  pathEasing = null, lookAt = null, up = +Y, loop = false)`: positions are `Linear` or `CatmullRom`
  (passes each `CameraPoseKeyframe(pose, seconds, easing)` on time, velocity continuous across
  an un-eased key, tangents capped so a pause — a key repeating its neighbor's position — is
  not overshot; a turn back of more than 120°, a there-and-back included, stops on its key,
  a turn of 120° or less, a right angle included, flows through it; two keys at one time are
  a cut); rotations slerp the short way, per segment, so
  angular speed can jump at a key. A keyframe's `easing` shapes the segment that
  leaves it, `easing` is the default for every segment, `pathEasing` remaps the whole timeline.
  `lookAt` keeps the camera aimed at a point instead of slerping; passing straight over it
  flips the roll. Times count from the first key.
- Presets: `orbit(bounds, verticalFovDegrees, aspect, durationSeconds, turns, elevationDegrees,
  startAzimuthDegrees, padding, loop = true, keyframesPerTurn = 32)` (radius from
  `fitDistanceForBounds`, at most 1000 turns, at least 6 keys per turn; loops seamlessly on any
  number of turns, each lap of 1.5 turns starting where the last one ended), `travelling(from, distance, durationSeconds)` (along the camera's right axis, rotation
  held), `dolly(target, from, toDistance, durationSeconds)` (along the line of sight).
- `CameraPathPlayer` owns the playhead (`seconds`, `progress`, `isPlaying`, `isFinished`,
  Compose state) and the count of whole laps played; `advance(dt)` / `advanceFrame(nanos)` move it by wall-clock time, so 30 and
  120 fps reach the same pose at the same time. A new `timeline` keeps the playhead, wrapped or
  clamped into its duration at once, and sets `loop` only when the timeline's loop mode differs
  from the old one's. The player keeps a whole lap count and the time within the lap, so a
  `CameraPath.tour(turns = 1.5f)` or an `orbit(turns = 1.5f)` carries on lap after lap with no
  jump at the seam and is as exact after a week as on its first lap; other timelines are sampled
  within the lap. On such a fractional path `pose` equals `timeline.poseAt(seconds)` on the first
  lap only (lap two of 1.5 turns is half a turn on). `seconds` and `progress` stay within the lap,
  `seekTo` keeps the lap (`seekTo(durationSeconds)` shows the end of the current lap), turning
  `loop` off keeps the lap, a new timeline with another turn count applies its turn to the laps
  played (the camera can jump), and `restart()` — or `play()` on a finished player — goes back to
  lap 0 at time 0. For a fixed-rate render, call
  `timeline.poseAt(frame / fps)` directly. `CameraNode.applyPose(pose)` and
  `CameraNode.applyCameraTimeline(timeline, seconds)` write a pose; `CameraPose.lookingAt(eye,
  target)` and `CameraShot.toPose()` build one.

`CinematicHero` (below) and `applyCinematicOrbit` stay as they are: a hero is scroll-driven,
these are time-driven. Pick the animator when the move has a beginning and an end.

---

## Gestures

```kotlin
SceneView(
    onGestureListener = rememberOnGestureListener(
        onDown = { event, node -> },
        onShowPress = { event, node -> },
        onSingleTapUp = { event, node -> },
        onSingleTapConfirmed = { event, node -> },
        onDoubleTap = { event, node -> node?.let { it.scale = Scale(2f) } },
        onDoubleTapEvent = { event, node -> },
        onLongPress = { event, node -> },
        onContextClick = { event, node -> },
        onScroll = { e1, e2, node, distance -> },
        onFling = { e1, e2, node, velocity -> },
        // Move / rotate / scale callbacks take (detector, event, node) — three params.
        onMove = { detector, e, node -> },
        onMoveBegin = { detector, e, node -> },
        onMoveEnd = { detector, e, node -> },
        onRotate = { detector, e, node -> },
        onRotateBegin = { detector, e, node -> },
        onRotateEnd = { detector, e, node -> },
        onScale = { detector, e, node -> },
        onScaleBegin = { detector, e, node -> },
        onScaleEnd = { detector, e, node -> }
    ),
    onTouchEvent = { event, hitResult -> false }
)
```

---

## Math Types

```kotlin
import io.github.sceneview.math.Position   // Float3, meters
import io.github.sceneview.math.Rotation   // Float3, degrees
import io.github.sceneview.math.Scale      // Float3
import io.github.sceneview.math.Direction  // Float3, unit vector
import io.github.sceneview.math.Size       // Float3
import io.github.sceneview.math.Transform  // Mat4
import io.github.sceneview.math.Color      // Float4

Position(x = 0f, y = 1f, z = -2f)
Rotation(y = 90f)
Scale(1.5f)          // uniform
Scale(x = 2f, y = 1f, z = 2f)

// Constructors
Transform(position = Position(0f), quaternion = Quaternion(), scale = Scale(1f))
Transform(position = Position(0f), rotation = Rotation(y = 90f), scale = Scale(1f))
colorOf(r = 1f, g = 0f, b = 0f, a = 1f)

// Conversions — Rotation (Euler degrees) ⇄ Quaternion
val quaternion = Rotation(y = 90f).toQuaternion(order = RotationsOrder.ZYX)
val rotation = quaternion.toRotation(order = RotationsOrder.ZYX)
```

---

## Surface Types

```kotlin
SceneView(surfaceType = SurfaceType.Surface)          // SurfaceView, best perf (default)
SceneView(surfaceType = SurfaceType.TextureSurface, isOpaque = false)  // TextureView, alpha
```

---

## Capture the scene — photo and MP4 (SceneRecorder, no MediaProjection)

`SceneRecorder` (`io.github.sceneview.capture.SceneRecorder`) turns a `SceneView` or `ARSceneView` into a **shareable photo or video of exactly what the scene renders** — in AR, the camera feed and the virtual content composited. Never your Compose UI, no MediaProjection consent dialog, no `mediaProjection` foreground service. Built on `SurfaceMirrorer` (below), which stays available for custom encoders.

```kotlin
import io.github.sceneview.capture.VideoSettings
import io.github.sceneview.capture.rememberSceneRecorder

@Composable
fun CapturableARScreen() {
    val recorder = rememberSceneRecorder()
    val scope = rememberCoroutineScope()

    ARSceneView(  // or SceneView(...) — same parameter
        modifier = Modifier.fillMaxSize(),
        surfaceMirrorer = recorder.surfaceMirrorer,
    ) { /* nodes */ }

    // Photo: full-resolution PixelCopy of the scene, JPEG (default) or PNG.
    Button(onClick = { scope.launch { val file: File? = recorder.savePhoto() } }) { Text("Photo") }

    // Video: H.264 MP4, 1080p at 30 fps by default, optional mic, optional time limit.
    Button(onClick = {
        if (recorder.isRecording) {
            recorder.stopRecording()                       // -> SceneRecording? (file, size, duration)
        } else {
            recorder.startRecording(settings = VideoSettings(recordAudio = true, maxDurationMillis = 30_000))
        }
    }) { Text(if (recorder.isRecording) "Stop ${recorder.elapsedMillis / 1000}s" else "Record") }
}
```

Key facts:
- **Photo** — `suspend fun takePhoto(): Bitmap?` (view-sized, full resolution) and `suspend fun savePhoto(file: File? = null, format: PhotoFormat = JPEG, quality: Int = 95): File?`. `PixelCopy` of the `SurfaceView` (the GPU buffer: camera feed included, Compose views over it excluded), `TextureView.getBitmap()` for a texture-view scene. `null` before the first frame. Main-safe suspend functions.
- **Video** — `startRecording(file = newCaptureFile("mp4"), settings = VideoSettings()): Boolean`, `stopRecording(): SceneRecording?`. Main thread. The video keeps the view's aspect ratio inside a `maxLongEdge × maxShortEdge` box (default 1920 × 1080) turned like the view, edges aligned for H.264; when the encoder refuses that size it steps down through 1080p, 720p, 540p, 360p, never above the requested box. It is a second render of the scene, not a screen copy: a small view still records at 1080p.
- **Microphone** — `VideoSettings(recordAudio = true)` records AAC mono when the app holds `RECORD_AUDIO` at start; without it, or when another app holds the microphone, the video is recorded silent and `SceneRecording.hasAudio` is `false` (the recorder never asks for the permission).
- **Time limit** — `VideoSettings(maxDurationMillis = …)`: the recording stops by itself and `SceneRecording.reachedMaxDuration` is `true`. `onRecordingFinished: (SceneRecording?) -> Unit` fires on every stop, manual or automatic (`null` = nothing usable was written; see `lastError`).
- **Automatic stops** — a recording also ends, file finalized and `onRecordingFinished` called, when the scene feeding it leaves composition or stops using `recorder.surfaceMirrorer`, and — with `rememberSceneRecorder()` — when the screen reaches `Lifecycle.Event.ON_STOP` (background, screen off): the scene stops rendering there. `rememberSceneRecorder(lifecycle = …)` picks another lifecycle.
- **Watermark** — `recorder.overlay = CaptureOverlay { canvas, width, height -> … }` draws on every photo and every video frame, never on the live view. Size it from `width`/`height`. Videos get it on API 29+ (one OpenGL ES pass over the mirrored scene; the overlay is drawn on a software canvas, so no `HARDWARE` bitmaps and no `drawRenderNode`); below, the video is recorded without it and `SceneRecording.hasOverlay` is `false`.
- **Compose state** — `isRecording`, `elapsedMillis` (ticks every 250 ms), `lastRecording`, `lastError`, `overlay`, `onRecordingFinished` are snapshot state.
- **Files** — `newCaptureFile(extension)` = `getExternalFilesDir(null)/captures/scene_<timestamp>.<ext>`, or `filesDir/captures/` without external files storage (no storage permission). Share through your `FileProvider`.
- `rememberSceneRecorder()` releases the recorder (and stops a running recording) when it leaves composition. Outside Compose: `SceneRecorder(context)`, then `release()`.

### Lower level: SurfaceMirrorer

`SurfaceMirrorer` (`io.github.sceneview.utils.SurfaceMirrorer`, #2626) copies every rendered frame GPU-side onto additional `Surface`s — what `SceneRecorder` uses for video. Pass `rememberSurfaceMirrorer()` to `SceneView`/`ARSceneView(surfaceMirrorer = …)`, then attach your own encoder surface (a `MediaCodec`, an RTMP streamer, a second display):

```kotlin
fun startStreaming(surfaceMirrorer: SurfaceMirrorer, encoderSurface: android.view.Surface) {
    surfaceMirrorer.startMirroring(encoderSurface, width = 1280, height = 720)  // any thread, JNI-free
}

fun stopStreaming(surfaceMirrorer: SurfaceMirrorer, encoderSurface: android.view.Surface) {
    surfaceMirrorer.stopMirroring(encoderSurface)  // main thread, before stopping the encoder
}
```

Key facts:
- `startMirroring(surface, left = 0, bottom = 0, width = null, height = null)` — `width`/`height` are the destination rectangle on the surface; `null` defaults to the scene view's size. The frame is letterboxed to preserve aspect ratio. A scene that rendered on demand and went idle is woken for the new mirror.
- `stopMirroring(surface)` — idempotent; a surface is identified by instance. Main thread (Filament rule).
- Multiple surfaces can be mirrored at once (e.g. recorder + live preview/RTMP encoder).
- The mirror copy runs only while frames render — pausing the lifecycle pauses the feed.
- Don't confuse with **AR Recording & Playback** below: `ARRecorder` records an ARCore *dataset* MP4 (camera + sensor tracks, for session replay/debugging — virtual content is NOT in the video). `SceneRecorder` / `SurfaceMirrorer` record the *rendered* scene — the shareable video with virtual content composited.

Sample: the Android demo app's `DemoScaffold` "Take photo" and "Record video" actions (`samples/android-demo/.../recording/SceneCapture.kt`: watermark, open and share), shown on `cosmos` and on AR `finger-drawing`; the retired `video-recording` id opens them.

---

## Android Advanced APIs

### SceneRenderer

`SceneRenderer` encapsulates the Filament surface lifecycle and render-frame pipeline. Both `SceneView` (3D) and `ARSceneView` (AR) share the same surface management and frame-presentation code through this class.

```kotlin
class SceneRenderer(engine: Engine, view: View, renderer: Renderer) {
    val isAttached: Boolean               // true when a swap chain is ready
    var onSurfaceResized: ((width: Int, height: Int) -> Unit)?
    var onSurfaceReady: ((viewHeight: () -> Int) -> Unit)?
    var onSurfaceDestroyed: (() -> Unit)?

    fun attachToSurfaceView(surfaceView: SurfaceView, isOpaque: Boolean, context: Context, display: Display, onTouch: ((MotionEvent) -> Unit)? = null)
    fun attachToTextureView(textureView: TextureView, isOpaque: Boolean, context: Context, display: Display, onTouch: ((MotionEvent) -> Unit)? = null)
    fun renderFrame(frameTimeNanos: Long, shouldPresent: (() -> Boolean)? = null, onBeforeRender: () -> Unit): Boolean  // true when a frame reached the surface
    fun applyResize(width: Int, height: Int)
    fun destroy()
}
```

Typical composable usage:
```kotlin
val sceneRenderer = remember(engine, renderer) { SceneRenderer(engine, view, renderer) }
DisposableEffect(sceneRenderer) { onDispose { sceneRenderer.destroy() } }
```

### NodeGestureDelegate

`NodeGestureDelegate` handles all gesture detection and callback logic for a `Node`. Gesture callbacks (e.g. `node.onTouch`, `node.onSingleTapConfirmed`) are forwarded through this delegate. Access it directly when you need to batch-configure callbacks or inspect `editingTransforms`:

```kotlin
// Preferred — set callbacks directly on the node (delegates internally):
node.onSingleTapConfirmed = { e -> true }
node.onMove = { detector, e, worldPosition -> true }

// Advanced — access the delegate directly:
node.gestureDelegate.editingTransforms  // Set<KProperty1<Node, Any>> currently being edited
node.gestureDelegate.onEditingChanged = { transforms -> /* transforms changed */ }
```

Available callbacks on `NodeGestureDelegate` (and mirrored on `Node`):
`onTouch`, `onDown`, `onShowPress`, `onSingleTapUp`, `onScroll`, `onLongPress`, `onFling`,
`onSingleTapConfirmed`, `onDoubleTap`, `onDoubleTapEvent`, `onContextClick`,
`onMoveBegin`, `onMove`, `onMoveEnd`,
`onRotateBegin`, `onRotate`, `onRotateEnd`,
`onScaleBegin`, `onScale`, `onScaleEnd`,
`onEditingChanged`, `editingTransforms`.

### NodeAnimationDelegate

`NodeAnimationDelegate` handles smooth (interpolated) transform animation for a `Node`. Access via `node.animationDelegate`:

```kotlin
// Preferred — use Node property aliases:
node.isSmoothTransformEnabled = true
node.smoothTransformSpeed = 5.0f      // higher = faster convergence
node.smoothTransform = targetTransform
node.onSmoothEnd = { n -> /* reached target */ }

// Advanced — access the delegate directly:
node.animationDelegate.smoothTransform = targetTransform
```

The per-frame interpolation uses slerp. Once the transform reaches the target (within 0.001 tolerance), `onSmoothEnd` fires and the animation clears.

### NodeState

`NodeState` is an immutable snapshot of a `Node`'s observable state. Use it for ViewModel-driven UI or save/restore patterns:

```kotlin notest type-shape listing — mirrors the shipped io.github.sceneview.node.NodeState (re-declaring it here would shadow the real one)
data class NodeState(
    val position: Position = Position(),
    val quaternion: Quaternion = Quaternion(),
    val scale: Scale = Scale(1f),
    val isVisible: Boolean = true,
    val isEditable: Boolean = false,
    val isTouchable: Boolean = true
)
```

```kotlin
// Capture current state
val state: NodeState = node.toState()

// Restore state
node.applyState(state)
```

### ARPermissionHandler

`ARPermissionHandler` abstracts camera permission and ARCore availability checks away from `ComponentActivity`, enabling testability:

```kotlin
interface ARPermissionHandler {
    fun hasCameraPermission(): Boolean
    fun requestCameraPermission(onResult: (granted: Boolean) -> Unit)
    fun shouldShowPermissionRationale(): Boolean
    fun openAppSettings()
    fun checkARCoreAvailability(): ArCoreApk.Availability
    fun requestARCoreInstall(userRequestedInstall: Boolean): Boolean
}

// Production implementation backed by ComponentActivity:
class ActivityARPermissionHandler(activity: ComponentActivity) : ARPermissionHandler
// ARScene builds its own handler when `permissionHandler` is left out: one registration per
// AR view, released with it. Build one yourself only if you must — this constructor registers
// under one activity-wide key that is never unregistered, so keep AT MOST ONE per activity.
```

---

## sceneview-core (KMP)

`sceneview-core` is a Kotlin Multiplatform module containing platform-independent logic shared between Android and iOS. It targets `jvm("android")`, `iosArm64`, `iosSimulatorArm64`, and `iosX64`. It depends on `dev.romainguy:kotlin-math:1.8.0` (exposed as `api`).

The `sceneview` Android module depends on `sceneview-core` via `api project(':sceneview-core')`, so all types below are available transitively.

### Math type aliases

All defined in `io.github.sceneview.math`:

| Type alias | Underlying type | Semantics |
|---|---|---|
| `Position` | `Float3` | World position in meters |
| `Position2` | `Float2` | 2D position |
| `Rotation` | `Float3` | Euler angles in degrees |
| `Scale` | `Float3` | Scale factors |
| `Direction` | `Float3` | Unit direction vector |
| `Size` | `Float3` | Dimensions |
| `Transform` | `Mat4` | 4x4 transform matrix |
| `Color` | `Float4` | RGBA color (r, g, b, a) |

```kotlin notest API-shape listing — `receiver.member(args): ReturnType` reference notation, not statements
Transform(position, quaternion, scale)
Transform(position, rotation, scale)
colorOf(r, g, b, a)

Rotation.toQuaternion(order = RotationsOrder.ZYX): Quaternion
Quaternion.toRotation(order = RotationsOrder.ZYX): Rotation
FloatArray.toPosition() / .toRotation() / .toScale() / .toDirection() / .toColor()

lerp(start: Float3, end: Float3, deltaSeconds: Float): Float3
slerp(start: Transform, end: Transform, deltaSeconds: Double, speed: Float): Transform

Float.almostEquals(other: Float): Boolean
Float3.equals(v: Float3, delta: Float): Boolean
```

### Color utilities

`io.github.sceneview.math.Color` extensions:

```kotlin notest API-shape listing — `receiver.member(args): ReturnType` reference notation, not statements
Color.toLinearSpace(): Color
Color.toSrgbSpace(): Color
Color.luminance(): Float
Color.withAlpha(alpha: Float): Color
Color.toHsv(): Float3
hsvToRgb(h: Float, s: Float, v: Float): Color
lerpColor(start: Color, end: Color, fraction: Float): Color
```

### Animation API

`io.github.sceneview.animation`:

```kotlin
// Easing functions — (Float) -> Float mappers for [0..1]
Easing.Linear
Easing.EaseIn       // cubic
Easing.EaseOut      // cubic
Easing.EaseInOut    // cubic
Easing.spring(dampingRatio = 0.5f, stiffness = 500f)

// Property animation state machine
val state = AnimationState(
    startValue = 0f, endValue = 1f,
    durationSeconds = 0.5f,
    easing = Easing.EaseOut,
    playbackMode = PlaybackMode.ONCE  // ONCE | LOOP | PING_PONG
)
val next = animate(state, deltaSeconds)
next.value      // current interpolated value
next.fraction   // eased fraction
next.isFinished // true when done (ONCE mode)

// Spring animator — damped harmonic oscillator
val spring = SpringAnimator(config = SpringConfig.BOUNCY)
// Presets: SpringConfig.BOUNCY, SMOOTH, STIFF
// Custom: SpringConfig(stiffness = 400f, dampingRatio = 0.6f, initialVelocity = 0f)
val value = spring.update(deltaSeconds)
spring.isSettled
spring.reset()
```

Time utilities:

```kotlin notest API-shape listing — function-signature reference notation, not statements
frameToTime(frame: Int, frameRate: Int): Float
timeToFrame(time: Float, frameRate: Int): Int
fractionToTime(fraction: Float, duration: Float): Float
timeToFraction(time: Float, duration: Float): Float
secondsToMillis(seconds: Float): Long
millisToSeconds(millis: Long): Float
frameCount(durationSeconds: Float, frameRate: Int): Int
```

Light cues — brightness curves for animated lights and emissive surfaces. Each is a pure
function of time returning a level, `0` (dark) to `1` (full): multiply a light's intensity or a
material's `emissiveStrength` by it in `SceneView(onFrame = …)`. No state, no allocation, so a
paused clock holds the picture and a test can assert any frame:

```kotlin notest API-shape listing — function-signature reference notation, not statements
LightCues.ignition(seconds: Float, startSeconds: Float = 0f, durationSeconds: Float = 0.8f, seed: Int = 0): Float  // neon striking: 0, flickers, then 1
LightCues.fadeIn(seconds: Float, startSeconds: Float = 0f, durationSeconds: Float = 0.6f, easing: (Float) -> Float = Easing.EaseOut): Float
LightCues.breathe(seconds: Float, periodSeconds: Float = 3f, floor: Float = 0.6f): Float  // slow pulse between floor and 1
LightCues.blink(seconds: Float, periodSeconds: Float = 1f, duty: Float = 0.5f, softness: Float = 0.06f): Float  // beacon, hazard light
LightCues.flash(seconds: Float, periodSeconds: Float, offsetSeconds: Float = 0f, attackSeconds: Float = 0.05f, releaseSeconds: Float = 0.35f): Float  // 0 except a brief flash; add it to a base level
LightCues.glitch(seconds: Float, everySeconds: Float = 6f, lengthSeconds: Float = 0.22f, depth: Float = 0.15f, seed: Int = 0): Float  // 1 except a short stutter
```

### Geometry generators

`io.github.sceneview.geometries` — pure functions returning `GeometryData(vertices, indices)`:

```kotlin
generateCube(size: Float3 = Float3(1f), center: Float3 = Float3(0f)): GeometryData
generateSphere(radius: Float = 1f, center: Float3 = Float3(0f), stacks: Int = 24, slices: Int = 24): GeometryData
generateCylinder(radius: Float = 1f, height: Float = 2f, center: Float3 = Float3(0f), sideCount: Int = 24): GeometryData
generatePlane(size: Float2 = Float2(1f), center: Float3 = Float3(0f), normal: Float3 = Float3(y = 1f)): GeometryData
generateLine(start: Float3 = Float3(0f), end: Float3 = Float3(x = 1f)): GeometryData
generatePath(points: List<Float3>, closed: Boolean = false): GeometryData
generateShape(polygonPath: List<Float2>, polygonHoles: List<Int>, delaunayPoints: List<Float2>,
    normal: Float3, uvScale: Float2, color: Float4?): GeometryData

// Additional generators (same GeometryData return):
generateIcosphere(radius: Float = 1f, center: Float3 = Float3(0f), subdivisions: Int = 2): GeometryData
generateTorus(majorRadius: Float = 1f, minorRadius: Float = 0.3f, center: Float3 = Float3(0f),
    majorSegments: Int = 24, minorSegments: Int = 12): GeometryData
generateCapsule(radius: Float = 0.5f, height: Float = 2f, center: Float3 = Float3(0f),
    slices: Int = 24, hemisphereStacks: Int = 8, cylinderStacks: Int = 1): GeometryData
generateExtrude(crossSection: List<Float2>, path: List<Float3>, closed: Boolean = false): GeometryData
generateLathe(profile: List<Float2>, center: Float3 = Float3(0f), segments: Int = 24, closed: Boolean = true): GeometryData
generateRoundedCube(size: Float3 = Float3(1f), radius: Float = 0.1f, center: Float3 = Float3(0f), segments: Int = 4): GeometryData
generateHeightmap(width: Float = 10f, depth: Float = 10f, center: Float3 = Float3(0f),
    segmentsX: Int = 64, segmentsZ: Int = 64, heightFunction: (Float, Float) -> Float = { _, _ -> 0f }): GeometryData
generatePerlinTerrain(...): GeometryData   // procedural Perlin-noise heightmap terrain
```

### Collision system

`io.github.sceneview.collision`:

| Class | Description |
|---|---|
| `Vector3` | 3D vector with arithmetic, dot, cross, normalize, lerp |
| `Quaternion` | Rotation quaternion with multiply, inverse, slerp |
| `Matrix` | 4x4 matrix (column-major float array) |
| `Ray` | Origin + direction, `getPoint(distance)` |
| `RayHit` | Hit result with distance and world position |
| `Sphere` | Center + radius collision shape |
| `Box` | Center + size + rotation collision shape |
| `Plane` | Normal + constant collision shape |
| `CollisionShape` | Base class — `rayIntersection(ray, rayHit): Boolean` |
| `Intersections` | Static tests: sphere-sphere, box-box, ray-sphere, ray-box, ray-plane |

The Android `CollisionSystem` (in `sceneview` module) exposes `hitTest()` for screen-space and ray-based queries:
```kotlin
// Preferred API — every overload returns List<HitResult>
val fromTouch = collisionSystem.hitTest(motionEvent)              // from touch event
val fromPixels = collisionSystem.hitTest(xPx, yPx)                // screen pixels
val fromViewPos = collisionSystem.hitTest(viewPosition = Float2(0.5f, 0.5f))  // normalized [0..1]
val fromRay = collisionSystem.hitTest(                            // explicit kotlin-math Ray
    ray = Ray(origin = Position(0f), direction = Direction(z = -1f))
)

// Deprecated forerunners: `raycast(ray)` → `hitTest(ray).firstOrNull()`,
// `raycastAll(ray)` → `hitTest(ray)`.

// HitResult properties: `node` throws IllegalStateException if the result was
// reset — prefer `nodeOrNull`, which returns null instead of throwing.
val hitNode: Node? = fromTouch.firstOrNull()?.nodeOrNull
```

A renderable node's collider tracks its geometry: every `updateGeometry(...)` overload
re-derives `collisionShape` from the new bounding box, so a node resized after construction
picks at the size it renders at (#3194) — no manual refresh needed.

```kotlin
import io.github.sceneview.collision.Box       // NOT geometries.Box — the collider type
import io.github.sceneview.collision.Vector3

val material = materialLoader.createColorInstance(Color.Gray)
val cube = CubeNode(engine, size = Size(1.0f), materialInstance = material)
cube.updateGeometry(size = Size(3.0f))   // collider follows: hit-tests at 3, not 1

// Assigning your own collider opts the node out of that refresh — it is yours and
// survives any later updateGeometry. `null` is a valid choice: the node stops picking.
cube.collisionShape = Box(Vector3(10f, 10f, 10f), Vector3.zero())  // (size, center)
cube.updateCollisionShape()              // opt back in: re-derive, and resume tracking
```

### Triangulation

| Class | Purpose |
|---|---|
| `Earcut` | Polygon triangulation (with holes) — returns triangle indices |
| `Delaunator` | Delaunay triangulation — computes Delaunay triangles from 2D points |

---

## Compose Multiplatform (sceneview-compose)

One composable from `commonMain`, several renderers underneath. Artifact:
`io.github.sceneview:sceneview-compose:4.82.1` — on Maven Central since 4.27.0, released
in lock-step with `sceneview`. 4.26.0 and earlier do NOT contain this module — never
emit a version below 4.27.0 for it.

**SCOPE — read before using.** This module is the *viewer subset* and will not grow past
it: load a model, orbit it, light it, tap it. It is NOT a portable version of the full
SDK. The honest intersection of Filament / RealityKit / Filament.js is 5 node types (this
module covers 4 of them — SpatialAudio is deliberately out of the viewer case) out
of Android's 27.

**NOT available here — use the platform-native API instead:**

| Need | Use |
|---|---|
| **AR (anything)** | `arsceneview` on Android, `ARSceneView` on Apple. 77 of 178 `arsceneview` files import ARCore directly (58 under src/main); there is no honest common shape |
| Custom materials, shaders, post-processing | platform-native API |
| Splat, Video, View, ContactShadow, Physics, Text nodes | platform-native API |

**Renderer + status per platform** (do NOT generate code assuming iOS renders without
the host factory — it draws a visible "not available yet" notice until registered):

| Platform | Renderer | Status |
|---|---|---|
| Android | Filament, delegates to `SceneView { }` | Implemented |
| iOS | RealityKit via `SceneViewSwift` | Implemented — needs a one-time app registration, see below |
| Desktop (JVM) | Filament via Maven filament-kmp (offscreen → Skia). JDK 21+ | Implemented |

**iOS requires one registration call.** A KMP module cannot depend on a Swift Package, so
the app supplies the renderer:

**Do NOT hand-roll the `UIView`.** `SceneViewSwift` ships it: `SVSceneViewerHostView`
(`SceneViewerHostView` in Swift), configured through the primitives on
`SVSceneViewerConfiguration`. The factory is a field-by-field copy plus two callbacks.

```kotlin notest iosMain-only — platform.UIKit.UIView has no Android counterpart
// iosMain, before the first SceneViewer composes
SceneViewerBridge.factory = object : SceneViewerViewFactory {
    override fun create(spec: SceneViewerSpec): UIView =
        SVSceneViewerHostView().also { host ->
            // Set the callbacks ONCE, here. `spec`'s lambdas already forward to the
            // latest Compose state, so re-assigning them on every update buys nothing.
            host.onTap = { hit, x, y, z, distance -> spec.onTap(hit, x, y, z, distance) }
            host.onCameraMoved = { distance, azimuth, elevation ->
                spec.onCameraMoved(distance, azimuth, elevation)
            }
            host.applyConfiguration(spec.toConfiguration())
        }

    override fun update(view: UIView, spec: SceneViewerSpec) {
        // Mutate, never recreate: rebuilding reloads the model and discards wherever
        // the user had orbited to.
        (view as SVSceneViewerHostView).applyConfiguration(spec.toConfiguration())
    }
}

// Copy each SceneViewerSpec field onto SVSceneViewerConfiguration — modelAssetPath,
// modelURLString, modelBytes, cameraTargetX/Y/Z, cameraDistance,
// cameraAzimuthDegrees, cameraElevationDegrees, cameraGesturesEnabled, the
// lightDirection*/lightIntensity/ambientIntensity/castShadows group, and the
// environment* group. Angles cross in DEGREES; the Swift side converts to radians.
```

Without a registered factory, `SceneViewer` draws a visible "no renderer registered"
notice.

**The host carries more than `sceneview-compose` uses.** The same
`SceneViewerHostView` drives the Flutter plugin and the React Native module's 3D path,
so `SVSceneViewerConfiguration` has members a Compose caller never needs. They are
additive — leave them alone and the single-model behavior above is unchanged — but an
AI extending a bridge should know they exist (v4.27.0+):

| Member | What it is for |
|---|---|
| `models: [SVSceneViewerModel]` | Several models at once. Wins over the single-model fields when non-empty; empty resolves the single-model fields into a one-element list through the same reconciliation. Each entry carries its own `identity`, which is what keeps two copies of one asset path as two models |
| `cameraControlMode: String` | `"orbit"` (default), `"pan"`, `"firstPerson"`. Anything else falls back to orbit rather than rendering nothing |
| `autoCenterContent: Bool` | Fit-to-bounds on the first stable frame. Defaults to `false`, because the fit owns the orbit radius and would overwrite a caller-authored distance. Callers that author no camera turn it on |
| `cameraPoseAuthored: Bool` | Defaults to `true`. Set it to `false` when the caller has no camera at all: `applyConfiguration` then applies no pose, instead of re-asserting the default one on every call and snapping the camera away from wherever the user orbited to |

`SceneViewerHostView.onTapEntity: ((SceneTapHit, Entity?) -> Void)?` is a Swift-only
companion to the `@objc` `onTap`, handing over the `SceneTapHit` rather than five
primitives, plus the **model root** the hit entity sits inside — the direct child of the
content root, which is the entity `SVSceneViewerModel.nodeName` was written on. It is
`nil` when the tap resolved outside every configured model. Resolving the model root in
the host is what makes a tap report the model: `SpatialTapGesture` hands back the deepest
hit entity, so `hit.entity.name` is an asset-internal mesh name for any asset that names
its meshes (a tap on `black_dragon.usdz` reported `skin0`). Not reachable from Kotlin;
use `onTap` there.

`sceneViewerModelFileName(_ path: String) -> String` is a Swift-only free function in the
same module — the derivation a bridge should use to name a model, rather than rolling its
own. It strips any query and fragment *before* taking the last path component, so a remote
source (`SVSceneViewerModel.urlString` accepts a remote `.usdz`) cannot leak a CDN
signature into the reported name: `https://cdn/robot.glb?sig=SIG&v=1.2` gives `robot.glb`,
not `robot.glb?sig=SIG&v=1`. It keeps the extension — strip it at the report — and it is
public only because both bridges are separate modules. Not `@objc`, so not reachable from
Kotlin.

Targets: `androidTarget`, `jvm("desktop")`, `iosArm64`, `iosSimulatorArm64`. No `iosX64`
— Compose Multiplatform 1.12.0 publishes no such variant.

### The whole public API

```kotlin
@Composable
fun SceneViewer(
    model: ModelSource,
    modifier: Modifier = Modifier,
    camera: CameraState = rememberCameraState(),
    lighting: Lighting = Lighting(),
    environment: EnvironmentSource = EnvironmentSource.Default,
    onTap: ((ModelHit?) -> Unit)? = null,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null,
    onError: ((SceneViewerError) -> Unit)? = null,
)
```

| Type | Values |
|---|---|
| `ModelSource` | `Asset(path)` · `Bytes(bytes)` · `Url(url)` |
| `EnvironmentSource` | `Default` · `Color(r, g, b, alpha = 1f)` · `Hdr(path, showSkybox = true)` |
| `Lighting` | `direction: Float3` · `intensity: Float` (lux) · `ambientIntensity: Float` · `castShadows: Boolean` |
| `ModelHit` | `position: Float3` · `distance: Float` |
| `SceneViewerError` | `message: String` · `cause: Throwable?` |
| `CameraState` | `target` · `distance` · `azimuth` · `elevation` (degrees) · `gesturesEnabled` |

Helpers: `rememberCameraState(target, distance, azimuth, elevation)` (saved across
config changes) and `rememberUnsavedCameraState(...)`.

```kotlin
// commonMain — compiles and runs on Android today
@Composable
fun ModelScreen() {
    val camera = rememberCameraState(distance = 4f, elevation = 15f)

    SceneViewer(
        model = ModelSource.Asset("models/toy_car.glb"),
        modifier = Modifier.fillMaxSize(),
        camera = camera,
        lighting = Lighting(intensity = 80_000f, castShadows = true),
        environment = EnvironmentSource.Hdr("environments/studio.hdr"),
        onTap = { hit -> if (hit != null) println("hit at ${hit.position}") },
        onError = { error -> println("load failed: ${error.message}") },
    )
}
```

Gotchas:
- **A failed load is invisible without `onError`.** The viewport keeps showing the
  environment, which is pixel-identical to a load still in progress. `onError` is opt-in;
  without it the only trace is the platform log under the `SceneViewer` tag. It fires for
  an exception (missing asset, HTTP error, size cap) *and* for a loader answering "no
  model" without throwing (a malformed glTF/GLB that Filament refuses to parse), so
  `SceneViewerError.cause` is `null` in the second case. Always delivered on the **main
  thread**, including for a failed download — unlike `onFrame`, which is on the render
  thread — so a handler may touch UI directly. Raised on **Android and desktop**. The
  iOS Kotlin side raises none of its own, forwarding only what the host's Swift factory
  reports.
- `ModelSource.Asset` takes a path relative to the app's bundled assets and **rejects any
  URI scheme** — `content://`, `file://`, `https://` all throw `IllegalArgumentException`
  from `commonMain`, so the refusal is identical on every platform. Without that check
  Android's loader would dispatch on the scheme and read a private ContentProvider or an
  arbitrary local file, which is the hole `ModelSource.Url`'s http/https rule exists to
  close. Resolve a user-supplied or deep-linked string to `Url`, or read it yourself and
  pass `Bytes`.
- `ModelSource.Bytes` AND `ModelSource.Url` must be self-contained (GLB, or glTF with
  embedded resources). Only `Asset` resolves sibling resources; `Url` downloads exactly
  one file, so a `.gltf` referencing an external `.bin` or texture loads incomplete — and
  does so with no error raised at all, since an incomplete parse is not a failed one.
- `ModelSource.Url` accepts absolute http/https only. That check is in `commonMain`, so
  it holds on every platform. The connect/read timeouts and the 64 MB cap are **Android
  only** — they live in the Android downloader; on iOS the URL is handed to the
  app-supplied bridge, which owns its own fetching policy.
- Pixel output differs per platform: lighting maps approximately between Filament and
  RealityKit, and materials do not carry across engines. For a reproducible look, ship an
  HDR environment and use it everywhere.
- `EnvironmentSource.Hdr(showSkybox = false)` makes the viewport transparent so Compose
  content behind it shows through.

iOS-only divergences (RealityKit, not bugs — do not generate code that relies on the
Android behavior here):
- `onFrame` is **never invoked on iOS**. `SceneViewSwift` publishes no per-frame
  callback, and nothing is simulated in its place, so a frame counter never advances.
- Since 4.65.0, SceneViewSwift imports glTF 2.0 (`.glb` and `.gltf`) in the registered
  iOS host. Android, desktop and iOS can share a self-contained GLB that does
  not require Draco or meshopt compression. For JSON glTF bytes, set
  `modelBytesFileExtension = "gltf"` on the Swift host configuration. RealityKit
  loads USD and `.reality`.
- A tap that **misses** the model produces no `onTap` call at all on iOS, where Android
  calls back with `null`.
- `ModelHit.position` is the tapped entity's **bounds center** on iOS, not a true
  ray-surface intersection: RealityKit exposes no scene-space tap location outside
  visionOS.
- `EnvironmentSource.Color` still gets RealityKit's default image-based light on iOS
  (which is not exposed), where Android leaves the model lit by the key light alone.
  `Lighting.ambientIntensity` therefore applies only with `EnvironmentSource.Hdr`.
- `CameraState.distance` is clamped to `1…50` scene units on iOS, RealityKit's dolly
  envelope. The clamped value is written back into `CameraState`, so a clamp is visible
  in your state rather than a silent disagreement with the screen.
- `CameraState.azimuth`, `elevation`, `distance` and `gesturesEnabled` are otherwise
  fully two-way on iOS: gestures write into them and writes drive the camera.

Full rationale: `docs/docs/compose-multiplatform.md`.

---

## SceneView Web (Kotlin/JS + Filament.js)

Package: `sceneview-web` v4.82.1 — npm `sceneview-web`
Renderer: **Filament.js (WebGL2/WASM)** — same Filament engine as SceneView Android, compiled to WebAssembly.
Requires: Chrome 79+, Edge 79+, Firefox 78+ (WebGL2). Safari 15+ (WebGL2).

npm install:
```
npm install sceneview-web filament
```

Script-tag usage (no bundler):
```html
<script src="https://sceneview.dev/js/filament/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4/sceneview-web.js"></script>
```

After loading, the library registers itself on `window.sceneview`.

---

### ⚠️ Web API model — builder DSL, plus a minimal exported `NodeHandle`

**The Web target is still primarily a fire-and-forget builder DSL, but since slice 3
of #2024 it ALSO exports a minimal `NodeHandle` node surface to plain JS.** This is a
documented (and narrowing) divergence from SceneView Android
(`io.github.sceneview.node.Node`) and SceneView Apple (`SceneViewSwift` entities),
being closed incrementally (issue #2024, v5 milestone):

- Since slice 2 the module's Kotlin `ModelNode`/`GeometryNode` wrap renderable content,
  and since slice 2b `LightNode`/`CameraNode` wrap lights and camera-driving (the
  `light { }` DSL delegates to a retained `LightNode`). Those Kotlin node classes and the
  `addModelNode`/`addGeometryNode`/`addLightNode`/`addCameraNode` **Kotlin** factories are
  **still Kotlin-only — NOT exported to plain JS.**
- **Slice 3 / P4 exports the first plain-JS node surface: `NodeHandle`.** Plain-JS
  callers create a node via `sv.addNode()` / `sv.addCubeNode(size)` /
  `sv.addSphereNode(radius)` / `sv.addLightNode(type)` / `sv.addModelNode(url)`, keep the
  returned handle, and **address it after `create()`** — `setPosition` / `setRotation`
  (Euler degrees) / `setScale` / `setScaleUniform` / `setVisible` / `addChild` /
  `removeChild` / `getWorldPosition` / `centerOrigin` / `destroy`. This is the thing the
  builder DSL could never do: mutate content imperatively after the scene is built. It is
  a **minimal first slice** — no gestures, no collision, no transform object; those are
  additive later.
- **`centerOrigin(originX, originY, originZ)` — Android/iOS parity (#2763).** Aligns the
  AABB point selected by the normalized origin (`-1..1` per axis, `0` = AABB center) with
  the node origin, using the exact `-(center + origin * halfExtent) * scale` formula
  Android's `ModelNode.centerOrigin(Position)` uses (both compile the same
  `sceneview-core` KMP function, so the two platforms cannot numerically diverge — pinned
  by the `centerOriginGoldenVectors` table). `(0, -1, 0)` bottom-aligns; `(0, 1, 0)` hangs
  the model from the origin. A no-op on a non-model handle, or before the model has
  finished loading. Composes additively with the current position — call it once, right
  after `sv.addModelNode(url)` resolves.

The builder DSL below stays fully supported and is the simplest path for a static scene;
`NodeHandle` is the additive imperative surface for scenes that mutate at runtime.

| Concept | Android / iOS | Web (`sceneview-web`) |
|---|---|---|
| Add a model | `ModelNode(...)` added to a `Node` tree | builder `model("url.glb") { ... }` / `sceneView.loadModel(url)`, **or** plain-JS `sv.addModelNode(url)` → `Promise<NodeHandle>` |
| Add a primitive | `CubeNode` / `SphereNode` / … | builder `geometry { cube(); … }`, **or** plain-JS `sv.addCubeNode(size)` / `sv.addSphereNode(radius)` → `NodeHandle` |
| Add a light | `LightNode(...)` | builder `light { directional(); … }`, **or** plain-JS `sv.addLightNode("directional"\|"point"\|"spot")` → `NodeHandle` |
| Add a splat cloud | `SplatNode(splatCloud)` (#2646 P1) | plain-JS `sv.addSplatNode(url)` → `Promise<NodeHandle>` (`.ply` INRIA / `.spz` Niantic), **or** Kotlin/JS `SceneView.addSplatNode(url, onLoaded = …)` / `addSplatNode(splatCloud)` (#2646 P2) |
| Add an empty pivot / group | `Node()` | plain-JS `sv.addNode()` → `NodeHandle` (parent others under it with `addChild`) |
| Remove a node | `node.parent = null` / `node.destroy()` | plain-JS `sv.removeNode(handle)` or `handle.destroy()` (detaches + frees the Filament entity) |
| Configure the camera | `CameraNode(...)` | `camera { eye(...); target(...) }` (a `CameraConfig`) — **not** exported as a `NodeHandle` yet |
| Parent / child hierarchy | `node.parent = other` / `node.childNodes` | `handle.addChild(child)` / `handle.removeChild(child)` (exported since slice 3); builder-DSL content stays flat |
| Per-content transform | `node.position` / `node.rotation` / `node.scale` (mutable, reactive) | builder `*Config` sets it once (not re-mutable); a `NodeHandle` IS re-mutable via `setPosition` / `setRotation` / `setScale` |
| Transform inheritance | composed parent→child via Filament `TransformManager` | composed for `NodeHandle` parent/child (Filament `TransformManager`, same as Android); builder-DSL flat content is a world-space leaf |
| Center a model on its bounding box | `ModelNode(centerOrigin = Position(...))` / iOS `centerOrigin(normalized:)` | `handle.centerOrigin(originX, originY, originZ)` (#2763, model-node handles only) — same formula as Android/iOS |

**Correct Web code** — the builder DSL (simplest for a static scene):

```kotlin
// ✅ Web — builder DSL (Kotlin/JS)
SceneView.create(canvas, configure = {
    camera { eye(0.0, 1.5, 5.0); target(0.0, 0.0, 0.0) }
    light  { directional(); intensity(100_000.0) }
    model("models/toy_car.glb")
    geometry { cube(); size(1.0); position(2.0, 0.0, 0.0); color(1.0, 0.0, 0.0, 1.0) }
}) { sceneView -> sceneView.startRendering() }
```

**Correct Web code** — the exported `NodeHandle` surface (plain JS, mutate after build):

```js
// ✅ Web — plain-JS NodeHandle (window.sceneview.*, since slice 3 / P4)
sceneview.createViewer("canvas").then(function (sv) {
  var cube = sv.addCubeNode(1.0);            // → NodeHandle, content already in scene
  cube.setPosition(2, 0, 0);
  cube.setScaleUniform(1.5);
  cube.setVisible(false);                    // actually removes it from the scene

  sv.addModelNode("models/helmet.glb").then(function (model) {
    model.setRotation(0, 45, 0);             // Euler degrees
    model.centerOrigin(0, -1, 0);            // bottom-align — same formula as Android/iOS (#2763)
    model.addChild(cube);                    // re-parent — cube now follows the model
  });

  // sv.removeNode(cube) or cube.destroy() detaches + frees the Filament entity
});

// ❌ Still NOT exported to plain JS: the Kotlin ModelNode/LightNode/CameraNode classes
//    and the addGeometryNode/addCameraNode Kotlin factories. From JS use the NodeHandle
//    factories above.
```

The 4 `*Config` classes (`ModelConfig`, `GeometryConfig`, `LightConfig`, `CameraConfig`)
remain builder *inputs*, not scene-graph nodes. Full Web↔Android/iOS node parity
(`CameraNode` handle, collision, gestures, smooth transforms) continues under #2024:
slice 1 (Kotlin transform nodes), slice 2a/2b (content + light/camera nodes, Kotlin-only)
and now slice 3 / P4 (`NodeHandle` export + root-node centering) have shipped
incrementally after 4.20.0.

---

### SceneView (Kotlin/JS class — 3D scene)

```kotlin
// Primary entry point — Kotlin DSL
SceneView.create(
    canvas: HTMLCanvasElement,
    assets: Array<String> = emptyArray(),  // URLs to preload (KTX)
    configure: SceneViewBuilder.() -> Unit = {},
    onError: ((Throwable) -> Unit)? = null,  // init failed — wire to your reject path (init is async; a throw can't propagate)
    onReady: (SceneView) -> Unit
)

// Constants
SceneView.DEFAULT_IBL_URL   // neutral studio IBL (KTX)
SceneView.DEFAULT_SKYBOX_URL
```

Instance methods:
```kotlin
sceneView.loadModel(url: String, onLoaded: ((FilamentAsset) -> Unit)? = null)
sceneView.loadEnvironment(iblUrl: String, skyboxUrl: String? = null)
sceneView.loadDefaultEnvironment()           // neutral IBL, no skybox
sceneView.addLight(config: LightConfig)
sceneView.addGeometry(config: GeometryConfig)
sceneView.enableCameraControls(
    distance: Double = 5.0,
    targetX: Double = 0.0, targetY: Double = 0.0, targetZ: Double = 0.0,
    autoRotate: Boolean = false
): OrbitCameraController
sceneView.fitToModels(margin: Double = 1.0)  // auto-fit camera to bounding box; margin = iOS-style multiplier, 0.2…10
sceneView.resize(width: Int, height: Int)
sceneView.startRendering()
sceneView.requestRender()                    // repaint on the next tick of the running render loop
sceneView.stopRendering()
sceneView.destroy()                          // release all GPU resources

// Properties
sceneView.canvas: HTMLCanvasElement
sceneView.engine: Engine                     // Filament Engine
sceneView.renderer: Renderer
sceneView.scene: Scene
sceneView.view: View
sceneView.camera: Camera
sceneView.cameraController: OrbitCameraController?

// WebP textures: `loadModel` re-encodes embedded `EXT_texture_webp` images to PNG in the browser
// (createImageBitmap → canvas → toBlob) before `createAsset`, because Filament.js registers no
// `image/webp` texture provider (#3085) — same fix as Android's ModelLoader (#2305). A model with
// no WebP is passed through untouched. Not covered: WebP kept in separate `.webp` files beside a
// `.gltf` (reported with a console error). Partial-alpha texels round-trip with rounding error,
// because a canvas 2D context stores premultiplied colour.
sceneView.autoResize: Boolean = true
```

After changing a raw Filament handle, request a repaint so a settled scene shows the change.

```kotlin
sceneView.camera.setExposure(8.0, 1.0 / 125.0, 100.0)
sceneView.requestRender()
```

---

### SceneViewBuilder (DSL — configure block inside SceneView.create)

```kotlin
SceneView.create(canvas, configure = {
    camera {
        eye(0.0, 1.5, 5.0)        // camera position
        target(0.0, 0.0, 0.0)     // look-at point
        up(0.0, 1.0, 0.0)
        fov(45.0)                  // degrees
        near(0.1); far(1000.0)
        // Photometric exposure ONLY — aperture (f-stop), shutter (s), ISO.
        // Default f/12, 1/200s, ISO 200 (mirrors Android). Filament's camera is
        // physically based: there is no model-viewer-style relative exposure.
        exposure(aperture = 12.0, shutterSpeed = 1.0 / 200.0, sensitivity = 200.0)
    }
    light {
        directional()              // or: point() / spot()
        intensity(10_000.0)        // lux, read under the photometric exposure
        color(1.0f, 1.0f, 1.0f)
        direction(0.6f, -1.0f, -0.8f)
        // for point/spot: position(x, y, z)
    }
    model("models/toy_car.glb") {
        scale(1.0f)                // raw uniform local scale (like Android
                                   //  ModelNode(scale = Scale(value))); default 1f
        autoAnimate(true)          // play glTF animation 0 (default true);
                                   //  false renders the model static
        onLoaded { asset -> /* FilamentAsset */ }
    }
    geometry {
        cube()                     // or: sphere() / cylinder() / plane()
        size(1.0, 1.0, 1.0)       // cube: w/h/d; sphere/cylinder: use radius()/height()
        color(1.0, 0.0, 0.0, 1.0) // RGBA 0-1
        unlit()                    // optional — flat color, ignores all lighting
                                   //  (KHR_materials_unlit). For HUD overlays, gizmos,
                                   //  axes — anywhere PBR shading would fight the use case.
        position(0.0, 0.5, -2.0)
        rotation(0.0, 45.0, 0.0)  // Euler degrees
        scale(1.0)
    }
    environment("https://…/ibl.ktx", skyboxUrl = "https://…/sky.ktx") // custom IBL
    noEnvironment()                // skip IBL loading entirely
    cameraControls(true)           // orbit controls (default: true)
    autoRotate(true)               // auto-spin camera
    autoCenterContent(true)        // center loaded content on the camera target
                                   //  (default: true) — port of iOS autoCenterContent.
                                   //  Pass false for intentional off-center scenes.
}) { sceneView -> /* onReady */ }
```

Explicit `fov`, `near`, and `far` values win over automatic projection values. Unspecified or invalid values stay automatic independently; fitted content updates only the unspecified clip planes, and a custom FOV also adjusts the fit distance.

---

### OrbitCameraController

Attached automatically when `cameraControls(true)` (the default).
Mouse: left-drag = orbit, right-drag = pan, scroll = zoom. Touch: drag = orbit, pinch = zoom.

```kotlin
controller.theta            // horizontal angle (radians)
controller.phi              // vertical angle (radians)
controller.distance         // distance from target
controller.minDistance      // default 0.5
controller.maxDistance      // default 50.0
controller.autoRotate       // Boolean
controller.autoRotateSpeed  // radians per SECOND (default 30°/s) — frame-rate independent
controller.enableDamping    // inertia (default true)
controller.dampingFactor    // default 0.95
controller.rotateSensitivity // default 0.005
controller.zoomSensitivity   // default 0.1
controller.panSensitivity    // default 0.003
controller.target(x, y, z) // set look-at point
controller.update(deltaSeconds): Boolean // call each frame with the seconds since the previous one (automatic inside SceneView render loop); returns true if the camera moved this frame — the on-demand render gate repaints only when update() reports moved (#2332)
controller.dispose()
```

---

### JavaScript API (window.sceneview — from script-tag usage)

Both model helpers resolve after the initial model and its resources load. If the model fails to
load, they reject with the same error as `viewer.loadModel(url)`. The caller owns `error.viewer` and can call
`loadModel(url)` on it to retry, or `dispose()` when finished. Initialization errors have no viewer.

```js
const viewer = await sceneview.modelViewer(canvasId, modelUrl).catch(async error => {
  if (!error.viewer) throw error;
  try {
    await error.viewer.loadModel(fallbackUrl);
    return error.viewer;
  } catch (retryError) {
    error.viewer.dispose();
    throw retryError;
  }
});

// Use the same error handling with the explicit auto-rotate option.
// await sceneview.modelViewerAutoRotate(canvasId, modelUrl, autoRotate)

// 3MF (#3482) — a `.3mf` URL needs nothing extra; these are for raw bytes.
sceneview.isThreeMf(bytes)      // ArrayBuffer | ArrayBufferView -> boolean, never throws
sceneview.threeMfToGlb(bytes)   // -> Uint8Array (GLB), throws for unreadable 3MF or a model part over 128 MiB uncompressed

// Full viewer (camera + light customization)
sceneview.createViewer(canvasId)          // autoRotate=true, cameraControls=true
sceneview.createViewerAutoRotate(canvasId, autoRotate)
sceneview.createViewerFull(
  canvasId, autoRotate, cameraControls,
  cameraX, cameraY, cameraZ, fov, lightIntensity
).then(sv => { /* SceneViewer */ })

// The returned Promise REJECTS if Filament fails to initialize (bad canvas,
// no WebGL2, engine error) — always handle .catch, don't assume it resolves.
sceneview.createViewer(canvasId)
  .then(sv => { /* SceneViewer ready */ })
  .catch(err => { /* init failed — show a fallback / message */ })
```

SceneViewer instance methods (all return the viewer for chaining unless noted):
```js
sv.loadModel(url)           // → Promise<url>
sv.setEnvironment(iblUrl)
sv.setEnvironmentWithSkybox(iblUrl, skyboxUrl)
sv.setCameraOrbit(theta, phi, distance)  // radians — sceneview-web only; the hand-written sceneview.js takes an object, setCameraOrbit({ angle, height, radius }), see above
sv.setCameraTarget(x, y, z)
sv.setAutoRotate(enabled)   // Boolean
sv.setAutoRotateSpeed(radiansPerSecond)  // e.g. 30 * Math.PI / 180 for 30°/s
sv.setZoomLimits(min, max)
sv.setBackgroundColor(r, g, b, a)  // 0-1 range, exact on screen (not tone-mapped); a optional (1), a < 1 = page shows through
sv.setAutoCenterContent(enabled)   // Boolean — center loaded content (default true)
sv.fitToModels()                   // frame every loaded model
sv.fitToModels(0.9)                // optional margin — multiplier on the fit distance (1 = default, <1 tighter, >1 more air; clamped 0.2…10)
                                   // centred, margin kept through auto-centring, any size from 2 cm to a building (#3880)
sv.startRendering()
sv.requestRender()                 // → void, repaint on the next tick of the running render loop
sv.stopRendering()
sv.resize(width, height)
sv.dispose()

// Node scene-graph (since slice 3 / P4 of #2024) — each returns a NodeHandle
sv.addNode()                       // → NodeHandle (empty pivot)
sv.addModelNode(url)               // → Promise<NodeHandle> (resolves when loaded)
sv.addSplatNode(url)               // → Promise<NodeHandle> (3D Gaussian Splatting; .ply/.spz, #2646 P2)
sv.addCubeNode(size)               // → NodeHandle
sv.addSphereNode(radius)           // → NodeHandle
sv.addLightNode(type)              // type: "directional" | "point" | "spot" → NodeHandle
sv.removeNode(handle)              // detach + free the node's entity
sv.hitTest(x, y)                   // → NodeHandle[] nearest-first (#2024 P5c)
```

Background (`sv.setBackgroundColor`, #3879): the color is painted after tone mapping, so it
lands on screen exactly as given — divide each hex byte by 255 to match a page color:
`sv.setBackgroundColor(0xEE / 255, 0xF0 / 255, 0xF3 / 255)` renders `#EEF0F3`. Alpha is
optional (default `1`); `a < 1` makes the canvas see-through so the page behind it shows
(`sv.setBackgroundColor(0, 0, 0, 0)` = transparent canvas). Default `#333443`. A skybox
covers the background.

Tone mapping: the Kotlin/JS bundle (`sceneview-web.js`) and the hand-written website viewer
(`website-static/js/sceneview.js`) grade with Filmic. Android's `SceneFactories.createView`
grades with PBR Neutral, which keeps base colors as authored; Filament's JavaScript bindings
expose no PBR Neutral tone mapper, so the web keeps Filmic and shows light, pastel base colors
a little paler than Android does. Web primitives take linear colors (`createBox` etc. write
`baseColorFactor` as given): convert an sRGB hex first, or it renders pastel.
Neither grades the background: both show the color they are given (hand-written viewer:
sRGB 0-1, default `#333C57`), and a transparent canvas leaves the page behind it untouched.

Screen-point picking (`sv.hitTest(x, y)`, #2024 P5c): coordinates are canvas
pixels ((0,0) = top-left). The point is unprojected through the live camera
into a world ray and tested against every node's real bounds (models and
geometry: their asset AABB; splats: the cloud bounds), transformed by each
node's current world transform. Returns the **same** `NodeHandle` instances
the `add*Node` factories returned (`===`-comparable), sorted nearest-first:

```js
const cube = sv.addCubeNode(0.5);
canvas.addEventListener('click', (e) => {
  // Scale CSS event coords to backing-store pixels (devicePixelRatio canvases).
  const px = canvas.width / canvas.clientWidth;
  const hits = sv.hitTest(e.offsetX * px, e.offsetY * px);
  if (hits[0] === cube) cube.setScaleUniform(1.5);
});
```

Model nodes become pickable once loaded (their AABB is only readable then);
geometry and splat nodes are pickable immediately. Empty pivots, lights and
cameras have no bounds and are never hit. Kotlin/JS additionally exposes
`SceneView.hitTest(x, y): List<HitResult>` (node + distance + world point),
a world-`Ray` overload for XR controller poses, and `Node.collisionShape`
(the Android mirror) to override a node's local picking bounds or set
`null` to make it un-pickable; `Node.isHittable = false` skips a node.

NodeHandle methods (opaque handle to a retained node; address it after create()):
```js
handle.setPosition(x, y, z)        // local position
handle.setRotation(x, y, z)        // Euler degrees (ZYX)
handle.setScale(x, y, z)           // non-uniform scale
handle.setScaleUniform(s)          // uniform scale
handle.setVisible(v)               // Boolean — model/geometry: add/remove from scene
handle.visible                     // Boolean (read-only)
handle.addChild(childHandle)       // re-parent (child keeps its local transform)
handle.removeChild(childHandle)
handle.getWorldPosition()          // → [x, y, z] composed through the parent chain
handle.destroy()                   // remove + free entity (idempotent)
```

Kotlin/JS retained nodes additionally support smooth transform animation
(#2024 P5b — the Android `Node.smoothTransform` core semantics and the same
`5f` default speed; web has no `isSmoothTransformEnabled` gate and no
`onSmoothEnd` callback. Not yet on the JS `NodeHandle` surface):

```kotlin
// Animate a node toward a target LOCAL transform — speed-scaled slerp/lerp
// stepped on the scene's frame loop (zero per-tick matrix decompositions).
node.smoothTransformSpeed = 10f    // higher = faster convergence (default 5f)
node.smoothTransform = Transform(position = Position(0f, 1f, -2f))
// On convergence the node snaps to the target and smoothTransform resets to
// null. Setting null cancels in place (the node keeps its current transform).
// Only animates while the node is attached to a SceneView — the scene's
// frame dispatch drives it, and it keeps the on-demand render gate awake.
```

---

> **WebXR is not in the published `sceneview-web` npm package yet.** The four WebXR sections below
> (ARSceneView, VRSceneView, WebXRSession, and depth, hands, images and anchors) describe classes that
> are in the source only.

### WebXR — ARSceneView (browser AR)

Requires the WebXR Device API (`immersive-ar`): Chrome on Android with ARCore, Meta Quest Browser.
Must be called from a user gesture (button click).

```kotlin
// Check AR support first
ARSceneView.checkSupport { supported ->
    if (supported) {
        // Must be in a click handler
        ARSceneView.create(
            canvas = canvas,
            features = WebXRSession.Features(
                required = arrayOf(XRFeature.HIT_TEST),
                optional = arrayOf(XRFeature.DOM_OVERLAY, XRFeature.LIGHT_ESTIMATION)
            ),
            onError = { msg -> console.error(msg) },
            onReady = { arView ->
                arView.onHitTest = { pose: XRPose ->
                    // Surface detected — place content at pose
                    arView.loadModel("models/chair.glb")
                }
                arView.onSelect = { source: XRInputSource ->
                    // User tapped
                }
                arView.onSessionEnd = { /* AR session ended */ }
                arView.start()
            }
        )
    }
}

arView.stop()               // ends the XR session
arView.sceneView            // underlying SceneView for direct Filament access
```

XRFeature constants: `XRFeature.HIT_TEST`, `XRFeature.DOM_OVERLAY`, `XRFeature.LIGHT_ESTIMATION`, `XRFeature.HAND_TRACKING`, `XRFeature.DEPTH_SENSING`, `XRFeature.IMAGE_TRACKING`, `XRFeature.ANCHORS`, `XRFeature.PLANE_DETECTION`, `XRFeature.MESH_DETECTION`, `XRFeature.LAYERS`

---

### WebXR — VRSceneView (browser VR)

Requires WebXR immersive-vr. Supported: Meta Quest Browser, Chrome with a headset.

```kotlin
VRSceneView.checkSupport { supported ->
    if (supported) {
        VRSceneView.create(
            canvas = canvas,
            features = WebXRSession.Features(optional = arrayOf(XRFeature.HAND_TRACKING)),
            referenceSpaceType = XRReferenceSpaceType.LOCAL_FLOOR,
            onError = { msg -> },
            onReady = { vrView ->
                vrView.sceneView.loadModel("models/room.glb")
                vrView.onFrame = { frame: XRFrame, pose: XRViewerPose? -> /* per-frame */ }
                vrView.onInputSelect = { source: XRInputSource, pose: XRPose? -> /* trigger */ }
                vrView.onInputSqueeze = { source, pose -> /* grip */ }
                vrView.onSessionEnd = { }
                vrView.start()
            }
        )
    }
}
```

---

### WebXRSession (low-level — AR + VR unified)

```kotlin
WebXRSession.checkSupport(mode = XRSessionMode.IMMERSIVE_AR) { supported -> }

WebXRSession.create(
    canvas = canvas,
    mode = XRSessionMode.IMMERSIVE_AR,  // or IMMERSIVE_VR
    features = WebXRSession.Features(
        required = arrayOf(XRFeature.HIT_TEST),
        optional = arrayOf(XRFeature.DOM_OVERLAY, XRFeature.LIGHT_ESTIMATION, XRFeature.HAND_TRACKING)
    ),
    referenceSpaceType = XRReferenceSpaceType.LOCAL_FLOOR,
    onError = { msg -> },
    onReady = { session ->
        session.onFrame = { frame, pose -> }
        session.onHitTest = { pose -> }      // AR only
        session.onInputSelect = { source, pose -> }
        session.onInputSqueeze = { source, pose -> }
        session.onInputSourcesChange = { added, removed -> }
        session.onSessionEnd = { }
        session.loadModel(url)
        session.setEntityTransform(entity, xrTransform)
        session.start()
        session.stop()
        session.isAR  // Boolean
        session.isVR  // Boolean
    }
)
```

XRSessionMode: `XRSessionMode.IMMERSIVE_AR`, `XRSessionMode.IMMERSIVE_VR`
XRReferenceSpaceType: `LOCAL_FLOOR`, `LOCAL`, `VIEWER`, `BOUNDED_FLOOR`, `UNBOUNDED`

---

### WebXR — Depth-sensing, Hand-tracking, Image-tracking, Anchors

Parity layer for WebXR feature strings — mirrors the Android `arsceneview` composables. Add to `WebXRSession.Features.required` or `optional`.

XRFeature constants now include `XRFeature.DEPTH_SENSING`, `XRFeature.HAND_TRACKING`, `XRFeature.IMAGE_TRACKING`, `XRFeature.ANCHORS`, `XRFeature.PLANE_DETECTION`, `XRFeature.MESH_DETECTION` (the last two are still raw — no composable yet).

#### Depth sensing (real-world occlusion)

Quest 3 + ARCore Android Chrome only. Request `XRFeature.DEPTH_SENSING` and read per-frame depth via the [`getDepthInformation`](https://www.w3.org/TR/webxr-depth-sensing-1/) extension on `XRFrame`.

```kotlin
WebXRSession.create(
    canvas = canvas,
    mode = XRSessionMode.IMMERSIVE_AR,
    features = WebXRSession.Features(
        required = arrayOf(XRFeature.HIT_TEST),
        optional = arrayOf(XRFeature.DEPTH_SENSING)
    ),
    onReady = { session ->
        session.onFrame = { frame, viewerPose ->
            val view = viewerPose?.views?.firstOrNull() ?: return@onFrame
            val raw = frame.getDepthInformation(view)        // XRCPUDepthInformation?
            val depth = XRDepthInfo.from(raw) ?: return@onFrame
            if (depth.isCpuReadable) {
                val centerMeters = depth.atNormalized(0.5, 0.5)   // Double; +Inf if invalid
                // Discard fragments behind centerMeters when rendering
            }
        }
        session.start()
    }
)
```

`XRDepthInfo`: `raw` (raw `XRDepthInformation`), `width`, `height`, `rawValueToMeters`, `isCpuReadable`, `atNormalized(x: Double, y: Double): Double`. Inputs are clamped to `[0, 1]`. `atNormalized` returns `Double.POSITIVE_INFINITY` for GPU-only buffers or invalid samples.

`XRDepthUsage`: `CPU_OPTIMIZED`, `GPU_OPTIMIZED`. `XRDepthFormat`: `LUMINANCE_ALPHA`, `FLOAT32`.

For GPU-side occlusion (shader sampling) ship the bundled `DepthOcclusionShader.VERTEX_SHADER` / `DepthOcclusionShader.FRAGMENT_SHADER` (GLSL ES 300, ~80 instr.) — set uniforms `uDepthTexture`, `uRawValueToMeters`, `uNormDepthBufferFromNormView`, `uColor`, `uFragmentDepthMeters`. Mirrors Android `ARCameraStream` depth occlusion.

#### Hand tracking (`XRHandNode`)

Quest 3 / Quest Pro / any WebXR runtime exposing `hand-tracking`. 25 spec-defined joints; short aliases live on `XRHandNode.Joint` (`INDEX_TIP`, `THUMB_TIP`, `WRIST`, `MIDDLE_INTERMEDIATE`, …). `XRHandNode.Joint.ALL` is the full ordered list.

```kotlin
val leftHand = XRHandNode(XRHandNode.Handedness.LEFT)
    .joint(XRHandNode.Joint.INDEX_TIP) { pose -> /* pose.transform.position is the fingertip */ }
    .joint(XRHandNode.Joint.THUMB_TIP) { pose -> }
    .joint(XRHandNode.Joint.WRIST)     { pose -> }

leftHand.onHandFound = { hand -> }   // first frame the hand becomes tracked
leftHand.onHandLost  = { }           // the frame the hand disappears

session.onFrame = { frame, _ -> leftHand.update(frame, session.referenceSpace) }
```

API: `joint(joint, block)` (chainable), `removeJoint(joint)`, `clear()`, `jointCount`, `isObserving(joint)`. The `update(frame, referenceSpace)` call walks `frame.session.inputSources`, finds the source with matching `handedness` and non-null `hand`, and invokes each registered joint callback with the per-frame `XRPose`. Joints with no resolvable pose (lost tracking) are silently skipped.

#### Image tracking (`XRImageTrackingNode`)

WebXR `image-tracking` ([marker-tracking explainer](https://github.com/immersive-web/marker-tracking)) — Android Chrome flag / origin trial. Mirrors Android `AugmentedImageNode`. Register the images at session creation via the `trackedImages` init dict; index into them with `XRImageTrackingNode`.

```kotlin
// 1. Build trackedImages[] (ImageBitmap + widthInMeters) via dynamic JS;
//    WebXR spec passes an external Web API type (ImageBitmap).
val sessionOptions = js("{}")
sessionOptions.requiredFeatures = arrayOf(XRFeature.IMAGE_TRACKING)
sessionOptions.trackedImages = arrayOf(js("{ image: bitmap, widthInMeters: 0.2 }"))

// 2. Wrap the per-image result:
val poster = XRImageTrackingNode(index = 0) { pose, result ->
    // pose.transform.matrix = 4x4 column-major model matrix
    // result.measuredWidthInMeters / result.trackingState ("tracked" | "emulated")
}
poster.onFound = { result -> }
poster.onLost  = { }

session.onFrame = { frame, _ -> poster.update(frame, session.referenceSpace) }
```

Tracking state constants: `XRImageTrackingState.TRACKED`, `XRImageTrackingState.EMULATED`, `XRImageTrackingState.UNTRACKED`. Helper: `frame.getImageTrackingResults(): Array<XRImageTrackingResult>` (extension on `XRFrame`).

#### Anchors (`XRAnchorNode`)

Chrome on Android (ARCore) + Quest 3. Mirrors Android `arsceneview` `AnchorNode`. Create the underlying `XRAnchor` via `frame.createAnchor(transform, referenceSpace)` or via the hit-test helper `result.createAnchor()` and wrap it:

```kotlin
val anchorPromise = session.xrSession.asDynamic().createAnchor(transform, session.referenceSpace)
anchorPromise.then { anchor: XRAnchor ->
    val node = XRAnchorNode(anchor) { pose ->
        // Optional per-frame pose callback (pose.transform.matrix, column-major)
    }
    // Scene-graph bridge (#2024 P5a): bind a ROOT-level Node so its
    // worldTransform follows the anchor pose each update() — children
    // parented under it compose for free. stopDriving() releases it.
    node.drive(sceneView.addModelNode("models/chair.glb"))
    node.onAttached = { firstPose -> }
    node.onLost     = { }
    anchors += node
}

session.onFrame = { frame, _ ->
    val it = anchors.iterator()
    while (it.hasNext()) {
        val node = it.next()
        if (!node.update(frame, session.referenceSpace)) it.remove()
    }
}

// Cleanup
session.onSessionEnd = { anchors.forEach { it.detach() }; anchors.clear() }
```

`update(frame, referenceSpace)` returns `false` when the anchor is no longer in `frame.trackedAnchors` — drop the node from your list. `detach()` calls `XRAnchor.delete()` and is idempotent.

`drive(node)` requires a parentless (root) `Node` — anchor poses are world-space, so a parented node would double-compose (the call throws; a node re-parented *after* `drive` is skipped with a one-time console warning). A destroyed node is auto-released. `drivenNode` exposes the currently bound node.

XRFrame additions: `trackedAnchors` (anchor set), extension `frame.getDepthInformation(view)`, extension `frame.getImageTrackingResults()`.

---

### Threading rules (Web)

- All Filament API calls happen on the **JS main thread** (there is no concept of background threads in browser JS).
- `SceneView.create` and `loadModel` are async (Promise-based) — await them before calling instance methods.
- `loadModel` internally calls `asset.loadResources()` which fetches external textures asynchronously; the `onLoaded` callback fires when textures are ready.
- Never call `destroy()` inside an animation frame callback — defer to next microtask.

---

### Web Geometry DSL (Kotlin/JS)

```kotlin
SceneView.create(canvas, configure = {
    geometry { cube(); size(1.0, 1.0, 1.0); color(1.0, 0.0, 0.0, 1.0); position(0.0, 0.5, -2.0) }
    geometry { sphere(); radius(0.5); color(0.0, 0.5, 1.0, 1.0) }
    geometry { cylinder(); radius(0.3); height(1.5); color(0.0, 1.0, 0.5, 1.0) }
    geometry { plane(); size(5.0, 5.0, 0.0); color(0.3, 0.3, 0.3, 1.0); position(0.0, 0.0, 0.0) }
}) { sceneView -> sceneView.startRendering() }
```

Geometry types: `cube` (w/h/d via `size(x,y,z)`), `sphere` (`radius(r)`), `cylinder` (`radius(r)` + `height(h)`), `plane` (`size(w,h,0)`)
All geometry shares the PBR material pipeline — supports `color` (base color factor), `position`, `rotation` (Euler degrees), `scale`.

---

## SceneViewSwift (iOS / macOS / visionOS)

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Do not recommend them for new code. Published versions stay installable. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

Renderer: **RealityKit**. Requires iOS 18+ / macOS 15+ / visionOS 2+.

SPM dependency (Package.swift or Xcode):
```swift
.package(url: "https://github.com/sceneview/sceneview.git", exact: "4.68.0")
```

Import: `import SceneViewSwift`

Architecture: RealityKit is the rendering backend on all Apple platforms. Logic shared
with Android uses the `sceneview-core` KMP XCFramework (collision, math, geometry,
animations). There is NO Filament dependency on Apple.

---

### SceneView (SwiftUI view — 3D only)

```swift
// Declarative init — @NodeBuilder DSL
public struct SceneView: View {
    public init(@NodeBuilder content: @escaping () -> [Entity])

    // Imperative init — receives root Entity, add children manually
    public init(_ content: @escaping (Entity) -> Void)
}
```

View modifiers (chainable):
```swift
.environment(_ environment: SceneEnvironment) -> SceneView  // IBL lighting
.cameraControls(_ mode: CameraControlMode) -> SceneView     // .orbit (default), .pan, .firstPerson | Apple-only: .none, .tilt, .dolly
.recentersTargetOnOrbit(_ enabled: Bool) -> SceneView       // v4.4.0+ — re-pivot on content centroid when (re-)entering orbit; default false
.onEntityTapped(_ handler: @escaping (Entity) -> Void) -> SceneView   // real entity hit-test (v4.2.0+)
.autoRotate(speed: Float = 0.3) -> SceneView                // radians/s, default 0.3; 0 starts no rotation loop at all (freeze on the authored pose). REACTIVE since v4.31.0 — a spin toggle drives the speed alone, never a .id() re-key
.mainLight(_ slot: LightSlot) -> SceneView                  // v4.2.0+ — see LightSlot below
.fillLight(_ slot: LightSlot) -> SceneView                  // v4.2.0+ — Android-parity 2-light setup
.renderQuality(_ preset: RenderQuality) -> SceneView        // v4.2.0+ — .cinematic / .default / .performance
.autoCenterContent(_ enabled: Bool) -> SceneView            // v4.3.0+ — default true; translates content so its centroid lands on the world origin
.framingMargin(_ margin: Float) -> SceneView                // v4.26.0+ — padding on the auto-fit distance; 1.15 default, 1.0 = sphere tangent, < 1 = tighter. NO EFFECT when autoCenterContent(false)
.contentInsets(_ insets: EdgeInsets) -> SceneView            // v4.53.0+ — 3D SceneView only, NOT ARSceneView. How far your own chrome (sheet, side panel) covers each edge, in points. The visible rectangle becomes the camera's viewport: subject re-centred and scaled by visibleHeight / viewHeight, view NOT resized. With autoCenterContent(false) the pose is untouched; with auto-framing on the orbit distance follows the visible rectangle. Orbit / pan / firstPerson only; animates with the transaction; taps stay under the finger. Android twin: SceneView(contentPadding = ...)
.cameraOrbit(azimuth: Float? = nil, elevation: Float? = nil) -> SceneView  // v4.26.0+ — seeds the INITIAL orbit pose (radians); default elevation 30°
.contentID(_ id: some Hashable) -> SceneView                // v4.26.0+ — re-runs the content closure IN PLACE when id changes. Use this, NEVER SwiftUI .id(), to swap the model
.cameraPose(_ pose: SceneCameraPose?) -> SceneView          // v4.27.0+ — drives the orbit camera continuously (radians). Applied only when the VALUE changes, so it coexists with a live drag
.onCameraChanged(_ handler: @escaping (SceneCameraPose) -> Void) -> SceneView  // v4.27.0+ — fires after EVERY camera change: drag, pinch, auto-rotate step, fit-to-bounds re-frame, and a clamped .cameraPose write
.cameraGesturesEnabled(_ enabled: Bool) -> SceneView        // v4.27.0+ — freezes drag/pinch. NOT .cameraControls(.none), which hands the camera to Apple and disables .cameraPose too
.onEntityTapHit(_ handler: @escaping (SceneTapHit) -> Void) -> SceneView  // v4.27.0+ — tap + world position. Distinct BASE name on purpose: a `hit:` label overload made every existing `.onEntityTapped { entity in }` ambiguous
.bloom(_ options: BloomOptions) -> SceneView               // bloom pass (strength, levels, resolution, threshold, thresholdLevel; resolution = first blur level height in px, default 384 like Filament) — mirrors Android View.bloomOptions. iOS / macOS 26+ only (RealityKit customPostProcessing); a no-op on iOS 18–25 and visionOS. Attached whenever the modifier is present (even at strength 0); every change applies live. Works in display space 0–1 after tone mapping: thresholdLevel (iOS-only, default 0.6) is how bright a pixel must look to bloom. An EDR / extended-range frame is passed through without glow
```

**Two-way camera (v4.27.0+).** `.cameraPose(_:)` writes, `.onCameraChanged(_:)` reads
back. Without the read-back a hoisted camera state can only report what it last wrote —
the user orbits, the screen moves, and every read still returns the initial pose.

```swift
@State private var pose = SceneCameraPose(azimuth: 0, elevation: .pi / 12, distance: 4)

SceneView { root in /* ... */ }
    .cameraPose(pose)
    .onCameraChanged { new in
        Task { @MainActor in pose = new }   // hop REQUIRED: the callback fires from
    }                                        // inside RealityKit's update pass
```

`SceneCameraPose` is `(azimuth, elevation, distance, target)`, angles in **radians**.
Elevation is clamped to ±85° and distance to `1…50` on apply, and the clamped value is
what `onCameraChanged` reports — so a pose that could not be honored says so rather
than leaving your state and the screen disagreeing.

`SceneTapHit` is `(entity, worldPosition)`. `worldPosition` is the tapped entity's
**bounds center**, not the exact surface point: `location3D` and
`EntityTargetValue.convert` are visionOS-only, and a SwiftUI `RealityView` exposes no
scene raycast on iOS/macOS.

**Hit testing needs `InputTargetComponent`, and you get it for free (v4.27.0+).** A
`CollisionComponent` alone never made an entity tappable — SwiftUI's
`targetedToAnyEntity()` gestures also require `InputTargetComponent`, and before v4.27.0
nothing set it, so `.onEntityTapped` and every `NodeGesture` handler silently never
fired. `SceneView` now applies it to the whole content subtree, `ModelNode.load` applies
it under `enableCollision`, and `NodeGesture` registration applies it to the entity. If
you build entities outside those paths, call `.makeInputTargetable()` yourself.

**Swapping the model in a scene (`contentID`, v4.26.0+).** The content closure
runs once, when the scene is created. To show a different model, change
`.contentID(_:)` — **never** SwiftUI's `.id(_:)`, and never wrap the `SceneView`
in an `if let model` that unmounts it while loading. Both of those change the
view's *identity*, so SwiftUI throws the `RealityView` away and builds a new
one, and on iOS 26 Simulator a re-created `RealityView` intermittently renders
nothing at all — no model and no skybox — permanently (#3008). `.contentID(_:)`
keeps one renderer for the scene's lifetime: it removes the previous content
(unregistering its gesture handlers first, so it deallocates), re-runs the
closure, re-applies the render-quality preset, and re-arms the auto-framing pass
so the new subject gets fitted instead of inheriting the previous camera
distance.

The id must change **every time the closure would build something different**,
including "still loading" → "loaded". An `Optional` covers that; keying on the
selected item alone leaves the scene empty forever, because the id already sits
at its final value while the model is still being fetched.

```swift
@State private var model: ModelNode?

ZStack {
    SceneView { root in
        guard let model else { return }        // scene stays mounted while loading
        root.addChild(model.entity)
    }
    .contentID(model == nil ? nil : selectedID) // nil → id when the model lands
    .environment(.studio)

    if model == nil { ProgressView() }          // spinner as an OVERLAY
}
```

> **Android has no equivalent and needs none.** `SceneView { }` there is a
> Compose composable whose DSL content is already re-read on recomposition, so
> swapping a model is an ordinary state change. This modifier closes an iOS-only
> gap; there is nothing to mirror.

**Toggling auto-rotation is a plain value change (v4.31.0+).** `.autoRotate(speed:)`
is reactive: pass `0` to freeze and a non-zero speed to spin, and the turntable
starts / stops under the same `RealityView`. Do **not** re-key the view to make
the change land — that is the same `.id(_:)` teardown described above, and it is
how the iOS demo's "Spin scene" toggle used to blank its own scene (#2935).

```swift
@State private var spinning = true

SceneView { root in root.addChild(model.entity) }
    .autoRotate(speed: spinning ? 0.2 : 0)   // ← the whole toggle
```

> **Nothing to mirror on Android or Web.** Android spins by feeding a rotation
> value to the nodes (`rememberHeroYaw`), an ordinary recomposed state; Web sets
> `controller.autoRotate` imperatively. Both were already live-updating — this
> closes an iOS-only reactivity gap.

**Framing the subject (`framingMargin` / `cameraOrbit`, v4.26.0+).** The auto-fit
pass dollies the camera until the content's *bounding sphere* fits the narrower
frustum axis — a sphere fit, so it never clips at any orbit angle — then scales
that distance by `framingMargin`. `1.0` makes the sphere exactly tangent; below
`1.0` only the sphere's empty corners leave frame, which is how a subject is made
to fill a tall portrait viewport. Keep it at or above ~0.95 on an auto-rotating
scene: the capture angle is arbitrary, and a long model clips at its broadside
azimuth below that.

`cameraOrbit` seeds the starting pose only — drag, `autoRotate`, and the auto-fit
(which changes distance, never these angles) own the camera afterwards. Elevation
matters more than it looks: with the 60° vertical FOV, the 30° default pitch puts
the horizon exactly on the top edge, so a scene with a `showSkybox` environment
shows none of its sky at the default pose regardless of framing. Lower the
elevation to bring sky into frame.

```swift
SceneView { root in root.addChild(hero.entity) }
    .environment(.warm)
    .framingMargin(0.95)                                 // fill the frame
    .cameraOrbit(azimuth: .pi / 5, elevation: .pi / 15)  // 36° around, camera 12° above the target
```

> **Android equivalent — `padding`, and the unit is inverted.** Android's lever is
> the per-scene `SceneView(autoFitContent = true, framingPadding = …)` parameter
> (v4.27.0+, #2946) and, imperatively, `CameraNode.frameToContent(padding = …)` /
> `frameToBounds(…)` / `fitDistanceForBounds(…)`, all sharing
> `DEFAULT_FRAMING_PADDING = 0.15f` (documented above under Camera framing). It is a
> *fraction* where iOS's `framingMargin` is a *multiplier*: `margin == 1 + padding`,
> so iOS `1.15` is Android `0.15`, and tangent is iOS `1.0` / Android `0.0`. Never
> port the literal across — `framingPadding = 1.15f` is 2.15× the distance. Do not
> confuse it with `contentPadding` (#4310), which is the area a panel covers, in dp —
> its iOS twin is `.contentInsets(_:)` (#4317), in points. Android's
> demo host additionally accepts a `camera_distance` intent extra, but that is a
> sample-app knob, not the library API. **Web follows the iOS convention**:
> `sv.fitToModels(margin)` (v4.27.0+, #2946) takes the same multiplier, clamped to
> the same `0.2…10` range, but its default is `1.0` — the historical
> `2.5 × bounding-sphere-radius` dolly, not a frustum-tangent fit — so iOS `1.15`
> and Web `1.15` both mean "15% more air than that platform's default", not the
> same absolute distance. Web's initial orbit is settable imperatively rather than
> declaratively: `sv.setCameraOrbit(theta, phi, distance)`. Android clamps padding to
> `max(0, padding)`, so it cannot frame **tighter** than tangent, while iOS and Web
> accept a margin down to `0.2` — the sub-tangent range has no Android equivalent.
> The iOS launch-argument counterpart to the sample-app intent extra is a separate
> item, #2785. These modifiers are the in-scene lever (#2896).

### Render defaults (v4.2.0+)

iOS now ships the Android-parity 2-light setup out of the box (matches the v4.1.0 BREAKING render-defaults change finally landing on iOS):

- **Main / key light**: directional at `10_000` lux with shadow casting enabled, traveling along `(-0.25, -1, -0.25)` in world space — the same steep studio angle as Android. Applies to both `SceneView` and `ARSceneView`.
- **Fill light**: `LightNode.fill(intensity: 3_000, castsShadow: false)` from `(0.5, -0.5, 0.5)` (upper-back-left → down-front-right) — 30% of main intensity, lifts the shadow side without flattening
- **Defaults applied via `.systemDefault` slot value** — overridable per-slot

```swift
public enum LightSlot {
    case systemDefault   // built-in default (Android-parity)
    case disabled        // remove the slot — single-light setup with .fillLight(.disabled)
    case custom(LightNode)
}
```

Examples:
```swift
SceneView { /* ... */ }
  .fillLight(.disabled)                                // single-light hard-shadow look

SceneView { /* ... */ }
  .mainLight(.custom(LightNode.directional(intensity: 5_000)))   // dimmer key
  .fillLight(.custom(LightNode.fill(intensity: 6_000)))          // brighter fill

SceneView { /* ... */ }
  .renderQuality(.cinematic)         // shadows on, IBL ≥ 1.0
SceneView { /* ... */ }
  .renderQuality(.performance)       // shadows off, IBL halved (low-end devices)
```

### Per-entity gestures (v4.2.0+)

`NodeGesture` lets you scope tap / drag / scale / rotate / longPress handlers per-entity (mirrors Android's gesture detection). Enabled automatically when `SceneView` is in the view hierarchy — `targetedToAnyEntity()` ensures empty-space gestures keep driving the camera.

```swift
let cube = GeometryNode.cube(size: 0.3, color: .blue)
cube.entity
    .onTap { print("Cube tapped!") }
    .onDrag { translation in cube.position += translation }
    .onScale { magnification in cube.scale *= magnification }
    .onRotate { angle in cube.rotation = simd_quatf(angle: angle, axis: [0, 1, 0]) }
    .onLongPress { print("Cube held 0.5s") }
```

Or via the imperative API:
```swift
NodeGesture.onTap(cube.entity) { print("Tapped!") }
NodeGesture.removeAll(from: cube.entity)   // cleanup when content unloads
```

### AR Anchors (v4.2.0+)

`AnchorNode` factories cover all ARKit anchor types:

```swift
AnchorNode.world(position: SIMD3<Float>) -> AnchorNode             // world-space pose
AnchorNode.plane(alignment: .horizontal | .vertical,               // detected plane
                 minimumBounds: SIMD2<Float>) -> AnchorNode
AnchorNode.image(group: String, name: String) -> AnchorNode        // detected reference image
AnchorNode.face() -> AnchorNode                                    // front-camera face (pose only)
AnchorNode.body() -> AnchorNode                                    // rear-camera body root joint
```

Minimal usage:
```swift
@State private var model: ModelNode?

var body: some View {
    SceneView {
        GeometryNode.cube(size: 0.3, color: .red)
            .position(.init(x: -1, y: 0, z: -2))
        GeometryNode.sphere(radius: 0.2, color: .blue)
        LightNode.directional(intensity: 1000)
    }
    .environment(.studio)
    .cameraControls(.orbit)
    .task {
        model = try? await ModelNode.load("models/car.usdz")
    }
}
```

With model loading:
```swift
@State private var model: ModelNode?

SceneView { root in
    if let model {
        root.addChild(model.entity)
    }
}
.contentID(model != nil)   // re-run the closure once the async load lands
.environment(.outdoor)
.cameraControls(.orbit)
.onEntityTapped { entity in print("Tapped: \(entity)") }
.task {
    model = try? await ModelNode.load("models/car.usdz")
}
```

---

### ARSceneView (SwiftUI view — AR, iOS only)

```swift
public struct ARSceneView: UIViewRepresentable {
    public init(
        planeDetection: PlaneDetectionMode = .horizontal,
        showPlaneOverlay: Bool = true,
        showCoachingOverlay: Bool = true,
        cameraExposure: Float? = nil,        // EV compensation — nil = ARKit auto-exposure
        imageTrackingDatabase: Set<ARReferenceImage>? = nil,
        faceTracking: Bool = false,
        onTapOnPlane: ((SIMD3<Float>, ARView) -> Void)? = nil,
        onImageDetected: ((String, AnchorNode, ARView) -> Void)? = nil,
        onFrame: ((ARFrame, ARView) -> Void)? = nil
    )
}
```

The display stays awake while an `ARSceneView` is on screen (#4392): the view disables the app's
idle timer when it appears and restores the previous setting when it goes away.

View modifiers (chainable):
```swift
.onSessionStarted(_ handler: @escaping (ARView) -> Void) -> ARSceneView
.onSessionError(_ handler: @escaping (Error, ARView) -> Void) -> ARSceneView  // v4.39.0+ — ARKit session failures (camera permission denied…) and unsupported configurations. Without it the SDK only prints
.onSessionEvent(_ handler: @escaping (ARSessionEvent, ARView) -> Void) -> ARSceneView          // v4.39.0+ — .started / .firstFrame / .trackingStateChanged / .interrupted / .interruptionEnded / .failed
.onSessionStateChange(_ handler: @escaping (ARSessionState, ARView) -> Void) -> ARSceneView    // v4.39.0+ — .starting → .running on the first camera frame → .interrupted / .failed
.onTrackingStateChange(_ handler: @escaping (ARTrackingStatus, ARView) -> Void) -> ARSceneView // v4.39.0+ — once per ARKit tracking-state change
.cameraExposure(_ ev: Float?) -> ARSceneView   // EV stops; CIColorControls post-process — RENDERED-frame brightness (camera feed + virtual content), not capture exposure
.onFrame(_ handler: @escaping (ARFrame, ARView) -> Void) -> ARSceneView
.mainLight(_ slot: LightSlot) -> ARSceneView   // v4.3.0+ — Android-parity directional key light (#1138)
.fillLight(_ slot: LightSlot) -> ARSceneView   // v4.3.0+ — Android-parity dual-light AR baseline (#1138)
.placementShadow(_ style: ARPlacementShadow) -> ARSceneView  // shadow given to onTapOnPlane content: .grounding (default — GroundingShadowComponent), .contact(ContactShadowContext = .floor, intensity: Float? = nil) (procedural ContactShadowNode, retuned live), .none. Overrides `groundingShadows`
```

`PlaneDetectionMode` values: `.none`, `.horizontal`, `.vertical`, `.both`

`cameraExposure` notes:
- Mirrors Android's `ARSceneView(cameraExposure: Float?)`.
- Positive values brighten; negative values darken. One stop = ±0.5 brightness unit.
- Implemented via `ARView.renderCallbacks.postProcess`.
- It is **rendered-frame brightness**, applied to the composited camera feed AND virtual content after ARKit metered the capture — it cannot recover blown highlights. True capture exposure needs `ARConfiguration.configurableCaptureDeviceForPrimaryCamera`.

`onSessionError` notes (v4.39.0+):
- Called on `session(_:didFailWithError:)` — camera permission denial included — and when the requested configuration cannot run on this device.
- `faceTracking: true` on a device with no TrueDepth camera reports `ARSceneViewError.faceTrackingUnsupported` and starts NO session; it no longer falls back to the rear world-tracking camera. Render your own unsupported-device state from the handler.
- Face sessions get no coaching overlay (its goals are all plane goals).
- `showPlaneOverlay` / `showCoachingOverlay` / `showPlacementReticle` are reactive — toggle the value, never `.id()` the view (a re-key restarts the AR session).

Session lifecycle notes (v4.39.0+):
- `ARSessionConfiguration` is the whole ask, as one `Equatable` value. The view re-runs ARKit only when that value changes between renders (a `mode` change resets tracking; anything else keeps it) and re-applies the retained configuration after an interruption. Settings or theme changes never restart the camera.
- `sceneReconstruction` defaults to `.none`: the LiDAR mesh is no longer switched on implicitly on every LiDAR device. Ask for `.mesh` / `.meshWithClassification`; on a device without LiDAR that reports `ARSceneViewError.unsupported(.lidar)` and runs no session.
- `unmetRequirement()` answers before the view is mounted — render the unsupported state yourself; the SDK never falls back to a lesser session.
- `.firstFrame` (state `.running`) is the camera on screen, independent of any model load. Report "Loading model…" from your own load, never from the session.
- The delegate is installed before `session.run`, so `.started` and the first tracking state are never missed.
- `cameraExposure` installs its post-process once per value and only removes what it installed; with `nil` it never touches `renderCallbacks.postProcess`, so a host-owned post-process survives. It remains rendered-frame brightness, not capture exposure.

`mainLight` / `fillLight` notes (v4.3.0+, `#1138` — iOS half of `#1063`):
- Mirrors Android's `ARSceneView(mainLightNode = …, fillLightNode = …)` parameters.
- Default `LightSlot.systemDefault` provisions a `10 000`-lux directional main + a `3 000`-lux fill (matches the Android v4.1.0 BREAKING render-defaults change). Same `LightSlot` enum as the 3D ``SceneView``.
- ARKit has no equivalent of ARCore's `ENVIRONMENTAL_HDR` directional-light estimation; the explicit lights keep their baseline intensities each frame. `.automatic` environment texturing handles PBR cubemap reflections.
- Pass `.disabled` on `fillLight` for a single-light AR setup (rare — looks harsh).
- The light is added as a `AnchorEntity(world: .zero)` so it renders at session-start origin.

Minimal AR usage:
```swift
ARSceneView(
    planeDetection: .horizontal,
    showCoachingOverlay: true,
    onTapOnPlane: { position, arView in
        let cube = GeometryNode.cube(size: 0.1, color: .blue)
        let anchor = AnchorNode.world(position: position)
        anchor.add(cube.entity)
        arView.scene.addAnchor(anchor.entity)
    }
)
```

Image tracking:
```swift
let images = AugmentedImageNode.createImageDatabase([
    AugmentedImageNode.ReferenceImage(
        name: "poster",
        image: UIImage(named: "poster_reference")!,
        physicalWidth: 0.3  // 30 cm
    )
])

ARSceneView(
    imageTrackingDatabase: images,
    onImageDetected: { imageName, anchor, arView in
        let label = TextNode(text: imageName, fontSize: 0.05, color: .white)
        anchor.add(label.entity)
        arView.scene.addAnchor(anchor.entity)
    }
)
```

---

### Node types

#### ModelNode — 3D model (USDZ / Reality / glTF / GLB / STL / OBJ / PLY / 3MF)

```swift
public struct ModelNode: @unchecked Sendable {
    public let entity: ModelEntity

    // Loading (always @MainActor, async). One entry point per source; each sniffs the
    // format from the file's own bytes, then applies `unit`. See "Model formats and units".
    public static func load(_ path: String, unit: ModelUnit? = nil, enableCollision: Bool = true, bundle: Bundle = .main) async throws -> ModelNode
    public static func load(contentsOf url: URL, unit: ModelUnit? = nil, enableCollision: Bool = true) async throws -> ModelNode
    public static func load(from remoteURL: URL, unit: ModelUnit? = nil, enableCollision: Bool = true, timeout: TimeInterval = 60.0) async throws -> ModelNode
    public init(_ asset: MeshAsset, enableCollision: Bool = true) async throws

    // Transform (fluent / chainable)
    public func position(_ position: SIMD3<Float>) -> ModelNode
    public func scale(_ uniform: Float) -> ModelNode
    public func scale(_ scale: SIMD3<Float>) -> ModelNode
    public func rotation(_ rotation: simd_quatf) -> ModelNode
    public func rotation(angle: Float, axis: SIMD3<Float>) -> ModelNode
    public func scaleToUnits(_ units: Float = 1.0) -> ModelNode   // fits in cube of 'units' meters
    public var worldSize: SIMD3<Float>          // width, height, depth in world metres (own bounds × world scale; rotation ignored)
    public var worldBoundingBox: BoundingBox    // world AABB after every transform; min.y = floor contact
    public func centerOrigin(_ target: SIMD3<Float> = .zero) -> ModelNode  // moves the bounds centre to `target` (absolute point); `.zero` = center on origin
    public func centerOrigin(normalized origin: SIMD3<Float>) -> ModelNode  // normalized AABB origin (-1..1, 0 = centre) — Android `centerOrigin(Position)` parity; `SIMD3(0,-1,0)` bottom-aligns

    // Animation — `speed` is now actually applied to the RealityKit animation (was a no-op before v4.0.10)
    public var animationCount: Int
    public var animationNames: [String]
    public func playAllAnimations(loop: Bool = true, speed: Float = 1.0)
    public func playAnimation(at index: Int, loop: Bool = true, speed: Float = 1.0, transitionDuration: TimeInterval = 0.2)
    public func playAnimation(named name: String, loop: Bool = true, speed: Float = 1.0, transitionDuration: TimeInterval = 0.2)
    public func stopAllAnimations()
    public func pauseAllAnimations()
    public func resumeAllAnimations()

    // Material
    public func setColor(_ color: SimpleMaterial.Color) -> ModelNode
    public func setMetallic(_ value: Float) -> ModelNode     // 0 = dielectric, 1 = metal
    public func setRoughness(_ value: Float) -> ModelNode    // 0 = smooth, 1 = rough
    public func opacity(_ value: Float) -> ModelNode         // 0 = transparent, 1 = opaque

    // Misc
    public func enableCollision()
    public func withGroundingShadow() -> ModelNode           // iOS 18+ / visionOS 2+
    public func withContactShadow(_ context: ContactShadowContext = .floor, intensity: Float? = nil, spread: Float = 1.6) -> ModelNode  // procedural pool at the lowest point — call after scaleToUnits / centerOrigin
    public mutating func onTap(_ handler: @escaping () -> Void) -> ModelNode
}
```

Key behaviors:
- Supports `.usdz` / `.usda` / `.usdc` / `.usd` / `.reality` through RealityKit,
  `.glb` / `.gltf` (glTF 2.0, since 4.65.0) and `.3mf` through SceneViewSwift's own
  parsers, and `.stl` / `.obj` (+ `.mtl`) / `.ply` through ModelIO. Same call for all:
  `try await ModelNode.load("models/chair.glb")`.
- glTF: node hierarchy, metallic-roughness PBR with textures (base color, metal-rough,
  normal, occlusion, emissive), alpha modes, double-sided, `KHR_materials_unlit`,
  `KHR_texture_transform`, `KHR_materials_emissive_strength`, skins and node animations
  (exposed through `animationCount` / `playAnimation(at:)` / `playAllAnimations()`;
  with several clips, `playAllAnimations()` plays them one after the other — pick one
  with `playAnimation(at:)`). Parsing and image decoding run off the main thread.
  The importer shows the base shape of morph targets and skips point and line primitives.
  A file that requires Draco, meshopt or another unsupported extension throws
  `UnsupportedModelExtensionError` (`extensionName` identifies the extension).
- `load(_:)` calls `Entity(named:)` for USD/Reality; a bundled `.glb` / `.gltf` / `.stl` /
  `.obj` / `.ply` / `.3mf` is resolved to a URL and parsed instead.
- `load(from:)` downloads to a temp file, loads, then cleans up.
- `scaleToUnits(_:)` mirrors Android's `ModelNode(scaleToUnits = 1f)`.
- `worldSize` mirrors Android's `ModelNode.worldSize`: own visual bounds × world scale, so
  parent scales count and rotation does not; a 1 m USDZ loaded as is reports `(1, 1, 1)`.
  `worldBoundingBox` is the world AABB after rotation and translation (`min.y` is where the
  model touches the floor, X/Z the footprint). Both are `@MainActor`.
- `centerOrigin(normalized:)` — **apply before positioning.** Unlike Android's `centerOrigin` (which composes additively — `position += translation`, independent of the current position), this reads the entity's **world** visual-bounds, so it does not compose with a previously-set position: call it on an unpositioned, unparented entity (load → scaleToUnits → centerOrigin, before `.position(_:)` or anchoring), and a later `.position(_:)` replaces the grounding offset.

#### Model formats and units (`ModelFormat`, `ModelUnit`, `MeshAsset`)

`ModelNode.load(contentsOf:unit:)` is the **single entry point for every supported
format**. It never trusts the file extension on its own — a model that arrived through a
share sheet, AirDrop or a download routinely has the wrong one — so
`ModelFormat.sniff(contentsOf:)` reads the file's bytes first and falls back to the
extension only when the content is not decisive.

| Format | Reader | Default unit | Notes |
|---|---|---|---|
| `.usdz` `.usda` `.usdc` `.usd` `.reality` | RealityKit | meters | Already metric; `unit:` is ignored |
| `.glb` `.gltf` | SceneViewSwift's own glTF 2.0 importer | meters | Metric by spec; external `.bin`/images resolved next to a `.gltf` |
| `.stl` | ModelIO | **millimeters** | ASCII and binary; no unit, no materials |
| `.obj` | ModelIO | meters | `.mtl` sidecar picked up when next to the file; quad faces triangulated |
| `.ply` | ModelIO | meters | ASCII and binary; per-vertex colors preserved |
| `.3mf` | SceneViewSwift's own parser | **from the file** | Zip + XML; the only mesh format here that declares its own unit |

**3MF is parsed by SceneViewSwift, not by Apple.** `MDLAsset` reads OBJ, STL, PLY and
USD; Quick Look reads USDZ and Reality; nothing on the platform opens a `.3mf` — which is
the format 3D printing standardized on. `ThreeMFDocument` is a minimal zip reader plus an
`XMLParser` over the package's `.model` parts, covering `<model unit>`, `<mesh>`,
`<components>` with row-vector transforms, `<build><item>`, `<basematerials>` and the
materials extension's `<colorgroup>` resolved per triangle, and Production-extension
`p:path` references into other parts (how Bambu Studio and Orca write project files).
External XML entities are refused — an untrusted file must not become a file read.

**The unit is the whole point.** STL, OBJ and PLY store bare numbers with no unit, and a
slicer STL means millimeters while a photogrammetry OBJ means meters. RealityKit works in
meters, so loading either without saying which is meant puts a 21 cm print in the room at
210 m. The conversion is **baked into the vertex positions**, not left as an entity scale,
so a later `.scale(_:)` is yours and does not destroy the correction.

```swift
import SceneViewSwift

// A 3D-printing STL — millimetres by default, so this is 21 cm tall in AR.
let part = try await ModelNode.load(contentsOf: stlURL)

// A photogrammetry OBJ authored in centimetres.
let scan = try await ModelNode.load(contentsOf: objURL, unit: .centimeters)

// A PLY from a phone scanner, straight from the app bundle.
let bust = try await ModelNode.load("scans/bust.ply")
```

Measure a file **before** rendering it — parsing has no RealityKit dependency and runs off
the main actor:

```swift
let asset = try MeshAsset.load(contentsOf: url)      // sniffs the format
print(asset.format, asset.unit, asset.triangleCount) // e.g. stl millimeters 15234
if let size = asset.boundsInMeters?.extents {
    print("real size:", size)                        // metres, unit applied
}
let node = try await ModelNode(asset)                // then display it
```

```swift
public enum ModelFormat: String, Sendable, CaseIterable {
    case usdz, reality, usda, usdc, usd, stl, obj, ply
    case threeMF = "3mf"
    case gltf, glb                                   // since 4.65.0
    public var fileExtension: String                 // == rawValue
    public var loader: Loader                        // .realityKit | .modelIO | .sceneView
    public var defaultUnit: ModelUnit
    public var carriesUnit: Bool                     // false for stl/obj/ply — ask the user
    public init?(fileExtension: String)
    public static func sniff(contentsOf url: URL) throws -> ModelFormat
}

public struct ThreeMFDocument: Sendable {
    public let unit: ModelUnit                       // as declared by the file
    public let parts: [MeshGeometry]                 // one per object-and-material
    public var triangleCount: Int
    public static func read(contentsOf url: URL) throws -> ThreeMFDocument
    public static func read(data: Data) throws -> ThreeMFDocument
}

public enum ModelUnit: String, Sendable, CaseIterable {
    case micrometers, millimeters, centimeters, inches, feet, meters
    public var metersPerUnit: Float
    public var symbol: String                        // "mm", "cm", "in", "ft", "m", "µm"
    public func convert(_ value: Float, to other: ModelUnit) -> Float
}

public struct MeshAsset: Sendable {
    public let format: ModelFormat
    public let unit: ModelUnit
    public let parts: [MeshGeometry]                 // one per material
    public var vertexCount: Int
    public var triangleCount: Int
    public var bounds: MeshBounds?                   // in `unit`
    public var boundsInMeters: MeshBounds?           // real-world size
    public func inMeters() -> MeshAsset
    public static func load(contentsOf url: URL, unit: ModelUnit? = nil) throws -> MeshAsset
}

public struct MeshGeometry: Sendable {
    public var name: String
    public var positions: [SIMD3<Float>]
    public var normals: [SIMD3<Float>]?              // nil when the file carried none
    public var textureCoordinates: [SIMD2<Float>]?
    public var colors: [SIMD4<Float>]?               // PLY per-vertex colours
    public var indices: [UInt32]                     // always triangles
    public var material: MeshMaterialDescription?
    public var triangleCount: Int
    public var bounds: MeshBounds?
    public func generatingNormals() -> MeshGeometry  // flat-shaded, keeps vertices welded
}

public enum ModelLoadingError: Error, Equatable {
    case unsupportedFormat(fileExtension: String)    // carries what the user tried to open
    case unreadableFile(URL)
    case malformed(reason: String)
    case emptyMesh
    case unreadableGeometry(reason: String)
}
```

Gotchas worth knowing:
- **A binary STL's 80-byte header often starts with the word `solid`.** Detecting ASCII by
  that prefix reads a binary file as empty; `sniff` uses the size arithmetic
  (`84 + 50 × triangleCount == fileSize`) first.
- **USDZ and 3MF are both zip archives.** `sniff` tells them apart by the name of the
  archive's first entry (`*.usd*` → USDZ, anything else → 3MF), not by the `PK` magic.
- **A 3MF `transform` is twelve numbers in row-vector order** (`v' = v · M`, last row =
  translation). Reading them as column-major transposes every placed part — the symptom is
  scattered geometry, not a parse error.
- **RealityKit's `MeshDescriptor` has no vertex-color channel.** A colored PLY keeps its
  full `colors` array on `MeshGeometry`, and `ModelNode` folds the *average* into the
  material tint so the model is not uniformly gray.
- **Normals are generated when a file has none** — by `MeshGeometry.generatingNormals()`,
  not `MDLMesh.addNormals`, which unwelds the mesh (a 4-vertex quad comes back as 6).
- `ModelLoadingError.unsupportedFormat` carries the extension, so a viewer can say
  "SceneView cannot open .fbx files yet" and an app can count what its users actually try.

#### LightNode — light source

```swift
public struct LightNode: Sendable {
    public static func directional(
        color: LightNode.Color = .white,
        intensity: Float = 1000,      // lux
        castsShadow: Bool = true
    ) -> LightNode

    public static func point(
        color: LightNode.Color = .white,
        intensity: Float = 1000,       // lumens
        attenuationRadius: Float = 10.0
    ) -> LightNode

    public static func spot(
        color: LightNode.Color = .white,
        intensity: Float = 1000,
        innerAngle: Float = .pi / 6,   // radians
        outerAngle: Float = .pi / 4,
        attenuationRadius: Float = 10.0
    ) -> LightNode

    // Fluent modifiers
    public func position(_ position: SIMD3<Float>) -> LightNode
    public func lookAt(_ target: SIMD3<Float>) -> LightNode
    public func castsShadow(_ enabled: Bool) -> LightNode
    public func attenuationRadius(_ radius: Float) -> LightNode
    public func shadowMaximumDistance(_ distance: Float) -> LightNode
}

// LightNode.Color
public enum Color: Sendable {
    case white
    case warm    // ~3200K tungsten
    case cool    // ~6500K daylight
    case custom(r: Float, g: Float, b: Float)
}
```

#### GeometryNode — procedural primitives

```swift
public struct GeometryNode: Sendable {
    // Primitives (simple color)
    // Simple-color factories also accept `unlit: Bool = false` (flat fill, ignores lighting)
    public static func cube(size: Float = 1.0, color: SimpleMaterial.Color = .white, cornerRadius: Float = 0) -> GeometryNode
    public static func sphere(radius: Float = 0.5, color: SimpleMaterial.Color = .white) -> GeometryNode
    public static func cylinder(radius: Float = 0.5, height: Float = 1.0, color: SimpleMaterial.Color = .white) -> GeometryNode
    public static func plane(width: Float = 1.0, depth: Float = 1.0, color: SimpleMaterial.Color = .white) -> GeometryNode
    public static func torus(majorRadius: Float = 0.4, minorRadius: Float = 0.15, color: SimpleMaterial.Color = .white) -> GeometryNode
    public static func capsule(radius: Float = 0.25, height: Float = 1.0, color: SimpleMaterial.Color = .white) -> GeometryNode
    public static func cone(height: Float = 1.0, radius: Float = 0.5, color: SimpleMaterial.Color = .white) -> GeometryNode

    // Primitives with PBR material
    public static func cube(size: Float = 1.0, material: GeometryMaterial, cornerRadius: Float = 0) -> GeometryNode
    public static func sphere(radius: Float = 0.5, material: GeometryMaterial) -> GeometryNode

    // Fluent modifiers
    public func position(_ position: SIMD3<Float>) -> GeometryNode
    public func scale(_ uniform: Float) -> GeometryNode
    public func rotation(_ rotation: simd_quatf) -> GeometryNode
    public func rotation(angle: Float, axis: SIMD3<Float>) -> GeometryNode
    public func withGroundingShadow() -> GeometryNode    // iOS 18+ / visionOS 2+
}
```

`GeometryMaterial` (enum):
```swift
public enum GeometryMaterial: @unchecked Sendable {
    case simple(color: SimpleMaterial.Color)
    case pbr(color: SimpleMaterial.Color, metallic: Float = 0.0, roughness: Float = 0.5)
    case textured(baseColor: TextureResource, normal: TextureResource? = nil, metallic: Float = 0.0, roughness: Float = 0.5, tint: SimpleMaterial.Color = .white)
    case unlit(color: SimpleMaterial.Color)
    case unlitTextured(texture: TextureResource, tint: SimpleMaterial.Color = .white)
    case custom(any RealityKit.Material)

    // Texture loading helpers
    public static func loadTexture(_ name: String) async throws -> TextureResource
    public static func loadTexture(contentsOf url: URL) async throws -> TextureResource
}
```

#### ContactShadowNode — procedural contact shadow (Android `ContactShadowNode` parity)

```swift
public enum ContactShadowContext: String, CaseIterable, Sendable { case floor, wall, tableTop }
// intensity / center / radius / softness — same values as Android's presets

public struct ContactShadowNode: @unchecked Sendable {
    public let entity: ModelEntity            // unit quad scaled to `size`, never framed, casts no shadow
    public enum Plane { case horizontal, vertical }   // XZ facing +Y (floor) / XY facing +Z (wall)
    public static let surfaceOffset: Float    // 0.005 m, as Android
    public static let defaultSpread: Float    // 1.6, Android's AR `ShadowSpread`
    public static let minimumFittedSize: Float // 0.1 m, as Android's AR placement shadow
    public init(width: Float = 1, length: Float = 1, context: ContactShadowContext = .floor,
                plane: Plane = .horizontal, intensity: Float? = nil)   // nil = context's intensity
    public var context: ContactShadowContext  // live
    public var intensity: Float               // live, clamped 0...1
    public var size: SIMD2<Float>
    public static func under(_ model: Entity, context: ContactShadowContext = .floor,
                             intensity: Float? = nil, spread: Float = 1.6) -> ContactShadowNode
    public func fit(under model: Entity, spread: Float = 1.6)
}
```

- `under(model)` adds the shadow **as a child** of the model: centered under its footprint, `spread`×
  its X/Z extents (at least 0.1 m), at its lowest point + 5 mm. It follows the model (including an
  animation of the model's root transform, not a skeletal one) and fades with its `OpacityComponent`. It stays level: it keeps the model's turn around Y but not a tilted root. Measured once — call after the mesh loads and after `scaleToUnits` /
  `centerOrigin`; call `fit(under:)` again if the model changes size.
- Free-standing on a wall: `ContactShadowNode(width: 2.4, length: 1.6, context: .wall, plane: .vertical).position([0, 1.3, -1.99])`.
- Excluded from `SceneView`'s automatic framing and from `GroundingShadowComponent`; `scaleToUnits`,
  `centerOrigin`, `enableCollision` / `collisionBounds`, `withCollision()`, `NodeGesture` handlers and `ARPlacementController.setModel(previewSize:)`
  measure the model without it, and it never gets collision shapes (not a tap target).
- AR `.placementShadow(.contact(...))`: the shadow goes on the anchor's single child (it follows the
  model when the app moves or hides it; replacing the child drops the shadow, so give the new model
  `withContactShadow()`) or on the anchor when it holds several; content already carrying a
  contact shadow gets none. With `.grounding` (and in `ARPlacementController`), content that already
  carries a contact shadow gets no `GroundingShadowComponent`: one shadow, never two.

#### AnchorNode — AR world anchors (iOS only)

```swift
public struct AnchorNode: Sendable {
    public let entity: AnchorEntity

    public static func world(position: SIMD3<Float>) -> AnchorNode
    public static func plane(alignment: PlaneAlignment = .horizontal, minimumBounds: SIMD2<Float> = .init(0.1, 0.1)) -> AnchorNode

    public func add(_ child: Entity)
    public func remove(_ child: Entity)
    public func removeAll()

    public enum PlaneAlignment: Sendable { case horizontal, vertical }
}
```

#### AugmentedImageNode — image tracking

```swift
public struct AugmentedImageNode: Sendable {
    public let imageName: String
    public let estimatedSize: CGSize
    public let anchorEntity: AnchorEntity

    public static func fromDetection(_ imageAnchor: ARImageAnchor) -> AugmentedImageNode

    // Image database creation
    public static func createImageDatabase(_ images: [ReferenceImage]) -> Set<ARReferenceImage>
    public static func referenceImages(inGroupNamed groupName: String) -> Set<ARReferenceImage>?

    public func add(_ child: Entity)
    public func removeAll()

    public struct ReferenceImage: Sendable {
        public init(name: String, image: UIImage, physicalWidth: CGFloat)
        public init(name: String, cgImage: CGImage, physicalWidth: CGFloat)
    }

    public enum TrackingState: Sendable { case tracking, limited, notTracking }
}
```

#### TextNode — 3D text labels

```swift
public struct TextNode: Sendable {
    public let entity: ModelEntity
    public let text: String

    public init(
        text: String,
        fontSize: Float = 0.05,         // meters (world space)
        color: SimpleMaterial.Color = .white,
        font: String = "Helvetica",
        alignment: CTTextAlignment = .center,
        depth: Float = 0.005,
        isMetallic: Bool = false
    )

    public func position(_ position: SIMD3<Float>) -> TextNode
    public func scale(_ uniform: Float) -> TextNode
}
```

#### VideoNode — video playback on a 3D plane

```swift
public struct VideoNode: @unchecked Sendable {
    public let entity: Entity
    public let player: AVPlayer

    public static func load(_ path: String) -> VideoNode        // bundle resource
    public static func load(url: URL) -> VideoNode              // file or http URL

    public func position(_ position: SIMD3<Float>) -> VideoNode
    public func size(width: Float, height: Float) -> VideoNode
    public func play()
    public func pause()
    public func stop()
    public func loop(_ enabled: Bool) -> VideoNode
}
```

---

### SceneEnvironment — IBL lighting

```swift
public struct SceneEnvironment: Sendable {
    public init(name: String, hdrResource: String? = nil, intensity: Float = 1.0, showSkybox: Bool = true)

    public static func custom(name: String, hdrFile: String, intensity: Float = 1.0, showSkybox: Bool = true) -> SceneEnvironment

    // Built-in presets
    public static let studio: SceneEnvironment    // neutral studio (default)
    public static let outdoor: SceneEnvironment   // warm daylight
    public static let sunset: SceneEnvironment    // golden hour
    public static let night: SceneEnvironment     // dark, moody
    public static let warm: SceneEnvironment      // slightly orange tone
    public static let autumn: SceneEnvironment    // soft natural outdoor

    public static let allPresets: [SceneEnvironment]
}
```

`SceneEnvironment.intensity` is a **linear multiplier** — `1.0` leaves the HDR's
own radiance untouched, `0.5` halves it. RealityKit's underlying
`ImageBasedLightComponent` takes a power-of-two *exponent*; `SceneEnvironment`
converts for you, so never pre-apply a `log2` to **this** property (#2897).
It is live: changing only `intensity` on the environment you pass to
`.environment(_:)` (a slider, say) rescales the IBL in place on the next update,
without reloading the HDR or blanking the skybox (#4010).

> ⚠️ **Do not carry an Android IBL value across.** Android's `Environment` has no
> intensity member; its IBL level is Filament's `IndirectLight.intensity` in
> **absolute lux**, defaulting to `DEFAULT_IBL_INTENSITY = 10_000`
> (`SceneFactories.kt`). `1.0` there is one lux — effectively black. The two
> platforms are tuned to match on the key-light-to-IBL *ratio*, not on absolute
> values, and iOS's exponent-0 baseline sits around 1000 lux equivalent. Web has
> no intensity knob at all: `environment(iblUrl, skyboxUrl)` takes none.
> The sibling `ReflectionProbeNode.intensity` is a **separate** property, but it
> now speaks the same linear multiplier and converts the same way (#2956) — so
> "never pre-apply a `log2`" holds across the whole Apple IBL surface. A probe's
> multiplier only reaches RealityKit once `environmentTexture(_:)` gives it an
> `ImageBasedLightComponent`; it may be set before or after that call.

`showSkybox: true` renders the HDR as a background. On iOS / macOS it uses
`RealityViewContent.environment = .skybox(...)`. On visionOS a windowed /
volumetric scene composites over passthrough and ignores the skybox; for a
fully immersive `ImmersiveSpace` consumer, opt in with `.immersiveSpace()`
and the HDR is rendered via a `WorldComponent`-rooted inverted sphere:

```swift
ImmersiveSpace(id: "scene") {
    SceneView { root in /* ... */ }
        .environment(.nightSky)   // showSkybox == true
        .immersiveSpace()         // render the HDR skybox on visionOS
}
.immersionStyle(selection: .constant(.full), in: .full)
```

---

### NodeBuilder — declarative scene composition

`@resultBuilder` for composing scene content inside `SceneView { }`:

```swift
@resultBuilder
public struct NodeBuilder {
    // Used automatically with @NodeBuilder closure syntax
}

// All node types conform to EntityProvider:
public protocol EntityProvider {
    var sceneEntity: Entity { get }
}
// Conformers: GeometryNode, ModelNode, LightNode, MeshNode, TextNode,
// ImageNode, BillboardNode, CameraNode, LineNode, PathNode, PhysicsNode,
// DynamicSkyNode, FogNode, ReflectionProbeNode, VideoNode, ShapeNode, ViewNode
```

---

### CameraControls

```swift
public enum CameraControlMode: Sendable {
    // Cross-platform modes (custom gesture math — orbit inertia, auto-rotate, fit-to-bounds)
    case orbit         // drag rotates the scene around the orbit pivot, pinch dollies (default)
    case pan           // drag translates the target laterally, pinch dollies
    case firstPerson   // v4.4.0+ true look-around: drag yaws/pitches the camera IN PLACE (no orbit, no teleport on mode switch), pinch adjusts FOV

    // Apple-only native modes — delegate to Apple's realityViewCameraControls(_:) modifier (#1049)
    // Custom gesture math (orbit inertia, auto-rotate, fit-to-bounds) is bypassed for these.
    // RealityKit's CameraControls is a struct with exactly .none/.tilt/.pan/.orbit/.dolly —
    // there is NO .gimbal on any SDK. SceneView implements .pan/.orbit itself for Android parity.
    case none          // disables all gesture interaction
    case tilt          // tilt camera up/down about horizontal axis
    case dolly         // zoom along look direction
}

public struct CameraControls: Sendable {
    public var mode: CameraControlMode
    public var target: SIMD3<Float> = .zero
    public var orbitRadius: Float = 2.0     // v4.4.0: was 5.0
    public var azimuth: Float = 0.0
    public var elevation: Float = .pi / 6   // 30 degrees
    public var minRadius: Float = 1.0       // v4.4.0: was 0.5
    public var maxRadius: Float = 50.0
    public var sensitivity: Float = 0.005
    public var isAutoRotating: Bool = false
    public var autoRotateSpeed: Float = 0.3
    // firstPerson FOV controls (#1034)
    public var fov: Float = 60.0
    public var minFov: Float = 10.0
    public var maxFov: Float = 120.0
    public var pinchFovSpeed: Float = 0.05
}
```

With auto-framing on (the default), `SceneView` overwrites `minRadius` / `maxRadius`
from the content's bounds: the floor is 1.1 × the bounding-sphere radius, so a pinch
never puts the camera inside the model, and the ceiling is 20 ×. Once the user pinches
or orbits, the framing pass stops re-fitting the camera unless the content grows by
more than 25 % (another streamed model); `.recenterCamera(_:)` hands it back (#4009).

#### Camera paths — `CameraPosePath` and `CameraPathPlayer` (v4.64.0+)

The Swift port of Android's keyframed pose paths (#4836): same sampling rules, same presets,
same player, so a path authored on one platform plays the same on the other. A
`CameraTimeline` (`durationSeconds`, `loop`, `poseAt(_ seconds:)`) is a pure function of time —
a scrubbed frame and a played frame at the same time are the same pose.

```swift
@StateObject private var player = CameraPathPlayer(timeline: placeholderPath)  // play(), pause(), toggle(), restart(), seek(to:), speed, loop

// Once the model is loaded and the view laid out:
player.timeline = CameraPosePath.orbit(
    bounds: model.entity.visualBounds(relativeTo: nil),   // one turn, framed from the subject's box
    aspect: Float(size.width / size.height),              // the 3D view's own aspect
    durationSeconds: 12)
player.restart()

SceneView { root in root.addChild(model.entity) }
    .cameraGesturesEnabled(false)                         // the path owns the camera
    .autoCenterContent(false)
    .cameraPose(SceneCameraPose(player.pose, focusDistance: 2))
    .background {
        TimelineView(.animation(paused: !player.isPlaying)) { context in
            Color.clear.onChange(of: context.date) { _, date in
                player.advanceFrame(at: date.timeIntervalSinceReferenceDate)
            }
        }
    }
Slider(value: Binding(get: { Double(player.progress) },
                      set: { player.seek(to: Float($0) * player.durationSeconds) }))
```

- `CameraPose(position:quaternion:)` looks down its local -Z; `CameraPose.lookingAt(eye:target:)`
  builds one. `CameraPosePath(keyframes:interpolation: .catmullRom, easing: .linear,
  pathEasing: nil, lookAt: nil, up: CameraPose.worldUp, loop: false)` — keys are
  `CameraPoseKeyframe(pose:seconds:easing:)`; positions `.linear` or `.catmullRom` (tangents
  capped so a pause is not overshot, a turn back of more than 120° stops on its key, two keys at
  one time are a cut, a closed loop is smooth across its seam); rotations slerp the short way;
  `lookAt` re-aims the camera at a point every instant. `CameraEasing` is `.linear`, `.inOut`,
  `.expressive` or `.cubicBezier(x1, y1, x2, y2)`.
- Presets: `orbit(bounds:verticalFovDegrees: 60, aspect:durationSeconds: 12, turns: 1,
  elevationDegrees: 20, startAzimuthDegrees: 0, margin: 1.15, loop: true)` (radius from
  `CameraControls.fitRadius`, the fit SceneView's own auto-framing uses; 32 keys a turn; a
  fractional turn count keeps turning lap after lap), `travelling(from:distance:durationSeconds:)`
  (along the camera's right axis, heading held), `dolly(target:from:toDistance:durationSeconds:)`
  (along the line of sight).
- `CameraPathPlayer` is a `@MainActor ObservableObject` (`seconds`, `progress`, `isPlaying`,
  `isFinished`, `durationSeconds`, `loop`, `speed`); `advance(_:)` / `advanceFrame(at:)` move it by
  wall-clock time, so 60 and 120 Hz reach the same pose at the same time. A new `timeline` keeps
  the playhead, wrapped or clamped into its duration. For a fixed-rate render call
  `timeline.poseAt(Float(frame) / fps)` directly.
- A SceneView camera is an orbit camera: `SceneCameraPose(_:focusDistance:)` (or
  `CameraControls.follow(_:focusDistance:)`, and `cameraPose()` to read one back) keeps the eye and
  look direction exact for any focus distance, but has no roll and clamps the pitch to ±85°.
  Keep `focusDistance` inside `minRadius…maxRadius` (1…50 with `autoCenterContent(false)`).

---

### Entity modifiers (extension on RealityKit.Entity)

Fluent, chainable helpers available on any `Entity`:

```swift
extension Entity {
    public func positioned(at position: SIMD3<Float>) -> Self
    public func scaled(to factor: Float) -> Self
    public func scaled(to scale: SIMD3<Float>) -> Self
    public func rotated(by angle: Float, around axis: SIMD3<Float>) -> Self
    public func named(_ name: String) -> Self
    public func enabled(_ isEnabled: Bool) -> Self
}
```

---

### SceneRecorder on iOS — photo and MP4 of the scene, no SwiftUI chrome

Same API shape as Android's `SceneRecorder` (#4821). Attach it to a `SceneView` or `ARSceneView` (AR: camera feed included) with `.sceneRecorder(_:)`; it captures the rendered scene only, never the SwiftUI views around it. Use `ARRecorder` (ReplayKit) when you want the whole screen.

```swift
@StateObject private var recorder = SceneRecorder()

SceneView { root in /* ... */ }
    .sceneRecorder(recorder)

let image = await recorder.takePhoto()                         // full-resolution UIImage
let file = await recorder.savePhoto(format: .png)              // Documents/captures/scene_<stamp>.png
recorder.startRecording(settings: VideoSettings(recordAudio: true, maxDuration: 60))
let clip = await recorder.stopRecording()                      // SceneRecording? (url, width, height, duration)
```

- `VideoSettings` defaults: H.264 MP4 inside 1920 x 1080 (aspect kept, even edges), 30 fps, 12 Mbit/s, no audio, no limit. A box beyond H.264 level 5.2 (4096 per edge, 4096 x 2304 frame) steps down through 1080p, 720p, 540p, 360p. The size is fixed at start: a view turned mid-recording is letterboxed, not stretched (the even-edge rounding, under 1 % of aspect, is filled). The video is never longer than `maxDuration`: frames past it are refused.
- `recordAudio` needs microphone permission (`NSMicrophoneUsageDescription`), never requested by the recorder; without it the video is silent. The app's audio session is not reconfigured by the capture session; a category that can already record is activated, never deactivated or switched. Otherwise it is switched to `.playAndRecord` (mixing with other audio) for the recording, then put back unless the app changed the category in the meantime; it is deactivated first with `.notifyOthersOnDeactivation` only when it was inactive before (another app playing over a non-mixing category), so the app's own sound is never cut. If the switch fails, nothing is activated and the video is silent. Two recorders using the microphone at the same time share the app's one audio session: the first recording to end hands it back, so the other recording loses its audio from then on. One recorder serves one scene at a time; a scene it left takes it back only once the other scene lets it go. `hasAudio` is `true` only when a microphone sample was written.
- `@Published` state: `isAttached`, `isRecording`, `elapsedTime` (4 Hz), `lastRecording`, `lastError`. `onRecordingFinished` fires on every stop, including `maxDuration` (`reachedMaxDuration == true`); `nil` when no frame was written.
- `overlay = CaptureOverlay { context, size in ... }` draws a watermark on every photo and video frame (top-left origin, capture pixels), never on the live view.
- A recording finishes when its view leaves the window or the app goes to the background; the recorder attaches again when the view comes back.

---

### RerunBridge (iOS only) — stream AR data to Rerun viewer

```swift
public final class RerunBridge: ObservableObject {
    @Published public private(set) var eventCount: Int

    public init(
        host: String = "127.0.0.1",
        port: UInt16 = 9876,
        rateHz: Int = 10          // max frames/sec; 0 = unlimited
    )

    // Connection lifecycle
    public func connect()      // non-blocking; uses NWConnection on background queue
    public func disconnect()
    public func setEnabled(_ enabled: Bool)

    // High-level convenience (honours rate limiter)
    public func logFrame(_ frame: ARFrame)    // logs camera pose + planes + point cloud

    // Low-level per-event loggers
    public func logCameraPose(_ camera: ARCamera, timestampNanos: Int64)
    public func logPlanes(_ planes: [ARPlaneAnchor], timestampNanos: Int64)
    public func logPointCloud(_ cloud: ARPointCloud, timestampNanos: Int64)
    public func logAnchors(_ anchors: [ARAnchor], timestampNanos: Int64)
}
```

Usage with `ARSceneView`:
```swift
@StateObject private var bridge = RerunBridge(host: "127.0.0.1", port: 9876, rateHz: 10)

var body: some View {
    ARSceneView()
        .onFrame { frame, _ in bridge.logFrame(frame) }
        .onAppear { bridge.connect() }
        .onDisappear { bridge.disconnect() }
    Text("Events: \(bridge.eventCount)")
}
```

Threading: all I/O runs on a private `DispatchQueue` via `NWConnection`. `log*` methods
are non-blocking — hand off data from any thread (ARKit delegate queue, main thread).
Backpressure is absorbed by `rateHz`. Wire format: JSON-lines consumed by
`tools/rerun-bridge.py` Python sidecar.

---
