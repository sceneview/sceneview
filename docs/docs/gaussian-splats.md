---
title: "Show a .splat, .spz or .ply Scan on Android (Gaussian Splatting)"
description: "Open a 3D Gaussian splat scan, .splat, .spz or .ply, in Jetpack Compose, in AR with ARCore and on the web: the code, what each format needs, and the limits."
---

# How do I render 3D Gaussian splats on Android?

## Answer

From 4.88, write `SceneView { SplatNode("splats/scan.splat") }`. The same call inside `ARSceneView` opens a scan in AR. For earlier versions, use `rememberSplatCloud("splats/scan.splat")?.let { SplatNode(splatCloud = it) }`.

Add `io.github.sceneview:sceneview:{{ sceneview_version }}` for 3D or `io.github.sceneview:arsceneview:{{ sceneview_version }}` for AR. `.splat` files need SceneView 4.84 or later; `.spz` and `.ply` also open with older versions.

SceneView decodes the file off the main thread, renders oriented 2D covariance ellipses with Google Filament, splits clouds above 32,767 splats into instanced batches, and runs a back-to-front painter's sort off the main thread as the camera moves.

!!! info "Formats and current limits"
    - **`.splat`** stores 32 bytes per point without a file header. Keep the `.splat` extension in the file name or URL path. Android also checks the display name of a `content://` document.
    - **Niantic `.spz`** (gzip v2 and v3, ZSTD `NGSP` v4) and **INRIA `.ply`** (`binary_little_endian 1.0`) are recognized by their headers. Convert ASCII and big-endian PLY captures to binary little-endian first.
    - **Rendering limits:** spherical harmonics degree 0 (view-independent color), premultiplied alpha blending, half-float centers (~1 cm precision at 16 m — best for object and room-scale scans).
    - **`SceneStage.Studio` does not frame a scan in 4.84:** the camera stays in front of the origin, and a scan centered somewhere else is out of view. Set `position` and `scale` on the `SplatNode`, or place your own `cameraNode`, which frames the scene instead of the stage.

## 3D viewer in Jetpack Compose

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView

@Composable
fun SplatScreen() {
    SceneView(stage = SceneStage.Studio) { SplatNode("splats/scan.splat") }
}
```

**Switching to a decoded cloud can move the scan.** `SplatNode(path)` centers the subject for Studio. `SplatNode(cloud)` keeps the original pivot. To match the path form use `SplatNode(cloud, centerOrigin = Position(0f))` with `import io.github.sceneview.math.Position`. To keep the original pivot, pass `centerOrigin = null` in both forms.

The previous scan stays visible until a replacement succeeds. Use `onState` for loading and `AssetLoadState.Failed.error`, as on [ModelNode](nodes.md#modelnode). Clear a separate indicator when removing the scan, since cancellation sends no final event. Calls load independently. To share the same decoded cloud between nodes, use `rememberSplatCloud`.

`rememberSplatCloud` accepts an asset path (`"splats/scan.splat"` under `src/main/assets/`), an absolute file path, or a `file://`, `content://`, or `http(s)://` URI. It returns `null` while loading or on failure and logs errors under the `SceneView` tag. To handle errors yourself, call `io.github.sceneview.loadSplatCloud(context, fileLocation)` from a coroutine.

Android limits raw SPLAT input as it reads to leave room for decoding, sorting, and texture uploads. For compressed SPZ, the decode budget is three quarters of the app’s maximum Java heap after subtracting the file size.

The SDK preserves the axes of raw SPLAT and INRIA PLY. If the capture uses Y down and Z forward, import `io.github.sceneview.math.Rotation` and pass `rotation = Rotation(x = 180f)` to `SplatNode`. The Android demo applies this rotation automatically to both formats and leaves SPZ upright.

## Set its size and stand it on the floor (since 4.85)

A scan comes at the size and place the phone gave it. Since 4.85, `SplatNode` takes the same `scaleToUnits` and `centerOrigin` as `ModelNode`:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberSplatCloud

