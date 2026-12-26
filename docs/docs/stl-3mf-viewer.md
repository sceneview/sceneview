---
description: Load .stl, .3mf, .obj, and .ply 3D-printing models in an Android Jetpack Compose or ARCore app with SceneView, automatic units, and pure-Kotlin converters.
---

# How do I preview STL and 3MF files in an Android app?

Use SceneView (`io.github.sceneview:sceneview:{{ sceneview_version }}`) and pass a `.stl`, `.3mf`, `.obj`, `.ply`, or `.glb` asset path, `content://` URI, or HTTPS URL directly to `rememberModelInstance`.

Pure-Kotlin converters in `sceneview-core` parse the mesh off the main thread, convert Z-up CAD coordinates to Y-up meters, keep `.3mf` units and filament colors, and feed the resulting glTF binary directly into Filament — no manual index/vertex buffers and no `WebView`.

## Answer: minimal STL / 3MF viewer in Compose

```kotlin
// Gradle dependency:
// implementation("io.github.sceneview:sceneview:{{ sceneview_version }}")

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.math.Position
import io.github.sceneview.rememberModelInstance

@Composable
fun PrintModelPreview(
    fileLocation: String = "models/printed-icosahedron.3mf",
    overrideUnit: ModelUnit? = null, // null reads 3MF unit XML; STL/OBJ/PLY default to Millimeters
) {
    SceneView(modifier = Modifier.fillMaxSize()) {
        rememberModelInstance(modelLoader, fileLocation, unit = overrideUnit)?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1f,
                centerOrigin = Position(0f, -1f, 0f),
            )
        }
    }
}
```

Pass `unit = ModelUnit.Inches`, `ModelUnit.Centimeters`, or `ModelUnit.Meters` when loading STL, OBJ, or PLY files authored in non-millimeter CAD units.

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
                ) {
                    ModelNode(
                        modelInstance = state.instance,
                        scaleToUnits = 1f,
                        centerOrigin = Position(0f, -1f, 0f),
                    )
                }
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
| **`.stl`** | ASCII and binary auto-detection, Z-up to Y-up rotation, default millimeter scaling (override with `ModelUnit`), **32 MiB** and **250,000 triangles** limit. | Non-standard binary STL 2-byte per-triangle color bits; unit metadata (absent in STL spec). |
| **`.3mf`** | Primary `3D/3dmodel.model`, `unit` attribute (`millimeter`, `centimeter`, `meter`, `inch`, `foot`, `micron`), component transforms, `<basematerials>`, and `<m:colorgroup>` hex colors (**32 MiB** entry limit). | External `p:path` part files (`3D/Objects/*.model` in multi-plate Bambu Studio / OrcaSlicer projects), `texture2d` bitmaps, `p2`/`p3` multi-color gradients, beam lattices, and sliced G-code. |
| **`.obj` + `.mtl`** | Positions, normals, UVs, and relative `.mtl` colors (`Ka`, `Kd`, `Ke`, `Ns`, `d`, `Tr`), defaulting to millimeters. | Bitmap textures (`map_Kd`, `bump`) and free-form curves. |
| **`.ply`** | ASCII and binary little-endian meshes with vertex `red`/`green`/`blue` colors up to **32 MiB**, **1M vertices**, and **1M triangles**; splat captures load via [`SplatNode`](gaussian-splats.md). | Big-endian binary PLY; triangleless point clouds without splat spherical-harmonics properties. |

Multi-plate Bambu Studio, OrcaSlicer, and PrusaSlicer `.3mf` files (which use external `3D/Objects/*.model` files) open directly in the browser [3MF viewer](https://sceneview.dev/3mf-viewer/) and can be exported to `.glb` or `.stl` with the [3D converter](https://sceneview.dev/convert/).

## Pure-Kotlin KMP conversion (`sceneview-core`)

To pre-convert bytes on any Kotlin Multiplatform target (Android, JVM desktop, JS) or inspect a stream before upload:

```kotlin
import io.github.sceneview.core.model.ModelConverter
import io.github.sceneview.core.model.ModelFormat
import io.github.sceneview.core.model.ModelUnit

fun convertCadBytesToGlb(fileName: String, rawBytes: ByteArray): ByteArray {
    val format = ModelFormat.sniff(fileName, rawBytes)
        ?: error("Unsupported model format: $fileName")
    return ModelConverter.toGlb(rawBytes, format, ModelUnit.Millimeters)
}
```

## See also

- [Android STL / 3MF answer page](https://sceneview.dev/android-stl-3mf-viewer.html)
- [3D Formats overview](formats.md)
- [Browser 3MF Viewer](https://sceneview.dev/3mf-viewer/) & [Browser STL Viewer](https://sceneview.dev/stl-viewer/)
- [Filament vs SceneView in Jetpack Compose](filament-jetpack-compose.md)
