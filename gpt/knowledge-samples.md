<!--
  GENERATED FILE — DO NOT EDIT.
  Source of truth: /llms.txt  (SceneView 4.84.0)
  Regenerate:      node tools/generate-gpt-knowledge.js
  Drift is caught in CI (ci.yml -> repo-hygiene). Edit llms.txt instead.
  See issue #2724.
-->

# SceneView — Recipes & Sample Index

> Copy-paste recipes and the full demo/sample catalog.
> Auto-generated from `llms.txt` (SceneView 4.84.0). This is a slice of the machine-readable API reference — the same content an AI reads to generate SceneView code.

## Recipes — "I want to..."

### Cinematic scroll-driven 3D hero at the top of a screen

`CinematicHero` sits **under** the list, never inside it; the list's first item is a transparent spacer of the same height, which the hero follows. The camera turns slowly, then swings, rises and pushes in as the list scrolls, with parallax and a faded bottom edge. Overloads take a `LazyListState`, a `LazyGridState` (spacer spans the row: `item(span = { GridItemSpan(maxLineSpan) })`) or a `ScrollState`.

```kotlin
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.graphics.SolidColor

val listState = rememberLazyListState()
Box(Modifier.fillMaxSize()) {
    CinematicHero(
        listState = listState,
        height = 420.dp,
        backdrop = SolidColor(MaterialTheme.colorScheme.surfaceContainerLow), // flat: no gradients (DESIGN.md)
    ) {
        rememberModelInstance(modelLoader, "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/BoomBox/glTF-Binary/BoomBox.glb")
            ?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        item { Spacer(Modifier.height(420.dp)) } // first item, same height as the hero
        items(20) { index -> Card(Modifier.fillMaxWidth().padding(16.dp)) { Text("Card $index") } } // your content
    }
}
```

```kotlin
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.graphics.Brush

@Composable fun CinematicHero(
    listState: LazyListState,                // or gridState: LazyGridState, or scrollState: ScrollState
    height: Dp,
    modifier: Modifier = Modifier,
    backdrop: Brush? = null,
    profile: CinematicCameraProfile = CinematicCameraProfile.Default,
    contentRadius: Float = 0.75f,            // frames any model with scaleToUnits = 1f
    parallax: Float = 0.4f,
    content: @Composable SceneScope.() -> Unit,
)
```

The content is auto-centered. No gestures on the 3D (the list keeps every touch); it stops drawing off screen and does not turn by itself with system animations off. Copy-paste prompt for an AI assistant: `docs/prompts/cinematic-hero.md`.

### Capture the scene — photo and MP4 (in-app, no MediaProjection)

```kotlin
import io.github.sceneview.capture.*

val scope = rememberCoroutineScope()
val recorder = rememberSceneRecorder()
// A watermark on the photos and videos, never on the screen. `bitmap` is yours.
LaunchedEffect(recorder) {
    recorder.overlay = CaptureOverlay { canvas, width, height -> canvas.drawBitmap(bitmap, 24f, 24f, null) }
}

ARSceneView(surfaceMirrorer = recorder.surfaceMirrorer)   // or SceneView: camera feed + virtual content

Button(onClick = { scope.launch { recorder.savePhoto() } }) { Text("Photo") }   // full-resolution JPEG, File?
Button(
    onClick = {
        if (recorder.isRecording) {
            recorder.stopRecording()   // SceneRecording?
        } else {
            recorder.startRecording(settings = VideoSettings(maxDurationMillis = 60_000))   // 1080p30 MP4
        }
    },
) { Text(if (recorder.isRecording) "Stop" else "Record") }
```

No consent dialog, no foreground service, no UI in the frame. Full guide: "Capture the scene — photo and MP4".

### Show a 3D model with orbit camera

```kotlin
@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator()
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f, autoAnimate = true) }
    }
}
```

### Place a model in AR