@Composable
fun ScanOnTheFloor() {
    val cloud = rememberSplatCloud("splats/scan.spz")
    // By default, SceneView centers what it shows.
    SceneView(modifier = Modifier.fillMaxSize(), autoCenterContent = false) {
        cloud?.let {
            SplatNode(
                splatCloud = it,
                scaleToUnits = 1f, // 1 m for its longest side
                centerOrigin = Position(0f, -1f, 0f), // standing on y = 0
            )
        }
    }
}
```

- `scaleToUnits` replaces `scale`, which is then ignored.
- `centerOrigin` makes that point the origin of the node. The scan turns and is scaled about it, by `rotation`, `scale` or two fingers, and `position` says where it goes.
- With either option, `SceneView` uses the subject box for centering and touch. On the cloud overload, set `apply = { isEditable = true }` to turn and scale the scan with two fingers. Without either option, the scan stays where the file places it and has no collision shape.
- From 4.88, Studio and `autoFitContent` can frame the shape of that subject more closely. For scans with at least 1,000 splats they use sampled centers inside the subject box. Smaller scans keep the full box.
- The size is the subject's. A scan always holds a few splats lost far away or under its floor, so the outermost 0.5% at each end of each axis are left out of the measure. They are still drawn.
- If more than about 0.5% of the splats are lost under the floor, or 1% all around, the box grows to them. A capture that kept its surroundings is measured with them. Crop the scan first.
- `centerOrigin` follows the axes of the file. For a Y-down file shown with `rotation = Rotation(x = 180f)`, the bottom is `Position(0f, 1f, 0f)`.
- Before 4.85, set `scale` and `position` yourself.

## In ARCore (`ARSceneView`)

`SplatNode` is a member of `SceneScope`, which `ARSceneScope` inherits. It automatically sorts for the live AR camera:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberSplatCloud

@Composable
fun ARSplatScreen() {
    val cloud = rememberSplatCloud("splats/scan.splat")
    ARSceneView(modifier = Modifier.fillMaxSize()) {
        cloud?.let {
            SplatNode(splatCloud = it, position = Position(z = -2f))
        }
    }
}
```

## Adaptive detail

Drawing hundreds of thousands of splats at once can stall the GPU. Android and web start with
up to **8,192 splats** and increase detail while the GPU keeps up.

**On Android after 4.88**, neighboring splats merge into larger ones so the scan keeps its shape
at lower counts. When blending pixels is expensive, the renderer can also shorten each splat
and increase its opacity. It favors closed surfaces over a higher frame rate. Very close views
or a severely overloaded GPU can still leave gaps. The web viewer omits splats above its budget.

- Use `splatCount` to cap the count on Android. The change appears after the next sort. Zero hides the scan immediately. To clip or reveal part of the scan, use [`shownSplats`](migration.md#splatcount-keeps-the-scan-whole-6265).
- Read `SplatNode.drawnSplatCount` inside `SceneView(onFrame = { … })` to follow the actual count. A large scan starts at zero while the first sort runs. On the web, read `handle.drawnSplatCount`.
- For screenshots and benchmarks, you can turn off automatic adjustments.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberSplatCloud

@Composable
fun FullDetailSplatScreen() {
    val cloud = rememberSplatCloud("splats/scan.splat")
    SceneView(modifier = Modifier.fillMaxSize()) {
        cloud?.let {
            SplatNode(
                splatCloud = it,
                apply = { adaptiveDetail = false },
            )
        }
    }
}
```

To control surrounding scene post-processing (shadows, SSAO, bloom, dynamic resolution) when combining splats with PBR models, pass `renderQuality = RenderQuality.Performance` (see [Performance](performance.md)).

## Parsing directly in Kotlin Multiplatform

`SplatParser` lives in `io.github.sceneview:sceneview-core:{{ sceneview_version }}` with pure-Kotlin gzip and ZSTD decoders:

- `SplatParser.parse(bytes, fileName)` — reads all three formats. Pass a decoded file name, an absolute URL, or the path of a relative URL.
- `SplatParser.fromSplat(bytes)` — decodes known raw SPLAT data without a file name.
- `SplatParser.parse(bytes, maxDecodedBytes)` — recognizes `.ply` and `.spz` v2–v4 by their headers.
- `SplatParser.fromPly(bytes)` — INRIA binary little-endian `.ply`
- `SplatParser.fromSpz(bytes, maxDecodedBytes)` — Niantic `.spz` v2, v3 (gzip), or v4 (ZSTD `NGSP`)

## Web (Alpha)

To preview a `.splat` capture, [open the 3D viewer](https://sceneview.dev/view) and drop the file or paste its HTTPS link.

Use the main `createViewer` entry of `sceneview-web`. The viewer reads `.splat`, `.spz` and `.ply`, up to 2^24 splats. Keep `.splat` in the URL path.

```js
sceneview.createViewer("scene-canvas").then(async (viewer) => {
  const splat = await viewer.addSplatNode("/splats/scan.splat");
  console.log("Drawn splats:", splat.drawnSplatCount);
});
```

See [Web quickstart](quickstart-web.md#gaussian-splats-3mf-and-picking).

## See also

- [Gaussian splats overview](https://sceneview.dev/gaussian-splats.html)
- [Model formats](formats.md)
- [Performance](performance.md)
- [Web quickstart](quickstart-web.md)
