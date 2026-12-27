---
title: Web quickstart (Alpha)
description: Show a GLB on a page or in React, and open STL, OBJ, PLY and 3MF files with the main sceneview-web entry.
---

# Web quickstart (Alpha)

SceneView draws glTF and GLB in the browser with Filament.js, the engine of SceneView Android
compiled to WebAssembly. It needs WebGL2. The Web target is **Alpha**: test loading, memory use
and touch on your target browsers before adopting it.
For [STL, OBJ, PLY and 3MF files](#open-a-print-from-your-computer), use the main npm entry.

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
engine and lighting. For material and studio controls use the viewer above. For prints,
[Gaussian splats](gaussian-splats.md) and picking use the main entry below.

## Gaussian splats, 3MF and picking

Use `import { createViewer } from "sceneview-web"` for Gaussian splats
(`addSplatNode`, `.ply`, `.spz` and `.splat`), 3MF files and picking (`hitTest`).
From 4.86, `await viewer.loadModel(url)` also opens [STL, OBJ and PLY meshes](formats.md)
and frames them automatically. It recognizes the file by content, even from a `blob:` URL.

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

## Open a print from your computer

With `sceneview-web` 4.86 or later, choose a file or drop it on the file input.
STL, OBJ and PLY meshes default to millimeters. A 100 mm part measures 0.1 m in the scene.
For inches, use `viewer.loadModel(url, "in")` or `viewer.addModelNode(url, "in")`.
Both accept `"mm"`, `"cm"`, `"m"` and `"in"`. 3MF keeps its declared unit.

Each selection creates a new URL. Use a node handle to replace the previous part only after
the new one opens. If reading fails, the page displays the error and keeps the previous part.

```html
<label>Open a part <input id="part" type="file" accept=".stl,.obj,.ply,.3mf" disabled></label>
<p id="message" role="status"></p>
<canvas id="preview" style="display:block;width:100%;height:480px"></canvas>
<script type="module">
  import { createViewer } from "sceneview-web";

  const input = document.getElementById("part");
  const message = document.getElementById("message");
  let previous;
  try {
    const viewer = await createViewer("preview");
    input.disabled = false;
    input.onchange = async () => {
      const file = input.files[0];
      if (!file) return;
      input.disabled = true;
      const url = URL.createObjectURL(file);
      try {
        const part = await viewer.addModelNode(url);
        previous?.destroy();
        previous = part;
        viewer.fitToModels();
        message.textContent = file.name;
      } catch (error) {
        message.textContent = error.message;
      } finally {
        URL.revokeObjectURL(url);
        input.value = "";
        input.disabled = false;
      }
    };
  } catch (error) {
    message.textContent = error.message;
  }
</script>
```

This example uses an npm bundler. For a plain HTML page, load the two scripts above
and replace the import with `const { createViewer } = window.sceneview;`.
If you host the files, serve `sceneview-mesh.mjs` as JavaScript beside `sceneview-web.js`.
The browser requests it only for STL, OBJ and PLY meshes.
