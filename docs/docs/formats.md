---
title: 3D model formats in SceneView — glTF, GLB, OBJ, STL, PLY, 3MF and Gaussian splats
description: "Compare glTF and GLB support across SceneView platforms, including the final Apple release, and see how SceneView opens mesh files and Gaussian captures in PLY, SPZ and SPLAT."
---

# Model Formats

SceneView loads a model from a path, a URI or a byte buffer. Recognizable file headers take
priority over file names. **Keep the `.splat` extension** on a Gaussian capture because that
format has no header.

| Format | Extensions | Where it works | Notes |
|---|---|---|---|
| **glTF / GLB** | `.gltf`, `.glb` | Android · Web · Desktop · TV · Apple (iOS, macOS, visionOS) · Flutter and React Native 3D viewers on Android and iOS | Android and Web support skeletal and morph animations, PBR materials, Draco meshes, and embedded WebP textures. On Apple, `try await ModelNode.load("models/fox.glb")` uses SceneViewSwift's glTF 2.0 importer. |
| **USDZ / Reality / USD** | `.usdz`, `.reality`, `.usd`, `.usda`, `.usdc` | Apple (iOS · macOS · visionOS), Flutter / React Native on iOS | Loaded by RealityKit through `SceneViewSwift`, already in meters. |
| **STL** | `.stl` (binary + ASCII) | Android · Web · Apple | Android and Web assume millimeters and convert to GLB in memory. Apple reads it through ModelIO. |
| **OBJ** | `.obj` (+ `.mtl`) | Android · Web · Apple | Android and Web load neutral gray geometry. In Kotlin, `.mtl` colors (`Kd`, `d`, `Tr`) need `ObjLoader.toGlb` with a resolver for the `.mtl` file. Apple reads it through ModelIO with its sidecar `.mtl`. |
| **PLY mesh** | `.ply` (binary + ASCII) | Android · Web · Apple | All three keep vertex colors. A mesh needs faces. |
| **[Gaussian splats](#gaussian-splats)** | `.splat`, `.spz`, `.ply` | Android 3D and AR · Web (Alpha) | 32-byte SPLAT, Niantic SPZ v2–4 and binary little-endian INRIA PLY. |
| **3MF** | `.3mf` | Android · Web · Apple | Android and `sceneview-web` convert `.3mf` to GLB in memory via `ThreeMfLoader` (parser in `sceneview-core`, Kotlin Multiplatform); Apple parses it in `SceneViewSwift`. Declared units are honored. On the web, `loadModel` and `modelViewer` accept `.3mf` URLs directly, and `sceneview.isThreeMf(bytes)` / `sceneview.threeMfToGlb(bytes)` are also exported for raw bytes. |

From 4.86, the [main web entry](quickstart-web.md#gaussian-splats-3mf-and-picking) reads STL, OBJ
and PLY meshes with the same Kotlin code as Android. These files have no standard unit. SceneView
keeps their axes and assumes millimeters, so a cube 100 units wide measures 0.1 m.
Use `viewer.loadModel(url, "in")` for inches. The other choices are `"mm"`, `"cm"` and `"m"`.
The same argument works with `addModelNode`. GLB and glTF use meters and 3MF keeps its own unit.
For a PLY with Gaussian splats, call `viewer.addSplatNode(url)`.

The web loader accepts binary and ASCII STL up to 32 MiB and 250,000 triangles, and ASCII
or binary PLY up to 32 MiB, one million vertices and one million triangles. It reports a
read error through the rejected promise. [Open a local file](quickstart-web.md#open-a-print-from-your-computer)
shows how to display the message. The `/viewer` and `/react` entries accept glTF and GLB.

On Apple, `ModelFormat.sniff(contentsOf:)` decides the format from the bytes first and the
extension second, and `MeshAsset.load(contentsOf:)` opens the STL / OBJ / PLY / 3MF files.

The Apple glTF importer shows the base mesh for morph targets and skips point and line
primitives. If a file requires Draco, meshopt, or another unsupported extension, loading
throws `UnsupportedModelExtensionError`.

On iOS, the Flutter and React Native 3D viewers load bundled glTF models. Keep any
external buffers and images alongside the model. Flutter also accepts an HTTP(S)
URL for a self-contained GLB or `.gltf`. In Flutter AR, use USD or `.reality` on
iOS. The AR bridge rejects `.glb` and `.gltf` before they reach the importer.

---

Apple, Flutter and React Native support describes their final release: these platforms are [end of life](end-of-life.md).

## Gaussian splats

On Android, use the same call for all three formats. Put the file under
`src/main/assets/splats/` or pass an absolute path, a `file://` or `content://` URI, or an HTTP(S) URL.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.SceneView
import io.github.sceneview.rememberSplatCloud

@Composable
fun Scan() {
    val cloud = rememberSplatCloud("splats/room.splat")
    SceneView {
        cloud?.let { SplatNode(splatCloud = it) }
    }
}
```

The same `SplatNode` works inside `ARSceneView`. In the Android demo, share the file or
choose **Open with SceneView**. Gaussian captures open in **Photographic 3D**. The header
distinguishes an INRIA `.ply` capture from a `.ply` mesh, which opens in the model viewer.

On the web, use the main entry of `sceneview-web` and keep `.splat` in the URL path.

```js
const scan = await viewer.addSplatNode("/scans/room.splat");
```

For raw bytes in Kotlin Multiplatform, call
`io.github.sceneview.core.splat.SplatParser.parse(bytes, fileName)`. The extension is
case insensitive. Pass a decoded file name such as `scan #1.splat` or an absolute URL.
For relative URLs, pass just the path. The web viewer handles both URL forms and ignores
queries and fragments. Android also checks the display name of a `content://` document.
With no file name, `parse(bytes)` recognizes PLY and SPZ by their headers. Use
`SplatParser.fromSplat(bytes)` for known headerless data.

Each [SPLAT record](https://github.com/antimatter15/splat/blob/main/convert.py) stores a
position and three linear scales as six little-endian floats, followed by four RGBA bytes
and four rotation bytes in wxyz order. The parser normalizes the quaternion and returns
xyzw. It preserves the same axes as the original INRIA PLY. If a capture uses Y down and
Z forward, set `rotation = Rotation(x = 180f)` on the node in either format.

An empty file, an incomplete 32-byte record, invalid values or an exceeded decode budget
raise `SplatParseException`. The decoder rejects recognizable mesh headers, including OBJ
vertex lines. Without a header or checksum it cannot detect every unrelated byte sequence
or a missing whole record. `rememberSplatCloud` returns `null` while loading or on failure
and logs the error. To handle the error yourself, call
`io.github.sceneview.loadSplatCloud(context, fileLocation)` from a coroutine.
On the web the promise rejects.

Allow 56 bytes per decoded point in addition to the file and rendering buffers.
`SplatParser.fromSplat(bytes, maxDecodedBytes)` checks that budget before allocation.
Android budgets the raw file, decoded arrays, sorting and texture uploads against the
remaining app heap. Adaptive detail controls how many points are drawn each frame, while
the whole capture stays in memory. The web viewer rejects a raw file above 16,777,216 points
before allocating the decoded arrays. Disposing the viewer rejects pending splat loads.

## 3MF — 3D-print packages

3MF is a 3D-printing package format that slicers save and open: an OPC/ZIP package
whose `3D/3dmodel.model` part is XML, with `<vertices>`, `<triangles>`, `<components>` and a
`<build>` plate, in millimeters and Z-up. SceneView opens it on Android in 3D and in AR,
with no conversion step on your side.

### There is no new API

`ModelLoader` sniffs the payload by its ZIP magic and converts it to GLB before the bytes
reach Filament, so every entry point you already use accepts a 3MF:

```kotlin
val modelLoader = rememberModelLoader(engine)

SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "print.3mf")?.let {
        ModelNode(modelInstance = it, scaleToUnits = 1.0f)
    }
}
```

A file shared in from another app works the same way — pass the `content://` URI as a
string:

```kotlin
rememberModelInstance(modelLoader, uri.toString())?.let {
    ModelNode(modelInstance = it, scaleToUnits = 1.0f)
}
```

A payload that is not a ZIP costs one four-byte comparison, so the check is free for the
glTF path.

### Receiving a file from another app

The Android demo declares `ACTION_VIEW` and `ACTION_SEND` filters for `.3mf`, `.glb` and
`.gltf`, so it appears in the app chooser and the share sheet. Two things the platform forces,
if you do the same in your own app:

- **Sniff the bytes, not the metadata.** A `.3mf` sent through the share sheet arrives with
  `application/octet-stream` as its type *and* with no queryable display name — both signals
  blank. A name-or-MIME check refuses a file the SDK reads perfectly.
- **Read the ClipData, not a bare `EXTRA_STREAM`.** A sender's
  `FLAG_GRANT_READ_URI_PERMISSION` covers `getData()` and the ClipData only; read the extra
  of a share that carries both and `openInputStream` returns `null`.

[`OpenedModel.kt`](https://github.com/sceneview/sceneview/blob/main/samples/android-demo/src/main/java/io/github/sceneview/demo/OpenedModel.kt)
in the Android demo is the working implementation.

### What the conversion does

| Step | Why |
|---|---|
| **Millimeters → meters** | 3MF carries real-world size (`unit="millimeter"` unless stated otherwise). A 60 mm print is life-size in AR without a magic number. |
| **Z-up → Y-up** | 3MF uses the printer's build-plate axes; glTF and SceneView use Y-up. The part stands up instead of lying on its back. |
| **Flat normals** | 3MF stores no normals. Faces are de-indexed and given per-face normals — flat shading is what a printed part looks like, and a smoothed normal would round over the facets the slicer will extrude. |
| **Colors → glTF materials** | `<basematerials>` and the materials extension's `<colorgroup>` become one glTF material per color, per object and per triangle. |
| **`doubleSided`** | Generated meshes are often inconsistently wound, and a one-sided print renders inside-out. |

Unrecognized 3MF extensions (slice, beamlattice, production) are **skipped, never
rejected** — an unknown extension must not stop a print from being previewed.

### Custom pipelines

The parser is pure Kotlin in `sceneview-core` — no `java.util.zip`, no XML library, no
`expect`/`actual` — so it runs on every Kotlin target:

```kotlin
if (ThreeMfLoader.isThreeMf(bytes)) {
    val model = ThreeMfLoader.parse(bytes)   // objects, meshes, build items
    val glb = ThreeMfLoader.toGlb(bytes)     // ready for any glTF consumer
}
```

---

## Format support

Use the support table above for formats available on each target. Convert an
unsupported model to GLB for Android or Web before loading it.

### Free browser tools (zero upload)

- [3D Model Viewer & Inspector](https://sceneview.dev/view) — drop a file or pass `?url=`. View a `.splat` scan, or inspect a mesh (`.stl`, `.3mf`, `.obj`, `.ply`, `.glb`, `.gltf`, or `.zip`) and export GLB or STL.
- [3MF Viewer](https://sceneview.dev/3mf-viewer/) — open a Bambu Studio, OrcaSlicer or PrusaSlicer project plate by plate, in its filament colors, measure each part and save it as STL or GLB.
- [Free STL Viewer & Print Checker](https://sceneview.dev/stl-viewer/) — check overall dimensions in mm/cm/m/in, triangle count, open edges, and whether that size fits a Bambu Lab, Prusa, or Creality build volume, directly in browser memory.
- [GLB ↔ STL / 3MF Converter](https://sceneview.dev/convert/) — turn `.stl`, `.3mf`, `.obj`, `.ply`, and `.gltf` + `.bin` into binary `.glb` for web/AR, or convert uncompressed `.glb` and `.gltf` models into scaled millimeter binary `.stl` for slicers.

## See also

- [Android STL & 3MF Viewer](stl-3mf-viewer.md) — Compose code, `ModelUnit` scaling, real-size AR, and exact loader limits
- [3D Product Configurator](product-configurator.md) — change part colors, metallic/roughness finishes, textures, and `KHR_materials_variants`
- [Gaussian Splats](gaussian-splats.md) — `.splat`, `.spz` (v2–v4) and `.ply` captures in 3D, ARCore, and Web
- [`llms-full.txt`](https://sceneview.dev/llms-full.txt) — the 3MF section in the machine-readable API reference
- [Nodes Reference](nodes.md) — what to do with a model once it is loaded
- [Quickstart](quickstart.md) — the shortest path to a rendered model
