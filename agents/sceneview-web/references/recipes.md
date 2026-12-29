# SceneView for Web recipes

Start from these. `sceneview-web/react` and `sceneview-web/viewer` need version 4.83 of the
package; the script tags work with any.

## 1. A model viewer, no bundler

```html
<canvas id="viewer" style="display:block;width:100%;height:100vh"></canvas>
<script src="https://sceneview.dev/js/filament/filament.js"></script>
<script src="https://sceneview.dev/js/sceneview.js"></script>
<script>
  SceneView.modelViewer('viewer', 'https://sceneview.dev/models/platforms/ToyCar.glb', { studio: 'light' })
    .catch((error) => console.error(error));
</script>
```

## 2. A product configurator in React

```tsx
import { useRef, useState } from 'react';
import { ModelViewer } from 'sceneview-web/react';
import type { SceneView } from 'sceneview-web/viewer';

export function Configurator() {
  const viewer = useRef<SceneView>(null);
  const [parts, setParts] = useState<string[]>([]);
  return (
    <>
      <ModelViewer
        ref={viewer}
        src="https://sceneview.dev/models/platforms/SheenChair.glb"
        alt="Velvet armchair"
        studio="light"
        style={{ height: 480 }}
        loading="Loading…"
        error={(error) => `This model cannot be shown: ${error.message}`}
        onLoad={(it) => setParts(it.getMaterialNames())}
      />
      {parts.map((name) => (
        <label key={name}>
          {name}
          <input type="color" onChange={(e) => viewer.current?.setMaterial(name, { baseColor: e.target.value })} />
        </label>
      ))}
    </>
  );
}
```

## 3. The same page in plain JavaScript

```js
const viewer = await SceneView.create('viewer', { studio: 'light', renderMode: 'onDemand', autoRotate: false });

async function show(url) {
  try {
    await viewer.loadModel(url); // replaces the model shown before
  } catch (error) {
    if (error.name !== 'AbortError') throw error; // a newer call took over
  }
}
document.getElementById('model').addEventListener('change', (event) => show(event.target.value));
document.getElementById('color').addEventListener('input', (event) =>
  viewer.setMaterial('wood Brown', { baseColor: event.target.value }));
await show('https://sceneview.dev/models/platforms/SheenChair.glb');
```

## 4. Several models

```js
const viewer = await SceneView.create('viewer', { autoRotate: false });
const lantern = await viewer.addModel('https://sceneview.dev/models/platforms/Lantern.glb', { scale: 0.06 });
const fox = await viewer.addModel('https://sceneview.dev/models/platforms/Fox.glb', {
  position: [1, 0, 0], // meters
  rotation: [0, -30, 0], // degrees
  scale: 0.01,
  animation: 'Survey',
});
viewer.setCameraOrbit({ angle: 0.4, height: 1.2, radius: 4, target: [0.4, 0.5, 0] });
fox.setTransform({ position: [1.2, 0, 0.3] });
lantern.remove();
```

## 5. On the page's own background

```js
const viewer = await SceneView.modelViewer('viewer', 'https://sceneview.dev/models/platforms/Sneaker.glb', {
  transparent: true,
  autoRotate: false,
});
viewer.frameModel({ fill: 0.7 });
```

## 6. AR from a web page

SceneView for Web has none. `<model-viewer>` opens AR on iPhone and on Android Chrome; leave
out `scene-viewer`, which closes on open since late October 2026.

```html
<script type="module" src="https://ajax.googleapis.com/ajax/libs/model-viewer/4.0.0/model-viewer.min.js"></script>
<model-viewer src="chair.glb" ios-src="chair.usdz" ar ar-modes="webxr quick-look" camera-controls
  style="width:100%;height:480px"></model-viewer>
```

## 7. A dropped STL, OBJ or PLY mesh

Use the main entry of `sceneview-web` 4.86 or later. Give the canvas the id `viewer` and a CSS
height, and put `<p id="status" role="status"></p>` beside it. Call `showPart(file)` with a
`File` from the drop event or file input. The loader reads millimeters by default.
For inches, use `viewer.loadModel(url, "in")`.

```js
import { createViewer } from 'sceneview-web';

const viewer = await createViewer('viewer');
async function showPart(file) {
  const url = URL.createObjectURL(file);
  try {
    await viewer.loadModel(url);
    document.getElementById('status').textContent = file.name;
  } catch (error) {
    document.getElementById('status').textContent = error.message;
  } finally {
    URL.revokeObjectURL(url);
  }
}
```

Each new URL adds another model. To [replace the previous part](https://sceneview.dev/docs/quickstart-web/#open-a-print-from-your-computer),
use `addModelNode`, destroy the previous handle and call `fitToModels()`.

## Models to test with

`https://sceneview.dev/models/platforms/` serves ToyCar.glb, Duck.glb, Fox.glb,
Lantern.glb, SheenChair.glb and others, listed in
[`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt).
