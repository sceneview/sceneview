---
name: sceneview-web
description: Show 3D models in a web page or a React app with SceneView for Web, a viewer over Filament.js (WebGL2/WASM), the rendering engine of SceneView Android. Use whenever the user asks for "3D in the browser", "a web model viewer", "a product configurator", a GLB, glTF, STL, OBJ, PLY, 3MF or Gaussian splat on a page, and the dependency is `sceneview-web`, `sceneview.js` or their CDN scripts. It has no AR and no VR. For Jetpack Compose use the `sceneview` skill. SceneView for SwiftUI is end of life at 4.68.0. Skip for raw Three.js / Babylon.js / model-viewer / A-Frame work.
license: Apache-2.0
metadata:
  author: SceneView
  source: https://github.com/sceneview/sceneview
  last-updated: '2026-12-26'
  keywords: sceneview, sceneview-web, 3d, web, webgl, wasm, filament, filament.js, model viewer, javascript, gltf, glb
---

## What SceneView for Web is

A JavaScript viewer that draws with **Filament.js**, the engine of SceneView
Android compiled to WebAssembly (WebGL2). Pick the entry by what the user has:

| The user has | Use |
| --- | --- |
| An HTML page, no build step | two script tags, global `SceneView` |
| React or Next.js | `sceneview-web/react`, from 4.83 |
| Vue, Svelte or modules, with a bundler | `sceneview-web/viewer`, from 4.83 |
| Gaussian splats, 3MF, picking or STL, OBJ and PLY meshes (from 4.86) | the main entry of `sceneview-web`: [another API](references/splats-and-picking.md) |

- **npm package** — `sceneview-web` (currently `4.85.0`), with TypeScript
  declarations. Run `npm view sceneview-web version` before you import `/react` or
  `/viewer`: below 4.83 they do not exist, so load the two script tags in the app.
- **Browsers** — Chrome 79+, Edge 79+, Firefox 78+, Safari 15+.
- **No Kotlin, no AR, no VR.** The Kotlin/JS classes in the repository are on no
  registry: do not write `ARSceneView` or a Compose-like DSL for the web. For "view in
  your space" from a page, use `<model-viewer ar ar-modes="webxr quick-look">`.

The first three entries are the same viewer with the same methods. When in doubt about a
name, read its
[declarations](https://github.com/sceneview/sceneview/blob/main/sceneview-web/npm/viewer/index.d.mts).

## A page without a bundler

```html
<canvas id="viewer" style="display:block;width:100%;height:480px"></canvas>
<script src="https://sceneview.dev/js/filament/filament.js"></script>
<script src="https://sceneview.dev/js/sceneview.js"></script>
<script>
  SceneView.modelViewer('viewer', 'https://sceneview.dev/models/platforms/ToyCar.glb', { studio: 'light' })
    .catch((error) => console.error(error));
</script>
```

## React

```tsx
import { ModelViewer } from 'sceneview-web/react';

export function Product() {
  return (
    <ModelViewer
      src="https://sceneview.dev/models/platforms/SheenChair.glb"
      alt="Velvet armchair"
      studio="light"
      style={{ height: 480 }}
      loading="Loading…"
      error="This model cannot be shown."
      onLoad={(viewer) => console.log(viewer.getMaterialNames())}
    />
  );
}
```

A new `src` replaces the model, and unmounting releases everything: write no effect, no
canvas and no `dispose()`. A `ref` gives the viewer.

## Any framework

```js
import { modelViewer } from 'sceneview-web/viewer';

const viewer = await modelViewer('viewer', '/models/chair.glb', { studio: 'light' }); // the id of a <canvas>, or the element
// when the component goes away:
viewer.dispose();
```

Vite, webpack 5 and Next.js emit `filament.wasm` and the lighting. For another bundler,
serve the `.wasm` and `.ktx` files of `node_modules/sceneview-web/viewer/` from one folder and call
`setAssetsUrl("/folder/")` first.

## Change the scene

```js
const viewer = await SceneView.modelViewer('viewer', 'https://sceneview.dev/models/platforms/SheenChair.glb');

viewer.getMaterialNames();                                   // read the names, never guess them
viewer.setMaterial('wood Brown', { baseColor: '#E8D9B5' });  // what <input type="color"> gives
viewer.setMaterial(/^metal/, { roughness: 0.2 });            // several parts at once
viewer.setCameraOrbit({ angle: 0.6, height: 1.2, radius: 3 }); // meters: for this chair

await viewer.loadModel('https://sceneview.dev/models/platforms/Fox.glb'); // replaces the chair
viewer.playAnimation('Run');                                 // getAnimationNames() lists them
viewer.pauseAnimation();

viewer.frameModel({ fill: 0.8 });                            // any size: this fox is 150 m long
viewer.setStudio('dark');                                    // or 'light', or false
```

## Critical rules

1. **The canvas needs a size** in CSS, or the React element a height.
2. **Keep the two scripts together, in order**, from the same place. `filament.js` from
   npm is another version: with it, `sceneview.js` fails.
3. **`loadModel` replaces, `addModel` adds.** `addModel(url, { position, rotation, scale })`
   returns a handle with `setTransform`, `playAnimation` and `remove`.
4. **`setCameraOrbit` takes one object.** `angle` is in radians; `height` is the height of
   the eye in meters, not an angle; `radius` is the horizontal distance.
5. **Colors as hex strings.** `setMaterial` takes `'#RRGGBB'`; an array is linear RGB. A
   textured part is multiplied by the color. `setBackgroundColor(r, g, b)` takes sRGB, 0 to 1.
6. **When calls overlap, the last `loadModel` wins** and the others reject with an
   `AbortError`: ignore that one in a model picker.
7. **The studio hides the background color.** With `studio` on, `setBackgroundColor` waits
   for `setStudio(false)`.
8. **Environments are KTX1 files** made by Filament's `cmgen`, not `.hdr`. Without one, the
   viewer lights the model with a neutral one.

## Resources

- **[Cheat sheet](references/cheatsheet.md)** — options and methods.
- **[Recipes](references/recipes.md)** — complete examples to start from.
- **[Migration](references/migration.md)** — from `<model-viewer>`, Three.js and Android.
- **[Prints, meshes, splats and picking](references/splats-and-picking.md)** — the main entry.
