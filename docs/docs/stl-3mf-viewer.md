---
description: "Open STL, 3MF, OBJ and PLY files in an Android app with one line of Jetpack Compose: real size in millimeters, dimensions, and AR at true scale."
---

# How do I preview STL and 3MF files in an Android app?

Use SceneView (`io.github.sceneview:sceneview:{{ sceneview_version }}`) and pass a `.stl`, `.3mf`, `.obj`, `.ply`, or `.glb` asset path, `content://` URI, or HTTPS URL directly to `rememberModelInstance`.

Pure-Kotlin converters in `sceneview-core` parse the mesh off the main thread, scale it to meters, and feed the resulting glTF binary directly into Filament — no manual index/vertex buffers and no `WebView`.

A 3MF keeps its declared unit and its `<basematerials>` / `<m:colorgroup>` colors, and is rotated from Z-up to Y-up. STL, OBJ and PLY keep the axes of the file: rotate a Z-up STL yourself with `rotation = Rotation(x = -90f)` on the `ModelNode`.

## Answer: minimal STL / 3MF viewer in Compose

```kotlin
// Gradle dependency:
// implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.math.Position
import io.github.sceneview.rememberModelInstance

@Composable
fun PrintModelPreview(
    // Also an asset path ("models/part.stl") or a content:// URI. SceneView declares the INTERNET permission.
    fileLocation: String = "https://sceneview.dev/models/printed-icosahedron.3mf",
    overrideUnit: ModelUnit? = null, // null: a 3MF keeps its own unit, STL/OBJ/PLY are read as millimeters
) {
    SceneView(modifier = Modifier.fillMaxSize(), stage = SceneStage.Studio) {
        rememberModelInstance(modelLoader, fileLocation, unit = overrideUnit)?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1f, // fits the preview: the unit shows in the measured size and in AR
                centerOrigin = Position(0f, -1f, 0f),
            )
        }
    }
}
```

Pass `unit = ModelUnit.Inches`, `ModelUnit.Centimeters`, or `ModelUnit.Meters` when loading STL, OBJ, or PLY files authored in non-millimeter CAD units. `scaleToUnits = 1f` fits any model in the preview, so the unit changes the measured size below and the size in AR, not this view.

## Loading progress, errors, and millimeter size

Use `rememberModelLoadState` instead of `rememberModelInstance` when opening user-picked files so parse errors surface in the UI and millimeter dimensions can be read from `restPoseBoundingBox`:

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ModelLoadState
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.math.Position
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader

