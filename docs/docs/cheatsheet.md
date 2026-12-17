---
title: API Cheatsheet — SceneView Android
description: "Quick reference for SceneView's most-used Android APIs: composable nodes, resource loading, camera, gestures and AR."
---

# API Cheatsheet

A quick reference for SceneView's most-used APIs. Print it, pin it, keep it next to your keyboard.

!!! note "Apple package: end of life at 4.68.0"
    See [end-of-life policy](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) for the status of the retired SwiftUI and RealityKit package.

---

## Setup

```kotlin
// build.gradle
implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")     // 3D
implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")    // AR + 3D
```

---

## Core remember hooks

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val materialLoader = rememberMaterialLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

val model = rememberModelInstance(modelLoader, "models/file.glb")  // null while loading
val env = rememberEnvironment(environmentLoader) {
    environmentLoader.createHDREnvironment("environments/sky.hdr")
        ?: createEnvironment(environmentLoader)
}

val cameraManipulator = rememberCameraManipulator()  // optional: SceneView orbits by default; pass one to tune it (inertia = Inertia.None stops dead)
val mainLight = rememberMainLightNode(engine) { intensity = 100_000f }
val cameraNode = rememberCameraNode(engine) { position = Position(0f, 2f, 5f) }
val viewNodeManager = rememberViewNodeManager()
```

---

## SceneView

Inside a scrolling list, pager or draggable bottom sheet, set
`disallowParentIntercept = true` to keep touches that start on the scene with the scene
until the finger lifts or the stream is canceled. The default (`false`) lets the parent
intercept drags. Changes apply to the next touch stream. This option is specific to Android
`SceneView` and works with both surface types.

An `isEditable = true` node absorbs touches instead of moving the camera, including
double-tap zoom. Keep a display-only subject non-editable if dragging it should orbit the camera.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraManipulator = cameraManipulator,    // optional, orbit/pan/zoom by default; null turns gestures off
    cameraNode = cameraNode,                  // OR fixed camera
    environment = env,
    mainLightNode = mainLight,
    surfaceType = SurfaceType.Surface,        // or TextureSurface
    isOpaque = true,
    viewNodeWindowManager = viewNodeManager,  // for ViewNode
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { event, node -> },
        onDoubleTap = { event, node -> },
        onLongPress = { event, node -> }
    ),
    onTouchEvent = { event, hitResult -> false },
    onFrame = { frameTimeNanos -> }
) {
    // SceneScope — declare nodes here
}
```

### Change the visible area without resizing

Keep `SceneView` full size and animate `contentPadding`; never resize the composable for a
full-screen toggle or an animated bar (surface/swap-chain resizing can flash a black band).

```kotlin
val covered by animateDpAsState(if (panelOpen) panelHeight else 0.dp)
SceneView(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = covered),
) { /* nodes */ }
```

When an opaque surface covers every padded pixel (no scrim, no rounded corners showing the
scene through), add `clipToContentPadding = true` so the GPU skips the hidden pixels.

`clipToContentPadding` defaults to `false`: the camera scales/shifts and the whole surface is
rendered. Opt in to skip hidden GPU pixels, including dynamic resolution and post-processing
outside the visible rectangle. The viewport uses rounded pixel edges and stays at least 1 × 1;
its aspect drives framing, with identity camera scaling/shift. Outside pixels are undefined.
Zero padding restores the full viewport. Picking uses full-view pixels (top-left); camera
`viewToWorld` / `worldToView` / `viewToRay` retain normalized full-view coordinates (bottom-left).
AR cameras ignore padding and clipping. The Compose Multiplatform façade does not expose these
Android options.

---

## Automatic placement (recommended)

`AutoPlacementScene` places one object per request. With camera tracking active, it checks
the center ray, then visible plane centers inside their polygons, at 0.25–3 m. By default,
`SURFACE` tries an estimated floor after 600 ms of tracked search without a usable upward-facing
plane. Set `placement.estimatedFallbackMillis = null` to wait for a detected surface.
`WALL` always waits for a wall.

A world anchor holds the estimate when you pan away. The model eases onto a plane under
the object or a refined world anchor. After five seconds without refinement it keeps the
estimated height. A settled estimate has both `placement.isEstimated` and `placement.isSettled`
set to `true`. Use `result.planeOrNull` even for `SURFACE` and read `result.anchor` at the
point of use because refinement, dragging and Recenter can replace it.

