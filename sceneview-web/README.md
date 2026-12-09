# SceneView Web

3D rendering for browsers using **Filament.js** (WebGL2/WASM) — the same rendering engine as SceneView Android.

## Install

```bash
npm install sceneview-web
```

## Quick Start

```html
<canvas id="scene-canvas" style="width:100%;height:100vh"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="sceneview-web.js"></script>
```

```kotlin
SceneView.create(
    canvas = document.getElementById("scene-canvas") as HTMLCanvasElement,
    configure = {
        camera {
            eye(0.0, 1.5, 5.0)
            target(0.0, 0.0, 0.0)
        }
        model("https://sceneview.dev/models/platforms/moto_helmet_v2.glb") // Motorcycle Helmet by sayedgamal655, CC-BY 4.0
    },
    onReady = { it.startRendering() }
)
```

## JavaScript API

### From a CDN

Filament.js is not inside the bundle: load it first, at the version the bundle was built
against (`1.52.3`). `filament.js` fetches `filament.wasm` from its own folder, so the CDN
URL below is all it needs. The bundle then registers the global `sceneview` object on
`window`. A complete page:

```html
<!DOCTYPE html>
<html>
  <body>
    <canvas id="scene-canvas" style="width:100%;height:100vh"></canvas>
    <script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
    <script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.79.0/sceneview-web.js"></script>
    <script>
      sceneview
        .modelViewer("scene-canvas", "https://sceneview.dev/models/platforms/moto_helmet_v2.glb")
        .then((viewer) => {
          viewer.setBackgroundColor(0.05, 0.05, 0.08, 1);
        });
    </script>
  </body>
</html>
```

Without the Filament script, the first `createViewer` / `modelViewer` call fails on a
missing `Filament` global.

### From npm, with a bundler

```js
import { modelViewer } from "sceneview-web";

const viewer = await modelViewer("scene-canvas", "model.glb");
```

Vite and webpack 5 emit the matching `filament.wasm` from the installed
`filament` dependency as a build asset. Deploy the build output and serve
`.wasm` files as `application/wasm`. For an app served under `/shop/`, set
Vite's `base` to `"/shop/"`. A direct visit to `/shop/products/item` then
loads the same WASM asset as a visit to `/shop/`.

