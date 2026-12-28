---
title: API Cheatsheet — SceneView Android
description: "Quick reference for SceneView's most-used Android APIs: composable nodes, resource loading, camera, gestures and AR."
---

# API Cheatsheet

A quick reference for SceneView's most-used APIs. Print it, pin it, keep it next to your keyboard.
Nodes need no import inside `SceneView { }` and `ARSceneView { }`. The package of every other name is
in [`llms-full.txt`](https://sceneview.dev/llms-full.txt), under “Imports”.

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
val env = rememberHDREnvironment(environmentLoader, "environments/sky.hdr")  // null while loading, or if the file is missing
    ?: rememberEnvironment(environmentLoader)                                // the built-in studio light

val cameraManipulator = rememberCameraManipulator()  // optional: SceneView orbits by default; pass one to tune it (inertia = Inertia.None stops dead)
val mainLight = rememberMainLightNode(engine) { intensity = 20_000f }  // lux, 10,000 by default
val cameraNode = rememberCameraNode(engine) { position = Position(0f, 2f, 5f) }
```

---

## SceneView

Inside a scrolling list, pager or draggable bottom sheet, set
`disallowParentIntercept = true` to keep touches that start on the scene with the scene
until the finger lifts or the stream is canceled. The default (`false`) lets the parent
intercept drags. Changes apply to the next touch stream. This option is specific to Android
`SceneView` and works with both surface types.

From 4.87, add `ViewNode { Text("Hello") }` inside either scene to put Compose UI in 3D.

An `isEditable = true` node absorbs touches, on it or on a node inside it, instead of moving the camera,
including the close-up/home double-tap. Keep a display-only subject non-editable if dragging it should orbit the camera.

```kotlin
SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = rememberCameraNode(engine) { position = Position(0f, 2f, 5f) },  // the orbit starts there
    // cameraManipulator = null,              // orbit, pan and zoom by default; null turns them off
    environment = rememberEnvironment(environmentLoader),
    mainLightNode = rememberMainLightNode(engine) { intensity = 20_000f },
    surfaceType = SurfaceType.Surface,        // or TextureSurface
    isOpaque = true,
    onTap = { hit -> println(hit.node?.name to hit.worldPosition) }, // 4.88
    onGestureListener = rememberOnGestureListener(
        onDoubleTap = { event, node -> },
        onLongPress = { event, node -> }
    ),
    onTouchEvent = { event, hitResult -> false },
    onFrame = { frameTimeNanos -> }
) {
    // SceneScope — declare nodes here
}
```

**[Fly the camera](recipes/camera-path.md) (4.88).** Use `val player = rememberCameraPathPlayer(path)`
and `SceneView(cameraPath = player)`. A paused `player.seekTo(seconds)` redraws the view.
Use `cameraPath = player.takeUnless { it.isFinished }` to glide back to orbit controls after an intro.

**[Draw under a finger](recipes/finger-drawing.md) (4.88).** Import `io.github.sceneview.utils.screenToPlane`.
`view.screenToPlane(x, y, through = node.worldPosition)` returns a world point at the node's depth or
`null` on a miss in 3D or AR. For a centered 3D sketch use `through = Position()`.

### Put a model in your screen

```kotlin
SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
    ModelNode("models/chair.glb", scaleToUnits = 1f) // from 4.88
}
```

The path also accepts `animationName`, `animationSpeed`, `animationLoop`, `onPartTap` and `apply`. A trailing block adds children. Pass `onState` by name for `Loading`, `Available` or `is AssetLoadState.Failed` with `error`. Clear any indicator when removing the node. Canceled loads send no final event.

For earlier versions or access to the instance, use `rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }` inside the scene.

Your background shows behind the model, a soft shadow lies under it, and the camera starts
three-quarters above it. Without `stage`, the scene is opaque black, front-on.

From 4.88, a light, an environment or a camera of your own replaces that part and keeps the rest.
Before, any of them turned the stage off. If the scene has its own floor, write
`SceneStage(groundShadow = false)`.
If your app forces a dark or a light theme, say it: `SceneStage(darkBackground = true)`.

### Change the visible area without resizing

Keep `SceneView` full size and animate `contentPadding`; never resize the composable for a
full-screen toggle or an animated bar (surface/swap-chain resizing can flash a black band).

```kotlin
import androidx.compose.animation.core.animateDpAsState

