---
# Generated from samples/recipes/point-and-ask.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/point-and-ask.md
title: "Point & Ask — explain what the camera sees (on-device AI)"
description: "Build an AR app where the user taps and AI explains what the camera sees. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Point & Ask — explain what the camera sees (on-device AI)

Build an AR app where the user taps and AI explains what the camera sees.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Point & Ask](https://sceneview.dev/open/?demo=point-and-ask) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build an offline Android AR screen in Jetpack Compose where tapping captures the camera frame and asks on-device Gemini Nano to describe what the camera sees.

![The user taps, the camera frame becomes a bitmap, Gemini Nano answers on the device, and a Compose card shows the answer](../assets/images/recipes/diagram-point-and-ask-light.svg){ .sv-theme-light width=460 height=382 }![The user taps, the camera frame becomes a bitmap, Gemini Nano answers on the device, and a Compose card shows the answer](../assets/images/recipes/diagram-point-and-ask-dark.svg){ .sv-theme-dark width=460 height=382 }
{ .sv-diagram }

Fully offline: the AR camera frame goes to **Gemini Nano on-device** (ML Kit GenAI
Prompt API via AICore) — no cloud, frames never leave the device.

## Android (Kotlin + Jetpack Compose)

```gradle
// minSdk 26+ (demo app uses 28). No model asset in the APK — Gemini Nano lives
// in the system AICore app (Pixel 8+, recent flagships).
implementation("com.google.mlkit:genai-prompt:1.0.0")
```

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.TrackingState
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.*
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.cameraImage
import io.github.sceneview.ar.arcore.toArgbBitmap
import io.github.sceneview.rememberOnGestureListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PointAndAsk() {
    val scope = rememberCoroutineScope()
    val generativeModel = remember { Generation.getClient() }
    var ready by remember { mutableStateOf(false) }
    var captureRequested by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { ready = generativeModel.checkStatus() == FeatureStatus.AVAILABLE }
    DisposableEffect(Unit) { onDispose { generativeModel.close() } }

    Box(Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            onSessionUpdated = { _, frame ->
                if (captureRequested && frame.camera.trackingState == TrackingState.TRACKING) {
                    frame.cameraImage()?.let { image ->
                        captureRequested = false
                        scope.launch {
                            val bitmap = withContext(Dispatchers.Default) {
                                image.use { it.toArgbBitmap(rotationDegrees = 90) }
                            } ?: return@launch
                            try {
                                val req = generateContentRequest(
                                    ImagePart(bitmap), TextPart("What am I looking at? Answer in one short sentence."),
                                ) {}
                                answer = generativeModel.generateContent(req).candidates.firstOrNull()?.text
                            } finally { bitmap.recycle() }
                        }
                    }
                }
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { _, _ -> if (ready) captureRequested = true },
            ),
        )
        answer?.let {
            Surface(Modifier.align(Alignment.BottomCenter).padding(16.dp), shape = MaterialTheme.shapes.large) {
                Text(it, Modifier.padding(16.dp))
            }
        }
    }
}
```

Handle `FeatureStatus.DOWNLOADABLE` by calling `generativeModel.download()` (a `Flow` of
progress), and `FeatureStatus.UNAVAILABLE` by showing an explanation on unsupported devices.
Always acquire `frame.cameraImage()` on the current frame and close it inside `use { }` off
the main thread — a leaked CPU image stalls ARCore within a few frames.

### Streamed answers (progressive display)

`generateContent` above returns the full answer in one shot — simplest to start
with. For a live "typing" card, use `generateContentStream`: it emits text
**deltas** to concatenate as they arrive (this is what the reference demo does):

```kotlin
var text = ""
generativeModel.generateContentStream(
    generateContentRequest(ImagePart(bitmap), TextPart(question)) {}
).collect { chunk ->
    chunk.candidates.firstOrNull()?.text?.let { delta ->
        text += delta
        answer = text          // recomposes the card per delta
    }
}
```

### Composited capture — let the AI see your virtual objects

`frame.cameraImage()` above captures the **camera image only** — placed 3D nodes are
invisible to the model. To let the AI see the *augmented* scene (camera + virtual
objects, exactly what the user sees), capture the composited window with
[`PixelCopy`](https://developer.android.com/reference/android/view/PixelCopy) instead:

```kotlin
// Hide your Compose overlays first (a state flag + one-frame settle delay), or
// they get baked into the AI's input image.
val activity = context.findActivity() ?: return   // unwrap Activity from ContextWrapper
val decor = activity.window.decorView
val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
PixelCopy.request(activity.window, bitmap, { result ->
    if (result == PixelCopy.SUCCESS) ask(bitmap) else bitmap.recycle()
}, Handler(Looper.getMainLooper()))
```

Trade-offs: no YUV conversion or rotation mapping needed (the copy is already an
upright ARGB screen frame), but every visible overlay ends up in the image — hide
them for the capture. Use `cameraImage()` when you want the raw camera view only;
use `PixelCopy` when the question is about the augmented scene ("Is there an
animal in this room?" after placing a virtual dog).

### World-anchored answers — pin each answer where the user tapped

Instead of stacking answers in a screen-space overlay, pin each one **in the room**
at the tapped surface: hit-test the tap, anchor the hit, and render the card on a
`ViewNode` under an `AnchorNode`. From 4.87 the card inherits your theme and turns
toward the camera as you walk around it. The anchor keeps it on the object it describes.

```kotlin
class AnswerPanel(val id: Int, val anchor: Anchor) {
    var text by mutableStateOf("")
}