Call `placement.recenter()` to queue a move in front of the camera on a tracked or estimated
floor. It returns `false` for walls, without a placement or when camera tracking is lost.
There is no reticle. Surface marks appear during discovery and adjustment, then fade (`placement.guide`).

```kotlin
import io.github.sceneview.ar.*

val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val model = rememberModelInstance(modelLoader, "models/khronos_toy_car.glb")
val placement = rememberAutoPlacementState()
AutoPlacementScene(
    assetReady = model != null,
    state = placement,
    engine = engine,
    modelLoader = modelLoader,
    surface = PlacementSurface.SURFACE, // WALL accepts vertical planes, depth hits, and floor-seam walls
    onPlaced = { result -> /* result.anchor, result.planeOrNull, result.pose */ },
) { result ->
    model?.let { AutoPlacementModel(result, placement, it, scaleToUnits = 0.3f) }
}
// Explicit reset retains the asset and the camera session:
// placement.resetPlacement(android.os.SystemClock.uptimeMillis())
```

`AutoPlacementModel` grounds the complete model bounds, preserves the contact pivot
while rotating/scaling, and allows dragging up to 5 m on an estimated floor. On detected
horizontal planes, drags stay inside polygons within 3 m by default.

By default, the model keeps its authored size in meters (**Actual size**, as in AR Quick Look
and Scene Viewer).
`scaleToUnits = 0.3f` fits the longest dimension into 0.3 m (**Preview size**, the default
up to 4.72) for assets whose units are unknown. Without `scaleToUnits`, a model longer
than 10 m (a file in centimeters) first shows fitted into 1 m, not at real size;
`size = PlacementSize.RealWorld` trusts the authored meters. Scale limits are 25–400% of that base by default;
set `AutoPlacementState.scaleRange` (default `0.25f..4f`) to widen them, e.g. `0.25f..16f` for a
1:16 miniature that may be pinched up to real size. `AutoPlacementState.cameraHeight` is the
tracked camera's world height in meters (`null` until it tracks).

To name the choice, pass `size = PlacementSize.RealWorld` (authored meters, never rescaled:
a 1 m cube is 1 m) or `size = PlacementSize.FitInto(0.3f)` (longest authored axis, before
`assetRotation`, fitted into that many meters) instead of `scaleToUnits`. Either way the
bottom-center rests on the contact point and the model's dimensions are published in meters:
`AutoPlacementState.baseSize` (width, height, depth at 100 % of the axis-aligned box after
`assetRotation`, so with `FitInto` its largest side is the target only for multiples of 90°:
a 1 m cube at `FitInto(1f)` turned 45° about Y is about 1.41 × 1 × 1.41 m; `null` until the
frame after the model appears, and for an empty asset), `placedSize` (`baseSize * scaleFactor`,
following the pinch) and `isAtRealWorldSize` (authored size — `RealWorld`, or the default when the 10 m rule does not apply — and exactly 100 %). Let the user pick
a size with `state.baseSize?.let { state.scaleTo(2f / it.y) }` (2 m tall). `scaleTo` clamps to
`scaleRange` (25–400 % by default) without notice and does nothing while `allowsScaling` is
`false`: a 0.3 m preview asked for 2 m needs ×6.7 and stops at 1.2 m, so widen `scaleRange`
(e.g. `0.25f..16f`) first.

For asynchronous selection, call `placement.selectModel()` before loading and attach
only while `placement.acceptsAsset(ticket)` is true. Keep the previous rendered model
until its replacement succeeds. Observe `placement.phase`; use `requestPlacement()`,
`resetPlacement(nowMillis)` and `keepScanning(nowMillis)` for explicit actions. Reset
removes the wrapper-owned anchor without restarting the camera. Interruption freezes
manipulation and recovers the existing placement; it does not arm a new request.
`onARCoreAvailability`, `onTrackingFailureChanged`, and `onSessionFailed` expose
capability, tracking, and camera failures. Copy, permissions, asset selection and
semantic haptics belong to the app. On Android, `AutoPlacementScene` clears a cold-start
`CAMERA_ERROR` when the session resumes successfully, preserving the pending placement.
Hosts driving `AutoPlacementState` directly should call `cameraResumed()` from
`onSessionResumed` to do the same.

`PlacementPhase` states: `INITIALIZING`, `SCANNING`, `NO_SURFACE`,
`PLACED`, `ADJUSTING`, `TRACKING_LOST`, `RECOVERING`, `RECOVERY_FAILED`, `CAMERA_ERROR`.
The no-surface and recovery deadlines are both ten seconds. A controller manages one
object; repeated requests while placed are ignored. Multi-object hosts explicitly own
separate requests/controllers; tapping empty space never places.