var panelOpen by remember { mutableStateOf(false) }
val covered by animateDpAsState(if (panelOpen) 320.dp else 0.dp)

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

From **4.88**, import `io.github.sceneview.ar.AutoPlacementScene` and call
`AutoPlacementScene("models/chair.glb")`. Attach a note with `AutoPlacementScene(path) { Hotspot(Position(y = 0.45f), "Seat") }`. Use the full form below for custom session
settings, exposure, walls or earlier versions.

`AutoPlacementScene` places one object per request once the asset and camera tracking
are ready. The default `SURFACE` flow checks the center ray and visible plane centers
for a floor or table 0.25–3 m away. After 600 ms of tracked search without a usable
plane it tries an estimated floor. Set `state.estimatedFallbackMillis = null` to wait
for a detected plane. `WALL` always waits for a wall.

Drag, twist and pinch anywhere on screen. Double-tap to switch between 100% and the
last resized scale. Automatic placement has no reticle. The footprint ring appears only
during adjustment. Surface marks fade over about 0.4 s after placement or release.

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
    val instance = rememberModelInstance(modelLoader, "models/chair.glb")
    val state = rememberAutoPlacementState()

    AutoPlacementScene(
        assetReady = instance != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
        objectExposure = 1f,  // Optional from 4.86. One stop brighter in a dim room.
    ) { placement ->
        instance?.let { AutoPlacementModel(placement, state, it) }
    }
}
```

**Read the current anchor.** A world anchor holds an estimate when you pan away. The
model eases onto a refined world anchor or a plane under the object. After five seconds
of eligible tracking time without either, it keeps its estimated height. Gestures,
interrupted moves, tracking loss, session pauses and frame gaps over 250 ms pause the clock.
A refined world anchor or timed-out estimate can be both `state.isEstimated` and
`state.isSettled`. The Cloud Anchors demo never hosts an estimate.

`onPlaced` fires once. Read `result.anchor` and `result.planeOrNull` at the point of use
because refinement, dragging and Recenter can replace them. Even for `SURFACE`,
`result.plane` throws when the placement is estimated.

**Recenter.** `state.recenter()` queues a move in front of the camera on a tracked or
estimated floor. It returns `false` for walls, missing placements or unavailable tracking.
Camera tracking loss cancels a queued move silently. After two seconds or five failed
attempts, the object stays put. Call `ARHapticFeedback(state)` for
`ARHapticEvent.InvalidMove` feedback on failure.

**Floor dragging.** Detected surfaces limit drags to polygons within 3 m. Set
`state.allowsOffPolygonFloorDrag = true` only for floors. The object can then slide
past the edge at the same height up to 5 m away on the lowest tracked upward-facing
plane at least 1 m below the camera. A low table can qualify before the floor is visible.
An estimated floor has no polygon and allows dragging up to 5 m either way.

**After release (4.86).** You can drag a lamp from the floor onto a table. Flick it
toward the edge and it stops at the last spot on the table, even if ARCore sees the
floor behind it. The same drag limits apply after release. With
`allowsOffPolygonFloorDrag` enabled, a chair sliding across the floor can keep going
past the detected patch. A picture can slide along a wall and stops at a corner.

**Shadows and depth.** A soft contact shadow grounds floor and tabletop models, including beyond
the polygon. It is on by default from 4.83.0; on 4.81 and 4.82, set `state.showsContactShadow = true`. Pass
`groundShadows = true` to add the light-driven shadow: one `ShadowReceiverPlane` per tracked
plane after placement, including during adjustment. The marks receive no shadows.

**Walking into the object (from 4.83.0).** `state.isCameraTooClose` is `true` once the phone is closer than 15 cm
to the object's bounding box (less for a small object), until twice that distance; never for a car
or a room, which a person fits in, even with the phone in it. Set `state.hidesWhenTooClose = true` to hide the object meanwhile.
Keep it off for a sofa or a chair: the air above the seat is inside the box.

On supported devices, `state.showsPlaneGuide = true` requests depth for surface marks
throughout the session. Fading the marks stops sampling without changing ARCore depth.
A `sessionConfiguration` callback takes over and starts with depth disabled for `SURFACE`.
For model occlusion, set `config.depthMode = Config.DepthMode.AUTOMATIC` there and
enable `cameraStream.isDepthOcclusionEnabled`.

`AutoPlacementModel` keeps the model in contact with the surface as it rotates and scales.
By default, `scaleToUnits` is `null` and the model keeps its authored dimensions in meters
(**Actual size**). If the longest side exceeds 10 m, as when a file uses centimeters by
mistake, the default fits it into 1 m. Pass `size = PlacementSize.RealWorld` to keep even
large models at actual size. For a 30 cm preview, pass `size = PlacementSize.FitInto(0.3f)`
or `scaleToUnits = 0.3f`.

`state.scaleRange` defaults to `0.25f..4f` (25–400% of the base size). `state.cameraHeight`
is the camera's world height in meters, or `null` until tracking starts.

Pass either `size` or `scaleToUnits`. The fit uses the longest authored axis before
`assetRotation`. The bottom-center stays on the contact point.

- `state.hasPlacement` is `true` while an object is placed (there is no `isPlaced` property).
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

For asynchronous selection, save `val ticket = state.selectModel()` before loading and attach
only while `state.acceptsAsset(ticket)` is true. Keep the previous rendered model
until its replacement succeeds. Observe `state.phase`; use `requestPlacement()`,
`resetPlacement(nowMillis)` and `keepScanning(nowMillis)` for explicit actions. Reset
removes the wrapper-owned anchor without restarting the camera. Interruption freezes
manipulation and recovers the existing placement; it does not arm a new request.
`onARCoreAvailability`, `onTrackingFailureChanged`, and `onSessionFailed` expose
capability, tracking, and camera failures. Copy, permissions, asset selection and
semantic haptics belong to the app. On Android, `AutoPlacementScene` clears a cold-start
`CAMERA_ERROR` when the session resumes successfully, preserving the pending placement.
Hosts driving `AutoPlacementState` directly should call `cameraResumed()` from
`onSessionResumed` to do the same. A camera frame also ends `CAMERA_ERROR`: a camera slower
than your `cameraFailed()` deadline recovers by itself. After `onSessionFailed`, the phase
is `CAMERA_ERROR` and `hasCameraFrame` is `false` until the session delivers a new frame.

`PlacementPhase` states: `INITIALIZING`, `SCANNING`, `NO_SURFACE`,
`PLACED`, `ADJUSTING`, `TRACKING_LOST`, `RECOVERING`, `RECOVERY_FAILED`, `CAMERA_ERROR`.
The no-surface and recovery deadlines are both ten seconds. A controller manages one
object; repeated requests while placed are ignored. Multi-object hosts explicitly own
separate requests/controllers; tapping empty space never places.

**Manual placement.** `PlacementScene` and `WallPlacementScene` are deprecated with a
warning. Existing flows that need multiple objects placed by tap can keep using them.
The manual `PlacementScene` reticle hides within 15 cm of a visible anchor after placement
and returns when aimed elsewhere. With `planeRenderer = true` and no session callback,
implicit depth stays active for the marks throughout the session on supported devices.
See [From PlacementScene to AutoPlacementScene](migration.md#from-placementscene-to-autoplacementscene).

### Direct wall placement

Pass `surface = PlacementSurface.WALL` to place on a wall without a tap. The scene uses
`HORIZONTAL_AND_VERTICAL` plane finding and requests `DepthMode.AUTOMATIC` where supported.
It accepts vertical planes (including hits up to 1 m outside the polygon), depth hits on
upright surfaces, and walls inferred from the floor–wall seam. Read `result.planeOrNull` in
`onPlaced`. It returns `null` for depth hits, inferred walls and estimated floors. Reading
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

For procedural geometry, `AutoPlacementNode(placement, state) { opacity -> … }` uses
that same gesture hierarchy. Supply content already sized (demo: 0.3 m longest dimension),
with bottom at y=0 and back at z=0. Mark selectable children editable, but disable their
individual position/rotation/scale editing so gestures reach the contact pivot. Apply
`opacity` to transparent materials for the 300 ms placement/tracking fade.

Selected-object accessibility alternatives share the gesture constraints:
`state.moveBy(x, y)` moves in meters right/up on a wall, `rotateBy(degrees)` twists
around its normal, and `scaleTo(factor)` changes its base-size multiplier.
`scaleFactor` is observable. Keep these controls in a sheet, with **Reset placement**.

## ARSceneView (low-level / manual placement)

With no `depthMode` or `sessionConfiguration`, supported devices request depth for visible
marks until the session closes. Set `planeDepthOcclusion = false` from the start to opt out. Raw hit tests can include `DepthPoint`.
To occlude models, explicitly enable depth and set `sceneUnderstanding = SceneUnderstanding(occlusion = true)`.
For ground shadows, add one `ShadowReceiverPlane` per tracked plane regardless of mark visibility.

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
    objectExposure = 0f,        // 4.86+ · stops for lit objects, also on AutoPlacementScene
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
    // onGestureListener. For tap placement in 4.88 use ARSceneView(onTap = { hit -> … }).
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
val recorder = rememberARRecorder()   // recorder.start(file), then recorder.stop()
ARSceneView(onSessionUpdated = { session, _ -> recorder.recordFrame(session) }) { /* nodes */ }
```