@Composable
fun AnchoredAnswers(onAsk: (AnswerPanel?) -> Unit) {
    val panels = remember { mutableStateListOf<AnswerPanel>() }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var nextId by remember { mutableIntStateOf(0) }

    ARSceneView(
        planeRenderer = true,
        onSessionUpdated = { _, frame ->
            latestFrame = frame.takeIf { it.camera.trackingState == TrackingState.TRACKING }
        },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, _ ->
                // On a horizontal plane, local +Y lifts the card above the hit.
                val hit = latestFrame?.hitTest(event)?.firstOrNull { result ->
                    val t = result.trackable
                    t.trackingState == TrackingState.TRACKING &&
                        (t is Point || (t is Plane &&
                            t.type == Plane.Type.HORIZONTAL_UPWARD_FACING &&
                            t.isPoseInPolygon(result.hitPose)))
                }
                val panel = hit?.createAnchorOrNull()?.let { AnswerPanel(nextId++, it) }
                if (panel != null) {
                    if (panels.size == 4) panels.removeAt(0)
                    panels += panel
                }
                // Stream the answer into panel.text, or show it on screen if panel is null.
                onAsk(panel)
            }
        ),
    ) {
        panels.forEach { panel ->
            key(panel.id) {
                AnchorNode(anchor = panel.anchor) {
                    ViewNode(
                        position = Position(y = 0.12f),
                        scale = Scale(0.3125f), // 320 dp at 250 dp per meter, scaled to 40 cm
                    ) { Card(Modifier.width(320.dp)) { Text(panel.text) } }
                }
            }
        }
    }
}
```

Combining this with the composited capture above: the anchored cards are UI, not
scenery, so hide them for the capture (`isVisible = false` on the `ViewNode`, same
flag as your 2D overlays) — otherwise the model reads its own earlier answers back
as part of the next question. Placed props stay visible on purpose: they are what
you want the model to see.

## Key concepts

| Concept | Android |
|---|---|
| On-device model | Gemini Nano via AICore (`Generation.getClient()`) |
| Availability gate | `checkStatus()` → `AVAILABLE` / `DOWNLOADABLE` / `UNAVAILABLE` |
| Frame capture (camera only) | `frame.cameraImage()` inside `onSessionUpdated` (current frame only) |
| Frame capture (composited) | `PixelCopy.request(activity.window, …)` — camera + virtual objects, hide overlays first |
| YUV → Bitmap | `Image.toArgbBitmap(rotationDegrees)` — off main thread, close the Image |
| Multimodal ask | `generateContent(generateContentRequest(ImagePart, TextPart) {})` |
| Streamed answers | `generateContentStream(request)` — a `Flow` of text deltas to concatenate |
| World-anchored answers | `frame.hitTest(e)` → `hit.createAnchorOrNull()` → `AnchorNode(anchor) { ViewNode { … } }`, which detaches its anchor when it leaves |
| Rotation | 90° at portrait `ROTATION_0` (map from display rotation for other orientations) |
| Emulator QA | AICore is never available on emulators — inject a canned engine under QA mode (see `PointAndAskDemo.kt` / `AskEngine.kt`) |

Reference demo: [`PointAndAskDemo.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/demos/PointAndAskDemo.kt)
(demo id `point-and-ask`), with the production-grade extras: download CTA with
progress, **composited `PixelCopy` capture** (the model sees placed 3D props —
long-press drops one), overlays hidden during capture, deterministic QA engine,
streamed answers with a live typing cursor, a free-form question field (blank
falls back to the default prompt), an offline badge (`ConnectivityManager`
active-network check), an auto-dismissing answer card, and **world-anchored answer
panels** (one `AnchorNode` + `ViewNode` per tap that lands on a tracked surface,
hidden during the capture, with the screen-space card as the fallback).

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/point-and-ask.md)
