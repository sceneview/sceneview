# Migrating to SceneView for Web

## From `<model-viewer>`

| `<model-viewer>` | `sceneview-web` |
| --- | --- |
| `<model-viewer src="model.glb">` | a `<canvas>`, then `sceneview.modelViewer('canvasId', 'model.glb')` |
| `auto-rotate` | on by default; `viewer.setAutoRotate(false)` stops it |
| `camera-orbit` | `viewer.setCameraOrbit(theta, phi, distance)`, in radians and meters |
| `min-camera-orbit`, `max-camera-orbit` | `viewer.setZoomLimits(min, max)`, distance only |
| `environment-image` (`.hdr`) | `viewer.setEnvironment(iblUrl)`, a KTX1 file made by Filament's `cmgen` |
| `ar` | nothing: keep `<model-viewer>` for AR from a web page |
| `animation-name` | nothing: the first animation of the file plays |

## From Three.js

| Three.js | `sceneview-web` |
| --- | --- |
| `new THREE.WebGLRenderer({ canvas })` | `await sceneview.createViewer(canvasId)` |
| `GLTFLoader().load(url, …)` | `await viewer.loadModel(url)`, or `viewer.addModelNode(url)` to place it yourself |
| `BoxGeometry`, `SphereGeometry` | `viewer.addCubeNode(size)`, `viewer.addSphereNode(radius)`; other shapes come from a GLB |
| `MeshStandardMaterial` | nothing: materials come from the GLB |
| `DirectionalLight` intensity | `lightIntensity`, the last argument of `createViewerFull` |
| `OrbitControls` | on by default |
| `RGBELoader`, `PMREMGenerator` | `viewer.setEnvironment(iblUrl)` (KTX1) |
| `Raycaster` | `viewer.hitTest(x, y)` |
| `renderer.setAnimationLoop(…)` | nothing: the viewer runs its own loop |

A scene that builds materials, animates meshes by name or runs its own shaders does
not fit this package: keep Three.js.

## From SceneView for Android

The engine is the same and the concepts match, the code does not: do not translate
Compose line by line, and do not write Kotlin.

| Android | Web |
| --- | --- |
| `SceneView { … }` | `sceneview.createViewer(canvasId)` |
| `ModelNode(modelInstance = …)` | `viewer.addModelNode(url)` |
| `CubeNode`, `SphereNode` | `viewer.addCubeNode(size)`, `viewer.addSphereNode(radius)`, without a color |
| `LightNode(…)` | `viewer.addLightNode("directional")`, at a fixed intensity |
| `rememberCameraManipulator()` | on by default |
| `rememberEnvironment(…)` | `viewer.setEnvironmentWithSkybox(iblUrl, skyboxUrl)` |
| `ARSceneView { … }` | no equivalent in the package |

## Common mistakes

1. **`Filament is not defined`** — the Filament script is missing, or comes second.
2. **`Canvas element 'id' not found`** — the script runs before the canvas is in the page.
3. **A blank canvas** — it has no CSS size.
4. **`viewer.setX is not a function`** on the result of `createViewer` — it is a promise: `await` it.
