---
title: Troubleshooting SceneView — build errors, models not loading, AR and performance
description: "Fixes for common SceneView problems: build errors, a model that does not load or a null ModelInstance, runtime errors, performance, battery drain and crashes around the screen lifecycle."
---

# Troubleshooting

Common issues and fixes when working with SceneView.

---

## Build errors

### "Duplicate class" or dependency conflicts

SceneView pulls in Filament, ARCore, and Kotlin coroutines transitively. If another library in
your project brings in a different version, Gradle will report duplicate classes.

**Fix:**

- Use the Compose BOM to align Compose-related versions across your project.
- Exclude the conflicting transitive dependency from whichever library introduces it:

```kotlin
implementation("com.example:some-library:1.0") {
    exclude(group = "com.google.ar", module = "core")
}
```

- Run `./gradlew app:dependencies` to inspect the resolved dependency tree and identify the
  conflict source.

### NDK / CMake errors

SceneView bundles pre-built native libraries (Filament .so files). You do **not** need to install
the NDK or configure CMake yourself.

If you see NDK-related errors:

- Make sure you are not forcing an `ndkVersion` that conflicts with the bundled binaries.
- Run a clean build after switching ABIs or updating SceneView:

```bash
./gradlew clean assembleDebug
```

---

## Runtime errors

### Model not loading / null ModelInstance

`rememberModelInstance` returns `null` while the model is still loading **and** if the load fails.

**Checklist:**

1. **Verify the asset path.** Paths are relative to `src/main/assets/`. If your file is at
   `src/main/assets/models/helmet.glb`, pass `"models/helmet.glb"`.
2. **Confirm the file exists.** Open the APK in Android Studio's APK Analyzer and check that the
   file is present under `assets/`.
3. **Handle the null case.** The model is not available on the first frame:

    ```kotlin
    rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
        ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
    }
    ```

4. **Check Logcat.** Filter by `ModelLoader` for file and network errors. Also check
   `Filament` and `SceneView` for rendering errors.

### Model loads but renders untextured (WebP textures)

Filament's Android prebuilt ships `gltfio` with WebP support compiled out, and Filament.js
registers no `image/webp` texture provider either, so on their own neither can decode glTF
textures encoded as `EXT_texture_webp` (`image/webp`): they log
`Missing texture provider for image/webp` while the model renders untextured
on Android and the web.

**SceneView handles this for you on both platforms.** Since 4.64.0 on Android, `ModelLoader`
decodes WebP textures and passes them to Filament as PNGs. On Android 8.1 and later, eligible
textures skip PNG compression within a 33 MiB budget per load (66 MiB across loads). This fits
two 2048×2048 RGBA textures per load. Further textures of that size use compressed PNGs at full
resolution. Older devices and incompatible pixel formats also use compressed PNGs.

On the web, `sceneview-web` converts embedded WebP textures before `createAsset`
(`createImageBitmap` → canvas → PNG). Models without WebP textures pass through untouched.

Android also supports **separate `.webp` files** next to a `.gltf`. SceneView declares them
as PNGs in the model, and `ModelLoader` converts each file's bytes once its resolver has read
them. One that cannot be decoded is named in an actionable `SceneView` error and renders
untextured; the rest of the model loads. On the web, separate `.webp` files are still **not**
converted (logged too): only images embedded in a GLB buffer view or in a `data:` URI are. A
resource you feed yourself later with `resourceLoader.addResourceData` is not converted either.

On the web there is one more caveat: a canvas 2D context stores premultiplied color, so a texture
with *partial* transparency comes back with rounding error in its low-alpha texels. Fully opaque
textures round-trip exactly.

**Fix for both:** re-encode the model's textures to PNG, JPEG, or KTX2, e.g.
`npx @gltf-transform/cli png model.glb out.glb --formats webp` (re-encodes the WebP textures to PNG), or re-export from
Blender with PNG/JPEG textures. PNG, JPEG, and KTX2 decode natively everywhere.

### `UnsupportedGltfExtensionException` (AVIF textures, KHR meshopt, `KHR_materials_dispersion`, `KHR_materials_specular`, `KHR_materials_volume`)

