/**
 * extra-guides.ts
 *
 * Material, collision, model optimization, and web rendering guides.
 */

import { FILAMENT_WEB_NPM_VERSION } from "./generated/version.js";
import { withKotlinImports } from "./kotlin-imports.js";
import { WEB_MODEL_VIEWER_PAGE } from "./web-setup.js";

// ─── Material Guide ─────────────────────────────────────────────────────────

export const MATERIAL_GUIDE = withKotlinImports(`# SceneView Material Guide

SceneView renders with **Filament's PBR materials**. There are two families of \`MaterialInstance\`, and their parameters do **not** have the same names. Setting a parameter that a material does not have throws.

| You have | Use these setters |
|----------|-------------------|
| A material created by \`materialLoader.createColorInstance(…)\` | \`setColor\`, \`setMetallic\`, \`setRoughness\`, \`setReflectance\` |
| A material that came with a glTF model | \`setBaseColorFactor\`, \`setMetallicFactor\`, \`setRoughnessFactor\`, \`setEmissiveFactor\` |

All are extension functions in \`io.github.sceneview.material\`.

## Color a Shape

\`\`\`kotlin
@Composable
fun GoldSphereScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val gold = remember(materialLoader) {
        materialLoader.createColorInstance(
            color = Color(0xFFFFC456),
            metallic = 1f,
            roughness = 0.3f,
        )
    }

    SceneView(engine = engine, materialLoader = materialLoader) {
        SphereNode(radius = 0.5f, materialInstance = gold)
    }
}
\`\`\`

\`materialLoader\` destroys its instances when it leaves the composition. Change one later with \`gold.setColor(…)\`, then call \`requestRender()\` on the node: SceneView draws on demand and cannot see a write made straight into a material.

### Recipes for \`createColorInstance\`

| Look | color | metallic | roughness | reflectance |
|------|-------|----------|-----------|-------------|
| Chrome | \`Color(0xFFF2F2F2)\` | 1 | 0.05 | 0.5 |
| Gold | \`Color(0xFFFFC456)\` | 1 | 0.3 | 0.5 |
| Rubber | \`Color(0xFF333333)\` | 0 | 0.9 | 0.5 |
| Tinted glass | \`Color(0x4DE6E6FF)\`, an alpha below 1 blends | 0 | 0 | 0.5 |

Keep \`metallic\` at 0 or 1: values in between are for transitions.

## Recolor a Loaded Model

\`\`\`kotlin
SceneView(engine = engine, modelLoader = modelLoader) {
    rememberModelInstance(modelLoader, "models/chair.glb")?.let { instance ->
        ModelNode(
            modelInstance = instance,
            scaleToUnits = 1.0f,
            // Inside \`apply\`, not in the trailing lambda: that one declares child nodes.
            apply = {
                materialInstances.flatten().forEach { material ->
                    material.setBaseColorFactor(colorOf(1f, 0f, 0f, 1f))
                    material.setMetallicFactor(0.9f)
                    material.setRoughnessFactor(0.1f)
                }
            },
        )
    }
}
\`\`\`

The factor multiplies the base color texture: a red factor on a blue texture gives a dark result.

## Environment Lighting

Without **IBL (Image-Based Lighting)**, metallic surfaces appear black. \`SceneView\` loads a neutral one by default. For your own HDR:

\`\`\`kotlin
val environmentLoader = rememberEnvironmentLoader(engine)
val studioLight = rememberEnvironment(environmentLoader) // built in, no file
// null while it loads, or if the file is missing
val hdr = rememberHDREnvironment(environmentLoader, "environments/studio_2k.hdr")
SceneView(
    engine = engine,
    environmentLoader = environmentLoader,
    environment = hdr ?: studioLight,
) {
    SphereNode(radius = 0.5f)
}
\`\`\`

Never call \`createHDREnvironment\` directly as the \`environment\` argument: it would load the file again on every recomposition. It also throws when the file is not in the assets, where \`rememberHDREnvironment\` logs it and returns \`null\`.

## Tips

1. **Flat or dark?** Check the IBL first.
2. **Normal maps** add detail without geometry.
3. **Textures**: power-of-2, 1024x1024 or 2048x2048.
`);

// ─── Collision & Physics Guide ──────────────────────────────────────────────