**Manual-placement compatibility:** `PlacementScene`, `WallPlacementScene`
(`WallPlacement`), `ReticleNode` and the placement-reticle options remain
manual-placement APIs. Their published defaults and tap behavior are unchanged. Use
them for deliberate manual interactions or diagnostics; new placement flows should
use `AutoPlacementScene`.


### Direct wall placement

Use `surface = PlacementSurface.WALL`: plane finding runs in `HORIZONTAL_AND_VERTICAL`
mode with `DepthMode.AUTOMATIC` enabled (no placement tap). It accepts vertical planes
(including hits up to 1 m outside the polygon), depth hits on upright surfaces, and walls
inferred from the floor↔wall seam. For depth or floor-seam hits there is no ARCore plane
(`result.planeOrNull` is `null`; reading `result.plane` throws).
New plane detections never move a standing object; drag to a valid alternative wall or
reset explicitly. Tracking loss retains that placement and enters recovery.

Author wall models with **+Y up and +Z front** (or supply `assetRotation`).
`AutoPlacementModel` puts the bounding box's back and bottom at the contact pivot and
faces its front toward the camera side of the wall, even if the detected normal points
away. Drag projects the grab offset into the destination wall and validates its polygon;
twist rotates in the wall plane; pinch preserves contact within `scaleRange` (25–400% of the base size by default).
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

Selected-object accessibility alternatives share the gesture constraints:
`placement.moveBy(x, y)` moves in meters right/up on a wall, `rotateBy(degrees)` twists
around its normal, and `scaleTo(factor)` changes its base-size multiplier.
`scaleFactor` is observable. Keep these controls in a sheet, with **Reset placement**.

## ARSceneView (low-level / manual placement)

Camera-image ML pipelines place a result by casting a world ray, not through the screen:
capture `camera.pose` and `camera.imageIntrinsics` with the CPU image, map the detector's
output pixel back to the unrotated image with
`DetectorImageMapping(imageSize, rotationDegrees).detectorPixelToImagePixel(x, y)`, then
`frame.hitTest(origin, 0, direction, 0)` on a later frame.

```kotlin
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    planeRenderer = true,
    sessionConfiguration = { session, config ->
        config.depthMode = Config.DepthMode.AUTOMATIC
        // ENVIRONMENTAL_HDR is the v4.3.0+ library default — pre-set BEFORE this callback.
        // Override only to opt back into AMBIENT_INTENSITY for the cost profile.
    },
    sessionFeatures = setOf(),  // e.g., Session.Feature.FRONT_CAMERA
    // fillLightNode = null,     // v4.3.0+: pass null to disable the dual-light AR baseline
    cameraExposure = null,      // null = default (recommended); absolute exposure scale, NOT EV stops
    flashMode = Config.FlashMode.OFF,  // v4.11+: Config.FlashMode.TORCH for low-light tracking
    // playbackDataset = file,      // v4.0.8+: replay a recorded MP4 (File)
    // playbackDatasetUri = uri,    // v4.11+ scoped-storage equivalent (mutually exclusive)
    onSessionUpdated = { session, frame -> },
    onSessionFailure = { failure ->     // v4.11+: typed exhaustive when
        when (failure) {
            is ARSessionFailure.ArCoreNotInstalled -> { /* install ARCore */ }
            is ARSessionFailure.CameraNotAvailable -> { /* camera busy — close other camera apps */ }
            // ... see ARSessionFailure for the full sealed hierarchy. Prefer an exhaustive
            // `when` with NO `else` branch so the compiler flags new failure modes;
            // an `else ->` silently swallows future subtypes (llms-full.txt § Error Handling).
            else -> { /* fallback while prototyping only */ }
        }
    },
    // Return true only to consume the event: it then never reaches the nodes' gestures nor
    // onGestureListener. Place models from onGestureListener's onSingleTapConfirmed instead.
    onTouchEvent = { event, hitResult -> false }
) {
    // ARSceneScope — declare AR nodes here
}
```

### Session lifecycle

`ARSceneView` follows `LocalLifecycleOwner` by default. Inside a `NavHost` that is the
destination, which stops the camera as soon as the exit transition starts: the last camera image
stays frozen on screen while the screen animates out. Opt in to the host activity's lifecycle
for an AR destination with transitions:

