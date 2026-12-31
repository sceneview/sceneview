# SceneView for Web cheat sheet

The viewer behind `sceneview.js` (global `SceneView`), `sceneview-web/viewer` and the `ref` of
`sceneview-web/react` (both from 4.83). Its
[declarations](https://github.com/sceneview/sceneview/blob/main/sceneview-web/npm/viewer/index.d.mts)
are the reference, and the "SceneView Web" section of
[`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt) explains it. The main
entry of the npm package handles splats, 3MF, picking and, from 4.86, STL, OBJ and PLY meshes (`references/splats-and-picking.md`).

## Create

```js
SceneView.modelViewer(canvas, modelUrl, options)  // Promise of a viewer showing the model
SceneView.create(canvas, options)                 // Promise of an empty viewer
```

`canvas` is the element or its id. Options, all optional:

| Option | Default |
| --- | --- |
| `studio` | none; `'light'`, `'dark'` or `{ theme, reflection, shadow }` |
| `autoRotate` | `true` |
| `transparent` | `false`; `true` shows the page behind the model |
| `backgroundColor` | `[r, g, b, a]` in sRGB, `#333C57` |
| `renderMode` | `'continuous'`; `'onDemand'` draws only while something moves |
| `fov` | `45` degrees |
| `iblUrl`, `iblIntensity` | a neutral KTX1 environment, `40000` |
| `lightIntensity` | `110000` |

## Models

```js
viewer.loadModel(url)                 // Promise; replaces the model, centered and framed
viewer.addModel(url, { position, rotation, scale, animation }) // Promise of a handle
viewer.getModels()
viewer.whenReady()                    // Promise: textures and lighting are in
viewer.clearScene()
```

A handle has `setTransform({ position, rotation, scale })` (meters, degrees),
`playAnimation(which, { loop })`, `stopAnimation()`, `animationNames`, `boundingBox` and
`remove()`.

## Materials and animations of the `loadModel` model

```js
viewer.getMaterialNames()
viewer.setMaterial(nameOrRegExp, { baseColor: '#C2410C', roughness: 0.4, metallic: 0 })
viewer.setMaterial('Lamp', { emissive: '#FFFFFF', emissiveStrength: 4 })
viewer.getAnimationNames()
viewer.playAnimation(nameOrIndex, loop)
viewer.pauseAnimation()
viewer.resumeAnimation()
viewer.stopAnimation()
```

## Camera, light and background

```js
viewer.setCameraOrbit({ angle, height, radius, target, fov }) // every field is optional
viewer.getCameraOrbit()
viewer.frameModel({ fill: 0.8 })      // the model covers at most 80% of the view
viewer.setOrbitLimits({ minRadius, maxRadius, minHeight, maxHeight })
viewer.setAutoRotate(enabled)
viewer.setStudio('light')             // 'dark', options, or false
viewer.setBackgroundColor(r, g, b, a) // sRGB, 0 to 1
viewer.loadEnvironment(url, intensity) // KTX1
viewer.addLight({ type: 'point', position: [1, 2, 1], intensity: 50000, color: [1, 1, 1] })
```

## Rendering

```js
viewer.setRenderMode('onDemand')
viewer.requestRender()
viewer.setPixelRatio(2)               // a cap; the viewer follows the screen up to it
viewer.dispose()                      // releases the WebGL context too
```
