---
name: sceneview-web
description: Show 3D in a web page with SceneView for Web, the `sceneview-web` npm package — a JavaScript viewer over Filament.js (WebGL2/WASM), the rendering engine of SceneView Android. Use whenever the user asks for "3D in the browser", "a web model viewer", a GLB, glTF, 3MF or Gaussian splat on a page, and the dependency is `sceneview-web` or its CDN script. It has no AR and no VR. For Jetpack Compose use the `sceneview` skill. SceneView for SwiftUI is end of life at 4.68.0. Skip for raw Three.js / Babylon.js / model-viewer / A-Frame work.
license: Apache-2.0
metadata:
  author: SceneView
  source: https://github.com/sceneview/sceneview
  last-updated: '2026-12-19'
  keywords:
  - sceneview
  - sceneview-web
  - 3d
  - web
  - webgl
  - wasm
  - filament
  - filament.js
  - model viewer
  - javascript
  - gltf
  - glb
---

## What SceneView for Web is

A JavaScript viewer that draws with **Filament.js**, the engine of SceneView
Android compiled to WebAssembly (WebGL2).

- **npm package** — `sceneview-web` (currently `4.82.0`), with TypeScript
  declarations. The same functions are on `window.sceneview` after a `<script>` tag.
- **Browsers** — Chrome 79+, Edge 79+, Firefox 78+, Safari 15+.
- **No Kotlin, no AR, no VR.** The Kotlin/JS classes behind the package (a builder
  DSL, WebXR) are repository sources on no registry. An app cannot depend on them:
  do not write `SceneView.create(canvas, configure = …)` or `ARSceneView` for the web.

When in doubt about a name, read
[`sceneview-web.d.ts`](https://github.com/sceneview/sceneview/blob/main/sceneview-web/sceneview-web.d.ts),
which ships with the package, or the "SceneView Web" section of
<https://github.com/sceneview/sceneview/blob/main/llms.txt>.

## A page without a bundler

Filament comes first, at the version the package was built against:

```html
<canvas id="viewer" style="width:100%;height:100vh;display:block"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.82.0/sceneview-web.js"></script>
<script>
  sceneview
    .modelViewer('viewer', 'https://sceneview.dev/models/platforms/ToyCar.glb')
    .then((viewer) => viewer.setBackgroundColor(0.05, 0.05, 0.12, 1))
    .catch((error) => console.error(error));
</script>
```

## With Vite or webpack

```
npm install sceneview-web
```

```js
import { createViewer } from 'sceneview-web';

const viewer = await createViewer('viewer'); // the id of a <canvas> already in the page
await viewer.loadModel('/models/chair.glb');
```

The package brings `filament` and its `.wasm` file. Serve `.wasm` as
`application/wasm`. Call `viewer.dispose()` when the component goes away.

## Several objects

`loadModel` centers and frames what it loads. To place things yourself, use nodes:

```js
const car = await viewer.addModelNode('https://sceneview.dev/models/platforms/ToyCar.glb');
car.centerOrigin(0, -1, 0);      // stands on its base
car.setPosition(1, 0, 0);
car.setRotation(0, 45, 0);       // degrees

const ball = viewer.addSphereNode(0.2);
ball.setPosition(0, 1, 0);
car.addChild(ball);              // follows the car

const scan = await viewer.addSplatNode('/scans/garden.spz'); // Gaussian splats: .ply or .spz
scan.setPosition(0, 0, -2);

viewer.fitToModels(1.1);         // nodes are not framed by themselves
```

Picking returns the handles the factories returned, nearest first:

```js
const canvas = document.getElementById('viewer');
canvas.addEventListener('click', (event) => {
  const scale = canvas.width / canvas.clientWidth; // CSS pixels to canvas pixels
  const [hit] = viewer.hitTest(event.offsetX * scale, event.offsetY * scale);
  hit?.setScaleUniform(1.2);
});
```

## Critical rules

1. **Two scripts, in order, at these versions.** Without Filament, or with the copy
   on sceneview.dev (another version), the package fails.
2. **The canvas needs a size** before the viewer is created: CSS width and height.
3. **Wait for promises.** The factories, `loadModel`, `addModelNode` and
   `addSplatNode` return promises that reject on failure. The other methods return
   nothing, so they do not chain.
4. **There is no setter for a color, a material, the intensity of a light node, or an
   animation.** Put colors, materials and animations in the GLB. The first animation
   plays by itself.
5. **Automatic framing wins.** After `loadModel` it sets the distance and the zoom
   limits again. For your own, call `viewer.setAutoCenterContent(false)` first.
6. **Environments are KTX1 files** made by Filament's `cmgen`, not `.hdr`. Without a
   call, the viewer loads a neutral one from sceneview.dev.
7. **About 10,000 to 20,000 lux** suits the fixed exposure (f/12, 1/200 s, ISO 200).
   `lightIntensity` is the last argument of `createViewerFull`.
8. **Recording**: use the browser's `canvas.captureStream()` and `MediaRecorder`.

## Haptic feedback

```js
sceneview.haptic.light();               // also medium, heavy, success, warning, error, selection
sceneview.haptic.continuous(1.0, 200);  // 200 ms; the browser ignores the intensity
sceneview.haptic.pattern([10, 50, 20]); // on and off durations, ms
```

It does nothing on desktop browsers and on iOS: they have no vibration API.

## Resources

- **[Cheat sheet](./references/cheatsheet.md)** — every function and method.
- **[Recipes](./references/recipes.md)** — complete pages to start from.
- **[Migration](./references/migration.md)** — from `<model-viewer>` and Three.js.