```kotlin
@Composable
fun ARReplay(recording: Uri) {
    var session by remember { mutableStateOf<Session?>(null) }
    val status by rememberARPlaybackStatus(session)     // PlaybackStatus as State

    ARSceneView(
        playbackDatasetUri = recording,                 // or playbackDataset = a File
        onSessionCreated = { session = it },
        onPlaybackFailed = { e -> /* MP4 unreadable */ },
    ) { /* nodes */ }
}
```

**Two different "recordings" — pick by what you capture:**

- **`SceneRecorder`** (`sceneview`) saves a **photo or MP4** of what Filament renders in
  `SceneView`, `ARSceneView` or `PlacementScene`. From 4.85, you can also pass
  `surfaceMirrorer = recorder.surfaceMirrorer` to `AutoPlacementScene` to record the camera feed
  before placement and the model as it appears. Coaching and other Compose overlays stay out of
  the capture. No MediaProjection consent dialog or foreground service is needed.
- **`ARRecorder`** (above, `arsceneview` only) — records an **ARCore session dataset** (raw sensor
  streams) for **replay** through `playbackDataset` — a debugging tool, not a video.

```kotlin
import io.github.sceneview.capture.VideoSettings
import io.github.sceneview.capture.rememberSceneRecorder

val recorder = rememberSceneRecorder()
val scope = rememberCoroutineScope()

Column {
    ARSceneView(Modifier.weight(1f), surfaceMirrorer = recorder.surfaceMirrorer) { /* nodes */ }  // or SceneView
    Button(onClick = { scope.launch { recorder.savePhoto() } }) { Text("Photo") }  // full size, JPEG or PNG
    Button(onClick = {
        recorder.startRecording(  // H.264 MP4, 1080p30 by default; the mic needs RECORD_AUDIO
            settings = VideoSettings(recordAudio = true, maxDurationMillis = 30_000),
        )
    }) { Text("Record") }
    Button(onClick = { recorder.stopRecording() }) { Text("Stop") }  // SceneRecording? (file, size, duration)
}
```

