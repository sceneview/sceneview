# SceneView cheat sheet

Verified against `llms.txt` and the demos of the repository. When in doubt **read the closest
sample of `references/recipes.md`, do not improvise**. The package of each name is in
the "Packages" table of `SKILL.md`; the nodes need no import.

## Top-level entrypoints

| Composable | Artifact | Demo |
| --- | --- | --- |
| `SceneView { … }` | `io.github.sceneview:sceneview:4.88.0` | `ModelViewerDemo.kt` |
| `ARSceneView { … }` | `io.github.sceneview:arsceneview:4.88.0` | `ARPlacementDemo.kt` |

## `SceneView` parameters (most common)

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
    cameraNode = rememberCameraNode(engine),
    cameraManipulator = rememberCameraManipulator(),   // null to disable orbit
    environment = rememberEnvironment(environmentLoader),   // the built-in studio light; or (environmentLoader, "environments/street.jpg"), 4.84: a 360° photo or an .hdr
    mainLightNode = rememberMainLightNode(engine),     // 10,000 lux, directional; null to disable
    isOpaque = true,
    frameRatePolicy = FrameRatePolicy.OnDemand(),       // default: draw on change, then park. Continuous(); maxFps caps either
    renderQuality = RenderQuality.Default,              // Cinematic / Default / Performance / Adaptive (4.89)
    onTap = { hit -> println(hit.node?.name to hit.worldPosition) }, // Android 4.88
    onFrame = { frameTimeNanos -> /* after each drawn frame; it does not keep the scene drawing */ },
    surfaceMirrorer = rememberSurfaceMirrorer(),        // optional: photo / MP4 of the rendered scene in-app — pass rememberSceneRecorder().surfaceMirrorer. Also on ARSceneView
) { /* SceneScope content */ }
```

For a model in a screen, a card or a list, write `SceneView(stage = SceneStage.Studio) { … }` (4.84): see-through
background, soft shadow, three-quarter framing. From 4.88, each argument above replaces its own part of the stage
and keeps the rest; before, `environment`, `isOpaque`, a light or a camera turned it off.

From Android 4.89, omit `renderQuality` to inherit `LocalRenderQuality` (initially `Default`).
Use `@OptIn(ExperimentalSceneViewApi::class)` for that provider or `RenderQuality.Adaptive`.
Adaptive learns across touches and restores full resolution after release. AR stays unchanged.

Full signature is in `llms.txt § Core Composables`.

## `ARSceneView` extras

It takes the loaders, lights, `environment`, `view`, gestures and `surfaceMirrorer` of `SceneView`, and
`cameraNode = rememberARCameraNode(engine)`, the phone's camera, to read its position. It has **no** `cameraManipulator`, `onFrame`, `onAnimationFrame`, `frameRatePolicy`, `autoCenterContent`
or `autoFitContent`: the phone is the camera. It asks for the camera permission itself, checks that
ARCore is installed, and shows its own card after a refusal. It adds:

```kotlin
ARSceneView(
    planeRenderer = true,
    objectExposure = 0f,                                // 4.86+, also on AutoPlacementScene. 1f doubles the exposure of lit objects, -1f halves it. The camera image stays the same.
    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL,
    depthMode = Config.DepthMode.AUTOMATIC,             // with the next line, real objects hide the models
    sceneUnderstanding = SceneUnderstanding(occlusion = true),   // io.github.sceneview.ar.scene
    sessionCameraConfig = ::highestResolutionCameraConfig,   // the default, back camera. Faces: ::frontCameraConfig
    sessionFeatures = setOf(),                          // Faces: setOf(Session.Feature.FRONT_CAMERA)
    sessionConfiguration = { session, config ->         // runs once, when the session is created
        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
    },
    playbackDataset = null,                             // an MP4 from ARRecorder, to replay it instead of the camera
    onSessionUpdated = { session, frame -> /* hit tests, trackables */ },
    onTrackingFailureChanged = { reason -> /* null = tracking */ },
    onARCoreAvailability = { availability -> /* null = AR can start; ARCoreAvailability.Unsupported = show the model in 3D */ },
)
```

There is **no `rememberARSession`** helper — configure via the
`sessionConfiguration` lambda.

## AR placement UX kit (#2241, v4.19+)

### Automatic placement

From 4.88, `AutoPlacementScene(path) { Hotspot(Position(y = 0.45f), "Seat") }`
adds a note to the placed model. Pass `onState` by name for loading. For custom sessions use
`AutoPlacementScene(assetReady = …)` with `rememberAutoPlacementState()` and
`AutoPlacementModel`. Automatic sizing keeps authored size up to 10 m and fits larger models into 1 m.
This scene draws no reticle.

After 600 ms of tracked search without a usable horizontal plane, the default
`PlacementSurface.SURFACE` tries an estimated floor. A world anchor holds the model as you pan.
It can ease onto a plane or a refined world anchor. After five seconds of eligible tracking time
without a match, it keeps its estimated height. Check `placement.planeOrNull` on the `placement`
the `assetReady` form receives. A plane can still be absent when `state.isSettled` is true.
Set `state.estimatedFallbackMillis = null` to wait for a detected surface.

Drags stay inside detected polygons within 3 m by default. For a known floor, set
`state.allowsOffPolygonFloorDrag = true` to slide past its edge up to 5 m away.
An estimated floor has no polygon and allows dragging up to 5 m either way.
A soft contact shadow follows the model past the edge by default from 4.83
(before, set `state.showsContactShadow = true`).

`state.recenter()` queues a move in front of the camera. Tracking loss cancels it
silently. After two seconds or five failed attempts, the model stays in place.
Call `ARHapticFeedback(state)` to enable `ARHapticEvent.InvalidMove` feedback on failure.

For a model that fills its box, `state.hidesWhenTooClose = true` (4.83+) hides it while the phone is within 15 cm or inside.
On `AutoPlacementState`, `state.hasPlacement` is `true` while an object is placed (there is no `isPlaced` property).
`state.phase` gives the `PlacementPhase`. Use `surface = PlacementSurface.WALL` for walls.
See [Place a model in AR](references/recipes.md#place-a-model-in-ar).

### Manual placement

`PlacementScene` and `WallPlacementScene` are deprecated with a
warning. For one object per tap, keep a list of anchors in an `ARSceneView`, and ignore the taps
whose `node` is not null: they hit a model (complete screen: `references/recipes.md` § One object per tap).
The manual `PlacementScene` reticle hides within 15 cm of a visible anchor after placement.
See [From PlacementScene to AutoPlacementScene](https://sceneview.dev/docs/migration/#from-placementscene-to-autoplacementscene).

### Custom AR

Use these building blocks for a manual cursor, shadows and onboarding.

```kotlin
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.Anchor
import com.google.ar.core.HitResult
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.PlaneDiscoveryGuide
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.math.Size
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ReticlePlacement() {
    var arSession by remember { mutableStateOf<Session?>(null) }
    var cameraReady by remember { mutableStateOf(false) }
    var isTracking by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<TrackingFailureReason?>(null) }
    var reticleHit by remember { mutableStateOf<HitResult?>(null) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    val planes by rememberDetectedPlanes(arSession)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val centerX = constraints.maxWidth / 2f // in pixels, like xPx and yPx
        val centerY = constraints.maxHeight / 2f

        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            onSessionCreated = { arSession = it },
            onSessionUpdated = { _, frame ->
                cameraReady = true
                isTracking = frame.camera.trackingState == TrackingState.TRACKING
            },
            onTrackingFailureChanged = { failure = it },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { _, _ ->
                    if (anchor == null) anchor = reticleHit?.createAnchorOrNull()
                }
            ),
        ) {
            // A smoothed cursor, then a soft shadow on each plane.
            if (anchor == null) {
                PlacementReticle(xPx = centerX, yPx = centerY, onHitResultChanged = { reticleHit = it })
            }
            planes.forEach { plane -> key(plane) { ShadowReceiverPlane(plane = plane) } }
            anchor?.let { AnchorNode(anchor = it) { CubeNode(size = Size(0.1f)) } }
        }

        // The onboarding overlay: "move your phone", then help after 8 s.
        PlaneDiscoveryGuide(
            cameraReady = cameraReady,
            isTracking = isTracking,
            anyPlaneTracked = planes.isNotEmpty(),
            trackingFailureReason = failure,
        )
    }
}
```

Plain `ARSceneView` marks receive no shadows. Add one `ShadowReceiverPlane` per tracked plane
with or without visible marks. `PlacementScene` supplies receivers by default, `AutoPlacementScene`
with `groundShadows = true`, including during drags. Overlapping receivers darken a pixel once (#6001).
To occlude models, explicitly request `depthMode = Config.DepthMode.AUTOMATIC` and set
`sceneUnderstanding = SceneUnderstanding(occlusion = true)`. Implicit depth affects marks
and ARCore hit tests, so filter for `Plane` when placing on planes.

**Grounding (#2740):** `ContactShadow(size, context = ContactShadowContext.Wall|Floor|TableTop,
normal)` — procedural gradient, no shadow map, so it works on a WALL where a real shadow can't
(ceiling light grazes it). `size` decides the quad plane and must agree with `normal`:
`Size(x, 0f, z)`+`Direction(y=1f)` floor, `Size(x, y, 0f)`+`Direction(z=1f)` wall. In `sceneview`,
not `arsceneview`. Real floor shadows stay `ShadowReceiverPlane`.
iOS: coaching overlay = `ARSceneView(showCoachingOverlay: true)` (native); reticle = `showPlacementReticle: true`, contact shadows = `groundingShadows` (default on) — #894 shipped.

## Haptic feedback

`io.github.sceneview.haptic.SceneViewHaptic` wraps Android's `Vibrator`.
Call `rememberHapticFeedback()` inside a `@Composable`. If the device has no vibrator or
the app removed the permission, it logs once with `Log.d` and returns without throwing.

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

- Choose `light()`, `medium()`, `heavy()`, `success()`, `warning()`, `error()` or `selection()`.
  For custom feedback use `continuous(intensity, durationMs)` or `pattern(events)`.
  `cancel()` stops an active vibration. `rememberHapticFeedback()` calls it on disposal.
- Nothing to add to the manifest: the `sceneview` library declares
  `android.permission.VIBRATE`, and the manifest merger brings it into the app.
- The same API ships on iOS (`SceneViewSwift.SceneViewHaptic`) and Web
  (`sceneview.haptic.*`). See `llms.txt § Haptic Feedback`.

## Remember helpers (always use these)

| Helper | Returns | Notes |
| --- | --- | --- |
| `rememberEngine()` | `Engine` | Default calls share one engine. Pass it to the loaders and to the scene |
| `rememberModelLoader(engine)` | `ModelLoader` | Async GLB/GLTF **and `.3mf`** loader — 3MF is detected by ZIP magic and converted in memory, so there is no separate call (#3482) |
| `rememberMaterialLoader(engine)` | `MaterialLoader` | `.filamat` loader |
| `rememberEnvironmentLoader(engine)` | `EnvironmentLoader` | IBL loader |
| `rememberCameraNode(engine) { … }` | `CameraNode` | Configure in trailing lambda |
| `rememberModelInstance(modelLoader, "asset.glb")` | `ModelInstance?` | **Nullable while loading**. Takes `.glb`, `.gltf` or `.3mf` — asset path, URL, or a `file://` / `content://` URI shared in from another app |
| `rememberMainLightNode(engine) { … }` | `LightNode` | Default key light (use `null` to disable) |
| `rememberCameraManipulator(orbitRadius = 2.5f)` | `CameraGestureDetector.CameraManipulator` | Orbit/pan controller, camera `orbitRadius` m from the target. `SceneView(cameraManipulator = null)` locks the camera. `orbitHomePosition = Position(…)` for an explicit eye (no built-in "home" gesture: `key = resets` rebuilds it there, see llms.txt) |
| `rememberOnGestureListener(onSingleTapConfirmed = …)` | `GestureDetector.OnGestureListener` | Wire AR taps |
| `rememberARRecorder()` | `ARRecorder` | Record/replay AR sessions — ARCore **dataset** for deterministic replay (no args) |
| `rememberSceneRecorder()` | `SceneRecorder` | **Photo** (`savePhoto()`, full-res JPEG/PNG) and **MP4** (`startRecording(settings = VideoSettings(…))` / `stopRecording()`, 1080p30, optional mic, time limit, `overlay` watermark) of the rendered scene, in-app (no MediaProjection). Pass `surfaceMirrorer = recorder.surfaceMirrorer` to `SceneView`, `ARSceneView`, `PlacementScene` or `AutoPlacementScene` (4.85+). Compose overlays such as coaching are excluded. |
| `rememberSurfaceMirrorer()` | `SurfaceMirrorer` | Lower level: mirror the **rendered scene** to your own encoder surface (no MediaProjection). Pass to `SceneView`/`ARSceneView(surfaceMirrorer = …)`, then `startMirroring(surface)` / `stopMirroring(surface)` |