A glTF file can list extensions in `extensionsRequired`: a viewer that does not implement one of
them must refuse the file. Filament's `gltfio` does not check that list itself, so a model can
render **untextured or broken**. `ModelLoader` checks the list before any Filament call.
`awaitModelInstance` refuses such a model with `UnsupportedGltfExtensionException`, whose
`extensions` names what is missing, and `rememberModelLoadState` gives `Failed`. Every other load
(`createModel*`, `loadModel*`, the `load*Async` calls, `rememberModelInstance`) logs the
unsupported extensions under the `ModelLoader` tag and loads the model as before.

The usual culprits are `EXT_texture_avif` and `KHR_meshopt_compression` in exports from
generation or optimization pipelines. `ModelLoader.SUPPORTED_GLTF_EXTENSIONS` lists what works.
gltfpack `-mi` output requires `EXT_mesh_gpu_instancing`, which gltfio does not read:
`awaitModelInstance` and `rememberModelLoadState` refuse it, so re-export without `-mi`.

Every Android loading API strips `KHR_materials_dispersion`, `KHR_materials_specular` and
`KHR_materials_volume` from models it loads. A model that only lists them in `extensionsUsed`
loads without their effects. If `extensionsRequired` names any of them, `awaitModelInstance`
throws `UnsupportedGltfExtensionException` and `rememberModelLoadState` returns `Failed`.

`KHR_materials_sheen`, `KHR_materials_ior` and `KHR_materials_transmission` work, except in the
combinations Filament has no shader for. SceneView then drops the extension from that material only:

| Material | Dropped |
|---|---|
| Sheen with `alphaMode` `MASK` or `BLEND`, or with `KHR_materials_unlit` | sheen |
| Sheen and IOR, opaque | IOR |
| Transmission and a sheen texture | sheen |
| `KHR_materials_pbrSpecularGlossiness` | sheen, IOR and transmission |

If `extensionsRequired` names an extension dropped from any material, the same two strict loads
refuse the model in the same way.

**Fix:** re-export without AVIF and without `KHR_meshopt_compression`: KTX2, PNG or JPEG textures
(or WebP, which SceneView converts for you) and `EXT_meshopt_compression`, e.g.
`npx @gltf-transform/cli optimize model.glb out.glb --texture-compress ktx2` or `--texture-compress webp`
(`optimize` writes `EXT_meshopt_compression` by default).

For the material extensions, remove the affected names from `extensionsRequired` or use
`loadModelInstance` or `rememberModelInstance` to load the model without their effects.

### `vertex accessor N has a S-byte stride that cannot be realigned to 4 bytes`

Filament needs each vertex attribute to start on a multiple of 4 bytes. Exporters that pack an
attribute tighter, such as texture coordinates on 2 bytes or positions on 6, make files that would
abort in Filament.

`ModelLoader` copies such an attribute to an aligned one when its data is in the BIN chunk of a
`.glb`. It cannot do so when the data is in a separate `.bin` or in a `data:` URI, when it is sparse,
when it is compressed with Draco or `EXT_meshopt_compression`, or when the copies would take more
than twice the size of the BIN chunk. The file is then refused: `createModel*` and `awaitModelInstance`
throw `IllegalArgumentException`, `rememberModelLoadState` gives `Failed`, and the other loads return
`null`.

**Fix:** export one `.glb` without compression, and let SceneView align it. Or align the
attributes on 4 bytes in the export.

### A vertex color is missing

Filament takes 8 vertex attributes for a mesh, and a color uses one of them. From `COLOR_2` on,
SceneView removes the colors that do not fit instead of refusing the file: a lit mesh with UVs and a
skin keeps the first two, without a skin the first four. The materials that SceneView ships read
the first color only, so only a custom material can show the difference.

### A model shows its inside through its front

The far side of the model, or parts hidden inside it, show through its front surface, and what you
see changes as you turn around it. The file declares a solid surface as transparent: its material
has `"alphaMode": "BLEND"`. Blended triangles are drawn over each other in file order and do not
hide what is behind them. Exporters often write `BLEND` for a whole object because of one window.