`recorder.overlay = CaptureOverlay { canvas, width, height -> … }` draws a watermark on photos and
videos (API 29+).

Lower level: `rememberSurfaceMirrorer()` + `startMirroring(surface, width = …, height = …)` (any thread) /
`stopMirroring(surface)` (main thread) mirrors the frames to your own encoder surface.

### Object exposure in AR

From 4.86, `ARSceneView` and `AutoPlacementScene` take `objectExposure` in stops.
Use `1f` to double exposure, `-1f` to halve it and `0f` to reset it.

Only lit objects change. Remove the deprecated `cameraExposure` before using stops.
The [recipe](recipes/camera-exposure.md) shows a slider and what helps a dark camera image.

---

## Node types — 3D

From 4.88, `SphereNode(color = Color.Red)` takes `androidx.compose.ui.graphics.Color`.
Pass `metallic` and `roughness` on lit shapes, or use `materialInstance` for custom materials.

| Node | Key Parameters |
|---|---|
| `ModelNode` | `fileLocation` (4.88) or `modelInstance`, `autoAnimate`, `animationName`, `animationLoop`, `animationSpeed`, `scaleToUnits`, `centerOrigin`, `position`, `rotation`, `scale`, `isVisible`, `isEditable`, `onPartTap`, `apply`, `onState` (path only), `content` |
| `SplatNode` | `fileLocation` (4.88) centers the subject. For the same framing with `splatCloud` set `centerOrigin = Position(0f)`. |
| `CubeNode` | `size: Size`, `color` |
| `SphereNode` | `radius: Float`, `color` |
| `CylinderNode` | `radius`, `height`, `color` |
| `PlaneNode` | `size: Size`, `color` |
| `LightNode` | `LightNode(color = Color.Red)` (directional from 4.88), `type`, `intensity`, `apply = { castShadows(true) }` |
| `ImageNode` | `imageFileLocation` / `imageResId` / `bitmap`, `size` |
| `VideoNode` | `videoPath` (asset path or URL, with `autoPlay`, `isLooping`, `onError`) / `player: MediaPlayer` (advanced), `chromaKeyColor`, `size` |
| `ViewNode` | `position`, `rotation` (omit to face the camera), `scale`, `isVisible`, `unlit`, `invertFrontFaceWinding`, `cameraPositionProvider`, `apply`, `content`, `viewContent: @Composable () -> Unit` |
| `TextNode` | `text`, `fontSize`, `textColor`, `backgroundColor`, `typeface`, `widthMeters`, `heightMeters`, `cameraPositionProvider` |
| `BillboardNode` | `bitmap`, `widthMeters`, `heightMeters`, `cameraPositionProvider` |
| `TubeNode` | `points: List<Position>`, `radius` (meters), `closed`, `color`: a line with a width |
| `LineNode`, `PathNode` | 1-pixel hairlines, almost invisible on a phone: debugging only |
| `DynamicSkyNode` | `timeOfDay` (0-24), `turbidity`, `sunIntensity` |
| `FogNode` | `view`, `density`, `height`, `color`, `enabled` |
| `ReflectionProbeNode` | `filamentScene`, `environment`, `position`, `radius`, `cameraPosition` |
| `PhysicsNode` | `node`, `restitution`, `linearVelocity`, `floorY`, `radius` (`floorProvider` and `gravity` require explicit `import io.github.sceneview.node.PhysicsNode`; `mass` overload is deprecated — no-op) |
| `GeometryNode` | `geometry = rememberGeometry(vertices, indices)`, `color` (lit with normals) |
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
import android.animation.ValueAnimator