See [AR model placement](#ar-model-placement) for the starter screen and
[automatic placement](#automatic-placement-recommended) for session hooks and walls.

### Point & Ask — AI explains the AR scene (on-device, offline)

Tap → capture the AR frame → **Gemini Nano on-device** (ML Kit GenAI
Prompt API, `com.google.mlkit:genai-prompt:1.0.0`, minSdk 26) → answer.
Camera-only capture below is the simpler baseline; the reference demo defaults
to the composited capture (camera + placed virtual objects — see the
"Composited variant" paragraph).
No cloud; frames never leave the device. AICore devices only (Pixel 8+,
recent flagships) — gate with `checkStatus()` and degrade honestly.

```kotlin
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.*

val scope = rememberCoroutineScope()
val generativeModel = remember { Generation.getClient() }   // Gemini Nano via AICore
DisposableEffect(generativeModel) { onDispose { generativeModel.close() } }
var ready by remember { mutableStateOf(false) }
LaunchedEffect(Unit) { ready = generativeModel.checkStatus() == FeatureStatus.AVAILABLE }
// DOWNLOADABLE -> generativeModel.download() (Flow of progress); UNAVAILABLE -> explain, don't hide.

var answer by remember { mutableStateOf<String?>(null) }
var captureRequested by remember { mutableStateOf(false) }
ARSceneView(
    onSessionUpdated = { _, frame ->
        // Must use THIS frame's CPU image — a stored older frame has none.
        if (captureRequested && frame.camera.trackingState == TrackingState.TRACKING) {
            frame.cameraImage()?.let { image ->            // null while warming up
                captureRequested = false
                scope.launch {
                    val bitmap = withContext(Dispatchers.Default) {   // JPEG round-trip: off main
                        image.use { it.toArgbBitmap(rotationDegrees = 90) }  // ALWAYS close the Image
                    } ?: return@launch
                    try {
                        val response = generativeModel.generateContent(
                            generateContentRequest(
                                ImagePart(bitmap),
                                TextPart("What am I looking at? Answer in one short sentence.")
                            ) {}
                        )
                        answer = response.candidates.firstOrNull()?.text
                    } finally { bitmap.recycle() }
                }
            }
        }
    },
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { _, _ -> if (ready) captureRequested = true }
    ),
)
answer?.let { Text(it) }
```

Gotchas: a leaked CPU `Image` stalls ARCore within a few frames (`use { }` closes
it); `toArgbBitmap` is main-thread-hostile; 90° is the portrait `ROTATION_0`
rotation; emulators never have AICore — inject a canned engine under QA mode.

Composited variant: `frame.cameraImage()` sees the **camera only** — placed 3D
nodes are invisible to the model. To let the AI see the *augmented* scene
(camera + virtual objects), capture the composited window instead:
`PixelCopy.request(activity.window, bitmap, callback, mainHandler)` — already
an upright ARGB frame (no YUV/rotation), but hide your Compose overlays first
or they get baked into the AI's input. The reference demo uses this: long-press
places a prop, then "Is there an animal in this room?" is answered about a dog
that only exists in AR.

Streamed variant: `generateContentStream(request)` returns a `Flow` of
`GenerateContentResponse` **deltas** — concatenate `candidates.first().text`
per emission for a live "typing" card. The reference demo streams, and its
question is a free-form user field (blank falls back to the default prompt).

World-anchored variant: pin each answer where the user tapped instead of
stacking them in a screen overlay. Hit-test the tap against the latest frame,
anchor the hit, and render the card on a `ViewNode` under an `AnchorNode`:

```kotlin
val viewNodeManager = rememberViewNodeManager()

// One card per tap: the anchor ARCore refines each frame, plus the streamed text.
class AnswerPanel(val id: Int, val anchor: Anchor) { var text by mutableStateOf("") }

val panels = remember { mutableStateListOf<AnswerPanel>() }
var latestFrame by remember { mutableStateOf<Frame?>(null) }
var isTracking by remember { mutableStateOf(false) }
var nextId by remember { mutableIntStateOf(0) }

ARSceneView(
    planeRenderer = true,  // show where a tap will pin
    onSessionUpdated = { _, frame ->
        latestFrame = frame
        // Feed the gate below — without this, isTracking stays false and
        // every tap silently hit-tests nothing.
        isTracking = frame.camera.trackingState == TrackingState.TRACKING
    },
    onGestureListener = rememberOnGestureListener(
        onSingleTapConfirmed = { e, _ ->
            // Gate on camera tracking, not just the trackable's own state.
            // HORIZONTAL_UPWARD_FACING only: on a horizontal plane (and on a
            // Point) the hit pose's Z+ really does point back toward the
            // device, which is what lets the card below skip any rotation. A
            // VERTICAL plane's Z+ lies IN the wall, so the same code would pin
            // the card edge-on — handle walls with `wallFacingRotation(...)`
            // instead, or let them fall through to the screen-space card.
            val hit = latestFrame?.takeIf { isTracking }?.hitTest(e)?.firstOrNull { result ->
                val t = result.trackable
                t.trackingState == TrackingState.TRACKING &&
                    (t is Point || (t is Plane &&
                        t.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                        t.isPoseInPolygon(result.hitPose)))
            }
            val panel = hit?.createAnchorOrNull()?.let { AnswerPanel(nextId++, it) }
            if (panel != null) panels += panel
            // …then run the ask, streaming its deltas into `panel` when non-null,
            // and into the screen-space card when the tap hit nothing trackable.
        }
    ),
) {
    panels.forEach { panel ->
        key(panel.id) {
            AnchorNode(anchor = panel.anchor) {          // follows ARCore's refined pose, and detaches it on leaving
                ViewNode(
                    windowManager = viewNodeManager,
                    unlit = true,                        // UI card: ignore scene lighting
                    position = Position(y = 0.12f),      // float above the surface
                    // No rotation — valid because the hit is horizontal/Point.
                    scale = Scale(0.15f),                // ViewNode renders at 250 px/m
                    // No parent to measure against — size the content explicitly.
                ) { Card(Modifier.width(320.dp)) { Text(panel.text) } }
            }
        }
    }
}
```

Gotchas: give the `ViewNode`'s content an explicit width (it has no parent to
measure against); **do not add a facing rotation for horizontal-plane or Point
hits** — there the ARCore hit pose is already oriented "Z+ … roughly toward the
user's device" and a `ViewNode`'s quad faces its own +Z, so identity faces the
user and any extra yaw turns the card away. **This does not hold on a VERTICAL
plane**: its Y+ is the wall normal and its Z+ lies in the wall surface, so
reusing the hit pose pins the card edge-on. Either filter the hit to
`Plane.Type.HORIZONTAL_UPWARD_FACING` (above) and let wall taps fall through to
the screen-space card, or orient walls explicitly with `wallFacingRotation()`
from `arsceneview`. Also: `createAnchorOrNull()` returns `null` once too many anchors
exist, so cap the panels; a tap that hits nothing trackable must fall back
to the screen-space card; and with the composited capture above, hide the
anchored cards during the capture (`isVisible = false`) or the model reads
its own earlier answers back as part of the next question.

Working demo: `point-and-ask` (`PointAndAskDemo.kt` + `AskEngine.kt`). Full
recipe (one-shot + composited + streamed + world-anchored variants):
`samples/recipes/point-and-ask.md`.

### Procedural geometry (no model files)

```kotlin
@Composable
fun ProceduralScene() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val material = remember(materialLoader) {
        materialLoader.createColorInstance(Color.Gray, metallic = 0f, roughness = 0.4f)
    }

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine) {
        CubeNode(size = Size(0.5f), materialInstance = material)
        SphereNode(radius = 0.3f, materialInstance = material, position = Position(x = 1f))
        CylinderNode(radius = 0.2f, height = 0.8f, materialInstance = material, position = Position(x = -1f))
    }
}
```

### Embed Compose UI inside 3D space

```kotlin
@Composable
fun ComposeIn3D() {
    val engine = rememberEngine()
    val windowManager = rememberViewNodeManager()

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        viewNodeWindowManager = windowManager
    ) {
        ViewNode(windowManager = windowManager) {
            Card { Text("Hello from 3D!") }
        }
    }
}
```

### Billboard a `ViewNode` card at the camera

Pass `cameraPositionProvider`, the same parameter `BillboardNode` and `TextNode` take. The card
then faces the camera — yaw and pitch, no roll — and follows an orbiting camera, a moving card
and a rotating parent by itself. No `onFrame`, no state, no trigonometry.

```kotlin
val windowManager = rememberViewNodeManager()
val cameraNode = rememberCameraNode(engine)

SceneView(
    engine = engine,
    cameraNode = cameraNode,
    viewNodeWindowManager = windowManager,
) {
    ViewNode(
        windowManager = windowManager,
        position = Position(0f, 0.4f, 0f),
        scale = Scale(0.12f),
        cameraPositionProvider = { cameraNode.worldPosition },
    ) { Card(Modifier.size(300.dp, 156.dp)) { Text("Visor") } }
}
```

Yaw only — an upright card that never leans back under a camera looking down: report the camera
leveled with the card, `cameraPositionProvider = { cameraNode.worldPosition.copy(y = 0.4f) }`.
To stop facing, pass `null`: `rotation` applies again.

Parallel to the screen — a card beside the model, off the view axis, faces the eye at an angle to
the screen and reads as a parallelogram. To keep it a rectangle, report a point offset from the
card the way the camera is offset from its orbit target (`card` is the node kept from `apply`):
`cameraPositionProvider = { card.worldPosition + (cameraNode.worldPosition - target) }`.

### Draw a `ViewNode` on top of everything

Two settings, and neither works alone: `setDepthCulling(false)` makes the quad ignore the
depth buffer so the model cannot hide it, and `setPriority(PRIORITY_LAST)` submits it after
the model. Priority alone does not defeat a depth test; depth alone leaves two overlapping
cards resolving in submission order.

`SceneScope.ViewNode`'s `apply` lambda runs **once**, at construction, and the composable
never hands the node back — so keep the node it receives and apply the toggle from an effect
keyed on both. It costs two JNI calls per *change* and no per-frame hook: a node-level
`onFrame` is a standing request to keep rendering, so it would stop an idle scene from parking.

```kotlin
import io.github.sceneview.components.PRIORITY_DEFAULT
import io.github.sceneview.components.PRIORITY_LAST

val windowManager = rememberViewNodeManager()
var alwaysOnTop by remember { mutableStateOf(true) }
var card by remember { mutableStateOf<ViewNode?>(null) }

LaunchedEffect(card, alwaysOnTop) {
    card?.let {
        it.materialInstance.setDepthCulling(!alwaysOnTop)
        it.setPriority(if (alwaysOnTop) PRIORITY_LAST else PRIORITY_DEFAULT)
        it.requestRender()             // an on-demand scene will not redraw by itself
    }
}

ViewNode(
    windowManager = windowManager,
    apply = { card = this },
) { Card { Text("Always readable") } }
```

Drawing last is visual only: picking still returns the nearest collider, so an interactive
card drawn over the model has to be looked up in `collisionSystem.hitTest(event)` before the
geometry behind it.

Both recipes are live in `TwoDInThreeDDemo.kt` (demo id `two-d-in-three-d`, Inspect mode), each
behind a switch: "Always on top", and "Face camera", which passes the provider — the
parallel-to-the-screen one, the card sits beside the rocket — or `null`. With it off the card
keeps the `rotation` it was given when its part was picked, and turns away as you orbit or spin
the rocket.

### Animated model with pause and resume

Select one looping clip at speed 1. This is the Android `animated-model` recipe.
Fox is hosted by SceneView (CC BY 4.0; PixelMannen, tomkranis, AsoboStudio and scurest).

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // Fox: PixelMannen, tomkranis, AsoboStudio and scurest (CC BY 4.0).
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
    val clip = 1 // Walk (Survey = 0, Run = 2)
    val nodeRef = remember(model) { arrayOfNulls<ModelNodeImpl>(1) }
    var isPlaying by remember(model) { mutableStateOf(true) }
    var pausedSeconds by remember(model) { mutableStateOf(0f) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = false,
                    apply = {
                        nodeRef[0] = this
                        playAnimation(clip)
                    },
                )
            }
        }
        Button(
            enabled = model != null,
            onClick = {
                val node = nodeRef[0]?.takeIf { !it.isModelDestroyed } ?: return@Button
                if (isPlaying) {
                    val playing = node.playingAnimations[clip] ?: return@Button
                    pausedSeconds = (System.nanoTime() - playing.startTime) / 1_000_000_000f
                    pauseAt(node, clip, pausedSeconds)
                } else {
                    resumeFrom(node, clip, pausedSeconds)
                }
                isPlaying = !isPlaying
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}

// Single looping clip at normal speed. Call on the main thread.
private fun pauseAt(node: ModelNodeImpl, clip: Int, seconds: Float) {
    node.playingAnimations.clear()
    node.animator.applyAnimation(clip, seconds)
    node.animator.updateBoneMatrices()
    node.requestRender()
}

private fun resumeFrom(node: ModelNodeImpl, clip: Int, seconds: Float) {
    val start = System.nanoTime() - (seconds * 1_000_000_000L).toLong()
    node.playingAnimations[clip] = ModelNodeImpl.PlayingAnimation(startTime = start)
    node.requestRender()
}
```

### Multiple models positioned in a scene

```kotlin
@Composable
fun MultiModelScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val helmet = rememberModelInstance(modelLoader, "models/helmet.glb")
    val car = rememberModelInstance(modelLoader, "models/car.glb")

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
        helmet?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f, position = Position(x = -0.5f)) }
        car?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f, position = Position(x = 0.5f)) }
    }
}
```

### Render a model thumbnail to a Bitmap (no visible view)

```kotlin
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import io.github.sceneview.snapshot.ModelSnapshot
import io.github.sceneview.snapshot.ModelSnapshotOptions
import io.github.sceneview.snapshot.ModelThumbnailState
import io.github.sceneview.snapshot.rememberModelSnapshot
import io.github.sceneview.snapshot.rememberModelThumbnail

