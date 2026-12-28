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

From 4.86, pass `objectExposure = 1f` to `ARSceneView` or `AutoPlacementScene` to brighten
all lit objects by one stop. This doubles their exposure before tone mapping. Try `-1f` for
half the exposure or `0f` to reset. The camera image, unlit materials, the glow of emissive
ones and contact shadows stay the same.

If the object should look the same in every room, [keep the light constant](#keep-the-light-constant).
If the room itself looks dark, [brighten the camera image](#brighten-the-camera-image).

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.placementHit
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ARObjectExposure(modelUrl: String = MODEL_URL) {
    var frame by remember { mutableStateOf<Frame?>(null) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var stops by remember { mutableFloatStateOf(0f) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Tap a detected surface to place the object.
        ARSceneView(
            modifier = Modifier.weight(1f),
            objectExposure = stops,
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
            val model = rememberModelInstance(modelLoader, modelUrl)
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

For automatic placement, pass the same `objectExposure = stops` to `AutoPlacementScene`.
The slider works before and after placement. For a fixed correction, pass a number directly.

## Migrating from `cameraExposure`

If the object is white, remove `cameraExposure` and start at `objectExposure = 0f`.
The deprecated overload still sends its value to Filament on the old absolute scale.
There is no direct substitution. If you used the 4.85 recipe, remove the custom camera
and its `LaunchedEffect` and pass the slider's stops directly.

With your own `cameraNode`, the stops start from the exposure it has when the scene appears, so
set yours when you create the node. Returning to zero or removing the scene gives it back. With
the default camera, the range is about -4 to +10 stops.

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

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-exposure.md)