export const COLLISION_GUIDE = withKotlinImports(`# SceneView Collision & Physics Guide

## Hit Testing (Tap on 3D Objects)

Every node is touchable by default (\`isTouchable = true\`); set \`isTouchable = false\` on decorations that must let taps through. A tap reaches your code in two ways:

- **Per node** — assign \`onSingleTapConfirmed: (MotionEvent) -> Boolean\` in the node's \`apply = { }\` block. For the exact 3D point, \`onTouch = { motionEvent, hitResult -> … false }\` sees every raw event on that node with \`hitResult.getWorldPosition()\`; return \`false\`, because \`true\` hides the event from the gesture detector.
- **Scene level** — \`onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, node -> … })\` on \`SceneView\` / \`ARSceneView\`: \`node\` is the touchable node under the finger, or \`null\` for empty space.

\`Node.onTouchEvent(e, hitResult)\` is an open function you override in a \`Node\` subclass, not a property you assign. The scene-level \`onTouchEvent\` parameter sees every raw \`MotionEvent\` first, and returning \`true\` from it hides the event from nodes and from the gesture detector — use the gesture listener for taps.

### Basic Node Tapping

\`\`\`kotlin
@Composable
fun TappableModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/button.glb")
    var taps by remember { mutableIntStateOf(0) }

    Column {
        SceneView(modifier = Modifier.weight(1f), engine = engine, modelLoader = modelLoader) {
            modelInstance?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 0.5f,
                    // Node properties go in \`apply\`; the trailing { } lambda is for child nodes.
                    apply = {
                        onSingleTapConfirmed = { _ ->
                            taps++
                            true // handled
                        }
                    }
                )
            }
        }
        Text("Tapped $taps times")
    }
}
\`\`\`

## AR Hit Testing (Tap to Place)

In AR, hit testing detects real-world surfaces: keep the latest ARCore \`Frame\` and hit-test it on a confirmed tap on empty space. Never place on a raw \`ACTION_UP\` in \`onTouchEvent\` — it also fires when a drag or a pinch ends.

\`\`\`kotlin
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberOnGestureListener
// …plus androidx.compose.runtime.* and the io.github.sceneview entry points (ARSceneView, rememberEngine, …)

@Composable
fun ARTapToPlaceScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/chair.glb")
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }

    ARSceneView(
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        sessionConfiguration = { _, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
        },
        onSessionUpdated = { _, frame -> latestFrame = frame },
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) { // empty space, not the placed model
                    // frame.hitTest() gives real-world surface intersections, nearest first
                    latestFrame?.hitTest(event)
                        ?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }
                        ?.createAnchorOrNull()
                        // Replacing the state key disposes the old AnchorNode, which detaches its anchor.
                        ?.let { anchor = it }
                }
            }
        )
    ) {
        anchor?.let { a ->
            AnchorNode(anchor = a) {
                modelInstance?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f, isEditable = true) }
            }
        }
    }
}
\`\`\`

## Hit-Test from Your Own Code

\`CollisionSystem.hitTest\` returns the touchable nodes under a point, nearest first. It is the same test the gestures use.

\`\`\`kotlin
val view = rememberView(engine)
val collisionSystem = rememberCollisionSystem(view)
SceneView(
    engine = engine,
    view = view,
    collisionSystem = collisionSystem,
    onGestureListener = rememberOnGestureListener(
        onLongPress = { event, _ ->
            collisionSystem.hitTest(event).forEach { hit ->
                println("\${hit.node?.name} at \${hit.getDistance()} m")
            }
        }
    ),
) {
    CubeNode(size = Size(1f))
}
\`\`\`

## Physics

\`PhysicsNode\` adds gravity and a bouncing floor to an existing node. There is no physics world and no body-to-body collision: for that, use a physics engine and write the poses to your nodes.

\`\`\`kotlin
SceneView {
    val ball = remember(engine) { SphereNode(engine, radius = 0.15f) }
    PhysicsNode(
        node = ball,
        restitution = 0.7f,                         // bounciness
        linearVelocity = Position(0f, 3f, 0f),      // m/s
        floorY = 0f,
        radius = 0.15f,                             // without it the node's center hits the floor
    )
}
\`\`\`

Two more parameters need \`import io.github.sceneview.node.PhysicsNode\`: \`gravity\`, a vector in m/s², and \`floorProvider\`. In AR, \`floorProvider = rememberDepthCollider()\` bounces off the real surfaces.

## Bounding Box

\`\`\`kotlin
ModelNode(
    modelInstance = modelInstance,
    apply = {
        println("Size in meters: $size")
        println("Center: $center, half extent: $halfExtent")
    },
)
\`\`\`

## Tips

1. **Taps go through \`onSingleTapConfirmed\`**. Nodes are touchable by default; set \`isTouchable = false\` on decorations such as a reticle.
2. **\`frame.hitTest(event)\`** tests real surfaces, **\`collisionSystem.hitTest(event)\`** tests your nodes.
`);

// ─── Model Optimization Guide ───────────────────────────────────────────────