```kotlin
ARSceneView(lifecycle = rememberHostLifecycle())   // camera live through enter/exit transitions
```

Keep the default where the AR screen stays composed but hidden (a `ViewPager2` page, a screen
under a full-screen `dialog()`): with the host lifecycle the camera would stay on there. Two
`ARSceneView`s resumed at once share the single camera: the last one to resume runs.

### Recording / playback

```kotlin
val recorder = rememberARRecorder()
val status by rememberARPlaybackStatus(arSession)   // v4.11+: PlaybackStatus as State

ARSceneView(
    playbackDatasetUri = pickedUri,                 // scoped-storage Uri
    onSessionUpdated = { s, _ -> recorder.recordFrame(s) },
    onPlaybackFailed = { e -> /* MP4 unreadable */ },
) { /* DSL */ }
```

**Two different "recordings" — pick by what you capture:**

- **`SceneRecorder`** (`sceneview`, works on `ARSceneView` too) — a **photo or MP4 of the rendered
  scene**: exactly what Filament draws (in AR, camera feed + virtual content composited), no Compose
  UI. In-app, no MediaProjection consent dialog / foreground service. Share-ready.
- **`ARRecorder`** (above, `arsceneview` only) — records an **ARCore session dataset** (raw sensor
  streams) for **replay** through `playbackDataset` — a debugging tool, not a video.

```kotlin
val recorder = rememberSceneRecorder()                  // io.github.sceneview.capture
ARSceneView(surfaceMirrorer = recorder.surfaceMirrorer) { /* DSL */ }   // or SceneView(…)

scope.launch { recorder.savePhoto() }                   // full-res PixelCopy → JPEG (or PNG), File?
recorder.startRecording(                                 // H.264 MP4, 1080p30 by default, main thread
    settings = VideoSettings(recordAudio = true, maxDurationMillis = 30_000),  // mic needs RECORD_AUDIO
)
recorder.stopRecording()                                 // SceneRecording? (file, size, duration)
recorder.overlay = CaptureOverlay { canvas, width, height -> /* watermark, photo + video (API 29+) */ }
```

Lower level: `rememberSurfaceMirrorer()` + `startMirroring(surface, width, height)` (any thread) /
`stopMirroring(surface)` (main thread) mirrors the frames to your own encoder surface.

### Camera exposure override

`cameraExposure` is Filament's **absolute exposure scale** (the single-`Float` `setExposure`
overload — `1.0 ≈ ISO 100 ≈ EV 0`). It is **NOT a signed EV-stop bias**: negative values clamp
to zero and render a fully black framebuffer. Realistic range is roughly `0.05`–`16`.

```kotlin
// Brighten a too-dark camera preview
ARSceneView(
    cameraExposure = 2.0f   // > 1.0 = brighter, < 1.0 = darker, null = default (recommended)
) { }

// Darken a washed-out preview
ARSceneView(
    cameraExposure = 0.5f   // NEVER pass a negative value — it clamps to a black frame
) { }
```

Prefer leaving it `null` — the default AR camera tuning is correct for both back- and
front-camera sessions. Note: the end-of-life **iOS** package's `ARSceneView(cameraExposure:)` is a
different mechanism (EV-stop post-process via CIColorControls) — do not copy values across platforms.

---

## Node types — 3D

