/**
 * advanced-guides.ts
 *
 * Animation, gesture, and performance guides for SceneView developers.
 */

import { SAMPLES } from "./samples.js";

// ─── Animation Guide ─────────────────────────────────────────────────────────

export const ANIMATION_GUIDE = `# SceneView Animation Guide

## 1. Play an Animation Stored in the Model

\`ModelNode\` plays embedded skeletal and morph-target animations by itself. Do not drive Filament's \`Animator\` from \`onFrame\`: the node already does it, and two writers fight.

\`\`\`kotlin
@Composable
fun AnimatedModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/character.glb")
    var isWalking by remember { mutableStateOf(false) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                // Changing the name stops one animation and starts the other.
                animationName = if (isWalking) "Walk" else "Idle",
                animationLoop = true,
                animationSpeed = 1f,
            )
        }
    }
}
\`\`\`

Without \`animationName\`, \`autoAnimate = true\` (the default) plays **all** the animations of the model. Pass \`autoAnimate = false\` for a still model.

### Listing Available Animations

\`\`\`kotlin
modelInstance?.let { instance ->
    val animator = instance.animator
    for (i in 0 until animator.animationCount) {
        val name = animator.getAnimationName(i)
        val duration = animator.getAnimationDuration(i)
        println("Animation $i: '$name' (\${duration}s)")
    }
}
\`\`\`

## 2. Animate a Node with Compose

Position, rotation and scale are composable parameters: give them an animated state.

\`\`\`kotlin
@Composable
fun SpinningModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/shoe.glb")
    val transition = rememberInfiniteTransition(label = "spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 3000, easing = LinearEasing)),
        label = "angle",
    )

    SceneView(engine = engine, modelLoader = modelLoader) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 0.5f,
                rotation = Rotation(y = angle),
            )
        }
    }
}
\`\`\`

### A Bouncy Scale

\`scaleToUnits\` is read once, when the node is created: animate the \`scale\` of a parent \`Node\` instead.

\`\`\`kotlin
var isExpanded by remember { mutableStateOf(false) }
val scale by animateFloatAsState(
    targetValue = if (isExpanded) 2.0f else 1.0f,
    animationSpec = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium,
    ),
    label = "scale",
)

Node(scale = Scale(scale)) {
    ModelNode(modelInstance = instance, scaleToUnits = 0.5f)
}
\`\`\`

\`Spring\` here is \`androidx.compose.animation.core.Spring\`.

## 3. Follow a Moving Target

\`Node.transform(…, smooth = true)\` eases the node to a new pose. Keep a reference to the node, and do not also pass \`position\`: the composable writes it directly.

\`\`\`kotlin
import io.github.sceneview.node.ModelNode as ModelNodeImpl

var node by remember { mutableStateOf<ModelNodeImpl?>(null) }
var target by remember { mutableStateOf(Position(y = 1f)) }

ModelNode(modelInstance = instance, scaleToUnits = 0.3f, apply = { node = this })
LaunchedEffect(node, target) {
    node?.transform(position = target, smooth = true, smoothSpeed = 5.0f)
}
\`\`\`

## 4. AR Animation — Animated Model on an Anchor

\`\`\`kotlin
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberOnGestureListener
// …plus androidx.compose.runtime.* and the io.github.sceneview entry points (ARSceneView, rememberEngine, …)

@Composable
fun ARAnimatedModel() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/dancing_character.glb")
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }

    ARSceneView(
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        onSessionUpdated = { _, frame -> latestFrame = frame },
        // A confirmed single tap, never a raw ACTION_UP: the end of a drag or a pinch on the
        // placed model must not move it. Leaving onTouchEvent unset keeps the model's gestures.
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { event, node ->
                if (node == null) { // empty space, not the placed model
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
                modelInstance?.let { instance ->
                    ModelNode(
                        modelInstance = instance,
                        scaleToUnits = 0.5f,
                        autoAnimate = true // plays the embedded animations
                    )
                }
            }
        }
    }
}
\`\`\`

## Key Takeaways

1. **Embedded animations** — \`autoAnimate\`, or \`animationName\` + \`animationLoop\` + \`animationSpeed\` on \`ModelNode\`.
2. **Compose animations** — \`animateFloatAsState\`, \`rememberInfiniteTransition\`, \`Animatable\` feed node parameters.
3. **Smooth following** — \`node.transform(position = …, smooth = true, smoothSpeed = …)\`.
4. **Threading** — \`onFrame\`, gesture callbacks and \`LaunchedEffect\` run on the main thread, which Filament requires.
`;