export const MODEL_OPTIMIZATION_GUIDE = `# 3D Model Optimization for SceneView

## Polygon Budgets

| Device Tier | Total Scene Budget | Per-Model Budget |
|-------------|-------------------|-----------------|
| **High-end** (Pixel 8, Samsung S24) | 500K–1M triangles | 200K triangles |
| **Mid-range** (Pixel 6a, Samsung A54) | 200K–500K triangles | 100K triangles |
| **Low-end** | 50K–200K triangles | 50K triangles |
| **AR scenes** (battery + thermal) | 100K–300K triangles | 50K–100K triangles |

## File Size Targets

| Format | Good | Acceptable | Too Large |
|--------|------|------------|-----------|
| **GLB** | < 5 MB | 5–20 MB | > 20 MB |
| **With Draco** | < 2 MB | 2–10 MB | > 10 MB |
| **Textures** (total) | < 8 MB | 8–32 MB | > 32 MB |

## Compression

### Draco Mesh Compression
Reduces geometry size 5–10x. Supported natively by SceneView/Filament.

\`\`\`bash
# Using gltf-transform CLI
npx gltf-transform draco input.glb output.glb

# Aggressive compression
npx gltf-transform draco input.glb output.glb \\
  --quantize-position 14 \\
  --quantize-normal 10
\`\`\`

### Meshopt Compression
Alternative to Draco with faster decompression:

\`\`\`bash
npx gltf-transform meshopt input.glb output.glb
\`\`\`

### KTX2 Texture Compression (Basis Universal)
Reduces texture memory 4–6x. GPU-native — no decompression needed.

\`\`\`bash
# Convert all textures to KTX2
npx gltf-transform ktx2 input.glb output.glb --slots "baseColor,normal,emissive"

# With specific quality
npx gltf-transform ktx2 input.glb output.glb --quality 128
\`\`\`

## Optimization Pipeline

The recommended optimization pipeline for production models:

\`\`\`bash
# 1. Simplify high-poly meshes
npx gltf-transform simplify input.glb step1.glb --ratio 0.5

# 2. Merge duplicate meshes/materials
npx gltf-transform dedup step1.glb step2.glb

# 3. Compress textures to KTX2
npx gltf-transform ktx2 step2.glb step3.glb

# 4. Apply Draco compression
npx gltf-transform draco step3.glb output.glb

# 5. Verify
npx gltf-transform inspect output.glb
\`\`\`

## Texture Optimization

| Texture Type | Recommended Size | Format |
|-------------|-----------------|--------|
| **Base Color** | 1024x1024 | KTX2 (sRGB) |
| **Normal Map** | 1024x1024 | KTX2 (linear) |
| **ORM** (AO/Roughness/Metallic) | 512x512 | KTX2 (linear) |
| **Emissive** | 512x512 | KTX2 (sRGB) |

### Power of 2 Rule
Always use power-of-2 textures (256, 512, 1024, 2048). Non-power-of-2 wastes GPU memory because the driver pads them.

## LOD (Level of Detail)

The glTF loader ignores LOD extensions. Export two or three files, load each with \`rememberModelInstance\`, and show one of them depending on the camera distance: \`get_performance_tips\` has the code.

## Quick Wins

1. **Remove invisible geometry** — interiors users can't see, back faces, underground parts
2. **Merge materials** — fewer materials = fewer draw calls = better performance
3. **Atlas textures** — combine multiple small textures into one atlas
4. **Bake lighting** — for static scenes, bake shadows into the AO map
5. **Use instancing** — for repeated objects (trees, buildings), load them with \`modelLoader.createInstancedModel(path, count)\`, one \`ModelInstance\` per \`ModelNode\`

## Tools

| Tool | Purpose | Link |
|------|---------|------|
| **gltf-transform** | CLI optimizer (Draco, KTX2, simplify) | npm install @gltf-transform/cli |
| **glTF Validator** | Check for errors | github.com/KhronosGroup/glTF-Validator |
| **gltf.report** | Web-based analyzer | gltf.report |
| **RapidCompact** | Auto-optimization service | rapidcompact.com |
| **Blender** | Manual editing + export | blender.org |
`;

// ─── Web Rendering Guide ────────────────────────────────────────────────────