| Node | Key Parameters |
|---|---|
| `ModelNode` | `modelInstance`, `scaleToUnits`, `centerOrigin`, `position`, `rotation`, `isEditable`, `autoAnimate`, `animationName`, `animationLoop` |
| `CubeNode` | `size: Size`, `materialInstance` |
| `SphereNode` | `radius: Float`, `materialInstance` |
| `CylinderNode` | `radius`, `height`, `materialInstance` |
| `PlaneNode` | `size: Size`, `materialInstance` |
| `LightNode` | `type: LightManager.Type`, `apply = { intensity(); color(); castShadows() }` |
| `ImageNode` | `imageFileLocation` / `imageResId` / `bitmap`, `size` |
| `VideoNode` | `videoPath` (asset path or URL, with `autoPlay`, `isLooping`, `onError`) / `player: MediaPlayer` (advanced), `chromaKeyColor`, `size` |
| `ViewNode` | `windowManager`, `unlit`, `position`, `rotation`, `scale`, `isVisible`, `cameraPositionProvider`, `viewContent: @Composable () -> Unit` |
| `TextNode` | `text`, `fontSize`, `textColor`, `backgroundColor`, `typeface`, `widthMeters`, `heightMeters`, `cameraPositionProvider` |
| `BillboardNode` | `bitmap`, `widthMeters`, `heightMeters`, `cameraPositionProvider` |
| `LineNode` | `start`, `end`, `materialInstance` |
| `PathNode` | `points: List<Position>`, `closed`, `materialInstance` |
| `DynamicSkyNode` | `timeOfDay` (0-24), `turbidity`, `sunIntensity` |
| `FogNode` | `view`, `density`, `height`, `color`, `enabled` |
| `ReflectionProbeNode` | `filamentScene`, `environment`, `position`, `radius`, `cameraPosition` |
| `PhysicsNode` | `node`, `restitution`, `linearVelocity`, `floorY`, `radius` (`floorProvider` and `gravity` require explicit `import io.github.sceneview.node.PhysicsNode`; `mass` overload is deprecated — no-op) |
| `MeshNode` | `primitiveType`, `vertexBuffer`, `indexBuffer`, `materialInstance` |
| `Node` | `position`, `rotation`, `scale` + child content |
| `SecondaryCamera` | `apply` — non-active camera (formerly `CameraNode`) |

---

## Node types — AR

| Node | Key Parameters |
|---|---|
| `AnchorNode` | `anchor: Anchor` + child content |
| `HitResultNode` | `xPx`, `yPx` + child content (reticle) |
| `AugmentedImageNode` | `augmentedImage` + child content |
| `AugmentedFaceNode` | `augmentedFace`, `meshMaterialInstance` |
| `CloudAnchorNode` | `anchor`, `cloudAnchorId`, `onHosted` + child content |

---

## Common node properties

```kotlin
node.position = Position(x, y, z)      // meters
node.rotation = Rotation(x, y, z)      // degrees
node.scale = Scale(x, y, z)            // multiplier
node.isVisible = true
node.isEditable = true                 // pinch-scale, drag-move, rotate
node.editingInertia = Inertia.None     // stop dead on release (default: a flick coasts)
node.isTouchable = true
node.onSingleTapConfirmed = { event -> true }
node.onFrame = { frameTimeNanos -> }

// Smooth movement
node.transform(position = Position(2f, 0f, 0f), smooth = true, smoothSpeed = 5f)
node.lookAt(targetNode)

// Animation
node.animateRotations(Rotation(0f), Rotation(y = 360f)).also {
    it.duration = 2000
    it.repeatCount = ValueAnimator.INFINITE
}.start()
```

---

## Math types

```kotlin
import io.github.sceneview.math.*

Position(x = 0f, y = 1f, z = -2f)     // Float3, meters
Rotation(x = 0f, y = 90f, z = 0f)     // Float3, degrees
Scale(1.5f)                             // uniform
Scale(x = 2f, y = 1f, z = 2f)         // non-uniform
Direction(x = 0f, y = 1f, z = 0f)     // unit vector
Size(x = 1f, y = 0.5f, z = 0f)        // Float3 — dimensions in meters
```

---

## Resource loading

```kotlin
// Composable (preferred)
val model = rememberModelInstance(modelLoader, "models/file.glb")

// Imperative
val model = modelLoader.loadModelInstance("models/file.glb")   // suspend — call from a coroutine
modelLoader.loadModelInstanceAsync("models/file.glb") { instance -> }

// Environment
environmentLoader.createHDREnvironment("environments/sky.hdr")
environmentLoader.createKTX1Environment(iblAssetFile = "environments/studio_ibl.ktx")

// Material
materialLoader.createColorInstance(Color.Red)
```

### Custom 3D content

Authoring your own model? See the [Blender pipeline recipe](recipes/blender-pipeline.md):
export `.glb` from Blender and load it on Android, Android TV, web or desktop.

### Thumbnails (off screen, no view)

```kotlin
// @OptIn(ExperimentalSceneViewApi::class)
val snapshot = rememberModelSnapshot(engine)                  // one per screen: queue + cache
val thumb: ModelThumbnailState = rememberModelThumbnail(snapshot, "models/file.glb", size = 96.dp)
thumb.bitmapOrNull()?.let { Image(it, contentDescription = null) }   // Loading / Ready / Failed

val bitmap: Bitmap? = snapshot.snapshot("models/file.glb", width = 512)   // suspend
snapshot.snapshot("models/file.glb", 512, options = ModelSnapshotOptions(yawDegrees = 210f))
```