// ─── Gesture Guide ───────────────────────────────────────────────────────────

export const GESTURE_GUIDE = `# SceneView Gesture Guide

## 1. Built-in Gestures with \`isEditable\`

\`isEditable = true\` on a \`ModelNode\` enables **pinch to scale** and **two-finger twist to rotate**. **One-finger drag to move** needs \`isPositionEditable = true\` as well (default \`false\`).

\`\`\`kotlin
@Composable
fun EditableModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/chair.glb")

    SceneView(engine = engine, modelLoader = modelLoader) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                isEditable = true, // master switch
                apply = {
                    isPositionEditable = true        // one-finger drag moves the node
                    editableScaleRange = 0.3f..3.0f  // pinch limits, default 0.1..10
                },
            )
        }
    }
}
\`\`\`

| Gesture | Action | Property (each also needs \`isEditable = true\`) |
|---------|--------|----------|
| One-finger drag | Move | \`isPositionEditable\`, default \`false\` |
| Two-finger twist | Rotate | \`isRotationEditable\`, default \`true\` |
| Two-finger pinch | Scale | \`isScaleEditable\`, default \`true\`, clamped to \`editableScaleRange\` |

A touch on an editable node skips the camera manipulator. There is no built-in tap to select: see section 2.

## 2. Taps and Selection

Every node is touchable by default. Set \`onSingleTapConfirmed\` in \`apply\`, or listen on the whole scene with \`onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, node -> … })\`, where \`node\` is \`null\` for empty space.

\`\`\`kotlin
@Composable
fun MultiModelSelectionScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val chair = rememberModelInstance(modelLoader, "models/chair.glb")
    val table = rememberModelInstance(modelLoader, "models/table.glb")
    var selectedModel by remember { mutableStateOf<String?>(null) }

    SceneView(engine = engine, modelLoader = modelLoader) {
        chair?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 0.5f,
                position = Position(x = -1f),
                // Node.onSingleTapConfirmed is (MotionEvent) -> Boolean
                apply = { onSingleTapConfirmed = { selectedModel = "chair"; true } },
            )
        }
        table?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 0.5f,
                position = Position(x = 1f),
                apply = { onSingleTapConfirmed = { selectedModel = "table"; true } },
            )
        }
    }

    selectedModel?.let { name ->
        Text("Selected: $name", modifier = Modifier.padding(16.dp))
    }
}
\`\`\`

## 3. Automatic Placement in AR

\`AutoPlacementScene\` places the loaded model at its authored size.
After 600 ms of tracked search without a usable plane, \`SURFACE\` tries an estimated floor.
The model can ease onto a plane or a refined world anchor. After five seconds of eligible
tracking time without a match, it keeps its estimated height. Use \`result.planeOrNull\`
even when \`state.isSettled\` is true. Set \`state.estimatedFallbackMillis = null\` to wait
for a detected surface. Use \`surface = PlacementSurface.WALL\` for walls.

\`AutoPlacementModel\` handles dragging, pinching and twisting anywhere on screen.
Drags stay inside detected polygons within 3 m by default. On a known floor, set
\`state.allowsOffPolygonFloorDrag = true\` to slide past the edge up to 5 m away and
\`state.showsContactShadow = true\` for a soft shadow there. An estimated floor allows
dragging up to 5 m with either setting.

\`state.recenter()\` queues a move in front of the camera. Tracking loss cancels it silently.
After two seconds or five failed attempts, the object stays put. If you call
\`ARHapticFeedback(state)\`, it signals \`ARHapticEvent.InvalidMove\`.

\`\`\`kotlin
${SAMPLES["ar-model-viewer"].code}
\`\`\`

## 4. Raw Touch Events with \`onTouchEvent\`

\`onTouchEvent\` sees every \`MotionEvent\` first. Returning \`true\` hides the event from the nodes, the gesture detector and the camera, so return \`false\` for whatever you do not handle.

\`\`\`kotlin
@Composable
fun DragToRotateScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/shoe.glb")
    var rotationY by remember { mutableFloatStateOf(0f) }
    var lastX by remember { mutableFloatStateOf(0f) }
    val sensitivity = 0.5f

    SceneView(
        engine = engine,
        modelLoader = modelLoader,
        onTouchEvent = { event, _ ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    rotationY += (event.x - lastX) * sensitivity
                    lastX = event.x
                    true
                }
                else -> false
            }
        },
    ) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                rotation = Rotation(y = rotationY),
            )
        }
    }
}
\`\`\`

## 5. HitResultNode — Surface Cursor

\`HitResultNode\` follows the surface under one screen point. \`xPx\` and \`yPx\` are required, in pixels: pass the center of the view.

\`\`\`kotlin
@Composable
fun SurfaceCursorAR() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cursorModel = rememberModelInstance(modelLoader, "models/cursor_ring.glb")
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    ARSceneView(
        modifier = Modifier.fillMaxSize().onSizeChanged { viewSize = it },
        engine = engine,
        modelLoader = modelLoader,
    ) {
        if (viewSize != IntSize.Zero) {
            HitResultNode(
                xPx = viewSize.width / 2f,
                yPx = viewSize.height / 2f,
                apply = { isTouchable = false }, // the cursor must not catch the tap
            ) {
                cursorModel?.let { instance ->
                    ModelNode(modelInstance = instance, scaleToUnits = 0.1f)
                }
            }
        }
    }
}
\`\`\`

## Key Takeaways

1. **\`isEditable = true\`** — pinch and twist; add \`isPositionEditable = true\` for drag.
2. **Limits** — \`editableScaleRange\` in \`apply\`, no gesture detector to write.
3. **Taps** — \`onSingleTapConfirmed\` on the node (in \`apply\`) or \`rememberOnGestureListener(onSingleTapConfirmed = { e, node -> … })\` on the scene. Never a raw \`ACTION_UP\`.
4. **Automatic AR placement** — \`AutoPlacementScene\` with \`AutoPlacementModel\`.
5. **\`onTouchEvent\`** — last resort; return \`false\` for events you do not handle.
`;