// A library grid: every cell asks at once, the snapshot renders them one after the other.
val paths = listOf("models/helmet.glb", "models/chair.glb", "models/lamp.glb")
val engine = rememberEngine()
val snapshot = rememberModelSnapshot(engine)          // one per screen: one queue, one cache
LazyVerticalGrid(columns = GridCells.Adaptive(96.dp)) {
    items(paths) { path ->
        when (val thumbnail = rememberModelThumbnail(snapshot, path, size = 96.dp)) {
            is ModelThumbnailState.Ready -> Image(thumbnail.bitmap, contentDescription = null)
            is ModelThumbnailState.Failed -> Text("No preview")   // reason: thumbnail.reason
            ModelThumbnailState.Loading -> CircularProgressIndicator()
        }
    }
}

// Without Compose: a suspend call, from any coroutine (a ViewModel's, a worker's).
suspend fun shareImages(snapshot: ModelSnapshot): List<Bitmap?> = listOf(
    snapshot.snapshot("models/helmet.glb", width = 512),   // null when it failed: the reason is logged
    snapshot.snapshot(
        "models/helmet.glb", width = 512,
        options = ModelSnapshotOptions(yawDegrees = 210f, pitchDegrees = 10f),
    ),
)
```

- **Experimental**: the whole API is `@ExperimentalSceneViewApi` — add `@OptIn(ExperimentalSceneViewApi::class)` where you call it.
- **Framing is automatic**: the model's bounding box is fitted whole into the picture, `padding` (default 8 %) of the frame on each side, seen from `yawDegrees`/`pitchDegrees` (default 30°/20°: three-quarter, slightly from above) through a `focalLength` lens (default 40 mm). Nothing to measure.
- **Transparent background**: an immutable `ARGB_8888` bitmap, premultiplied alpha — composite it on any card.
- **Explicit failures**: a model that cannot be loaded, an empty or non-finite bounding box, positions quantized with `KHR_mesh_quantization` (gltfio reports their box un-dequantized, ~32767× too large), a fully transparent image or a timeout (the GPU backend executing nothing for 30 s, or an executed frame never reaching the image — a merely slow backend only delays it) give `Failed(reason)` in Compose and `null` from `snapshot()`, logged under the `ModelSnapshot` tag and never cached. A failed cell is not retried until its file, size or options change.
- **One at a time, at a model load's cost**: requests queue on the main thread (Filament's JNI calls stay there) and render one model at a time, so twenty requests never load together. Each still costs the main thread what loading that model into a scene costs — creating the asset (~130–150 ms) and finalizing its textures (up to ~0.5 s in one frame, measured on an arm64 emulator with 2–5 MB GLBs): a grid of textured models drops frames while it fills. Each step waits, suspended and never blocking, for the GPU backend to execute what the previous one queued, so a slow backend (shader compilation on a cold emulator) delays the thumbnails without ever stalling the main thread on a full command stream. Pass the scene's `modelLoader` to `rememberModelSnapshot` to skip building a second loader (~0.6 s, built by the first request in a main-thread turn of its own). The renderer, view, lights and environment are made once and reused.
- **Cache**: results are kept in an LRU of `maxCacheBytes` (default 32 MB, `0` disables it); `cached(...)` reads it without rendering, `clearCache()` empties it. A cache hit costs nothing. An image captured while its textures were still decoding (after a 10 s timeout), or of a model whose glTF could not be read a second time to check its extensions (an `http(s)` URL with `FileCache.enabled = false` — then no remote thumbnail is ever cached — or whose download could not be written to disk; a file changed in between; a warning is logged), is returned but not cached. The cache is keyed by the `fileLocation` string, size and options, not by the file's content: a model replaced at the same location keeps its old thumbnail until `clearCache()` or a new location.
- **Lifetime**: `rememberModelSnapshot` destroys it with the screen. Created by hand (`ModelSnapshot(engine, context)`), call `destroy()` on the main thread before the engine goes: a render in flight stops at its next step (its model load is canceled) and it, like every queued request, gets `null` / `Failed`; Filament objects are freed once that render has let go and the GPU is done with them.
- Lighting is the SDK's default key + fill and a neutral IBL, so thumbnails match a default `SceneView`. Skinned models are drawn in their bind pose; the first animation frame is not applied.
- **Tested on arm64 emulators only**: process death observed once on an x86_64 API 30 SwiftShader emulator, undiagnosed.
- **A shared `modelLoader` must outlive the snapshot**: destroy the snapshot first (`rememberModelSnapshot` declared after `rememberModelLoader`). `modelLoader.clear()` (or `destroy()`) while a thumbnail renders destroys that thumbnail's model too: the render notices before its next call on the model and the request fails (`null`, `ModelThumbnailState.Failed`), no crash; later requests load again. A request made once the loader is destroyed fails the same way; destroying the loader while a request is still reading its file is not covered.

### Interactive model with tap and gesture

```kotlin
@Composable
fun InteractiveModel() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")
    var selectedNode by remember { mutableStateOf<String?>(null) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine, modelLoader = modelLoader,
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, node -> selectedNode = node?.name }
        )
    ) {
        model?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f, isEditable = true, apply = {
                scaleGestureSensitivity = 0.3f
                editableScaleRange = 0.2f..2.0f
            })
        }
    }
}
```

### HDR environment with custom lighting

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun CustomEnvironment() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")
    val studioLight = rememberEnvironment(environmentLoader) // built in, no file
    // null while it loads, or if the file is missing
    val sunset = rememberHDREnvironment(environmentLoader, "environments/sunset.hdr")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine, modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        environment = sunset ?: studioLight,
        mainLightNode = rememberMainLightNode(engine) { intensity = 20_000f }
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
    }
}
```

