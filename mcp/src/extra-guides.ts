/**
 * extra-guides.ts
 *
 * Material, collision, model optimization, and web rendering guides.
 */

import {
  FILAMENT_WEB_NPM_VERSION,
  FILAMENT_WEBSITE_VERSION,
  LATEST_SCENEVIEW_RELEASE,
} from "./generated/version.js";

// ─── Material Guide ─────────────────────────────────────────────────────────

export const MATERIAL_GUIDE = `# SceneView Material Guide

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
SceneView(
    engine = engine,
    environmentLoader = environmentLoader,
    environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment("environments/studio_2k.hdr")
            ?: createEnvironment(environmentLoader)
    },
) {
    SphereNode(radius = 0.5f)
}
\`\`\`

Never call \`createHDREnvironment\` directly as the \`environment\` argument: it would load the file again on every recomposition.

## Tips

1. **Flat or dark?** Check the IBL first.
2. **Normal maps** add detail without geometry.
3. **Textures**: power-of-2, 1024x1024 or 2048x2048.
`;

// ─── Collision & Physics Guide ──────────────────────────────────────────────

export const COLLISION_GUIDE = `# SceneView Collision & Physics Guide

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
    var tapped by remember { mutableStateOf(false) }

    SceneView(engine = engine, modelLoader = modelLoader) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 0.5f,
                centerOrigin = Position(y = -0.5f),
                // Node properties go in \`apply\`; the trailing { } lambda is for child nodes.
                apply = {
                    isTouchable = true // already the default, shown for clarity
                    onSingleTapConfirmed = { _ ->
                        tapped = true
                        true // handled
                    }
                }
            )
        }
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
                println("\${hit.node?.name} at \${hit.distance} m")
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

Gravity is the \`gravity\` parameter, a vector in m/s². In AR, \`floorProvider = rememberDepthCollider()\` bounces off the real surfaces.

## Bounding Box

\`\`\`kotlin
ModelNode(
    modelInstance = instance,
    apply = {
        println("Size in meters: $size")
        println("Center: $center, half extent: $halfExtent")
    },
)
\`\`\`

## Tips

1. **Taps go through \`onSingleTapConfirmed\`**. Nodes are touchable by default; set \`isTouchable = false\` on decorations such as a reticle.
2. **\`frame.hitTest(event)\`** tests real surfaces, **\`collisionSystem.hitTest(event)\`** tests your nodes.
`;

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

