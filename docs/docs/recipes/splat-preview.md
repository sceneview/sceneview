---
# Generated from samples/recipes/splat-preview.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/splat-preview.md
title: "Gaussian Splat Viewer"
description: "Orbit a Gaussian splat capture and adjust how many splats the phone draws. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Gaussian Splat Viewer

Orbit a Gaussian splat capture and adjust how many splats the phone draws.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Photographic 3D](https://sceneview.dev/open/?demo=splat-preview) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose Gaussian splat viewer with SceneView. Load a PLY, SPZ or SPLAT file, frame the subject, and use a slider to limit the number of splats without decoding the file again.

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.85 or later for `scaleToUnits` on `SplatNode`.

You get a rainbow sphere of 8,000 splats, a small test file. To see your own scan, save it as `app/src/main/assets/splats/scan.spz` and call `SplatViewer("splats/scan.spz")`.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberSplatCloud
import kotlin.random.Random

@Composable
fun SplatViewer(file: String = "https://sceneview.dev/web-demo/models/splats/rainbow_sphere.ply") {
    val cloud = rememberSplatCloud(file) // null while it loads
    var share by remember { mutableFloatStateOf(1f) }
    // The same seed keeps the same splats as the slider moves.
    val shown = remember(cloud, share) {
        val random = Random(0)
        cloud?.let { BooleanArray(it.count) { random.nextFloat() < share } }
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
                cloud?.let { SplatNode(splatCloud = it, shownSplats = shown, scaleToUnits = 1f, centerOrigin = Position(0f)) }
            }
            if (cloud == null) CircularProgressIndicator()
        }
        Slider(value = share, onValueChange = { share = it }, modifier = Modifier.padding(16.dp))
    }
}
```

## What the slider changes

- From 4.88, `SplatNode(file)` centers the scan. The slider needs the cloud form, which keeps the original pivot by default. `centerOrigin = Position(0f)` keeps the same framing when you switch.

- `scaleToUnits` sizes the longest side of the subject to one meter. The studio camera frames it and the node sorts the splats as you orbit.
- `shownSplats` says which splats to draw. Here a random share of them stays, so the scan thins out evenly. The full cloud stays in memory.
- `splatCount` draws fewer too, but it drops the splats closest to the camera first: you see into the scan. Keep it for reveal effects.
- You can ship without the slider. On a phone that falls behind, `SplatNode` draws fewer splats by itself.
- `rememberSplatCloud` also returns `null` when the file cannot be read, and the log says why. To tell the person, call `loadSplatCloud(context, file)` from a coroutine: it throws `IOException` or `SplatParseException`.
- If your PLY or SPLAT scan stands on its head, add `rotation = Rotation(x = 180f)` to `SplatNode`. SPZ files come out upright.
- A PLY scan needs Gaussian attributes. For a PLY triangle mesh, use `rememberModelInstance(modelLoader, url)` and `ModelNode`.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/splat-preview.md)
