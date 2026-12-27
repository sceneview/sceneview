---
# Generated from samples/recipes/splat-preview.md by tools/generate-recipes-index.mjs. Edit the recipe, not this page.
recipe: samples/recipes/splat-preview.md
title: "Gaussian Splat Viewer"
description: "Orbit a Gaussian splat capture and adjust how many points the phone draws. Jetpack Compose code for SceneView {{ sceneview_version }}, imports included."
---

# Gaussian Splat Viewer

Orbit a Gaussian splat capture and adjust how many points the phone draws.

Add `implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")` to your app, then paste the Kotlin file below. To see it running, open [Photographic 3D](https://sceneview.dev/open/?demo=splat-preview) in the Android demo app.

!!! example "Prompt for a coding agent"
    Build a Jetpack Compose Gaussian splat viewer with SceneView. Load a PLY, SPZ or SPLAT file, frame the subject, and use a slider to limit the number of splats without decoding the file again.

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.85 or later for `scaleToUnits` on `SplatNode`.

Try the small rainbow sphere first. To show a phone scan, replace the URL with a path such as `"splats/scan.spz"` under `app/src/main/assets/`.

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.core.splat.SplatParseException
import io.github.sceneview.loadSplatCloud
import java.io.IOException

@Composable
fun SplatViewer(url: String = "https://sceneview.dev/web-demo/models/splats/rainbow_sphere.ply") {
    val context = LocalContext.current
    val scan by produceState<Result<SplatCloud>?>(null, url) {
        value = null
        value = try {
            Result.success(loadSplatCloud(context, url))
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: SplatParseException) {
            Result.failure(e)
        }
    }
    val cloud = scan?.getOrElse { return Text("Could not open this scan") }
        ?: return Text("Loading scan…")
    var fraction by remember(cloud) { mutableFloatStateOf(1f) }
    val limit = (cloud.count * fraction).toInt()

    Column(Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.weight(1f), stage = SceneStage.Studio) {
            SplatNode(splatCloud = cloud, scaleToUnits = 1f, splatCount = limit)
        }
        Text("Up to $limit of ${cloud.count} splats")
        Slider(value = fraction, onValueChange = { fraction = it })
    }
}
```

## What the slider changes

- `scaleToUnits` sizes the longest side of the subject to one meter. The studio camera frames it and the node sorts the splats as you orbit.
- `splatCount` caps the number drawn. Adaptive detail can draw fewer to keep up. The full cloud stays in memory.
- `loadSplatCloud` reads and decodes the scan off the main thread. If you have a bundled file and can show the same placeholder for loading and failure, `rememberSplatCloud("splats/scan.spz")` returns `null` for both.
- A PLY scan needs Gaussian attributes. For a PLY triangle mesh, use `rememberModelInstance(modelLoader, url)` and `ModelNode`.

---

[All recipes](../recipes.md) · [This recipe on GitHub](https://github.com/sceneview/sceneview/blob/main/samples/recipes/splat-preview.md)
