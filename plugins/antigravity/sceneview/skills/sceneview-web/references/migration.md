# Migrating to SceneView for Web

## From `<model-viewer>`

| `<model-viewer>` | SceneView |
| --- | --- |
| `<model-viewer src="model.glb">` | `<ModelViewer src="/model.glb">` in React, or a `<canvas>` and `SceneView.modelViewer('canvasId', 'model.glb')` |
| `alt`, `poster` | `alt`; `loading` takes any React node, such as an `<img>` |
| `auto-rotate` | on by default; `autoRotate={false}`, `viewer.setAutoRotate(false)` |
| `camera-orbit` | `viewer.setCameraOrbit({ angle, height, radius })` |
| `min-camera-orbit`, `max-camera-orbit` | `viewer.setOrbitLimits({ minRadius, maxRadius, minHeight, maxHeight })` |
| `environment-image` (`.hdr`) | `iblUrl`, a KTX1 file made by Filament's `cmgen` |
| `shadow-intensity` | `studio: { theme: 'light', shadow: 1 }` |
| `animation-name`, `autoplay` | `viewer.playAnimation('Walk')` |
| `material.pbrMetallicRoughness.setBaseColorFactor(…)` | `viewer.setMaterial(name, { baseColor: '#C2410C' })` |
| `ar` | nothing: keep `<model-viewer>` for AR from a web page |

## From Three.js

| Three.js | SceneView |
| --- | --- |
| `new THREE.WebGLRenderer({ canvas })` | `await SceneView.create(canvas)` |
| `GLTFLoader().load(url, …)` | `await viewer.loadModel(url)`, or `viewer.addModel(url, { position })` to place it yourself |
| `material.color.set('#C2410C')` | `viewer.setMaterial(name, { baseColor: '#C2410C' })` |
| `AnimationMixer` | `viewer.playAnimation(name)` |
| `DirectionalLight`, `PointLight`, `SpotLight` | `viewer.addLight({ type, position, direction, intensity })` |
| `OrbitControls` | on by default |
| `RGBELoader`, `PMREMGenerator` | `iblUrl` (KTX1) |
| `Raycaster` | the main entry of `sceneview-web`: picking (`references/splats-and-picking.md`) |
| `renderer.setAnimationLoop(…)` | nothing: the viewer runs its own loop |

A scene that builds its own geometry or runs its own shaders does not fit: keep Three.js.

## From SceneView for Android

The engine is the same and the concepts match, the code does not: do not translate Compose
line by line, and do not write Kotlin.

| Android | Web |
| --- | --- |
| `SceneView { … }` | `<ModelViewer>`, or `SceneView.create(canvas)` |
| `ModelNode(modelInstance = …)` | `viewer.addModel(url, { position, rotation, scale })` |
| `animationName`, `autoAnimate` | `viewer.playAnimation(name)` |
| `LightNode(…)` | `viewer.addLight({ type, position, intensity })` |
| `rememberCameraManipulator()` | on by default |
| `rememberEnvironment(…)` | `iblUrl`, or `viewer.loadEnvironment(url)` (KTX1) |
| `SplatNode(…)` | the main entry of `sceneview-web`: splats (`references/splats-and-picking.md`) |
| `ARSceneView { … }` | no equivalent |

## Common mistakes

1. **`Filament is not defined`** — the Filament script is missing, or comes second.
2. **A black or empty rectangle** — the canvas has no CSS size, or the promise rejected and nothing reads the error.
3. **`viewer.setX is not a function`** on the result of `modelViewer` — it is a promise: `await` it.
4. **`Cannot find module 'sceneview-web/react'`** — `sceneview-web` is older than 4.83.
5. **The color does not change** — the material name is wrong: the console lists the ones the model has.
