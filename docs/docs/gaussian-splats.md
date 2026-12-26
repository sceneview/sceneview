---
title: "3D Gaussian Splatting on Android & AR (Jetpack Compose)"
description: "Load and render .spz (v2–v4) and .ply Gaussian splat captures in Jetpack Compose with SplatNode and Filament, in 3D and ARCore — plus Alpha web support."
---

# How do I render 3D Gaussian splats on Android?

## Answer

Add `io.github.sceneview:sceneview:{{ sceneview_version }}` (or `io.github.sceneview:arsceneview:{{ sceneview_version }}` for AR), call `rememberSplatCloud(...)` with a **`.spz` (v2–v4)** or **`.ply`** file, and declare `SplatNode(splatCloud = cloud)` inside `SceneView { }` or `ARSceneView { }`.

SceneView decodes the file off the main thread, renders oriented 2D covariance ellipses with Google Filament, splits clouds above 32,767 splats into instanced batches, and runs a back-to-front painter's sort off the main thread as the camera moves.

!!! info "Formats and current limits"
    - **Supported:** Niantic **`.spz`** (gzip v2 and v3, plus ZSTD `NGSP` v4) and INRIA-style **`.ply`** (`binary_little_endian 1.0`). Formats are sniffed from file bytes, not the extension.
    - **Not supported yet:** the raw 32-byte **`.splat`** container, ASCII `.ply`, and big-endian `.ply`. Convert those to `.spz` or binary little-endian `.ply` first.
    - **Rendering limits:** spherical harmonics degree 0 (view-independent color), premultiplied alpha blending, half-float centers (~1 cm precision at 16 m — best for object and room-scale scans).

## 3D viewer in Jetpack Compose

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberSplatCloud

@Composable
fun SplatScreen() {
    val cloud = rememberSplatCloud("splats/scan.spz")
    SceneView(modifier = Modifier.fillMaxSize()) {
        cloud?.let { SplatNode(splatCloud = it) }
    }
}
```

`rememberSplatCloud` accepts an asset path (`"splats/scan.spz"` under `src/main/assets/`), an absolute file path, or a `file://`, `content://`, or `http(s)://` URI. It returns `null` while loading or if parsing fails (errors are logged under the `SceneView` tag). Decoding runs on `Dispatchers.Default` and enforces a heap budget (three quarters of remaining Java heap) so a compressed file cannot crash the app with an `OutOfMemoryError`.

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
    val cloud = rememberSplatCloud("splats/scan.spz")
    ARSceneView(modifier = Modifier.fillMaxSize()) {
        cloud?.let {
            SplatNode(splatCloud = it, position = Position(z = -2f))
        }
    }
}
```

## Adaptive detail (4.83.1 and later)

Drawing hundreds of thousands of splats on frame one can stall modest GPUs and trigger a driver reset. In **4.83.1 and later**, `SplatNode` enables adaptive detail by default on both Android and Web:

- Starts at **8,192 splats**, measures backend latency (GPU fence on Android, WebGL 2 sync object on Web), and scales up while frames stay responsive.
- Reads the active count from `SplatNode.drawnSplatCount` (Android) or `handle.drawnSplatCount` (Web).
- Disable adaptive detail for deterministic screenshot tests or benchmarks:

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.rememberSplatCloud

@Composable
fun FullDetailSplatScreen() {
    val cloud = rememberSplatCloud("splats/scan.spz")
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

To control surrounding scene post-processing (shadows, SSAO, bloom, dynamic resolution) when combining splats with PBR models, pass `renderQuality = RenderQuality.Performance` (see **4.83.1 and later** release notes and [Performance](performance.md)).

## Parsing directly in Kotlin Multiplatform

`SplatParser` lives in `io.github.sceneview:sceneview-core:{{ sceneview_version }}` with pure-Kotlin gzip and ZSTD decoders:

- `SplatParser.parse(bytes, maxDecodedBytes)` — auto-detects `.ply` vs `.spz` v2–v4
- `SplatParser.fromPly(bytes)` — INRIA binary little-endian `.ply`
- `SplatParser.fromSpz(bytes, maxDecodedBytes)` — Niantic `.spz` v2, v3 (gzip), or v4 (ZSTD `NGSP`)

## Web (Alpha)

Gaussian splats also render in `sceneview-web` through the main `createViewer` entry (not `modelViewer`), reading `.ply` and `.spz` up to 2^24 splats:

```js
sceneview.createViewer("scene-canvas").then(async (viewer) => {
  const splat = await viewer.addSplatNode("/splats/scan.spz");
  console.log("Drawn splats:", splat.drawnSplatCount); // 4.83.1 and later
});
```

Adaptive detail and the WebGL context-loss notice ship in **4.83.1 and later**. See [Web quickstart](quickstart-web.md#gaussian-splats-3mf-and-picking).

## See also

- [Gaussian splats overview](https://sceneview.dev/gaussian-splats.html)
- [Model formats](formats.md)
- [Performance](performance.md)
- [Web quickstart](quickstart-web.md)