### Post-processing effects (bloom, DoF, SSAO)

SSAO and a light bloom (0.1) are on by default. Change the options after `SceneView`, not when you
create the view: its `renderQuality` preset writes bloom and SSAO again when the scene starts.

```kotlin
@Composable
fun PostProcessingScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val invalidator = rememberRenderInvalidator()
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")
    var bloom by remember { mutableFloatStateOf(0.3f) }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine, modelLoader = modelLoader,
            view = view, renderInvalidator = invalidator
        ) {
            model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
        }
        Slider(value = bloom, onValueChange = { bloom = it })
    }

    LaunchedEffect(view, bloom) {
        view.bloomOptions = view.bloomOptions.apply { enabled = true; strength = bloom }
        view.depthOfFieldOptions = view.depthOfFieldOptions.apply { enabled = true; cocScale = 4f }
        invalidator.requestRender() // a write on a Filament object does not draw by itself
    }
}
```

### Lines, paths, and curves

Draw strokes with `TubeNode`, not `LineNode` / `PathNode`: those use `PrimitiveType.LINES`, which
every mobile backend rasterizes at one device pixel with no width control — invisible on a phone.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.catmullRomSpline
import io.github.sceneview.math.colorOf
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LinesAndPaths() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    // IBL, so the strokes are lit rather than flat silhouettes.
    rememberEnvironmentLoader(engine)
    val material = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(r = 0.64f, g = 0.76f, b = 1f))
    }

    // Control points — a closed ring lifted out of plane.
    val controls = remember {
        List(8) { i ->
            val a = i / 8f * 2f * PI.toFloat()
            Position(cos(a) * 0.6f, sin(a * 2f) * 0.2f, sin(a) * 0.6f)
        }
    }
    // Centripetal Catmull-Rom through every control point. Pad by wrapping to close the loop,
    // and drop the final sample — the closed tube joins the ends itself.
    val route = remember(controls) {
        val padded = listOf(controls.last()) + controls + listOf(controls[0], controls[1])
        catmullRomSpline(padded, segments = 24).dropLast(1)
    }

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, materialLoader = materialLoader) {
        TubeNode(points = route, radius = 0.008f, closed = true, materialInstance = material)
        // The point set itself — lit spheres, not GL points.
        controls.forEach { SphereNode(radius = 0.03f, position = it, materialInstance = material) }
    }
}
```

Sampling a path by **arc length** (for a marker traveling it, or for dashes) rather than by
sample index keeps the motion at constant speed: walk the cumulative segment lengths, do not index
into the sample list — spline samples are evenly spaced in parameter, not in distance.

### World-space text labels

```kotlin
@Composable
fun TextLabels() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/helmet.glb")

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
        TextNode(text = "Motorcycle Helmet", position = Position(y = 0.8f))
    }
}
```

### AR image tracking

```kotlin
@Composable
fun ARImageTracking(coverBitmap: Bitmap) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var detectedImages by remember { mutableStateOf(listOf<AugmentedImage>()) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine, modelLoader = modelLoader,
        sessionConfiguration = { session, config ->
            config.augmentedImageDatabase = AugmentedImageDatabase(session).also { db ->
                // The printed width in meters. Without it, ARCore takes longer and estimates the size.
                db.addImage("cover", coverBitmap, 0.2f)
            }
        },
        onSessionUpdated = { session, _ ->
            // All of them: frame.getUpdatedTrackables() has only those that changed in this frame.
            detectedImages = session.getAllTrackables(AugmentedImage::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        }
    ) {
        detectedImages.forEach { image ->
            key(image) {
                AugmentedImageNode(augmentedImage = image) {
                    rememberModelInstance(modelLoader, "models/drone.glb")?.let {
                        ModelNode(modelInstance = it, scaleToUnits = 0.2f)
                    }
                }
            }
        }
    }
}
```

### AR face tracking

```kotlin
@Composable
fun ARFaceTracking() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    var trackedFaces by remember { mutableStateOf(listOf<AugmentedFace>()) }
    val faceMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(r = 1f, g = 0f, b = 0f, a = 0.5f))
    }

    ARSceneView(
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        // REQUIRED: FRONT_CAMERA alone only makes the front camera eligible — the session
        // stays on the default BACK camera until sessionCameraConfig selects a FRONT config.
        // Without ::frontCameraConfig, AugmentedFaceMode.MESH3D yields no faces and no mesh.
        sessionCameraConfig = ::frontCameraConfig,
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        onSessionUpdated = { session, _ ->
            trackedFaces = session.getAllTrackables(AugmentedFace::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        }
    ) {
        trackedFaces.forEach { face ->
            AugmentedFaceNode(augmentedFace = face, meshMaterialInstance = faceMaterial)
        }
    }
}
```

Glasses or a hat: a `Node` at the pose of the face. Its origin is behind the nose, between the cheek
bones; +Y goes to the top of the head and +Z out of the nose, in meters.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Config
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.arcore.rotation
import io.github.sceneview.ar.frontCameraConfig
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARGlasses() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val glasses = rememberModelInstance(modelLoader, "models/glasses.glb")
    var face by remember { mutableStateOf<Pose?>(null) }

    ARSceneView(
        engine = engine,
        modelLoader = modelLoader,
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        sessionCameraConfig = ::frontCameraConfig,
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        onSessionUpdated = { session, _ ->
            face = session.getAllTrackables(AugmentedFace::class.java)
                .firstOrNull { it.trackingState == TrackingState.TRACKING }
                ?.centerPose // or getRegionPose(AugmentedFace.RegionType.NOSE_TIP)
        }
    ) {
        face?.let { pose ->
            Node(position = pose.position, rotation = pose.rotation) {
                glasses?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 0.15f, position = Position(z = 0.05f))
                }
            }
        }
    }
}
```

