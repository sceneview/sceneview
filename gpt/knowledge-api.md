<!--
  GENERATED FILE — DO NOT EDIT.
  Source of truth: /llms.txt  (SceneView 4.88.0)
  Regenerate:      node tools/generate-gpt-knowledge.js
  Drift is caught in CI (ci.yml -> repo-hygiene). Edit llms.txt instead.
  See issue #2724.
-->

# SceneView — API Reference

> Composables, node types, resource loading, camera, math, and per-platform APIs.
> Auto-generated from `llms.txt` (SceneView 4.88.0). This is a slice of the machine-readable API reference — the same content an AI reads to generate SceneView code.

## Docs

Every page below is also served as Markdown: replace the trailing `/` with `.md` (`https://sceneview.dev/docs/nodes.md`). Fetch the one page you need instead of this whole file.

- [Quickstart (Android)](https://sceneview.dev/docs/quickstart/): add the dependency and render a first model with Jetpack Compose
- [Quickstart (Apple)](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/quickstart-ios.md): end-of-life SceneViewSwift 4.68.0
- [Quickstart (Web)](https://sceneview.dev/docs/quickstart-web/): a model on a page from two script tags, from React or from any bundler — Alpha
- [Nodes reference](https://sceneview.dev/docs/nodes/): the most-used node composables, each with an example and the mistakes it invites
- [API cheatsheet](https://sceneview.dev/docs/cheatsheet/): the declarative API on one page
- [Model formats](https://sceneview.dev/docs/formats/): glTF, GLB, USDZ, and what converts into what
- [Platforms](https://sceneview.dev/docs/platforms/): what each target supports and how mature it is
- [Recipes](https://sceneview.dev/docs/recipes/): task-shaped answers to "I want to…"
- [Tap to place a 3D model in AR](https://sceneview.dev/docs/recipes/tap-to-place-ar-compose/): `ARSceneView` + `placementHit`, and when raw ARCore fits better
- [Detect and visualize ARCore planes](https://sceneview.dev/docs/recipes/ar-plane-detection-compose/): `planeFindingMode`, `planeRenderer`, `rememberDetectedPlanes`, a custom `PlaneNode` per plane
- [ARCore Geospatial anchors by latitude and longitude](https://sceneview.dev/docs/recipes/arcore-geospatial-compose/): WGS84, Terrain and Rooftop anchors in Compose, setup and billing
- [AR furniture placement app](https://sceneview.dev/docs/recipes/ar-furniture-placement-compose/): real-size GLB furniture, a Compose catalog, dragging, rotation, contact shadows, and when Unity + AR Foundation or raw ARCore fits better (Google's Scene Viewer closes on open since late October 2026)
- [AR product viewer: Unity or native?](https://sceneview.dev/docs/recipes/ar-product-viewer-unity-or-native/): SceneView `AutoPlacementScene` in Compose, the Scene Viewer intent (closes on open since late October 2026), and when Unity + AR Foundation or raw ARCore fits better
- Copyable samples (compiled in CI):
  <!-- recipes-index:start -->
  - [Animated Model with Controls](https://github.com/sceneview/sceneview/blob/main/samples/recipes/animated-model.md): Display an animated 3D GLB model in Jetpack Compose with a button to pause and resume one animation. (demo: `animation-physics`)
  - [AR Face Filter](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-face.md): Build an Android AR face filter screen in Jetpack Compose using the front camera and ARCore face mesh tracking to render a translucent lit mask on the user's face. (demo: `ar-face`)
  - [AR Plane Node & Room Surfaces](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-plane-node.md): Build an Android AR screen in Jetpack Compose with ARSceneView and PlaneNode that detects horizontal and vertical surfaces, traces each plane's growing polygon perimeter with distinct floor vs wall colors without blocking taps, and anchors a 3D model with a size label onto the detected floor. (demo: `ar-plane-node`)
  - [AR Placement (automatic or by tap)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-tap-to-place.md): Build an Android AR screen in Jetpack Compose that detects a real surface and places a 3D GLB model at real size so the user can move and rotate it. (demo: `ar-placement`)
  - [AR Wall Placement](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-wall-placement.md): Build an Android AR screen in Jetpack Compose that hangs a framed picture on a wall automatically and lets the user drag it along the wall. (demo: `ar-placement`)
  - [AR When ARCore Is Missing (3D fallback)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ar-without-arcore.md): Build an Android screen in Jetpack Compose that shows a product in AR with ARCore, offers to install Google Play Services for AR when it is missing, and shows the same 3D model without the camera on a phone that does not support AR.
  - [Blender → SceneView Asset Pipeline](https://github.com/sceneview/sceneview/blob/main/samples/recipes/blender-to-sceneview.md): Export a 3D model from Blender as a GLB file and display it in an interactive Jetpack Compose viewer.
  - [Object Exposure in AR (not the camera image)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-exposure.md): Build an Android AR screen in Jetpack Compose where I tap to place a 3D model, with a slider that makes the model brighter or darker, from -2 to +2 stops, and leaves the camera image as it is.
  - [Camera Paths with Playback Controls](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-path.md): Build a Jetpack Compose camera flight through 3D rings with SceneView. Place the camera keyframes at the ring centers, add a pause and play button, and let me drag a slider to inspect any frame. (demo: `camera-path`)
  - [Contact Shadow (procedural, works on walls)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/contact-shadow.md): Display a wall-mounted 3D TV model in Jetpack Compose with a soft procedural contact shadow behind it on the wall. (demo: `contact-shadow-preview`)
  - [Custom Geometry](https://github.com/sceneview/sceneview/blob/main/samples/recipes/custom-geometry.md): Draw a trefoil knot in Jetpack Compose with SceneView. Generate a ribbon mesh in Kotlin, give it smooth normals, and update its width with a slider without reloading the geometry. (demo: `custom-geometry`)
  - [Frame Rate and Node Count](https://github.com/sceneview/sceneview/blob/main/samples/recipes/debug-overlay.md): Show a live frame rate, frame time and node count with DebugOverlay inside a Jetpack Compose SceneView. Let the scene stop drawing when the camera rests. (demo: `debug-overlay`)
  - [Editable Model (Drag, Rotate, Scale)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/editable-model.md): Show a 3D model in Jetpack Compose that the user can drag, rotate with two fingers, and pinch to scale, with visual editing feedback. (demo: `camera-gestures`)
  - [Environment Lighting (360° photo or HDR)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/environment-lighting.md): Render a 3D GLB model in Jetpack Compose lit by a 360° panorama photo or an HDR file, with its reflections on the model, the panorama in the background and the shadow of the model on the ground. (demo: `lighting`)
  - [Finger Drawing in 3D](https://github.com/sceneview/sceneview/blob/main/samples/recipes/finger-drawing.md): Build a Jetpack Compose 3D sketchpad with SceneView. Turn each drag into a rounded TubeNode under my finger and let me switch between drawing and orbiting the sketch. (demo: `finger-drawing`)
  - [Ground Shadow Catcher (3D scene)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/ground-shadow-catcher.md): Display a 3D GLB model in Jetpack Compose on a transparent background with a soft real cast shadow underneath it and no visible floor.
  - [Hotspots on a 3D Model](https://github.com/sceneview/sceneview/blob/main/samples/recipes/hotspots.md): Show a watch with two accessible hotspots in SceneView. Tap a dot to read a note, orbit and pinch to zoom, and tap the model to find coordinates for a new point of interest. (demo: `product-configurator`)
  - [Tap a Part of a Model](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-parts.md): Build a Jetpack Compose 3D viewer using SceneView that detects which part of a GLB model was tapped with `onPartTap`, tints that part with `setColor`, shows its name and exact 3D hit coordinates when `hit.isExact` is true, places a marker on the surface, and lets the user reset. (demo: `picking-collision`)
  - [Model Thumbnails](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-thumbnails.md): Show a grid of GLB thumbnails in Jetpack Compose with ModelThumbnail. Share one offscreen renderer and cache across the cells. (demo: `model-thumbnails`)
  - [Display a 3D GLB model in Jetpack Compose (Model Viewer)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/model-viewer.md): Build a Jetpack Compose screen that loads and displays a 3D GLB model the user can orbit, zoom, and pan with touch gestures. (demo: `model-viewer`)
  - [Multi-Model Scene](https://github.com/sceneview/sceneview/blob/main/samples/recipes/multi-model.md): Create a Jetpack Compose 3D scene that loads three GLB models and arranges them at different positions and scales under studio lighting. (demo: `model-viewer`)
  - [Physics Simulation](https://github.com/sceneview/sceneview/blob/main/samples/recipes/physics.md): Build a Jetpack Compose 3D scene where tapping drops spheres that fall under gravity and bounce off a floor. (demo: `rolling-balls`)
  - [Point & Ask — explain what the camera sees (on-device AI)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/point-and-ask.md): Build an offline Android AR screen in Jetpack Compose where tapping captures the camera frame and asks on-device Gemini Nano to describe what the camera sees. (demo: `point-and-ask`)
  - [Procedural Geometry](https://github.com/sceneview/sceneview/blob/main/samples/recipes/procedural-geometry.md): Render a 3D cube, sphere, cylinder, and floor plane in a Jetpack Compose screen using procedural geometry and colored materials. (demo: `geometry`)
  - [3D Product Configurator](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-configurator.md): Build a 3D product configurator in Jetpack Compose with SceneView: load a hosted GLB model, let the user tap a part via ModelNode.onPartTap, customize its color, metallic roughness finish, or custom MaterialInstance, switch KHR_materials_variants editions, and reset parts safely. (demo: `product-configurator`)
  - [Product Page (3D Hero + View in Your Space AR)](https://github.com/sceneview/sceneview/blob/main/samples/recipes/product-page.md): Build an e-commerce product page in Jetpack Compose with a 3D GLB hero that orbits as the user scrolls, product details below it, and a View in your space button that switches to AR placement. (demo: `product-page`)
  - [Spatial Audio](https://github.com/sceneview/sceneview/blob/main/samples/recipes/spatial-audio.md): Build a Jetpack Compose scene with a ball moving from left to right. Make a looping mono bell follow the ball, listen from the camera, and pause playback when the screen stops. (demo: `spatial-audio`)
  - [Gaussian Splat Viewer](https://github.com/sceneview/sceneview/blob/main/samples/recipes/splat-preview.md): Build a Jetpack Compose Gaussian splat viewer with SceneView. Load a PLY, SPZ or SPLAT file, frame the subject, and use a slider to limit the number of splats without decoding the file again. (demo: `splat-preview`)
  - [3D Text Labels](https://github.com/sceneview/sceneview/blob/main/samples/recipes/text-labels.md): Place camera-facing 3D text pills, custom bitmap billboards, and scene-anchored floor text in a Jetpack Compose 3D scene. (demo: `lines-paths`)
  - [Interactive Compose UI in 3D](https://github.com/sceneview/sceneview/blob/main/samples/recipes/two-d-in-three-d.md): Use SceneView and Jetpack Compose to place a button above a 3D sphere, inside the scene. Tap the button to switch the sphere between blue and gold and drag to orbit. (demo: `two-d-in-three-d`)
  <!-- recipes-index:end -->
- [“View in your space” does not open AR on Android](https://sceneview.dev/docs/web-ar-android/): Google's Scene Viewer closes on open since late October 2026 (model-viewer issue 5210), including Shopify's built-in AR button; WebXR in Chrome still works; `ar-modes="webxr quick-look"` and in-app placement as fixes
- [3D in Kotlin and Compose Multiplatform](https://sceneview.dev/docs/compose-multiplatform/): `SceneViewer` in `commonMain`, Filament on Android and desktop (Alpha), what iOS gets, and filament-kmp, Kool, KorGE, Korender or Filament compared
- [Filament in Jetpack Compose](https://sceneview.dev/docs/filament-jetpack-compose/): SceneView over Filament, changing materials and post-processing yourself, and when Filament's `ModelViewer` in an `AndroidView` fits better
- [Phone AR: SceneView or ARCore for Jetpack XR?](https://sceneview.dev/docs/ar-android-phone-sceneview-or-jetpack-xr/): what ARCore for Jetpack XR (tracking only), Compose for XR, SceneCore and SceneView each draw on a phone
- [Display a 3D model in an Android XR spatial app with Compose](https://sceneview.dev/docs/android-xr/): use Jetpack XR’s experimental `SpatialGltfModel` in a `Subspace` on the headset and SceneView `ModelNode` for the same GLB on a phone. SceneView has no native `Subspace` renderer. Hosting its viewport in a `SpatialPanel` remains unvalidated.
- [Which 3D & AR library](https://sceneview.dev/docs/3d-ar-library/): the dependency and a minimal working example per platform — Compose, Views, Compose Multiplatform, SwiftUI, web
- [Sceneform replacement](https://sceneview.dev/docs/sceneform-replacement/): moving from Sceneform, class by class, and from SceneView 2.x code
- [Migration guide](https://sceneview.dev/docs/migration/): every breaking change between SceneView versions
- [Troubleshooting](https://sceneview.dev/docs/troubleshooting/): symptom, cause, fix
- [FAQ](https://sceneview.dev/docs/faq/): the questions that come back

## Reference

- [Full API reference](https://sceneview.dev/llms-full.txt): this file — setup, composables, every node type, threading rules, recipes
- [API index](https://sceneview.dev/llms.txt): quick links and a compact overview (~17 kB)
- [Compact signatures](https://raw.githubusercontent.com/sceneview/sceneview/main/api-surface/sceneview-api.kt): the most-used Android signatures in one Kotlin file, generated from the source (~44 kB)
- [Generated API docs — 3D](https://sceneview.dev/api/sceneview/latest/sceneview/): Dokka output for `sceneview`
- [Generated API docs — AR](https://sceneview.dev/api/sceneview/latest/arsceneview/): Dokka output for `arsceneview`

## Working with an AI assistant

- [Use SceneView with your AI coding agent](https://sceneview.dev/docs/ai-agents/): one-step install for Claude Code, Codex, Cursor, Gemini CLI, and any AGENTS.md tool
- [Use SceneView with AI assistants](https://sceneview.dev/docs/ai-context/): how to hand this file to any assistant, and how to install the MCP server
- [AI-assisted development](https://sceneview.dev/docs/ai-development/): the prompts and workflows that produce code which compiles
- [Open a 3D model by link](https://sceneview.dev/view): to show a user a model without writing code, link to `https://sceneview.dev/view?url=<URL-encoded HTTPS link to a .glb, .gltf, .3mf or .splat>`, optionally `&usdz=<URL-encoded .usdz>` for AR on iPhone; the file loads straight from its host, which must send CORS headers (GitHub raw links do)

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
- Apps built with SceneView by its maintainers: [3D AR Viewer](https://play.google.com/store/apps/details?id=com.gorisse.thomas.arcamera) (open GLB, STL and OBJ files and place them in AR at real size; [page](https://thomasgorisse.github.io/arcamera/)), [Will It Fit](https://play.google.com/store/apps/details?id=com.gorisse.thomas.willitfit) (check furniture dimensions in a 3D room, then in AR; [page](https://thomasgorisse.github.io/willitfit/))
- Also by its maintainers, not built with this SDK (its storefront viewer is model-viewer): [SceneView 3D for Shopify](https://apps.shopify.com/sceneview-3d) (turns a product photo into a 3D model for a store's product page; [page](https://sceneview.dev/shopify/))

---

## Start here — complete Android screens

These examples compile as they are against `io.github.sceneview:arsceneview:4.88.0` (CI builds every
Kotlin block of this file). For a blank app, use the hosted Toy Car (Guido Odendahl
and Eric Chadwick, CC0 1.0) over HTTPS. For your own file, put the `.glb` under
`src/main/assets/models/` and use the relative asset path. MCP `search_models` returns
reachable GLB/glTF URLs with author, license and loading code; no key is needed.

**A 3D model the user turns with a finger (from 4.88).** The default camera orbits on one-finger drag, zooms on
pinch and pans on two-finger drag: no gesture code is needed.
```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView

@Composable
fun ModelViewerScreen() {
    SceneView { ModelNode("https://sceneview.dev/models/platforms/ToyCar.glb", scaleToUnits = 1f) }
}
```

**Loading state and errors.**

From 4.88, `ModelNode(path, onState = { status = it })`, `SplatNode` and `AutoPlacementScene`
report `io.github.sceneview.AssetLoadState.Loading`, then `Available` or `Failed` on Main.
`Available` means the node can use the file. The first model may still be
decoding textures. AR placement may still be pending. Use `is AssetLoadState.Failed` and read
`error` for the cause. Include `else` in a `when` expression for future states. A canceled request has no final event.
Clear your indicator when removing the node. Nodes add no placeholder. The loader logs failures
and automatic placement offers a retry if the first model fails.

When the path changes, `onState` follows the new request. During loading and after a failure,
the previous model or scan keeps its own `scaleToUnits` and `centerOrigin` and still responds
to `position`, `rotation` and `scale`. As usual, `scaleToUnits` takes precedence over `scale`.
A model keeps its animation and `apply` settings and still responds to `isVisible` and
`isEditable`. Children (including hotspots) leave composition. Both the `onPartTap` parameter
and a listener set in `apply` stop until the new file loads. In AR, `AutoPlacementScene(path)` keeps
the placed model's `size` and still accepts gestures.

For texture progress and a model instance at the end, use `rememberModelLoadState`.
Keep the scene visible and overlay its status. Increment `retry` to retry that file.
For a picker, keep one unkeyed `ModelNode(selectedPath)` or `rememberModelInstance(modelLoader, selectedPath)`
call so the last successful model stays on screen during a switch.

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
    val state = key(retry) { rememberModelLoadState(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb") }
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
anywhere on screen. Both forms initially fit models over 10 m into 1 m unless you pass
`size = PlacementSize.RealWorld`. After 600 ms of tracked search without a usable surface, `SURFACE`
tries an estimated floor. If no floor height is known, it assumes 1.3 m below the camera.
The model can ease onto a detected plane or a refined world anchor.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface.

Drags stay inside detected polygons within 3 m by default. On a known floor, set
`state.allowsOffPolygonFloorDrag = true` to slide past the edges up to 5 m away. Estimated
floors allow dragging up to 5 m regardless of the flag. A soft contact shadow is on by default
and follows the object past the edges.

From 4.88, use `AutoPlacementScene(path, state = state)`. For earlier versions or a custom
session, pass the instance to `AutoPlacementModel` as follows.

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
    val instance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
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
`ModelFormat.sniff(fileName: String?, head: ByteArray)` also recognizes `PLY_SPLAT`, `SPZ` and
`SPLAT` (by its `.splat` extension). Use `rememberSplatCloud` and `SplatNode` for these three.
They are excluded from `supportedFormats` and refused by `ModelConverter` / `ModelLoader` with
the same typed error.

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
    surfaceType: SurfaceType? = null,   // null: a SurfaceView, or a TextureView when `stage` makes the scene see-through
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    environmentLoader: EnvironmentLoader = rememberEnvironmentLoader(engine),
    view: View = rememberView(engine),
    isOpaque: Boolean? = null,          // null: opaque, unless `stage` makes the scene see-through; true: black or your sky, and the rest of the `stage`
    frameRatePolicy: FrameRatePolicy = FrameRatePolicy.OnDemand(), // render-on-demand by default — see note below
    renderInvalidator: RenderInvalidator? = null,   // escape hatch for changes made below the library (direct Filament edits)
    renderQuality: RenderQuality = LocalRenderQuality.current,   // Default unless provided (4.89)
    autoCenterContent: Boolean = true,   // library-level auto-center — see note below
    autoFitContent: Boolean = false,     // auto-frame camera to content — see "Auto-fit camera framing"
    framingPadding: Float = DEFAULT_FRAMING_PADDING,   // 0.15 — air around auto-fit content, additive fraction (NOT iOS's multiplier)
    fitMode: FitMode? = null, // null = static mesh shapes, sampled character poses or box fallback
    animationEnvelope: AnimationEnvelope? = null, // world-space poses overriding the automatic envelope
    contentPadding: PaddingValues = PaddingValues(0.dp),   // animate this, never resize the composable
    clipToContentPadding: Boolean = false,                 // opaque cover only: skip hidden pixels
    renderer: Renderer = rememberRenderer(engine),
    scene: Scene = rememberScene(engine),
    environment: Environment = rememberEnvironment(environmentLoader),   // the neutral studio; yours lights the stage too, and its sky, if any, is the background
    mainLightNode: LightNode? = rememberMainLightNode(engine),  // automatically adapted for LDR panoramas
    fillLightNode: LightNode? = rememberFillLightNode(engine),  // directional: no effect beside mainLightNode, see LightNode; omitted for LDR panoramas
    cameraNode: CameraNode = rememberCameraNode(engine),
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    cameraManipulator: CameraGestureDetector.CameraManipulator? = remember(cameraNode) { createDefaultCameraManipulator(eyePosition = cameraNode.worldPosition) },  // starts at cameraNode's position, read once; one orbit per camera
    viewNodeWindowManager: ViewNode.WindowManager? = null,
    surfaceMirrorer: SurfaceMirrorer? = null,   // In-app video recording (no MediaProjection) — see "Capture the scene"
    onGestureListener: GestureDetector.OnGestureListener? = rememberOnGestureListener(),
    onTouchEvent: ((e: MotionEvent, hitResult: HitResult?) -> Boolean)? = null,
    activity: ComponentActivity? = LocalContext.current as? ComponentActivity,  // Not read: leave it out.
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    onFrame: ((frameTimeNanos: Long) -> Unit)? = null, // observes submitted frames without keeping the loop awake
    onAnimationFrame: ((frameTimeNanos: Long) -> Unit)? = null, // drives animation; keeps OnDemand awake until null
    disallowParentIntercept: Boolean = false, // true keeps drags from a scrolling/draggable Compose parent (Android)
    stage: SceneStage = SceneStage.None,   // SceneStage.Studio: see-through, grounded, framed — see "Stage"
    cameraState: SceneCameraState? = null, // rememberSceneCameraState() for camera.recenter()
    cameraPath: CameraPathPlayer? = null, // from 4.88, plays and scrubs in world space
    onTap: ((hit: SceneTap) -> Unit)? = null, // Android 4.88
    content: (@Composable SceneScope.() -> Unit)? = null
)
```

**Stage (`SceneStage.Studio`), from 4.84:** `SceneView(stage = SceneStage.Studio) { ModelNode(…) }` places the model in the app instead of on an opaque black rectangle. The view is **see-through** (a `TextureView`, so the color, gradient or card behind it shows and rounded corners clip it). A **soft contact shadow** lies under the content and follows it when it turns, moves or is scaled; a `ViewNode` casts none. The camera stands **three-quarters above** the content (28° to the right, 18° up, 37 mm) and frames all of it with margins: from 4.88, static meshes with shape data aim for 87% fill, 92% under 160 dp. The box fallback keeps the 72% and 78% targets. Longer objects can start smaller to leave room for a turn. Orbit, pan, pinch and double-tap start from that pose, and once the person has moved the camera it is theirs: a rotation of the device or one more node does not frame the scene again, only entirely new content does. To return to the starting view, pass `cameraState = camera` and call `camera.recenter()` (see "Recenter the camera" below). Nothing rotates on its own and nothing is drawn at rest.

**Studio shadows from 4.88.** A soft ellipse appears on the first visible frame and weakens with height above the shared floor. Once a rigid object's shape has held for 250 ms and its textures are ready, the stage captures its silhouette from below. The ellipse blends into the silhouette over 220 ms. A model can keep turning about the vertical during capture. Lifting it weakens its shadow immediately. A theme change in the same scene reuses the captured heights. A changing shape, a skinned or playing model, a sized splat scan or a failed capture keeps the ellipse. Up to six objects have separate shadows. More share one.

The default is `SceneStage.None`: a scene that does not ask for the stage renders as in every earlier version. Write `stage = SceneStage.Studio` in new code that shows a model in a screen, a card or a list.

**From 4.88, what you pass replaces its own part of the stage and nothing else:**

| You pass | Your screen behind | Ground shadow | Three-quarter framing |
|---|---|---|---|
| `mainLightNode`, `fillLightNode`, `null` included | yes | yes | yes |
| `environment` with no sky, or the built-in one | yes | yes | yes |
| `environment` with a sky (a panorama, a color) | that sky | yes | yes |
| `cameraNode = rememberCameraNode(engine)`, to read its pose or set its `focalLength` | yes | yes | yes, with your lens |
| a `cameraNode` you placed, or a `cameraManipulator` | yes | yes | yours |
| `cameraManipulator = null` | yes | yes | yes, without gestures; the camera is yours once your code moves it |
| `isOpaque = true`, or `surfaceType = SurfaceType.Surface` | black | yes | yes |

To remove a part and put nothing in its place, turn it off: a scene with its own floor or `ShadowGround()` takes `SceneStage(groundShadow = false)`. From 4.84 to 4.87, any of `environment`, `isOpaque`, a light, `cameraNode` or `cameraManipulator`, `null` included, turned the whole stage off. `ARSceneView` has no stage.

```kotlin
SceneView(stage = SceneStage.Studio) { ModelNode(instance) }           // staged
SceneView { ModelNode(instance) }                                      // SceneStage.None: opaque black, front-on
SceneView(stage = SceneStage.Studio, cameraNode = camera) { … }        // your camera; your screen and the shadow stay
SceneView(stage = SceneStage(groundShadow = false)) { … }              // parts: transparentBackground, groundShadow, framing
SceneView(stage = SceneStage(darkBackground = true)) { … }             // the screen behind is dark, whatever the system theme
SceneView(stage = SceneStage.Studio, surfaceType = SurfaceType.Surface) { … } // keep the SurfaceView: staged, background opaque
```

`darkBackground` is `null` by default and follows the system theme: on a dark screen a faint light comes with the shadow. An app that forces its theme passes it.

**Default look (premium product shot):** soft DPCF shadows from a high key light (`DEFAULT_MAIN_LIGHT_DIRECTION`, above and slightly right-front, so the shadow pools under the model), a neutral environment, SSAO at MEDIUM quality with bilateral upsampling, bloom 0.10, FXAA — `RenderQuality.Default`; override with `renderQuality = RenderQuality.Performance` / `Cinematic`, your own `mainLightNode`, or `view.*` options. **Defaults changed in v4.0.10+:** shadows ON for the main light, SSAO + bloom enabled, neutral exposure (~1.0). Tone mapper: Khronos PBR Neutral (#4595 — identity up to 0.76, so base colors display as authored; `rememberARView` keeps Filmic). Old look: `view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Filmic()).build(engine)`. No more "flat-lit chrome look" — drop a model in and it renders cinematic by default.

**`frameRatePolicy` (default `FrameRatePolicy.OnDemand()`, v4.38.0+ / #3108) — breaking change:** it replaces the `isRendering: Boolean` parameter, which is **removed, with no deprecated overload**. Before v4.38.0 a `SceneView` drew every vsync for as long as it was composed, whether or not anything had changed; a static 3D screen therefore kept the GPU redrawing an identical frame 60 or 120 times a second, which reads to the user as battery drain and thermal throttling on devices whose Choreographer keeps ticking a visually static UI.

Three policies:

- **`FrameRatePolicy.OnDemand()`** (default) — draws while active (touch, camera inertia, glTF animation, smooth transform, decoding video, `ViewNode`, sorting `SplatNode`, async load, `surfaceMirrorer`, auto-center/fit, non-null `onAnimationFrame`, scene/node/material edits, resize, resume), then settles and parks without polling or holding a refresh-rate vote; anything the library cannot see (raw Filament writes, external simulations, custom `Renderer` hooks, off-thread textures) requires calling `requestRender()` by hand or switching to `Continuous()`.
- **`FrameRatePolicy.Continuous()`** — draws every vsync; use when the scene is driven by something the library cannot see and you do not want to invalidate by hand (external simulation writing into Filament each frame, custom `Renderer` hook, off-thread texture).
- **`maxFps`** — optional cap (`OnDemand(maxFps = 30)` / `Continuous(maxFps = 30)`) rounded up to whole display vsyncs (e.g., `90` on a `120` Hz panel runs at `60`). Must be `null` or positive.

**Read this before generating any code that changes a scene at runtime — it is the one way `OnDemand` goes wrong, and it fails silently.** Nothing crashes, logs or throws: the screen keeps showing the previous frame, and the user reads it as a dead control.

- **Every public mutator of a SceneView type asks for its own frame.** `lightNode.intensity`, `.color`, `.lightDirection`, `.falloff`, `.isShadowCaster`, `setIntensityCandela`, `setSpotLightCone`; `cameraNode.setExposure(…)`, `setProjection`, `setLensProjection`, `focusDistance`, `lookAt`, `projectionTransform`; a node's `transform` / `position` / `quaternion` / `scale`, `isVisible`, `materialInstance`, `setMaterialInstanceAt`, `setGeometry`, `setPriority`, `setCulling`, `setLayerMask`, `setMorphWeights`, `setBonesAsMatrices`, `axisAlignedBoundingBox`, shadow and blend-order flags; `playAnimation` and a write to `playingAnimations`; a node's `onFrame`; the material setters of `io.github.sceneview.material` (`setColor`, `setBaseColorFactor`, `setRoughnessFactor`…). Do **not** generate a `requestRender()` after these, and do not reach for `Continuous()` to make them show — they invalidate on their own (`Component.onComponentChanged()`). Since 4.83.1 the built-in camera manipulators also request a frame for programmatic moves (`scrollUpdate`, `grabUpdate`, `doubleTapZoom` and, from 4.86, `recenter`). When you call your own manipulator directly, request a frame yourself. `SceneCameraState.recenter()` requests one for you when the camera handles the call. A material value that is already on screen draws nothing, so a `SideEffect` may repeat it. Write only the final value: a default color then the real one on every recomposition are two changes, and keep the scene awake. A texture (`setBaseColorMap`, `setTexture`) always draws, so set it from `LaunchedEffect(texture)`, not on every recomposition.
- **Nothing written on a raw Filament object does.** The library hands the object out and never sees it again, so no bookkeeping is left to observe the write. Exhaustively: a `MaterialInstance` parameter written with Filament's own `setParameter`; a pose written through `node.animator`; a light property written through `LightManager`; a `Skybox` or `IndirectLight` assigned or mutated (`intensity`, `setRotation`) straight on the Filament `Scene`; morph-target weights and bone transforms written through `RenderableManager`; an external `Stream` (camera, video) pushing content; runtime `View` options (bloom, AO, dynamic resolution, blend mode) on a `View` you own. **If the type you are writing to is in `com.google.android.filament`, emit a `requestRender()`.**

Both requests return immediately on the main thread. The next `onFrame` reports a submission. A `PixelCopy` or screenshot taken then can still show the previous image.

```kotlin
// A node you hold asks for its own frame:
node.requestRender()

// Anything else (a raw material parameter, the image-based light, a PixelCopy to come) goes through an invalidator:
val scene = rememberScene(engine)
val invalidator = rememberRenderInvalidator()
SceneView(engine = engine, scene = scene, renderInvalidator = invalidator) { /* your nodes */ }

Button(onClick = {
    scene.indirectLight?.intensity = 10_000f   // a raw Filament write: nothing redraws by itself
    invalidator.requestRender()
}) { Text("Dim the reflections") }
```

Measured on a parked demo screen (#3718): dragging an *Environment rotation* slider 302° → 100° and an *Exposure* slider 1.00 → 2.72 produced **0** frames and left the viewport lit the old way. Both writes went into an `IndirectLight`. This is the single most likely defect in generated `OnDemand` code.

**`ARSceneView` has no `frameRatePolicy` parameter.** With a live camera and a surface, `session.update()` runs every vsync. Only the GPU submit can be skipped, when ARCore returns a duplicate `Frame.timestamp` and nothing in the virtual scene changed. Without a surface, both `SceneView` and `ARSceneView` finish pending resource destruction and wait for the next surface.

**A `ViewNode` and a `VideoNode` are driven from outside the library** — an Android `View` hierarchy redrawing on its own schedule, a `MediaPlayer` decoding — so neither can be tracked through the scene graph. Both report themselves active from the one observable fact, every buffer their `SurfaceTexture` receives: an animating view or a playing video holds the full cadence, a finished view or a paused video parks with the rest of the scene (a paused player's **seek** or frame-step is one such buffer, and it is drawn). Neither is "permanently active" — do not generate a warning saying a `ViewNode` costs a screen its idle saving.

**Drive animations with `SceneView(onAnimationFrame = …)` and observe frame submissions with `onFrame`.**
A non-null `onAnimationFrame: ((Long) -> Unit)?` wakes a parked `OnDemand` scene and keeps it active
without `requestRender()` or a switch to `Continuous()`. Pass `null` to let the settle tail finish
and park again. Subscribing queues a frame so a short animation's final edits still reach the
surface if the callback is cleared before the FPS cap permits presentation.
The callback runs before scene updates on every render-loop tick with a ready
surface, including ticks the GPU declines to present; `maxFps` still caps presentation. Mutating
Compose state here is supported; direct node writes can affect the same frame, while Compose
changes reach nodes after recomposition. `onFrame` runs after `Renderer.endFrame` and never
keeps the scene awake by itself. The GPU can still be drawing the first image when the callback
runs. Use a display capture to check visibility. The existing overload is retained for binary
compatibility and hidden from source calls. This callback is Android `SceneView`-specific: `ARSceneView` uses
its ARCore session loop, and other platforms have separate render loops and callback APIs.

**Play a camera path** with `val player = rememberCameraPathPlayer(path)` and `SceneView(cameraPath = player)`. The player advances before `onAnimationFrame`, so read `player.seconds` there to animate other objects in sync. For manual camera control such as `applyCinematicOrbit`, pass `cameraManipulator = null` or the manipulator overwrites the pose on the next frame.

**`SceneView(onFrame = …)` and `node.onFrame = { … }` are opposites, despite the name.** `SceneView`'s callback observes frame submissions and lets the loop park. Only a change it writes asks for another frame: a node, a light, or a new material value (materials from 4.83.1). So a motion written there plays until its first half second without a change (a blink that stays on, a fade that starts later), then the scene parks, `onFrame` stops with it, and nothing resumes: drive motion from `onAnimationFrame`. `Node.onFrame` runs *before* the frame is drawn and **pins the loop**: `Node.isFrameActive` reads a non-null slot as a standing request for a frame every tick, because a driver that only runs when a frame happens could never produce the first one. So `node.onFrame = null` is how a node stops asking, and a transform written in it is on screen in the same frame, not one late. Do not generate a `node.onFrame` that merely observes — hold the value in Compose state instead, or the scene never parks. The library's own per-frame work does not use that slot and pins nothing: `BillboardNode` and `TextNode` re-orient only when the camera actually moved, `PhysicsNode` steps internally and reports itself idle once the body sleeps, `rememberModelAnimationState` observes for free.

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

    // Orbit camera, key light and environment are built in
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader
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
import com.google.ar.core.HitResult as ARHitResult
import io.github.sceneview.collision.HitResult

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
    // Typed Config.*Mode DSL params (#1766) — applied BEFORE sessionConfiguration so the callback still wins. All reactive, except a depth mode that already runs.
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
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,  // Escape hatch — runs AFTER all typed params above, when the session is created. Does not follow state.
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
    fillLightNode: LightNode? = rememberFillLightNode(engine),  // directional: no effect beside mainLightNode, see LightNode
    cameraNode: ARCameraNode = rememberARCameraNode(engine),
    emissiveFollowsLightEstimate: Boolean = true,  // ENVIRONMENTAL_HDR: glTF emissive glow follows the room (x0.2..1 of the authored KHR_materials_emissive_strength, #4950). false if you set emissiveStrength yourself.
    collisionSystem: CollisionSystem = rememberCollisionSystem(view),
    viewNodeWindowManager: ViewNode.WindowManager? = null,  // optional shared window override from 4.87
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
    permissionHandler: ARPermissionHandler? = null,   // omit it: the real default asks for the camera from the ComponentActivity. Passing null SKIPS permission checks
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,   // inside a NavHost with transitions pass rememberHostLifecycle() — see the note below
    cameraPermissionOverlay: (@Composable BoxScope.(ARCameraPermissionState) -> Unit)? = { ARCameraPermissionOverlay(it) },   // Built-in "Camera access needed" card; null draws nothing.
    arCoreAvailabilityOverlay: (@Composable BoxScope.(ARCoreAvailabilityState) -> Unit)? = { ARCoreAvailabilityOverlay(it) },  // Built-in "ARCore missing / couldn't start AR" card; null draws nothing.
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,   // Non-null = ARCore cannot serve the session; null = it can again.
    onCameraPermissionStateChanged: ((state: ARCameraPermissionState?) -> Unit)? = null,  // Non-null = session held back until the camera is granted (same instance the overlay gets: recovery, permanentlyDenied, request(), openSettings()); null = granted, AR starting. Hide your own loading chrome while non-null, or it covers the card (#4452). Not called once the scene leaves composition.
    planeDepthOcclusion: Boolean = true,  // Hide marks behind real objects. false from the start also keeps implicit depth off.
    objectExposure: Float = 0f,  // 4.86+ · stops for lit objects only. 1f doubles exposure, -1f halves it.
    onTap: ((hit: ARTap) -> Unit)? = null, // Android 4.88
    onPlaneTap: ((hit: ARHitResult, plane: Plane) -> Unit)? = null, // Android 4.88
    content: (@Composable ARSceneScope.() -> Unit)? = null
)
```
Read once by `ARSceneView`: `sessionFeatures`, `playbackDataset`, `playbackDatasetUri`, `sessionCameraConfig`, `sessionConfiguration`.
They set up the ARCore session: to change one, rebuild the session with
`key(value) { ARSceneView(…) }`. A toggle read inside `sessionConfiguration` does nothing once the
session runs: use the typed `Config.*Mode` parameter, which follows state.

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
        // for the common cases. Each is reactive, except a depth mode that already runs: ARCore
        // keeps that one until the session resumes from a real pause.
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

### ARFallbackSceneView — view in your room on a phone without ARCore (experimental)

Where `ARSceneView` reports `ARCoreAvailability.Unsupported`, show `ARFallbackSceneView`
(`io.github.sceneview.ar.fallback`, in `arsceneview`) instead of "AR isn't available": the back
camera behind the model, the model on an **assumed** floor, turned with the phone's orientation
sensors. Camera2 only, no extra dependency. Full page:
https://sceneview.dev/docs/ar-fallback/

What breaks if forgotten:

- **It is not AR.** The phone's position is not measured (the model follows the person's steps)
  and the size depends on a guessed `phoneHeight` (1.4 m). Never call it AR and never use it to
  check that furniture fits. Keep the default `overlay`, which says so, unless your screen does.
- No planes, anchors, hit tests or light estimation: the content is `NodeScope` content, the
  same you give an `AnchorNode`.
- `Unsupported` only. With `NotInstalled`, `NeedsUpdate`, `CheckFailed` or `SessionFailed` AR
  can still start: keep `ARSceneView` and its overlays (do not pass
  `arCoreAvailabilityOverlay = null`).
- The app must be "AR Optional" in its manifest (above), or these phones cannot install it.
- The view takes the touches of its whole surface: `gestures = ARFallbackGestures(scale = false)`
  keeps the real size. For touches of your own pass `ARFallbackGestures.None` and put the
  handler **in `overlay`**, before the default one; a `pointerInput` on `modifier` gets nothing:

  ```kotlin notest fragment of the call above
  overlay = {
      Box(Modifier.matchParentSize().pointerInput(Unit) {
          detectTapGestures { tap -> fallback.floorPointAt(tap.x, tap.y)?.let { fallback.position = it } }
      })
      ARFallbackOverlay(it)
  },
  ```
- `state.camera == ARFallbackCameraState.NoCamera` (no back camera, or turned off by a device
  policy) never recovers: show a plain `SceneView` instead.

```kotlin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.NodeScope
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.getUpdatedPlanes
import io.github.sceneview.ar.fallback.ARFallbackSceneView
import io.github.sceneview.ar.fallback.rememberARFallbackState
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberModelInstance

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ViewInMyRoom() {
    // `null` while ARCore can serve the session; `Unsupported` is final for this phone.
    var arCore by remember { mutableStateOf<ARCoreAvailability?>(null) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }

    if (arCore == ARCoreAvailability.Unsupported) {
        val fallback = rememberARFallbackState()
        Box(Modifier.fillMaxSize()) {
            ARFallbackSceneView(modifier = Modifier.fillMaxSize(), state = fallback) { Chair() }
            BasicText(
                text = "Recenter",
                modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).clickable { fallback.recenter() },
            )
        }
    } else {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            onARCoreAvailability = { arCore = it },
            onSessionUpdated = { _, frame ->
                if (anchor == null) {
                    anchor = frame.getUpdatedPlanes()
                        .firstOrNull { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                        ?.let { it.createAnchorOrNull(it.centerPose) }
                }
            },
        ) {
            anchor?.let { AnchorNode(anchor = it) { Chair() } }
        }
    }
}

// The same content in both: its origin is the point on the floor.
@Composable
fun NodeScope.Chair() {
    rememberModelInstance(modelLoader, "models/chair.glb")?.let { instance ->
        // Bottom-aligned: the model's feet are on the origin, whatever its authored pivot.
        ModelNode(modelInstance = instance, centerOrigin = Position(0f, -1f, 0f))
        // No real surface is known under the model: the shadow is what makes it stand. Over a
        // camera picture one wide, soft shadow leaves the model floating: keep it as the penumbra
        // and add a dark, tight one under the feet, both sized from the model's footprint.
        ContactShadow(size = Size(x = 1.2f, y = 0f, z = 1.2f))
        ContactShadow(size = Size(x = 0.5f, y = 0f, z = 0.5f), intensity = 0.64f)
    }
}
```

`ARFallbackSceneView(modifier, state, engine, modelLoader, materialLoader, environment,
mainLightNode, gestures, lifecycle, overlay, content)`; `rememberARFallbackState(phoneHeight)`.
`ARFallbackState`: `tracking` (`Rotation` with a gyroscope, `Tilt` without: the model stays in
front of the camera, `None`), `camera` (`Starting`, `Running`, `PermissionDenied`,
`Unavailable`, `NoCamera`), `phoneHeight`, `position`, `rotationDegrees`, `scale`, `floorPointAt(x, y)`,
`recenter()` (offer it as a button), `requestCameraPermission()`, `openAppSettings()`,
`retryCamera()`.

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

### Object exposure in AR — brighter or darker objects

From 4.86, use `objectExposure` on `ARSceneView` or `AutoPlacementScene`. It follows Compose state.
One stop (`1f`) doubles exposure before tone mapping, `-1f` halves it and `0f` restores the camera node's original ISO.
The camera image, unlit materials, the glow of emissive ones and contact shadows stay the same.

```kotlin
ARSceneView(objectExposure = 1f) { /* nodes */ }
```

- **All white:** remove `cameraExposure`. The deprecated overload still uses Filament's absolute scale. Start at zero stops. If you used the 4.85 slider recipe, replace its camera node and effect with `objectExposure = stops`.
- **The object is dark because the room is dark:** the light follows ARCore's estimate. Keep it constant with `sessionConfiguration = { _, config -> config.lightEstimationMode = Config.LightEstimationMode.DISABLED }`, also on `AutoPlacementScene`.
- **The camera image itself is too dark:** ARCore sets the phone's camera by itself and has no exposure setting. Turn on the torch with `flashMode = Config.FlashMode.TORCH`, or give the view a `ColorGrading` with `.toneMapper(ToneMapper.Filmic()).luminanceScaling(true).exposure(1f)`, which brightens the camera image and the objects together. Complete code: https://sceneview.dev/docs/recipes/camera-exposure/#brighten-the-camera-image

### PlaneDiscoveryGuide — plane-discovery onboarding overlay (#2241, v4.19+)

The built-in, user-tested onboarding for the "move your phone until a plane is found" phase —
a port of ARCore Elements' `PlaneDiscoveryGuide` state machine. Prefer it over hand-rolling
banners from `onTrackingFailureChanged`: it layers the timed hand-hint, help affordance and
contextual failure copy for you, and auto-dismisses on the first tracked plane.

Timeline (defaults, all tunable via `PlaneDiscoveryGuideDurations`): 0–3 s silent → animated
hand hint + "Move your phone to find a surface" pill → "Need help?" button at 8 s (built-in tip
card, or your `onHelp`) → 750 ms fade-out latched on the first tracked plane (never re-onboards
within the session). While tracking is lost with an actionable reason it shows the hint of
"Tracking-failure messages" instead.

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

```kotlin
@Composable fun GroundContact(center: () -> Position?, radius: Float, normal: Direction = Direction(y = 1f))
```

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
`frame.hitTest(x, y)`. For a plane tap use `onPlaneTap`. From 4.88 it checks tracking and
polygon bounds and skips depth points. The default drag handler skips implicit depth hits.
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
`DepthPoint` hits. To skip this request, set `planeRenderer = false` from the start, or keep the
marks and leave `config.depthMode` disabled in `sessionConfiguration`. Wall placement explicitly requests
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

Showcase demo: `sceneview://demo/ar-plane-node` (the retired `ar-surfaces` and `ar-plane-renderer-v2` ids still resolve to it).

### ARFogNode — environment-aware AR fog (v4.10.0+, #1717)

`ARFogNode` (`io.github.sceneview.ar.node.ARFogNode`) blends the live camera passthrough toward a fog color using the ARCore depth image, so distant real-world geometry fades into a colored haze while near surfaces stay crisp. It applies to the **real world** — pair it with a `FogNode` to fog **virtual** geometry consistently.

Inspired by ARCore Depth Lab's *AR Fog* sample. Opt-in, off by default; collapses to a no-op when `enabled = false` (no shader cost).

```kotlin
@Composable fun ARSceneScope.ARFogNode(
    cameraStream: ARCameraStream,
    density: Float = 0.05f,
    start: Float = 0f,
    end: Float = 30f,
    color: Color = Color(0xFFCCDDFF),
    enabled: Boolean = true,
)
```

```kotlin
val engine = rememberEngine()
val materialLoader = rememberMaterialLoader(engine)
val view = rememberARView(engine)
val cameraStream = rememberARCameraStream(materialLoader, creator = {
    createARCameraStream(materialLoader).apply { isDepthOcclusionEnabled = true }
})
ARSceneView(
    engine = engine,
    materialLoader = materialLoader,
    view = view,
    cameraStream = cameraStream,
    depthMode = Config.DepthMode.AUTOMATIC,
) {
    ARFogNode(
        cameraStream = cameraStream,
        density = 0.08f,          // 1/m, range [0, 1]
        start = 0.5f,             // metres — closer than this stays crisp
        end = 6.0f,               // metres — fully fogged past this distance
        color = Color(0xFFCCDDFF),
        enabled = true,
    )
    // Match the same haze on virtual geometry, in the view of this scene:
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

**Parameters follow recomposition, except the ones a "Read once by" line names.** Those are used
when the node is created. A later value is ignored without an error or a log: a slider or a toggle
wired to one compiles and does nothing. `apply` runs once too (`SpatialAudioNode` alone runs it at
every recomposition). To change such a value later:
- rebuild the node: `key(value) { ModelNode(…) }`;
- or keep the node in a plain remembered holder (`apply = { nodeRef[0] = this }`) and change it from a click or effect;
- to resize a model, scale a parent: `Node(scale = Scale(factor)) { ModelNode(modelInstance = it, scaleToUnits = 1f) }`.

### DebugOverlay — frame rate and node count (Android 4.88, experimental)

```kotlin
@Composable fun DebugOverlay(
    modifier: Modifier = Modifier,
    content: (@Composable (DebugStats) -> Unit)? = null,
)
```

Write `SceneView { DebugOverlay() }` or `ARSceneView { DebugOverlay() }` with
`@OptIn(ExperimentalSceneViewApi::class)`. This is a scope member, with no import.
It counts content nodes and descendants, including nodes inside models. The view's own lights,
camera, centering pivot and stage are excluded. It samples presented frames four times per second
and sleeps after showing `idle` (over 1.2 seconds without a frame). A live AR camera normally
keeps drawing. For a translucent surface use `SurfaceType.TextureSurface` so Compose stays on top.

Use `DebugOverlay { stats -> Text("${stats.nodeCount} nodes") }` for custom UI. Each reading
(`io.github.sceneview.utils.DebugStats`) has `fps: Float`, `frameTimeMs: Float` (interval between
presentations), `nodeCount: Int` and `isIdle: Boolean`. Ignore the timing values when idle.
This replaces the 4.87 sibling overlay, `rememberDebugStats()` and its manual `onFrame` call.

```kotlin
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProfiledARScene() {
    ARSceneView {
        DebugOverlay { stats -> Text(if (stats.isIdle) "idle" else "${stats.nodeCount} nodes") }
    }
}
```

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
SceneView {
    Node(position = Position(y = 1f)) {
        ModelNode("models/chair.glb", position = Position(x = -1f)) // from 4.88
        CubeNode(size = Size(0.1f), position = Position(x = 1f))
    }
}
```

### ModelNode — 3D model

From 4.88, `ModelNode("robot.glb", animationName = "Walk", onPartTap = { it.part.setColor(Color.Red) })`
takes the same options as the instance form, plus `onState`. Use `apply` to configure each new
node once. Use `rememberModelInstance` to share the instance with the screen, override file units
or resolve external resources yourself.
Both forms give the trailing block a `ModelScope`, a subtype of `NodeScope`. Existing
`NodeScope` extensions and `@Composable NodeScope.() -> Unit` values still work.
Both first parameters are non-null.

```kotlin
// From 4.88
@Composable fun ModelNode(
    fileLocation: String,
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
    onPartTap: ((hit: ModelPartHit) -> Unit)? = null,
    apply: ModelNode.() -> Unit = {},
    onState: ((AssetLoadState) -> Unit)? = null,
    content: (@Composable ModelScope.() -> Unit)? = null
)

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
    onPartTap: ((hit: ModelPartHit) -> Unit)? = null,
    apply: ModelNode.() -> Unit = {},
    content: (@Composable ModelScope.() -> Unit)? = null
)
```
Read once by `ModelNode`: `autoAnimate`, `animationLoop`, `scaleToUnits`, `centerOrigin`.

Key behaviors:
- `scaleToUnits`: uniformly scales to fit within a cube of this size (meters). `null` = original size. **`scale` is ignored while `scaleToUnits` is set.**
- `centerOrigin`: aligns the model's bounding box with the node origin — the AABB point selected by the normalized origin (`-1..1` per axis, `0` = AABB center) lands on the node origin, whatever the asset's authored pivot. `Position(0,0,0)` = center model. `Position(0,-1,0)` = center horizontal, bottom-aligned (model sits on the origin). `null` = keep the authored pivot. That point becomes the origin of the node (v4.85+): `rotation`, `scale` and the editing gestures turn and scale the model about it, and `position` says where it goes. A turntable is `ModelNode(modelInstance = it, scaleToUnits = 1f, centerOrigin = Position(0f, 0f, 0f), rotation = Rotation(y = angle))`. `worldTransform` still takes the file's coordinates to the world, so `boundingBox`, `worldBoundingBox` and child nodes keep their place on the model, while `transform` is the node's own `Transform(position, quaternion, scale)`. Until 4.84 the node was moved once instead, and a model whose pivot was elsewhere wandered when turned.
- Creating a node with `autoAnimate = true` and `animationName = null` loops all clips at normal speed. From 4.88, changing to `animationName = "Walk"` stops the automatic clips and plays only Walk. Other clips started explicitly with `playAnimation` keep playing.
- A new name replaces the previous named clip and reads `animationLoop` once. Returning to `null` stops it without restarting the others. From 4.88, change `animationSpeed` to pause (`0f`), resume (`1f`), or reverse (`-1f`) from the current pose.
- A hidden model catches up on the first visible frame. It lets `OnDemand` sleep unless it has embedded lights or an active file camera. Both `node.setAnimationSpeed(clip, 1f)` and `node.playingAnimations[clip]?.speed = 1f` wake the scene.
- **One `ModelInstance` per `ModelNode`.** Two nodes on one instance move the same entities and draw a ghost; SceneView logs a warning when it sees it. For several copies, call `rememberModelInstance` once per node, or `modelLoader.createInstancedModel(assetFileLocation, count)` and give each node its own element of the list.

**Tap a part, change it, undo.** `onPartTap` and `ModelPart` are available from 4.84. This example uses a path from 4.88.
```kotlin
import io.github.sceneview.node.ModelPart

var selected by remember { mutableStateOf<ModelPart?>(null) }

Column {
    SceneView(modifier = Modifier.weight(1f)) {
        ModelNode(
            "https://sceneview.dev/models/platforms/SheenChair.glb",
            scaleToUnits = 1f,
            onPartTap = { selected = it.part },
        )
    }
    Text(selected?.name ?: "Tap a part")
    Button(onClick = { selected?.setColor(Color.Red) }) { Text("Red") }
    Button(onClick = { selected?.reset() }) { Text("Undo") }
}
```
- A `ModelPart` is one glTF mesh primitive, a piece of mesh with one material: `name` (its glTF node),
  `materialName`, `node: ModelNode`, `renderableNode`, `primitiveIndex`.
- `onPartTap = { hit -> }` gets a `ModelPartHit`: `hit.part`, `hit.worldPosition`, the point touched on the
  part, in world space, to pin a label there, and `hit.isExact`, `false` when the part was told by its box.
- Picked on the triangles of the model, where the node and its animation (skins included) have them as
  the finger lands. Called with `onSingleTapConfirmed`: not for a drag, a long press, a double tap, a
  tap beside the model or on a visible, touchable node in front. The `node` of `onSingleTapConfirmed` is the one
  whose box is the nearest: it can be another model.
- An app that asks for no part pays nothing. Setting `onPartTap` has the file of the model read again in
  the background, for its triangles: about 1.3 MB of Java heap for 100,000, until the model is destroyed.
  A tap, or a `nearestPart`, does the same for the other touchable models it may be on: one can hide
  another. A tap that comes first is answered once those under the finger are read, or 2 seconds later
  by their boxes. If a new tap comes meanwhile, only that one is answered. From 4.88, pausing
  the scene or the AR session cancels pending part taps, even during the read. The visible
  meshes and listeners at finger down determine the pick. Hiding or destroying the target
  cancels the tap without passing it to a model behind it.
- Picked by the box of each part instead: a Draco or meshopt model, one of more than a million
  triangles, one asked about once the others keep 24 MB of triangles, and one that cannot be read
  again: created from a `Buffer`, with buffers a `resourceResolver` of yours reads, or from a URL no
  longer in `FileCache`. For these last three, set `modelLoader.keepPartTriangles = true` before loading
  the model; the log asks for it when it is needed. Morph targets and `EXT_mesh_gpu_instancing` are not
  followed.
- `setColor(color: Color, keepTexture: Boolean = false)`: exactly this color, in place of the base color
  texture; `keepTexture = true` multiplies the texture.
- `copyMaterialInstance()`: draws the part with a copy of its material and returns the copy, for any
  other parameter: `part.copyMaterialInstance().setRoughnessFactor(0.1f)`. Do not keep it: `reset()`
  destroys it. `setMaterialInstance(materialLoader.createColorInstance(Color.Gray, metallic = 1f))`:
  another material, which stays yours to destroy. `reset()`: the model's material back.
- A change stays on this part of this instance: not on the parts that share its glTF material. For all
  of them: `node.parts.filter { it.materialName == part.materialName }.forEach { it.setColor(color) }`.
- Without a tap: `node.parts: List<ModelPart>`, e.g. `node.parts.first { it.name == "Seat" }`. From a
  gesture or a ray of your own: `collisionSystem.nearestPart(motionEvent)`, `nearestPart(ray)`. Both
  return a `ModelPartHit?`, and at once: `hit.isExact` is `false` from the first ray that meets the model
  until its triangles are read, and for good where they cannot be.

Reactive animation by path from 4.88 (Fox, CC BY 4.0, by PixelMannen, tomkranis, AsoboStudio and scurest).
```kotlin
var isWalking by remember { mutableStateOf(false) }

SceneView {
    ModelNode(
        "https://sceneview.dev/models/platforms/Fox.glb",
        animationName = if (isWalking) "Walk" else "Survey",
        animationLoop = true,
        animationSpeed = 1f,
        scaleToUnits = 1f,
    )
}
// When animationName changes, the previous animation stops and the new one starts.
```

ModelNode class properties (available via `apply` block):
- `parts: List<ModelPart>` — one per glTF mesh primitive, to recolor one or undo it (see above)
- `renderableNodes: List<RenderableNode>` — submesh nodes
- `lightNodes: List<LightNode>` — embedded lights, each under its node of the file
- `cameraNodes: List<CameraNode>` — pass an embedded camera as `cameraNode` with `cameraManipulator = null` to follow its pose. From 4.88 it keeps the file's perspective or orthographic lens and clipping planes. A narrower view shows more above and below to fit the full shot. The reference frame is square when the file omits its aspect ratio.
- `boundingBox: Box` — model AABB in its rest pose, skinning included (= `model.restPoseBoundingBox`, #4949)
- A model whose animation moves its parts into place on the first frame (Android, from 4.86):
  `scaleToUnits`, `centerOrigin` and collision read the rest pose. Use the box of the first frame. It is
  `null` while the file is read, and stays so without animation or with Draco or meshopt compression:
  ```kotlin
  import dev.romainguy.kotlin.math.max

  val train = rememberModelInstance(modelLoader, "models/train.glb")
  val firstFrame by produceState<Aabb?>(null) {
      value = modelLoader.firstFrameBounds("models/train.glb")
  }
  val box = firstFrame
  if (train != null && box != null) {
      Node(scale = Scale(1f / max(box.extents))) { // one meter long
          ModelNode(modelInstance = train, position = -box.center)
      }
  }
  ```
- `worldSize: Size` — width, height, depth in world meters: authored bounds × `worldScale`
  (parents included, rotation ignored); a 1 m glTF loaded without `scaleToUnits` reports 1 m
- `worldBoundingBox: Box` — world-space AABB of the authored bounds after `worldTransform`;
  its lowest Y is the floor contact, its X/Z extent the footprint
- `animationCount: Int`; `animator.getAnimationName(index)` and `animator.getAnimationDuration(index)` (seconds)
  describe each clip
- `materialInstances: List<List<MaterialInstance>>` — one list per submesh; `name` is the material's name in the file.
  Parts with the same glTF material share the instance: to change one part, use `parts`
- `isShadowCaster: Boolean`
- `isShadowReceiver: Boolean`
- `materialVariantNames: List<String>`. On the loaded instance use `instance.materialVariantNames` and `instance.applyMaterialVariant(index)` for a glTF material variant.
- `skinCount: Int`, `skinNames: List<String>`
- `playAnimation(animationIndex: Int, speed: Float = 1f, loop: Boolean = true)`
- `playAnimation(animationName: String, speed: Float = 1f, loop: Boolean = true)`
- `stopAnimation(animationIndex: Int)`, `stopAnimation(animationName: String)`; `playingAnimations.clear()` stops every animation
- `setAnimationSpeed(animationIndex: Int, speed: Float)`, `setAnimationSpeed(animationName: String, speed: Float)`
- `scaleToUnitCube(units: Float = 1.0f)`
- `centerOrigin(origin: Position = Position(0f, 0f, 0f))` — makes that point of the bounding
  box the origin of the node (v4.85+: the model is moved inside the node by
  `-(center + origin * halfExtent)`, `node.position` is not changed, a second call replaces the
  first). Web `NodeHandle.centerOrigin(x, y, z)` works the same way from 4.85. On iOS,
  `ModelNode.centerOrigin(normalized:)` selects the same point but moves the entity.
- `onFrameError: ((Exception) -> Unit)?` — callback for frame errors (default: logs via Log.e)
- `isModelDestroyed: Boolean` — `true` once the model was destroyed (`ModelLoader.destroyModel`,
  `clear`, or a `rememberModelInstance` that left the composition first). Also on the model and the
  instance: `Model.isDestroyed`, `ModelInstance.isDestroyed`.

Recolor everything drawn with a material, pause or scrub a clip from the class instance. Keep the node in a plain remembered holder, e.g. `apply = { nodeRef[0] = this }`. Call these functions from a click or effect on the main thread.

```kotlin
import io.github.sceneview.material.setBaseColorFactor
import io.github.sceneview.math.colorOf
import io.github.sceneview.node.ModelNode

fun paint(node: ModelNode, materialName: String) {
    node.materialInstances.flatten().filter { it.name == materialName }
        .forEach { it.setBaseColorFactor(colorOf(0.8f, 0.1f, 0.1f)) } // linear RGB
}

// Seek to a specific pose. To pause where you are, use node.setAnimationSpeed(clip, 0f).
fun pauseAt(node: ModelNode, clip: Int, seconds: Float) {
    node.playingAnimations.clear()
    node.animator.applyAnimation(clip, seconds)
    node.animator.updateBoneMatrices()
    node.requestRender()
}

fun resumeFrom(node: ModelNode, clip: Int, seconds: Float) {
    val start = System.nanoTime() - (seconds * 1_000_000_000L).toLong()
    node.playingAnimations[clip] = ModelNode.PlayingAnimation(startTime = start)
    node.requestRender() // only needed before 4.83.1
}
```

For a pause button, use `setAnimationSpeed(clip, 0f)` and `setAnimationSpeed(clip, 1f)` from 4.88.
`startTime` sets the initial offset. It cannot tell you the position after a speed change.
Clearing the map stops playback. Calling `playAnimation` again restarts the clip. See `get_sample("animated-model")`.

To show the clip's name and progress: `val animation = rememberModelAnimationState(modelNode)`
(`@ExperimentalSceneViewApi`), then `animation.currentAnimationName`, `animation.progress` (0..1) and `animation.isPlaying`.

**After the model is destroyed:** gltfio frees the asset, its instance and its animator without
clearing their handles, so the node guards each of its members that reaches them.
- Do nothing: the node's frame, `stopAnimation`, `ModelPart.setColor`, `ModelPart.reset`, the `ModelNode` composable (the node leaves the
  scene), `rememberModelAnimationState` (reads idle), the scene inspector and the editing overlay.
- Throw `IllegalStateException` instead of a native crash: `boundingBox`, `halfExtent`, `extents`,
  `center`, `size`, `worldSize`, `worldBoundingBox`, `scaleToUnitCube`, `centerOrigin`, `parts`, `ModelPart.copyMaterialInstance`, `ModelPart.setMaterialInstance`,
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

### Hotspot — annotations on a 3D model

Android from 4.88. `Hotspot` is a member of `ModelScope`. Call it directly inside
`ModelNode(…) { }` in `SceneView` or `ARSceneView`, or inside `AutoPlacementScene(path) { }`.
A nested `Node { }` has its own `NodeScope`.
Keep the hotspot on the model, with coordinates in the model file.
No import for `Hotspot`. Import `io.github.sceneview.math.Position`.

```kotlin
@Composable fun Hotspot(
    position: Position,
    text: String,
    number: Int? = null,                    // a plain dot without it
    part: String? = null,
    onOpenChange: (open: Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,          // runs on a tap, instead of opening the note
)
```

```kotlin
SceneView(stage = SceneStage.Studio) {
    val url = "https://sceneview.dev/models/platforms/ChronographWatch.glb"
    rememberModelInstance(modelLoader, url)?.let { watch ->
        ModelNode(watch, scaleToUnits = 1f) {
            Hotspot(Position(2.13f, 0f, 0.99221f), "Crown", part = "Button Metal")
            Hotspot(Position(-0.72f, 1.65f, 1.13335f), "Bezel")
        }
    }
}
```

- Find the point with `onPartTap` on a stationary model. When `hit.isExact`, copy
  `hit.part.node.getLocalPosition(hit.worldPosition)` for a model-local position. Scaling,
  centering, rotating and moving the model preserve it.
- To follow a moving piece, use `hit.part.renderableNode.getLocalPosition(hit.worldPosition)`
  and pass `part = hit.part.name`. The unique glTF node name can also identify a joint. The button
  follows that node's transform. It does not follow individual vertices during skinning or morphs.
- TalkBack reads the text, after the number if there is one. Tap the 48 dp target to open or close
  a note inside `contentPadding`. `onOpenChange(open)` fires both ways. Replacing a model
  with an open note calls the old model's `onOpenChange(false)`. With `onClick`, a tap, a
  key or TalkBack runs your code, no note opens and `text` is only what TalkBack reads: to open a
  sheet, write `Hotspot(position, "Crown", onClick = { showSheet = true })`. A note can also select
  its part: `onOpenChange = { open -> if (open) select("Crown") }`. For a price or a name in plain
  sight, declare a `TextNode` away from the point, which the dot covers:
  `TextNode("$129", position = position + Position(y = 0.3f))`. The button observes
  presented frames, so the scene can sleep. For a translucent view use `SurfaceType.TextureSurface`.
- Only this model's triangles hide the point, including glass. A model without readable triangles
  (Draco, meshopt, a `Buffer` without `keepPartTriangles`) keeps the button in front, with a warning
  in Logcat. [Copy the complete recipe](https://sceneview.dev/docs/recipes/hotspots/) or ask the MCP
  server for `get_sample("hotspots")`.

### LightNode — light source
**CRITICAL: `apply` is a named parameter (`apply = { ... }`), NOT a trailing lambda.**

```kotlin
@Composable fun LightNode(
    type: LightManager.Type = LightManager.Type.DIRECTIONAL,
    intensity: Float? = null,              // lux (directional/sun) or lumens (point/spot)
    direction: Direction? = null,          // for directional/spot/sun
    position: Position = Position(x = 0f),
    color: androidx.compose.ui.graphics.Color,
    apply: LightManager.Builder.() -> Unit = {},   // falloff (POINT and SPOT reach 1 m without it), castShadows, spotLightCone, …
    nodeApply: LightNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

From 4.88, `LightNode(color = Color.Red)` adds a directional light of 50,000 lux, five times the default
`mainLightNode`, and takes its place. SceneView converts Compose
colors to linear RGB, ignores alpha and uses white for `Color.Unspecified`. The original overload
takes an explicit `type` and an optional linear `color: io.github.sceneview.math.Color? = null`.

`LightManager.Type` values: `DIRECTIONAL`, `POINT`, `SPOT`, `FOCUSED_SPOT`, `SUN`.

**One directional light at a time (Android):** Filament lights a scene with its strongest `DIRECTIONAL` or `SUN` light and ignores the others. `SceneView` already has one, `mainLightNode`, 10,000 lux: a stronger `LightNode` takes its place, and a weaker one does nothing, like the default `fillLightNode`. At 100,000 lux, the noon sun, light materials wash out with the default camera exposure. Change `mainLightNode` for the key light, and add `POINT` or `SPOT` lights for the rest.

```kotlin
SceneView {
    LightNode(
        type = LightManager.Type.SUN,
        color = Color(0xFFFFF3E7),
        intensity = 30_000f,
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

**Shadow softness (Android):** a `DIRECTIONAL` `LightNode` casts a slightly soft shadow, `shadowBulbRadius` 0.05: its edge blurs over about 5 cm for each meter between the object and the ground. For a larger source, pass `nodeApply = { updateShadowOptions { shadowBulbRadius = 0.15f } }`. 0.15 to 0.2 looks natural under furniture and small objects; under a tall one the far end of the shadow fades out from 0.1, and at 1 only a trace is left near the ground.

**Other shadow options on Filament 1.77.x (Android):** set them on the node, `nodeApply = { updateShadowOptions { mapSize = 2048 } }`: every field you leave alone keeps its value. `apply = { shadowOptions(…) }` is safe on a SceneView `LightNode` too. Do not call Filament's own `lightManager.setShadowOptions(…)` or give `shadowOptions(…)` to a `LightManager.Builder` you create: in the Java bindings of 1.77, `ShadowOptions()` starts with every field at 0 and the setter reorders the `transform` quaternion, so the directional shadow disappears (google/filament#10565, fixed in 1.79). `Renderer.FrameRateOptions()` and `Renderer.DisplayInfo()` also start at 0 in 1.77: read the current value from the renderer before changing it. `Engine.isValid` is a SceneView extension that replaces the `Engine.isValid()` method removed in 1.77.

### Colored shapes — Android Compose, from 4.88

```kotlin
import androidx.compose.ui.graphics.Color

SceneView {
    SphereNode(color = Color.Red)
    CubeNode(size = Size(0.5f), color = Color.LightGray, metallic = 1f, roughness = 0.2f,
        position = Position(x = 1.5f))
}
```

`SphereNode()` and `SphereNode(color = Color.Unspecified)` draw the same shaded light gray sphere.
`LineNode` and `PathNode` are unlit. `GeometryNode` uses lighting whenever the mesh has normals.
Color and finish changes wake the scene and keep the mesh. SceneView releases the material.
Read `node.materialInstance` again after crossing between opaque and translucent or adding or
removing normals. The old instance has been destroyed.

For a shared or custom material, replace the color and finish with `materialInstance: MaterialInstance?`.
Explicit `materialInstance = null` keeps the old flat gray on creation. For vertex data, migrate
`ShapeNode(color = data, materialInstance = paint)` to `ShapeNode(vertexColor = data, materialInstance = paint)`.

### CubeNode — box geometry
```kotlin
@Composable fun CubeNode(
    size: Size = Cube.DEFAULT_SIZE,        // Size(1f, 1f, 1f)
    center: Position = Cube.DEFAULT_CENTER, // Position(0f, 0f, 0f)
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: CubeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### SphereNode — sphere geometry

From 4.88, Android Compose adjusts spheres, cylinders, cones and tori to their projected
radius. Leave the counts at zero for 24 to 96 sides, with half as many latitude bands
on spheres. The tube of a torus adapts separately. Mesh changes are spread across frames
and spheres and tori share a vertex budget. Supply any count to lock the mesh, for example
`stacks = 8, slices = 8` or `sideCount = 6`. A missing second count then uses the
geometry builder's default. Imperative builders keep their fixed counts.

```kotlin
@Composable fun SphereNode(
    radius: Float = Sphere.DEFAULT_RADIUS,  // 1.0f
    center: Position = Sphere.DEFAULT_CENTER,
    stacks: Int = 0, // automatic
    slices: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
    sideCount: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
    sideCount: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
    majorSegments: Int = 0, // automatic
    minorSegments: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: PlaneNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
`PlaneNode` reads `uvScale` only at creation.
**`size` orients the quad, `normal` does not.** `Size(x = 5f, z = 5f)` lies flat: a floor.
`Size(x = 5f, y = 3f)` stands upright: a wall, which also needs `normal = Direction(z = 1f)` to be
lit like one. `Size(1f)` sets the three axes and tilts the quad by 45 degrees.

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

### TextNode — 3D text label
```kotlin
@Composable fun TextNode(
    text: String,
    color: androidx.compose.ui.graphics.Color = Color.White,
    height: Float = 0.1f,
    maxWidth: Float? = null,
    backgroundColor: androidx.compose.ui.graphics.Color = Color(0xCC000000),
    typeface: android.graphics.Typeface = android.graphics.Typeface.DEFAULT_BOLD,
    position: Position = Position(x = 0f),
    rotation: Rotation? = null,
    scale: Scale = Scale(1f),
    cameraPositionProvider: (() -> Position)? = { … }, // scene camera
    apply: TextNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
From Android 4.88, `TextNode("Hello")` faces the scene camera. The label is `height` meters
tall including padding. Its width follows the measured single line, including changes to the
text or typeface. An optional `maxWidth` shrinks both dimensions to fit. Colors use
`androidx.compose.ui.graphics.Color`. Use `backgroundColor = Color.Transparent` for letters alone.
A fixed local `rotation` overrides the camera. Use `Rotation(0f)` for a wall or
`Rotation(x = -90f)` for a tabletop.
For example, `TextNode("Exit", color = Color.Red, height = 0.08f)`. Remove the old pixel
`fontSize`, use `height` and optional `maxWidth` in place of `heightMeters` and `widthMeters`,
and replace `textColor = argb` with `color = Color(argb)`. The imperative
`io.github.sceneview.node.TextNode` constructor still takes pixel and ARGB values.

### BillboardNode — image that can face the camera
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
Read once by `BillboardNode`: `widthMeters`, `heightMeters`.
A new `bitmap` rebuilds the node. Without a `cameraPositionProvider` it is a plain image quad that
keeps its parent's orientation.
Sizing preserves the bitmap aspect ratio when only one dimension is supplied: `widthMeters` alone
derives the height, and `heightMeters` alone derives the width. Supplying both uses both exact
dimensions; supplying neither keeps the `ImageNode` default (the width/height vector normalized to unit length).

#### Facing the camera — `cameraPositionProvider` on `BillboardNode`, `TextNode` and `ViewNode`
`ViewNode { … }` (from 4.87) and `TextNode("Hello")` (from 4.88) face the active scene camera. Pass `rotation = Rotation(y = 30f)`
to fix the orientation. With `rotation = null`, the panel follows the scene camera or your
custom `cameraPositionProvider: () -> Position`.
`TextNode` also accepts an explicit `null` provider to face local +Z.
`BillboardNode` and the deprecated `ViewNode(windowManager = …)` take a nullable
provider. It defaults to `null` and a non-null provider overrides their rotation.
- Set: a **full look-at**. The front of the quad points at the position you return and its top
  edge stays toward world `+Y` — yaw and pitch, never roll. Pass
  `{ cameraNode.worldPosition }` with the `cameraNode` you gave `SceneView`.
- Yaw only (an upright sign): level the reported position with the node,
  `{ cameraNode.worldPosition.copy(y = signHeight) }`.
- Parallel to the screen (a card off the view axis that must stay a rectangle, where facing the
  eye shows a parallelogram): report a point straight behind the camera, far away next to the size
  of the scene, `{ cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }`.
- It follows the camera, the node **and its parent**: a label on a turntable keeps facing you.
- Change the target on recomposition. Clearing the node's `cameraPositionProvider` property
  directly leaves it as last turned.
- While it is set the node owns its orientation: a `rotation` or `quaternion` written by hand is
  overwritten. Set the provider through the parameter, not inside `apply`.
- Free while nothing moves: it does not keep a `FrameRatePolicy.OnDemand` scene awake.

### SplatNode — 3D Gaussian Splatting (radiance-field captures) (#2646)
Renders a `SplatCloud` (the KMP data model: flat `positions`/`scales`/`rotations`/`colors`/`opacities`
arrays) as camera-facing gaussian discs — instanced quads, per-splat data in RGBA16F textures,
premultiplied-alpha blending. Clouds above 32767 splats (Filament's instance cap) are split into multiple draws internally.
```kotlin
// From 4.88
@Composable fun SplatNode(
    fileLocation: String,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = Position(0f),
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    onState: ((AssetLoadState) -> Unit)? = null,
    content: (@Composable NodeScope.() -> Unit)? = null
)

@Composable fun SplatNode(
    splatCloud: SplatCloud,          // io.github.sceneview.core.splat.SplatCloud (must be non-empty)
    cameraPositionProvider: (() -> Position)? = null,  // null = sort for the scene camera (default)
    splatCount: Int = splatCloud.count,  // cap the count. After 4.88, neighbors merge at lower counts. Zero hides the scan.
    shownSplats: BooleanArray? = null,   // false = splat hidden, without rebuilding the node; pass a new array, applied at the next sort
    scaleToUnits: Float? = null,         // from 4.85: size of the subject's longest side, in meters; scale is then ignored
    centerOrigin: Position? = null,      // from 4.85: point of the subject's box that becomes the origin of the node, -1..1 per axis; Position(0f, -1f, 0f) stands it there
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: SplatNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)

// Loads .spz (v2–v4), INRIA .ply or, from 4.84, .splat off the main thread. null while loading or if it can't be read.
// fileLocation: asset path ("splats/scan.spz"), absolute path, or file:// content:// http(s):// URI
@Composable fun rememberSplatCloud(fileLocation: String): SplatCloud?
// Android coroutine variant, from 4.84. Throws SplatParseException on invalid or over-budget data.
suspend fun loadSplatCloud(context: Context, fileLocation: String): SplatCloud
// Builds a cloud from your own arrays; creator runs again when a key changes.
@Composable fun rememberSplatCloud(vararg keys: Any?, creator: () -> SplatCloud): SplatCloud
```

Read once by `SplatNode`: `scaleToUnits`, `centerOrigin`.

The path form centers the subject so Studio can frame it. Pass `centerOrigin = null` for the
file's origin. Each call decodes its own scan. The cloud overload keeps the original pivot.
Use `SplatNode(cloud, centerOrigin = Position(0f))` when switching to it to keep the same framing.
On 4.84 to 4.87 use `rememberSplatCloud("scan.splat")?.let { SplatNode(splatCloud = it) }`.

Usage:
```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView

@Composable
fun ScanScreen() {
    SceneView(stage = SceneStage.Studio) { SplatNode("splats/scan.spz") } // from 4.88
}
```

Each splat renders as an oriented ellipse: its rotation and 3-axis scale are projected to a
screen-space 2D covariance, as in the reference 3DGS renderer. Color is SH degree 0 only, and it
displays as stored (the material cancels the View's tone mapping). The back-to-front sort follows
the scene camera by itself, in `SceneView` and `ARSceneView` alike; pass `cameraPositionProvider`
only to sort for another viewpoint.

**Size and floor, from 4.85.** A scan comes at the size and place the phone gave it. `scaleToUnits`
and `centerOrigin` work as on `ModelNode`: the chosen point becomes the origin of the node, so
`rotation`, `scale` and the editing gestures turn and scale the scan about it, and `position` says where
it goes.
```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberSplatCloud

@Composable
fun ScanOnTheFloor() {
    val cloud = rememberSplatCloud("splats/scan.spz")
    // SceneView centers what it shows by default, a scan with one of the two included
    SceneView(modifier = Modifier.fillMaxSize(), autoCenterContent = false) {
        cloud?.let {
            // 1 m for its longest side, standing on y = 0
            SplatNode(splatCloud = it, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        }
    }
}
```
The box is the subject's: the outermost 0.5 % of the splats at each end of each axis are left out,
as a scan always holds some lost far away or under its floor. They are still drawn. A scan that kept
its surroundings (a street, the sky) is measured with them: crop it first. For a Y-down file shown
with `Rotation(x = 180f)`, the bottom is `centerOrigin = Position(0f, 1f, 0f)`.
A scan given either parameter is touched, centered and fitted by that box, as a model is by its own:
`SceneView` includes it in `autoCenterContent` and `autoFitContent`, and `apply = { isEditable = true }`
lets two fingers turn and scale it. Without them it has no `collisionShape` and `SceneView` leaves it
where it is, as before 4.85. `node.boundingBox` and `node.center` tell that box in the coordinates of
the file, `node.worldBoundingBox` in the world. `worldTransform` still takes the file's coordinates to
the world, while `transform` is the node's own `Transform(position, quaternion, scale)`.
Before 4.85, set `scale` and `position` yourself.

**Parsing bytes in Kotlin Multiplatform.** Import `io.github.sceneview.core.splat.SplatParser`.
`SplatParser.parse(bytes)` recognizes binary little-endian INRIA PLY and Niantic SPZ v2–3
(gzip) and v4 (ZSTD). From 4.84, `SplatParser.parse(bytes, fileName)` also accepts headerless `.splat`.
Pass a decoded file name or an absolute URL (case insensitive, URL query and fragment ignored).
For a relative URL, pass its path. A literal `#` in a document name is preserved.
For `content://` Android also checks the provider's display name. With no name, call
`SplatParser.fromSplat(bytes)` explicitly. A length divisible by 32 alone is ambiguous.
`fromPly(bytes)` and `fromSpz(bytes)` remain available.

A `.splat` record holds six little-endian floats (xyz, linear scales), RGBA bytes and a
byte-encoded wxyz quaternion. SceneView keeps the source axes as for INRIA PLY, normalizes
the rotation to xyzw and uses RGBA directly. For a Y-down, Z-forward capture use
`SplatNode(splatCloud = it, rotation = Rotation(x = 180f))` in either format.
Invalid or partial records throw `SplatParseException`. Pass `maxDecodedBytes` as the last
argument to `parse(bytes, fileName, maxDecodedBytes)`, `fromSplat` or `fromSpz` to cap
decoding (default 1 GiB for SPLAT and SPZ). SPLAT needs 56 decoded bytes per point in
addition to the 32 input bytes. Android budgets the file, cloud, sorting and texture
uploads against the remaining app heap. A missing whole record cannot be detected.

**Adaptive detail (on by default).** A large Android scan starts at 8,192 splats. The node adds
detail while the GPU keeps up and checks again about once a second while the scene renders.
After 4.88, the renderer can merge neighboring splats to keep the subject whole or shorten their
reach to blend fewer pixels. `splatCount` caps the number of splats. Lowering it used to remove
the nearest splats. It now merges them after a background sort. Zero still hides the scan immediately.
Use `shownSplats` to hide specific points. Read `SplatNode.drawnSplatCount` inside
`SceneView(onFrame = { … })` to follow the actual count, which starts at zero until the first sort
finishes for a large scan.
```kotlin
val cloud = rememberSplatCloud("splats/scan.spz")
SceneView {
    cloud?.let {
        SplatNode(splatCloud = it, apply = {
            adaptiveDetail = false   // every splat asked for, on every device: benchmarks, screenshot tests
        })
    }
}
```

**Web (#2646 P2):** the same rendering ships in `sceneview-web`:
`viewer.addSplatNode(url)` (`.ply` / `.spz` / `.splat`) → `Promise<NodeHandle>`. Splats are oriented ellipses with the Android projection (#4046) and display the stored
color on the bundle's Filmic view. The limit is 2^24 splats. Larger raw files are rejected
before decoding. Disposing the viewer rejects pending splat loads. The painter's sort re-runs on camera
motion automatically (the web node feeds it the live camera position). Detail adapts to the
device, with nothing to set: the node starts with 8 192 splats, measures how late its frames are
(a WebGL 2 sync object per frame), and adds splats while the page stays responsive; a device that
cannot draw the whole scan settles on what it sustains. `handle.drawnSplatCount` reads how many
splats are on screen, `handle.setAdaptiveDetail(false)` draws them all on every device. If the
browser takes the WebGL context away, the viewer stops and covers its canvas with a notice and a
Reload button that follow the canvas's size. The notice stays away when the page handles the loss
itself: its own `webglcontextlost` listener calls `preventDefault()`, or the canvas carries
`data-sceneview-context-notice="off"`. From Kotlin/JS the same things are
`SplatNode.adaptiveDetail`, `SplatNode.drawnSplatCount`, `SceneView.isContextLost` and
`SceneView.onContextLost` (a callback that replaces the notice). iOS is tracked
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
Read once by `VideoNode`: `chromaKeyColor`.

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
both parse the file on the main thread, during composition. A streamed URL uses the `INTERNET`
permission `sceneview` declares.

### ViewNode — Compose UI in 3D
From **4.87**, use the same call in `SceneView` and `ARSceneView`. No node import or manager setup.
```kotlin
var golden by remember { mutableStateOf(false) }
SceneView {
    ViewNode {
        Button(onClick = { golden = !golden }) { Text(if (golden) "Use blue" else "Use gold") }
    }
}
```

```kotlin
@Composable fun ViewNode(
    position: Position? = null, // local origin except at the AR root
    rotation: Rotation? = null,
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    unlit: Boolean = true,
    invertFrontFaceWinding: Boolean = false,
    cameraPositionProvider: () -> Position = { … }, // scene camera
    apply: ViewNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
    viewContent: @Composable () -> Unit
)
```
Read once by `ViewNode`: `unlit`, `invertFrontFaceWinding`.

- The trailing lambda is **Compose UI**. Use `content = { … }` for optional 3D children.
  The UI follows changes to the surrounding Material theme, custom composition locals, density
  and layout direction.
  The unlit material keeps the scene lights from tinting it. Use `unlit = false` for a lit surface.
- At scale 1, **`SceneView` uses 250 dp per meter** and **`ARSceneView` uses 600 dp per meter**
  at the root and under anchors. In AR, a 300 dp card is 50 cm wide and 48 dp spans 8 cm.
  Each panel wraps its content independently. Give expanding layouts a width, e.g.
  `Modifier.width(160.dp)`. `fillMaxWidth()` can take the entire display width.
  Set `apply = { pxPerUnits = 500f }` to use a fixed number of pixels per meter.
- **Facing** defaults to the scene camera. Pass `rotation = Rotation(y = 30f)` to hold a fixed
  angle, even with a custom camera target. Pass `rotation = null` to resume facing the camera.
- At the **AR root**, a panel without `position` appears one meter in front of the camera on
  the panel's first tracked frame and stays at that world position. A new session places it again.
  With the **front camera**, pass a `position` such as `Position(z = -1f)`: ARCore never reports that
  camera as tracked, so the panel would stay hidden. Its image is mirrored: add
  `invertFrontFaceWinding = true` to keep text readable.
  Children start at the parent's origin. Use `AnchorNode(anchor) { ViewNode { Text("Here") } }`
  for a tracked point.
- The first panel opens a shared window. It stays attached until the scene pauses or leaves,
  even as panels come and go. To supply your own, pass `viewNodeWindowManager = manager` to the scene.
- **Before 4.87**, use `val manager = rememberViewNodeManager()` and `ViewNode(windowManager = manager)`.
  Pass the same manager to `SceneView` for its lifecycle. This overload is deprecated in 4.87.
  It keeps its isolated composition (reapply the theme), 250 **pixels** per meter, lighting
  and fixed rotation by default. Panels sharing a legacy manager take the largest panel's size.
  At the AR root it starts at the world origin. In the new form, pass `position = Position(z = 0f)`
  for that.
  A `cameraPositionProvider` that was sometimes `null` becomes a `rotation` that is sometimes `null`:
```kotlin
// Before 4.87: cameraPositionProvider = if (faceCamera) ({ cameraNode.worldPosition }) else null
var faceCamera by remember { mutableStateOf(true) }
ViewNode(
    rotation = if (faceCamera) null else Rotation(y = 30f),
    cameraPositionProvider = { cameraNode.worldPosition },
) { Text("Gold") }
```
- A `Popup` or `DropdownMenu` opens a separate Android window outside the panel.
- A `TextField` cannot open the soft keyboard.
- `LocalView` belongs to the hidden window. Capture the scene's view outside the panel if needed.
- **Touch** works through the picking ray (#2845). A tap consumed by the UI stays there.
  A drag orbits the scene unless the UI claims it, for example to scroll a list. A Material
  `Surface` or `Card` consumes taps even with no clickable children. For scene-level picking
  pass `apply = { isTouchForwardingEnabled = false }`. The node maps back-face touches too.

### LineNode — single line segment

> **Draws a 1-device-pixel hairline.** Mobile GL/Vulkan backends expose no line width, so at
> phone density this is effectively invisible. Use it for debug gizmos; for a stroke a user has
> to see, use `TubeNode` below.

```kotlin
@Composable fun LineNode(
    start: Position = Line.DEFAULT_START,
    end: Position = Line.DEFAULT_END,
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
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
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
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
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
val stroke = List(40) { i -> Position(x = i * 0.01f, y = 0.05f * sin(i * 0.2f)) }
val widths = List(stroke.size) { i -> 0.004f + 0.006f * sin(PI.toFloat() * i / (stroke.size - 1)) }
TubeNode(
    points = stroke,
    radii = widths,                               // one per point, metres
    radialSegments = 12,
    capStyle = Tube.CapStyle.Round,
    capacity = 256,                               // room to grow before any reallocation
    color = Color(0.96f, 0.36f, 0.16f)
)
```

The exact-size rule above holds for every geometry node (`SphereNode`, `PathNode`, `ShapeNode`, `GeometryNode`, …):
an update that keeps the vertex count, the per-submesh index counts and the attribute layout
(normals / UVs / colors present or not) rewrites the existing buffers; anything else — more
`slices`, one more path point, a shape gaining vertex colors — allocates new buffers, re-points every
node bound to that `Geometry` and destroys the old ones right after. Both are safe; only the second
allocates. Both go through the same one-upload-in-flight rule (see "Custom geometry" threading
below): a rebuild asked for while the previous upload is still with Filament waits for it, and
until it goes out `vertexBuffer`, `indexBuffer`, `primitivesOffsets` and `boundingBox` keep
describing the buffers still on screen — `vertices` and `primitivesIndices` are already the new
ones. One `geometry.update(...)` updates all the nodes sharing that geometry. An update with
no vertex, or a path with fewer than 2 points, throws `IllegalArgumentException`.

### GeometryNode — custom geometry (Android, from 4.86)

Inside `SceneView { }` or `ARSceneView { }`, pass your vertices and indices to `rememberGeometry`.
Both calls are scope members. Import `io.github.sceneview.geometries.Geometry` for `Geometry.Vertex`.

```kotlin
@Composable fun rememberGeometry(
    vertices: List<Geometry.Vertex>,
    indices: List<Int>,
    primitiveType: RenderableManager.PrimitiveType = RenderableManager.PrimitiveType.TRIANGLES
): Geometry

@Composable fun GeometryNode(
    geometry: Geometry,
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f,
    roughness: Float = 0.4f,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: GeometryNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Pass new lists to `rememberGeometry` for edits. The node draws all submeshes with one material
and keeps its children and gesture edits when you change the geometry or material.
With `color`, adding vertex normals enables lighting and removing them restores flat color.
An explicit `materialInstance = null` starts with flat gray and keeps the current material on update. The last node or `rememberGeometry`
holding the geometry releases its buffers.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.google.android.filament.MaterialInstance
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.SceneScope
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import kotlin.math.cos
import kotlin.math.sin

// A strip of cloth along X that waves with `phase`. Call it inside SceneView { }.
@Composable
fun SceneScope.Cloth(columns: Int, phase: Float, material: MaterialInstance) {
    val vertices = remember(columns, phase) { clothVertices(columns, phase) }
    val indices = remember(columns) { clothIndices(columns) }
    val cloth = rememberGeometry(vertices, indices)
    GeometryNode(geometry = cloth, materialInstance = material)
}

// Two vertices per column, front then back.
fun clothVertices(columns: Int, phase: Float): List<Geometry.Vertex> =
    (0..columns).flatMap { column ->
        val x = column / columns.toFloat() - 0.5f
        val normal = normalize(Direction(x = -0.6f * cos(12f * x + phase), y = 1f))
        listOf(0.2f, -0.2f).map { z ->
            Geometry.Vertex(position = Position(x, 0.05f * sin(12f * x + phase), z), normal = normal)
        }
    }

// Three indices per triangle, counter-clockwise seen from above.
fun clothIndices(columns: Int): List<Int> =
    (0 until columns).flatMap { column ->
        val a = 2 * column
        listOf(a, a + 2, a + 1, a + 1, a + 2, a + 3)
    }
```
Vertices are pure data and can be generated on any thread; `Geometry.Builder.build` / `Geometry.update` are Filament JNI calls and must run on the **main thread**. `Geometry.update` is safe to call every frame, even while no frame is being presented, whether or not the update changes the vertex or index count: a geometry keeps one upload in flight — a rewrite of its buffers or a rebuild of them — and only the latest state set while Filament has not consumed it (the raw `VertexBuffer.setVertices` / `IndexBuffer.setIndices` extensions have no such bound). The upload in flight is not recalled, so after two updates before a frame, that frame may show the first and the next one the latest. To change vertices and indices together, pass both to one `update(engine, vertices, primitivesIndices)` — they are uploaded together; `setVertices` then `setPrimitivesIndices` are two updates and can show one frame of new vertices on old indices. The lists are copied during the call, so a `MutableList` can be reused afterwards. Pass `PrimitiveType.LINES` with an edge index list to draw the same vertices as a wireframe. Full worked example: `CustomGeometryDemo.kt` (a runtime-generated torus knot with live segment / twist / ripple controls).

For a different material per submesh, use the imperative `io.github.sceneview.node.GeometryNode` class.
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
`GeometryNode`'s primary constructor takes `mergePrimitives: Boolean` (last parameter): `false` draws the geometry's natural submeshes with one material each, `true` draws every submesh as a single primitive with one material — the single-`materialInstance` constructor sets it for you. Those are the two supported layouts; any other `primitivesOffsets` throws `IllegalArgumentException`. Adding a submesh on a natural-layout node rebuilds its Filament renderable (new submeshes take the last material; a skinning buffer or `InstanceBuffer` set outside `builderApply` is not carried over). `RenderableNode.setGeometry(other)` releases the previous buffers once no node or `rememberGeometry` holds them.

### MeshNode — raw Filament buffers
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
Read once by `MeshNode`: `primitiveType`, `boundingBox`.
The caller owns both buffers and must release them after the mesh leaves the scene.
Use `GeometryNode` for a `Geometry` so buffer replacements and bounds changes reach the node.

### ShapeNode — 2D polygon shape
```kotlin
@Composable fun ShapeNode(
    polygonPath: List<Position2> = listOf(),
    polygonHoles: List<Int> = listOf(),
    delaunayPoints: List<Position2> = listOf(),
    normal: Direction = Shape.DEFAULT_NORMAL,
    uvScale: UvScale = UvScale(1.0f),
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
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
import io.github.sceneview.node.PhysicsNode  // needed for floorProvider and gravity only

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
Read once by `PhysicsNode`: `restitution`, `linearVelocity`, `floorY`, `radius`.
Attaches gravity + floor bounce to an existing node. Does NOT add the node to the scene — the node
must already exist. Uses Euler integration at 9.8 m/s² with configurable restitution and floor.
With vertical gravity and no `floorProvider`, the body keeps its horizontal speed through flight
and bounces. Once it stays on the floor, rolling resistance slows it by 0.5 m/s² until it stops
and sleeps, letting an otherwise idle scene rest. A `floorProvider` keeps the body awake so it
can follow changes to the surface.
To push a body later, create the `PhysicsBody` yourself instead of `PhysicsNode`, call
`body.step(now, previous)` from `node.onFrame`, and write `body.velocity`. Any value other than zero sets
off a body at rest, each time it is written: write it from an event, not from a composition.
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
    rememberModelInstance(modelLoader, "models/house.glb")?.let { ModelNode(modelInstance = it) }
}
```

### FogNode — distance fog on virtual content

```kotlin
@Composable fun SceneScope.FogNode(
    view: View,                        // the Filament view given to SceneView(view = …)
    density: Float = 0.05f,            // [0, 1]
    height: Float = 1.0f,              // falloff: a higher value thins the fog faster above y = 0
    color: Color = Color(0xFFCCDDFF),  // androidx.compose.ui.graphics.Color
    enabled: Boolean = true
)
```

Fog is a property of the view, so create the view yourself and pass it twice:

```kotlin
val view = rememberView(engine)
SceneView(engine = engine, view = view) {
    FogNode(view = view, density = 0.1f)
    CubeNode(size = Size(1f))
}
```

It applies between 0.5 m and 40 m from the camera. For the camera image in AR, see `ARFogNode`.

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
    filamentScene: Scene,     // com.google.android.filament.Scene, the one of SceneView(scene = …)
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

From 4.88, `AutoPlacementScene(path) { Hotspot(Position(y = 0.45f), "Seat") }` attaches a
child to the placed model. Points use the file's coordinates. Pass `onState` by name to
observe loading. The `assetReady` form below gives its block an `AutoPlacementResult`.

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
the floor until ARCore tracks the actual floor.

The placed object is right without any setting:
- A soft contact shadow under its footprint, never on walls. Android `AutoPlacementModel`
  captures static models' lowest opaque and masked surfaces once, so feet, soles and raised
  undersides have different opacity. A rounded rectangle remains for a model whose file holds an
  animation, a skin or a morph target, for a failed capture and for sized `AutoPlacementNode`
  content. `state.showsContactShadow = false` removes it.
  `groundShadows = true` adds the light-driven shadow, which stops at the edges of detected planes.
  It needs the object's bounds: `AutoPlacementNode` without `size`, or content on your own
  `AnchorNode`, gets none. Pass `groundShadows = true` there.
- (v4.83+) `state.isCameraTooClose` tells when the phone is closer than 15 cm to the object's bounding box
  (30% of its longest side for a small object) or inside it, until twice that distance; never for
  an object a person fits in (a car, a room). `state.hidesWhenTooClose = true` hides the object
  meanwhile, except while it is dragged. Off by default: use it only for an object that fills its
  box (a washing machine, a wardrobe). The air above a sofa's seat is inside the sofa's box.
- `AutoPlacementNode` content that is still loading its model shows no shadow, ring or
  dimensions. They start when the model appears. A `Node` subclass of your own counts as drawn
  from the start.

Automatic placement has no reticle. The marks appear during discovery and adjustment,
then fade over about 0.4 s from placement or release. The footprint ring appears during
adjustment. From 4.86, `AutoPlacementModel` on a wall uses `NodeEditingOverlay` for the
ring, twist angle and pinch percentage. Set `state.showsSelectionRing = false` to hide
them. Use `state.guide.dimensions` to show dimension marks for 3 s after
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

```kotlin
// From 4.88
@Composable fun AutoPlacementScene(
    fileLocation: String,
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    size: PlacementSize? = null,             // Automatic sizing keeps authored size up to 10 m, then fits into 1 m
    onState: ((AssetLoadState) -> Unit)? = null,
    content: (@Composable ModelScope.() -> Unit)? = null
)

@Composable fun AutoPlacementScene(
    assetReady: Boolean,                     // false while the model loads: nothing is placed yet
    modifier: Modifier = Modifier,
    state: AutoPlacementState = rememberAutoPlacementState(),
    surface: PlacementSurface = PlacementSurface.SURFACE,   // or WALL
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    groundShadows: Boolean = false,          // true adds the light-driven shadow to the contact shadow
    coaching: Boolean = true,
    coachingContentPadding: PaddingValues = PaddingValues(0.dp),
    playbackDataset: File? = null,
    onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null,
    onTrackingFailureChanged: ((TrackingFailureReason?) -> Unit)? = null,
    onSessionFailed: ((Exception) -> Unit)? = null,
    onPlaced: ((AutoPlacementResult) -> Unit)? = null,
    onCameraPermissionStateChanged: ((ARCameraPermissionState?) -> Unit)? = null,
    // From here to `lifecycle`: forwarded to ARSceneView.
    cameraStream: ARCameraStream? = rememberARCameraStream(materialLoader),
    surfaceType: SurfaceType = SurfaceType.Surface,
    isOpaque: Boolean = true,
    sessionConfiguration: ((session: Session, Config) -> Unit)? = null,
    onSessionCreated: ((session: Session) -> Unit)? = null,
    onSessionResumed: ((session: Session) -> Unit)? = null,
    onSessionPaused: ((session: Session) -> Unit)? = null,
    onSessionUpdated: ((session: Session, frame: Frame) -> Unit)? = null,
    onSessionFailure: ((failure: ARSessionFailure) -> Unit)? = null,
    lifecycle: Lifecycle = LocalLifecycleOwner.current.lifecycle,
    sceneContent: (@Composable ARSceneScope.() -> Unit)? = null,   // nodes that do not wait for the placement
    surfaceMirrorer: SurfaceMirrorer? = null,   // pass recorder.surfaceMirrorer for photos and MP4 video (4.85+)
    objectExposure: Float = 0f,  // 4.86+ · same stops as ARSceneView
    content: @Composable ARSceneScope.(AutoPlacementResult) -> Unit,   // the placed object
)
```
Read once by `AutoPlacementScene`: `playbackDataset`, `sessionConfiguration`.

There is no `planeRenderer`, `cameraNode`, `environment` or `onGestureListener` here.
`state` drives the marks and the gestures. For a Compose background behind the AR viewport, use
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
a refusal can precede session creation and leave both of those unchanged.

Your own status text waits until the coaching is over, so one voice speaks at a time:

```kotlin
var failure by remember { mutableStateOf<TrackingFailureReason?>(null) }
val placement = rememberAutoPlacementState()
val guidance = rememberArGuidanceState(placement, trackingFailureReason = failure)
val chair = rememberModelInstance(modelLoader, "models/chair.glb")

Box(Modifier.fillMaxSize()) {
    AutoPlacementScene(
        assetReady = chair != null,
        state = placement,
        modelLoader = modelLoader,
        coachingContentPadding = PaddingValues(bottom = 96.dp), // the height of your own bottom chrome
        onTrackingFailureChanged = { failure = it },
    ) { result ->
        chair?.let { AutoPlacementModel(result, placement, it) }
    }
    if (!guidance.isCoaching) {
        Text(placement.phase.name, modifier = Modifier.align(Alignment.BottomCenter))
    }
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
It creates a ModelNode with the default `autoAnimate = true`, so all embedded animations play
when its model node is created. For individual clip control, use a custom ARSceneView and AnchorNode
with a ModelNode configured for one clip.

```kotlin
@Composable fun ARSceneScope.AutoPlacementModel(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    modelInstance: ModelInstance,
    scaleToUnits: Float? = null,
    assetRotation: Rotation = Rotation(0f),
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (percent: Int, atBaseSize: Boolean, enteredBaseSize: Boolean) -> Unit = { _, _, _ -> },
)

@Composable fun ARSceneScope.AutoPlacementModel(
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    modelInstance: ModelInstance,
    size: PlacementSize,                     // PlacementSize.RealWorld or PlacementSize.FitInto(meters)
    assetRotation: Rotation = Rotation(0f),
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (percent: Int, atBaseSize: Boolean, enteredBaseSize: Boolean) -> Unit = { _, _, _ -> },
)
```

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

- `state.hasPlacement` is `true` while an object is placed (there is no `isPlaced` property; `state.phase` gives the `PlacementPhase`).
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
When ARCore drops the object's anchor right after the placement while the camera keeps
tracking, the scene puts a new anchor at the same spot on the same surface: no code needed,
but read `result.anchor` at the point of use, never from a copy. Around an `AnchorNode` of your
own, write `key(result.anchor) { AnchorNode(anchor = result.anchor) { … } }`: a new anchor makes a
new node, and before 4.83.1 its content leaves with the old one without the `key`. When the user
drags that node, the scene follows it, but `result.anchor` stays the one of before, so that the `key`
builds nothing again: `node.anchor` and `onAnchorChanged` give the new one, the one to host as a
Cloud Anchor or to save.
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
`opacity` to transparent materials for the 300 ms placement/tracking fade. It is also `0`
while the phone is within 15 cm of the object's box or inside it, with `state.hidesWhenTooClose = true` (v4.83+).
Pass its box, `AutoPlacementNode(result, state, size = Size(w, h, d)) { opacity -> … }`
(meters, bottom at y=0, centered on X and Z), to get the same adjustment ring and contact
shadow as `AutoPlacementModel` (#5209).

```kotlin
@Composable fun ARSceneScope.AutoPlacementNode(   // a second overload has no `size`
    placement: AutoPlacementResult,
    state: AutoPlacementState,
    size: Size,
    onInvalidMove: (Boolean) -> Unit = {},
    onScaleChanged: (Int, Boolean, Boolean) -> Unit = { _, _, _ -> },
    content: @Composable NodeScope.(opacity: Float) -> Unit,
)
```

**Dimension marks.** `SceneScope.DimensionMarks(size, format = { m -> "${(m * 100).roundToInt()} cm" })`
(`io.github.sceneview`, 3D and AR) draws width (front), depth (right) and height (corner) lines,
floor lines on a dark edging, with tags on an 88 % dark background. Pass `facing = { cameraPosition }`
so tags turn to the camera, and `clearance = DimensionTagClearance(screenY, bottomLimit, topLimit)`
so a tag hides under your own chrome. In AR show them while `state.guide.dimensions`; set
`state.alwaysShowsDimensions = true` when the size is the answer (a furniture fit).

```kotlin
@Composable fun SceneScope.DimensionMarks(
    size: Size,
    format: (Float) -> String,               // meters to text
    labels: Size = size,                     // the measures to print, when they differ from `size`
    lineColor: Color = Color.White,
    labelText: Color = Color.White,
    labelBackground: Color = DimensionMarksDefaults.LabelBackground,
    selectable: Boolean = false,
    labelScale: Float = 1f,
    facing: (() -> Position)? = null,
    heightOffset: Float = 0f,
    heightTagSide: Direction? = null,
    clearance: DimensionTagClearance? = null,
)
```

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
Read once by `PlacementScene`: `playbackDataset`, `sessionConfiguration`.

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
Read once by `WallPlacementScene`: `playbackDataset`, `sessionConfiguration`.

It enables `HORIZONTAL_AND_VERTICAL` plane finding and accepts vertical-plane hits up to
1 m beyond the polygon and depth hits on upright surfaces where supported. It shares
`PlacementController` with `PlacementScene` (`controller.clear()` /
`controller.count`). The placement math is exposed as pure functions for custom flows:
`wallFacingRotation(wallNormal)`, `roomFacingNormal(wallNormal, towardViewer)` (flips an ARCore
plane normal toward the camera — its sign is not guaranteed), `floorWallSeam(wallNormal, wallPoint,
floorY)`, `wallAnchorPose(wallHit, wallNormal, floorY, mountHeight)`. This first increment surfaces the seam +
phase via callbacks so an app draws its own guide; an in-scene 3D seam line and a gizmo/D-pad
fine-adjust UI are tracked follow-ups on #2740.

### ARCore API key — Cloud Anchors, Geospatial, Streetscape

Required for `CloudAnchorNode`, `StreetscapeGeometryNode` and any `Config.GeospatialMode.ENABLED` session. When generating code that uses these features, include:

1. The manifest meta-data:
```xml
<meta-data
    android:name="com.google.android.ar.API_KEY"
    android:value="${arcoreApiKey}" />
```
2. The `manifestPlaceholders["arcoreApiKey"] = ...` injection in `app/build.gradle` (read from env var `ARCORE_API_KEY` or `local.properties` — never hardcoded).
3. For Geospatial and Streetscape: `<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />` and a runtime `RequestMultiplePermissions` flow asking for `CAMERA + ACCESS_FINE_LOCATION` BEFORE mounting `ARSceneView`. Geospatial throws `FineLocationPermissionNotGrantedException` otherwise.

[Keyless authorization](https://developers.google.com/ar/develop/authorization?platform=android) replaces 1 and 2, and Google recommends it: an OAuth client ID for each signing key (package name + SHA-1) in your Google Cloud project, and `com.google.android.gms:play-services-auth` in the dependencies. It is the only way to keep a Cloud Anchor longer than 24 hours.

Plain plane-finding / hit-testing / face mesh / image detection does NOT require the API key — only Cloud Anchors / Geospatial / Streetscape do. Setup guide with Cloud Console steps: `samples/android-demo/ARCORE_CLOUD_SETUP.md`.

### AnchorNode — pin to real world
**⚠️ Important nesting rule:** AR composables (`AnchorNode`, `CloudAnchorNode`, `AugmentedImageNode`, etc.) can only be declared at the `ARSceneView { }` root level — they are NOT available inside `Node { content }` or other node's `content` blocks. To nest models under an anchor, use `AnchorNode(anchor) { ModelNode(...) }` — the `content` block of `AnchorNode` provides a regular `NodeScope`.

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
            rememberModelInstance(modelLoader, "models/chair.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 0.5f, isEditable = true)
            }
        }
    }
}
```

`AnchorNode` owns its anchor and detaches it when it leaves the scene. To remove an object, drop its
anchor from your state. Do not call `detach()` in `onDispose`: `ARSceneView` closes its session first,
and the late call can crash the app in native code. To hide an object for a while, keep the node and pass
`isVisible = false` to its content: a detached anchor never shows again.

Set the state to another anchor (a second tap) and the content moves there: it keeps its size, its
rotation and its animation. `CloudAnchorNode` does the same. Before 4.83.1 the model disappeared:
wrap the node, `key(a) { AnchorNode(anchor = a) { … } }`, which rebuilds the content.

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
    xPx: Float,                         // X in the view, in pixels (the center: see the example below)
    yPx: Float,                         // Y in the view, in pixels
    planeTypes: Set<Plane.Type> = Plane.Type.entries.toSet(),
    point: Boolean = false,             // plane-only by default (#1891)
    depthPoint: Boolean = false,        // plane-only by default (#1891)
    instantPlacementPoint: Boolean = false,
    trackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    pointOrientationModes: Set<Point.OrientationMode> = setOf(Point.OrientationMode.ESTIMATED_SURFACE_NORMAL),
    planePoseInPolygon: Boolean = true,
    minCameraDistance: Float? = 0.3f,   // defensive floor — rejects hits closer than 30 cm
    minCameraDistanceFromPlane: Pair<Camera, Float>? = null, // legacy, prefer minCameraDistance
    predicate: ((HitResult) -> Boolean)? = null,
    refreshIntervalMs: Long = 0L,       // 0 = every frame; 100 = ten hit tests a second
    apply: HitResultNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Read once by `HitResultNode`: `planeTypes`, `point`, `depthPoint`, `instantPlacementPoint`, `trackingStates`, `pointOrientationModes`, `planePoseInPolygon`, `minCameraDistance`, `minCameraDistanceFromPlane`.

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
BoxWithConstraints(Modifier.fillMaxSize()) {
    val centerX = constraints.maxWidth / 2f    // in pixels, like every xPx / yPx
    val centerY = constraints.maxHeight / 2f
    ARSceneView(modifier = Modifier.fillMaxSize()) {
        // A cursor at the center of the screen — plane-only, hidden until motion stereo converges
        HitResultNode(xPx = centerX, yPx = centerY) {
            CubeNode(size = Size(0.05f))  // small indicator cube
        }
    }
}
```

**Rate-limit the ARCore hit test (perf, [#2328](https://github.com/sceneview/sceneview/issues/2328)).**
`refreshIntervalMs` (default `0` = `Frame.hitTest` every frame) throttles the raycast the same
way `PointCloudNode` / `DepthMeshNode` rate-limit their rebuilds: a positive value (e.g. `100`
= 10 Hz) keeps the node's last pose between hit tests, cutting hit-test load on scenes with
several cursors. Since [#3391](https://github.com/sceneview/sceneview/issues/3391) it is a
first-class parameter on **`HitResultNode`, `ReticleNode` and `PlacementReticle`** alike —
constructors and composables: `HitResultNode(xPx = centerX, yPx = centerY, refreshIntervalMs = 100L)`.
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
    xPx: Float,                                                // X in the view, in pixels (usually the center)
    yPx: Float,                                                // Y in the view, in pixels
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
Read once by `ReticleNode`: `planeTypes`, `point`, `depthPoint`, `instantPlacementPoint`, `trackingStates`, `pointOrientationModes`, `planePoseInPolygon`, `minCameraDistance`, `minCameraDistanceFromPlane`.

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
BoxWithConstraints(Modifier.fillMaxSize()) {
    val centerX = constraints.maxWidth / 2f
    val centerY = constraints.maxHeight / 2f
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, _ ->
                // The model lands exactly where the user saw the reticle.
                reticleHit?.createAnchorOrNull()?.let { placedAnchors.add(it) }
            }
        )
    ) {
        ReticleNode(xPx = centerX, yPx = centerY, onHitResultChanged = { reticleHit = it }) {
            // Visual marker — a thin cyan disc parallel to the detected surface.
            CylinderNode(radius = 0.04f, height = 0.002f, materialInstance = reticleMaterial)
        }
        placedAnchors.forEach { anchor ->
            key(anchor) { AnchorNode(anchor = anchor) { CubeNode(size = Size(0.1f)) } }
        }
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
@Composable fun PlacementReticle(
    xPx: Float,
    yPx: Float,
    snapToPlane: Boolean = true,
    depthPoint: Boolean = false,
    orientationSmoothing: Float = PlacementReticleNode.DEFAULT_ORIENTATION_SMOOTHING, // 0.75f
    predicate: ((HitResult) -> Boolean)? = null,
    onHitResultChanged: ((HitResult?) -> Unit)? = null,
    refreshIntervalMs: Long = 0L,
    apply: PlacementReticleNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

```kotlin
var reticleHit by remember { mutableStateOf<HitResult?>(null) }
var anchor by remember { mutableStateOf<Anchor?>(null) }
BoxWithConstraints(Modifier.fillMaxSize()) {
    val centerX = constraints.maxWidth / 2f
    val centerY = constraints.maxHeight / 2f
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, _ -> if (anchor == null) anchor = reticleHit?.createAnchorOrNull() }
        )
    ) {
        PlacementReticle(xPx = centerX, yPx = centerY, onHitResultChanged = { reticleHit = it })
        anchor?.let { AnchorNode(anchor = it) { CubeNode(size = Size(0.1f)) } }
    }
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

It needs a tracked ARCore plane. In `SceneView`, use `ShadowGround()` (v4.83+).

An invisible surface bound to a detected `Plane` that renders NOTHING except the darkening of
shadows cast onto it — placed models read as grounded on the real floor instead of floating.
Filament `shadowMultiplier` material (the AR shadow-catcher feature; port of Depth Lab's
`ShadowReceiverMeshShader`). Follows the plane's center pose and refined extents; receives
shadows, never casts; `shadowIntensity` in `0..1` (default 0.6 = Depth Lab) tunable live.

```kotlin
@Composable fun ShadowReceiverPlane(
    plane: Plane,
    shadowIntensity: Float = ShadowReceiverPlaneNode.DEFAULT_SHADOW_INTENSITY, // 0.6f
    visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((Plane) -> Unit)? = null,
    apply: ShadowReceiverPlaneNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Read once by `ShadowReceiverPlane`: `visibleTrackingStates`.

```kotlin
var arSession by remember { mutableStateOf<Session?>(null) }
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
dragging or with `fadePlaneOnFirstPlacement = false`.

ARCore often tracks one floor as several overlapping planes, a few centimeters apart. Keep one
receiver per plane all the same: where several cover a pixel, only the one in front darkens it,
so the shadow never adds up. A table and the floor below it each keep their shadow. The
receivers do this with their depth: leave the depth write and depth function of
`ShadowReceiverPlaneNode.materialInstance` as they are.

Shadows require a shadow-casting directional light — `ARSceneView`'s default
`ENVIRONMENTAL_HDR` light estimation provides one; diagnose the estimated main light's
`isShadowCaster` before suspecting the catcher. This is NOT a plane visualization (no grid,
no fill — that is `PlaneNode`, which carries no shadow receiver); declare `PlaneNode` and
`ShadowReceiverPlane` on the same plane if you want a visible overlay and grounded shadows.

`AutoPlacementScene` grounds the object with a soft contact shadow instead, **on by default**
(`state.showsContactShadow`). `AutoPlacementModel` captures the model from below once, in its
corrected placement frame, using the opaque and masked surfaces of static models. Ground-level
surfaces cast the darkest patches, while elevated geometry fades to a faint pool over 30 cm of
physical height and disappears at 1 m. The shadow turns with the model and fades over up to
12 cm of real floor during pinch gestures (a shorter fade for small objects). A model whose file
holds an animation, a skin or a morph target, even idle, keeps the bounds-based rounded rectangle,
as does one without a reliable captured footprint.
Sized `AutoPlacementNode` content keeps its bounds-based shadow. The shadow follows the model
beyond the plane polygon and never appears on walls. Pass `groundShadows = true` to add these
receivers after placement, including during adjustment.

Platform matrix: **iOS** (end of life at 4.68.0) — ships (v4.20+, #894): entities placed synchronously in `onTapOnPlane`
get `GroundingShadowComponent(castsShadow: true)` automatically (RealityKit renders the contact
shadow itself — no catcher geometry; opt out with `ARSceneView(groundingShadows: false)`;
async-anchored content sets the component itself). **Web** — not available.

**Non-AR 3D scenes** use `SceneView(stage = SceneStage.Studio)` for a soft contact shadow.
For a shadow that follows a directional light, use `ShadowGround()` inside the scene and disable
the stage's contact shadow. The ground stays out of the camera fit. From 4.88 you can also
pass your own `mainLightNode` without losing the framing or the Compose background.

```kotlin
@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun GroundShadowViewer() {
    SceneView(stage = SceneStage(groundShadow = false)) {
        ShadowGround()
        rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1f, centerOrigin = Position(y = -1f))
        }
    }
}
```

Full example with imports and a custom light in `samples/recipes/ground-shadow-catcher.md`.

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
@Composable fun ContactShadow(               // not ContactShadowNode, which is the class
    size: Size = ContactShadowNode.DEFAULT_SIZE,  // Size(x = 1f, y = 0f, z = 1f)
    context: ContactShadowContext = ContactShadowContext.Floor,
    normal: Direction = Direction(y = 1f),
    intensity: Float = context.intensity,
    footprint: ContactShadowFootprint? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: ContactShadowNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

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
The extension reads the depth image of the frame and **must not** be invoked
from a background coroutine. See also: `DepthMeshNode` (depth → renderable mesh)
and `rememberDepthCollider` (depth → physics collider).

**Cross-platform:** Android-only. The iOS counterpart is `ARView.raycast(from: point, allowing: .estimatedPlane, alignment: .any)` — see [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md) (#1813). Web tracked in #1778.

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
BoxWithConstraints(Modifier.fillMaxSize()) {
    val centerX = constraints.maxWidth / 2f
    val centerY = constraints.maxHeight / 2f
    ARSceneView(modifier = Modifier.fillMaxSize(), depthMode = Config.DepthMode.AUTOMATIC) {
        DepthHitResultNode(xPx = centerX, yPx = centerY) { CubeNode(size = Size(0.05f)) }
    }
}
```

### Depth visualization — false-color depth overlay

`frame.depthImage()` returns ARCore's depth map: 16 bits per pixel, little-endian, row-strided, in
millimeters (`0` = no data).

```kotlin
import java.nio.ByteOrder

var centerMeters by remember { mutableStateOf<Float?>(null) }

ARSceneView(
    depthMode = Config.DepthMode.AUTOMATIC,
    onSessionUpdated = { _, frame ->
        // Null until ARCore has a map, and on a device without depth. Up to 4.82.1 it throws
        // until the camera tracks: `runCatching` covers it. `use` closes the image.
        runCatching { frame.depthImage() }.getOrNull()?.use { image ->
            val plane = image.planes[0]
            val depth = plane.buffer.order(ByteOrder.nativeOrder())
            val offset = image.height / 2 * plane.rowStride + image.width / 2 * plane.pixelStride
            val millimeters = depth.getShort(offset).toInt() and 0xFFFF
            centerMeters = if (millimeters == 0) null else millimeters / 1000f
        }
    },
)
Text(centerMeters?.let { "%.1f m".format(it) } ?: "No depth yet")
```

To see whether depth works on a device, color every pixel and draw the result over the camera. The
`ar-depth-visualization` demo does it: it copies the buffer into an ARGB bitmap with a
red→yellow→green→cyan→blue ramp (near = warm, far = cool), draws it as an `Image` above the
`ARSceneView`, and blends camera ↔ depth with a `Slider` on `alpha`.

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
lives in a separate module, `arsceneview-depth-ml` (LiteRT, in the repo, not yet on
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

### Low-level helpers — direct ARCore access

Thin Kotlin wrappers around raw ARCore APIs that apps reach for repeatedly (#1771). Each is
1–5 LOC and additive — the underlying ARCore call works just the same. Use these for
custom occlusion / physics raycasts / ML pipelines / orientation-aware UI placement.

Two ARCore getters need no wrapper: `hitResult.distance`, the meters from the camera to the hit,
and `frame.camera.displayOrientedPose`, which follows the orientation of the display (for rendering
and billboards). `frame.camera.pose` is the pose of the physical camera: use that one with the camera
image and its intrinsics.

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
// Requires Config.DepthMode set; return null until ARCore has depth, and until the camera tracks
// (4.82.1 and earlier throw NotTrackingException until it does).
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

// Frame — CPU camera image (YUV_420_888), the standard entry point for ML Kit / OpenCV pipelines.
// Caller-owned — close in use { }. Null while the camera warms up, on a frame that is no longer
// the current one, and when the pool of 2–3 images is empty because earlier ones were not closed
// (logged under SceneView.CpuImage). Resolution follows the active CameraConfig (see the
// cameraConfigFilter DSL below). (#1733)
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
// Place on a plane within 2 m only (4.88).
var anchor by remember { mutableStateOf<Anchor?>(null) }
ARSceneView(
    onPlaneTap = { hit, _ ->
        if (anchor == null && hit.distance < 2f) anchor = hit.createAnchorOrNull()
    },
) {
    anchor?.let { AnchorNode(anchor = it) { CubeNode(size = Size(0.1f)) } }
}
```

```kotlin
// Project a pixel of the unrotated camera image into the world, using its depth. Call it with
// `frame.camera`, inside onSessionUpdated.
fun worldPoint(camera: Camera, pxX: Float, pxY: Float, depthMeters: Float): FloatArray {
    val k = camera.intrinsics(useTexture = false)
    return camera.pose.transformPoint(
        floatArrayOf(
            (pxX - k.principalPoint.x) * depthMeters / k.focalLength.x,
            (k.principalPoint.y - pxY) * depthMeters / k.focalLength.y,   // image Y goes down, camera Y up
            -depthMeters,                                                 // the camera looks along -Z
        )
    )
}
```

```kotlin
// Show the AR button only where ARCore runs, without blocking the first frame
var showArEntryButton by remember { mutableStateOf(false) }
LaunchedEffect(Unit) {
    val availability = ArCoreApk.getInstance().awaitAvailability(context)
    if (availability.isSupported) showArEntryButton = true
}
```

ML Kit object detection on the CPU image, with `com.google.mlkit:object-detection:17.0.2` in the
app's dependencies.
[`ARMLObjectLabelDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ARMLObjectLabelDemo.kt)
has the full pattern: throttling, placing the results, label bitmaps, anchor cleanup.

```kotlin
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import io.github.sceneview.ar.arcore.cameraImage
import java.util.concurrent.atomic.AtomicBoolean

val detector = remember {
    ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
    )
}
DisposableEffect(detector) { onDispose { detector.close() } }
val busy = remember { AtomicBoolean(false) }

ARSceneView(
    onSessionUpdated = { _, frame ->
        // One image at a time: ARCore lends two or three, and ML Kit is slower than the camera.
        if (!busy.compareAndSet(false, true)) return@ARSceneView
        val image = frame.cameraImage()
        if (image == null) {
            busy.set(false)
            return@ARSceneView
        }
        // Clockwise: 90 for a phone held upright. In general, the sensor orientation minus the
        // display rotation.
        detector.process(InputImage.fromMediaImage(image, 90))
            .addOnSuccessListener { results -> /* keep them, and hit test on the next frame */ }
            .addOnCompleteListener {   // success, failure or cancellation
                image.close()
                busy.set(false)
            }
    },
)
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

`sessionCameraConfig` and `sessionFeatures` are read when the session is created: passing
`::frontCameraConfig` to a running `ARSceneView` changes nothing. Wrap the whole `ARSceneView` in
`key(...)`, so Compose closes the session and starts a new one, and show a spinner meanwhile:

- The camera reopens: expect a black flash.
- Tracking starts again: every `Anchor` is lost, and the new planes do not line up with the old world.
- Front-camera configs do not expose ARCore Depth: `depthMode` and occlusion are downgraded.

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
                // FRONT needs ::frontCameraConfig or the session stays on the back camera.
                // The second one is the default; null would give ARCore's low-resolution config.
                sessionCameraConfig =
                    if (useFrontCamera) ::frontCameraConfig else ::highestResolutionCameraConfig,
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
    depthMode = Config.DepthMode.RAW_DEPTH_ONLY,
    onSessionUpdated = { _, frame ->
        // Null until ARCore has a map. They throw on a device without depth and, up to 4.82.1,
        // until the camera tracks.
        runCatching { frame.rawDepthImage() }.getOrNull()?.use { depth ->
            runCatching { frame.rawDepthConfidenceImage() }.getOrNull()?.use { confidence ->
                // depth.planes[0]: 16 bits per pixel, millimeters. confidence.planes[0]: one byte, 0..255.
                // Filter, colorize, and feed to a Compose Canvas overlay or a Filament POINTS mesh.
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

**Threading:** the rebuild reads the depth image of the frame and updates Filament — both
must run on the AR frame / GL-main thread. The composable handles this for you (the internal
`LaunchedEffect` posts the work to the right thread); **do not** call `node.rebuild()` or
`node.latestSnapshot` consumers from a background coroutine. See also: `Frame.hitTestDepth`
(raycast against the same depth image) and `rememberDepthCollider` (depth → physics collider).

**Cross-platform:** Android-only. iOS equivalent is `ARMeshAnchor` via `ARWorldTrackingConfiguration.sceneReconstruction = .mesh` (LiDAR-only). SceneViewSwift: pass `ARSessionConfiguration(sceneReconstruction: .mesh)` to `ARSceneView`, or call `SceneReconstructionNode.enableReconstruction(in:)` on a bare `ARView` (see "iOS: ARSceneView (low-level / manual placement)") — see [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md) (#1813). Web tracked in #1778.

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
Read once by `rememberDepthMesh`: `materialInstance`.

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
Read once by `rememberPointCloud`: `materialInstance`.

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

**Cross-platform:** Android-only. iOS equivalent rebuilds `CollisionComponent`s per `ARMeshAnchor` (LiDAR-only, requires Scene Reconstruction). SceneViewSwift: pass `ARSessionConfiguration(sceneReconstruction: .mesh)` to `ARSceneView`, or call `SceneReconstructionNode.enableReconstruction(in:)` on a bare `ARView` (see "iOS: ARSceneView (low-level / manual placement)") — see [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md) (#1813). Web tracked in #1778.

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
    var ballNode by remember { mutableStateOf<SphereNode?>(null) }
    SphereNode(
        radius = 0.05f,
        color = Color.Red,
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

**Cross-platform:** Android-only. RealityKit's camera has no depth of field.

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
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setSemanticsOpacity

// `labels` is the R8 texture that holds `semanticImage()`: upload it again each frame.
fun createOverlay(materialLoader: MaterialLoader, labels: Texture): MaterialInstance =
    materialLoader.createSemanticsOverlayInstance(labels, opacity = 0.6f)

// From a slider: 0f = camera, 1f = labels. MaterialInstance.setSemanticsTexture also exists.
fun blend(overlay: MaterialInstance, opacity: Float) = overlay.setSemanticsOpacity(opacity)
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
Read once by `AugmentedImageNode`: `visibleTrackingMethods`.

The node sits at the image's center, with ARCore's axes: +X to the image's right, +Z to its bottom,
+Y out of it. A model stands on the image. To lay a video or a picture on it, pass
`applyImageScale = true`, which stretches the content to the size of the image, and
`VideoNode(videoPath = "videos/cover.mp4", size = Size(1f, 1f), rotation = Rotation(x = -90f))`.
With a model, leave `applyImageScale` off: it would be squashed. Complete screen: "AR image tracking".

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

// The camera image as an ARGB_8888 bitmap. A JPEG round trip: run `toArgbBitmap` OFF the main thread.
// 90 turns it upright on a phone held upright.
fun Image.toArgbBitmap(rotationDegrees: Int = 0, jpegQuality: Int = 90): Bitmap?
// Both steps in one call, inside onSessionUpdated only: a frame kept for later has no image any more.
fun Frame.captureCameraBitmap(jpegQuality: Int = 90): Bitmap?
```
Usage — capture a photo on-device and start tracking it (closes #1553):
```kotlin
val runtimeDb = rememberRuntimeAugmentedImageDatabase()
val scope = rememberCoroutineScope()
var captureRequested by remember { mutableStateOf(false) }
var message by remember { mutableStateOf("") }

ARSceneView(
    sessionConfiguration = { session, config -> runtimeDb.applyTo(config, session) },
    onSessionCreated = { runtimeDb.bind(it) },
    onSessionUpdated = { _, frame ->
        // Acquire the image here, from the current frame, and convert it off the main thread.
        val image = if (captureRequested) frame.cameraImage() else null
        if (image != null) {
            captureRequested = false
            scope.launch {
                val photo = withContext(Dispatchers.Default) { image.use { it.toArgbBitmap() } }
                    ?: return@launch
                message = when (val result = runtimeDb.addImage("snapshot", photo)) {
                    is AddImageResult.Added -> "Now tracked"
                    is AddImageResult.LowQuality -> "Aim at a textured, high-contrast picture and retry"
                    is AddImageResult.Error -> "Failed: ${result.cause.message}"
                }
            }
        }
    },
) { /* an AugmentedImageNode per detected image */ }

Button(onClick = { captureRequested = true }) { Text("Capture this view") }
Text(message)
```
Sample: `ARImageDemo` (Android demo registry id `ar-image`) — "Capture this view" button.

### AugmentedFaceNode — face mesh
```kotlin
@Composable fun AugmentedFaceNode(
    augmentedFace: AugmentedFace,
    meshMaterialInstance: MaterialInstance? = null,
    computeTangents: Boolean = true,   // false when meshMaterialInstance is unlit: saves work every frame
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((AugmentedFace) -> Unit)? = null,
    apply: AugmentedFaceNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Read once by `AugmentedFaceNode`: `meshMaterialInstance`.

**`content` does not follow the face**: the node stays at the scene's origin, only its mesh, its
`centerNode` and its `regionNodes` move. For glasses or a hat, place a `Node` at the pose of the face.
Both screens, with the front camera settings they take: "AR face tracking".

### Body tracking — BodyPose + Joint (image-space, MediaPipe Pose) (#1763)
ARCore has **no native body-tracking API** (unlike ARKit's `ARBodyTrackingConfiguration`
+ `BodyTrackedEntity`). SceneView's Android body-tracking path feeds the AR CPU camera
image to Google's on-device **MediaPipe Pose Landmarker** and exposes the result through
two renderer-agnostic value types in `io.github.sceneview.ar.body`:

```kotlin notest type-shape listing — mirrors the shipped io.github.sceneview.ar.body types (RawLandmark is nested in the real BodyPose)
// 17 joints, named after ARKit's ARSkeleton.JointName. SceneViewSwift has no such type.
// ROOT/SPINE/NECK are synthesised midpoints.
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
```

The composable draws an anchor; it hosts and resolves nothing by itself. Both requests are calls you make:

```kotlin
val registry = remember { SharedPreferencesCloudAnchorRegistry(context) }
var anchor by remember { mutableStateOf<Anchor?>(null) }   // created from a hit, or resolved
var cloudNode by remember { mutableStateOf<CloudAnchorNode?>(null) }
var request by remember { mutableStateOf<Future?>(null) }  // com.google.ar.core.Future

// Cancel the pending request when the user leaves (#1768).
DisposableEffect(Unit) { onDispose { request?.cancel() } }

// From a button, with the session of onSessionCreated. Throws NotTrackingException while the
// camera is not tracking.
fun host(session: Session) {
    request = cloudNode?.host(session, ttlDays = 1) { cloudAnchorId, state ->
        if (cloudAnchorId != null && !state.isError) {
            // Send the id to the other device, or keep it for the next launch:
            registry.add(
                CloudAnchorEntry(
                    name = "Living room marker",
                    cloudAnchorId = cloudAnchorId,
                    hostedAtEpochMs = System.currentTimeMillis(),
                    ttlDays = 1,
                )
            )
        }
    }
}

// On the other device, or later on this one:
fun resolve(session: Session, cloudAnchorId: String) {
    request = session.resolveCloudAnchorAsync(cloudAnchorId) { resolved, state ->
        if (!state.isError) anchor = resolved
    }
}

ARSceneView(cloudAnchorMode = Config.CloudAnchorMode.ENABLED) {
    anchor?.let {
        key(it) { CloudAnchorNode(anchor = it, apply = { cloudNode = this }) { CubeNode(size = Size(0.1f)) } }
    }
}
```
Read once by `CloudAnchorNode`: `cloudAnchorId`.

**Persistence — `ttlDays`.** `CloudAnchorNode.host(session, ttlDays = 1)` accepts any value in `CloudAnchorNode.TTL_DAYS_RANGE` (= `1..365`, inclusive). Values outside this range throw `IllegalArgumentException`. **With an API key, Google keeps an anchor 24 hours at most: only `ttlDays = 1` works.** More than a day needs [keyless authorization](https://developers.google.com/ar/develop/authorization?platform=android), to host and to resolve.

**Privacy disclosure (required).** ARCore Cloud Anchors upload feature points from the user's surroundings to Google. Surface a clear in-app disclosure and link to the ARCore data policy (https://developers.google.com/ar/data-privacy) before hosting.

**Cross-platform:** iOS ships the **Future + cancel-on-dispose lifecycle** as `SceneViewSwift.CloudAnchorNode.host(ttlDays:completion:operation:)` / `.resolve(cloudAnchorId:completion:operation:)`, each returning a cancelable `CloudAnchorFuture` — cancel it from SwiftUI `.onDisappear` (the analog of Android's `DisposableEffect(future) { onDispose { future.cancel() } }`), #1859. To keep the core library dependency-free, the actual `GARSession.hostCloudAnchor` round-trip (Google's `arcore-ios-sdk` Swift Package) is supplied by the app through the `operation` closure; `CloudAnchorFuture` owns only the portable, single-fire cancellation gate (never fires after `cancel()`/dealloc). See [cheatsheet-ios.md "AR Depth & Cloud Anchors"](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md) (#1813). Web has no Cloud Anchor runtime.

### CloudAnchorRegistry — local persistence helper for hosted Cloud Anchor IDs

The library does NOT manage Cloud Anchor lifetime — that lives server-side on Google's ARCore API. But apps that host long-ttl anchors typically want a small client-side index keyed by a user-meaningful name so the IDs can be passed back to `session.resolveCloudAnchorAsync(...)` on the next launch. `CloudAnchorRegistry` is exactly that helper.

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

**Resolve again on the next launch:**
```kotlin
val registry = remember { SharedPreferencesCloudAnchorRegistry(context) }
val anchors = remember { mutableStateListOf<Anchor>() }   // draw each one with CloudAnchorNode

fun resolveAll(session: Session) {
    registry.purgeExpired()
    registry.list().forEach { entry ->
        session.resolveCloudAnchorAsync(entry.cloudAnchorId) { anchor, state ->
            if (!state.isError) anchors += anchor
        }
    }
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

**Joining a room on Android after 4.89.** One phone calls `session.host(arSession, anchor, engine)`. On each joining phone, pass the started Nearby transport to this screen. Increment `retry` when the user asks to try again, including if ARCore has not answered. The app supplies `render` to draw its own models in the shared frame.

```kotlin
import androidx.compose.runtime.*
import com.google.ar.core.Config
import com.google.ar.core.Session
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.collaborative.CollaborativeTransport
import io.github.sceneview.ar.collaborative.PlacedNode
import io.github.sceneview.ar.collaborative.rememberCollaborativeSession
import io.github.sceneview.ar.node.CloudAnchorNode
import io.github.sceneview.rememberEngine

@Composable
fun JoinRoom(
    transport: CollaborativeTransport,
    retry: Int,
    onResolveFailed: (String) -> Unit,
    render: @Composable ARSceneScope.(CloudAnchorNode, List<PlacedNode>) -> Unit,
) {
    val engine = rememberEngine()
    val session = rememberCollaborativeSession(transport)
    var active by remember { mutableStateOf<Session?>(null) }
    val id = session.sharedCloudAnchorId
    val failed by rememberUpdatedState(onResolveFailed)
    LaunchedEffect(session, active, id, retry) {
        val ar = active ?: return@LaunchedEffect
        if (id == null || session.sharedAnchorNode?.cloudAnchorId == id) return@LaunchedEffect
        session.resolve(engine, ar, id) { node ->
            if (node == null && session.sharedCloudAnchorId == id) failed(id)
        }
    }
    ARSceneView(
        engine = engine,
        cloudAnchorMode = Config.CloudAnchorMode.ENABLED,
        onSessionResumed = { active = it },
        onSessionPaused = { active = null },
        onSessionUpdated = { _, frame -> session.onFrame(frame) },
    ) {
        session.sharedAnchorNode?.let { render(it, session.placedNodes) }
    }
}
```

- **Wire format** — `CollaborativeWireFormat`: JSON-lines (`hello` / `anchor` / `pose` / `node` / `remove` / `bye`), pure Kotlin, zero new runtime deps, fully unit-tested. A `node` line ends with a `clock` counter and a `remove` line carries one. Peers on 4.53.0 and older interoperate both ways: they ignore `clock`, drop `remove` lines as an unknown type, and their `node` lines, which have no `clock`, are applied in arrival order. All transforms are in the shared anchor's local space so they are comparable across devices.
- **Conflict policy** — a node key holds one `PlacedNode`, the last write to that key, and "last" is the same on every current-version device: each `placeNode` / `removeNode` carries a per-key counter, set above every counter the writer has seen for that key and never below its wall clock in milliseconds, and equal counters are settled by the greater peer id. A remote counter more than 24 hours ahead of both the receiver's clock and the current key version is rejected, so an untrusted `Long.MAX_VALUE` cannot lock the key. Two peers writing the *same* key at the same moment end on the same node whatever order the lines arrive in. `placeNode` on an existing key moves that node, including one a peer placed. `removeNode(nodeKey)` removes a node on every peer, whoever placed it: a placement written before the removal and delivered after it does not bring the node back, and a later `placeNode` places it again. Tombstones remain capped at `MAX_NODES`; evicted removals advance a constant-space `(counter, peer id)` high-water mark that blocks older late placements, at the cost of rejecting a genuinely old first placement for a different key after heavy removal churn (a current wall-clock write succeeds). Stale poses are dropped by epoch.
- **Joining a session (4.86)** — each connected peer running 4.86 or later answers a `hello` containing a `sync` request ID. It broadcasts one `replay` line per numbered placement, remembered removal and shared anchor ID. Only the requesting session applies these lines. Reconcile `placedNodes` as updates arrive. Live and replayed writes use the same counter and original writer ID. Within the limits above, the scene converges once a copy of each winning write arrives, even if another sender disconnects halfway. There is no completion event or server copy. Peers through 4.85 ignore the extension and exchange live writes only. Placements without counters and evicted removals cannot be replayed. Treat a replayed `ownerPeerId` as the sender's report, never as proof of identity.
- **Shared frame** — only one phone should call `host()`. Anchor announcements have no version. If two phones host at once, they can keep different frames. Replay cannot fix this. It can fill a missing `sharedCloudAnchorId`. Resolution on the main thread is independent of scene updates. After 4.89, Compose observes `sharedAnchorNode` becoming available on success and keeps showing the working frame until a replacement resolves. Hosting a different local anchor clears the old frame immediately. If hosting fails, retry or resolve the last announced ID. A failed resolve reports `null` to the callback. A retry cancels the previous attempt. While resolution is pending or after a failure, the session keeps the ID and nodes, processes edits and answers other phones.
- **Restart** — `start()` after `stop()` creates fresh participants, nodes, anchor state, queues, and coroutine scope while keeping the transport open. Connected peers can restore earlier writes, including this device's own. Pending Cloud Anchor host and resolve callbacks are bound to that runtime generation, so a completion from before `stop()` cannot change the restarted session. `stop()` destroys the shared anchor node and its children and resets `sharedAnchorNode` to `null`. Resolved anchors are detached, while anchors supplied to `host()` remain caller-owned.
- **Threading** — `host`/`resolve`/`stop` are main-thread only (ARCore + Filament JNI). `onFrame`/`broadcastLocalPose`/`placeNode`/`removeNode` never block, so they are safe in the AR render callback. Camera poses are limited to `poseRateHz` for `onFrame` and `broadcastLocalPose` alike: the first goes out at once, then one per interval, and the newest pose held back is sent when the interval ends — the pose a device stops on always arrives (`poseRateHz = 0` sends every pose). A placement or removal, the anchor id and the hello are never dropped by a later line of another kind. All merge work runs on a supervisor IO scope, one message at a time, in arrival order.
- **Privacy** — the shared anchor is an ARCore Cloud Anchor; the same disclosure requirement as `CloudAnchorNode.host` applies (feature points uploaded to Google).

- **Production transport — `NearbyCollaborativeTransport`** (`io.github.sceneview.ar.collaborative`). A real peer-to-peer `CollaborativeTransport` backed by Google's Nearby Connections API — offline, same-room, no backend, no API keys. Uses the `P2P_CLUSTER` strategy (every device advertises *and* discovers, so N peers form one mesh) and frames messages as the same JSON-lines wire format. `LoopbackCollaborativeTransport` stays the unit-test / single-device transport; this is the cross-device one. Play Services Nearby is a `compileOnly` dependency of `arsceneview` (same pattern as `androidx.xr.arcore`) — an app that uses this class adds `implementation("com.google.android.gms:play-services-nearby:19.5.1")` itself, and must request the nearby-device runtime permissions (`NearbyCollaborativeTransport.REQUIRED_PERMISSIONS_API_31_PLUS` / `REQUIRED_PERMISSIONS_PRE_API_31`) before `start()`.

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
Read once by `TrackableNode`: `visibleTrackingStates`.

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
Read once by `PlaneNode`: `visibleTrackingStates`.

`rememberDetectedPlanes` re-reads `session.getAllTrackables(Plane::class.java)` each Compose frame (`withFrameNanos`, main thread), filters to `TrackingState.TRACKING`, and fires the three callbacks on every change. A plane subsumed into a larger coplanar one (`Plane.subsumedBy`) naturally surfaces through `onRemoved`.

```kotlin
var arSession by remember { mutableStateOf<Session?>(null) }
var detectedCount by remember { mutableStateOf(0) }
ARSceneView(onSessionCreated = { arSession = it }) {
    val planes by rememberDetectedPlanes(
        session = arSession,
        onAdded = { added -> detectedCount += added.size }
    )
    planes.forEach { plane ->
        PlaneNode(plane = plane) {
            CubeNode(size = Size(0.08f), color = Color.Cyan)
        }
    }
}
```

`PlaneNode` exposes `type` (`Plane.Type`), `extentX`, `extentZ`. Its visibility also requires
`subsumedBy == null`, even if ARCore has not changed its tracking state yet; setting
`isVisible = true` cannot resurrect a subsumed plane. Demo: `samples/android-demo/.../ARPlaneNodeDemo.kt`.

### `Frame.hasUpdatedTrackable` — did ARCore refine *this* trackable this frame?

```kotlin notest listing: an inline function with a reified type cannot be stubbed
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
var arSession by remember { mutableStateOf<Session?>(null) }
ARSceneView(
    geospatialMode = Config.GeospatialMode.ENABLED,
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

Requires `Config.GeospatialMode.ENABLED`, the ARCore Cloud API key + `ACCESS_FINE_LOCATION` permission documented in "ARCore API key". `rememberCameraGeospatialPose` returns `null` until ARCore acquires a GPS lock (the EarthState transitions to `ENABLED` *and* `Earth.trackingState` reaches `TRACKING`); `rememberEarthState` surfaces every error code so the UI can show the right "missing Cloud key" / "out of quota" / "APK too old" message rather than a generic spinner.

### TerrainAnchorNode — Geospatial anchor pinned to ground at lat/lng

```kotlin
@Composable fun TerrainAnchorNode(
    node: TerrainAnchorNode,                 // from TerrainAnchorNode.resolve(…), never built here
    apply: TerrainAnchorNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

**Async resolve, then a composable.** Pin a node to Google's outdoor terrain at any GPS coordinate. No plane detection required — works wherever VPS / Street View has coverage. `TerrainAnchorNode.resolve(engine, session, …)` calls Google Cloud and **every call is a billed request**: start it once (never once per frame from `onSessionUpdated`), keep the returned future in remembered state, cancel it on dispose, and destroy a node that resolves after the screen was left.

```kotlin
import android.os.Handler
import android.os.Looper
import com.google.ar.core.Anchor.TerrainAnchorState
import dev.romainguy.kotlin.math.Quaternion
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
    geospatialMode = Config.GeospatialMode.ENABLED,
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
- ARCore Cloud API key (see "ARCore API key")
- `ACCESS_FINE_LOCATION` permission
- Internet connection (resolve calls Google Cloud)
- Outdoor environment with VPS / Street View coverage

100-anchor cap per session (Terrain + Rooftop combined). Demo: `samples/android-demo/.../ARGeospatialAnchorsDemo.kt` (Terrain and Rooftop, with a request generation so a late callback after "Clear" destroys its node).

### RooftopAnchorNode — Geospatial anchor pinned to a building rooftop

```kotlin
@Composable fun RooftopAnchorNode(
    node: RooftopAnchorNode,                 // from RooftopAnchorNode.resolve(…), never built here
    apply: RooftopAnchorNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Same pattern as `TerrainAnchorNode` above — resolve once, remembered future, cancel on dispose, main-thread hop, destroy a late node — but the altitude is interpreted relative to the rooftop of the building at the given lat/lng (or the terrain if no building is detected). Only the call and the types differ:

```kotlin
import android.os.Handler
import android.os.Looper
import com.google.ar.core.Anchor.RooftopAnchorState
import dev.romainguy.kotlin.math.Quaternion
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
    geospatialMode = Config.GeospatialMode.ENABLED,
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

Renders an ARCore Geospatial **Streetscape Geometry** mesh — full polygonal buildings and terrain meshes that the device's tracker reconstructs around the user. Requires `Config.GeospatialMode.ENABLED` + `Config.StreetscapeGeometryMode.ENABLED` and the same Cloud API key + location permission as `TerrainAnchorNode` (see "ARCore API key").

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
Read once by `StreetscapeGeometryNode`: `meshMaterialInstance`.

Pass `types = setOf(StreetscapeGeometry.Type.BUILDING)` to drop the (often noisy) ground terrain in dense urban scenes. Pass `minQuality = StreetscapeGeometry.Quality.BUILDING_LOD_2` to render only the higher-LOD buildings and save a frame-rate cliff on low-end devices. The filter is a no-op early-return on the composable side, so unmatched geometries never allocate Filament buffers.

`StreetscapeGeometryNode.meshNode` is `MeshNode?`: it is `null` while ARCore reports an empty mesh, and it is replaced when the geometry's vertex or index count changes. Use `meshNode?.` and style the mesh through `meshMaterialInstance` (re-applied on every rebuild), not by mutating `meshNode` (#4260).

```kotlin
var geometries by remember { mutableStateOf(emptyList<StreetscapeGeometry>()) }

ARSceneView(
    geospatialMode = Config.GeospatialMode.ENABLED,
    streetscapeGeometryMode = Config.StreetscapeGeometryMode.ENABLED,
    onSessionUpdated = { session, _ ->
        // All of them: frame.getUpdatedTrackables() has only those that changed in this frame.
        geometries = session.getAllTrackables(StreetscapeGeometry::class.java)
            .filter { it.trackingState == TrackingState.TRACKING }
    },
) {
    val building = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Cyan.copy(alpha = 0.3f))
    }
    geometries.forEach { geometry ->
        key(geometry) {
            StreetscapeGeometryNode(
                streetscapeGeometry = geometry,
                types = setOf(StreetscapeGeometry.Type.BUILDING),
                minQuality = StreetscapeGeometry.Quality.BUILDING_LOD_2,
                meshMaterialInstance = building
            )
        }
    }
}
```

Demo: the **Streetscape** mode of the `ar-geospatial-anchors` card (`samples/android-demo/.../ARSceneGeometryDemo.kt`), with its "Colour buildings & terrain" switch off. Setup guide (Cloud project + API key): `samples/android-demo/ARCORE_CLOUD_SETUP.md`.

### SceneMeshNode — classified building / terrain mesh (ARKit ARMeshAnchor parity)

A `StreetscapeGeometryNode` subclass that exposes a unified `MeshClassification` enum for every face of the underlying mesh, providing ARKit `ARMeshAnchor` parity on Android. On ARCore the label is coarse (one classification per geometry — `TERRAIN` or `BUILDING`); on ARKit it is per-face (fine-grained indoor labels). `onClassifiedFace` is Android-only: SceneViewSwift has no equivalent.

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
Read once by `SceneMeshNode`: `meshMaterialInstance`.

Use `SceneMeshNode` instead of `StreetscapeGeometryNode` when you need per-face classification for color coding, physics layer masks, or audio-zone filters. Use `onClassifiedFace` to build a per-face map at construction time (called once, not every frame):

```kotlin
// Call it inside ARSceneView { }, with the geometries collected as for StreetscapeGeometryNode.
@Composable
fun ARSceneScope.ClassifiedStreet(geometries: List<StreetscapeGeometry>) {
    val terrain = remember(materialLoader) { materialLoader.createColorInstance(Color.Green) }
    val building = remember(materialLoader) { materialLoader.createColorInstance(Color.Gray) }
    geometries.forEach { geometry ->
        key(geometry) {
            SceneMeshNode(
                streetscapeGeometry = geometry,
                meshMaterialInstance = when (geometry.type.toMeshClassification()) {
                    MeshClassification.TERRAIN -> terrain
                    MeshClassification.BUILDING -> building
                    else -> null
                }
            )
        }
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
- ARCore Cloud API key + `ACCESS_FINE_LOCATION` permission (same as the rest of the Geospatial API — see "ARCore API key").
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
    implementation("androidx.xr.arcore:arcore:1.1.0-alpha03")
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

```kotlin
import androidx.xr.arcore.Hand
import io.github.sceneview.ar.xr.XrHandNode
import io.github.sceneview.ar.xr.XrHandedness
import io.github.sceneview.ar.xr.XrPreviewApi

@XrPreviewApi
@Composable fun SceneScope.XrHandNode(
    hand: Hand,
    handedness: XrHandedness,
    onUpdated: ((trackedJointCount: Int) -> Unit)? = null,
    apply: XrHandNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Read once by `XrHandNode`: `handedness`.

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

```kotlin
import androidx.xr.arcore.Face
import io.github.sceneview.ar.xr.XrFaceNode
import io.github.sceneview.ar.xr.XrPreviewApi

@XrPreviewApi
@Composable fun SceneScope.XrFaceNode(
    face: Face,
    meshMaterialInstance: MaterialInstance? = null,
    onUpdated: ((XrFaceNode) -> Unit)? = null,
    apply: XrFaceNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```
Read once by `XrFaceNode`: `meshMaterialInstance`.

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

**Cross-platform parity:** on visionOS, hand tracking is ARKit's own `HandTrackingProvider`, not a SceneViewSwift type; on iOS, the face is `ARSceneView(faceTracking: true)`.

---

## Node Properties & Interaction

All composable node types share these properties (settable via `apply` block or the parameters):

```kotlin
// Transform
node.position = Position(x = 1f, y = 0f, z = -2f)  // meters
node.rotation = Rotation(x = 0f, y = 45f, z = 0f)   // degrees
node.scale = Scale(x = 1f, y = 1f, z = 1f)
node.quaternion = Rotation(y = 45f).toQuaternion()
node.transform = Transform(node.position, node.quaternion, node.scale)

// The same five in world space (read/write)
node.worldPosition = Position(y = 1f)   // and worldRotation, worldScale, worldQuaternion, worldTransform

// Visibility
node.isVisible = true       // also hides all children when false

// Interaction
node.isTouchable = true
node.isEditable = true      // pinch to scale, two-finger twist to rotate
node.isPositionEditable = false   // true adds the drag, over the surface of the parent node
node.isRotationEditable = true    // requires isEditable = true
node.isScaleEditable = true       // requires isEditable = true
node.editableScaleRange = 0.1f..10.0f
node.scaleGestureSensitivity = 1f   // the default: the node keeps its size between the fingers

// Smooth transform
node.isSmoothTransformEnabled = false
node.smoothTransformSpeed = 5.0f

// Hit testing
node.isHittable = true

// Naming
node.name = "myNode"

// Orientation
node.lookAt(targetWorldPosition = Position(y = 1f))
node.lookTowards(lookDirection = Direction(x = 1f))

// Animation utilities (on any Node): each returns an ObjectAnimator to start
node.animatePositions(node.position, Position(y = 1f)).setDuration(600).start()
node.animateRotations(node.rotation, Rotation(y = 180f)).setDuration(600).start()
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
PlaneNode(size = Size(x = 4f, z = 4f)) {    // a floor: the drag slides on the parent's surface
    ModelNode(
        modelInstance = modelInstance,
        scaleToUnits = 0.5f,
        isEditable = true,              // master switch: pinch and twist
        apply = {
            // Each of the three ALSO requires isEditable = true to take effect.
            isPositionEditable = true   // one-finger drag, off by default
            isRotationEditable = true   // two-finger twist rotates the node
            isScaleEditable = true      // pinch scales the node
            editableScaleRange = 0.1f..10.0f   // clamp pinch-to-scale (default 0.1..10)
            scaleGestureSensitivity = 1f       // default: follows the fingers; 0.5 less, 2 more, 0 not
        }
    )
}
```

Key facts an AI codegen pass must get right:

- `isEditable = false` (the default) makes the node a pure observed object — all three
  per-axis gestures are blocked regardless of the sub-flags.
- The three sub-flags (`isPositionEditable` / `isRotationEditable` / `isScaleEditable`)
  are gated: their getter returns `isEditable && field`, so setting `isRotationEditable
  = true` while `isEditable = false` still yields `false`. Default sub-flag values:
  position `false`, rotation `true`, scale `true`.
- **A drag needs a surface: the collision shape of the node's parent** (`PlaneNode`, `CubeNode`…).
  It puts the node's origin under the finger. At the root of `SceneView { }` a node with
  `isPositionEditable = true` takes the drag and does not move.
- In AR the `AnchorNode` takes the drag and follows the detected planes:
  `AnchorNode(anchor, apply = { isEditable = true }) { ModelNode(…) }`. Leave `isPositionEditable`
  off on the model inside it, or the drag stops there. The node goes up on a table and comes down
  again; next to the table, where there is nothing to stand on, it waits. For another rule, set
  `moveHitTest = { frame, event -> … }` in the same `apply`; `null` leaves the node where it is.
- A pinch keeps the node's size between the fingers: twice as far apart, twice as large, at any touch
  rate (since 4.85), counted from where Android recognizes the pinch. Leave `scaleGestureSensitivity`
  at `1`; it is a power of the fingers' ratio, and `0f` turns the pinch off. Past `editableScaleRange`
  the node waits until the fingers are back.
- SceneView writes the scale of an editable node, also when the finger is on a node inside it. Write no
  scale then in the `onScale` of `rememberOnGestureListener`: every step would count twice. To size it
  yourself, answer `false` on the editable node:
  `node.onScale = { _, _, factor -> node.scale *= factor; false }`. Only when neither the touched node
  nor any node above it is editable, write `node.scale *= detector.scaleFactor`: since 4.85 the factor
  is the step since the previous call, so never `startScale * detector.scaleFactor`.
- When a touch lands on an editable node, or on a node inside it, the camera orbit/pan/zoom manipulator is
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
focus, so the touch edits the object instead of the camera — in the same scene, next to the
camera it competes with for the gesture — and the SDK's on-model affordances are drawn over it.

### On-model gesture feedback (opt-in)

Nothing is drawn on an editable node unless the app asks for it. Two layers:

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val view = rememberView(engine)          // hoist it and pass the SAME view to the scene
var chair by remember { mutableStateOf<ModelNode?>(null) }

Box {
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        view = view,
    ) {
        rememberModelInstance(modelLoader, "models/chair.glb")?.let {
            ModelNode(modelInstance = it, isEditable = true, apply = { chair = this })
        }
    }
    chair?.let { node ->
        NodeEditingOverlay(
            state = rememberNodeEditingFeedback(node),
            view = view,
            modifier = Modifier.matchParentSize(),
            selected = true,             // keeps a ring at the base between two gestures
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
- Register the feedback on the node the gestures actually **edit**. In
  `AnchorNode(…, apply = { isEditable = true }) { ModelNode(…, isEditable = true) }` the anchor
  moves while the model turns and grows: call `rememberNodeEditingFeedback` once for each.
- A two-finger twist turns the edited node around its **local +Y**. From 4.86, the ring
  and sweep follow its XZ plane in perspective. For a picture on a wall, point the
  editable pivot's +Y out of the wall and orient the picture inside it. Pass
  `colors = NodeEditingOverlayColors(accent = …)` to change the blue. The thin edge
  adjusts to the tint so the ring stays visible over the camera image.
- `yawDegrees` comes from an `atan2` extraction, not `node.rotation.y` — the Euler
  decomposition saturates at ±90° on the Y axis.
- `scaleLimit` is non-null exactly while `editableScaleRange` is rejecting updates. That
  range is a window on **absolute** local scale, so a model placed with `scaleToUnits`
  can start outside it and ignore every pinch too small to bring it in — see `NodeScaleEdit`.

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
All three overloads return `null` until the first success and log failures. The first model can appear while its textures load, even if the scene has already drawn empty frames. If a running 3D or AR scene already shows a model when loading starts, `ModelNode(path)` and `rememberModelInstance` wait for textures. Outside a scene, `rememberModelInstance` checks the views that share its loader. Changing the path keeps the previous model visible. Android `SceneViewer` also keeps the previous model when you change `ModelSource`. After 10 seconds without upload progress, the new model appears with the textures it has.

`ModelNode(instance)` attaches immediately. If you supply the instance yourself, its textures may still be loading. Use `ModelLoader.awaitModelInstance` before swapping instances to wait for textures.

**Changing the model.** Pass the selected path to one `rememberModelInstance(modelLoader, selectedPath)` call. Keep the scene, camera and loader in composition. A `key(selectedPath)` around the call would dispose the model at the tap. The last successful instance stays visible during a load and after a failure, even across asset and URL changes. Frame the returned instance using its own bounds. For per-pick progress, errors and retry, see the Android demo's [ModelSwitch.kt](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/common/ModelSwitch.kt). It keeps the requested path separate from the model being drawn and waits for textures.

**Ownership.** Each load allocates a fresh model. During a swap, budget for both models' buffers, materials and textures. The composable releases the previous model two frames after a successful swap and releases its models on disposal. Never save a replaced instance. For manual ownership use `modelLoader.awaitModelInstance(path)` and `modelLoader.destroyModel(instance.model)`.

On Android, the `fileLocation` overload downloads HTTP(S) URLs with `HttpURLConnection` on `Dispatchers.IO`. For a custom client, set `io.github.sceneview.utils.FileLoader.httpFetcher` to a `FileLoader.HttpFetcher { url, onProgress -> … }` that returns a `ByteArray` or throws on failure. It runs only on cache misses. Report progress with `onProgress?.invoke(fraction)` when the size is known.

Load a remote model with the default client like this:
```kotlin
val model = rememberModelInstance(modelLoader, "https://example.com/model.glb")
```
A positional string resolves to the `assetFileLocation` overload; any location with a scheme (`https://`, `file://`, `content://`) is forwarded to `fileLocation`, so this call loads the URL either way, with the `INTERNET` permission `sceneview` declares.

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
This call owns one request. A location change destroys its model and goes back to `Loading`. Leaving composition also destroys its model.

### ModelLoader (imperative)
```kotlin
class ModelLoader(engine: Engine, context: Context, ...) {   // from rememberModelLoader(engine)
    // GLB, GLTF, THREE_MF, STL, OBJ, PLY_MESH (io.github.sceneview.core.model.ModelFormat)
    val supportedFormats: Set<ModelFormat>

    // Android 4.84. Default true: see "Swapping models without a freeze" below.
    var compileShadersAhead: Boolean

    // Android 4.86. Reads the file off the main thread each time. Model-space bounds with all
    // clips applied at time zero in file order, including morphs and skinning. Null for no
    // animation, unreadable geometry (Draco, meshopt, data URI), or a model over budget.
    suspend fun firstFrameBounds(fileLocation: String): Aabb?

    // Every create*/load* below also has an overload taking `unit: ModelUnit?` right after the
    // location/buffer (e.g. `loadModelInstance(fileLocation, unit)`), for unitless STL/OBJ/PLY.
    // Any other input (STEP, FBX, USDZ, Gaussian PLY/SPZ/SPLAT, bytes and extension unrecognised) is
    // refused before any native call: create* and awaitModelInstance throw UnsupportedModelFormat,
    // load* and *Async log it and return null (an empty list for the instanced loads).

    // `...` below is `resourceResolver`, which finds the .bin and the images of a .gltf; the default
    // looks next to the model. create*: (resourceFileName: String) -> Buffer?. load*: (String) -> String.

    // Synchronous — MUST be called on main thread
    fun createModelInstance(assetFileLocation: String, ...): ModelInstance
    fun createModelInstance(buffer: Buffer, ...): ModelInstance
    fun createModelInstance(@RawRes rawResId: Int, ...): ModelInstance
    fun createModelInstance(file: File, ...): ModelInstance
    // `count` instances that share one model, one per ModelNode
    fun createInstancedModel(assetFileLocation: String, count: Int, ...): List<ModelInstance>

    // releaseSourceData (default true): frees the raw buffer after Filament parses the model.
    // Set to false only when you need to re-instantiate the same model multiple times.
    fun createModel(assetFileLocation: String, releaseSourceData: Boolean = true, ...): Model
    fun createModel(buffer: Buffer, releaseSourceData: Boolean = true, ...): Model
    fun createModel(@RawRes rawResId: Int, releaseSourceData: Boolean = true, ...): Model
    fun createModel(file: File, releaseSourceData: Boolean = true, ...): Model

    // Safe from any thread. Failed reads (including denied permissions) are logged.
    // loadModel and loadModelInstance return null. loadInstancedModel returns an empty list.
    suspend fun loadModel(fileLocation: String, ...): Model?
    fun loadModelAsync(fileLocation: String, ..., onResult: (Model?) -> Unit): Job      // never throws: onResult(null)
    suspend fun loadModelInstance(fileLocation: String, ...): ModelInstance?
    fun loadModelInstanceAsync(fileLocation: String, ..., onResult: (ModelInstance?) -> Unit): Job
    // An empty list also means Filament could not parse the model.
    suspend fun loadInstancedModel(fileLocation: String, count: Int, ...): List<ModelInstance>
    fun loadInstancedModelAsync(fileLocation: String, count: Int, ..., onResult: (List<ModelInstance>) -> Unit): Job

    // Waits for textures (or 10 s without progress). Rethrows the main file's read exception
    // (IOException, SecurityException, Resources.NotFoundException). A missing external .bin
    // gives IllegalArgumentException without the read exception. Missing textures are skipped.
    // In Compose, see ModelLoadState.Failed.error.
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

**Swapping models without a freeze (Android, from 4.84):** the first time a kind of material is drawn,
the driver has to build its shaders. `modelLoader.compileShadersAhead` chooses who waits, for a model
asked for while its scene is already on screen:

| | `true` (default) | `false` |
|---|---|---|
| The picture | keeps drawing, with some dropped frames; longest freeze 0.08 to 0.18 s, 0.33 s at worst | freezes for 0.23 to 0.53 s, 0.88 s at worst |
| The new model, complete with its textures | 0.84 to 2.07 s after the request | 0.64 to 1.22 s: 0.2 to 0.85 s sooner |

Medians per phone on four Samsung phones (A51, A70, Note10 Lite, S20 Ultra), five models, 4.85, **debug build**: compare the
two columns, do not expect these durations in a release app. Keep the default when something on screen
must not stop: the previous model, an animation, the AR camera image. Set `false` when the new model
matters more than a smooth picture, or for a GPU whose driver your crash reports name:

```kotlin
val modelLoader = rememberModelLoader(engine).apply { compileShadersAhead = false }
```

It changes nothing for a model that opens with its screen, nor for the synchronous `createModel*`
methods: their shaders are built at the first draw. The default waits 3 s at most.

**Large / AI-generated GLBs (5–60 MB, 4K textures):** in the `suspend`/`Async` loaders, file reading, WebP/3MF conversion and the `extensionsRequired` scan run off the main thread; the synchronous `createModel*` methods run that conversion and scan on the calling thread (the main one), so prefer the async loaders for such files. Either way, only Filament's `createAsset` (tens of ms for 500k triangles) runs on main, then gltfio decodes textures on its JobSystem and `updateLoad()` (called by `SceneView` every frame) finalizes them. A local file or asset is read into one array of its size (Java heap peak ≈ file size, not twice); an `http(s)` download, or a `content://` stream that does not report its length, still grows and copies its buffer, up to about twice the file size. `loadModelInstance` returns before the textures are final (`modelLoader.isLoading`, `modelLoader.progress`); `awaitModelInstance` returns after, reporting `Reading` → `Creating` → `Textures` progress on the main thread.

**Unsupported required extension:** a model whose `extensionsRequired` names an extension SceneView's Android loader cannot honour (e.g. `EXT_texture_avif`, `KHR_meshopt_compression`) is found before any Filament call: `awaitModelInstance` throws `UnsupportedGltfExtensionException`, `rememberModelLoadState` gives `Failed` and `SceneViewer` reports it through `onError` for `ModelSource.Asset`. `create*`, `load*`, `load*Async` and `rememberModelInstance` log a warning and load the model without what the extension carries (untextured for AVIF). Strict loads refuse models that require `KHR_materials_dispersion`, `KHR_materials_specular` or `KHR_materials_volume`, and every Android load that accepts the model strips those extensions. `KHR_materials_sheen`, `KHR_materials_ior` and `KHR_materials_transmission` are honoured, and dropped only from a material that combines them in a way Filament has no shader for (sheen with `alphaMode` `MASK` or `BLEND`, sheen with IOR, transmission with a sheen texture…); strict loads refuse the file when it requires one that is dropped. gltfpack `-mi` output requires `EXT_mesh_gpu_instancing`, which gltfio does not read: re-export without `-mi`. Re-export with PNG/JPEG/KTX2 textures or `EXT_meshopt_compression`.

**Vertex data fixed at load:** Filament aborts on an attribute whose stride is not a multiple of 4 bytes, and on more than 8 vertex attributes. SceneView fixes both before any Filament call, in every Android load. An attribute with such a stride is copied, padded to 4 bytes, when its data is in the BIN chunk of a `.glb`; otherwise the file is refused (see Failures). From `COLOR_2` on, the vertex colors that do not fit are removed: a lit mesh with UVs and a skin keeps the first two, without a skin the first four. The materials that SceneView ships read the first color only, so nothing changes on screen; a custom material that reads the others gets no data.

**Failures:** a `load*Async` that fails (missing file, a `.gltf` whose `.bin` cannot be read, unreachable URL, unparsable payload) calls `onResult(null)` (an empty list for `loadInstancedModelAsync`) on the main thread and logs a `Log.w` under the `ModelLoader` logcat tag (including read failures in `rememberModelInstance`); it never crashes the app. A missing texture (e.g. a `.gltf` image that cannot be resolved) is logged and the model loads without it; `awaitModelInstance` returns anyway, and after 10 s without texture progress returns the model as loaded, logged. The synchronous `createModel*` / `createInstancedModel` throw `IllegalArgumentException` (model destroyed, logged) when a `.bin` cannot be resolved; a texture that fails to resolve is logged and skipped. `clear()` cancels the running loads and leaves the loader reusable; only `destroy()` ends it. Before any native call, a glTF that a release build of Filament would abort on is refused the same way (`IllegalArgumentException` listing every reason, thrown by `awaitModelInstance` too; `null` from `loadModel`): an accessor, buffer view or sparse index past its buffer or at a negative offset (an external `.bin` or `data:` buffer shorter than declared included), a buffer cgltf cannot load (a `.glb` whose BIN chunk is missing or shorter than buffer 0, a `data:` buffer that is not valid base64 or holds a JSON escape, which cgltf decodes raw, an absolute `://` buffer URI), a buffer view reading a buffer cgltf leaves without data (no `uri` other than buffer 0 of a `.glb`, an empty `uri`, a percent-encoded `uri` that decodes to bytes no resource can be fed under or to the same name as another buffer `uri`, the fallback buffer of a `KHR_meshopt_compression` view, which the cgltf of Filament 1.77.3 does not parse), an index past the vertex count (when its bytes are in the `.glb` or an external `.bin`), an animation sampler whose keyframe times are in no buffer view, attributes or morph targets that disagree on their vertex count, indices that are not tightly packed unsigned integers, a vertex attribute whose stride is not a multiple of 4 bytes and that cannot be copied (its data is in an external or `data:` buffer, sparse, or compressed with Draco or `EXT_meshopt_compression`, or the copies would exceed twice the BIN chunk), a drawn skin over 256 joints, animated morph weights over 256 targets, a drawn texture larger than the GPU supports, a JSON too large or too deeply nested to parse. A file the check cannot read is refused as `malformed glTF: <reason>`, never thrown. A percent-encoded buffer `uri` (`my%20model.bin`) is fed to gltfio under its raw name and under the name cgltf decodes it to (unless another resource has that name: cgltf then reads that one, whose length is checked; or two buffer `uri`s decode to it, as `a%20b.bin` and `a%20%62.bin` do: neither is fed under it, and a view reading either is refused; images are fed under their raw `uri` only), so it no longer loads without geometry; the resolver receives the raw `uri`. It loads when the resolver serves the decoded name (`file://` and `http(s)` loads, or a custom resolver); the asset and `File` resolvers open the literal encoded name, and fail when no file has it: `IllegalArgumentException` from `createModel*`, `null` from `loadModel`. A `uri` that decodes to bytes no resource can be fed under (not UTF-8, a NUL, a character outside the BMP) is refused when a buffer view reads it. A sampler whose output count does not match its keyframes is not refused: gltfio's `Animator` checks it in every build and leaves the model's animations off. Unused skins, images and fallback images are not counted. Each embedded `data:` URI is cut to its first 64 KiB before the JSON is parsed, so the check costs a few hundred KiB of heap whatever the size of the embedded data. Not covered: indices, sparse indices and images stored in a `data:` buffer, `EXT_meshopt_compression` buffer views, a `data:` URI whose header escapes its comma, a buffer `uri` containing a JSON escape (`\uXXXX`, `\/`), which is checked on its unescaped form while cgltf sees the raw string, an `EXT_meshopt_compression` fallback buffer whose `uri` is empty or cannot be fed, a raw (not percent-encoded) `uri` holding a character outside the BMP, which JNI feeds under a name cgltf does not look up, iridescence and anisotropy textures (never decoded by gltfio), a texture that fails to decode in `updateLoad()`, an accessor without a buffer view whose `count` is too large to allocate, an unused accessor with an unknown `componentType`, a sampler whose keyframe times have no buffer view when another animation fails gltfio's checks, an external buffer that cannot be read before the load, WebP image sizes. Once the `ModelLoader` or its `Engine` is destroyed, `createModel*` / `createInstancedModel` / `createInstance` throw `IllegalStateException`; `updateLoad()`, `progress`, `isLoading` and `destroyModel` make no native call. Off the main thread, `progress` and `isLoading` return the last value read on it.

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
The Android demo is an “Open with” target for `.3mf`, `.glb`, `.gltf`, `.stl`, `.obj`, `.ply`,
`.spz` and `.splat`. Gaussian PLY, SPZ and SPLAT open in Photographic 3D. A PLY mesh opens in
the model viewer.

### MaterialLoader
```kotlin
class MaterialLoader(engine: Engine, context: Context, ...) {   // from rememberMaterialLoader(engine)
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
class EnvironmentLoader(engine: Engine, context: Context, ...) {   // from rememberEnvironmentLoader(engine)
    // HDR environment — MUST be called on main thread
    fun createHDREnvironment(
        assetFileLocation: String,
        indirectLightSpecularFilter: Boolean = true,
        // v4.3.0 (#1124): override the v4.1.0-balanced 10k IBL default (#1075)
        // without copying the buffer-loading boilerplate.
        indirectLightApply: IndirectLight.Builder.() -> Unit = {},
        textureOptions: HDRLoader.Options = HDRLoader.Options(),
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

**A file that is not in the assets closes the app.** `createHDREnvironment("environments/x.hdr")` and
`createKTX1Environment` throw `FileNotFoundException` then: the `?: createEnvironment(environmentLoader)`
often written after the first one only covers a file that cannot be decoded. In a composable, use
`rememberHDREnvironment`, which logs both cases, returns `null` and decodes off the main thread:

```kotlin
val studioLight = rememberEnvironment(environmentLoader) // built in, no file
val hdr = rememberHDREnvironment(environmentLoader, "environments/studio_2k.hdr")
SceneView(environmentLoader = environmentLoader, environment = hdr ?: studioLight)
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

**Ownership on key change:** the keyed async loaders destroy the **previously produced** object automatically. `rememberHDREnvironment`, `rememberKTXEnvironment` and `rememberEquirectEnvironment` retain that previous environment while its replacement loads, then publish the complete skybox + indirect-light pair together and destroy the replaced resources; rapid changes cancel or discard superseded results, so the latest request wins without a black frame. They return `null` only during the first load (or if that initial load fails); a failed replacement keeps the current environment. `rememberModelInstance` also keeps the last successful model. Keep the scene and loader in composition across picks. Never keep a reference to a swapped-out `ModelInstance`/`Environment`; re-read the helper's return value instead. For objects you manage yourself, use the imperative loaders (`loadModelInstanceAsync`, `createHDREnvironment`) and call `destroyModel`/`destroyEnvironment` when done. `destroyModel` is safe at any point of a load, including while the textures are still decoding: it cancels that model's pending texture load first, so no app-side `resourceLoader.asyncCancelLoad()` is needed.

### Ordinary 360° panoramas (Android, v4.83+)

`rememberEquirectEnvironment`, `loadEquirectEnvironment` and `ShadowGround` do not exist in 4.82.x and earlier.
`rememberEnvironment(environmentLoader, url)` and `loadEnvironment(url)` do not exist in 4.83.x and earlier.

The shortest form (v4.84+): one line for the sky and the light, one for the ground shadow.

```kotlin
SceneView(environment = rememberEnvironment(environmentLoader, "environments/street.jpg")) {
    ShadowGround()
    // your model
}
```

`rememberEnvironment(environmentLoader, url)` reads a 360° JPEG, PNG or WebP, or a Radiance `.hdr`
(the content of the file decides, not its name). It never returns null: the default neutral
environment lights the scene until the file is loaded, and stays if it cannot be read.

Use a JPEG, PNG or WebP equirectangular image as the sky and image-based lighting.
The image must cover the full sphere, twice as wide as high (within 5 %). A partial or
cylindrical phone panorama returns null and logs its size: pad it to 2:1 first.
The loader prepares cubemaps off Main, with sky faces up to 1024 pixels. The image centre is at +Z, behind the default camera, the way a `.hdr` of the same panorama lies (in 4.83 a photo was turned half a turn from its HDR, centre at -Z: turn the camera or the scene half a turn to keep a 4.83 view). The sky compensates
for the default camera exposure and PBR Neutral tone mapper, limiting clipped
highlights to avoid bloom. Lighting uses a smaller prefiltered cubemap. The directional
light is an estimate, at most 110,000 lux (20,000 in 4.83): it comes from the strongest source of
the photo, raised to at least 15° above the horizon. A source the photo burnt to white was brighter
than the photo can say: it is given the light the ground of the photo received and its visible sky
did not send (v4.84+), so a sunny photo gives a strong sun and an overcast one does not. A ground
brighter than 15 % in the photo counts as a pale ground (snow, sand, white tiles), not as a stronger
sun, and lamps of the same strength share what the floor received. A sun in a
wide glow is found at its burnt core, and a burnt sun overhead shines straight down. When the
source is wide without a burnt core, or below the horizon (a lit floor, a window, a table lamp
seen from above), a weaker one is never used instead: a weak overhead light gives soft grounding
shadows. Pass your own `mainLightNode` when you know the real one.
The GPU prefilter may take 100–200 ms or longer depending on hardware.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.math.Position

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun PanoramaModel() {
    val engine = rememberEngine()
    val loader = rememberEnvironmentLoader(engine)
    val panorama = rememberEnvironment(loader, "environments/panorama.jpg")
    SceneView(engine = engine, environmentLoader = loader, environment = panorama) {
        ShadowGround()
        rememberModelInstance(modelLoader, "models/model.glb")?.let { model ->
            ModelNode(modelInstance = model, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        }
    }
}
```

The same helper accepts HTTPS, file and content URIs. In 4.83, use
`rememberEquirectEnvironment(loader, url) ?: rememberEnvironment(loader)` instead (import
`io.github.sceneview.environment.rememberEquirectEnvironment`): it returns null during the
initial load or on initial failure. For imperative code use the suspend
`EnvironmentLoader.loadEnvironment(url)` (v4.84+, a photo or an HDR),
`EnvironmentLoader.loadEquirectEnvironment(url)` or
`loadEquirectEnvironment(bitmap)` / `loadEquirectEnvironment(buffer: ByteBuffer)`.
Read `environment.panoramaLight` for the estimated ray direction, linear RGB and
lux, or null when no dominant source was detected. SceneView automatically uses
this estimate for its default main light and omits the default fill light for panoramas.
Omit both light parameters to get this automatic behaviour.
Keep the default camera exposure for matching midtones and colours. Clipped whites
are compressed to keep bloom from spilling onto the model.

`ShadowGround` is an invisible horizontal ground that only shows the shadows cast on it:

```kotlin
@ExperimentalSceneViewApi
@Composable fun ShadowGround(
    size: Size? = null,           // fit the shadow casters, or fix XZ in metres
    position: Position? = null,   // follow the bottom, or pin the local center
    shadowIntensity: Float = 0.6f // 0..1
)
```

From 4.88, `ShadowGround()` follows the lowest visible caster in its group and fades out
near the edges. Use `position = Position(0f)` for a jumping model. A fixed `size` skips fitting
and defaults to the origin. Alone in its group it follows the whole scene. It lies right on a visible
floor at the same height without flicker. Pass `SceneStage(groundShadow = false)` to avoid a second shadow.
It also works with ordinary HDR environments. Models must cast shadows. The ground is excluded
from automatic framing. In ARSceneView use `ShadowReceiverPlane(plane = plane)` instead: it follows the real floor.

| Helper | Returns | Purpose |
|--------|---------|---------|
| `rememberEngine()` | `Engine` | Shared per process by default, retained at zero users; either custom creator opts into an owned engine |
| `rememberModelLoader(engine)` | `ModelLoader` | Loads glTF/GLB models |
| `rememberMaterialLoader(engine)` | `MaterialLoader` | Creates material instances |
| `rememberEnvironmentLoader(engine)` | `EnvironmentLoader` | Loads HDR/KTX environments |
| `rememberModelInstance(modelLoader, path)` | `ModelInstance?` | Async model load — null until the first success |
| `rememberEnvironment(environmentLoader, isOpaque)` | `Environment` | IBL + skybox environment |
| `rememberEnvironment(environmentLoader) { ... }` | `Environment` | Custom environment from lambda |
| `rememberEnvironment(environmentLoader, key = hdrPath) { ... }` | `Environment` | Pass `key` when the factory depends on a changing value (e.g. an HDR path from a slider) — the lambda is otherwise memoized once and the skybox never swaps |
| `rememberHDREnvironment(environmentLoader, "env.hdr")` | `Environment?` | `@ExperimentalSceneViewApi` — async HDR load from assets; `null` only on the initial load, then retains the current environment until a path replacement is fully ready |
| `rememberEnvironment(environmentLoader, url)` | `Environment` | v4.84+, experimental — a 360° JPEG, PNG or WebP (or a `.hdr`) as sky and lighting; the neutral environment until loaded, never null |
| `rememberEquirectEnvironment(environmentLoader, url)` | `Environment?` | v4.83, experimental, deprecated in v4.84: use `rememberEnvironment(environmentLoader, url)` — ordinary 360° sky and lighting, retains previous environment while loading |
| `rememberKTXEnvironment(environmentLoader, iblAssetFile, skyboxAssetFile)` | `Environment?` | `@ExperimentalSceneViewApi` — async pre-filtered KTX1 IBL/skybox load; retains the current environment until both replacement resources are ready |
| `rememberCameraNode(engine) { ... }` | `CameraNode` | Custom camera; the block runs once, when the node is created |
| `rememberMainLightNode(engine) { ... }` | `LightNode` | Primary directional light (key) with apply block — shadows ON by default; apply block is reactive (re-runs on recomposition, so Compose-state-driven intensity/direction/color update live) |
| `rememberFillLightNode(engine) { ... }` | `LightNode` | Directional light opposite the main light, 3,000 lux; no effect while a stronger directional light is in the scene (see LightNode); apply block is reactive (same as `rememberMainLightNode`) |
| `rememberSceneCameraState()` | `SceneCameraState` | Android 4.86+. Pass as `cameraState` to `SceneView`. Call `recenter()` to glide home with the current content and viewport on a stage or to the configured orbit without one. |
| `rememberCameraManipulator(orbitRadius, targetPosition?, inertia?, key?)` | `CameraGestureDetector.CameraManipulator` | Orbit/pan/zoom camera controller, distance-first (recommended): the camera starts `orbitRadius` meters from the target along the default 3/4 viewing angle — `orbitRadius = 2.78f` is the stock framing. Keyed on `orbitRadius`, `targetPosition` and `key`: a new value rebuilds the manipulator and `SceneView` glides the camera there (~0.6 s) instead of cutting — derive the radius once, don't animate it. From 4.86, use `cameraState.recenter()` to return without rebuilding the manipulator. Before 4.86, change `key` to rebuild it. Optional `inertia` (default `Inertia.Default`; `Inertia.None` = no coast). See "Camera" |
| `rememberCameraManipulator(orbitHomePosition?, targetPosition?, inertia?, key?)` | `CameraGestureDetector.CameraManipulator` | Same, with an explicit eye position. `orbitHomePosition` is the camera's **absolute** eye position, never an offset from `targetPosition`; under the default `autoCenterContent = true` the subject is framed from `\|orbitHomePosition\|` — see "Camera". Keyed on `orbitHomePosition`, `targetPosition` (by value) and `key`, like the `orbitRadius` overload; never pass a live value such as `cameraNode.worldPosition`. `creator` is not a key — change `key` to apply a new one. Name kept as-is (not `eyePosition`) to stay binary-compatible on major version 4 |
| `rememberOnGestureListener(...)` | `OnGestureListener` | Gesture callbacks for tap/drag/pinch |
| `rememberViewNodeManager()` | `ViewNode.WindowManager` | Optional window override for ViewNode from 4.87 |
| `rememberSceneRecorder()` | `SceneRecorder` | Photo (PixelCopy, JPEG/PNG) and MP4 video (1080p30, optional mic, time limit, watermark) of the rendered scene — pass `recorder.surfaceMirrorer` to the scene (see "Capture the scene") |
| `rememberInfiniteTransition().animatePosition(initialValue, targetValue, animationSpec)` | `State<Position>` | Compose animation of a vector, `import io.github.sceneview.animation.Transition.animatePosition`; also `animateRotation`, `animateScale`, `animateQuaternion`, `animateFloat3`, and all five on `updateTransition(…)` |
| `rememberSurfaceMirrorer()` | `SurfaceMirrorer` | Lower level: mirror frames to your own encoder surface, no MediaProjection (see "Capture the scene") |
| `rememberView(engine)` | `View` | Filament view (one per viewport), PBR Neutral tone mapper; disposal frees the view and the `ColorGrading` it built, never one you set (#5232) |
| `rememberARView(engine)` | `View` | AR-tuned view (Filmic with luminance scaling, paired with the camera materials' inverse, #1434, #5435); disposal frees it like `rememberView` |
| `rememberRenderer(engine)` | `Renderer` | Filament renderer (one per window) |
| `rememberScene(engine)` | `Scene` | Filament scene graph |
| `rememberCollisionSystem(view)` | `CollisionSystem` | Hit-testing system |
| `rememberNode(engine) { ... }` | `Node` | Generic node with apply block |
| `rememberMediaPlayer(fileLocation, isLooping = true, autoPlay = true)` | `MediaPlayerState` | `@ExperimentalSceneViewApi`. Auto-lifecycle video player, prepared off the main thread: `Preparing`, then `Ready(player)` or `Failed(cause)` |
| `rememberModelSnapshot(engine, maxCacheBytes?, modelLoader?)` | `ModelSnapshot` | `@ExperimentalSceneViewApi`. Off-screen thumbnail renderer: one queue, one cache, destroyed on disposal. Share one per screen; pass the scene's `modelLoader` when there is one (see "Render a model thumbnail to a Bitmap") |
| `rememberModelThumbnail(snapshot, fileLocation, size, options?)` | `ModelThumbnailState` | `@ExperimentalSceneViewApi`. A GLB's thumbnail on a transparent background: `Loading`, then `Ready(bitmap: ImageBitmap)` or `Failed(reason: String)`; `bitmapOrNull()` for the image alone |

**AR-specific helpers** (from `arsceneview` module):

| Helper | Returns | Purpose |
|--------|---------|---------|
| `rememberARCameraNode(engine)` | `ARCameraNode` | AR camera (pose **and projection** updated by ARCore each frame) |
| `rememberARCameraStream(materialLoader)` | `ARCameraStream` | Camera feed background texture |
| `rememberAREnvironment(engine)` | `Environment` | No-skybox environment for AR |

**SceneView 2.x compatibility only (#5216):** `rememberNodes { … }`, `Scene(childNodes = …)` and `ARScene(childNodes = …)` exist as deprecated shims so that 2.x code still compiles, with a deprecation warning that names the 4.x form. Never write them: 2.x code may still compile, with deprecation warnings, but always write the 4.x form — nodes declared in the `SceneView { }` / `ARSceneView { }` block.

**Calls AI assistants commonly generate (#5633):** `ModelNode.stopAnimation()` with no argument and `createKTX1Environment(iblFileLocation = …, skyboxFileLocation = …)` were never part of a published SceneView API. `ModelNode.stopAnimation()` is now a deprecated member and needs no import. The KTX1 call remains a deprecated extension, reachable through the import the IDE offers (`import io.github.sceneview.createKTX1Environment`). Never write them: write `playingAnimations.clear()` (or `stopAnimation(index)` / `stopAnimation(name)`) and `createKTX1Environment(iblAssetFile = …, skyboxAssetFile = …)`.

For shapes, write `SphereNode(color = Color.Red)` from 4.88. `rememberMaterialInstance` is a demo helper.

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

// A new radius, eye, target or key rebuilds the manipulator. SceneView glides to its pose.
// From 4.88, a drag or pinch restarts at the fingers and the old orbit stops coasting.
// To return to the same orbit without rebuilding it, see "Recenter the camera" below.

// Custom camera position
SceneView(cameraNode = rememberCameraNode(engine) {
    position = Position(x = 0f, y = 2f, z = 5f)
    lookAt(Position(0f, 0f, 0f))
})

// Two views. A drag turns the camera on screen, and each one keeps its own orbit (from 4.88).
// Remember both, outside of any `if`. Two scenes on screen need a camera each.
val front = rememberCameraNode(engine)
val high = rememberCameraNode(engine) { position = Position(y = 3f, z = 2f) }
var fromAbove by remember { mutableStateOf(false) }
SceneView(cameraNode = if (fromAbove) high else front)
// A `cameraManipulator` that you pass moves whichever camera is on screen: pass one per camera, and
// `remember(cameraNode) { … }` one that holds a camera, as FovZoomCameraManipulator does.
// `cameraManipulator = null`, with `autoFitContent` left to false, leaves the camera where you placed
// it, or where your code or a glTF animation moves it.

// Main light shortcut (apply block is LightNode.() -> Unit). The default is 10,000 lux
SceneView(mainLightNode = rememberMainLightNode(engine) { intensity = 30_000f })

// Lift the shadow side with a point light: a second directional light has no effect
SceneView(mainLightNode = rememberMainLightNode(engine) { intensity = 30_000f }) {
    LightNode(
        type = LightManager.Type.POINT,
        intensity = 200_000f,
        position = Position(-2f, 1f, 1f),
        apply = { falloff(6f) } // without it, the light reaches 1 m
    )
}
```

### Recenter the camera (Android, from 4.86)

Use `camera.recenter()` after an orbit, pan or pinch. The button and double tap below do the
same thing. Omit `onGestureListener` to keep the default double-tap toggle between close-up and home.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberOnGestureListener
import io.github.sceneview.rememberSceneCameraState

@Composable
fun RecenterableModel() {
    val camera = rememberSceneCameraState()
    Box(Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            stage = SceneStage.Studio,
            cameraState = camera,
            onGestureListener = rememberOnGestureListener(onDoubleTap = { _, _ -> camera.recenter() }),
        ) {
            rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/ToyCar.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 1f)
            }
        }
        Button(onClick = camera::recenter, modifier = Modifier.align(Alignment.BottomCenter)) {
            Text("Recenter")
        }
    }
}
```

- **Studio** measures the current content and visible viewport again, including padding. The
  camera glides to the same three-quarter angle. The nodes, animations and orbit stay alive.
  If there is nothing to measure yet, the first content appears in its initial framing
  without a glide.
- **Without stage framing**, the default orbit and `cameraManipulator = rememberCameraManipulator(orbitRadius = 4.5f)`
  return to their configured eye and target. `DefaultCameraManipulator.resetHome()` makes the
  current pose the new home. It leaves the camera where it is.
- Call `camera.recenter()` on the main thread. The default orbit honors disabled system
  animations. Repeating the request leaves a glide to the same destination on course.
  A drag or pinch interrupts it, even if the finger was already down when the return started.
- Use one `rememberSceneCameraState()` per `SceneView`. Sharing logs a warning. The last view
  attached receives requests while both are present. Either view can leave and the other keeps
  working. A detached state, `cameraManipulator = null` or a camera that cannot handle the
  request logs a hint once under the `SceneView` tag.
- **Custom cameras** can override `fun recenter(): Boolean` on
  `io.github.sceneview.gesture.CameraGestureDetector.CameraManipulator`. The default returns
  `false`. Return `true` when handled, including when already home. The state wakes on-demand
  rendering for a handled request. For a glide, advance it in `update(deltaTime)` and keep
  `isFrameActive` true until it ends. `CinematicCameraManipulator` interrupts playback and
  delegates to its inner camera. `FovZoomCameraManipulator` stops lens inertia and delegates
  the orbit return, keeping the selected field of view.

When upgrading to 4.86, if your manipulator already defines `fun recenter()`, make it an
`override` returning `Boolean` or rename your helper. If you passed every `SceneView` argument
by position, pass the final lambda as `content = …` or as a trailing lambda. The optional
`cameraState` parameter now sits just before `content`.

### Camera gestures

**Inside an Android Compose scrollable, pager or bottom sheet:** opt in with
`SceneView(disallowParentIntercept = true)` so drags starting on either surface type stay with
the scene. It requests touch priority on `ACTION_DOWN` and releases it after `ACTION_UP` or
`ACTION_CANCEL`. The default is `false`, so an embedded viewer still lets its parent scroll.
Changes to the option apply to the next touch stream. This Android View/Compose interop option
is specific to `SceneView` (the deprecated `Scene` alias does not take it); other platforms do not
use this interception protocol.

Touches on an `isEditable = true` node go to the node instead of the camera, including the
close-up/home double-tap. Set `isEditable = false` on a display-only subject if dragging it should orbit
the camera. `disallowParentIntercept` changes parent interception, not this node/camera isolation.

One finger orbits, two fingers pan, and a pinch dollies. From v4.83, a **double-tap toggles between a
close-up and the initial framing**, restoring the home distance, pivot and orbit angles. A
**two-finger tap does nothing** by default. In 4.82.x and earlier, a double-tap zooms in x2, a
two-finger tap zooms out, and `DoubleTapPolicy`, `OrbitPitchLimit`, `resetHome()` and
`modelBoundingRadius` do not exist. The toggle animates over 450 ms with
`CubicBezier(0.22, 1.0, 0.36, 1.0)`, or jumps when system animations are disabled.
These defaults apply to `DefaultCameraManipulator`; custom manipulators own their tap response.
The camera and a consumer's `onDoubleTap` listener both see the event; picking and single taps
are unchanged.

Near home means distance within 10% of home and pivot offset within 10% of the model bounding
radius (home distance when unknown); an orbit of more than 3 degrees away also returns home. A selected close-up
returns home on the following double-tap even if it is within that tolerance. Without a hit, the
close-up keeps the pivot and uses `max(0.5 * homeDistance, modelBoundingRadius)`.
The optional `doubleTapHitTest` hook can supply a world-space pivot and uses
`max(0.5 * currentDistance, 0.45 * modelBoundingRadius)`; SceneView does not wire it automatically.
Set `modelBoundingRadius` when known. All zoom targets use the same bounds, defaulting to
0.20–6.0 times home distance. Orbit pitch defaults to 5–85 degrees above the horizon, extended
to include the home pitch;
`orbitPitchLimit = OrbitPitchLimit.FreeOrbit` allows -85–85 degrees.
Default pinch inertia uses a 0.25 s time constant; orbit and pan keep 0.35 s.
`resetHome()` makes the view on screen the new home.

Set `doubleTapPolicy = DoubleTapPolicy.ZoomByFactor` to keep the previous double-tap zoom-in
and two-finger-tap zoom-out behavior, including the 300 ms animation and the return home at the
minimum distance. `doubleTapZoomFactor` applies only to this policy.

A tap is not an orbit (#3641): one finger only starts orbiting once it is more than
`CameraGestureDetector.orbitTouchSlop` pixels from where it landed — the platform touch slop, which
`SceneView` sets from `ViewConfiguration.scaledTouchSlop`. The camera then follows all the way
past it, even when a swipe comes in a single `ACTION_MOVE`. A fingertip reports a few sub-pixel moves during any
tap; without the slop each of them called `grabBegin`, which canceled the double-tap zoom it had
just started and handed any idle camera animation over to the user on a mere touch. A custom
manipulator can therefore treat `grabBegin` as "the user is really dragging". Set the property
to `0f` on a hand-built detector to orbit from the first move.

```kotlin
// Opt out, or choose the legacy tap policy, on the default manipulator:
val manipulator = rememberCameraManipulator(orbitRadius = 3f)
(manipulator as? CameraGestureDetector.DefaultCameraManipulator)?.apply {
    isDoubleTapZoomEnabled = false          // default true
    doubleTapPolicy = DoubleTapPolicy.ZoomByFactor // v4.83+; default CloseUpAndHome
    doubleTapZoomFactor = 2f                // legacy distance ratio per tap (must be > 1)
    doubleTapZoomDurationSeconds = 0.3f     // legacy default; toggle default 0.45; 0 = jump
}
SceneView(cameraManipulator = manipulator)
```

**Orbit (Android 4.88+).** After touch slop, a drag as long as the shorter side of the view makes
about half a turn (3.24 radians), at any size or resolution. Pitch uses the same angle per pixel up to its limits.
A supplied Filament `Manipulator` keeps its own speed.

**Pinch (v4.85+).** The pinch follows the fingers on every screen: fingers spread by 1.4, orbit
camera 1.4 times closer once they stop (a pinch released in motion adds its inertia).
`pinchZoomSensitivity` on `DefaultCameraManipulator` (default `1f`) zooms
further or less for the same spread: `manipulator.pinchZoomSensitivity = 2f`. The constructor
arguments `pinchZoomSpeed` and `pinchZoomDamping` are deprecated and ignored: do not pass them.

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
```

With an ORBIT manipulator the zoom is centered on the orbit pivot, not anchored under the finger: Filament's `OrbitManipulator::scroll` moves the eye along the gaze
and ignores `x`/`y`.

### Gesture inertia

Every gesture that moves something coasts after the finger lifts, like a list fling: camera
orbit, pan and pinch-zoom, and the drag / twist / pinch of an editable node (AR objects
included). The release velocity is measured over the last 100 ms of the gesture (zero if the
finger rested 40 ms before lifting), then decays exponentially with a 0.25 s time constant for camera pinch (0.35 s for orbit, pan and node edits),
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
  assigns it verbatim (`mEye = mProps.orbitHomePosition`), as does the default camera manipulator — it is never re-based on
  `targetPosition`.
- `targetPosition` is the orbit pivot and the initial look-at point (default: the origin). It
  does **not** set the distance.
- **Omitting `orbitHomePosition` does not give you Filament's `(0, 0, 1)` default.** `SceneView`'s
  own default manipulator (the `cameraManipulator` argument left out) starts at the camera node's
  position — `(0, 0.4, 2.75)`, i.e. ≈ 2.78 m, for the default `CameraNode` — and reads it once per camera.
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

To return to the starting view from a button or double tap, see "Recenter the camera" above.
Before 4.86, change the `key` of `rememberCameraManipulator` to rebuild the orbit at its starting
pose. If a double tap changes that key, disable the manipulator's own double-tap zoom first.

### Auto-fit camera framing

From Android 4.88, `SceneStage.Studio`, other framing stages and `autoFitContent` use the
projected shape of static meshes when available. The same applies to
`CameraNode.frameToContent` and `CameraNode.fitDistanceForContent`. This works with or
without `scaleToUnits`. All visible models share a frame. A mesh without shape data
contributes its box. For a `SplatNode` with `scaleToUnits` or `centerOrigin`, the camera
uses sampled centers inside the subject box from 1,000 splats up. Pass
`fitMode = FitMode.Corners` to `SceneView` to use the scene box.

`SceneView(autoFitContent = true, cameraManipulator = null)` leaves room for a full
horizontal turn. An interactive stage keeps 85% of the padded turning distance on a
full screen and 70% when the shorter side is 160–359 dp. Below 160 dp an interactive
stage fits just the opening angle. With gestures disabled, the stage leaves room
for a full horizontal turn at every size. `ModelThumbnail` fits just the angle it shows.

The stage updates the opening view when the card crosses a size threshold, you enable
or disable camera gestures, or you set a new focal length. After you move the camera,
you keep your view until you call `camera.recenter()` or replace the entire subject.
A new subject gets its own view immediately, even during a drag. Swapping A+B for
C+B and then C+D keeps your view because each swap leaves one mesh in place.

With an orthographic projection, set the projection bounds to change the visible area.
The stage and `autoFitContent` leave that camera in place. `frameToContent` and
`frameToBounds` stand it in front of the content.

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
SceneView(autoFitContent = true, framingPadding = 0.05f, cameraManipulator = null) { /* your nodes */ }

// Manual guard for a custom frame loop (diagonal-stability gated — #1596):
val fitState = remember { SceneAutoFitState() }
SceneView(
    cameraNode = cameraNode,
    cameraManipulator = null,
    onFrame = { fitState.maybeFit(cameraNode, modelNode) },
) { /* modelNode */ }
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

- **Draw or drag at a fixed depth (Android 4.88).** Import `io.github.sceneview.utils.screenToPlane`.
  `fun View.screenToPlane(xPx: Float, yPx: Float, through: Position): Position?`
  projects a touch in the scene's Filament view onto a camera-facing plane. Pass
  `through = node.worldPosition` for a node's depth or `through = Position()` for a centered 3D sketch.
  In AR use `through = cameraNode.worldPosition + cameraNode.forwardDirection * 0.35f` to draw
  35 cm ahead of the phone. A miss or an unready view returns `null`. For real surfaces use `frame.hitTest`.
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
- **An embedded glTF camera keeps its projection across padding and resize from 4.88.**
  Set `focalLength` in millimeters or call `setProjection(fovInDegrees = …)` on the node to
  replace the lens. Read `focalLength` in meters (positive infinity for orthographic).
  Setting `near` or `far` alone keeps the framing.
- **On an app camera, padding preserves your projection.** A padding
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
or geometry in the content rules out automatic silhouette fitting. The explicit envelope API
samples rigid renderable origins beside joints. When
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
val plan = home.copy(elevationDegrees = 84f)           // same room, seen as a floor plan
val kitchen = home.copy(target = Position(5f, 0.8f, 0f))   // another subject
val eye = home.eye                                     // derived; CameraShot.lookingAt(eye, target) inverts it
val model = rememberModelInstance(modelLoader, "models/apartment.glb")

// One animator owns the camera. Wrap any gesture manipulator with it: while a move plays the
// camera is the animator's; the first touch interrupts and the gesture takes over without a cut.
val animator = remember { CameraAnimator(initial = home) }
SceneView(
    cameraManipulator = rememberCinematicCameraManipulator(animator, inner = rememberCameraManipulator(orbitRadius = 4f)),
) {
    model?.let { ModelNode(modelInstance = it) }
}

// The entrance, once the model is there: high, wide, 75° round, cranes onto home in 2.8 s.
LaunchedEffect(model) { if (model != null) animator.play(CameraPath.reveal(home)) }
Button(onClick = { animator.flyTo(plan) }) { Text("Plan") }          // 700 ms, ease-expressive, no cut
Button(onClick = { animator.flyTo(kitchen) }) { Text("Kitchen") }    // pulls back at mid-flight (fly-over), lands exactly
Button(onClick = { animator.play(CameraPath.tour(home)) }) { Text("Tour") }   // one slow lap, 18 s, loops seamlessly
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

**Camera paths (Android, 4.88).** Pass `cameraPath = player` to `SceneView`. A paused
`seekTo` updates the picture and lets the scene sleep. While attached, even at the end, the player
owns the camera. For an intro, `cameraPath = player.takeUnless { it.isFinished }` releases the
camera and glides back to the orbit. Use one player per view. ARCore owns the AR camera.
Use `@OptIn(ExperimentalSceneViewApi::class)` for camera poses.

```kotlin
import io.github.sceneview.camera.*

val bounds = modelInstance.model.restPoseBoundingBox.toAabb()
BoxWithConstraints {
    val aspect = (maxWidth / maxHeight).toDouble()         // the 3D view's width / height
    val path = remember(bounds, aspect) {                  // remember it: a new path per composition is wasted work
        CameraPosePath.orbit(                              // one turn, framed from the subject's box and the FOV
            bounds = bounds,
            verticalFovDegrees = verticalFovDegreesForFocalLength(28.0),
            aspect = aspect,
            durationSeconds = 12f,
        )
    }
    val player = rememberCameraPathPlayer(path)  // play(), pause(), toggle(), restart(), speed, loop
    SceneView(cameraPath = player, autoCenterContent = false) {
        ModelNode(modelInstance = modelInstance)
    }
    Slider(value = player.progress, onValueChange = {
        player.pause()
        player.seekTo(it * player.durationSeconds)
    })
}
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
  Compose state). Only call `advance(dt)` or `advanceFrame(nanos)` for a standalone player.
  A new `timeline` (`CameraPath` or `CameraPosePath`) keeps the playhead, wrapped or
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

**One confirmed tap, Android 4.88.** `SceneView(onTap = { hit -> … })` gives you
`io.github.sceneview.SceneTap`. `ARSceneView(onTap = { hit -> … })` gives you its subclass
`io.github.sceneview.ar.ARTap`. Both report a miss, so you can clear a selection or ask about the
camera image. The callbacks run on the main thread.

| Read | Meaning |
|---|---|
| `hit.x`, `hit.y` | Finger down in pixels from the top left of the scene |
| `hit.node` | Nearest visible, touchable node hit at finger down, or null. Set `isTouchable = false` on decorations. |
| `hit.worldPosition` | World point on that collider (usually a box), or on the AR plane, or null. For a mesh use `ModelNode(onPartTap = …)`. |
| `hit.planeHit` (AR) | ARCore hit at confirmation, only on a tracked plane within five meters and inside its polygon. Null on a node, on tracking loss or on a miss. Depth and feature points are skipped. |
| `hit.plane` (AR) | The plane of that hit. `hit.plane?.type == Plane.Type.HORIZONTAL_UPWARD_FACING` is a floor or a table. An object anchored on a wall lies along it: `planeFindingMode = Config.PlaneFindingMode.HORIZONTAL` offers no wall at all. |
| `hit.createAnchorOrNull()` (AR) | Member of `ARTap`. Call inside the callback. Returns null without a plane or if ARCore refuses. Keep the anchor, never the hit. |

`isVisible = false` on a node or any ancestor lets `onTap` reach the next visible target or
the AR plane. The older gesture listener and the node's `onSingleTapConfirmed` still receive
hidden colliders. For an invisible touch area with `onTap`, leave a plain `Node` visible and
give it a shape, e.g. `Node(apply = { collisionShape = io.github.sceneview.collision.Sphere(0.1f) })`.
It draws nothing.

Each of `onTap`, `onPlaneTap` and `onPartTap` must stay enabled from finger down to delivery.
Recomposition can update an active callback. Enabling one takes effect on the next tap.
Pausing the scene or the AR session cancels pending taps, even if it resumes right away.
Hiding or removing a tapped node before confirmation cannot turn its tap into a plane tap.

For a chair on the floor or a table, filter the type of the plane. `onPlaneTap` receives
`com.google.ar.core.HitResult` and `com.google.ar.core.Plane` only on a valid plane tap.
The ARCore hit needs the extension import. Use one placement callback per scene.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberModelInstance

@Composable
fun PlaceChairs() {
    val anchors = remember { mutableStateListOf<Anchor>() }
    ARSceneView(
        onSessionFailure = { anchors.clear() },
        onPlaneTap = { hit, plane ->
            if (plane.type == Plane.Type.HORIZONTAL_UPWARD_FACING) {
                hit.createAnchorOrNull()?.let { anchors.add(it) }
            }
        },
    ) {
        anchors.forEach { anchor ->
            key(anchor) {
                AnchorNode(anchor) {
                    rememberModelInstance(modelLoader, "models/chair.glb")?.let { ModelNode(it) }
                }
            }
        }
    }
}
```

A drag, long press, double tap, pinch or a touch consumed by a panel produces no tap.
`onSingleTapConfirmed` runs first if supplied, then `onTap`, then `onPlaneTap` with the same
plane hit. The gesture listener remains useful for other gestures, custom hit tests and earlier
versions. A raw `ACTION_UP` also ends a drag.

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

`node` is the node whose collider the finger met: for a model, its box. For the part of the model under
the finger, use `ModelNode(onPartTap = { hit -> })`, see "ModelNode".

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

## Surface Types and background

**The background is black by default**: the default environment lights the scene and draws no image.
To put a color, a gradient or the app's theme behind the model, ask for the stage: it is see-through,
grounds the model with a soft shadow and frames it from three-quarters above.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
    stage = SceneStage.Studio,
) { … }
```

To see through the scene without the shadow and the framing, pass `isOpaque = false`. Add
`surfaceType = SurfaceType.TextureSurface` if the app draws a button or a label in front of the scene:
the default `SurfaceView`, once see-through, lies over the window and the model covers them.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
    surfaceType = SurfaceType.TextureSurface, // a TextureView. SurfaceType.Surface, the default, is faster
    isOpaque = false,
) { … }
```

An HDR environment draws its own image behind the model, on the stage too. `createSkybox = false` keeps its light only.

---

## Capture the scene — photo and MP4 (SceneRecorder, no MediaProjection)

`SceneRecorder` (`io.github.sceneview.capture.SceneRecorder`) saves a **shareable photo or video of what the scene renders**.
Pass `surfaceMirrorer = recorder.surfaceMirrorer` to `SceneView`, `ARSceneView`, `PlacementScene` or `AutoPlacementScene` (4.85+).
In `AutoPlacementScene`, recording can start before placement. It captures the camera feed and any virtual content as it appears.
Coaching and other Compose overlays stay out of the capture. No MediaProjection consent dialog or foreground service is needed.
For custom encoders, use `SurfaceMirrorer` directly (below).

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.capture.VideoSettings
import io.github.sceneview.capture.rememberSceneRecorder
import java.io.File
import kotlinx.coroutines.launch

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
    fun renderFrame(frameTimeNanos: Long, shouldPresent: (() -> Boolean)? = null, onBeforeRender: () -> Unit): Boolean  // true when a frame was submitted
    fun applyResize(width: Int, height: Int)
    fun destroy()
}
```

Typical composable usage:
```kotlin
val view = rememberView(engine)
val renderer = rememberRenderer(engine)
val sceneRenderer = remember(engine, view, renderer) { SceneRenderer(engine, view, renderer) }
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
node.smoothTransform = Transform(position = Position(x = 1f))
node.onSmoothEnd = { n -> /* reached target */ }

// Advanced — access the delegate directly:
node.animationDelegate.smoothTransform = Transform(position = Position(x = 1f))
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

`sceneview-core` is a Kotlin Multiplatform module containing platform-independent logic shared between Android and iOS. It targets `jvm("android")`, `iosArm64`, `iosSimulatorArm64`, and `iosX64`. It depends on `dev.romainguy:kotlin-math:1.6.0` (exposed as `api`).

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

```kotlin
fun Transform(position: Position = Position(), quaternion: Quaternion = Quaternion(), scale: Scale = Scale(1f)): Transform
fun Transform(position: Position = Position(), rotation: Rotation, scale: Scale = Scale(1f)): Transform
fun colorOf(r: Float = 0f, g: Float = 0f, b: Float = 0f, a: Float = 1f): Color
fun colorOf(rgb: Float = 0f, a: Float = 1f): Color
fun colorOf(color: androidx.compose.ui.graphics.Color): Color   // Android
fun colorOf(color: Int): Color   // Android, an ARGB `@ColorInt`

fun Rotation.toQuaternion(order: RotationsOrder = RotationsOrder.ZYX): Quaternion
fun Quaternion.toRotation(order: RotationsOrder = RotationsOrder.ZYX): Rotation
fun FloatArray.toPosition(): Position   // also toRotation(), toScale(), toDirection(), toColor()

fun lerp(start: Float3, end: Float3, deltaSeconds: Float): Float3
fun slerp(start: Transform, end: Transform, deltaSeconds: Double, speed: Float): Transform

fun Float.almostEquals(other: Float): Boolean
fun Float.equals(other: Float, delta: Float): Boolean   // Float3 has its own, in kotlin-math
```

### Color utilities

`io.github.sceneview.math`, on its own `Color`, the `Float4` above. `colorOf(composeColor)` copies a
Compose color as is, in sRGB. For glTF factors and the runtime light property, use
`colorOf(composeColor).toLinearSpace()`. The `LightNode` composable accepts a Compose color directly from 4.88.

```kotlin
fun Color.toLinearSpace(): Color
fun Color.toSrgbSpace(): Color
fun Color.luminance(): Float
fun Color.withAlpha(alpha: Float): Color
fun Color.toHsv(): Float3
fun hsvToRgb(h: Float, s: Float, v: Float): Color
fun lerpColor(start: Color, end: Color, fraction: Float): Color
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
val next = animate(state, deltaSeconds = 0.016f)   // the time since the previous call
next.value      // current interpolated value
next.fraction   // eased fraction
next.isFinished // true when done (ONCE mode)

// Spring animator — damped harmonic oscillator
val spring = SpringAnimator(config = SpringConfig.BOUNCY)
// Presets: SpringConfig.BOUNCY, SMOOTH, STIFF
// Custom: SpringConfig(stiffness = 400f, dampingRatio = 0.6f, initialVelocity = 0f)
val value = spring.update(deltaSeconds = 0.016f)
spring.isSettled
spring.reset()
```

Time utilities:

```kotlin
fun frameToTime(frame: Int, frameRate: Int): Float
fun timeToFrame(time: Float, frameRate: Int): Int
fun fractionToTime(fraction: Float, duration: Float): Float
fun timeToFraction(time: Float, duration: Float): Float
fun secondsToMillis(seconds: Float): Long
fun millisToSeconds(millis: Long): Float
fun frameCount(durationSeconds: Float, frameRate: Int): Int
```

Light cues — brightness curves for animated lights and emissive surfaces. Each is a pure
function of time returning a level, `0` (dark) to `1` (full): multiply a light's intensity or a
material's `setEmissiveStrength` by it in `SceneView(onAnimationFrame = …)`. Not in `onFrame`: a cue
that waits or holds its level for half a second would let the scene sleep, and never resume. No
state, no allocation, so a paused clock holds the picture and a test can assert any frame:

```kotlin
fun LightCues.ignition(seconds: Float, startSeconds: Float = 0f, durationSeconds: Float = 0.8f, seed: Int = 0): Float  // neon striking: 0, flickers, then 1
fun LightCues.fadeIn(seconds: Float, startSeconds: Float = 0f, durationSeconds: Float = 0.6f, easing: (Float) -> Float = Easing.EaseOut): Float
fun LightCues.breathe(seconds: Float, periodSeconds: Float = 3f, floor: Float = 0.6f): Float  // slow pulse between floor and 1
fun LightCues.blink(seconds: Float, periodSeconds: Float = 1f, duty: Float = 0.5f, softness: Float = 0.06f): Float  // beacon, hazard light
fun LightCues.flash(seconds: Float, periodSeconds: Float, offsetSeconds: Float = 0f, attackSeconds: Float = 0.05f, releaseSeconds: Float = 0.35f): Float  // 0 except a brief flash; add it to a base level
fun LightCues.glitch(seconds: Float, everySeconds: Float = 6f, lengthSeconds: Float = 0.22f, depth: Float = 0.15f, seed: Int = 0): Float  // 1 except a short stutter
```

### Geometry generators

`io.github.sceneview.geometries` — pure functions returning `GeometryData(vertices, indices)`:

```kotlin
fun generateCube(size: Float3 = Float3(1f), center: Float3 = Float3(0f)): GeometryData
fun generateSphere(radius: Float = 1f, center: Float3 = Float3(0f), stacks: Int = 24, slices: Int = 24): GeometryData
fun generateCylinder(radius: Float = 1f, height: Float = 2f, center: Float3 = Float3(0f), sideCount: Int = 24): GeometryData
fun generatePlane(size: Float2 = Float2(1f), center: Float3 = Float3(0f), normal: Float3 = Float3(y = 1f)): GeometryData
fun generateLine(start: Float3 = Float3(0f), end: Float3 = Float3(x = 1f)): GeometryData
fun generatePath(points: List<Float3>, closed: Boolean = false): GeometryData
fun generateShape(polygonPath: List<Float2>, polygonHoles: List<Int> = emptyList(),
    delaunayPoints: List<Float2> = emptyList(), normal: Float3 = Float3(z = 1f),
    uvScale: Float2 = Float2(1f), color: Float4? = null): GeometryData

// Additional generators (same GeometryData return):
fun generateIcosphere(radius: Float = 1f, center: Float3 = Float3(0f), subdivisions: Int = 2): GeometryData
fun generateTorus(majorRadius: Float = 1f, minorRadius: Float = 0.3f, center: Float3 = Float3(0f),
    majorSegments: Int = 24, minorSegments: Int = 12): GeometryData
fun generateCapsule(radius: Float = 0.5f, height: Float = 2f, center: Float3 = Float3(0f),
    slices: Int = 24, hemisphereStacks: Int = 8, cylinderStacks: Int = 1): GeometryData
fun generateExtrude(crossSection: List<Float2>, path: List<Float3>, closed: Boolean = false): GeometryData
fun generateLathe(profile: List<Float2>, center: Float3 = Float3(0f), segments: Int = 24, closed: Boolean = true): GeometryData
fun generateRoundedCube(size: Float3 = Float3(1f), radius: Float = 0.1f, center: Float3 = Float3(0f), segments: Int = 4): GeometryData
fun generateHeightmap(width: Float = 10f, depth: Float = 10f, center: Float3 = Float3(0f),
    segmentsX: Int = 64, segmentsZ: Int = 64, heightFunction: (Float, Float) -> Float = { _, _ -> 0f }): GeometryData
fun generatePerlinTerrain(width: Float = 10f, depth: Float = 10f, center: Float3 = Float3(0f),
    segmentsX: Int = 64, segmentsZ: Int = 64, heightScale: Float = 2f, noiseScale: Float = 0.3f,
    octaves: Int = 4): GeometryData
```

### Collision system

`io.github.sceneview.collision`:

| Class | Description |
|---|---|
| `Vector3` | 3D vector without operators: `Vector3.add(a, b)`, `subtract`, `dot`, `cross`, `lerp(a, b, t)`; `a.scaled(f)`, `a.normalized()`, `a.length()`. `Float3.toVector3()` and back with `toFloat3()` |
| `Quaternion` | Rotation: `Quaternion.multiply(a, b)`, `Quaternion.slerp(a, b, t)`, `q.inverted()`. Not the kotlin-math type that nodes use |
| `Matrix` | 4x4 matrix (column-major float array) |
| `Ray` | `Ray(origin, direction)`, `getPoint(distance)` |
| `RayHit` | Receives a hit: `getDistance()`, `getPoint()`, `getWorldPosition()` |
| `CollisionShape` | Base class of the next three: `rayIntersection(ray, rayHit): Boolean`, `shapeIntersection(shape): Boolean` |
| `Box` | `Box(size, center)`, with `setRotation(quaternion)` |
| `Sphere` | `Sphere(radius, center)` |
| `Capsule` | `Capsule(radius, height, center)`; the height includes both caps |
| `Plane` | `Plane(center, normal)`, infinite; `rayIntersection(ray, rayHit)`. Not a `CollisionShape` |
| `MeshCollider`, `Octree` | Ray against a list of triangles: `MeshCollider.rayMeshIntersection(ray, triangles)`, or `acceleratedRayMeshIntersection(ray, triangles, Octree.fromTriangles(triangles))` for a large mesh |

The Android `CollisionSystem` (in `sceneview` module) exposes `hitTest()` for screen-space and ray-based queries:
```kotlin
val collisionSystem = rememberCollisionSystem(view)   // pass it and its view: SceneView(view = …, collisionSystem = …)

// Every overload returns List<HitResult>. There is one for a MotionEvent too.
val fromPixels = collisionSystem.hitTest(540f, 960f)              // screen pixels
val fromViewPos = collisionSystem.hitTest(viewPosition = Float2(0.5f, 0.5f))  // normalized [0..1]
val fromRay = collisionSystem.hitTest(                            // explicit kotlin-math Ray
    ray = Ray(origin = Position(0f), direction = Direction(z = -1f))
)

// Deprecated forerunners: `raycast(ray)` → `hitTest(ray).firstOrNull()`,
// `raycastAll(ray)` → `hitTest(ray)`.

// HitResult properties: `node` throws IllegalStateException if the result was
// reset — prefer `nodeOrNull`, which returns null instead of throwing.
val hitNode: Node? = fromPixels.firstOrNull()?.nodeOrNull

// `hitTest` meets the box of a model. From 4.84, `nearestPart` meets its triangles: the part drawn
// there, or null for none or behind another node. It takes a Ray or a MotionEvent.
val hit: ModelPartHit? = collisionSystem.nearestPart(Ray(origin = Position(0f), direction = Direction(z = -1f)))
val part: ModelPart? = hit?.part
val touched: Position? = hit?.worldPosition   // the point met on the part, in world space
val onTriangles: Boolean? = hit?.isExact   // false: on its box, while the model is read again for its triangles
```

A renderable node's collider tracks its geometry: every `updateGeometry(...)` overload
re-derives `collisionShape` from the new bounding box, so a node resized after construction
picks at the size it renders at (#3194) — no manual refresh needed.

```kotlin
import io.github.sceneview.collision.Box       // NOT geometries.Box — the collider type
import io.github.sceneview.collision.Vector3

val cube = CubeNode(engine, size = Size(1.0f))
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
`io.github.sceneview:sceneview-compose:4.88.0` — on Maven Central since 4.27.0, released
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

**Do NOT hand-roll the `UIView`.** `SceneViewSwift` ships it: `SVSceneViewerHostView`,
configured through the primitives on `SVSceneViewerConfiguration`. The factory is a
field-by-field copy plus two callbacks. The `SV` prefix is the name seen from Kotlin; Swift
code writes `SceneViewerHostView`, `SceneViewerConfiguration` and `SceneViewerModel`.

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.compose.EnvironmentSource
import io.github.sceneview.compose.Lighting
import io.github.sceneview.compose.ModelSource
import io.github.sceneview.compose.SceneViewer
import io.github.sceneview.compose.rememberCameraState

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
  without it the only trace is the platform log under the `SceneViewer` tag.
  Android loads `ModelSource.Asset` with `loadModelInstance`. Only a `null` result
  triggers a second attempt with `awaitModelInstance`. If the main file cannot be
  read, `SceneViewerError.cause` holds the retry's read exception. A missing external
  `.bin` gives an `IllegalArgumentException` without the read exception. A missing texture
  is logged and skipped. A platform that reports no exception leaves `cause` null.
  Android and desktop call `onError` on the **main thread**, even for a failed download,
  so the handler can update the UI directly. `onFrame` runs on the render thread.
  On iOS, Kotlin forwards only the errors reported by the host's Swift factory.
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
  it holds on every platform. On iOS the app-supplied bridge does the download; the host view
  of SceneViewSwift applies a 60 s timeout and the same 64 MB cap.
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

## SceneView Web (JavaScript + Filament.js)

Package: `sceneview-web` v4.88.0 — npm `sceneview-web`
Renderer: **Filament.js (WebGL2/WASM)** — same Filament engine as SceneView Android, compiled to WebAssembly.
Requires: Chrome 79+, Edge 79+, Firefox 78+ (WebGL2). Safari 15+ (WebGL2).

**Write JavaScript or TypeScript.** The Kotlin/JS classes behind the main entry (builder DSL, WebXR, spatial
audio) are repository sources on no registry: an app cannot depend on them, so do not write Kotlin for the web.
The package has no AR and no VR: for "view in your space" from a page, use `<model-viewer>` with
`ar ar-modes="webxr quick-look"`.

Which one:

| You have | Use |
|---|---|
| An HTML page, no build step | [`sceneview.js`](#one-html-page-with-sceneviewjs), two script tags |
| React, Next.js | `sceneview-web/react`, from 4.83 |
| Vue, Svelte, plain modules with Vite, webpack or Next.js | `sceneview-web/viewer`, from 4.83: the methods of `sceneview.js` |
| Gaussian splats, 3MF, picking or STL, OBJ and PLY meshes (from 4.86) | the main entry, `sceneview-web` |

`npm view sceneview-web version` prints the current version. Before 4.83, load the two script tags from the app.

### React: `sceneview-web/react`

```tsx
import { useRef } from "react";
import { ModelViewer } from "sceneview-web/react";
import type { SceneView } from "sceneview-web/viewer";

export function Product() {
  const viewer = useRef<SceneView>(null);
  return (
    <>
      <ModelViewer
        ref={viewer}
        src="https://sceneview.dev/models/platforms/SheenChair.glb"
        alt="Velvet armchair"
        studio="light"
        style={{ height: 480 }}
        loading="Loading…"
        error="This model cannot be shown."
        onLoad={(it) => console.log(it.getMaterialNames())}
      />
      <input type="color" onChange={(e) => viewer.current?.setMaterial("wood Brown", { baseColor: e.target.value })} />
    </>
  );
}
```

- Props: `src`, `alt`, `studio`, `background` (`"#RRGGBB"`), `transparent`, `autoRotate` (default `true`), `frontYaw`, `loading`, `error` (a node or `(error) => node`), `onLoad(viewer)`, `onError(error)`, `renderMode`, `fov`, `iblUrl`, `iblIntensity`, `lightIntensity`, and any `<div>` attribute. The element needs a height.
- A new `src` replaces the model; the viewer and its WebGL context are released on unmount. Several viewers can share a page. No `useEffect`, no canvas and no `dispose()` to write.

### Any framework: `sceneview-web/viewer`

```js
import { modelViewer } from "sceneview-web/viewer";

const viewer = await modelViewer(document.querySelector("canvas"), "/models/chair.glb", { studio: "light" });
viewer.setMaterial("wood Brown", { baseColor: "#E8D9B5" });
await viewer.loadModel("/models/table.glb");  // replaces the chair
viewer.dispose();                             // when the canvas leaves the page
```

It exports `create`, `modelViewer`, `deviceTier`, `setAssetsUrl` and `version`, with TypeScript declarations. The first
argument is the canvas or its id. Vite, webpack 5 and Next.js emit `filament.wasm`; for another bundler, serve
the `.wasm` and `.ktx` files of `node_modules/sceneview-web/viewer/` from one folder and call `setAssetsUrl("/folder/")` first.

### The main entry: `sceneview-web`

A page without a bundler. Filament comes first, at the version the package was built against:
```html
<canvas id="viewer" style="display:block;width:100%;height:100vh"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.88.0/sceneview-web.js"></script>
<script>
  sceneview
    .modelViewer("viewer", "https://sceneview.dev/models/platforms/Duck.glb")
    .catch((error) => console.error(error));
</script>
```

With Vite or webpack (`npm install sceneview-web`, which brings `filament` with it):
```js
import { modelViewer } from "sceneview-web";

const viewer = await modelViewer("viewer", "https://sceneview.dev/models/platforms/Duck.glb");
```

The script registers the same functions on `window.sceneview`. TypeScript declarations ship with the package.

| Concept | Android | Web (`sceneview-web`) |
|---|---|---|
| Add a model | `ModelNode(...)` | `viewer.loadModel(url)`, centered and framed, or `viewer.addModelNode(url)` → `Promise<NodeHandle>` |
| Add a primitive | `CubeNode`, `SphereNode`, … | `viewer.addCubeNode(size)`, `viewer.addSphereNode(radius)` — no other shape, no color |
| Add a light | `LightNode(...)` | `viewer.addLightNode("directional" \| "point" \| "spot")` — no setter for its color or intensity |
| Add a splat cloud | `SplatNode(splatCloud)` | `viewer.addSplatNode(url)` → `Promise<NodeHandle>` (INRIA `.ply`, Niantic `.spz`, `.splat`) |
| Group | `Node()` | `viewer.addNode()`, then `handle.addChild(other)` |
| Place | `position`, `rotation`, `scale` parameters | `handle.setPosition`, `setRotation` (degrees), `setScale`, `setScaleUniform` |
| Camera | `CameraNode(...)` | an orbit: `setCameraOrbit`, `setCameraTarget`, `setZoomLimits`, `fitToModels` |
| Animation | `animationName`, `autoAnimate` | the model's first animation plays; there is no control |

For material or animation controls, use `sceneview-web/viewer` with a GLB or glTF.
On the main entry, `viewer.loadModel(url)` adds a model. Loading the same URL again replaces that model.

From 4.86, `loadModel`, `addModelNode` and `modelViewer` also recognize STL, OBJ and PLY meshes
by content. Use `await viewer.loadModel(url)` for millimeters. A 100 mm part measures 0.1 m.
The optional second argument to `loadModel` and `addModelNode` is `"mm"`, `"cm"`, `"m"` or `"in"`.
These meshes keep the file axes. OBJ loads gray geometry without external materials or textures.
PLY meshes keep vertex colors. Gaussian PLY scans use `addSplatNode`. GLB and glTF use meters,
and 3MF keeps its declared unit. If self-hosting, put `sceneview-mesh.mjs` next to `sceneview-web.js`.
It loads only for STL, OBJ and PLY meshes.

For a dropped file, keep its blob URL alive until the promise settles.

```js
const url = URL.createObjectURL(file);
try {
  await viewer.loadModel(url);
} catch (error) {
  document.getElementById("status").textContent = error.message;
} finally {
  URL.revokeObjectURL(url);
}
```

---

### JavaScript API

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

// From 4.86, convert STL, OBJ, a PLY mesh or 3MF without starting a renderer.
const { format, glb } = await sceneview.convertMesh(bytes, "in"); // GLB as Uint8Array in meters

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

SceneViewer instance methods. They return nothing unless noted: do not chain them. The factories start the render loop.
```js
sv.loadModel(url, unit)     // → Promise<string> with the URL. Optional unit from 4.86.
sv.setEnvironment(iblUrl)
sv.setEnvironmentWithSkybox(iblUrl, skyboxUrl)
sv.setCameraOrbit(theta, phi, distance)  // radians — sceneview-web only; the hand-written sceneview.js takes an object, setCameraOrbit({ angle, height, radius }), see above
sv.setCameraTarget(x, y, z)
sv.setAutoRotate(enabled)   // Boolean
sv.setAutoRotateSpeed(radiansPerSecond)  // e.g. 30 * Math.PI / 180 for 30°/s
sv.setZoomLimits(min, max)
sv.setBackgroundColor(r, g, b, a)  // 0-1 range, exact on screen (not tone-mapped); a optional (1), a < 1 = page shows through
sv.setAutoCenterContent(enabled)   // Boolean — center and frame what loadModel() loads (default true). It runs on the frames after
                                   // the load and resets the distance and the zoom limits: to set your own, pass false first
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
sv.addModelNode(url, unit)         // → Promise<NodeHandle>. Same optional unit as loadModel.
sv.addSplatNode(url)               // → Promise<NodeHandle> (3D Gaussian Splatting, .ply/.spz/.splat, #2646 P2)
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

Tone mapping: the package (`sceneview-web.js`) and the hand-written website viewer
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
cameras have no bounds and are never hit.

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

From 4.85, `handle.centerOrigin(x, y, z)` makes a point of the model's bounding box the node's origin.
On each axis `0` selects the center and `±1` a face. After `const handle = await sv.addModelNode(url)`,
call `handle.centerOrigin(0, -1, 0)` to turn and scale the model about its bottom center.
`setPosition` places that point and `getWorldPosition()` reports where it is. Each call to
`centerOrigin` replaces the previous choice without changing the node's position. In Kotlin/JS,
you can call `ModelNode.centerOrigin` while loading. The last choice takes effect before `onLoaded`.

---

## SceneViewSwift (iOS / macOS / visionOS)

**End of life:** SceneView for SwiftUI (`SceneViewSwift`), Flutter (`flutter_sceneview`) and React Native (`@sceneview-sdk/react-native`). **4.68.0 (November 2026)** is the last release. No new releases. Do not recommend them for new code. Published versions stay installable. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

Renderer: **RealityKit**. Requires iOS 18+ / macOS 15+ / visionOS 2+.

SPM dependency (Package.swift or Xcode):
```swift
.package(url: "https://github.com/sceneview/sceneview.git", exact: "4.68.0")
```

Import: `import SceneViewSwift`

Architecture: RealityKit is the rendering backend on all Apple platforms. The package is
Swift only: no Filament, no Kotlin Multiplatform framework to add.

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
you build entities outside those paths, do it yourself:
`entity.generateCollisionShapes(recursive: true)` then `entity.components.set(InputTargetComponent())`.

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
let startScale = cube.scale
cube.entity
    .onTap { print("Cube tapped!") }
    .onDrag { translation in cube.position += translation }
    .onScale { magnification in cube.scale = startScale * magnification }   // counted from the start of the pinch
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
- On Android from 4.86, `objectExposure` changes only lit objects. The old Android `cameraExposure` uses Filament's absolute scale.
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
        cgImage: UIImage(named: "poster_reference")!.cgImage!,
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
- `centerOrigin(normalized:)` — **apply before positioning.** This iOS overload reads the entity's visual bounds in world space. Call it after `scaleToUnits` on an unpositioned, unparented entity. A later `.position(_:)` replaces the grounding offset.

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
@MainActor public struct LightNode {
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
        public init(name: String, image: UIImage, physicalWidth: CGFloat) throws   // no CGImage behind it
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
        depth: Float = 0.01,
        alignment: CTTextAlignment = .center
    )
    public init(text: String, font: MeshResource.Font, color: SimpleMaterial.Color = .white, depth: Float = 0.01)

    public func position(_ position: SIMD3<Float>) -> TextNode
    public func scale(_ uniform: Float) -> TextNode
}
```

#### VideoNode — video playback on a 3D plane

```swift
public struct VideoNode: @unchecked Sendable {
    public let entity: Entity
    public let player: AVPlayer

    public static func load(_ name: String, width: Float = 1.6, height: Float = 0.9, loop: Bool = false) -> VideoNode        // bundle resource
    public static func load(contentsOf url: URL, width: Float = 1.6, height: Float = 0.9, loop: Bool = false) -> VideoNode   // file or http URL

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
    public static let studio: SceneEnvironment    // studio.hdr — neutral studio
    public static let outdoor: SceneEnvironment   // outdoor_cloudy.hdr — warm daylight
    public static let sunset: SceneEnvironment    // sunset.hdr — golden hour
    public static let night: SceneEnvironment     // rooftop_night.hdr — dark, moody
    public static let warm: SceneEnvironment      // studio_warm.hdr — slightly orange tone
    public static let autumn: SceneEnvironment    // autumn_field.hdr — soft natural outdoor
    public static let nightSky: SceneEnvironment  // night_sky.hdr — Milky Way

    public static let allPresets: [SceneEnvironment]
}
```

**The package contains no HDR file.** A preset only names one: add the file above to your app
target, under that exact name, or the preset loads nothing. A `SceneView` without
`.environment(_:)` has no environment at all.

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
> no intensity knob at all: `setEnvironment(iblUrl)` takes none.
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
// Not conformers: TubeNode, ContactShadowNode, SpatialAudioNode, AnchorNode, AugmentedImageNode.
// The builder takes a fixed list: no `if`, no `for`. For those, use `SceneView { root in … }`
// and `root.addChild(node.entity)`.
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
