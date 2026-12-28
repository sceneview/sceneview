---
# Generated from samples/recipes/camera-exposure.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/camera-exposure.md
title: "Object Exposure in AR (not the camera image)"
description: "My AR object is too dark or too bright in the room, or the camera image itself is too dark. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Object Exposure in AR (not the camera image)

My AR object is too dark or too bright in the room, or the camera image itself is too dark.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below.

!!! example "Prompt for a coding agent"
    Build an Android AR screen in Jetpack Compose where I tap to place a 3D model, with a slider that makes the model brighter or darker, from -2 to +2 stops, and leaves the camera image as it is.

![The same orange chair in the same room three times: darker, as placed, then brighter, while the room looks the same](../assets/images/recipes/camera-exposure.webp){ width=1280 height=477 }
{ .sv-shot-wide }

One stop down, no change, one stop up: the chair changes, the room does not.
{ .sv-shot-cap }

Exposure makes the 3D objects brighter or darker. It never changes the camera image, which
SceneView draws as ARCore delivers it. Pick the line that matches what you see:

| What you see | What to change |
|---|---|
| The object is too dark or too bright next to the real things around it | The exposure of your own `cameraNode`, in stops: the code below |
| The object gets dark when the room is dark, and must stay well lit | [Keep the light constant](#keep-the-light-constant) |
| The camera image itself is too dark | [Brighten the camera image](#brighten-the-camera-image) |
| The objects are entirely white, and the code sets `cameraExposure` | [Remove it](#leave-cameraexposure-alone) |

## Android (Kotlin + Jetpack Compose)

Move the phone until dots appear on a surface, tap there to place the chair, then move the slider.
Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import io.github.sceneview.ar.ARDefaultCameraNode
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.placementHit
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import kotlin.math.pow

@Composable
fun ARObjectExposure(modelUrl: String = MODEL_URL) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberARCameraNode(engine)
    val model = rememberModelInstance(modelLoader, modelUrl)
    var frame by remember { mutableStateOf<Frame?>(null) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var stops by remember { mutableFloatStateOf(0f) }

    // One stop up doubles the ISO: objects twice as bright. One stop down halves it.
    LaunchedEffect(cameraNode, stops) {
        cameraNode.setExposure(
            ARDefaultCameraNode.DEFAULT_APERTURE,
            ARDefaultCameraNode.DEFAULT_SHUTTER_SPEED,
            ARDefaultCameraNode.DEFAULT_ISO * 2f.pow(stops),
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Tap a detected surface to place the object.
        ARSceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            planeRenderer = anchor == null,
            onSessionUpdated = { _, updatedFrame -> frame = updatedFrame },
            onSessionPaused = { frame = null },
            onSessionFailure = {
                frame = null
                anchor = null
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, _ ->
                    if (anchor == null) {
                        anchor = frame
                            ?.let { placementHit(it, event.x, event.y, instantPlacement = false) }
                            ?.createAnchorOrNull()
                    }
                },
            ),
        ) {
            anchor?.let { placed ->
                AnchorNode(anchor = placed) {
                    model?.let { ModelNode(modelInstance = it) }
                }
            }
        }

        Text(
            text = "Object exposure: ${"%+.1f".format(stops)} stops",
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Slider(
            value = stops,
            onValueChange = { stops = it },
            valueRange = -2f..2f,
            steps = 7,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

private const val MODEL_URL = "https://sceneview.dev/models/platforms/SheenChair.glb"
```

For a fixed correction, drop the slider and start `stops` at the value you chose.
`AutoPlacementScene` has no `cameraNode` parameter: place the object in `ARSceneView`, as here.

## Keep the light constant

By default, the main light and the reflections follow the light that ARCore measures in the room: a
dark room gives a dark object. Turn that estimate off to keep the default lights of SceneView
everywhere. `AutoPlacementScene` takes the same `sessionConfiguration`.

```kotlin
import androidx.compose.runtime.Composable
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView

@Composable
fun ARConstantLight() {
    ARSceneView(
        // Runs once, when the session is created.
        sessionConfiguration = { _, config ->
            config.lightEstimationMode = Config.LightEstimationMode.DISABLED
        },
    ) {
        // Your AnchorNode and ModelNode
    }
}
```

## Brighten the camera image

ARCore sets the exposure of the phone's camera by itself and has no setting for it. Two things help:

- **Light the room.** `flashMode = Config.FlashMode.TORCH` turns on the torch of the phone, if it has
  one. ARCore tracks better too. The parameter follows your state, so a button can switch it.
- **Brighten the final picture.** The color grading of the view applies to the camera image and to
  the objects together. It brings back no detail, and shows the noise of a dark image more.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.google.android.filament.ColorGrading
import com.google.android.filament.ToneMapper
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberARView
import io.github.sceneview.rememberEngine

@Composable
fun ARBrighterPicture(torch: Boolean = false, stops: Float = 1f) {
    val engine = rememberEngine()
    val view = rememberARView(engine)
    DisposableEffect(view, stops) {
        val default = view.colorGrading
        val brighter = ColorGrading.Builder()
            .toneMapper(ToneMapper.Filmic())
            .luminanceScaling(true)
            .exposure(stops)
            .build(engine)
        view.colorGrading = brighter
        onDispose {
            view.colorGrading = default
            engine.destroyColorGrading(brighter)
        }
    }

    ARSceneView(
        engine = engine,
        view = view,
        flashMode = if (torch) Config.FlashMode.TORCH else Config.FlashMode.OFF,
    ) {
        // Your AnchorNode and ModelNode
    }
}
```

Keep `ToneMapper.Filmic()` and `luminanceScaling(true)`: the camera image is prepared for this pair,
and its colors drift with another one.

## Leave `cameraExposure` alone

Keep `ARSceneView(cameraExposure = …)` at `null`. It is an absolute exposure, neither stops nor a
multiplier: `0.5f` and `2f`, which this page advised up to 4.84, both draw the chair above entirely
white. No value comes closer than 1,700 times too bright, and none changes the camera image.

## Key concepts

| Concept | Detail |
|---|---|
| One stop up, one stop down | Twice the ISO, half the ISO |
| Default exposure | `ARDefaultCameraNode`: f/12, 1/200 s, ISO 200 |
| What it changes | Lit 3D objects. Not the camera image, nor objects with an unlit material |

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-exposure.md)