Framed whole on its bounding box, three-quarter view from slightly above, transparent
background. Requests render one model at a time; each costs the main thread a model load
(texture upload included), so a grid drops frames while it fills. Results are cached;
failures (unloadable, empty box, `KHR_mesh_quantization`, nothing drawn) are `Failed(reason)`.

---

## Threading rules

| Safe | Unsafe |
|---|---|
| `rememberModelInstance(...)` | `modelLoader.createModelInstance(...)` on IO |
| `loadModelInstanceAsync(...)` | `materialLoader.createMaterial(...)` on IO |
| Any composable in `SceneView { }` | Direct Filament API on background thread |

**Rule:** Filament JNI = main thread only. `remember*` hooks handle this for you.

---

## AR debug — Rerun.io

Stream ARCore frames into the [Rerun](https://rerun.io) viewer for
scrub-and-replay debugging.

```kotlin
import io.github.sceneview.ar.rerun.rememberRerunBridge

@Composable
fun ARDebugScreen() {
    val bridge = rememberRerunBridge(rateHz = 10, enabled = BuildConfig.DEBUG)
    ARSceneView(onSessionUpdated = { s, f -> bridge.logFrame(s, f) })
}
```

The sidecar script is in the repository at
[`samples/android-demo/tools/rerun-bridge.py`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/tools/rerun-bridge.py).

| Mode | Sidecar command | Shareable? |
|---|---|---|
| Live | `python rerun-bridge.py` | No — viewer is local-only |
| Save | `python rerun-bridge.py --save` | Yes — writes a `.rrd` file |

**Save & Share** trigger from the app:

```kotlin
bridge.requestSaveAndShare { result ->
    // result.path     -> /Users/dev/.sceneview/recordings/<ts>.rrd
    // result.viewerUrl -> null (local save; host the file before sharing a link)
    // result.events   -> 1234
}
```

Drop the saved `.rrd` onto **<https://sceneview.dev/rerun/>** to scrub
the AR session frame-by-frame in any browser — no install required, no
re-hosting needed for local inspection. To share with a remote teammate,
host the file at an https address that ends in `.rrd` and send them
**`https://sceneview.dev/rerun/?url=<encoded-public-url>`**. The host
has to allow cross-origin requests (CORS): a public GitHub repository's
`raw.githubusercontent.com` link and GitHub Pages do, a GitHub release asset
does not; an R2 or S3 bucket does with a CORS rule that
allows `https://sceneview.dev`.

---

## Spatial audio & haptic — cross-platform availability

v4.12.0 shipped Spatial Audio and Haptic Feedback. Both have
real implementations on **Android and the web** — they are *not* Android-only —
each using the platform-native audio / vibration backend. The iOS column describes the
end-of-life SwiftUI package:

| Feature | Android | Web (`sceneview-web`) | iOS (end of life) |
|---|---|---|---|
| **Spatial Audio** | `SpatialAudioNode(source = …)` composable | `io.github.sceneview.web.audio.SpatialAudioNode` — a real Kotlin/JS class backed by the Web Audio `PannerNode` (HRTF panning + distance falloff). Load assets with `loadAudioSource(url)` / `loadAudioSourcePromise(url)`; drive the listener with `setSpatialAudioListenerPose(...)`. **Exposed to Kotlin/JS consumers** — it is *not* `@JsExport`-ed to a plain-JavaScript `sceneview.js` global (the module uses `suspend`, `external` Web Audio declarations and a `sealed interface`, none `@JsExport`-compatible). | `SpatialAudioNode.spatial(...)` |
| **Haptic Feedback** | `rememberHapticFeedback()` → `SceneViewHaptic` | `io.github.sceneview.web.haptic.SceneViewHaptic` — semantic presets via the [Web Vibration API](https://developer.mozilla.org/docs/Web/API/Navigator/vibrate) (`navigator.vibrate`). **`@JsExport`-ed** — callable from plain JavaScript as `sceneview.haptic.light()` / `.success()` / `.continuous(intensity, durationMs)` etc. Durations only — `intensity` is accepted for cross-platform parity but ignored at runtime (the Vibration API has no amplitude control). Silent no-op on browsers without `navigator.vibrate` (most desktop, Safari iOS). | `SceneViewHaptic()` (Core Haptics) |

See the [end-of-life policy](https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md) for the status of the iOS column.

---

## Apple, Flutter and React Native

End of life at 4.68.0: see [End of life](end-of-life.md).
