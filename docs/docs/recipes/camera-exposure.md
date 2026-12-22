---
# Generated from samples/recipes/camera-exposure.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/camera-exposure.md
title: "AR Camera Exposure"
description: "Fix a washed-out or too-dark AR camera preview. A complete Jetpack Compose sample for SceneView {{ sceneview_version }}, imports included."
---

# AR Camera Exposure

Fix a washed-out or too-dark AR camera preview.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below.

!!! example "Prompt for a coding agent"
    Build an Android AR camera screen in Jetpack Compose with a slider to adjust the camera preview exposure at runtime.

On some devices the AR camera preview looks overexposed (white / blown-out) or underexposed
compared to the device's native camera app. `ARSceneView(cameraExposure = ...)` overrides the
renderer-side exposure of the whole AR frame.

> ⚠️ **Semantics:** `cameraExposure` is Filament's **absolute exposure
> scale** (the single-`Float` `setExposure` overload — `1.0 ≈ ISO 100 ≈ EV 0`). It is **NOT a
> signed EV-stop bias**: a negative value clamps to zero and renders a **fully black frame**.
> Realistic range is roughly `0.05`–`16`
> ([#1179](https://github.com/sceneview/sceneview/issues/1179)).

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARSceneView

@Composable
fun ARWithAdjustableExposure() {
    // Absolute exposure scale: > 1.0 = brighter, < 1.0 = darker, null = default.
    // Keep strictly positive — negative values clamp to black.
    var exposure by remember { mutableFloatStateOf(1f) }

    Column(modifier = Modifier.fillMaxSize()) {
        ARSceneView(
            modifier = Modifier.weight(1f),
            cameraExposure = exposure,
        ) {
            // Declare your AR nodes here
        }

        Slider(
            value = exposure,
            onValueChange = { exposure = it },
            valueRange = 0.05f..8f,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        Text(
            text = "Exposure scale: ${"%.2f".format(exposure)}x",
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 16.dp),
        )
    }
}
```

For a fixed override without a slider, pass a constant such as `cameraExposure = 2.0f`
(brighten) or `cameraExposure = 0.5f` (darken) directly to `ARSceneView`.

## Key concepts

| Concept | Detail |
|---|---|
| Parameter | `cameraExposure: Float?` on `ARSceneView` |
| Unit | Absolute exposure scale (`1.0 ≈ ISO 100 ≈ EV 0`) — **not** EV stops |
| Default | `null` — uses SceneView's tuned AR camera defaults (recommended) |
| `1.0f` | Reference exposure |
| Values `> 1.0` | Brighter preview (e.g. `2.0f`, `4.0f`) |
| Values in `(0, 1)` | Darker preview (e.g. `0.5f`, `0.25f`) |
| Negative values | ⛔ Clamp to zero → fully black framebuffer — never use |
| Realistic range | ~`0.05`–`16` |

## When to use this

- Camera preview looks **too dark** → try `cameraExposure = 2.0f`
- Camera preview looks **washed out / blown-out** → try `cameraExposure = 0.5f`
- Preview differs visually from the device's stock camera app

## When NOT to use this

Leave `cameraExposure = null` (the default) on devices where the preview already looks correct.
The override bypasses SceneView's per-device AR camera tuning (correct for both back- and
front-camera sessions), so only set it when you observe an actual problem.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/camera-exposure.md)