The npm viewer initializes its own pinned Filament runtime, including when a
webpack app uses `externals: { filament: "Filament" }` for its other imports.
To have SceneView use a CDN-provided runtime, load the two scripts in the
[CDN example](#from-a-cdn). The npm import also registers its API on
`globalThis.sceneview`.

> TypeScript declarations ship with the package (`sceneview-web.d.ts`): the named imports
> and the `sceneview` global are both typed.

### Factory functions (`sceneview.*`)

| Function | Description |
|---|---|
| `sceneview.createViewer(canvasId)` | Create a viewer attached to the canvas with that DOM id |
| `sceneview.createViewerAutoRotate(canvasId, autoRotate)` | Like `createViewer` with explicit auto-rotate override |
| `sceneview.createViewerFull(canvasId, autoRotate, cameraControls, cameraX, cameraY, cameraZ, fov, lightIntensity)` | Full factory — every option in one call |
| `sceneview.modelViewer(canvasId, modelUrl)` | One-call helper: create a viewer AND load a model |
| `sceneview.modelViewerAutoRotate(canvasId, modelUrl, autoRotate)` | Like `modelViewer` with explicit auto-rotate override |
| `sceneview.isThreeMf(bytes)` | `true` if the `ArrayBuffer` / typed array is a 3MF package |
| `sceneview.threeMfToGlb(bytes)` | Convert 3MF bytes to GLB bytes (`Uint8Array`); `loadModel` already accepts a `.3mf` URL directly |
| `sceneview.haptic` | Cross-platform haptic facade (`sceneview.haptic.light()` etc.); no-op where the browser has no vibration API |
| `sceneview.version` | Library version string |

Every factory returns a `Promise<SceneViewer>`. If the initial model fails to load,
`modelViewer` and `modelViewerAutoRotate` reject with the same error as `viewer.loadModel(url)`. Use
`error.viewer.loadModel(url)` to retry on the same canvas or `error.viewer.dispose()`
to release it. Initialization errors have no viewer.

### Viewer instance methods

| Method | Description |
|---|---|
| `viewer.loadModel(url)` | Load a glTF/GLB model — resolves when decoded |
| `viewer.setEnvironment(iblUrl)` | Apply IBL environment lighting (KTX1) |
| `viewer.setEnvironmentWithSkybox(iblUrl, skyboxUrl)` | Apply environment lighting AND skybox |
| `viewer.setCameraOrbit(theta, phi, distance)` | Set camera orbit in spherical coordinates |
| `viewer.setCameraTarget(x, y, z)` | Set the camera look-at point |
| `viewer.setAutoRotate(enabled)` | Toggle auto-rotation |
| `viewer.setAutoRotateSpeed(speed)` | Auto-rotate angular speed (radians/sec) |
| `viewer.setZoomLimits(min, max)` | Constrain pinch-zoom range (metres) |
| `viewer.setBackgroundColor(r, g, b, a?)` | Background color, components `0..1`, shown exactly as given (not tone-mapped); `a < 1` lets the page show through. See [Matching the page background](#matching-the-page-background) |
| `viewer.startRendering()` / `viewer.stopRendering()` | Start/stop the render loop |
| `viewer.resize(width, height)` | Resize the underlying canvas |
| `viewer.fitToModels(margin?)` | Frame the camera so every loaded model is visible; optional `margin` multiplies the fit distance (`1` default, `< 1` tighter, `> 1` more air, clamped `0.2…10`). The model ends up centred, the margin survives the automatic re-framing after a load, and the clip planes follow the model size (a 2 cm part renders whole) |
| `viewer.dispose()` | Release Filament resources |

The viewer also manages individual nodes (`addModelNode`, `addSplatNode`, `addCubeNode`,
`addSphereNode`, `addLightNode`, `removeNode`, `hitTest`, `setAutoCenterContent`) —
see [`sceneview-web.d.ts`](sceneview-web.d.ts) for the full typed surface.

### Matching the page background

`setBackgroundColor` paints the canvas with the exact color you pass: it is applied after
tone mapping, so `#EEF0F3` in is `#EEF0F3` on screen and an embed blends into its page.
Divide each hex byte by 255. The default is `#333443`.

```js
viewer.setBackgroundColor(0xEE / 255, 0xF0 / 255, 0xF3 / 255);  // opaque #EEF0F3
viewer.setBackgroundColor(0, 0, 0, 0);                           // transparent: the page shows through
```

With `a < 1` the canvas is see-through and whatever sits behind it (page color, gradient,
image) shows around the model. A skybox (`setEnvironmentWithSkybox`) covers the background.

## Features

- Same Filament PBR renderer as Android (compiled to WASM)
- glTF 2.0 / GLB model loading
- IBL environment lighting + skybox (KTX)
- Camera configuration (FOV, position, orbit, zoom limits)
- Auto-rotation with configurable speed
- Kotlin/JS DSL API + vanilla JavaScript API
- WebXR AR / VR from Kotlin/JS (`ARSceneView` / `VRSceneView` in `io.github.sceneview.web.xr`)

## Requirements

- WebGL2 browser (~95% coverage)
- AR / VR: a WebXR browser that supports `immersive-ar` / `immersive-vr` (e.g. Chrome on
  Android, Quest Browser); the plain-JS `sceneview` global has no AR entry point

## Part of SceneView

SceneView is a declarative 3D/AR SDK for Android, iOS, macOS, visionOS, Web, and Desktop.

- [GitHub](https://github.com/sceneview/sceneview)
- [Documentation](https://sceneview.dev)
