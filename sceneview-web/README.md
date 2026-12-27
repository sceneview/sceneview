# SceneView Web

A 3D model viewer for web pages, drawn by **Filament.js** (WebGL2 and WebAssembly), the rendering
engine of SceneView Android.

It opens **GLB and glTF**: `sceneview-web/react` and `sceneview-web/viewer`. The
[main entry](#the-main-entry-splats-3mf-picking), `sceneview-web`, also opens **3MF**,
**STL, OBJ and PLY meshes** (from 4.86) and **Gaussian splats** (`.ply`, `.spz`, `.splat`).
[Show a part on your page](https://sceneview.dev/docs/quickstart-web/#show-a-part-on-your-page)
with just an HTML file and `piece.stl`. The main entry downloads the mesh readers on first use.
When self-hosting, put `sceneview-web.js` and `sceneview-mesh.mjs` from the same release in one
folder. Serve the `.mjs` file as JavaScript. If the page is on another origin, allow it via CORS.

```bash
npm install sceneview-web
```

The render loop pauses off-screen or at zero size. Animations resume with the latest camera
settings and video frame. Off-screen, `toDataURL()` and `toBlob()` draw one frame, even at setup.
In React and `sceneview-web/viewer`, `onFrame` keeps the loop active until you unsubscribe.
Model and lighting loads and resizes can also draw one frame for full-page screenshots.

Take the stream **after the viewer is ready**. A successful `canvas.captureStream()` keeps the
viewer drawing off-screen until `dispose()`, even after recording stops. Background tabs can
throttle or suspend `requestAnimationFrame` while the animation clock continues to advance.

## React

```tsx
import { ModelViewer } from "sceneview-web/react";

export function Product() {
  return (
    <ModelViewer
      src="https://sceneview.dev/models/platforms/SheenChair.glb"
      alt="Velvet armchair"
      studio="light"
      style={{ height: 480 }}
      loading="Loading…"
      error="This model cannot be shown."
    />
  );
}
```

The element needs a height. A new `src` replaces the model; the viewer and its WebGL context are
released on unmount. React 18 or later; in Next.js it works from client and server components.

| Prop | |
|---|---|
| `src`, `alt` | The glTF or GLB, and what it shows for screen readers |
| `studio` | `"light"`, `"dark"` or options: a photo-studio backdrop with a contact shadow |
| `background`, `transparent` | `"#RRGGBB"`, or let the page show behind the model |
| `autoRotate` | `true` by default |
| `loading`, `error` | What to show over the viewer meanwhile; `error` also takes `(error) => node` |
| `onLoad(viewer)`, `onError(error)` | `onLoad` runs once the model is on screen, textures included |
| `renderMode="onDemand"` | Draw only while something moves |
| `ref` | The viewer below, `null` until it exists |

## Any framework

```js
import { modelViewer } from "sceneview-web/viewer";

const viewer = await modelViewer(document.querySelector("canvas"), "/models/chair.glb", { studio: "light" });

viewer.getMaterialNames();                                // the names in the file
viewer.setMaterial("wood Brown", { baseColor: "#E8D9B5" }); // recolor one part
viewer.playAnimation("Walk");                             // by name or index
await viewer.loadModel("/models/table.glb");              // replaces the chair
await viewer.addModel("/models/lamp.glb", { position: [1, 0, 0] }); // next to it
viewer.dispose();                                         // when the canvas leaves the page
```

Pass the canvas or its id; it needs a CSS size. The viewer follows that size and the screen's
pixel ratio. Everything is typed: see
[`viewer/index.d.mts`](https://github.com/sceneview/sceneview/blob/main/sceneview-web/npm/viewer/index.d.mts).

### Bundlers

Vite, webpack 5 and Next.js emit `filament.wasm` (4.8 MB, about 2 MB compressed) and the lighting
(three `.ktx` files, fetched only when used, at most 0.4 MB compressed each) as files of your build.
Nothing is fetched from another site. Another bundler, or Vite 7 and older in a monorepo, may not find
them: copy the `.wasm` and `.ktx` files of `node_modules/sceneview-web/viewer/` to a public folder and
call `setAssetsUrl("/sceneview/")` before the first viewer. Serve `.wasm` as `application/wasm`.

### No bundler

The [web quickstart](https://sceneview.dev/docs/quickstart-web/) has a page with two script tags.

### AR

This package has no AR and no VR. For "view in your space" from a page, use
[`<model-viewer>`](https://modelviewer.dev/) with `ar ar-modes="webxr quick-look"`.

## The main entry: splats, 3MF, picking

`import … from "sceneview-web"` is another viewer, with its own API and its own Filament.js. Use it
for Gaussian splats, 3MF, STL, OBJ, PLY meshes and picking. Vite and
webpack 5 build it; Turbopack, the default of Next.js, does not.

```js
import { createViewer } from "sceneview-web";

const viewer = await createViewer("scene-canvas"); // the id of a <canvas> in the page
const scan = await viewer.addSplatNode("/scans/garden.spz");
viewer.fitToModels();
```

- `loadModel(url)` **adds** a model. Loading the same URL again replaces that model.
  Call `viewer.dispose()` to stop pending downloads when the viewer leaves the page.
- `loadModel`, `addModelNode` and `modelViewer` recognize files by content, even from a
  `blob:` URL. For a Gaussian PLY scan, use `addSplatNode`. A PLY mesh keeps its vertex colors.
  OBJ loads in neutral gray without fetching an external `.mtl` or textures.
- STL, OBJ and PLY meshes have no standard unit. The viewer preserves the axes and assumes
  millimeters, so a 100 mm cube measures 0.1 m. Pass `"mm"`, `"cm"`, `"m"` or `"in"` as the second
  argument to `loadModel` or `addModelNode`. GLB and glTF use meters and 3MF keeps its declared unit.
- `addSplatNode(url)` accepts INRIA `.ply`, Niantic `.spz` and headerless `.splat`. Keep the
  `.splat` extension in the URL path. A query string or fragment is fine.
  A `blob:` URL from a dropped file loses the file name, so it works for PLY and SPZ only.
- A splat scan is drawn whole on a device that keeps up, and with fewer splats on one that does
  not: the node starts with 8 192, measures how late its frames are, and adds splats while the page
  stays responsive. `scan.drawnSplatCount` reads how many are on screen;
  `scan.setAdaptiveDetail(false)` draws them all on every device (benchmarks, screenshot tests).
- If the browser takes the WebGL context away (graphics memory ran out), the view stops and covers
  its canvas with a short notice and a Reload button. To react yourself, listen to
  `webglcontextlost` on the canvas and call `preventDefault()`: the notice then stays away.
  `data-sceneview-context-notice="off"` on the canvas turns it off too.
- Nothing sets a color, a material or an animation: the first animation of the file plays.
- It draws at one canvas pixel per CSS pixel. `dispose()` does not release the WebGL context, and
  browsers keep about 16 of them: prefer `sceneview-web/viewer` for a page that opens and closes viewers.

For a file selected on the page, keep its URL until loading finishes. A damaged file rejects
the promise with a message you can display.

```js
const url = URL.createObjectURL(file);
try {
  await viewer.loadModel(url); // A 100 mm part measures 0.1 m in the scene.
} catch (error) {
  document.getElementById("status").textContent = error.message;
} finally {
  URL.revokeObjectURL(url);
}
```

For a file picker that replaces the last part, use `addModelNode`, call `destroy()` on the
previous handle and then `viewer.fitToModels()`. Each new blob URL counts as a different model.

The byte helpers work without Filament. From 4.85, `isThreeMf` and `threeMfToGlb` run synchronously.
From 4.86, `await sceneview.convertMesh(await file.arrayBuffer())` returns the detected format
and a GLB. To cancel while the reader loads, pass an `AbortSignal` as the third argument
to `convertMesh(bytes, unit, signal)`. Load the matching Filament.js before creating a viewer.

```html
<canvas id="scene-canvas" style="width:100%;height:100vh"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.84.0/sceneview-web.js"></script>
<script>
  sceneview.modelViewer("scene-canvas", "https://sceneview.dev/models/platforms/ToyCar.glb").catch(console.error);
</script>
```

The npm import registers the same functions on `globalThis.sceneview`.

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
| `await sceneview.convertMesh(bytes, unit?)` | Converts STL, OBJ, a PLY mesh or 3MF to `{ format, glb }`. The GLB is a `Uint8Array` in meters. |
| `sceneview.haptic` | Cross-platform haptic facade (`sceneview.haptic.light()` etc.); no-op where the browser has no vibration API |
| `sceneview.version` | Library version string |

Every factory returns a `Promise<SceneViewer>`. If the initial model fails to load,
`modelViewer` and `modelViewerAutoRotate` reject with the same error as `viewer.loadModel(url)`. Use
`error.viewer.loadModel(url)` to retry on the same canvas or `error.viewer.dispose()`
to release it. Initialization errors have no viewer.

### Viewer instance methods

| Method | Description |
|---|---|
| `viewer.loadModel(url, unit?)` | Add a glTF, GLB, 3MF, STL, OBJ or PLY mesh, centered and framed. Resolves with the URL. |
| `viewer.addModelNode(url, unit?)` | Same formats and units. Resolves with a handle you can move or destroy. Call `viewer.fitToModels()` to frame the scene. |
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

The viewer also manages individual nodes (`addSplatNode`, `addCubeNode`,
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

## Browsers

WebGL2 and WebAssembly: Chrome and Edge 79+, Firefox 78+, Safari 15.2+.

## Part of SceneView

SceneView is a declarative 3D & AR SDK for Android (Jetpack Compose + ARCore), with a Compose Multiplatform viewer and this web package.

- [GitHub](https://github.com/sceneview/sceneview)
- [Documentation](https://sceneview.dev)