### Generate a 3D model with AI (TRELLIS.2 or Tripo) and place it in AR

When no existing asset fits, generate one. The `sceneview-mcp` server's `generate_3d_model` tool
creates a GLB from a text prompt or a source image (BYOK). `provider: "trellis"` = Microsoft TRELLIS.2
on Runware (set `RUNWARE_API_KEY`, ~$0.01–0.03 per model); `provider: "tripo"` = Tripo AI (set
`TRIPO_API_KEY`; `quality: "fast"` = P1 low-poly AR-ready ~25–30 s, `quality: "hd"` = H3.1 quad
topology up to ~100 s); `provider: "meshy"` = Meshy (set `MESHY_API_KEY`; `fast` = Meshy 6 Lite,
`hd` = Meshy 7.1, PBR textures, 15/30 Meshy credits per model). Without `provider`, whichever key is
configured is used (Tripo, then Runware, then Meshy). Full flow: generate → download → `rememberModelInstance` → place in AR.

```
1. MCP: generate_3d_model({ prompt: "a low-poly cactus in a striped pot" })
   → returns a GLB download URL (⚠️ expires ~5 minutes) + license/attribution metadata
2. Download the GLB IMMEDIATELY and self-host it — e.g. save as app/src/main/assets/models/cactus.glb
```