// ─── Performance Tips ────────────────────────────────────────────────────────

export const PERFORMANCE_TIPS = `# SceneView Performance Optimization Guide

## 1. Model Optimization

### Polygon Budget

| Device Tier | Max Triangles | Max Draw Calls | Max Textures |
|-------------|--------------|----------------|--------------|
| Low-end     | 50K          | 20             | 8 x 512px    |
| Mid-range   | 100K         | 50             | 16 x 1024px  |
| High-end    | 300K+        | 100+           | 32 x 2048px  |

### LOD (Level of Detail)

Use multiple LODs in your glTF models to reduce triangle count at distance. Filament respects glTF LOD extensions.

\`\`\`kotlin
@Composable
fun LODModelDemo() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // Use a GLB exported with LOD levels from Blender/3ds Max
    // Filament picks the appropriate LOD automatically based on screen coverage
    val modelInstance = rememberModelInstance(modelLoader, "models/building_lod.glb")

    SceneView(engine = engine) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 5.0f
            )
        }
    }
}
\`\`\`

### Texture Compression

**Always use KTX2 with Basis Universal** for production builds:

\`\`\`bash
# Install KTX tools: https://github.com/KhronosGroup/KTX-Software
# Convert textures to KTX2 with Basis Universal compression
toktx --t2 --bcmp --assign_oetf srgb output.ktx2 input.png

# Or compress entire glTF with gltf-transform
npx @gltf-transform/cli optimize input.glb output.glb \\
    --compress draco \\
    --texture-compress ktx2
\`\`\`

**Texture size guidelines:**
- Diffuse/base color: 1024x1024 max on mobile
- Normal maps: 512x512 (hard to see detail at higher res on mobile)
- Roughness/metallic: 512x512 (pack into single texture channels)
- Environment HDR: 2K (sky_2k.hdr) is sufficient for most scenes

### Mesh Optimization with Draco / Meshopt

\`\`\`bash
# Draco compression (lossy, smallest files, supported by Filament)
npx @gltf-transform/cli optimize model.glb compressed.glb \\
    --compress draco

# Meshopt compression (lossless, good balance, supported by Filament)
npx @gltf-transform/cli optimize model.glb compressed.glb \\
    --compress meshopt

# Typical savings: 60-90% file size reduction
\`\`\`

## 2. Runtime Performance

### Engine and Loader Reuse

\`\`\`kotlin
// CORRECT — single engine for entire app
@Composable
fun MyApp() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    // Pass engine and modelLoader to all scenes
    NavHost(...) {
        composable("scene1") { SceneScreen1(engine, modelLoader) }
        composable("scene2") { SceneScreen2(engine, modelLoader) }
    }
}

// WRONG — each screen creates its own engine (wastes GPU memory)
@Composable
fun BadScene() {
    val engine = rememberEngine() // creates new engine each time!
    SceneView(engine = engine) { /* ... */ }
}
\`\`\`

### Avoid Per-Frame Allocations

\`\`\`kotlin
// WRONG — creates new Position every frame
SceneView(
    engine = engine,
    onFrame = { _ ->
        node.position = Position(x, y, z) // allocation every frame!
    }
)

// CORRECT — reuse mutable position
val position = remember { MutablePosition() }
SceneView(
    engine = engine,
    onFrame = { _ ->
        position.set(x, y, z)
        node.position = position
    }
)
\`\`\`

### Limit Concurrent Model Loads

\`\`\`kotlin
// WRONG — loads 20 models at once, spikes memory
items.forEach { item ->
    val model = rememberModelInstance(modelLoader, item.path)
    // All 20 start loading simultaneously
}

// CORRECT — stagger or paginate model loading
val visibleItems = items.take(4) // only load visible models
visibleItems.forEach { item ->
    val model = rememberModelInstance(modelLoader, item.path)
    model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
}
\`\`\`

## 3. Frustum Culling

Filament performs frustum culling automatically — objects outside the camera view are not rendered. You can improve this by:

\`\`\`kotlin
// Set accurate bounding boxes on nodes for better culling
ModelNode(
    modelInstance = instance,
    scaleToUnits = 1.0f
    // Filament automatically computes bounding boxes from mesh data
    // For custom geometry, set boundingBox explicitly
)
\`\`\`

**Tips for effective frustum culling:**
- Break large scenes into multiple ModelNodes instead of one giant mesh
- Each ModelNode has its own bounding box and can be culled independently
- Use \`scaleToUnits\` — it helps Filament compute tighter bounding boxes

## 4. Instancing

When rendering multiple copies of the same model (e.g., trees, buildings), use instancing to share mesh data.

\`\`\`kotlin
@Composable
fun InstancedTreesScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val treeInstance = rememberModelInstance(modelLoader, "models/tree.glb")

    SceneView(engine = engine) {
        // Each ModelNode with the same modelInstance shares GPU mesh data
        // Filament handles instancing internally when using the same asset
        treeInstance?.let { instance ->
            for (i in 0 until 10) {
                val x = (i % 5) * 2.0f - 4.0f
                val z = (i / 5) * 2.0f - 1.0f
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.5f,
                    position = Position(x, 0f, z)
                )
            }
        }
    }
}
\`\`\`

> **Note:** When placing the same \`modelInstance\` in multiple \`ModelNode\`s, the mesh and material data is shared on the GPU. For independent transforms, Filament handles per-instance transforms efficiently.

## 5. Lighting Optimization

\`\`\`kotlin
// Limit shadow-casting lights — each adds a depth render pass
LightNode(
    type = LightNode.Type.DIRECTIONAL,
    apply = {
        intensity(100_000f)
        direction(0f, -1f, -1f)
        castShadows(true) // adds one depth pass
    }
)

// Use small HDR environments
val environmentLoader = rememberEnvironmentLoader(engine)
val environment = rememberEnvironment(environmentLoader) {
    environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
        ?: createEnvironment(environmentLoader)
}
// NOT: sky_4k.hdr or sky_8k.hdr (wastes GPU memory on mobile)
\`\`\`

**Shadow optimization checklist:**
- Only 1-2 shadow-casting lights max on mobile
- Reduce shadow map resolution if needed (Filament defaults are reasonable)
- Disable shadows on objects that don't need them

## 6. Post-Processing

\`\`\`kotlin
// Lighter preset: shadows, SSAO and bloom off, dynamic resolution on
SceneView(
    engine = engine,
    renderQuality = RenderQuality.Performance
) { /* ... */ }

// Or disable post-processing entirely on the Filament View (no bloom, SSAO, tone mapping, FXAA)
val view = rememberView(engine) {
    createView(engine).apply { isPostProcessingEnabled = false }
}
SceneView(engine = engine, view = view) {
    // Simpler rendering, better FPS
}
\`\`\`

| Effect | Cost | Recommendation |
|--------|------|----------------|
| Tone mapping | Low | Keep enabled (visual quality) |
| FXAA | Low | Keep enabled (anti-aliasing) |
| Bloom | Medium | Disable on low-end devices |
| SSAO | High | Disable on mobile |
| Screen-space reflections | High | Disable on mobile |

## 7. Profiling with Systrace

\`\`\`bash
# Capture a Systrace for Filament rendering
python systrace.py -t 5 -o trace.html gfx view

# Or use Android Studio Profiler:
# 1. Run app with profiling enabled
# 2. Open CPU profiler → Record trace
# 3. Look for Filament sections: "Filament::Renderer", "Filament::View"
\`\`\`

### Key Metrics to Watch

| Metric | Target | Action if Over |
|--------|--------|----------------|
| Frame time | < 16.6ms (60fps) | Reduce polygons, textures |
| Draw calls | < 50 | Merge meshes, use instancing |
| GPU memory | < 256MB | Compress textures, reduce LOD |
| Model load time | < 2s | Use Draco/Meshopt, smaller models |

## 8. Android GPU Inspector (AGI)

For detailed GPU profiling:

1. Install AGI from [developer.android.com/agi](https://developer.android.com/agi)
2. Enable GPU profiling in device developer options
3. Capture a frame: AGI shows exact GPU time per draw call
4. Identify bottlenecks: shader compilation, overdraw, texture sampling

## Key Takeaways

1. **Compress models** — Draco/Meshopt + KTX2 textures. Target 60-90% size reduction.
2. **Reuse engines** — one \`rememberEngine()\` per app, pass it down.
3. **Limit loads** — max 3-4 concurrent \`rememberModelInstance\` calls.
4. **Frustum culling** — break scenes into multiple nodes for automatic culling.
5. **Instancing** — reuse the same \`modelInstance\` for repeated objects.
6. **Profile** — use Systrace or AGI to find real bottlenecks, don't guess.
7. **Post-processing** — disable what you don't need (\`renderQuality = RenderQuality.Performance\`, or \`view.isPostProcessingEnabled = false\`).
`;