## Common 3D nodes

| Node | Where verified | Notes |
| --- | --- | --- |
| `ModelNode("models/chair.glb")` (4.88) | [Model viewer](references/recipes.md) | Asset, file or URL. Takes `animationName`, `onPartTap` and `apply`. Use `onState` for `Loading`, `Available` or `is AssetLoadState.Failed` with `error`. Clear your indicator on removal. |
| `SplatNode("scan.spz")` (4.88) | [Gaussian splats](https://sceneview.dev/docs/gaussian-splats/) | Centers the subject. When switching to a decoded cloud, use `SplatNode(cloud, centerOrigin = Position(0f))` to keep that framing. |
| `ModelNode(modelInstance, scaleToUnits = 1f, isEditable = true)` | `ModelViewerDemo.kt` | Render a GLB. `isEditable = true` enables pinch to scale and twist to rotate. A drag also needs `apply = { isPositionEditable = true }` and a parent with a surface (`PlaneNode`): it slides on it. In AR, put `apply = { isEditable = true }` on the `AnchorNode` instead |
| `LightNode(type, intensity, direction, position, color, apply = { … })` | `LightingDemo.kt` | `type` is `LightManager.Type.POINT / SPOT / DIRECTIONAL / FOCUSED_SPOT / SUN`. `intensity`: lux for DIRECTIONAL and SUN, lumens for the others, which reach 1 m unless `apply = { falloff(meters) }`. Only the strongest DIRECTIONAL or SUN light counts, and `mainLightNode` is one (10,000 lux) |
| `DynamicSkyNode(timeOfDay, turbidity, sunIntensity)` | `LightingDemo.kt` | A sun that follows the hour (0–24). Pass `mainLightNode = null, fillLightNode = null` to the scene. It draws no sky. `import io.github.sceneview.node.DynamicSkyNode` |
| `FogNode(view, density, height, color)` | `LightingDemo.kt` | `view` is the scene's own: `val view = rememberView(engine)`, also passed as `SceneView(view = view)`. `import io.github.sceneview.node.FogNode` |
| `CubeNode / SphereNode / CylinderNode / PlaneNode / CapsuleNode / TorusNode / ConeNode` | `GeometryDemo.kt`, `LightingDemo.kt` (Sphere) | From 4.88, `SphereNode(radius = 0.3f, color = Color.Red, metallic = 1f, roughness = 0.3f)`. Omit `color` for gray or pass a custom `materialInstance`. A floor is `PlaneNode(size = Size(x = 4f, z = 4f))`: with `x` and `y` it stands upright |
| `BillboardNode` | `PointAndAskDemo.kt` | Always faces the camera — but ONLY when handed a `cameraPositionProvider`. Without one it never turns. Full look-at (yaw + pitch, no roll); the provider follows recomposition |
| `ImageNode` | `ARImageDemo.kt`, `TwoDInThreeDDemo.kt` | 2D image quad. `size = null` keeps the bitmap's aspect ratio, with a diagonal of 1 unit |
| `TextNode` | `ARMeasureDemo.kt` | 4.88+ `TextNode("Hi", height = 0.1f, color = Color.Red)` faces the camera. Use `rotation` to fix it or `maxWidth` to fit a slot. |
| `ViewNode` | `TwoDInThreeDDemo.kt`, `PointAndAskDemo.kt` | From 4.87, `ViewNode { Button(onClick = onClick) { Text("Use gold") } }` in 3D or AR inherits the theme, faces the camera, ignores scene lighting and measures 250 dp per meter in 3D or 600 dp per meter in AR, including under anchors. Pass `rotation = Rotation(y = 30f)` to fix its angle. At the AR root, omit `position` to place the panel one meter in front of the camera on its first tracked frame and keep it at that world position. For scene-level taps use `apply = { isTouchForwardingEnabled = false }`. Draw last with `materialInstance.setDepthCulling(false)` and `setPriority(PRIORITY_LAST)`. The deprecated manager overload keeps the old defaults. |
| `TubeNode(points, radius, closed, capStyle)` | `LinesPathsDemo.kt` | A polyline with a **real width** — the one to reach for. Sweeps a cross-section of `radius` metres along `points` |
| `LineNode / PathNode` | — | `PrimitiveType.LINES`: a 1-device-pixel hairline with no width control, invisible at phone density (#3397). Debug gizmos only — use `TubeNode` for anything a user sees |
| `PhysicsNode(node, restitution, linearVelocity, floorY, radius)` | `RollingBallsDemo.kt` | Gravity and a bouncing floor for an existing node. Bodies do not collide with each other. Set `radius`, or half of a ball sinks into the floor |
| `ReflectionProbeNode` | `LightingDemo.kt` | Local IBL probe (the Reflections section of the Lighting demo) |

For collision, use the **`rememberCollisionSystem(view)`** helper (it's already
plumbed by default in `SceneView`'s param list above) — not a node type. See
`PickingAndCollisionDemo.kt` (the unified Picking & Collision demo — one scene, shapes + card) for the API in action.

## AR-only nodes (in `arsceneview`)

| Node | Where verified | Notes |
| --- | --- | --- |
| `AnchorNode(anchor: Anchor) { … }` | `ARPlacementDemo.kt` | Wraps a `com.google.ar.core.Anchor` and detaches it when the node leaves: to remove an object, drop its anchor from your state. Never `detach()` in `onDispose`, the session is already closed. To hide it, keep the node and pass `isVisible = false` to its content |
| `AugmentedImageNode(augmentedImage = …) { … }` | `ARImageDemo.kt` | Tracked image marker — takes the detected `AugmentedImage` trackable. +Y points out of the image: a video or a picture laid on it takes `rotation = Rotation(x = -90f)` |
| `AugmentedFaceNode(augmentedFace, meshMaterialInstance)` | `ARFaceDemo.kt` | Face mesh overlay — takes the detected `AugmentedFace` trackable. Its `content` stays at the scene's origin: for glasses or a hat, place a `Node` at the pose of the face (`references/recipes.md` § Glasses on a face) |
| `HitResultNode(xPx, yPx) { … }` | `llms.txt § HitResultNode` | Continuous screen-coordinate surface cursor; for one-shot taps prefer `frame.hitTest(event)` + `AnchorNode` |

There are NO `AnchorNode.image() / .face() / .plane() / .body()` factory
functions on Android. Those are iOS-only via SceneViewSwift.

## Threading rule

Filament JNI is main-thread-only. Use the `remember*` helpers (they handle
this). For imperative code, use `modelLoader.loadModelInstanceAsync`.

## Compose Multiplatform

Use `sceneview-compose` and `SceneViewer(…)` to share one model viewer in `commonMain`.
It has its own API and covers only the viewer. For Android-only apps, AR, custom materials
or post-processing, use `io.github.sceneview:sceneview` or `io.github.sceneview:arsceneview`.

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

- **`ModelSource` is a sealed interface.** Wrap the input in `Asset(path)`, `Bytes(byteArray)`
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
- **Android and desktop** render with Filament. Desktop needs JDK 21 or later.
  The retained iOS host depends on end-of-life SceneViewSwift 4.68.0. It renders with
  RealityKit once the app registers `SceneViewerBridge.factory` at launch. A KMP module
  cannot depend on a Swift package. Without registration, the viewport explains the missing setup.
- **`usdz` is Apple-only.** Every platform accepts glTF and GLB.
- Lighting maps *approximately* between Filament and RealityKit — a scene tuned on
  Android reads slightly differently on iOS. That is a property of the façade.

## Apple parity — end of life at 4.68.0

**End of life:** SceneViewSwift, Flutter and React Native: **4.68.0 (November 2026)** is the last release. No new releases. See [DEPRECATION.md](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md).

iOS / macOS / visionOS export `SceneView { }` and `ARSceneView { }` from
the `SceneViewSwift` package with SwiftUI semantics (`@NodeBuilder`,
modifier-style configuration). The API names overlap but the SwiftUI
shape differs — never copy a Kotlin snippet verbatim to Swift. See
[`cheatsheet-ios.md` at the last release](https://github.com/sceneview/sceneview/blob/v4.68.0/docs/docs/cheatsheet-ios.md).