@Composable
fun InspectedPrintViewer(fileUri: String, unit: ModelUnit? = null) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    Box(Modifier.fillMaxSize()) {
        when (val state = rememberModelLoadState(modelLoader, fileUri, unit)) {
            is ModelLoadState.Loading ->
                LinearProgressIndicator(progress = { state.progress.fraction })

            is ModelLoadState.Failed ->
                Text("Could not open file: ${state.error.message}")

            is ModelLoadState.Ready -> {
                val half = state.instance.model.restPoseBoundingBox.halfExtent
                val sizeMm = "${(half[0] * 2000f).toInt()} × ${(half[1] * 2000f).toInt()} × ${(half[2] * 2000f).toInt()} mm"
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    engine = engine,
                    modelLoader = modelLoader,
                    stage = SceneStage.Studio,
                ) {
                    ModelNode(
                        modelInstance = state.instance,
                        scaleToUnits = 1f,
                        centerOrigin = Position(0f, -1f, 0f),
                    )
                }
                Text(sizeMm)
            }
        }
    }
}
```

## Real-size AR placement { #real-size-ar }

Because `ModelLoader` scales STL/3MF geometry into accurate Filament meters, pairing `arsceneview` with `PlacementSize.RealWorld` places a 150 mm model at 150 mm on a physical desk:

```kotlin
// Gradle dependency:
// implementation("io.github.sceneview:arsceneview:{{ sceneview_version }}")

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun PrintModelArPreview(fileUri: String) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val state = rememberAutoPlacementState()
    val instance = rememberModelInstance(modelLoader, fileUri)

    AutoPlacementScene(
        assetReady = instance != null,
        modifier = Modifier.fillMaxSize(),
        state = state,
        engine = engine,
        modelLoader = modelLoader,
    ) { placement ->
        instance?.let {
            AutoPlacementModel(
                placement = placement,
                state = state,
                modelInstance = it,
                size = PlacementSize.RealWorld,
            )
        }
    }
}
```

## What Android reads vs what it ignores

| Format | Read in Android (`sceneview-core`) | Ignored or not supported yet |
|---|---|---|
| **`.stl`** | ASCII and binary auto-detection, default millimeter scaling (override with `ModelUnit`), **32 MiB** and **250,000 triangles** limit. The axes of the file are kept. | Z-up to Y-up rotation (STL declares no up axis: rotate the node yourself); non-standard binary STL 2-byte per-triangle color bits; unit metadata (absent in STL spec). |
| **`.3mf`** | Primary `3D/3dmodel.model`, `unit` attribute (`millimeter`, `centimeter`, `meter`, `inch`, `foot`, `micron`), Z-up to Y-up rotation, component transforms, `<basematerials>`, and `<m:colorgroup>` hex colors. No fixed size cap on Android: ZIP64 archives are refused, and a file too large for the heap ends in `ModelLoadState.Failed`. | External `p:path` part files (`3D/Objects/*.model` in Bambu Studio / OrcaSlicer projects: the load fails), slicer filament and painted colors (`Metadata/*.config`, `paint_color`, `mmu_segmentation`), `texture2d` bitmaps, `p2`/`p3` multi-color gradients (the triangle takes its `p1` color), beam lattices, and sliced G-code. |
| **`.obj`** | Positions, normals, and UVs in neutral gray, defaulting to millimeters, Y-up kept. For `.mtl` colors (`Kd`, `d`, `Tr`), call `ObjLoader.toGlb(bytes, ThreeMfUnit.MILLIMETER) { siblings[it] }` from `sceneview-core` yourself and load the GLB it returns. | The `.mtl` file when the `.obj` goes through `rememberModelInstance`; `Ka`, `Ke`, and `Ns`; bitmap textures (`map_Kd`, `bump`); free-form curves. |
| **`.ply`** | ASCII, binary little-endian, and binary big-endian meshes with vertex `red`/`green`/`blue`/`alpha` colors up to **32 MiB**, **1M vertices**, and **1M triangles**; polygons are triangulated and the axes of the file are kept; splat captures load via [`SplatNode`](gaussian-splats.md). | Point clouds with no `face` element, unless they are Gaussian splats. |

Bambu Studio and OrcaSlicer projects keep their meshes in external `3D/Objects/*.model` parts: on Android the load fails. PrusaSlicer writes one `3D/3dmodel.model`, which Android reads without its filament or painted colors.
All three open plate by plate in the browser [3MF viewer](https://sceneview.dev/3mf-viewer/), which saves each part as `.stl` or `.glb`; the [3D converter](https://sceneview.dev/convert/) does the same.

## Pure-Kotlin KMP conversion (`sceneview-core`)

To pre-convert bytes on any Kotlin Multiplatform target (Android, JVM desktop, JS) or inspect a stream before upload, use `io.github.sceneview:sceneview-core:{{ sceneview_version }}`, which `sceneview` already brings in:

```kotlin
import io.github.sceneview.core.model.ModelConverter
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.ModelUnit

fun convertCadBytesToGlb(fileName: String, rawBytes: ByteArray): ByteArray {
    // Throws UnsupportedModelFormat for a format it does not know.
    val format = ModelFormat.sniff(fileName, rawBytes)
    // Throws it too for a Gaussian splat (.spz, splat .ply): that loads with SplatNode.
    return ModelConverter.toGlb(rawBytes, format, ModelUnit.Millimeters)
}

```

## See also

- [Android STL / 3MF answer page](https://sceneview.dev/android-stl-3mf-viewer.html)
- [3D Formats overview](formats.md)
- [Browser 3MF Viewer](https://sceneview.dev/3mf-viewer/) & [Browser STL Viewer](https://sceneview.dev/stl-viewer/)
- [Filament vs SceneView in Jetpack Compose](filament-jetpack-compose.md)
