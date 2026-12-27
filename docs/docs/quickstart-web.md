---
title: Web quickstart (Alpha)
description: Show a GLB on a web page with SceneView, from two script tags, from React, or from any bundler.
---

# Web quickstart (Alpha)

SceneView draws glTF and GLB in the browser with Filament.js, the engine of SceneView Android
compiled to WebAssembly. It needs WebGL2. The Web target is **Alpha**: test loading, memory use
and touch on your target browsers before adopting it.

![A KitchenAid stand mixer rendered in the SceneView browser demo](/assets/demos/web-demo-open-light.webp){ .sv-theme-light width=1270 height=794 }
![A KitchenAid stand mixer rendered in the SceneView browser demo](/assets/demos/web-demo-open-dark.webp){ .sv-theme-dark width=1270 height=794 }

*The KitchenAid stand mixer in the SceneView web demo.* [Open the Web demo](/web-demo/)

## A page, no build step

```html
<canvas id="viewer" style="display:block;width:100%;height:480px" aria-label="Toy car in 3D"></canvas>
<p id="viewer-status" role="status">Loading model…</p>
<script src="https://sceneview.dev/js/filament/filament.js"></script>
<script src="https://sceneview.dev/js/sceneview.js"></script>
<script>
  const status = document.getElementById("viewer-status");
  SceneView.modelViewer("viewer", "https://sceneview.dev/models/platforms/ToyCar.glb", { studio: "light" })
    .then(() => { status.textContent = "Drag to orbit; pinch or scroll to zoom."; })
    .catch((error) => { status.textContent = "Unable to open the 3D viewer."; console.error(error); });
</script>
```

The example model is the Khronos Toy Car (CC0). Keep the two scripts in this order: the first is
Filament.js, and it fetches `filament.wasm` from its own folder. Serve the page over HTTP or
HTTPS. A model on another origin needs CORS headers.

## React

!!! note "From sceneview-web 4.83"
    `sceneview-web/react` and `sceneview-web/viewer` are in the package from version 4.83.
    `npm view sceneview-web version` prints the current one. Before 4.83, use the script tags.

```bash
npm install sceneview-web
```

```tsx
import { useRef } from "react";
import { ModelViewer } from "sceneview-web/react";
import type { SceneView } from "sceneview-web/viewer";

export function Product() {
  const viewer = useRef<SceneView>(null);
  return (
    <>
      <ModelViewer
        ref={viewer}
        src="https://sceneview.dev/models/platforms/SheenChair.glb"
        alt="Velvet armchair"
        studio="light"
        style={{ height: 480 }}
        loading="Loading…"
        error="This model cannot be shown."
        onLoad={(it) => console.log(it.getMaterialNames())} // the names setMaterial takes
      />
      <button onClick={() => viewer.current?.setMaterial("wood Brown", { baseColor: "#E8D9B5" })}>Pale wood</button>
    </>
  );
}
```

The component needs a height. A new `src` replaces the model, and the viewer is released on
unmount. It works in Next.js, in client and server components alike.

## Vue, Svelte, plain JavaScript

```js
import { modelViewer } from "sceneview-web/viewer";

const viewer = await modelViewer(document.querySelector("canvas"), "/models/chair.glb", { studio: "light" });
// when the canvas leaves the page:
viewer.dispose();
```

Pass the canvas or its id; it needs a CSS size. Vite, webpack 5 and Next.js emit
`filament.wasm` and the lighting by themselves. For another bundler, copy the `.wasm` and `.ktx`
files of `node_modules/sceneview-web/viewer/` to a public folder and call
`setAssetsUrl("/sceneview/")` first.

## What the viewer does

The same viewer is behind the script tags, the module and the React `ref`. The scripts follow the
site; from 4.83 you can pin them on jsDelivr, with
`https://cdn.jsdelivr.net/gh/sceneview/sceneview@v<version>/website-static/js/` as the folder.

| Call | Purpose |
|---|---|
| `loadModel(url)` | Show a model; it replaces the previous one |
| `addModel(url, { position, rotation, scale })` | Add a model next to the others |
| `whenReady()` | Resolves once textures and lighting are in |
| `getMaterialNames()`, `setMaterial(name, { baseColor, roughness, metallic, emissive })` | Recolor a part: `baseColor` takes `"#RRGGBB"` |
| `getAnimationNames()`, `playAnimation(name)`, `pauseAnimation()`, `resumeAnimation()` | Play the animations of the file |
| `setStudio("light" \| "dark" \| false)` | A photo-studio backdrop with a contact shadow |
| `setBackgroundColor(r, g, b, a)` | sRGB from 0 to 1; pass `transparent: true` at creation to show the page behind |
| `setCameraOrbit({ angle, height, radius })`, `frameModel({ fill })` | Place the camera |
| `setAutoRotate(enabled)` | Turn the camera around the model |
| `setRenderMode("onDemand")` | Draw only while something moves |
| `dispose()` | Release the viewer and its WebGL context |

The [type declarations](https://github.com/sceneview/sceneview/blob/main/sceneview-web/npm/viewer/index.d.mts)
list everything, and the [full API reference](https://sceneview.dev/llms-full.txt) explains it.

## When to use `<model-viewer>` instead

This viewer downloads about 2.0 MB Brotli (~2.45 MB gzip) of Filament WebAssembly and JavaScript
before the model, is **Alpha**, and has no AR and no VR. For a plain embedded product viewer,
broad browser maturity, or "view in your space" AR from a page, use Google's
[`<model-viewer>`](https://modelviewer.dev/) (much lighter JavaScript bundle, mature, with
`ar ar-modes="webxr quick-look"`; see [why Scene Viewer does not open](web-ar-android.md)).

Choose SceneView Web when you already ship SceneView on Android and want the same Filament PBR
engine and lighting, when you need browser rendering of `.3mf` print projects or Gaussian splats
(`.splat`, `.spz`, `.ply` — see [Gaussian splats](gaussian-splats.md)), or when you want direct `addModel`,
`setMaterial`, `setStudio` and `hitTest` control.

## Gaussian splats, 3MF and picking

Use `import { createViewer } from "sceneview-web"` for Gaussian splats
(`addSplatNode`, `.ply`, `.spz` and `.splat`), 3MF files and picking (`hitTest`).
From 4.86 this entry also opens [STL, OBJ and PLY meshes](formats.md) by content, even from a
`blob:` URL. Use `await viewer.loadModel(url)` for millimeters or pass a second argument
such as `await viewer.loadModel(url, "in")` for inches.

```html
<canvas id="scene-canvas" style="display:block;width:100%;height:480px"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@{{ filament_web_version }}/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@{{ sceneview_version }}/sceneview-web.js"></script>
<script>
  sceneview.createViewer("scene-canvas").then(async (viewer) => {
    const car = await viewer.addModelNode("https://sceneview.dev/models/platforms/ToyCar.glb");
    car.setRotation(0, 45, 0); // Euler degrees
    viewer.fitToModels();      // nodes are not framed by themselves
  }).catch(console.error);
</script>
```

It has its own Filament.js ({{ filament_web_version }}): do not mix the scripts of the two
viewers. Here `loadModel(url)` adds to the scene. Loading the same URL again replaces that model.
This viewer has no color, material or animation controls. Splats render as oriented ellipses using the stored base color.
See its [declarations](https://github.com/sceneview/sceneview/blob/main/sceneview-web/sceneview-web.d.ts).