node.position = Position(y = 1f)       // meters
node.rotation = Rotation(y = 90f)      // degrees
node.scale = Scale(2f)                 // multiplier
node.isVisible = true
node.isEditable = true                 // pinch to scale, twist to rotate
node.editingInertia = Inertia.None     // stop dead on release (default: a flick coasts)
node.isTouchable = true
node.onSingleTapConfirmed = { event -> true }
node.onFrame = { frameTimeNanos -> }

// One part of a model: the seat of a chair, not the whole chair
modelNode.onPartTap = { hit -> hit.part.setColor(Color.Red) }  // hit.part.reset() undoes it
modelNode.parts.forEach { println(it.name) }

// Smooth movement
node.transform(position = Position(2f, 0f, 0f), smooth = true, smoothSpeed = 5f)
node.lookAt(Position(0f, 1f, 0f))       // or another node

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

// In a coroutine, try a bundled model if the first load fails. Either call can return null.
LaunchedEffect(modelLoader) {
    val instance = modelLoader.loadModelInstance("models/file.glb")
        ?: modelLoader.loadModelInstance("models/fallback.glb")
}

// With a callback
modelLoader.loadModelInstanceAsync("models/file.glb") { instance -> }

// Environment: null while it loads, or if the file is missing. Then use the built-in one
val hdr = rememberHDREnvironment(environmentLoader, "environments/sky.hdr")
val ktx = rememberKTXEnvironment(environmentLoader, iblAssetFile = "environments/studio_ibl.ktx")
val environment = hdr ?: rememberEnvironment(environmentLoader)
```

### Custom 3D content

Authoring your own model? See the [Blender pipeline recipe](recipes/blender-pipeline.md):
export `.glb` from Blender and load it on Android, Android TV, web or desktop.

### Thumbnails (off screen, no view)

```kotlin
import io.github.sceneview.snapshot.ModelSnapshotOptions
import io.github.sceneview.snapshot.ModelThumbnail
import io.github.sceneview.snapshot.rememberModelSnapshot

