---
# Generated from samples/recipes/camera-exposure.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/camera-exposure.md
title: "AR Camera Exposure"
description: "Fix a washed-out or too-dark AR camera preview. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# AR Camera Exposure

Fix a washed-out or too-dark AR camera preview.

Add `implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below.

!!! example "Prompt for a coding agent"
    Build an Android AR camera screen in Jetpack Compose with a slider to adjust the camera preview exposure at runtime.

<div class="sv-diagram-box">
<svg class="sv-diagram" viewBox="0 0 720 240" role="img" aria-label="Filament camera exposure controls: aperture, shutter speed, and ISO sensitivity feed tone mapping" xmlns="http://www.w3.org/2000/svg"><rect x="20" y="28" width="210" height="184" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="125" y="54" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">OPTICAL INPUTS</text><text x="38" y="88" fill="var(--text)" font-size="13" font-weight="600">Aperture</text><text x="212" y="88" text-anchor="end" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">f/1.8 – f/16</text><text x="38" y="126" fill="var(--text)" font-size="13" font-weight="600">Shutter</text><text x="212" y="126" text-anchor="end" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">1/1000 – 1/15 s</text><text x="38" y="164" fill="var(--text)" font-size="13" font-weight="600">Sensitivity</text><text x="212" y="164" text-anchor="end" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">ISO 100 – 1600</text><text x="125" y="196" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Match AR camera feed EV</text><line x1="230" y1="120" x2="274" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="274,120 267.8,123.2 267.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="280" y="42" width="208" height="156" rx="10" fill="var(--surface-raised)" stroke="var(--brand-sceneview-text)" stroke-width="1.4"/><text x="384" y="68" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">FILAMENT CAMERA</text><text x="384" y="102" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">camera.setExposure(</text><text x="384" y="120" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">  aperture, shutter, iso</text><text x="384" y="138" text-anchor="middle" class="sv-svg-mono" fill="var(--text-dim)" font-size="10.5">)</text><text x="384" y="176" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">ACES tone curve scales IBL + lights</text><line x1="488" y1="120" x2="532" y2="120" stroke="var(--brand-sceneview-text)" stroke-width="1.6"/><polygon points="532,120 525.8,123.2 525.8,116.8" fill="var(--brand-sceneview-text)"/><rect x="538" y="28" width="162" height="184" rx="10" fill="var(--surface)" stroke="var(--hairline)" stroke-width="1.2"/><text x="619" y="54" text-anchor="middle" fill="var(--brand-sceneview-text)" font-size="10.5" font-weight="700" letter-spacing="0.06em">FRAME RESULT</text><rect x="558" y="74" width="122" height="28" rx="6" fill="var(--page)" stroke="var(--hairline)"/><text x="619" y="92" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Bright sun · EV 15</text><rect x="558" y="112" width="122" height="28" rx="6" fill="var(--page)" stroke="var(--hairline)"/><text x="619" y="130" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Indoor room · EV 7</text><rect x="558" y="150" width="122" height="28" rx="6" fill="var(--page)" stroke="var(--hairline)"/><text x="619" y="168" text-anchor="middle" fill="var(--text-dim)" font-size="11.5">Zero clipped whites</text></svg>
<p class="sv-shot-cap">Filament physical exposure matches CG model luminance to bright outdoor or dim indoor AR camera feeds.</p>
</div>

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
