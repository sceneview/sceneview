# SceneView for Web recipes

Start from these. The package exposes only what the cheat sheet
(`references/cheatsheet.md`) lists.

## 1. A model viewer, no bundler

```html
<canvas id="viewer" style="width:100%;height:100vh;display:block"></canvas>
<script src="https://cdn.jsdelivr.net/npm/filament@1.52.3/filament.js"></script>
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@4.82.1/sceneview-web.js"></script>
<script>
  sceneview
    .modelViewer('viewer', 'https://sceneview.dev/models/platforms/ToyCar.glb')
    .then((viewer) => viewer.setBackgroundColor(0.05, 0.05, 0.12, 1))
    .catch((error) => console.error(error));
</script>
```

## 2. Your own camera

```js
const viewer = await sceneview.createViewer('viewer');
viewer.setAutoCenterContent(false);   // or the framing below is replaced after the load
await viewer.loadModel('https://sceneview.dev/models/platforms/Duck.glb');
viewer.fitToModels(1.2);              // sets the target, the distance and zoom limits
viewer.setCameraOrbit(0.6, 1.2, 4);   // radians, radians, meters
viewer.setZoomLimits(1, 12);
viewer.setAutoRotate(false);
```

## 3. React

```tsx
import { useEffect, useRef } from 'react';
import { modelViewer } from 'sceneview-web';

export function ModelViewer({ url }: { url: string }) {
  const host = useRef<HTMLDivElement>(null);
  useEffect(() => {
    // One canvas per viewer: in development, React runs an effect twice.
    const canvas = document.createElement('canvas');
    canvas.id = `viewer-${crypto.randomUUID()}`;
    canvas.style.cssText = 'display:block;width:100%;height:100%';
    host.current?.append(canvas);
    const viewer = modelViewer(canvas.id, url);
    viewer.catch(console.error);
    return () => {
      viewer
        .then((it) => it.dispose(), (error) => error.viewer?.dispose())
        .finally(() => canvas.remove());
    };
  }, [url]);
  return <div ref={host} style={{ height: 400 }} />;
}
```

## 4. Your own environment

```js
const viewer = await sceneview.createViewer('viewer');
// KTX1 files made by Filament's cmgen, not .hdr.
viewer.setEnvironmentWithSkybox('/environments/studio_ibl.ktx', '/environments/studio_skybox.ktx');
await viewer.loadModel('/models/chair.glb');
```

## 5. A small scene to click

```js
const viewer = await sceneview.createViewer('viewer');
const lamp = await viewer.addModelNode('https://sceneview.dev/models/platforms/Lantern.glb');
lamp.setScaleUniform(0.1);
const ball = viewer.addSphereNode(0.3);
ball.setPosition(1.5, 0.3, 0);
viewer.fitToModels(1.1);

const canvas = document.getElementById('viewer');
canvas.addEventListener('click', (event) => {
  const scale = canvas.width / canvas.clientWidth;
  const [hit] = viewer.hitTest(event.offsetX * scale, event.offsetY * scale);
  if (hit === ball) ball.setVisible(false);
});
```

## Models to test with

`https://sceneview.dev/models/platforms/` serves ToyCar.glb, Duck.glb, Fox.glb,
Lantern.glb, SheenChair.glb and others, listed in
[`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt).
