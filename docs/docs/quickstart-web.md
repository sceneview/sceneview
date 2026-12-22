---
title: Web quickstart (Alpha)
description: Install sceneview-web and load a GLB using its exported JavaScript viewer API.
---

# Web quickstart (Alpha)

SceneView Web renders glTF and GLB using Filament.js and WebAssembly. WebGL2 is
required. The Web target is **Alpha**; test model loading, memory use and input on
your target browsers before adopting it.

![A KitchenAid stand mixer rendered in the SceneView browser demo](assets/images/web-demo-browser.jpg)

*The KitchenAid stand mixer in the SceneView web demo.* [Open the Web demo](/web-demo/)

## Install

Load Filament.js, then the published browser bundle. Filament is not inside the bundle:
load the version the bundle was built against ({{ filament_web_version }}). `filament.js` fetches
`filament.wasm` from its own folder.

```html
<canvas id="scene-canvas" width="640" height="480"
        style="width:100%;aspect-ratio:4/3" aria-label="3D product viewer"></canvas>
<p id="viewer-status" role="status">Loading model…</p>
<script src="https://cdn.jsdelivr.net/npm/filament@{{ filament_web_version }}/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@{{ sceneview_version }}/sceneview-web.js"></script>
<script>
  sceneview.createViewer("scene-canvas").then(async (viewer) => {
    await viewer.loadModel("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/ToyCar/glTF-Binary/ToyCar.glb");
    viewer.setAutoRotate(false);
    document.getElementById("viewer-status").textContent = "Drag to orbit; pinch to zoom.";
    window.addEventListener("pagehide", () => viewer.dispose(), { once: true });
  }).catch((error) => {
    document.getElementById("viewer-status").textContent = "Unable to open the 3D viewer.";
    console.error(error);
  });
</script>
```

The example model is the Khronos Toy Car (CC0).

Serve the page over HTTP or HTTPS. Replace the model URL with your own GLB. Assets on
another origin need CORS headers. Keep a real model poster and an explicit activation
button on mobile or when the visitor requests reduced motion or data savings.

## Exported JavaScript API

The package registers **`window.sceneview`** (lowercase). Factory calls return a promise
of a viewer. The separate `SceneView` helper used by this site's own examples has a
different API; its methods cannot be mixed with this package.

| Call | Purpose |
|---|---|
| `sceneview.createViewer(canvasId)` | Create an empty viewer with orbit controls |
| `sceneview.modelViewer(canvasId, modelUrl)` | Create a viewer and load a model; rejects when the model cannot be loaded |
| `viewer.loadModel(url)` | Load a model; await completion |
| `viewer.setEnvironment(iblUrl)` | Apply a Filament KTX environment |
| `viewer.setEnvironmentWithSkybox(iblUrl, skyboxUrl)` | Apply environment and skybox |
| `viewer.setAutoRotate(enabled)` | Toggle camera auto-rotation |
| `viewer.setCameraOrbit(theta, phi, distance)` | Set orbit angles in radians and distance in meters |
| `viewer.fitToModels(margin)` | Frame loaded content |
| `viewer.dispose()` | Release the viewer when the page/component leaves |

## Add and transform nodes

```javascript
const viewer = await sceneview.createViewer("scene-canvas");
const model = await viewer.addModelNode("https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/ToyCar/glTF-Binary/ToyCar.glb");
model.setPosition(0, 1, 0);
model.setRotation(0, 45, 0); // Euler degrees
model.setScaleUniform(1.5);
viewer.fitToModels(); // nodes are not framed by themselves
```

`addNode`, `addCubeNode(size)`, `addSphereNode(radius)` and
`addLightNode("directional")` return handles synchronously. `addModelNode(url)` and
`addSplatNode(url)` return promises. Handles support transforms, visibility,
parent/child relationships and `destroy()`. Use `viewer.hitTest(x, y)` with canvas-pixel
coordinates to pick nodes.

Gaussian splats accept INRIA binary little-endian `.ply` and Niantic `.spz` files.
The Web renderer currently uses isotropic billboards and degree-zero color.
The package has no AR and no VR: for WebXR, use a library made for it, such as
[`<model-viewer>`](https://modelviewer.dev/).

[Open the Web demo](https://sceneview.dev/web-demo/) or browse the
[JavaScript API declarations](https://github.com/sceneview/sceneview/blob/main/sceneview-web/sceneview-web.d.ts).