```kotlin
@Composable
fun ARGeneratedModel() {
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // The GLB generated by generate_3d_model, bundled into assets (preferred: URLs expire).
    val model = rememberModelInstance(modelLoader, "models/cactus.glb")

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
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
                model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
            }
        }
    }
}
```

Prototyping shortcut: `rememberModelInstance(modelLoader, "https://…/generated.glb")` loads straight
from the URL — fine for a quick preview, but never ship it (the Tripo URL expires ~5 minutes after
generation; bundle the file or re-host it yourself). Prefer `search_models` (keyless SceneView, Icosa Gallery and Poly Haven catalogs, or Sketchfab with a key) before
generating — generation consumes the user's own Tripo credits.

### Scan a room and replay it later

A tenant keeps how the room looked on the day they moved in. `ARRecorder` writes the walk
(camera, motion, surfaces) to one MP4; `playbackDataset` plays it back as a live AR session,
today or next year. The file is the record: keep it, and pass it again on any later launch.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.recording.rememberARRecorder
import java.io.File

@Composable
fun RoomMemory(folder: File) {
    val recorder = rememberARRecorder()
    var replay by remember { mutableStateOf<File?>(null) } // null = the live camera

    Box(Modifier.fillMaxSize()) {
        // A session reads its source once: key() rebuilds it when the file changes.
        key(replay) {
            ARSceneView(
                modifier = Modifier.fillMaxSize(),
                playbackDataset = replay,
                onSessionUpdated = { session, _ -> recorder.recordFrame(session) }
            )
        }
        Row(Modifier.align(Alignment.BottomCenter)) {
            Button(onClick = { recorder.start(File(folder, "living-room.mp4")) }) { Text("Scan") }
            Button(onClick = { replay = recorder.stop() }) { Text("Replay") }
        }
    }
}
```

What the SDK does not do: rebuild the room as a 3D model you can orbit. The demo's orbit view
(path, photos, floor, points) is sample code — copy
[`ArDebugView.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/ArDebugView.kt)
and [`RerunReplayScene.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/RerunReplayScene.kt).
iOS: `ARRecorder` records a video of the walk only (see the iOS section above) — no replay.

### Measure how much floor a room scan has seen

`Plane.polygon` is the outline of each surface ARCore finds; the floor is the lowest level one.
Summing the outlines gives the floor the phone has actually seen, in m². It is an estimate: it
grows as the user walks, furniture hides floor, and two patches that overlap count twice until
ARCore merges them. Never present it as a surveyed figure.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.polygon
import io.github.sceneview.ar.arcore.subsumedBy
import kotlin.math.abs

/** Surface of one detected patch, in m², from its outline (x, z pairs). */
fun Plane.area(): Float {
    val outline = polygon
    val corners = outline.limit() / 2
    var twice = 0f
    for (i in 0 until corners) {
        val j = (i + 1) % corners
        twice += outline[2 * i] * outline[2 * j + 1] - outline[2 * j] * outline[2 * i + 1]
    }
    return abs(twice) / 2f
}

@Composable
fun FloorArea() {
    var squareMeters by remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            onSessionUpdated = { session, _ ->
                val level = session.getAllTrackables(Plane::class.java).filter {
                    it.trackingState == TrackingState.TRACKING && it.subsumedBy == null &&
                        it.type == Plane.Type.HORIZONTAL_UPWARD_FACING
                }
                // The floor is the lowest level surface; a table or a bed sits higher.
                val floorY = level.minOfOrNull { it.centerPose.ty() } ?: 0f
                squareMeters = level.filter { it.centerPose.ty() < floorY + 0.2f }
                    .sumOf { it.area().toDouble() }.toFloat()
            }
        )
        Text("%.1f m² of floor seen".format(squareMeters), Modifier.align(Alignment.BottomCenter))
    }
}
```

For a replayed recording, `rememberARRecordInterpreter()` gives `interpretation.planeAreaMeters2`
without any of this — but it counts every surface found, walls and tables included. The demo's
`Room 3.9 × 3.8 m · 15 m²` line is a different figure: the rectangle around the floor and walls,
squared to the walls. It is sample code
([`RoomMeasure.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/internal/RoomMeasure.kt)),
and it over-reads on large or open spaces (#4328).

### Draw a room's outline from a scan

The same `Plane.polygon`, moved to the ground with `centerPose`, is the floor's outline in
meters: draw it, or hand the corners to whatever makes the listing. No plan file (PDF, SVG, DXF)
is exported by the SDK or the demo — the demo exports `.rrd`, `.glb` and `.ply`.

```kotlin
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.polygon

/** The corners of one floor patch on the ground, in meters: x across, y deep. */
fun Plane.outline(): List<Offset> {
    val local = polygon
    return List(local.limit() / 2) { i ->
        val world = centerPose.transformPoint(floatArrayOf(local[2 * i], 0f, local[2 * i + 1]))
        Offset(world[0], world[2])
    }
}

@Composable
fun RoomOutline() {
    var outline by remember { mutableStateOf(emptyList<Offset>()) }
    val ink = MaterialTheme.colorScheme.onSurface

    Column(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.weight(1f),
            onSessionUpdated = { session, _ ->
                // The biggest level surface the phone has found is the floor.
                session.getAllTrackables(Plane::class.java)
                    .filter {
                        it.trackingState == TrackingState.TRACKING &&
                            it.type == Plane.Type.HORIZONTAL_UPWARD_FACING
                    }
                    .maxByOrNull { it.extentX * it.extentZ }
                    ?.let { outline = it.outline() }
            }
        )
        Canvas(Modifier.fillMaxWidth().height(240.dp)) {
            if (outline.size < 3) return@Canvas
            val left = outline.minOf { it.x }
            val top = outline.minOf { it.y }
            val pixelsPerMeter = minOf(
                size.width / (outline.maxOf { it.x } - left),
                size.height / (outline.maxOf { it.y } - top)
            )
            val path = Path()
            outline.forEachIndexed { i, corner ->
                val x = (corner.x - left) * pixelsPerMeter
                val y = (corner.y - top) * pixelsPerMeter
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, ink, style = Stroke(width = 2.dp.toPx()))
        }
    }
}
```

The outline is what the phone saw of the floor, so it is ragged where furniture stands. For a
rectangle squared to the walls with its two lengths written along the sides, the way the demo
draws it, copy `RoomMeasure` and `MeasureDrawing` from
[`RoomMeasure.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/internal/RoomMeasure.kt).

---

<!-- BEGIN GENERATED DEMOS — DO NOT EDIT — run samples/android-demo/scripts/collate-demos.sh -->

## Sample app demos (Android)

Every demo bundled in `samples/android-demo` (the Play Store showcase).
Each demo is addressable through the deep-link router as `sceneview://demo/<id>`
and surfaces in the Samples tab. This section is generated from the per-demo
fragments under `samples/android-demo/src/main/java/io/github/sceneview/demo/fragments/`
by `samples/android-demo/scripts/collate-demos.sh` — never edit between the markers (#1871).

### Models & cameras

- `product-page` — Product page. A 3D product that turns as you scroll.
- `model-viewer` — Model Viewer. Explore a model in 3D or in your room.
- `animation-physics` — Animation. Play, pause, scrub and blend two clips on the Phoenix.
- `camera-path` — Camera paths. Chase a drone through a canyon along a keyframed spline.
- `camera-gestures` — Camera & object controls. Orbit with inertia, fly to a subject, named views.
- `picking-collision` — Select objects. Tap objects to select and inspect them.
- `splat-preview` — Photographic 3D. Explore a photographic capture made of Gaussian splats.
- `product-configurator` — Configurator. Tap any part to change its color or finish.

### Scenes

- `lighting` — Lighting. Studio light, daylight, reflections, fog and shading.
- `contact-shadow-preview` — Contact shadows. Ground objects with soft contact shadows.
- `custom-geometry` — Custom geometry. A knot generated vertex by vertex.
- `geometry` — Built-in shapes. Show, hide and restyle the seven built-in shapes.
- `lines-paths` — Lines & curves. Follow animated curves and paths.
- `spatial-audio` — Spatial audio. Positional sound that pans as you orbit.
- `two-d-in-three-d` — Panels & media. Live UI, text, images and video in a 3D scene.

### Play & feel

- `matter` — Matter. Six surfaces. Touch, press and explore their character.
- `cosmos` — Cosmos. Watch a galaxy, a star and particle storms glow.
- `meshy-voyage` — Meshy Voyage. From orbit to your floor, with Meshy models at real scale.
- `rolling-balls` — Rolling balls. Tilt a wooden board and send the balls rolling.
- `finger-drawing` — Draw in 3D. Paint in the air, then walk around it.

### Place in AR

- `ar-placement` — Place a model. Place a model on the floor or on a wall.
- `ar-orbital` — Catch the flyers. A pocket butterfly garden. Catch all four..
- `ar-pool` — Pool in your garden. Configure an in-ground pool at 1:1 or 1:10 tabletop scale.
- `ar-image` — Bring a picture to life. Snap a poster: a swarm of butterflies bursts out and flies around you.
- `spatial-answer` — Spatial answer. From dimensions to a 3D answer, then real-scale AR.
- `ask-ar` — Ask in AR. Ask out loud, and the answer writes itself in the room.

### Scan & understand

- `ar-rerun` — 3D Scan. Move around a space and watch it take shape in 3D.
- `ar-splat-room` — Room model. The room you recorded, standing on your table as a miniature.
- `ar-measure` — Measure your space. Distances, walls rising to their height, whole rooms.
- `ar-depth-occlusion` — Objects hide objects. Real surfaces hide virtual content.
- `ar-people-occlusion` — People hide objects. A person walking in front hides the model.
- `ar-face` — Face effects. Face mesh tracking with 3D overlays.
- `ar-body-tracker` — Squat coach. Counts your squats out loud and tells you when to go lower.
- `point-and-ask` — Point & Ask. On-device Gemini Nano explains the AR scene.
- `ar-scene-semantics` — Recognise outdoor surfaces. Recognize parts of the outdoor scene.
- `ar-depth-of-field` — Portrait focus. Keep the desktop fan sharp, blur the room behind it.

### Developer tools

- `model-thumbnails` — Model thumbnails. A model library drawn off screen, with no 3D view.
- `debug-overlay` — Performance test. Find the node budget for smooth 3D rendering on your device.
- `ar-plane-node` — Surface lifecycle. Watch surfaces appear and update.
- `ar-surfaces` — Surface rendering. Dots on floors, dashes on walls, rings on ceilings.
- `ar-depth-visualization` — Depth map. False-color depth map blended with camera.
- `ar-point-cloud` — Feature points. See the points your camera tracks.
- `ar-raw-depth-point-cloud` — Depth points. Explore the shape of your surroundings.
- `ar-image-stabilization` — Camera stabilization. Steadies the camera feed. The difference is subtle.
- `ar-cloud-anchor` — Shared anchors. Persistent anchors shared across devices.
- `ar-geospatial-anchors` — Location anchors. Place objects at outdoor locations.
- `ar-ml-object-label` — Object labels. Recognize objects and label them in space.
- `ar-xr` — Reference poses (preview). Hand skeleton and face mesh on Android XR headsets.

<!-- END GENERATED DEMOS -->

---

## Sketchfab streaming for samples (#1152)

SceneView's sample app (`samples/android-demo`) streams CC-BY licensed glTF models from Sketchfab on demand instead of bundling 30 MB of GLBs in the APK. The same pattern works in any SceneView consumer.

**Entry point:** `SketchfabAssetResolver.getInstance(context).resolve(slug)` returns a local `File` (Android) or `URL` (iOS) ready for `rememberModelInstance(modelLoader, "file://...")`.

**Curated registry:** `SampleAssets.byCategory["<category>"]` — categories are `solar`, `gallery`, `animation`, `park`, `ar_placement`, `physics`, `materials`. Each entry is CC-BY 4.0, validated at construction time. Every entry has a `fallbackBundledPath` (a small bundled GLB / USDZ) that the resolver serves when the network or key is unavailable.

```kotlin notest demo-app pattern — SketchfabAssetResolver/SampleAssets live in the demo app (samples/android-demo, sketchfab package), not the SDK
@Composable
fun MyDemo() {
    val context = LocalContext.current
    val resolver = remember { SketchfabAssetResolver.getInstance(context) }
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    // Warm the category cache so the first frame doesn't pop in.
    LaunchedEffect(Unit) {
        runCatching { resolver.prefetchAll("animation") }
    }

    val slug = remember { SampleAssets.byCategory["animation"].orEmpty().first() }

    // Resolve to a local file (null while downloading / staging the fallback).
    val file: File? by produceState<File?>(initialValue = null, key1 = slug.uid) {
        value = runCatching { resolver.resolve(slug) }.getOrNull()
    }

    val instance = file?.let {
        rememberModelInstance(modelLoader, "file://${it.absolutePath}")
    }

    SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
        instance?.let {
            ModelNode(
                modelInstance = it,
                scaleToUnits = slug.scaleToUnits,
                autoAnimate = slug.hasBakedAnimation,
            )
        }
    }
}
```

**Hard rules.** Never open a Sketchfab WebView / external link (Sketchfab is an invisible CDN, not a UX surface), show `slug.author` in Credits (CC-BY 4.0), and keep the bundled fallback path for offline first-frame rendering.
**LRU cache & check.** `Context.cacheDir/sketchfab/` (250 MB cap, oldest-first); `prefetchAll(category)` runs in parallel. Verifies `glTF` magic and size ≥ 12 B before returning a file.
Full recipe: `docs/docs/recipes/sketchfab-streaming.md`. Pairs with `DemoScaffold` v2 below.

---

## DemoScaffold v2 — full-screen scene + ModalBottomSheet controls (#1154)

`DemoScaffold` is the shared scaffold every sample-app demo uses. v2 ([PR #1169](https://github.com/sceneview/sceneview/pull/1169)) renders the 3D / AR scene **full-screen** under the top app bar, with a `Tune` FAB pinned bottom-right that opens a `ModalBottomSheet` containing the demo's controls.

```kotlin notest DemoScaffold and DemoBottomOverlayScope live in samples/android-demo, which is deliberately not on :snippets-check's classpath (it depends on the libraries, not the sample app)
@Composable
fun DemoScaffold(
    title: String,
    onBack: () -> Unit,
    controls: (@Composable ColumnScope.() -> Unit)? = null,
    bottomOverlay: (@Composable DemoBottomOverlayScope.() -> Unit)? = null,
    scene: @Composable BoxScope.() -> Unit,
)
```

- `controls == null` → scene fills the whole viewport, no FAB.
- `controls != null` → FAB + peek chip + sheet. Controls render inside a vertically-scrolling `Column` so v1 side-panel `controls = { ... }` blocks port unchanged.
- `bottomOverlay != null` → a floating bottom banner / status pill / answer card, laid out **by the scaffold** so it can never be masked by the bottom-end Settings FAB.

**Gestures:** tap FAB or peek chip to open sheet; long-press peek chip to toggle `DemoSettings.qaMode`. AR keeps tracking while open.

**Bottom overlays belong in `bottomOverlay`, never at a bare `Alignment.BottomCenter` (#2779):** `settingsFabReservedSpace` gives the measured width of the Settings cluster (`0.dp` when `controls == null`, floored at `SETTINGS_FAB_RESERVED_SPACE` = 104 dp otherwise), so end-padding stays clear of the FAB regardless of font scale or locale without shrinking centered pills:

```kotlin notest the demo app's own scaffold, not a library API
DemoScaffold(
    title = stringResource(R.string.demo_my_title),
    onBack = onBack,
    controls = { /* … */ },
    bottomOverlay = {
        Surface(modifier = Modifier.fillMaxWidth().padding(end = settingsFabReservedSpace)) { /* … */ }
        Box(
            modifier = Modifier.fillMaxWidth().padding(end = settingsFabReservedSpace),
            contentAlignment = Alignment.Center,
        ) { Text(text = status) }
        DemoStatusBanner(text = status, tone = DemoStatusTone.Progress)
    },
) { /* scene */ }
```

**Picker pattern.** The horizontal-scroll FilterChip row in the controls sheet picks between bundled / streamed assets. Used in `OrbitalARDemo`, `ModelViewerDemo`, `AnimationPhysicsDemo`:

```kotlin notest demo-app pattern — SampleAssets/selectedSlug live in the demo app (samples/android-demo), not the SDK
controls = {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = selectedSlug == null,
            onClick = { selectedSlug = null },
            label = { Text("Bundled") },
        )
        SampleAssets.byCategory["ar_placement"].orEmpty().forEach { slug ->
            FilterChip(
                selected = selectedSlug?.uid == slug.uid,
                onClick = { selectedSlug = slug },
                label = { Text(slug.displayName) },
            )
        }
    }
}
```

Full recipe: `docs/docs/recipes/demo-settings-sheet.md`.

---
