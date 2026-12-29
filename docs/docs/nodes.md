---
title: SceneView nodes reference — ModelNode, AnchorNode, LightNode and the most-used node composables
description: "The most-used node composables of SceneView and ARSceneView on Android: what each is, its parameters, a copy-paste example and the traps around lifecycle, recomposition and threading."
---

# SceneView nodes — reference

The main 3D and AR composables you declare inside `SceneView { … }` or `ARSceneView { … }`. Other composables (`FogNode`, `DepthMeshNode`, `TerrainAnchorNode`, `ReticleNode`) are documented in [`llms-full.txt`](https://sceneview.dev/llms-full.txt) and the [API reference](https://sceneview.dev/api/sceneview/latest/sceneview/).

<div class="sv-chip-row">
  <span class="sv-chip">Android {{ sceneview_version }}</span>
  <span class="sv-chip">Filament PBR &amp; ARCore</span>
</div>

## Pick what you want on screen {#find-a-node}

<div class="sv-jump-pills" role="navigation" aria-label="Jump by visual goal">
  <a class="sv-pill-link" href="#gallery-models">Models &amp; Scans</a>
  <a class="sv-pill-link" href="#gallery-lighting">Lights &amp; Shadows</a>
  <a class="sv-pill-link" href="#gallery-shapes">Shapes</a>
  <a class="sv-pill-link" href="#gallery-meshes">Beams &amp; Meshes</a>
  <a class="sv-pill-link" href="#gallery-media">Text &amp; UI</a>
  <a class="sv-pill-link" href="#gallery-ar">AR</a>
  <a class="sv-pill-link" href="#index">Full Index</a>
</div>

<p class="sv-gallery-heading" id="gallery-models">Models &amp; 3D scans</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="#modelnode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/model-node-light.webp" width="630" height="490" alt="Gothic statue glTF model rendered on Android in light studio" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/model-node-dark.webp" width="630" height="490" alt="Gothic statue glTF model rendered on Android in dark studio" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Load a .glb, .gltf, .3mf, or .stl model</span>
  <span class="sv-gallery-card__node">ModelNode</span>
</a>

<a class="sv-gallery-card" href="#splatnode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/splat-node.webp" width="480" height="498" alt="Gaussian splat raccoon family scan rendered on Android" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Show a Gaussian splat 3D scan</span>
  <span class="sv-gallery-card__node">SplatNode</span>
</a>

</div>

<p class="sv-gallery-heading" id="gallery-lighting">Lights &amp; shadows</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="#lightnode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/light-node.webp" width="560" height="456" alt="Chronograph watch lit by a directional studio light rig on Android" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Sunlight, spotlight, or point glow</span>
  <span class="sv-gallery-card__node">LightNode</span>
</a>

<a class="sv-gallery-card" href="#contactshadow">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/contact-shadow-floor-light.webp" width="540" height="480" alt="Ceramic vase with soft ContactShadow on light floor beside unshadowed vase" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/contact-shadow-floor-dark.webp" width="540" height="480" alt="Ceramic vase with soft ContactShadow on dark floor beside unshadowed vase" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Soft floor or wall contact shadow</span>
  <span class="sv-gallery-card__node">ContactShadow</span>
</a>

<a class="sv-gallery-card" href="#shadowground">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/shadow-ground.webp" width="256" height="256" alt="White sphere casting directional shadow onto ShadowGround" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Invisible floor catching sun shadows</span>
  <span class="sv-gallery-card__node">ShadowGround</span>
</a>

</div>

<p class="sv-gallery-heading" id="gallery-shapes">Built-in 3D shapes</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="#cubenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/cube-node-light.webp" width="360" height="270" alt="Blue 3D box rendered with CubeNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/cube-node-dark.webp" width="360" height="270" alt="Blue 3D box rendered with CubeNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Box, pedestal, or bar</span>
  <span class="sv-gallery-card__node">CubeNode</span>
</a>

<a class="sv-gallery-card" href="#spherenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/sphere-node-light.webp" width="360" height="270" alt="Chrome 3D ball rendered with SphereNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/sphere-node-dark.webp" width="360" height="270" alt="Chrome 3D ball rendered with SphereNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Ball, planet, or orb</span>
  <span class="sv-gallery-card__node">SphereNode</span>
</a>

<a class="sv-gallery-card" href="#cylindernode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/cylinder-node-light.webp" width="360" height="270" alt="Metallic cylinder rendered with CylinderNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/cylinder-node-dark.webp" width="360" height="270" alt="Metallic cylinder rendered with CylinderNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Pillar, dial, or flat disc</span>
  <span class="sv-gallery-card__node">CylinderNode</span>
</a>

<a class="sv-gallery-card" href="#conenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/cone-node-light.webp" width="360" height="270" alt="Smooth metallic cone rendered with ConeNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/cone-node-dark.webp" width="360" height="270" alt="Smooth metallic cone rendered with ConeNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Arrowhead, pointer, or tree</span>
  <span class="sv-gallery-card__node">ConeNode</span>
</a>

<a class="sv-gallery-card" href="#torusnode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/torus-node-light.webp" width="360" height="270" alt="Gold ring rendered with TorusNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/torus-node-dark.webp" width="360" height="270" alt="Gold ring rendered with TorusNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Ring, hoop, or target halo</span>
  <span class="sv-gallery-card__node">TorusNode</span>
</a>

<a class="sv-gallery-card" href="#capsulenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/capsule-node-light.webp" width="360" height="270" alt="Copper capsule pill rendered with CapsuleNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/capsule-node-dark.webp" width="360" height="270" alt="Copper capsule pill rendered with CapsuleNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Pill, limb, or torso segment</span>
  <span class="sv-gallery-card__node">CapsuleNode</span>
</a>

<a class="sv-gallery-card" href="#planenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/plane-node-light.webp" width="360" height="270" alt="Violet tilted quad rendered with PlaneNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/plane-node-dark.webp" width="360" height="270" alt="Violet tilted quad rendered with PlaneNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Flat floor, wall, or panel</span>
  <span class="sv-gallery-card__node">PlaneNode</span>
</a>

</div>

<p class="sv-gallery-heading" id="gallery-meshes">Laser rays, cutouts &amp; custom meshes</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="#tubenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/tube-node-light.webp" width="640" height="480" alt="Closed 3D spline and dashed track drawn with TubeNode in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/tube-node-dark.webp" width="640" height="480" alt="Closed 3D spline and dashed track drawn with TubeNode in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Laser ray, beam, or 3D route</span>
  <span class="sv-gallery-card__node">TubeNode</span>
</a>

<a class="sv-gallery-card" href="#shapenode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/shape-node.webp" width="256" height="256" alt="Yellow 5-point star polygon rendered with ShapeNode" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Filled 2D polygon or cutout</span>
  <span class="sv-gallery-card__node">ShapeNode</span>
</a>

<a class="sv-gallery-card" href="#geometrynode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/mesh-node.webp" width="540" height="490" alt="Procedural cobalt torus knot in the Custom geometry demo" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Your own vertices and triangles</span>
  <span class="sv-gallery-card__node">GeometryNode</span>
</a>

</div>

<p class="sv-gallery-heading" id="gallery-media">Text, images, video &amp; Compose UI</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="#textnode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/text-node.webp" width="256" height="256" alt="TextNode rendering Hello 3D label" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Text on a wall or 1-line label</span>
  <span class="sv-gallery-card__node">TextNode</span>
</a>

<a class="sv-gallery-card" href="#imagenode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/image-panel-light.webp" width="400" height="370" alt="Framed ImageNode picture in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/image-panel-dark.webp" width="400" height="370" alt="Framed ImageNode picture in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Photo, poster, or sprite quad</span>
  <span class="sv-gallery-card__node">ImageNode</span>
</a>

<a class="sv-gallery-card" href="#videonode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/video-node-light.webp" width="420" height="370" alt="VideoNode playing video onto a 3D frame in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/video-node-dark.webp" width="420" height="370" alt="VideoNode playing video onto a 3D frame in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Video screen in 3D space</span>
  <span class="sv-gallery-card__node">VideoNode</span>
</a>

<a class="sv-gallery-card" href="#billboardnode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/billboard-node-light.webp" width="320" height="240" alt="BillboardNode floating badge in light studio" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/billboard-node-dark.webp" width="320" height="240" alt="BillboardNode floating badge in dark studio" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Badge that faces the camera</span>
  <span class="sv-gallery-card__node">BillboardNode</span>
</a>

<a class="sv-gallery-card" href="#viewnode">
  <span class="sv-gallery-card__thumb">
    <img class="sv-theme-light" src="/docs/assets/images/nodes/view-node-light.webp" width="560" height="420" alt="Interactive Compose card in 3D via ViewNode in light theme" loading="lazy" decoding="async">
    <img class="sv-theme-dark" src="/docs/assets/images/nodes/view-node-dark.webp" width="560" height="420" alt="Interactive Compose card in 3D via ViewNode in dark theme" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Interactive Compose UI card in 3D</span>
  <span class="sv-gallery-card__node">ViewNode</span>
</a>

</div>

<p class="sv-gallery-heading" id="gallery-ar">AR anchors &amp; real-world planes</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card" href="#anchornode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/guides/chair-ar-floor.webp" width="600" height="820" alt="Armchair anchored to a tiled floor in Android AR via AnchorNode" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Pin content to a real floor spot</span>
  <span class="sv-gallery-card__node">AnchorNode</span>
</a>

<a class="sv-gallery-card" href="#ar-planenode">
  <span class="sv-gallery-card__thumb">
    <img src="/docs/assets/images/nodes/ar-plane-node.webp" width="540" height="450" alt="Blue cubes riding detected floor and desk planes via AR PlaneNode" loading="lazy" decoding="async">
  </span>
  <span class="sv-gallery-card__intent">Attach markers to detected planes</span>
  <span class="sv-gallery-card__node">PlaneNode (AR)</span>
</a>

</div>

<p class="sv-gallery-heading" id="gallery-other">Nodes without a preview capture in CI</p>

<div class="sv-gallery-grid">

<a class="sv-gallery-card sv-gallery-card--text" href="#node">
  <span class="sv-gallery-card__intent">Group &amp; transform pivot</span>
  <span class="sv-gallery-card__note">Invisible parent container for shared position, rotation, and scale.</span>
  <span class="sv-gallery-card__node">Node</span>
</a>

<a class="sv-gallery-card sv-gallery-card--text" href="#linenode">
  <span class="sv-gallery-card__intent">1-px debug segment / polyline</span>
  <span class="sv-gallery-card__note">Hairline debug wireframes; use TubeNode when the stroke must stay visible.</span>
  <span class="sv-gallery-card__node">LineNode / PathNode</span>
</a>

<a class="sv-gallery-card sv-gallery-card--text" href="#physicsnode">
  <span class="sv-gallery-card__intent">Gravity &amp; bouncing collisions</span>
  <span class="sv-gallery-card__note">Attaches gravity and floor bounce to a sphere or model node.</span>
  <span class="sv-gallery-card__node">PhysicsNode</span>
</a>

<a class="sv-gallery-card sv-gallery-card--text" href="#secondarycamera-formerly-cameranode">
  <span class="sv-gallery-card__intent">Extra scene camera entity</span>
  <span class="sv-gallery-card__note">Adds a Filament camera inside the graph (PiP windows use a second SceneView).</span>
  <span class="sv-gallery-card__node">SecondaryCamera</span>
</a>

<a class="sv-gallery-card sv-gallery-card--text" href="#reflectionprobenode">
  <span class="sv-gallery-card__intent">Zone-based IBL reflections</span>
  <span class="sv-gallery-card__note">Swaps indirect light when the camera enters a radius.</span>
  <span class="sv-gallery-card__node">ReflectionProbeNode</span>
</a>

<a class="sv-gallery-card sv-gallery-card--text" href="#posenode">
  <span class="sv-gallery-card__intent">Pose, hit cursor, image, face &amp; cloud AR</span>
  <span class="sv-gallery-card__note">Trackables requiring live hits, posters, faces, or API keys.</span>
  <span class="sv-gallery-card__node">PoseNode / HitResultNode / …</span>
</a>

</div>

---

## Index

Paste examples containing `SceneView` or `ARSceneView` inside an `@Composable` function. Paste the remaining node examples inside the corresponding scene (`io.github.sceneview:sceneview:{{ sceneview_version }}` / `io.github.sceneview:arsceneview:{{ sceneview_version }}`).

Screenshots show full demo scenes; the adjacent snippets isolate the featured node composable. Supply referenced asset files (`models/…`, `images/…`, `videos/…`, `splats/…`, `environments/…`) under `app/src/main/assets/`.

**Scene composables**

- [SceneView](#sceneview) — the entry-point composable
- [ARSceneView](#arsceneview) — the AR entry point

**Common lifecycle / helpers**

- [Threading rule — Filament JNI is main-thread only](#threading-rule)
- [Loading models: `rememberModelInstance`](#remembermodelinstance)
- [Creating materials: `materialLoader.*`](#materialloader)
- [Recomposition model: component-keyed transforms (`DisposableEffect`) + diffed props (`SideEffect`)](#recomposition-model)

**Standard nodes**

- [Node](#node) — invisible transform group and pivot
- [ModelNode](#modelnode) — glTF/GLB models with animations
- [SplatNode](#splatnode) — 3D Gaussian splat scans (`.spz`, `.ply`, `.splat`)
- [LightNode](#lightnode) — directional, point, spot, sun
- [SecondaryCamera](#secondarycamera-formerly-cameranode) — secondary cameras; formerly `CameraNode`
- [ViewNode](#viewnode) — interactive Compose UI on a 3D plane

**Procedural geometry**

- [CubeNode](#cubenode) — box
- [SphereNode](#spherenode) — sphere
- [CylinderNode](#cylindernode) — cylinder
- [ConeNode](#conenode) — cone
- [TorusNode](#torusnode) — torus
- [CapsuleNode](#capsulenode) — capsule
- [PlaneNode](#planenode) — quad / plane
- [ShadowGround](#shadowground) — invisible shadow-receiving ground (from 4.83.0)
- [ContactShadow](#contactshadow) — soft floor or wall shadow without directional shadows
- [TubeNode](#tubenode) — visible laser ray, beam, route, or stroke with a width
- [LineNode](#linenode) — one-pixel segment, for debugging
- [PathNode](#pathnode) — one-pixel polyline, for debugging
- [GeometryNode](#geometrynode) — your own vertices and indices (from 4.86)
- [MeshNode](#meshnode) — raw Filament buffers
- [ShapeNode](#shapenode) — filled 2D polygon / star / cutout with holes

**Content & physics nodes**

- [TextNode](#textnode) — 1-line text label (wall-mounted or camera-facing)
- [ImageNode](#imagenode) — textured quad
- [VideoNode](#videonode) — video texture
- [BillboardNode](#billboardnode) — always-face-camera
- [ReflectionProbeNode](#reflectionprobenode) — local reflections
- [PhysicsNode](#physicsnode) — gravity and floor bounce on a node

**AR-only nodes**

- [AnchorNode](#anchornode) — ARCore anchor
- [AR PlaneNode](#ar-planenode) — follow each detected `Plane`
- [PoseNode](#posenode) — raw `Pose`
- [HitResultNode](#hitresultnode) — follow hit test
- [AugmentedImageNode](#augmentedimagenode) — track a detected image
- [AugmentedFaceNode](#augmentedfacenode) — face tracking
- [CloudAnchorNode](#cloudanchornode) — host/resolve cloud anchors
- [StreetscapeGeometryNode](#streetscapegeometrynode) — Geospatial building meshes

**Composition & state**

- [Nesting and coordinate spaces](#nesting-and-coordinate-spaces)
- [Changing node parameters reactively](#reactive-params)
- [Destroying nodes — it is automatic](#auto-destroy)
- [Editing imperatively with `apply { … }`](#imperative-apply)
- [Common mistakes](#common-mistakes)

### Shared imports {#shared-imports}

<!-- notest shared import reference for standalone files instead of repeating in each snippet -->
```kotlin
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.ar.core.*
import io.github.sceneview.*
import io.github.sceneview.ar.arcore.rememberDetectedPlanes
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.math.*
import io.github.sceneview.node.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
```

Helper package names for every API also appear in [`llms-full.txt`](https://sceneview.dev/llms-full.txt) under “Imports”.

---

## SceneView

`SceneView` is the Composable that hosts a Filament scene. All other node composables are declared inside its trailing content block. (`Scene { }` is the pre-4.0 name and still works as a `@Deprecated` alias.)

```kotlin
val engine = rememberEngine()
val modelLoader = rememberModelLoader(engine)
val materialLoader = rememberMaterialLoader(engine)
val environmentLoader = rememberEnvironmentLoader(engine)

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    modelLoader = modelLoader,
    materialLoader = materialLoader,
    environmentLoader = environmentLoader,
    cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 0f, 4f)
    },
    mainLightNode = rememberMainLightNode(engine),
    environment = rememberEnvironment(environmentLoader)
) {
    // From 4.88, use the loader above directly from the scene.
    ModelNode("models/helmet.glb", scaleToUnits = 1f)
}
```

**Gotchas**

- All heavy resources (`Engine`, `ModelLoader`, `MaterialLoader`) are **expensive** and must be `remember`'d across recompositions. Always use the `rememberXxx` helpers.
- `cameraNode` defaults to `rememberCameraNode(engine)`, positioned at `Position(0f, 0.4f, 2.75f)` looking at the origin. Pass your own `rememberCameraNode(engine) { position = … }` only when you want a different start viewpoint. Pass another camera later to change the view: from 4.88, gestures move the camera on screen, and each one keeps its own orbit. Remember each of them, and give two scenes on screen a camera each.
- `mainLightNode` defaults to a shadow-casting directional light, and `environment` to a neutral IBL. The default `fillLightNode` is directional too: it counts only when `mainLightNode = null` ([one directional light at a time](#lightnode)). PBR materials only render black if all lights (`mainLightNode = null`, `fillLightNode = null`) and indirect lighting (`environment`) are removed.
- From 4.87, [`ViewNode`](#viewnode) shares a window automatically. Use `viewNodeWindowManager` only to supply your own.

---

## ARSceneView

Same idea as `SceneView`, but backed by ARCore. Adds camera feed, trackables, session lifecycle, and the AR-only node composables. (`ARScene { }` is the pre-4.0 name and still works as a `@Deprecated` alias.)

```kotlin
BoxWithConstraints(Modifier.fillMaxSize()) {
    val centerX = constraints.maxWidth / 2f // in pixels, like xPx and yPx
    val centerY = constraints.maxHeight / 2f

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        sessionConfiguration = { session, config ->
            config.depthMode =
                if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                    Config.DepthMode.AUTOMATIC
                else
                    Config.DepthMode.DISABLED
            config.instantPlacementMode = Config.InstantPlacementMode.DISABLED
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { session, frame ->
            // fires every frame with the latest Frame
        }
    ) {
        HitResultNode(xPx = centerX, yPx = centerY) {
            CubeNode(size = Size(0.1f))
        }
    }
}
```

---

## Threading rule

**Filament JNI calls must run on the Android main thread.** This includes:

- `modelLoader.createModel*`
- `materialLoader.create*`
- anything that touches `Engine`, `Scene`, `View`, `Renderer`, or a `*Node`

Violating this rule can cause native crashes (often in `libfilament-jni.so`).

### Safe patterns

- **In composables** → `rememberModelInstance(...)` / `rememberMaterialLoader(...)`. These are main-thread by construction.
- **In imperative code** → `modelLoader.loadModelInstanceAsync(...) { instance -> /* callback on main */ }`.
- **In a coroutine** → wrap with `withContext(Dispatchers.Main) { ... }` — don't call Filament from `Dispatchers.IO`.

---

## rememberModelInstance

```kotlin
val instance = rememberModelInstance(modelLoader, "models/helmet.glb")
instance?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
```

- Returns `null` while the first load is in progress — **always handle the null case**.
- Triggers recomposition when ready.
- For a [model picker](recipes.md#switch-between-models-dynamically), keep the call in composition and change its location argument. The last successful instance stays visible during a replacement load and if it fails. Budget for both models during the swap.
- Automatically disposed when the composable leaves the tree.
- File path is relative to `src/main/assets/`.
- For remote URLs (or `file://` / `content://`), use `rememberModelInstance(modelLoader, fileLocation = "https://…")`. A positional location with a scheme is routed to the same overload.

---

## materialLoader

For a colored shape in `SceneView` or `ARSceneView` from 4.88, pass a Compose color.

```kotlin
import androidx.compose.ui.graphics.Color

SphereNode(color = Color.Red)
```

`SphereNode()` draws a shaded light gray sphere. `Color.Unspecified` gives the same gray.
`LineNode` and `PathNode` are unlit. `GeometryNode` is lit whenever its mesh has normals.

Change `color`, `metallic` or `roughness` from state. The scene wakes and keeps the mesh.
SceneView owns the material and releases it on exit. Read `node.materialInstance` again after
switching between opaque and translucent or adding or removing normals. The previous instance is destroyed.

For a shared or custom material, replace the color and finish with `materialInstance: MaterialInstance?`.
An explicit `materialInstance = null` starts with flat gray and keeps the current material on update.

Common factory methods on `MaterialLoader`:

| Method | Purpose |
|---|---|
| `createColorInstance(color, metallic, roughness, reflectance)` | Solid PBR color |
| `createUnlitColorInstance(color)` | Unlit flat color (no lighting needed) |
| `createTextureInstance(texture, ...)` | Textured PBR material |
| `createImageInstance(imageTexture, sampler)` | Unlit image on a quad |
| `createVideoInstance(videoTexture, chromaKeyColor?)` | Video texture, optional chroma key |

If you supply an instance, release it with `materialLoader.destroyMaterialInstance(instance)` after its last node stops using it. The loader releases any remaining instances on disposal.

---

## Recomposition model

All node composables share the same skeleton — a `remember`'d node impl, effects that
push declarative params to that runtime node, and `NodeLifecycle` to attach/dispose.

**Every node composable** pushes each transform component (`position` / `rotation` /
`scale`) through a **component-keyed `DisposableEffect`**, so a component is re-applied
to the runtime node **only when its declared value actually changes**:

```kotlin
// Inside the library: `NodeLifecycle` is not for apps. Apps declare the node composables.
val node = remember(engine, ...) {
    // Constructor — runs ONCE per unique id. Heavy work goes here.
    NodeImpl(engine = engine, ...).apply(apply)
}
// Keyed on the scalar components: the body re-runs ONLY when a declared component changes.
DisposableEffect(node, position.x, position.y, position.z) {
    node.position = position; onDispose {}
}
DisposableEffect(node, rotation.x, rotation.y, rotation.z) {
    node.rotation = rotation; onDispose {}
}
// … scale, isVisible, isEditable keyed the same way
NodeLifecycle(node, content) // attaches to scene + disposes on leave
```

Because the effect body runs only when a declared component changes, a **bare** recomposition
(one where `rotation` never changed) never re-applies the declared value — so a rotation a
gesture (`NodeGestureDelegate`) or a frame-loop driver (physics, animation, camera-follow) wrote
directly on the runtime node **survives** the recomposition. Every transformable node composable in `SceneScope` (`Node`, `ModelNode`, `ViewNode`, `CubeNode`, `SphereNode`, `CylinderNode`, `ConeNode`, `TorusNode`, `CapsuleNode`, `PlaneNode`, `ContactShadow`, `ImageNode`, `BillboardNode`, `TextNode`, `VideoNode`, `LineNode`, `PathNode`, `TubeNode`, `GeometryNode`, `SplatNode`, `ShapeNode`) and `LightNode`'s `position` use the same keyed effects. (`MeshNode` has no transform parameters — wrap it in a parent `Node` to translate, rotate, or scale it.) The keys are the
individual scalar components, not the `Float3` wrapper.

**Most non-transform parameters** flow through an unkeyed `SideEffect` (a few are
[read once](#reactive-params)), which is correct for them — geometry and material changes are **diffed** against the previous value before doing any
work, and text/bitmap props are cheap idempotent setters:

```kotlin
SideEffect {
    // Runs every recomposition, but only acts on change: geometry/material diffing.
    if (listOf(size, center) != prevGeometry.value) {
        node.updateGeometry(center = center, size = size, ...)
        prevGeometry.value = listOf(size, center)
    }
    if (materialInstance != null && materialInstance != prevMaterial.value) {
        node.setMaterialInstanceAt(0, materialInstance)
        prevMaterial.value = materialInstance
    }
}
```

Key consequences:

- **A declared `position` / `rotation` / `scale` is applied only when it actually changes** — on
  every node composable, a runtime transform a gesture or frame driver wrote is not clobbered by
  an unrelated recomposition.
- **Changing geometry parameters (`size`, `radius`, `stacks`, …) triggers `updateGeometry()`** under the hood — an O(vertex count) rebuild. Cheap for small meshes, not free.
- **The collision shape follows the geometry.** `updateGeometry()` re-derives `collisionShape` from the new bounding box, so a resized node picks at the size it renders at. If you assign `node.collisionShape` yourself, that collider is yours and is never overwritten — including a deliberate `null`, which keeps the node unpickable. Call `updateCollisionShape()` to hand it back to the automatic refresh.
- **Changing the `modelInstance` reference rebuilds the node** — use the same instance when toggling props.
- **Never call `node.destroy()` manually** — let the composable's `NodeLifecycle` do it.

---

## Node

Invisible transform group and pivot node. Use it to position, rotate, scale, hide, or enable touch editing on several child nodes together, or to give a fixed orientation to a child that has no `rotation` parameter (such as `BillboardNode`).

<p class="sv-no-preview-note">No standalone preview capture: <code>Node</code> has no mesh of its own and is only visible when it wraps child nodes.</p>

```kotlin
Node(
    position = Position(0f, 0.5f, -2f),
    rotation = Rotation(y = 35f)
) {
    CubeNode(size = Size(0.4f), color = Color.Cyan)
    SphereNode(
        radius = 0.25f,
        position = Position(y = 0.5f),
        color = Color.Cyan
    )
}
```

### Signature {#node-signature}

```kotlin
fun Node(
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    isEditable: Boolean = false,
    apply: io.github.sceneview.node.Node.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

---

## ModelNode

From 4.88, `SceneView { ModelNode("models/chair.glb") }` loads an asset, absolute file path, file or content URI, or HTTP(S) URL. The same call works inside `ARSceneView` and `AnchorNode`. For automatic placement, use `AutoPlacementScene("models/chair.glb")`.

Change the path in place to keep the current model while the next file loads and if it fails. Each call owns one instance and releases it on exit. Copies share the HTTP download. There is no placeholder. Failures go to Logcat.

The previous model keeps its `scaleToUnits`, `centerOrigin`, animation and `apply` settings. It still responds to changes in `position`, `rotation`, `scale`, `isVisible` and `isEditable`. As usual, `scaleToUnits` takes precedence over `scale`. Turning or hiding the model preserves the size the user set with a pinch.

Its children and notes disappear and part taps stop until the next model loads. Put a stand, light or panel that belongs to the scene alongside `ModelNode` under a common `Node`. `onState` follows the requested file throughout.

Pass `onState = { status = it }` to receive `io.github.sceneview.AssetLoadState.Loading`, then `Available` or `is AssetLoadState.Failed` with `error`. Use an `else` branch in a `when` expression. Clear any screen indicator when removing the node because a canceled request has no final callback. `Available` means the node can use the file. For texture progress, use `rememberModelLoadState`.

Both forms take `animationName`, `onPartTap` and `apply`. The trailing lambda declares children in a `ModelScope`. It extends `NodeScope`, so your existing extensions and child blocks still work. Before 4.88 or to share the instance with the rest of the screen, use `rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it) }`.

### Signature

```kotlin
// From 4.88
fun ModelNode(
    fileLocation: String,
    autoAnimate: Boolean = true,
    animationName: String? = null,
    animationLoop: Boolean = true,
    animationSpeed: Float = 1f,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = null,
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    isEditable: Boolean = false,
    onPartTap: ((hit: ModelPartHit) -> Unit)? = null,
    apply: io.github.sceneview.node.ModelNode.() -> Unit = {},
    onState: ((AssetLoadState) -> Unit)? = null,
    content: (@Composable ModelScope.() -> Unit)? = null
)

fun ModelNode(
    modelInstance: ModelInstance,
    autoAnimate: Boolean = true,
    animationName: String? = null,
    animationLoop: Boolean = true,
    animationSpeed: Float = 1f,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = null,
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    isEditable: Boolean = false,
    onPartTap: ((hit: ModelPartHit) -> Unit)? = null,
    apply: io.github.sceneview.node.ModelNode.() -> Unit = {},
    content: (@Composable ModelScope.() -> Unit)? = null
)
```

Read once by `ModelNode`: `autoAnimate`, `animationLoop`, `scaleToUnits`, `centerOrigin`.

`autoAnimate`, `scaleToUnits`, and `centerOrigin` apply on creation. A named clip reads `animationLoop` when it starts. From 4.88, changing `animationSpeed` keeps the current pose. Use `0f` to pause, `1f` to resume, or `-1f` to play backward.

### How big is the model when playback starts?

Some files leave parts anywhere at rest and put them in place on the first frame of the
animation: a locomotive whose rods lie across it spans 11.5 meters at rest and 4.2 as soon as it
plays. `scaleToUnits` and `centerOrigin` read the rest pose, so such a model comes out too small
and off center. On Android from 4.86, `modelLoader.firstFrameBounds` gives the box to use instead:

```kotlin
import dev.romainguy.kotlin.math.max

val train = rememberModelInstance(modelLoader, "models/train.glb")
val opening by produceState<Aabb?>(null) {
    value = modelLoader.firstFrameBounds("models/train.glb")
}

val box = opening
if (train != null && box != null) {
    // One meter long, centered on the parent, measured as it opens.
    Node(scale = Scale(1f / max(box.extents))) {
        ModelNode(modelInstance = train, position = -box.center)
    }
}
```

Each call reads the file again, off the main thread, and measures the vertices with every clip
at time zero, morphs and skinning included. It returns `null` for a file without animation, whose
rest pose is its size, and for one it cannot measure, such as a Draco or meshopt file: fall back
on `scaleToUnits` there. Nothing else reads this box.

### Example

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Gothic statue GLB model rendered on Android in light studio](assets/images/nodes/model-node-light.webp){ .sv-theme-light width="630" height="490" loading="lazy" decoding="async" }
![Gothic statue GLB model rendered on Android in dark studio](assets/images/nodes/model-node-dark.webp){ .sv-theme-dark width="630" height="490" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Bottom-aligned GLB statue scaled to 1.7 m on the Studio grid.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
// From 4.88
ModelNode(
    "models/polyhaven_gothic_statue.glb",
    scaleToUnits = 1.7f,
    centerOrigin = Position(y = -1f)
)
```

</div>
</div>

From 4.88, keep the same path to change clips, tint a material on creation and highlight the part you tap. The clip names must match your file.

```kotlin
import androidx.compose.ui.graphics.Color

var walking by remember { mutableStateOf(false) }
ModelNode(
    "models/robot.glb",
    animationName = if (walking) "Walk" else "Idle",
    scaleToUnits = 1f,
    onPartTap = {
        walking = !walking
        it.part.setColor(Color.Red)
    },
    apply = {
        parts.filter { it.materialName == "Body" }.forEach { it.setColor(Color.Blue, keepTexture = true) }
    },
)
```

### Gotchas

- **`scaleToUnits` and `scale` are mutually exclusive.** When `scaleToUnits != null`, the `scale` parameter is **ignored** — the model's scale is computed from its bounding box.
- **Switching animations** works by changing `animationName` in Compose state. SceneView stops the previous named clip automatically. Before 4.83.1, going from `null` to a name did not wake a scene that sleeps: call `node.requestRender()` too.
- **`centerOrigin` picks the origin of the node:** a point of the bounding box, `-1..1` per axis, `0` being its center. `Position(0f, 0f, 0f)` centers the model on its node, `Position(0f, -1f, 0f)` stands it there, `null` keeps the pivot of the file. Since 4.85, that point is the origin of the node: `rotation`, `scale` and two fingers turn and scale the model about it, and `position` says where it goes, with nothing added. Read once, when the node is created, like `scaleToUnits`. Up to 4.84 the node itself was moved: see [Migration](migration.md).
- **Tapping one part of the model:** `onPartTap = { hit -> hit.part.setColor(Color.Red) }` gives the part under the finger, the seat and not only the chair, and the point touched, `hit.worldPosition`; `hit.part.reset()` undoes. See [Tap a Part of a Model](recipes/model-parts.md).
- **`autoAnimate` applies only at creation.** Set it to `false` to start with a still model when `animationName` is `null`. From 4.88, switching to `"Walk"` stops the other automatic clips. Returning to `null` stops the named clip without restarting the others. Other clips started explicitly with `playAnimation` keep playing.
- **Pause and resume an existing clip** with `node.setAnimationSpeed(clip, 0f)` and `node.setAnimationSpeed(clip, 1f)`. Editing `node.playingAnimations[clip]?.speed` has the same effect. Calling `playAnimation` again restarts the clip at the speed you pass, and `animationSpeed` no longer drives it.

---

## Hotspot

From 4.88 on Android, add a point of interest directly inside a `ModelNode` in
`SceneView` or `ARSceneView`, or in the trailing block of `AutoPlacementScene(path)`. A tap opens a note next to the button, or runs
your code if you pass `onClick`. The target stays 48 dp across when you zoom, and TalkBack reads its text.

```kotlin
SceneView(stage = SceneStage.Studio) {
    val url = "https://sceneview.dev/models/platforms/ChronographWatch.glb"
    ModelNode(url, scaleToUnits = 1f) {
        Hotspot(Position(2.13f, 0f, 0.99221f), "Crown", part = "Button Metal")
    }
}
```

```kotlin
@Composable fun Hotspot(
    position: Position,
    text: String,
    number: Int? = null,                    // a plain dot without it
    part: String? = null,
    onOpenChange: (open: Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,          // runs on a tap, instead of opening the note
)
```

- `position` is local to the model, before centering and scaling. With `part`, it is local
  to the uniquely named glTF node. It follows that node's animation, including a named joint.
  Skinning and morphs can move individual vertices away from the point.
- `onOpenChange` runs when the note opens and when it closes, whatever closed it. To select the
  part as its note opens, write `onOpenChange = { open -> if (open) select("Crown") }`. Tap the button
  or note to close it. The note stays inside `contentPadding`. The button leaves the screen and
  TalkBack when the model hides the point or the 48 dp target no longer fits, and an open note
  comes back with it.
- `onClick` takes the place of the note: `Hotspot(position, "Crown", onClick = { showSheet = true })`.
  `text` is then only what TalkBack reads. For a price or a name in plain sight, declare a
  [TextNode](#textnode) away from the point, which the dot covers: `TextNode("$129", position = position + Position(y = 0.3f))`.
- Occlusion uses this model's own triangles, including glass. Other objects and AR depth do
  not hide it. A Draco or meshopt file has no triangles to read: the button stays in front, and
  Logcat says so. On a translucent surface,
  choose `SurfaceType.TextureSurface` so Compose draws on top.

[Find coordinates by touching the model and copy a complete screen](recipes/hotspots.md).

---

## SplatNode

Hardware-instanced 3D Gaussian splat renderer for `.spz`, INRIA `.ply`, and `.splat` scans loaded with `rememberSplatCloud`. Decodes off the main thread and runs back-to-front sorting as the camera moves.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Raccoon family Gaussian splat scan rendered with SplatNode on Android](assets/images/nodes/splat-node.webp){ width="480" height="498" loading="lazy" decoding="async" }

<p class="sv-shot-cap">233,808 splats rendered with <code>SplatNode</code> from an SPZ phone capture.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
// From 4.88
SplatNode("splats/raccoon_family.spz", position = Position(0f, 0f, -2f))
```

</div>
</div>

`SplatNode(path)` centers the subject for Studio. `SplatNode(cloud)` keeps the original pivot. Switching to a cloud can move the scan. Use `SplatNode(cloud, centerOrigin = Position(0f))` to keep it centered or pass `centerOrigin = null` in both forms to keep the original pivot. As with `ModelNode`, `onState` reports each request and a replacement keeps the last successful scan. Use the cloud form to share a decoded scan or adjust the number of splats.

### Signature {#splatnode-signature}

```kotlin
// From 4.88
fun SplatNode(
    fileLocation: String,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = Position(0f),
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    onState: ((AssetLoadState) -> Unit)? = null,
    content: (@Composable NodeScope.() -> Unit)? = null
)

fun SplatNode(
    splatCloud: SplatCloud,
    cameraPositionProvider: (() -> Position)? = null,
    splatCount: Int = splatCloud.count,
    shownSplats: BooleanArray? = null,
    scaleToUnits: Float? = null,
    centerOrigin: Position? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: io.github.sceneview.node.SplatNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Read once by `SplatNode`: `scaleToUnits`, `centerOrigin`.

- **Draw fewer splats** with `splatCount`. On Android after 4.88, neighboring splats merge so the scan gets softer and keeps its shape. Use `shownSplats` to hide individual points. See [adaptive detail](gaussian-splats.md#adaptive-detail).

---

## LightNode

Directional, point, spot, or sun lights. PBR materials need a light or an IBL environment; `SceneView` adds a main light and a neutral environment by default.

### Signature

```kotlin
fun LightNode(
    type: LightManager.Type = LightManager.Type.DIRECTIONAL,
    intensity: Float? = null,
    direction: Direction? = null,
    position: Position = Position(0f),
    color: androidx.compose.ui.graphics.Color,
    apply: LightManager.Builder.() -> Unit = {},
    nodeApply: io.github.sceneview.node.LightNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

From 4.88, `LightNode(color = Color.Red)` adds a directional light of 50,000 lux, five times the default
`mainLightNode`, and takes its place. SceneView converts Compose
colors to linear RGB, ignores alpha and uses white for `Color.Unspecified`. The original overload
takes an explicit `type` and an optional linear `color: io.github.sceneview.math.Color? = null`.

### Examples

**Single directional key light (Studio uses three lights):**

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Chronograph watch lit by Studio lighting rig on Android](assets/images/nodes/light-node.webp){ width="560" height="456" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Lighting demo's Studio mode uses a key spot, point fill, and rim spot. This snippet sets up a single directional key light on the centered watch.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val watch = rememberModelInstance(
    modelLoader,
    "models/khronos_chronograph_watch.glb"
)
watch?.let {
    ModelNode(
        modelInstance = it,
        scaleToUnits = 1f,
        centerOrigin = Position()
    )
}

LightNode(
    type = LightManager.Type.DIRECTIONAL,
    intensity = 90_000f,
    direction = Direction(-0.4f, -1f, -0.4f),
    apply = { castShadows(true) }
)
```

</div>
</div>

**Spot light with shadow falloff:**

```kotlin
LightNode(
    type = LightManager.Type.SPOT,
    position = Position(0f, 3f, 0f),
    direction = Direction(0f, -1f, 0f),
    apply = {
        intensity(50_000f)         // lumens for point/spot
        color(1f, 0.95f, 0.9f)
        falloff(10f)
        spotLightCone(0.1f, 0.5f)
        castShadows(true)
    }
)
```

### Gotchas

- **`apply` is a named parameter, NOT a trailing lambda.** `LightNode { … }` will not compile — the trailing lambda is `content` (child nodes), not `apply`.
- **Intensity units differ by type:** `DIRECTIONAL` / `SUN` are lux, `POINT` / `SPOT` are lumens (`LightManager.Builder.intensityCandela` takes candela). A 100 000 lux sun is correct daylight.
- **`direction` only matters for directional-style lights.** Ignored by `POINT`.
- **A `POINT` or `SPOT` light reaches 1 m** unless `apply` sets `falloff(meters)`: from farther away it lights nothing.
- **One directional light at a time.** Filament lights a scene with its strongest `DIRECTIONAL` or `SUN` light and ignores the others. The default `mainLightNode` is one, at 10,000 lux: a stronger `LightNode` takes its place, a weaker one does nothing. Add `POINT` or `SPOT` lights for a fill or a rim.
- **No visible light = black PBR models.** Either add a `LightNode`, an indirect `Environment`, or switch your material to `createUnlitColorInstance(...)`.

---

## SecondaryCamera (formerly CameraNode)

Secondary cameras inside the scene (e.g. a camera entity attached to a moving node). The main camera is configured at `SceneView` level via `rememberCameraNode`. The composable takes only `apply` and `content`: set the transform and the projection inside `apply`. `CameraNode(apply, content)` still compiles but is deprecated in favor of `SecondaryCamera` — it never becomes the active rendering camera.

<p class="sv-no-preview-note">No standalone preview capture: <code>SecondaryCamera</code> adds a Filament camera entity inside one scene graph without creating a separate window or PiP surface (the app’s PiP demo uses two <code>SceneView</code> instances with <code>rememberCameraNode</code>).</p>

```kotlin
import com.google.android.filament.Camera

SecondaryCamera(
    apply = {
        position = Position(0f, 2f, 0f)
        rotation = Rotation(x = -90f)
        // Filament perspective projection: vertical FOV in degrees, aspect, near, far
        setProjection(
            fovInDegrees = 60.0,
            aspect = 16.0 / 9.0,
            near = 0.05,
            far = 100.0,
            direction = Camera.Fov.VERTICAL
        )
    }
)
```

---

## ViewNode

From 4.87, a Compose button works directly in `SceneView` or `ARSceneView`. It inherits
the surrounding Material theme, custom composition locals, density and layout direction,
including changes. It faces the camera and ignores scene lighting.

```kotlin
var golden by remember { mutableStateOf(false) }
SceneView {
    ViewNode {
        Button(onClick = { golden = !golden }) { Text(if (golden) "Use blue" else "Use gold") }
    }
}
```

[Use the button to change a sphere's finish](recipes/two-d-in-three-d.md).

At the `ARSceneView` root, a panel without `position` appears one meter in front of the camera
on the panel's first tracked frame and stays at that world position. If tracking pauses, the panel
hides until tracking resumes. If the panel leaves composition and returns, or a new AR session
starts, it uses the new camera pose. An explicit `position` sets all three world coordinates.

With the **front camera**, pass a `position`. ARCore never reports that camera as tracked, so a root
panel without one stays hidden. The camera sits at the origin: `Position(z = -1f)` is one meter in
front of it. The image is mirrored, so add `invertFrontFaceWinding = true` to keep text readable.

A nested panel starts at its parent's origin. Put it under a tracked anchor to keep the button
in the room. Call this inside the `ARSceneView` whose session created the anchor.

```kotlin
@Composable
fun ARSceneScope.SelectInAR(anchor: com.google.ar.core.Anchor, onSelect: () -> Unit) {
    AnchorNode(anchor = anchor) {
        ViewNode(position = Position(y = 0.12f)) {
            Button(onClick = onSelect) { Text("Select") }
        }
    }
}
```

### Signature

```kotlin
fun ViewNode(
    position: Position? = null, // local origin except at the AR root
    rotation: Rotation? = null,
    scale: Scale = Scale(1f),
    isVisible: Boolean = true,
    unlit: Boolean = true,
    invertFrontFaceWinding: Boolean = false,
    cameraPositionProvider: () -> Position = { … }, // scene camera
    apply: ViewNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null,
    viewContent: @Composable () -> Unit
)
```

Read once by `ViewNode`: `unlit`, `invertFrontFaceWinding`.

The trailing lambda is the UI. Use `content = { … }` for optional 3D children.
At scale 1, `SceneView` uses **250 dp per meter**. In `ARSceneView`, both root and anchored
panels use **600 dp per meter**. A 300 dp card in AR is 50 cm wide at any display density,
or 25 cm at `Scale(0.5f)`. Each panel wraps its own content. Give
expanding layouts a width such as `Modifier.width(160.dp)` because `fillMaxWidth()`
can take the entire display width. Set `unlit = false` for a surface that reacts to lights.
To use a fixed number of pixels per meter across density changes, set `apply = { pxPerUnits = 500f }`.

### Facing the camera

By default the front faces the active camera and the top stays toward world +Y.
Pass `rotation = Rotation(y = 30f)` for a fixed orientation, or `Rotation(x = 0f)`
to face straight down the local +Z axis. A fixed rotation takes precedence over any
`cameraPositionProvider`. Set `rotation = null` to follow the camera or your custom target again.

For an upright sign that only turns around the vertical axis, report the camera at the
height of the card.

```kotlin
val engine = rememberEngine()
val cameraNode = rememberCameraNode(engine)
SceneView(engine = engine, cameraNode = cameraNode) {
    ViewNode(
        position = Position(y = 0.4f),
        scale = Scale(0.35f),
        cameraPositionProvider = { cameraNode.worldPosition.copy(y = 0.4f) },
    ) { Card(Modifier.size(300.dp, 156.dp)) { Text("Visor") } }
}
```

A card beside the model faces the eye at an angle to the screen. To keep it rectangular,
report a point far behind the camera with
`{ cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }`.

### Example

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Interactive Live Compose in 3D card rendered with ViewNode in light theme](assets/images/nodes/view-node-light.webp){ .sv-theme-light width="560" height="420" loading="lazy" decoding="async" }
![Interactive Live Compose in 3D card rendered with ViewNode in dark theme](assets/images/nodes/view-node-dark.webp){ .sv-theme-dark width="560" height="420" loading="lazy" decoding="async" }

<p class="sv-shot-cap">The button and tap count are Compose content on a 3D plane.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
var tapCount by remember { mutableStateOf(0) }

SceneView {
    ViewNode {
        Card {
            Column(Modifier.padding(12.dp)) {
                Text("Tapped $tapCount times")
                Button(onClick = { tapCount++ }) {
                    Text("Tap me")
                }
            }
        }
    }
}
```

</div>
</div>

### Gotchas

- **The first panel opens a shared window.** It stays attached until the scene pauses or leaves,
  even when you replace the only panel.
  Each panel still owns a `SurfaceTexture`, a `FrameLayout` and a `ComposeView`. To supply a manager
  with the new defaults, pass `viewNodeWindowManager = manager` once to either scene.
- **Passing a manager directly to a node is deprecated in 4.87.** It takes precedence over
  the scene manager. The node uses a separate composition, 250 pixels per meter, lighting and a
  fixed rotation by default. Panels sharing a legacy manager take the largest panel's size.
  Before 4.87 use `val manager = rememberViewNodeManager()` and `ViewNode(windowManager = manager)`.
- A `Popup` or `DropdownMenu` opens a separate Android window outside the panel.
- A `TextField` cannot open the soft keyboard.
- `LocalView` belongs to the hidden window. Capture the scene's view outside the panel if needed.
- **The UI receives touches.** The node maps the picking ray to a pixel on either face.
  A tap consumed by the UI stays there. A drag orbits the scene unless a widget claims it,
  for example to scroll a list. A Material `Surface` or `Card` consumes taps even with no
  clickable children. Pass `apply = { isTouchForwardingEnabled = false }` for scene-level picking.
- **One contact point is forwarded, not several.** The off-screen window keeps
  `FLAG_NOT_TOUCHABLE`, so Android never dispatches to it and the node forwards touches
  itself — from the scene's picking hit, which is a single ray per event. Taps, presses and
  one-finger scrolling are exact; a pinch or a two-finger drag inside the content is not,
  and the intermediate samples of a batched fast scroll are relocated with the event rather
  than re-picked one by one. Single-pointer widgets are the supported surface.

---

## CubeNode

A box with independent width × height × depth.

### Signature

```kotlin
fun CubeNode(
    size: Size = Cube.DEFAULT_SIZE,
    center: Position = Cube.DEFAULT_CENTER,
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    position: Position = Position(0f),
    rotation: Rotation = Rotation(0f),
    scale: Scale = Scale(1f),
    apply: io.github.sceneview.node.CubeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

### Example — resize from state

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Blue metallic box rendered on Android with CubeNode in light studio](assets/images/nodes/cube-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Blue metallic box rendered on Android with CubeNode in dark studio](assets/images/nodes/cube-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Blue metallic box rendered with <code>CubeNode</code> in the Built-in shapes studio.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
var height by remember { mutableFloatStateOf(0.55f) }
CubeNode(
    size = Size(x = 0.55f, y = height, z = 0.55f),
    color = Color(0xFF5C7AEA),
    rotation = Rotation(x = 20f, y = 30f)
)
```

</div>
</div>

Changing `height` triggers `updateGeometry()` — the mesh is rebuilt in-place, no allocation churn in the scene graph.

### Gotchas

- The **geometry rebuild** (on `size` / `center` changes) runs on the main thread. Smooth at 60 FPS for small cubes; don't drive it from a physics loop for hundreds of nodes.
- Each `color` belongs to one node. For hundreds of identical cubes, share a single `materialInstance`.

---

## SphereNode

A smooth UV sphere centered on `center`.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Chrome sphere rendered on Android with SphereNode in light studio](assets/images/nodes/sphere-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Chrome sphere rendered on Android with SphereNode in dark studio](assets/images/nodes/sphere-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Chrome sphere reflecting the studio environment.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
SphereNode(
    radius = 0.35f,
    color = Color.LightGray, metallic = 1f, roughness = 0.1f
)
```

</div>
</div>

### Signature {#spherenode-signature}

```kotlin
fun SphereNode(
    radius: Float = Sphere.DEFAULT_RADIUS,
    center: Position = Sphere.DEFAULT_CENTER,
    stacks: Int = 0, // automatic
    slices: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    // …transform params…
)
```

From 4.88, Android Compose adjusts spheres, cylinders, cones and tori to their projected
radius. Leave the counts at zero for 24 to 96 sides, with half as many latitude bands
on spheres. The tube of a torus adapts separately. Mesh changes are spread across frames
and spheres and tori share a vertex budget. Supply any count to lock the mesh, for example
`stacks = 8, slices = 8` or `sideCount = 6`. A missing second count then uses the
geometry builder's default. Imperative builders keep their fixed counts.

---

## CylinderNode

A cylinder along the Y axis with top and bottom caps.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Brushed steel cylinder rendered on Android with CylinderNode in light studio](assets/images/nodes/cylinder-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Brushed steel cylinder rendered on Android with CylinderNode in dark studio](assets/images/nodes/cylinder-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Cylinder tilted so its top cap catches the light.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
CylinderNode(
    radius = 0.25f,
    height = 0.65f,
    rotation = Rotation(x = 20f, y = 30f),
    color = Color.Gray, metallic = 0.6f, roughness = 0.35f
)
```

</div>
</div>

### Signature {#cylindernode-signature}

```kotlin
fun CylinderNode(
    radius: Float = Cylinder.DEFAULT_RADIUS, // 1.0f
    height: Float = Cylinder.DEFAULT_HEIGHT, // 2.0f
    center: Position = Cylinder.DEFAULT_CENTER,
    sideCount: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    // …transform params…
)
```

---

## ConeNode

A cone pointing upward along the Y axis with a circular base cap. Useful for arrows, pointers, or trees.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Smooth metallic cone rendered on Android with ConeNode in light studio](assets/images/nodes/cone-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Smooth metallic cone rendered on Android with ConeNode in dark studio](assets/images/nodes/cone-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Smooth cone tilted forward with <code>ConeNode</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
ConeNode(
    radius = 0.35f,
    height = 0.7f,
    rotation = Rotation(x = 20f, y = 30f),
    color = Color(0xFFEAECEF), roughness = 0.45f
)
```

</div>
</div>

### Signature {#conenode-signature}

```kotlin
fun ConeNode(
    radius: Float = 1.0f,                 // base radius
    height: Float = 2.0f,
    center: Position = Position(0f),
    sideCount: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    // …transform params…
)
```

---

## TorusNode

A ring (donut) lying in the XZ plane around `center`. Tilt `rotation = Rotation(x = 65f, y = 30f)` to stand it up so the hole faces the viewer.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Gold ring rendered on Android with TorusNode in light studio](assets/images/nodes/torus-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Gold ring rendered on Android with TorusNode in dark studio](assets/images/nodes/torus-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Gold ring tilted with <code>Rotation(x = 65f, y = 30f)</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
TorusNode(
    majorRadius = 0.3f,
    minorRadius = 0.1f,
    rotation = Rotation(x = 65f, y = 30f),
    color = Color(0xFFD4AF37), metallic = 1f, roughness = 0.15f
)
```

</div>
</div>

### Signature {#torusnode-signature}

```kotlin
fun TorusNode(
    majorRadius: Float = 1.0f,             // center-to-tube distance
    minorRadius: Float = 0.3f,             // tube thickness
    center: Position = Position(0f),
    majorSegments: Int = 0, // automatic
    minorSegments: Int = 0, // automatic
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    // …transform params…
)
```

---

## CapsuleNode

A cylinder with hemispherical caps — the canonical physics collision shape. Total height = `height + 2 * radius`.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Copper pill capsule rendered on Android with CapsuleNode in light studio](assets/images/nodes/capsule-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Copper pill capsule rendered on Android with CapsuleNode in dark studio](assets/images/nodes/capsule-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Copper pill built with <code>CapsuleNode</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
CapsuleNode(
    radius = 0.18f,
    height = 0.35f,
    rotation = Rotation(x = 20f, y = 30f),
    color = Color(0xFFD29378), metallic = 0.85f, roughness = 0.25f
)
```

</div>
</div>

### Signature {#capsulenode-signature}

```kotlin
fun CapsuleNode(
    radius: Float = 0.5f,                 // hemisphere + tube radius
    height: Float = 2.0f,                 // cylinder section only
    center: Position = Position(0f),
    capStacks: Int = 8,                    // hemisphere subdivision
    sideSlices: Int = 24,                  // circumference resolution
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    // …transform params…
)
```

---

## PlaneNode

A flat quad. Useful as a floor, wall, backdrop, or surface panel.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Violet tilted quad rendered on Android with PlaneNode in light studio](assets/images/nodes/plane-node-light.webp){ .sv-theme-light width="360" height="270" loading="lazy" decoding="async" }
![Violet tilted quad rendered on Android with PlaneNode in dark studio](assets/images/nodes/plane-node-dark.webp){ .sv-theme-dark width="360" height="270" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Flat XY quad facing +Z with <code>size.z = 0f</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
PlaneNode(
    size = Size(x = 0.6f, y = 0.6f, z = 0f),
    normal = Direction(z = 1f),
    rotation = Rotation(x = 20f, y = 30f),
    color = Color(0xFF7E57C2)
)
```

</div>
</div>

### Signature {#planenode-signature}

```kotlin
fun PlaneNode(
    size: Size = Size(x = 1f, y = 1f),
    center: Position = Position(0f),
    normal: Direction = Direction(y = 1f), // for the lighting: it does not turn the quad
    uvScale: UvScale = UvScale(1.0f),
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    // …transform params…
)
```

`PlaneNode` reads `uvScale` only at creation.

`size` orients the quad:

- `Size(x = 5f, z = 5f)` lies flat: a floor. The default `normal` is right.
- `Size(x = 5f, y = 3f)` stands upright: a wall. Add `normal = Direction(z = 1f)`, otherwise it is lit like a floor.
- `Size(1f)` sets the three axes and gives a quad tilted by 45 degrees.

---

## ShadowGround

**From SceneView 4.83.0.** Experimental, for `SceneView`; in `ARSceneView`, use `ShadowReceiverPlane(plane = plane)`. A horizontal surface that darkens the scene only where a model casts a
directional-light shadow. From 4.88, it fits the visible shadow casters in its group,
follows their lowest point and fades to transparent at its edges. It does not intercept touches.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![White sphere casting a directional shadow onto an invisible ShadowGround plane in Android SceneView](assets/images/nodes/shadow-ground.webp){ width="256" height="256" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Directional shadow cast onto <code>ShadowGround</code> (Nightly render test).</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
SceneView(stage = SceneStage(groundShadow = false)) {
    SphereNode(radius = 0.5f, color = Color.White)
    ShadowGround()
}
```

</div>
</div>

Use `position = Position(0f)` to keep the floor still under a jumping object.
A fixed `size = Size(10f, 0f, 10f)` skips fitting and defaults to the origin.
Adjust `shadowIntensity` between 0 and 1 (default 0.6). For grazing light, choose a
larger size to keep a long shadow fully visible.

With a JPEG, PNG or WebP panorama loaded by
`rememberEnvironment(environmentLoader, url)` (v4.84+; `rememberEquirectEnvironment` in 4.83), SceneView automatically
uses the estimated directional light when the image contains a concentrated source,
or a weak overhead light for soft shadows otherwise. The photo must be a full 2:1 panorama;
its light is an estimate, never lower than 15° above the horizon. The ground is excluded from automatic framing.
The surface also works with HDR environments and your own shadow-casting light.

---

## ContactShadow

Procedural soft contact shadow under floor, table, or wall-mounted objects. Unlike `ShadowGround`, `ContactShadow` needs **no directional shadow map**, so it works under indoor ceiling light, dark backdrops, or against vertical walls.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Ceramic vase with floor ContactShadow next to unshadowed twin in light mode](assets/images/nodes/contact-shadow-floor-light.webp){ .sv-theme-light width="540" height="480" loading="lazy" decoding="async" }
![Ceramic vase with floor ContactShadow next to unshadowed twin in dark mode](assets/images/nodes/contact-shadow-floor-dark.webp){ .sv-theme-dark width="540" height="480" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Left vase uses <code>ContactShadow(context = ContactShadowContext.Floor)</code>; the demo places an unshadowed twin on the right for comparison.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val vase = rememberModelInstance(
    modelLoader,
    "models/polyhaven_antique_ceramic_vase.glb"
)

vase?.let {
    ModelNode(
        modelInstance = it,
        scaleToUnits = 0.44f,
        centerOrigin = Position(y = -1f)
    )
}
ContactShadow(
    size = Size(1f, 0f, 1f),
    context = ContactShadowContext.Floor
)
```

</div>
</div>

For a **wall-mounted** object (such as a clock or TV), set `context = ContactShadowContext.Wall`, build a vertical quad with `size = Size(x, y, 0f)`, and match `normal = Direction(z = 1f)`:

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Wall clock with soft wall ContactShadow next to unshadowed clock in light mode](assets/images/nodes/contact-shadow-wall-light.webp){ .sv-theme-light width="600" height="433" loading="lazy" decoding="async" }
![Wall clock with soft wall ContactShadow next to unshadowed clock in dark mode](assets/images/nodes/contact-shadow-wall-dark.webp){ .sv-theme-dark width="600" height="433" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Left clock uses <code>ContactShadow(context = ContactShadowContext.Wall)</code>; the demo adds an unshadowed clock on the right.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
ContactShadow(
    size = Size(1.2f, 1.0f, 0f),
    context = ContactShadowContext.Wall,
    normal = Direction(z = 1f)
)
```

</div>
</div>

### Signature {#contactshadow-signature}

```kotlin
fun ContactShadow(
    size: Size = ContactShadowNode.DEFAULT_SIZE,
    context: ContactShadowContext = ContactShadowContext.Floor,
    normal: Direction = Direction(y = 1.0f),
    intensity: Float = context.intensity,
    footprint: ContactShadowFootprint? = null,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: io.github.sceneview.node.ContactShadowNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

- Pass `size = Size(2.44f, 0f, 1.18f)` and `footprint = ContactShadowFootprint(halfU = 1.1f, halfV = 0.47f, fade = 0.12f)` for rectangular furniture instead of the default ellipse — make `size` at least `2 × (halfExtent + fade)` on each axis so the fade is not clipped at the quad border.
- **Note:** `size` and `normal` are baked into the mesh (`remember(engine, materialLoader, size, normal)`): changing them recreates the node. Animate `intensity` or `footprint` instead.

## TubeNode

A visible laser beam, glowing ray, route, or drawing with a real 3D width: a tube of `radius` meters swept along `points` (at least 2). Use `createUnlitColorInstance(...)` for a bright emissive beam or laser ray.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Closed 3D spline and dashed track drawn with TubeNode in light studio](assets/images/nodes/tube-node-light.webp){ .sv-theme-light width="640" height="480" loading="lazy" decoding="async" }
![Closed 3D spline and dashed track drawn with TubeNode in dark studio](assets/images/nodes/tube-node-dark.webp){ .sv-theme-dark width="640" height="480" loading="lazy" decoding="async" }

<p class="sv-shot-cap">The Lines &amp; curves demo draws a sampled spline, dashed ground track, moving marker, and control spheres. This snippet draws a closed triangular <code>TubeNode</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
TubeNode(
    points = listOf(
        Position(-0.8f, 0.2f, 0f),
        Position(0f, 0.9f, -0.4f),
        Position(0.8f, 0.2f, 0f)
    ),
    radius = 0.02f,
    closed = true,
    color = Color(0xFF1E5AE8)
)
```

</div>
</div>

`closed = true` joins the last point back to the first. `capacity` reserves vertex and index buffers (`0`, the default, allocates to fit `points`; any positive value reserves at least that many points and doubles when exceeded without shrinking).

---

## LineNode

A single segment between two 3D points, one device pixel wide: almost invisible on a phone. Use it for debugging, and [TubeNode](#tubenode) for a laser beam, ray, or line the user must see.

<p class="sv-no-preview-note">No preview capture: <code>PrimitiveType.LINES</code> draws 1 device pixel (~0.4 dp) and disappears on HiDPI screens; see <a href="#tubenode">TubeNode</a> for visible beams and strokes.</p>

```kotlin
LineNode(
    start = Position(0f, 0f, 0f),
    end   = Position(1f, 0f, 0f),
    color = Color.Red
)
```

`color` is unlit because a line has no surface normals.

---

## PathNode

A polyline through a list of points (at least 2), one device pixel wide like `LineNode`: for debugging. Open by default (`closed = false`); pass `closed = true` to connect the last point back to the first.

<p class="sv-no-preview-note">No preview capture: like <code>LineNode</code>, 1-pixel debug polylines have no phone preview; use <a href="#tubenode">TubeNode</a> for visible paths.</p>

```kotlin
PathNode(
    points = listOf(
        Position(0f, 0f, 0f),
        Position(1f, 0f, 0f),
        Position(1f, 1f, 0f),
        Position(0f, 1f, 0f),
    ),
    color = Color.Red
)
```

---

## GeometryNode

Draw your own shape inside `SceneView { }` or `ARSceneView { }` on Android from 4.86. The `color` overload requires 4.88.
Both `rememberGeometry` and `GeometryNode` are in scope. Import `io.github.sceneview.geometries.Geometry`
for `Geometry.Vertex`. Give three counterclockwise indices per triangle.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Cobalt torus knot in the Android Custom geometry demo](assets/images/nodes/mesh-node.webp){ width="540" height="490" loading="lazy" decoding="async" }

<p class="sv-shot-cap">The Custom geometry demo builds this knot from 2,197 vertices. Start with three for a triangle.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val myShape = rememberGeometry(
    vertices = listOf(
        Geometry.Vertex(Position(-0.5f, -0.5f, 0f)),
        Geometry.Vertex(Position(0.5f, -0.5f, 0f)),
        Geometry.Vertex(Position(0f, 0.5f, 0f))
    ),
    indices = listOf(0, 1, 2)
)
GeometryNode(geometry = myShape, color = Color(0xFF1565C0))
```

</div>
</div>

Pass new lists as the shape changes. `rememberGeometry` updates both together, reusing the
buffers when the counts and vertex attributes match. For a wireframe, pass pairs of indices
and `primitiveType = RenderableManager.PrimitiveType.LINES`.

You can also pass a `Geometry` built with `Geometry.Builder`. All its submeshes use the same
material. The node keeps its children and gesture edits when you replace the geometry or
material. Use `position`, `rotation`, `scale` and `apply = { isEditable = true }` as on `CubeNode`.

The last node using a geometry releases its buffers. A `rememberGeometry` call keeps them alive
even while the node is hidden by an `if`. With `color`, adding vertex normals enables lighting.
Removing the normals restores flat color, even when you update the same geometry.

---

## MeshNode

Use `MeshNode` when you already own Filament vertex and index buffers. Pass `boundingBox` when
known. Without it, Filament disables culling and shadows. Release the buffers after the mesh
leaves the scene. If you use `DisposableEffect` for cleanup, declare it **before** `MeshNode`.

For a mesh that changes size or topology, [GeometryNode](#geometrynode) follows buffer
replacements and updates the bounds for picking. For imported glTF files, use
[ModelNode](#modelnode) with `rememberModelInstance`.

---

## ShapeNode

Triangulated 2D polygon (`polygonPath`) in 3D space — stars, shields, floor outlines, or silhouettes with optional cutouts (`polygonHoles`).

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Five-point yellow star filled by ShapeNode in Android SceneView](assets/images/nodes/shape-node.webp){ width="256" height="256" loading="lazy" decoding="async" }

<p class="sv-shot-cap">5-point star triangulated in the local XY plane, facing +Z, from <code>polygonPath</code> with <code>ShapeNode</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
val points = remember {
    List(10) { i ->
        val angle = (i * 36f - 90f) * (kotlin.math.PI.toFloat() / 180f)
        val r = if (i % 2 == 0) 0.5f else 0.2f
        Position2(kotlin.math.cos(angle) * r, kotlin.math.sin(angle) * r)
    }
}

ShapeNode(
    polygonPath = points,
    color = Color.Yellow
)
```

</div>
</div>

A Compose `color` paints the polygon without changing its vertices.
For vertex data, migrate `ShapeNode(color = data, materialInstance = paint)` to
`ShapeNode(vertexColor = data, materialInstance = paint)`. The custom material must read vertex colors.

### Signature {#shapenode-signature}

```kotlin
fun ShapeNode(
    polygonPath: List<Position2> = listOf(),
    polygonHoles: List<Int> = listOf(),
    delaunayPoints: List<Position2> = listOf(),
    normal: Direction = io.github.sceneview.geometries.Shape.DEFAULT_NORMAL,
    uvScale: UvScale = UvScale(1.0f),
    color: androidx.compose.ui.graphics.Color = Color.Unspecified,
    metallic: Float = 0f, roughness: Float = 0.4f,
    position: Position = Position(x = 0f),
    rotation: Rotation = Rotation(x = 0f),
    scale: Scale = Scale(1f),
    apply: io.github.sceneview.node.ShapeNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

---

## TextNode

A one-line text label. The text is drawn with Android `Canvas` into a bitmap — centered, on a
rounded background — and shown on a flat quad that can turn toward the camera.

### Signature

```kotlin
fun TextNode(
    text: String,
    color: androidx.compose.ui.graphics.Color = Color.White,
    height: Float = 0.1f,
    maxWidth: Float? = null,
    backgroundColor: androidx.compose.ui.graphics.Color = Color(0xCC000000),
    typeface: android.graphics.Typeface = android.graphics.Typeface.DEFAULT_BOLD,
    position: Position = Position(x = 0f),
    rotation: Rotation? = null,
    scale: Scale = Scale(1f),
    cameraPositionProvider: (() -> Position)? = { … }, // scene camera
    apply: TextNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

From Android 4.88, `TextNode("Hello")` faces the scene camera. The label is `height` meters
tall including padding. Its width follows the measured single line, including changes to the
text or typeface. An optional `maxWidth` shrinks both dimensions to fit. Colors use
`androidx.compose.ui.graphics.Color`. Use `backgroundColor = Color.Transparent` for letters alone.
A fixed local `rotation` overrides the camera. Use `Rotation(0f)` for a wall or
`Rotation(x = -90f)` for a tabletop.

### Example

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![TextNode rendering Hello 3D pill label on Android](assets/images/nodes/text-node.webp){ width="256" height="256" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Rounded canvas label rendered with <code>TextNode</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
SceneView {
    TextNode("Hello")
    TextNode(
        "Entrance",
        color = Color.White,
        height = 0.08f,
        position = Position(y = -0.3f),
        rotation = Rotation(x = -90f)
    )
}
```

</div>
</div>

### Gotchas

- `cameraPositionProvider = null` keeps the label aligned with its parent. A custom provider can
  keep an off-center label parallel to the screen. See [camera facing](#what-facing-the-camera-means).
- The bitmap is measured once per string and typeface. A change of texture resolution recreates
  the node and runs `apply` again. Moving the label or changing its height reuses the texture.

For multi-line or styled text, prefer [ViewNode](#viewnode) with a `Text()` inside — it supports typography, rich formatting, layout.

---

## ImageNode

A textured quad. Three overloads exist — `bitmap: Bitmap`, `imageFileLocation: String` (path under `src/main/assets/`), or `@DrawableRes imageResId: Int`. None loads from a URL: decode remote images into a `Bitmap` yourself.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Framed ImageNode displaying built-in shapes preview in light theme](assets/images/nodes/image-panel-light.webp){ .sv-theme-light width="400" height="370" loading="lazy" decoding="async" }
![Framed ImageNode displaying built-in shapes preview in dark theme](assets/images/nodes/image-panel-dark.webp){ .sv-theme-dark width="400" height="370" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Flat photo quad via <code>ImageNode</code> (shown inside a <code>CubeNode</code> frame and captioned in the 2D-in-3D demo).</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
ImageNode(
    imageFileLocation = "images/poster.png",
    size = Size(x = 1f, y = 0.85f),
    position = Position(0f, 1f, -2f)
)
```

</div>
</div>

---

## VideoNode

Plays a video onto a 3D quad. Supports optional chroma keying (green-screen removal).

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![VideoNode playing video onto a framed 3D panel in light theme](assets/images/nodes/video-node-light.webp){ .sv-theme-light width="420" height="370" loading="lazy" decoding="async" }
![VideoNode playing video onto a framed 3D panel in dark theme](assets/images/nodes/video-node-dark.webp){ .sv-theme-dark width="420" height="370" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Streamed video via <code>VideoNode</code> (framed in the 2D-in-3D demo).</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
var isPlaying by remember { mutableStateOf(true) }
var videoError by remember { mutableStateOf<Exception?>(null) }

VideoNode(
    videoPath = "videos/promo.mp4",
    autoPlay = isPlaying,
    size = Size(x = 1.6f, y = 0.9f),
    chromaKeyColor = android.graphics.Color.GREEN,
    position = Position(0f, 1f, -2f),
    onError = { videoError = it }
)
```

</div>
</div>

`videoPath` accepts an asset-relative path (`"videos/promo.mp4"`) or a URI with a scheme (`https://…`, `file://…`, `content://…`, `android.resource://…`). `autoPlay` reacts to state once ready (`true` starts or resumes playback, `false` pauses it). `onError` runs once with the opening exception or a `MediaPlayerException` if playback fails.

The video is prepared off the main thread: the node appears once it is ready, and until then, or
if it fails, it emits nothing. To show a placeholder and a fallback, hold the player yourself —
`rememberMediaPlayer` returns where it stands:

```kotlin
when (val video = rememberMediaPlayer("videos/promo.mp4")) {
    is MediaPlayerState.Ready -> VideoNode(player = video.player, position = Position(0f, 1f, -2f))
    is MediaPlayerState.Failed -> ImageNode("images/unavailable.png", position = Position(0f, 1f, -2f))
    MediaPlayerState.Preparing -> ImageNode("images/loading.png", position = Position(0f, 1f, -2f))
}
```

The player is released when the location changes and when the call leaves the composition. Both
APIs are `@ExperimentalSceneViewApi`.

!!! warning "Never prepare a player inside `remember { }`"
    `MediaPlayer.create(…)` and `MediaPlayer.prepare()` parse the file on the calling thread: in
    `remember { }` that is the main thread, during composition. `VideoNode(player = …)` takes a
    player you prepared with `prepareAsync()`.

---

## BillboardNode

A bitmap on a flat quad that turns toward the camera — an [ImageNode](#imagenode) that
re-orients itself every frame. It faces the camera only when given a `cameraPositionProvider`.
[TextNode](#textnode) is a `BillboardNode` whose bitmap is rendered from a string.

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Floating blue and gold diamond BillboardNode badge in light theme](assets/images/nodes/billboard-node-light.webp){ .sv-theme-light width="320" height="240" loading="lazy" decoding="async" }
![Floating blue and gold diamond BillboardNode badge in dark theme](assets/images/nodes/billboard-node-dark.webp){ .sv-theme-dark width="320" height="240" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Camera-facing sprite via <code>BillboardNode</code> (2D-in-3D demo).</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
@Composable
fun CameraFacingBadge(bitmap: android.graphics.Bitmap) {
    val engine = rememberEngine()
    val cameraNode = rememberCameraNode(engine)

    SceneView(engine = engine, cameraNode = cameraNode) {
        BillboardNode(
            bitmap = bitmap,
            widthMeters = 0.4f,
            heightMeters = 0.4f,
            position = Position(0f, 2f, 0f),
            cameraPositionProvider = {
                cameraNode.worldPosition
            }
        )
    }
}
```

</div>
</div>

### What "facing the camera" means

[ViewNode](#viewnode) and [TextNode](#textnode) use the active camera or your `cameraPositionProvider` when `rotation` is null.
An explicit rotation fixes the panel. On `BillboardNode` and the deprecated
`ViewNode(windowManager = …)`, the provider defaults to `null` and takes precedence over rotation
when set.

- **A full look-at.** The front of the quad points at the position you return and its top edge
  stays toward world `+Y`: it yaws and pitches, and never rolls.
- **Yaw only**, for an upright sign: report the camera leveled with the node,
  `{ cameraNode.worldPosition.copy(y = signHeight) }`.
- **Parallel to the screen**, for a card off the view axis that must stay a rectangle (facing the
  eye shows it as a parallelogram, [#4396](https://github.com/sceneview/sceneview/pull/4396)):
  report a point straight behind the camera, far away next to the size of the scene,
  `{ cameraNode.worldPosition + cameraNode.worldQuaternion * Position(z = 100f) }`. Facing the eye suits a label near the view center that should turn
  toward the viewer.
- **It follows the camera, the node and its parent.** A label on a turntable keeps facing you.
- **It follows recomposition.** You can change the target as the scene changes.
  Clearing the node's `cameraPositionProvider` property directly leaves it as last turned.
- **While it is set, the node owns its orientation.** A `rotation` or `quaternion` written by
  hand is overwritten. Set the provider through the parameter, not inside `apply`.
- **It costs nothing while nothing moves**: a `FrameRatePolicy.OnDemand` scene still parks.

---

## ReflectionProbeNode

Overrides the scene's indirect light (IBL) with a baked `Environment` inside a spherical zone. With `radius = 0f` (the default) the probe is global and always active; otherwise it applies only while `cameraPosition` is within `radius` meters of `position`.

<p class="sv-no-preview-note">No standalone preview capture: the Lighting demo keeps its local-reflection probe switch off by default.</p>

When several zones hold the camera, the highest `priority` wins (on a tie, the probe added most recently). When none does, the scene goes back to its current environment, so a dark/light toggle made while a probe was active is honored. Environment changes never override an active probe.

In `ARSceneView`, a probe overrides the entire estimated IBL without blending. Estimates keep updating the fallback: leaving the zone restores the latest estimate, or the base environment before the first estimate (reset on environment change). Directional-light estimation continues independently. A light the app writes directly to `scene.indirectLight` is restored after a probe cycle, until a new environment or AR estimate supersedes it.

```kotlin
val engine = rememberEngine()
val scene = rememberScene(engine)
val environmentLoader = rememberEnvironmentLoader(engine)
val probeEnv = rememberHDREnvironment(environmentLoader, "environments/office.hdr")
    ?: rememberEnvironment(environmentLoader) // while the file loads, or if it is missing
val cameraNode = rememberCameraNode(engine)
var cameraPos by remember { mutableStateOf(Position()) }

SceneView(
    engine = engine,
    scene = scene,
    environmentLoader = environmentLoader,
    cameraNode = cameraNode,
    onFrame = { cameraPos = cameraNode.worldPosition }
) {
    ReflectionProbeNode(
        filamentScene = scene,          // the same Filament Scene passed to SceneView
        environment = probeEnv,
        position = Position(0f, 1f, 0f),
        radius = 3f,
        cameraPosition = cameraPos
    )
}
```

---

## PhysicsNode

Attaches gravity (`-9.8 m/s²`), velocity, and floor collision bounce to an existing `SphereNode` or `Node` without manual frame loops.

<p class="sv-no-preview-note">No standalone preview capture: the 3D rolling-balls tray demo uses its own board solver, while <code>PhysicsNode</code> runs in the AR depth-collider tab.</p>

```kotlin
var sphereNode by remember { mutableStateOf<io.github.sceneview.node.SphereNode?>(null) }

SphereNode(
    radius = 0.15f,
    color = Color.Red,
    position = Position(0f, 2.5f, -2f),
    apply = { sphereNode = this }
)
sphereNode?.let { target ->
    PhysicsNode(node = target, restitution = 0.7f, floorY = 0f, radius = 0.15f)
}
```

### Signature {#physicsnode-signature}

```kotlin
fun PhysicsNode(
    node: io.github.sceneview.node.Node,
    restitution: Float = 0.6f,
    linearVelocity: Position = Position(0f, 0f, 0f),
    floorY: Float = 0f,
    radius: Float = 0f
)
```

Read once by `PhysicsNode`: `restitution`, `linearVelocity`, `floorY`, `radius`.

- For AR depth-mesh floor collisions (`floorProvider = depthCollider`) or dynamic `gravity` tilt, call `io.github.sceneview.node.PhysicsNode(...)` directly.

---

## AnchorNode

Follows a fixed ARCore `Anchor`. Once placed, the node stays pinned to that real-world spot across frames, plane updates, and loop closures.

### Example — tap a plane to drop a model

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Brown leather armchair anchored to a tiled floor in Android AR](assets/images/guides/chair-ar-floor.webp){ width="600" height="820" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Real-scale armchair pinned to a floor spot with <code>AnchorNode</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
// Android 4.88
val anchors = remember { mutableStateListOf<Anchor>() }
ARSceneView(
    modifier = Modifier.fillMaxSize(),
    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
    onSessionFailure = { anchors.clear() },
    onTap = { hit -> hit.createAnchorOrNull()?.let { anchors.add(it) } },
) {
    anchors.forEach { anchor ->
        key(anchor) {
            AnchorNode(anchor) {
                rememberModelInstance(modelLoader, "models/chair.glb")?.let {
                    ModelNode(modelInstance = it, centerOrigin = Position(y = -1f))
                }
            }
        }
    }
}
```

</div>
</div>

### Recomposition & AR state — the correct pattern

AR composables are driven by `Frame` updates that fire **60 times per second**. Dumping that into `mutableStateOf` naively would recompose the whole scene 60 times/s.

**Rules:**

1. **Store anchors / trackables in a `mutableStateListOf<Anchor>` or a `MutableState<Set<Anchor>>`,** not individual fields. Append only when a new anchor is created (tap event), not every frame.
2. **Let `AnchorNode.updateAnchorPose = true` (the default)** handle per-frame pose updates — the transform flows through Filament's `TransformManager` without triggering Compose recomposition.
3. **Avoid reading `frame.trackables` inside a composable body.** Read them inside `onSessionUpdated` or `onFrame` callbacks and only update state when something genuinely changes.

```kotlin
// ✅ Good — only appends, rare recompositions
var anchors by remember { mutableStateOf(listOf<Anchor>()) }

// ❌ Bad — once the composition reads it, it recomposes on every frame
var frame by remember { mutableStateOf<Frame?>(null) }
ARSceneView(onSessionUpdated = { _, updatedFrame -> frame = updatedFrame })
```

---

## AR PlaneNode

Attaches child nodes at the center of each detected ARCore `Plane` (floors, tables, walls) and automatically hides them if the plane stops tracking or is merged (`subsumedBy`).

<div class="sv-node-demo" markdown="1">
<div class="sv-node-demo__media" markdown="1">

![Two blue marker cubes riding detected floor and desk planes via AR PlaneNode](assets/images/nodes/ar-plane-node.webp){ width="540" height="450" loading="lazy" decoding="async" }

<p class="sv-shot-cap">Markers tracking live horizontal planes with <code>PlaneNode(plane)</code>.</p>

</div>
<div class="sv-node-demo__code" markdown="1">

```kotlin
var arSession by remember { mutableStateOf<Session?>(null) }

ARSceneView(onSessionCreated = { arSession = it }) {
    val planes by rememberDetectedPlanes(session = arSession)
    planes.forEach { plane ->
        PlaneNode(plane = plane) {
            CubeNode(
                size = Size(0.08f, 0.08f, 0.08f),
                color = Color(0xFF1565C0)
            )
        }
    }
}
```

</div>
</div>

### Signature {#ar-planenode-signature}

```kotlin
fun PlaneNode(
    plane: Plane,
    visibleTrackingStates: Set<TrackingState> = setOf(TrackingState.TRACKING),
    onTrackingStateChanged: ((TrackingState) -> Unit)? = null,
    onUpdated: ((Plane) -> Unit)? = null,
    apply: io.github.sceneview.ar.node.PlaneNode.() -> Unit = {},
    content: (@Composable NodeScope.() -> Unit)? = null
)
```

Read once by `PlaneNode`: `visibleTrackingStates`.

---

## PoseNode

Like `AnchorNode` but follows a raw `Pose` instead of an ARCore-persisted anchor. Cheaper (no anchor allocation), but the pose is **not drift-corrected** across loop closures.

<p class="sv-no-preview-note">No standalone preview capture: no demo renders <code>PoseNode</code> in isolation.</p>

```kotlin
var pose by remember { mutableStateOf<Pose?>(null) } // e.g. the hitPose of a HitResult

ARSceneView {
    pose?.let {
        PoseNode(pose = it, onPoseChanged = { newPose -> /* the pose changed */ }) {
            CubeNode(size = Float3(0.05f))
        }
    }
}
```

Use for ephemeral indicators (hit test cursor, preview) — upgrade to `AnchorNode` only when the user commits.

---

## HitResultNode

Raycasts each frame at the given view coordinates and moves to the intersection. Perfect for "placement cursors" in the center of the screen.

<p class="sv-no-preview-note">No standalone preview capture: the Measure demo drives <code>frame.hitTest</code> manually rather than mounting <code>HitResultNode</code>.</p>

```kotlin
BoxWithConstraints(Modifier.fillMaxSize()) {
    val centerX = constraints.maxWidth / 2f // in pixels, like xPx and yPx
    val centerY = constraints.maxHeight / 2f

    ARSceneView(modifier = Modifier.fillMaxSize()) {
        HitResultNode(
            xPx = centerX,
            yPx = centerY,
            planeTypes = setOf(Plane.Type.HORIZONTAL_UPWARD_FACING),
            point = false,
            depthPoint = true
        ) {
            CubeNode(size = Float3(0.05f))
        }
    }
}
```

### Custom hit test

```kotlin
// Straight ahead of the camera, whatever the size of the view:
HitResultNode(
    hitTest = { frame ->
        val camera = frame.camera.pose
        val forward = camera.zAxis.map { -it }.toFloatArray() // it looks along -Z
        frame.hitTest(camera.translation, 0, forward, 0).firstOrNull {
            (it.trackable as? Plane)?.type == Plane.Type.HORIZONTAL_UPWARD_FACING
        }
    }
)
```

---

## AugmentedImageNode

Tracks a detected `AugmentedImage` from ARCore's image database.

<p class="sv-no-preview-note">No preview capture: the Nightly CI AR room replay has no registered poster target in frame.</p>

```kotlin
var detected by remember { mutableStateOf<List<AugmentedImage>>(emptyList()) }

ARSceneView(
    sessionConfiguration = { session, config ->
        config.augmentedImageDatabase = AugmentedImageDatabase(session).apply {
            // An android.graphics.Bitmap, and the printed width in meters when you know it.
            addImage("cover", bitmap, 0.2f)
        }
    },
    onSessionUpdated = { session, _ ->
        // All of them: frame.getUpdatedTrackables() has only those that changed in this frame.
        detected = session.getAllTrackables(AugmentedImage::class.java)
            .filter { it.trackingState == TrackingState.TRACKING }
    }
) {
    detected.forEach { image ->
        AugmentedImageNode(augmentedImage = image) {
            // One ModelInstance per node: two nodes on the same one draw a ghost.
            rememberModelInstance(modelLoader, "models/drone.glb")?.let {
                ModelNode(modelInstance = it, scaleToUnits = 0.3f)
            }
        }
    }
}
```

The node sits at the center of the image: +X to its right, +Z to its bottom, +Y out of it. To lay a video or a picture on it, pass `applyImageScale = true`, which stretches the content to the size of the image, and `VideoNode(videoPath = "videos/cover.mp4", size = Size(1f, 1f), rotation = Rotation(x = -90f))`. Leave `applyImageScale` off for a model: it would be squashed.

---

## AugmentedFaceNode

Front-camera face tracking for face-mesh effects such as masks and make-up. Renders the ARCore `AugmentedFace` mesh (vertices, normals, texture coordinates), updated every frame.

<p class="sv-no-preview-note">No preview capture: the CI emulator lacks a live physical front-facing face.</p>

```kotlin
var faces by remember { mutableStateOf<List<AugmentedFace>>(emptyList()) }
val faceMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(Color.White.copy(alpha = 0.5f))
}

ARSceneView(
    // Both are needed: without the camera config the session stays on the back camera.
    sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
    sessionCameraConfig = ::frontCameraConfig,
    augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
    onSessionUpdated = { session, _ ->
        faces = session.getAllTrackables(AugmentedFace::class.java)
            .filter { it.trackingState == TrackingState.TRACKING }
    }
) {
    faces.forEach { face ->
        AugmentedFaceNode(
            augmentedFace = face,
            meshMaterialInstance = faceMaterial, // optional; e.g. a textured overlay material
            computeTangents = true               // set false for an unlit material
        )
    }
}
```

Its `content` stays at the scene's origin. For glasses or a hat, keep `face.centerPose` from `onSessionUpdated` in a state and place a `Node` there: `Node(position = pose.position, rotation = pose.rotation) { … }`, with `import io.github.sceneview.ar.arcore.position` and `.rotation`. The origin is behind the nose, +Y goes up and +Z out of the nose, in meters.

---

## CloudAnchorNode

Hosts an anchor to the ARCore Cloud (returns a cloud anchor ID) or resolves a previously hosted one. Requires the ARCore API: with an API key, Google keeps an anchor 24 hours at most (`ttlDays = 1`); up to 365 days needs [keyless authorization](https://developers.google.com/ar/develop/authorization?platform=android). The composable always takes a local `anchor`; hosting is an explicit `host(session, ttlDays)` call, and `onHosted` receives the ID **and** the `CloudAnchorState`.

<p class="sv-no-preview-note">No preview capture: unkeyed CI emulator builds do not ship an <code>ARCORE_API_KEY</code>.</p>

```kotlin
import com.google.ar.core.Frame
import com.google.ar.core.Session

var arSession by remember { mutableStateOf<Session?>(null) }
val latestFrame = remember { arrayOfNulls<Frame>(1) }
var localAnchor by remember { mutableStateOf<Anchor?>(null) } // set it from a tap
var savedCloudId by remember { mutableStateOf<String?>(null) } // send it to the other devices
var hostStatus by remember { mutableStateOf<String?>(null) }
val cloudNode = remember {
    java.util.concurrent.atomic.AtomicReference<
        io.github.sceneview.ar.node.CloudAnchorNode?
    >(null)
}

// ARSceneView parameter — keeps the session and the latest frame:
//   onSessionUpdated = { session, frame -> arSession = session; latestFrame[0] = frame }

// Inside ARSceneView { } (ARSceneScope):
localAnchor?.let { anchor ->
    CloudAnchorNode(
        anchor = anchor,
        onHosted = { cloudAnchorId, state ->
            hostStatus = if (cloudAnchorId != null && !state.isError) {
                savedCloudId = cloudAnchorId
                "Anchor hosted"
            } else {
                "Hosting failed: $state"
            }
        },
        apply = { cloudNode.set(this) }
    )
}

// Regular Compose UI, outside ARSceneView (e.g. a Box overlay on top of it):
Button(onClick = {
    val session = arSession ?: return@Button
    val cameraPose = latestFrame[0]?.camera?.pose ?: return@Button
    if (session.estimateFeatureMapQualityForHosting(cameraPose) ==
        Session.FeatureMapQuality.INSUFFICIENT
    ) {
        hostStatus = "Move around to capture more of the scene"
    } else {
        hostStatus = "Hosting"
        cloudNode.get()?.host(session, ttlDays = 1)
    }
}) { Text("Host anchor") }
hostStatus?.let { Text(it) }
```

Do not start hosting while feature-map quality is `INSUFFICIENT`: tell the user to move around
instead. You do not need to track the returned `HostCloudAnchorFuture` yourself: `host()` cancels
the node's previous request, and the node cancels any in-flight request when it leaves composition.

Or on the resolving side — resolve the ID to an `Anchor` first, then declare the node:

```kotlin
val savedCloudId = "ua-1234" // the ID that the hosting device sent
var arSession by remember { mutableStateOf<Session?>(null) } // from onSessionCreated
var resolved by remember { mutableStateOf<Anchor?>(null) }
DisposableEffect(arSession, savedCloudId) {
    val future = arSession?.resolveCloudAnchorAsync(savedCloudId) { anchor, state ->
        if (!state.isError) resolved = anchor
    }
    onDispose { future?.cancel() }
}
// In the ARSceneView content:
resolved?.let { anchor ->
    CloudAnchorNode(anchor = anchor, cloudAnchorId = savedCloudId) { /* place content */ }
}
```

`CloudAnchorNode.resolve(engine, session, cloudAnchorId) { state, node -> }` is the imperative equivalent: it returns a `ResolveCloudAnchorFuture` and delivers a ready `CloudAnchorNode` (or `null` on error) to the callback.

---

## StreetscapeGeometryNode

Geospatial building and terrain meshes from ARCore's Streetscape Geometry API. Each detected building or terrain patch becomes a node with its real-world shape.

<p class="sv-no-preview-note">No preview capture: indoors CI replays have neither outdoor VPS coverage nor an ARCore Cloud API key.</p>

```kotlin
var geometries by remember { mutableStateOf<List<StreetscapeGeometry>>(emptyList()) }
val cityMaterial = remember(materialLoader) {
    materialLoader.createColorInstance(Color.Cyan.copy(alpha = 0.3f))
}

ARSceneView(
    geospatialMode = Config.GeospatialMode.ENABLED,
    streetscapeGeometryMode = Config.StreetscapeGeometryMode.ENABLED,
    onSessionUpdated = { session, _ ->
        geometries = session.getAllTrackables(StreetscapeGeometry::class.java)
            .filter { it.trackingState == TrackingState.TRACKING }
    }
) {
    geometries.forEach { geometry ->
        StreetscapeGeometryNode(
            streetscapeGeometry = geometry,
            meshMaterialInstance = cityMaterial
        )
    }
}
```

Requires VPS coverage, the location permission, and an ARCore Cloud API key.

---

## Nesting and coordinate spaces

**Every node transform is local.** When a node has a parent, its `position` / `rotation` / `scale` are expressed in the parent's local space, and the final world transform is computed by multiplying up the chain:

```
worldTransform(child) = worldTransform(parent) * localTransform(child)
```

### Example — a light bolted to a model

```kotlin
ModelNode(
    modelInstance = modelInstance,
    scaleToUnits = 1f,
    position = Position(0f, 0f, -2f)
) {
    // This light is a CHILD of the ship. Its position (0, 2, 0) is 2m ABOVE
    // the ship in the ship's LOCAL space — if the ship moves or rotates, the
    // light moves with it.
    LightNode(
        type = LightManager.Type.POINT,
        position = Position(0f, 2f, 0f),
        apply = { intensity(30_000f); color(1f, 0.8f, 0.5f); falloff(5f) }
    )
    // This label follows the ship too, and turns toward the camera.
    TextNode(
        text = "SS SceneView",
        position = Position(0f, 2.5f, 0f)
    )
}
```

### Coordinate conventions

- Y is up. X is right. **Z is toward the viewer** (right-handed, like OpenGL and Filament).
- Rotations are Euler angles in **degrees**.
- Distance units are **meters** — this matters for AR, where models must match real-world scale.

### Useful conversions

```kotlin
// Local ↔ world on any node
val worldPos = node.worldPosition
val worldRot = node.worldRotation
val worldTr  = node.worldTransform

// Moves the node to a specific world position, whatever the transform of its parent:
node.worldPosition = Position(5f, 0f, 0f)
```

---

## Reactive params

Every visual parameter that is **stored as state on the node impl** (position, rotation, scale, visibility, color, intensity, …) can be driven directly by Compose state, and none of these reallocate the node. Transform components (`position` / `rotation` / `scale`) on every node composable are pushed through **component-keyed `DisposableEffect`s** — applied only when the declared value changes (see [Recomposition model](#recomposition-model)) — while non-transform parameters flow through `SideEffect` (diffed for geometry/material, idempotent for text/bitmap props).

```kotlin
var glowing by remember { mutableStateOf(false) }

LightNode(
    type = LightManager.Type.POINT,
    intensity = if (glowing) 80_000f else 20_000f,
    position = Position(0f, 2f, 0f),
    apply = { falloff(5f) }
)

Button(onClick = { glowing = !glowing }) { Text("Toggle glow") }
```

Procedural geometry parameters also work from state. A radius, size or center change reuses
its buffers. Changing tessellation (`SphereNode(stacks, slices)`, `CylinderNode(sideCount)`,
`ConeNode(sideCount)`, `TorusNode(majorSegments, minorSegments)`,
`CapsuleNode(capStacks, sideSlices)`), growing `PathNode(points)` or `TubeNode(points)`,
or adding vertex colors to `ShapeNode` rebuilds buffers when their counts or attribute layout change.
The library rebinds every node sharing the geometry and updates primitive ranges and bounds.
Drive these parameters directly from state; no `key` or node recreation is needed.

**A few parameters are read once, when the node is created.** A later value is ignored without an
error, so a slider wired to one does nothing. The signatures name them: "Read once by `ModelNode`:
…" here for the main nodes, and in [`llms.txt`](https://sceneview.dev/llms-full.txt) for all of
them. To change one later, create the node again with `key`, or scale a parent to resize a model:

```kotlin
var size by remember { mutableFloatStateOf(1f) }

Node(scale = Scale(size)) {
    ModelNode(modelInstance = modelInstance, scaleToUnits = 1f) // scaleToUnits = size would not follow
}
```

---

## Auto-destroy

Nodes are destroyed automatically when they leave the composition tree. You never need to call `node.destroy()` yourself.

```kotlin
var showCube by remember { mutableStateOf(true) }

if (showCube) {
    CubeNode(size = Size(1f))  // when showCube → false, the cube is destroyed
}
```

Destruction releases:

- Filament entities and renderables
- Geometry buffers
- Node-owned materials, including shape colors and textures created by `ImageNode`, `VideoNode`, `TextNode`, `BillboardNode`, and `ViewNode`
- ViewNode: `SurfaceTexture`, `Surface`, `FrameLayout`

Material instances you created yourself via `materialLoader.create*` are destroyed with the `MaterialLoader` when the scene disposes.

---

## Imperative apply

Every node composable has an `apply` parameter — a lambda with the impl class as receiver, invoked **once** at construction. Use it for settings that don't have a top-level composable parameter.

```kotlin
ModelNode(
    modelInstance = modelInstance,
    animationName = "Idle",        // declarative: plays and loops one named animation
    apply = {
        // Direct access to io.github.sceneview.node.ModelNode members
        isShadowReceiver = true
        isShadowCaster = true
        // `animator` (Filament gltfio Animator) and playAnimation(...) are also available here
    }
)
```

For `LightNode`, `apply` is `LightManager.Builder.() -> Unit` — you configure the Filament light at build time:

```kotlin
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    apply = {
        intensity(110_000f)
        color(1f, 0.95f, 0.9f)
        castShadows(true)
        direction(0f, -1f, -0.5f)
    }
)
```

---

## Common mistakes

| Mistake | Symptom | Fix |
|---|---|---|
| `LightNode { intensity(…) }` using trailing lambda | Won't compile | Use `apply = { intensity(…) }` |
| `ViewNode { … }` before 4.87 | Missing `windowManager` | Use 4.87 or pass `ViewNode(windowManager = rememberViewNodeManager()) { … }` on older versions |
| No light and no environment + PBR material | Everything renders black | Add a `LightNode`, or an `Environment`, or switch to `createUnlitColorInstance(...)` |
| Creating material instances inline | Leaks, slow recomposition | `remember(materialLoader) { materialLoader.create*(…) }` |
| Calling `modelLoader.createModel*` from `Dispatchers.IO` | Native crash | Use `rememberModelInstance(...)` or `withContext(Dispatchers.Main)` |
| Storing `Frame` in `mutableStateOf` for AR | 60 FPS recomposition | Store only derived facts (`anchors`, `detectedImages`) and diff before assign |
| `ModelNode(scaleToUnits = 1f, scale = Scale(2f))` | `scale` is silently ignored | Pick one — they are mutually exclusive |
| `ModelNode(scaleToUnits = sliderValue)` | The slider does nothing | `scaleToUnits` is [read once](#reactive-params): put the node in a `Node(scale = Scale(sliderValue)) { … }` |
| Using `MeshNode` for loaded glTF content | No animations, no PBR textures | Use `ModelNode` with `rememberModelInstance` |
| Not handling `rememberModelInstance` returning `null` | Conditional branches crash at launch | Use `?.let { }` or `if (instance != null)` guards |
| Wrapping `rememberModelInstance` in `key(location)` | The old model disappears at the tap | Keep one call and change its path. Show progress on the selection control. |
| glTF with WebP-encoded textures (`EXT_texture_webp`) | Model loads/animates but renders untextured; Logcat shows `Missing texture provider for image/webp` | Android and the web build both convert embedded WebP textures automatically, and Android also converts separate `.webp` files beside a `.gltf` — the message survives only for those on the web; re-encode them to PNG/JPEG/KTX2 ([details](troubleshooting.md#model-loads-but-renders-untextured-webp-textures)) |
| Calling `node.destroy()` manually | Use-after-free, crashes on recomposition | Let the composable own the lifecycle |

---

## See also

- [`llms.txt`](https://github.com/sceneview/sceneview/blob/main/llms.txt) — the machine-readable API surface consumed by `sceneview-mcp`
- [Samples](samples.md) — runnable apps for every platform
- [sceneview-mcp](https://www.npmjs.com/package/sceneview-mcp) — MCP server that exposes this reference to any MCP client