**Check:** list the materials of the file. A body, a skin or a case should say `OPAQUE` in the
`alphaMode` column:

```bash
npx @gltf-transform/cli inspect model.glb
```

**Fix in Blender 4.2 and later:** the glTF exporter picks the alpha mode from what is connected to the **Alpha**
socket of the Principled BSDF node. The **Render Method** of the material changes nothing in the file.

- **Nothing should be transparent:** disconnect **Alpha** and leave it at 1. The export is opaque.
- **Only a part is transparent, such as a window:** in Edit Mode, select its faces and **Assign** them to
  a second material. Keep **Alpha** connected in that one only.
- **Holes with sharp edges, such as leaves or a grille:** put a **Math** node set to **Round** between the
  texture and **Alpha**. The export uses `MASK`, which hides what is behind it like an opaque surface.

See [Alpha Modes](https://docs.blender.org/manual/en/latest/addons/scene_gltf2.html#alpha-modes) in the
Blender manual.

**Without the source file:** [`tools/split-blend-glb.py`](https://github.com/sceneview/sceneview/blob/main/tools/split-blend-glb.py)
reads the texture under each triangle and gives the solid ones an opaque material of their own.

```bash
python3 split-blend-glb.py model.glb -o fixed.glb
```

It takes a GLB with embedded PNG or JPEG textures and without Draco or Meshopt compression, and says why when
it refuses a file.

### Black screen / no rendering

A completely black or empty viewport usually means the scene is set up but nothing is visible to
the camera.

**Checklist:**

- **Black around the model:** that is the default background. `SceneView(stage = SceneStage.Studio)` shows your
  screen behind the model instead. Before 4.88, it did nothing in a call that also passed `environment`, `isOpaque`,
  a light, `cameraNode` or `cameraManipulator`.
- **Environment and lighting:** `SceneView` provides a default neutral IBL environment and
  main/fill directional lights out of the box. If you explicitly override them with `null` lights
  and an empty environment, PBR materials render black. Give a custom HDR a fallback:

```kotlin
val studioLight = rememberEnvironment(environmentLoader) // built in, no file
// null while it loads, or if the file is missing
val sky = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")
SceneView(environmentLoader = environmentLoader, environment = sky ?: studioLight)
```

- **Engine:** `SceneView` calls `rememberEngine()` by default; if you pass your own `Engine`,
  confirm it has not already been destroyed.
- **SurfaceType:** If you are embedding the scene in a `TextureView` or composing it with other
  Compose layers, confirm you are using the correct `SurfaceType`. The default (`SurfaceType.Surface`)
  works for most cases; switch to `SurfaceType.TextureSurface` only when overlay compositing is
  required.

### Crash when a scene opens: `FileNotFoundException`

`createHDREnvironment`, `createKTX1Environment` and `ImageNode(imageFileLocation = …)` read
`src/main/assets/` and throw when the file is not there. The `?: createEnvironment(environmentLoader)`
often written after `createHDREnvironment` only covers a file that cannot be decoded. Add the file,
or use `rememberHDREnvironment`, which logs the problem and returns `null`. A missing model does not
crash: `rememberModelInstance` logs it and returns `null`.

### Crash on background thread

Filament's JNI layer is **not thread-safe** and must be called on the **main thread**. A crash
with a native stacktrace (often in `libfilament-jni.so`) almost always means a Filament call ran
on the wrong thread.

**Rules:**

- **Use `rememberModelInstance`** in composables — it handles threading correctly.
- **Never call `modelLoader.createModelInstance()`** (or any `modelLoader` / `materialLoader`
  method) from `Dispatchers.IO` or any background coroutine.
- For imperative (non-Compose) code, use `modelLoader.loadModelInstanceAsync` which dispatches to
  the correct thread internally.

```kotlin
// WRONG — will crash
viewModelScope.launch(Dispatchers.IO) {
    val model = modelLoader.createModelInstance("models/helmet.glb") // native crash
}

// RIGHT — use the async helper
modelLoader.loadModelInstanceAsync("models/helmet.glb") { instance ->
    // already on main thread
}
```

In Play Console these crashes show addresses instead of function names:
[why, and what to keep from the report](native-crash-symbols.md).

### AR session fails to start

If the AR session never initializes or immediately throws an exception:

1. **Camera permission.** `ARSceneView` requires `android.permission.CAMERA`. Inside a
   `ComponentActivity`, `ARSceneView`'s default `permissionHandler` requests it automatically;
   request it yourself only if you pass `permissionHandler = null` or host outside a
   `ComponentActivity`.
2. **ARCore installed.** The device needs *Google Play Services for AR*. When it is missing or too
   old, `ARSceneView` shows a card with an **Install** or **Update** button. On a phone that cannot
   run ARCore, show the model in 3D instead: [AR when ARCore is missing](recipes/ar-without-arcore.md).
3. **Physical device required.** ARCore has very limited emulator support. Always test AR features
   on a physical device.
4. **Manifest metadata.** `arsceneview` already declares `com.google.ar.core` as `optional`.
   An app that can function without AR declares the AR camera and the camera as optional
   features:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-feature android:name="android.hardware.camera.ar" android:required="false" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
</manifest>
```

   An AR Required app overrides the `com.google.ar.core` value with `tools:replace`; without
   it, the manifest merger fails:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-feature android:name="android.hardware.camera.ar" android:required="true" />
    <application>
        <meta-data
            android:name="com.google.ar.core"
            android:value="required"
            tools:replace="android:value" />
    </application>
</manifest>
```

---

## Performance

### Low FPS / jank

- **Reduce polygon count.** Use decimated or LOD versions of your models. Tools like Blender or
  `gltfpack` can optimize meshes.
- **Compress textures.** Convert textures to KTX2 with Basis Universal compression. This reduces
  GPU memory bandwidth and upload time.
- **Limit lights.** Each additional dynamic light adds rendering cost. One directional main light
  plus an HDR environment is sufficient for most scenes.
- **Avoid unnecessary recomposition.** `rememberModelInstance` caches its load by
  `(modelLoader, fileLocation, unit)`, so recomposition alone does not reload the model, but
  keeping scene-unrelated UI state outside the `SceneView` content lambda avoids unnecessary
  recomposition work inside the scene tree.

### High memory usage

- **Share the engine.** With default factories, `rememberEngine()` already shares a single
  process-wide `Engine` across screens. Avoid passing custom per-screen `engineCreator` /
  `eglContextCreator` factories unless you intentionally want separate engines.
- **Dispose unused instances.** When a model is no longer displayed, make sure its `ModelInstance`
  is not held in a long-lived reference. Let the composable lifecycle handle disposal, or call
  `modelLoader.destroyModel(instance.model)` (and `modelNode.destroy()` for a `ModelNode`) in
  imperative code.

---

## Lifecycle: background, closing the screen, destroyed nodes

Most lifecycle reports from SceneView users were bugs that a later release fixed. Check your
version first.

### High CPU or battery drain while the scene is idle or in the background

- Since 4.38.0, `SceneView` renders on demand by default (`FrameRatePolicy.OnDemand()`). It keeps
  the display's cadence while something changes (a gesture, an animation, physics, a video, an
  async load), then parks the render loop. Older releases drew every frame for as long as the
  scene was composed ([#3108](https://github.com/sceneview/sceneview/issues/3108)).
- Since 4.77.0, a paused `ARSceneView` (activity in the background) no longer wakes up every
  16 ms, and a paused `SceneView` no longer wakes up every 100 ms
  ([#5330](https://github.com/sceneview/sceneview/issues/5330)).

If the loop still never parks on a current release, look for what keeps it awake:

- `frameRatePolicy = FrameRatePolicy.Continuous()` draws every frame. Use it only if you need it.
- A non-null `onAnimationFrame` driver keeps the loop awake. Pass `null` when you are done.
  `SceneView(onFrame = …)` only observes submitted frames and does not keep the loop awake. A
  non-null `node.onFrame` does: set it to `null` when the node is done.
- An active node (a playing animation, a physics body, a video) keeps it awake on purpose.

`ARSceneView` takes no `frameRatePolicy`. It keeps up with the live camera while resumed
with a surface.

### Crash in `DisplayHelper.updateDisplayInfo` when closing a SceneView screen

A `NullPointerException` inside Filament's `DisplayHelper` when the screen closes is a Filament
race ([#2709](https://github.com/sceneview/sceneview/issues/2709)). The Filament update that
fixes it ships with SceneView 4.23.0 and later: update SceneView.

### A node moves, rotates or scales the wrong way after other nodes were destroyed

Before 4.30.0, a node could keep a stale transform handle after another node was destroyed, so
its transform reads and writes went to another entity: the node froze on screen, or another node moved, with no error
([#2977](https://github.com/sceneview/sceneview/issues/2977),
[#3123](https://github.com/sceneview/sceneview/issues/3123)). Update SceneView.

Nodes declared inside `SceneView { }` are destroyed when they leave composition. Do not keep them
in a `ViewModel` or another long-lived field to reuse them later: keep your own state (which
model, where) and let the composable create the node again.

### App not responding (ANR) when leaving a 3D screen

Filament objects are released on the main thread when a SceneView screen goes away. On a slow
device with a heavy scene this can take long enough to show up as an ANR, with
`nDestroyRenderer` or `Engine.destroy` in the stack. The unbounded wait behind `nDestroyRenderer`
was removed by 4.73.0 ([#4969](https://github.com/sceneview/sceneview/issues/4969)): update
first. `Engine.destroy` can still block the main thread; that part is tracked in
[#5240](https://github.com/sceneview/sceneview/issues/5240). If your Play vitals show such a stack
on a current release, please add it there.

---

## Common mistakes

### LightNode: `apply` is a named parameter

`LightNode`'s `apply` block is a **named parameter**, not a trailing lambda. The trailing lambda
is `content` (`NodeScope`, for child nodes), so `LightManager.Builder` calls fail to compile
unless passed via `apply = { ... }` (or set directly via named parameters like `intensity`):

```kotlin
// WRONG — does not compile (trailing lambda is NodeScope, not LightManager.Builder)
LightNode(type = LightManager.Type.SUN) {
    intensity(30_000f)
}

// RIGHT — use the named parameter (or pass intensity = 30_000f directly)
LightNode(type = LightManager.Type.SUN, apply = {
    intensity(30_000f)
})
```

### Missing null check on model load

`rememberModelInstance` returns `ModelInstance?`. Passing a nullable instance where a non-null is
expected causes a compile error — or worse, a force-unwrap crash at runtime.

```kotlin
// WRONG — force-unwrap can crash
val model = rememberModelInstance(modelLoader, "models/helmet.glb")!!

// RIGHT — safe handling
rememberModelInstance(modelLoader, "models/helmet.glb")?.let { instance ->
    ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
}
```

### AR object too dark, too bright, or all white

If lit objects turn white, remove `cameraExposure`. Its deprecated overload still uses
Filament's absolute scale. Start at `objectExposure = 0f` and adjust in stops.

From 4.86, use `objectExposure = 1f` on `ARSceneView` or `AutoPlacementScene` to double
exposure, or `-1f` to halve it. The camera image, unlit materials and emissive glow stay the same.
The [slider recipe](recipes/camera-exposure.md) also shows how to keep lighting constant
as the room gets darker.

### AR camera image too dark

No exposure setting of SceneView changes the camera image: ARCore sets the phone's camera by itself.
Turn on the torch with `flashMode = Config.FlashMode.TORCH`, or
[brighten the final picture](recipes/camera-exposure.md#brighten-the-camera-image), objects included.

---

### Disabling all lighting on PBR models

`SceneView` provides a default neutral IBL environment and main/fill directional lights, so a
scene is only completely dark if you explicitly override them with `null` lights and an empty
environment. Keep at least one of:

- An HDR (or default neutral) environment via `rememberEnvironment`
- A main light via `rememberMainLightNode`

---

## Still stuck?

- Search existing [GitHub Issues](https://github.com/sceneview/sceneview/issues) —
  many questions have already been answered.
- Open a new issue with your SceneView version, device model, Android version, and a minimal
  reproducible snippet.
