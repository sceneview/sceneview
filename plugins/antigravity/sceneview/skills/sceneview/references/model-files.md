# Model files and Gaussian splats on Android

From 4.88, use `ModelNode(path)` inside `SceneView { }` or `ARSceneView { }` for any of the
meshes below. For explicit units, access to the instance from the screen or an earlier version, use
`rememberModelInstance` and guard its nullable result as in the STL screen below.
The “Packages” table in `SKILL.md` gives the imports.

## Mesh formats and units

Use **one entry point** for every supported mesh format. Put the file under `src/main/assets/`,
or pass a `content://`, `file://` or HTTPS location to the same helper.
Import `io.github.sceneview.core.model.ModelUnit`. `modelLoader.supportedFormats` contains
`GLB`, `GLTF`, `THREE_MF`, `STL`, `OBJ`, `PLY_MESH` (`ModelFormat` in the same package).

| Format | Unit used in the scene | Colours / textures | One-liner (inside a composable) |
|---|---|---|---|
| `.glb` | Metres, fixed by glTF | glTF materials and textures | `rememberModelInstance(modelLoader, "model.glb")` |
| `.gltf` | Metres, fixed by glTF | glTF materials and sibling textures/buffers | `rememberModelInstance(modelLoader, "model.gltf")` |
| `.3mf` | Declared unit → metres; Z-up → Y-up | Object/triangle colours; no textures | `rememberModelInstance(modelLoader, "print.3mf")` |
| `.stl` (ASCII / binary) | Millimetres by default; override with `unit` | Grey mesh; no textures | `rememberModelInstance(modelLoader, "part.stl", unit = ModelUnit.Millimeters)` |
| `.obj` | Millimetres by default; override with `unit` | Grey automatically; `ObjLoader` with an MTL resolver reads colours; no textures | `rememberModelInstance(modelLoader, "part.obj", unit = ModelUnit.Inches)` |
| `.ply` mesh (ASCII / binary) | Millimetres by default; override with `unit` | Vertex RGBA; no textures | `rememberModelInstance(modelLoader, "scan.ply", unit = ModelUnit.Meters)` |

## Real size in 3D and AR

`ModelUnit` offers `Meters`, `Centimeters`, `Millimeters` and `Inches`. It only changes unitless
STL/OBJ/PLY meshes. GLB/glTF stay in metres and 3MF retains its declared unit even when `unit` is
passed. **For real size**, omit `scaleToUnits` (or pass `null`) and keep the default node scale of 1.
`scaleToUnits = 1f` fits the model into a one-metre box and discards its authored size.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun RealSizeStlViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val instance = rememberModelInstance(modelLoader, "models/part.stl", unit = ModelUnit.Millimeters)
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        stage = SceneStage.Studio,
    ) {
        instance?.let { ModelNode(modelInstance = it, scaleToUnits = null) }
    }
}
```

For AR, pass the path to `AutoPlacementScene` from 4.88. For custom units, load the asset as above
and pass the instance to `AutoPlacementModel`. Pass `size = PlacementSize.RealWorld` to preserve
authored size even above 10 m. Follow the [placement recipe](references/recipes.md#place-a-model-in-ar).

For a `.3mf` print from ChatGPT or a slicer, `ModelLoader` detects the ZIP signature and converts
to GLB in memory (#3482). Never branch on MIME type or extension. Android can share it as
`application/octet-stream` without a name. The loader converts the declared unit to meters and
rotates Z-up to Y-up. A 60 mm print stands upright at real size without an extra scale factor.
To identify bytes on any platform, use `ThreeMfLoader.isThreeMf(bytes)` in `sceneview-core`.
See “Open a .3mf print” in [Recipes](references/recipes.md).

## Load failures

Android rejects STEP, FBX, USDZ and unknown formats before Filament parses them.
`createModel*` and `awaitModelInstance` throw `io.github.sceneview.core.model.UnsupportedModelFormat(extension)`.
`rememberModelLoadState(modelLoader, location, unit = ModelUnit.Millimeters)` shows it as
`ModelLoadState.Failed.error`. `rememberModelInstance`, the `suspend` `loadModel` /
`loadModelInstance` / `loadInstancedModel` and the `*Async` callbacks log it and return `null`
(or an empty instance list), as for a file a converter cannot parse.

## Gaussian splats

`ModelFormat.sniff(fileName: String?, head: ByteArray)` also recognises `PLY_SPLAT`, `SPZ` and
`SPLAT`. From 4.88, `SplatNode(path)` centers the scan. Use `centerOrigin = null` to keep the
file's origin. When switching to `rememberSplatCloud(path)`, the cloud overload keeps that origin
by default. Use `cloud?.let { SplatNode(it, centerOrigin = Position(0f)) }` to stay centered.
From 4.85 it takes `scaleToUnits` and `centerOrigin`, as `ModelNode` does. On earlier versions,
set `scale` and `position`.

Headerless `.splat` captures and `ModelFormat.SPLAT` need 4.84. Keep the extension and for bytes
call `SplatParser.parse(bytes, fileName)` or `SplatParser.fromSplat(bytes)`. On earlier versions,
`SplatParser.parse(bytes)` reads `.ply` and `.spz`. All three splat formats are excluded from
`supportedFormats`. `ModelConverter` and `ModelLoader` reject them with `UnsupportedModelFormat`.

## Convert bytes in shared Kotlin

For raw bytes in shared Kotlin code, use `ModelConverter.toGlb(bytes, format, unit)` from
`io.github.sceneview.core.model`, after `ModelFormat.sniff(fileName, bytes)`. Recognisable bytes
win over a wrong extension. The extension is the fallback. Supply the complete file for 3MF's
ZIP-directory check and binary STL's length/count check. A bare `.ply` extension defaults to
mesh. The header distinguishes Gaussian splats. GLB is returned without copying. JSON glTF is
wrapped in a GLB JSON chunk. Its resource URIs are retained and must still be resolved.
The shared API runs on Kotlin platforms. Apple Swift and the web JavaScript APIs retain their
own entry points and format support.