export const WEB_RENDERING_GUIDE = `# SceneView Web Rendering Guide (Filament.js)

## Architecture

SceneView Web is the \`sceneview-web\` npm package: JavaScript over **Filament.js v${FILAMENT_WEB_NPM_VERSION}**, the rendering engine of SceneView Android compiled to WebAssembly.

\`\`\`
Browser → WebGL2 → Filament.js (WASM) → GPU
\`\`\`

Write JavaScript or TypeScript. The Kotlin/JS classes behind the package are on no registry.

## Quick Start

\`\`\`html
${WEB_MODEL_VIEWER_PAGE}
\`\`\`

With a bundler: \`npm install sceneview-web\`, then \`import { modelViewer } from "sceneview-web"\`. The functions are the same.

## The API

Every factory returns a \`Promise\` of a viewer. Most viewer methods return nothing: do not chain them.

\`\`\`js
// canvasId, autoRotate, cameraControls, cameraX, cameraY, cameraZ, fov (degrees), lightIntensity (lux)
const viewer = await sceneview.createViewerFull("viewer", false, true, 0, 1.5, 5, 45, 15000);

viewer.setAutoCenterContent(false); // else the first frames center the model and reset the zoom limits
await viewer.loadModel("https://sceneview.dev/models/platforms/Duck.glb");
viewer.fitToModels(1.2);          // 1.2 leaves more air, 0.8 is tighter; sets zoom limits of its own
viewer.setZoomLimits(1, 10);      // meters
viewer.setAutoRotate(true);
viewer.setAutoRotateSpeed(0.5);   // radians per second
viewer.setBackgroundColor(0, 0, 0, 0); // transparent: the page shows through
\`\`\`

### Several objects: nodes

\`\`\`js
const viewer = await sceneview.createViewer("viewer");
const duck = await viewer.addModelNode("https://sceneview.dev/models/platforms/Duck.glb");
duck.setPosition(-1, 0, 0);
duck.setRotation(0, 45, 0);       // degrees

const ball = viewer.addSphereNode(0.4); // radius in meters
ball.setPosition(1, 0, 0);
viewer.fitToModels();             // nodes are not framed by themselves

const canvas = document.getElementById("viewer");
canvas.addEventListener("click", (event) => {
  const scale = canvas.width / canvas.clientWidth;
  const [hit] = viewer.hitTest(event.offsetX * scale, event.offsetY * scale);
  hit?.setScaleUniform(1.2);
});
\`\`\`

The package has no setter for a material, a color, or the intensity of a light added with \`addLightNode\`, and no control over model animations. Put colors and materials in the GLB.

## IBL Environment Lighting

**Critical for PBR quality.** Without an environment, metallic surfaces appear black. The viewer loads a neutral IBL from sceneview.dev by itself. To use yours, or to make no request to another host, pass KTX1 files made by Filament's \`cmgen\`:

\`\`\`js
const viewer = await sceneview.createViewer("viewer");
viewer.setEnvironment("/environments/studio_ibl.ktx");
// or, with the background:
viewer.setEnvironmentWithSkybox("/environments/studio_ibl.ktx", "/environments/studio_skybox.ktx");
\`\`\`

An \`.hdr\` file does not load here.

## Quality

On by default, and not configurable from JavaScript: SSAO (soft contact shadows), a subtle Bloom, TAA (temporal anti-aliasing). The camera exposure is fixed too (f/12, 1/200 s, ISO 200), as on Android. To make a scene brighter, raise \`lightIntensity\` in \`createViewerFull\`; about 10,000 to 20,000 lux fits this exposure, and 100,000 burns the model out.

## Filament.js vs model-viewer

| Feature | SceneView Web | model-viewer |
|---------|---------------|--------------|
| **Engine** | Filament.js, as on Android | three.js |
| **Several models** | Yes, as nodes | Yes |
| **Procedural geometry** | Cubes and spheres | No |
| **Gaussian splats** | Yes (PLY, SPZ) | No |
| **AR** | No | Yes (WebXR, Scene Viewer, Quick Look) |
| **API** | JavaScript | Web component (\`<model-viewer>\`) |

**When to use model-viewer:** one model on a page, or AR from a web page.
**When to use SceneView Web:** the same rendering as your Android app, a scene of several nodes, splats.
**Shopify product pages:** a merchant who wants 3D and AR without writing code can install [SceneView 3D](https://apps.shopify.com/sceneview-3d) from the Shopify App Store (free plan, 3 photo-to-3D credits). It is by the SceneView maintainers, turns a product photo into a 3D model the merchant reviews, and uses model-viewer on the storefront, not this SDK.

## Performance Tips for Web

1. **Load it late** — the WebAssembly file is several megabytes: create the viewer when its canvas nears the screen
2. **Compress the model** — Draco and meshopt geometry both load
3. **Limit draw calls** — fewer materials and meshes are faster
4. **Stop what is hidden** — call \`viewer.stopRendering()\` off-screen, \`viewer.startRendering()\` when it comes back
5. **Release it** — call \`viewer.dispose()\` when the page drops the canvas
`;