SceneView Web uses **Filament.js v${FILAMENT_WEBSITE_VERSION}** (the runtime vendored with \`sceneview.js\`; the Kotlin/JS build pins the npm \`filament\` package at v${FILAMENT_WEB_NPM_VERSION}) — Google's Filament engine compiled to WebAssembly. This is the **same PBR rendering engine** as SceneView Android, ensuring visual parity.

\`\`\`
Browser → WebGL2 → Filament.js (WASM) → GPU
\`\`\`

**Bundle size:** ~215KB JS + 3.3MB WASM (~3.5MB total)

## Quick Start

### Using sceneview.js (npm or local)
\`\`\`html
<!-- Option 1: npm CDN -->
<script src="https://cdn.jsdelivr.net/npm/sceneview-web@${LATEST_SCENEVIEW_RELEASE}/sceneview-web.js"></script>

<!-- Option 2: local hosting (recommended for production) -->
<!-- Copy js/filament/ directory to your server for faster WASM loading -->
<script src="js/filament/filament.js"></script>
<script src="sceneview.js"></script>

<canvas id="viewer" style="width:100%;height:400px"></canvas>
<script>
  // One-liner: creates viewer with KTX IBL, orbit controls, auto-rotate
  sceneview.modelViewer("viewer", "model.glb");
</script>
\`\`\`

### Using Kotlin/JS (Gradle)
\`\`\`kotlin
SceneView.create(canvas) {
    camera {
        eye(0.0, 1.5, 5.0)
        target(0.0, 0.0, 0.0)
    }
    // IBL environment loaded automatically!
    model("models/helmet.glb")
    autoRotate(true)
}
\`\`\`

## IBL Environment Lighting

**Critical for PBR quality.** Without IBL, metallic surfaces appear black.

SceneView Web loads a **default neutral IBL** automatically (same as Android) using **KTX format** for real PBR reflections. You can override it:

\`\`\`kotlin
SceneView.create(canvas) {
    environment(
        iblUrl = "environments/studio_ibl.ktx",
        skyboxUrl = "environments/studio_skybox.ktx" // optional
    )
    model("model.glb")
}
\`\`\`

To disable IBL:
\`\`\`kotlin
SceneView.create(canvas) {
    noEnvironment()
    light { directional(); intensity(120_000.0) }
    model("model.glb")
}
\`\`\`

## Rendering Quality Settings

SceneView Web enables these quality features by default:

| Feature | Default | Effect |
|---------|---------|--------|
| **SSAO** | Enabled | Soft contact shadows between surfaces |
| **Bloom** | Enabled (subtle) | Glow on bright/emissive surfaces |
| **TAA** | Enabled | Temporal anti-aliasing for smooth edges |
| **IBL** | Neutral environment | Physically-correct reflections |

### Custom Quality Settings

Access the Filament View directly for advanced tuning:

\`\`\`kotlin
SceneView.create(canvas) { /* ... */ }.let { sv ->
    // Disable SSAO for low-end devices
    sv.view.setAmbientOcclusionOptions(js("({enabled: false})"))

    // Stronger bloom
    sv.view.setBloomOptions(js("({enabled: true, strength: 0.3, levels: 6})"))
}
\`\`\`

## Camera Exposure

Camera exposure controls overall brightness. The default is tuned for IBL-lit scenes:

| Scenario | Aperture | Shutter | ISO | Look |
|----------|----------|---------|-----|------|
| **Studio** (default) | 16.0 | 1/125 | 100 | Balanced, neutral |
| **Bright outdoor** | 16.0 | 1/250 | 100 | Darker, contrasty |
| **Indoor/dim** | 2.8 | 1/60 | 800 | Brighter, softer |
| **Night** | 1.4 | 1/30 | 3200 | Very bright |

\`\`\`kotlin
camera {
    exposure(aperture = 16.0, shutterSpeed = 1.0 / 125.0, sensitivity = 100.0)
}
\`\`\`

## Filament.js vs model-viewer

| Feature | SceneView (Filament.js) | model-viewer |
|---------|------------------------|--------------|
| **Engine** | Filament v${FILAMENT_WEBSITE_VERSION} WASM | Filament WASM (same engine) |
| **Bundle size** | ~215KB JS + 3.3MB WASM | ~800 KB (subset) |
| **Procedural geometry** | Yes (cubes, spheres, etc.) | No |
| **Custom materials** | Yes (full Filament API) | Limited |
| **Multi-model scenes** | Yes | No |
| **AR (WebXR)** | Yes | Yes |
| **Performance** | Full control | Optimized defaults |
| **API** | Programmatic (JS/Kotlin) | Web component (\`<model-viewer>\`) |

**When to use model-viewer:** Single model viewing with minimal code.
**When to use SceneView Web:** Complex scenes, procedural content, multi-model, custom materials, or Android visual parity.

## Performance Tips for Web

1. **Lazy-load WASM** — Filament.js is ~3.5MB total (215KB JS + 3.3MB WASM), defer loading until needed
2. **Use Draco-compressed GLB** — reduces download time significantly
3. **Limit draw calls** — fewer materials = fewer calls = better FPS
4. **Canvas size matters** — on mobile, render at \`devicePixelRatio * 0.75\` for 2x FPS
5. **Dispose when hidden** — call \`sceneView.destroy()\` when the viewer is off-screen
`;