// @OptIn(ExperimentalSceneViewApi::class)
ModelThumbnail("models/file.glb", contentDescription = "Chair") // Android 4.88

// To export a bitmap
val snapshot = rememberModelSnapshot(engine)
LaunchedEffect(snapshot) {
    val bitmap: Bitmap? = snapshot.snapshot(
        "models/file.glb",
        width = 512,
        options = ModelSnapshotOptions(yawDegrees = 210f),
    )
}
```

The image has a transparent background and a three-quarter view from slightly above.
Cells share a renderer and cache. Pass `loading` and `error` to replace the placeholders.
Requests render one model at a time. Texture uploads can still drop frames as a grid fills.

### Frame stats (Android 4.88)

With the same opt-in, put [`DebugOverlay()`](recipes/debug-overlay.md) in `SceneView` or
`ARSceneView`. It counts descendants, shows `idle` when presentations stop and leaves
your frame callbacks alone.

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
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.rerun.rememberRerunBridge

@Composable
fun ARDebugScreen() {
    val debuggable = (LocalContext.current.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val bridge = rememberRerunBridge(rateHz = 10, enabled = debuggable)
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

## Spatial audio and haptics

| Feature | Android | Web (`sceneview-web`) |
|---|---|---|
| **Spatial audio** | [`SpatialAudioNode(source = …)`](recipes/spatial-audio.md) listens from the 3D or AR camera and pauses with the screen (4.88) | Not in the npm package: use the browser's Web Audio API |
| **Haptics** | `rememberHapticFeedback()` returns a `SceneViewHaptic` | `sceneview.haptic.light()`, `.success()`, `.continuous(intensity, durationMs)`. No effect in a browser without the [Vibration API](https://developer.mozilla.org/docs/Web/API/Navigator/vibrate), and the intensity is ignored |

---

## Apple, Flutter and React Native

End of life at 4.68.0: see [End of life](end-of-life.md).
