# Prints, meshes, splats and picking with `sceneview-web`

Use the main entry for 3MF files, Gaussian splats and picking. From 4.86, it also opens STL, OBJ and
PLY meshes. Check the installed version before using them. Its `loadModel` adds a model and replaces
a previous load of the same URL. Use `sceneview-web/viewer` for material and animation controls on a GLB.
The two viewers have different APIs and versions of Filament.js. See the [main entry declarations](https://github.com/sceneview/sceneview/blob/main/sceneview-web/sceneview-web.d.ts).

## Setup

```html
<canvas id="viewer" style="width:100%;height:100vh;display:block"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.89.0/sceneview-web.js"></script>
```

Filament comes first. With a bundler, `npm install sceneview-web` is enough:
`import { modelViewer } from "sceneview-web"`. When self-hosting from 4.86, put
`sceneview-mesh.mjs` next to `sceneview-web.js`. It loads on the first STL, OBJ or PLY mesh.

## Create a viewer

Each returns a `Promise` of a viewer, already rendering. It rejects when Filament
cannot start, or when the initial model fails to load.

```js
sceneview.modelViewer(canvasId, modelUrl)
sceneview.modelViewerAutoRotate(canvasId, modelUrl, autoRotate)
sceneview.createViewer(canvasId)                           // auto-rotation and controls on
sceneview.createViewerAutoRotate(canvasId, autoRotate)
sceneview.createViewerFull(canvasId, autoRotate, cameraControls,
                           cameraX, cameraY, cameraZ,      // default 0, 1.5, 5
                           fov, lightIntensity)            // default 45 degrees, 15,000 lux
sceneview.version                                          // version string
sceneview.isThreeMf(bytes)                                 // boolean
sceneview.threeMfToGlb(bytes)                              // Uint8Array
await sceneview.convertMesh(bytes, unit)                   // 4.86+, { format, glb: Uint8Array }
```

With controls on, the camera orbits its target: of the position given to
`createViewerFull`, only the distance `cameraZ` counts.

## Viewer

`loadModel` and `addModelNode` read glTF, GLB, 3MF and, from 4.86, STL, OBJ and PLY meshes.
The optional `unit` in 4.86 applies to STL, OBJ and PLY only. It defaults to `"mm"` (100 mm is 0.1 m).
Use `"cm"`, `"m"` or `"in"` for centimeters, meters or inches. OBJ loads gray geometry without its
MTL. Mesh PLY keeps vertex colors. For Gaussian PLY, use `addSplatNode`.

```js
viewer.loadModel(url, unit)                  // Promise<string> with the URL, centered and framed
viewer.setEnvironment(iblUrl)                // KTX1
viewer.setEnvironmentWithSkybox(iblUrl, skyboxUrl)
viewer.setCameraOrbit(theta, phi, distance)  // radians, radians, meters
viewer.setCameraTarget(x, y, z)
viewer.setAutoRotate(enabled)
viewer.setAutoRotateSpeed(radiansPerSecond)  // default 30 degrees per second
viewer.setZoomLimits(min, max)               // meters
viewer.setAutoCenterContent(enabled)         // default true
viewer.fitToModels(margin)                   // 1 by default; below 1 is tighter
viewer.setBackgroundColor(r, g, b, a)        // 0-1, shown as given; a below 1 shows the page
viewer.startRendering()
viewer.requestRender()
viewer.stopRendering()
viewer.resize(width, height)                 // pixels; a CSS resize is followed by itself
viewer.dispose()
```

The orbit, zoom and auto-rotation setters do nothing on a viewer created with
`cameraControls` false.

## Nodes

```js
viewer.addNode()                      // an empty group
viewer.addModelNode(url, unit)        // Promise of a handle
viewer.addSplatNode(url)              // Promise of a handle; .ply, .spz or .splat
viewer.addCubeNode(size)
viewer.addSphereNode(radius)
viewer.addLightNode("directional")    // or "point", "spot"; 10,000, no setter
viewer.removeNode(handle)
viewer.hitTest(x, y)                  // handles under a canvas pixel, nearest first
```

```ts
interface NodeHandle {
  setPosition(x: number, y: number, z: number): void;   // in the parent's space
  setRotation(x: number, y: number, z: number): void;   // degrees
  setScale(x: number, y: number, z: number): void;
  setScaleUniform(s: number): void;
  centerOrigin(x: number, y: number, z: number): void;  // 0 is the center, ±1 a face
  setVisible(visible: boolean): void;
  readonly visible: boolean;
  addChild(child: NodeHandle): void;
  removeChild(child: NodeHandle): void;
  getWorldPosition(): [number, number, number];
  destroy(): void;
}
```

Axes are Android's: +x right, +y up, -z forward. Models are pickable once loaded,
cubes, spheres and splats at once, groups and lights never.

## A small scene to click

```js
const viewer = await sceneview.createViewer('viewer');
const lamp = await viewer.addModelNode('https://sceneview.dev/models/platforms/Lantern.glb');
lamp.setScaleUniform(0.1);
const ball = viewer.addSphereNode(0.3);
ball.setPosition(1.5, 0.3, 0);
const scan = await viewer.addSplatNode('/scans/garden.spz'); // .ply, .spz or .splat
scan.setPosition(0, 0, -2);
viewer.fitToModels(1.1); // nodes are not framed by themselves

const canvas = document.getElementById('viewer');
canvas.addEventListener('click', (event) => {
  const scale = canvas.width / canvas.clientWidth; // CSS pixels to canvas pixels
  const [hit] = viewer.hitTest(event.offsetX * scale, event.offsetY * scale);
  if (hit === ball) ball.setVisible(false);
});
```

`sceneview.haptic.light()` and its siblings (`medium`, `heavy`, `success`, `warning`, `error`,
`selection`, `continuous`, `pattern`) vibrate the phone; they do nothing on desktop and on iOS.
