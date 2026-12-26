/**
 * advanced-guides.ts
 *
 * Animation, gesture, and performance guides for SceneView developers.
 */

import { withKotlinImports } from "./kotlin-imports.js";
import { SAMPLES } from "./samples.js";

// ─── Animation Guide ─────────────────────────────────────────────────────────

export const ANIMATION_GUIDE = withKotlinImports(`# SceneView Animation Guide

## 1. Play an Animation Stored in the Model

\`ModelNode\` plays embedded skeletal and morph-target animations by itself. Do not drive Filament's \`Animator\` from \`onFrame\`: the node already does it, and two writers fight.

\`\`\`kotlin
@Composable
fun AnimatedModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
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
                autoAnimate = false,
                animationName = if (isWalking) "Walk" else "Survey",
                animationLoop = true,
                animationSpeed = 1f,
            )
        }
    }
}
\`\`\`

Without \`animationName\`, \`autoAnimate = true\` (the default) plays **all** the animations of the model. Pass \`autoAnimate = false\` and select one clip for a character. The Fox file has Survey, Walk and Run clips (CC BY 4.0; PixelMannen, tomkranis, AsoboStudio and scurest).

### Pause and resume one clip

Clearing playback stops the clip; playing it again starts at zero. For a true pause,
hold its pose with pauseAt and resume from the saved elapsed time with resumeFrom.
Keep the node in a plain remembered holder because apply runs during composition.
The complete recipe uses a looping clip at speed 1 and a button:

\`\`\`kotlin
${SAMPLES["animated-model"].code}
\`\`\`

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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import io.github.sceneview.SceneView
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun SpinningModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/MaterialsVariantsShoe.glb")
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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring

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
    ModelNode(modelInstance = modelInstance, scaleToUnits = 0.5f)
}
\`\`\`

## 3. Follow a Moving Target

\`Node.transform(…, smooth = true)\` eases the node to a new pose. Keep a reference to the node, and do not also pass \`position\`: the composable writes it directly.

\`\`\`kotlin
import io.github.sceneview.node.Node

// A plain holder, not Compose state: \`apply\` runs during composition.
val nodeRef = remember { arrayOfNulls<Node>(1) }
var target by remember { mutableStateOf(Position(y = 1f)) }

ModelNode(modelInstance = modelInstance, scaleToUnits = 0.3f, apply = { nodeRef[0] = this })
LaunchedEffect(modelInstance, target) {
    nodeRef[0]?.transform(position = target, smooth = true, smoothSpeed = 5.0f)
}
\`\`\`

## 4. AR Animation — Animated Model on an Anchor

AutoPlacementModel starts every embedded clip, because its internal ModelNode uses the default
autoAnimate = true. For one selected clip, use a custom anchored ModelNode as below.

\`\`\`kotlin
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberOnGestureListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ARAnimatedModel() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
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
                        // The old AnchorNode leaves the composition and detaches its anchor.
                        ?.let { anchor = it }
                }
            }
        )
    ) {
        anchor?.let { a ->
            // A new anchor makes a new AnchorNode: without the key, the model of the old one is lost.
            key(a) {
                AnchorNode(anchor = a) {
                    modelInstance?.let { instance ->
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = 0.5f,
                            autoAnimate = false,
                            animationName = "Walk"
                        )
                    }
                }
            }
        }
    }
}
\`\`\`

## Key Takeaways

1. **Embedded animations** — \`autoAnimate\`, or \`animationName\` + \`animationLoop\` + \`animationSpeed\` on \`ModelNode\`.
   A scene at rest sleeps after half a second: after \`node.playAnimation(…)\`, or \`animationName\` going from \`null\` to a name, call \`node.requestRender()\`.
2. **Compose animations** — \`animateFloatAsState\`, \`rememberInfiniteTransition\`, \`Animatable\` feed node parameters.
3. **Smooth following** — \`node.transform(position = …, smooth = true, smoothSpeed = …)\`.
4. **Your own motion** — drive it from \`SceneView(onAnimationFrame = …)\`, set back to \`null\` when it ends. \`onFrame\` only observes: SceneView draws on demand, and a motion driven from there freezes.
5. **Threading** — \`onAnimationFrame\`, gesture callbacks and \`LaunchedEffect\` run on the main thread, which Filament requires.
`);

// ─── Gesture Guide ───────────────────────────────────────────────────────────

export const GESTURE_GUIDE = withKotlinImports(`# SceneView Gesture Guide

## 1. Built-in Gestures with \`isEditable\`

\`isEditable = true\` on a \`ModelNode\` enables **pinch to scale** and **two-finger twist to rotate**. **One-finger drag to move** needs \`isPositionEditable = true\` as well (default \`false\`), and a parent with a surface: the drag slides the node over the collision shape of its **parent**. At the root of \`SceneView { }\` the node takes the drag and does not move.

\`\`\`kotlin
@Composable
fun EditableModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")

    SceneView(
        engine = engine,
        modelLoader = modelLoader,
        // Looks down on the floor: a drag needs to see the surface it slides on.
        cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(0f, 1.5f, 3f)),
    ) {
        PlaneNode(size = Size(x = 4f, z = 4f)) { // the floor
            modelInstance?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    isEditable = true, // master switch
                    apply = {
                        isPositionEditable = true        // one-finger drag, over the floor
                        editableScaleRange = 0.3f..3.0f  // pinch limits, default 0.1..10
                    },
                )
            }
        }
    }
}
\`\`\`

| Gesture | Action | Property (each also needs \`isEditable = true\`) |
|---------|--------|----------|
| One-finger drag | Move over the parent's surface | \`isPositionEditable\`, default \`false\` |
| Two-finger twist | Rotate | \`isRotationEditable\`, default \`true\` |
| Two-finger pinch | Scale | \`isScaleEditable\`, default \`true\`, clamped to \`editableScaleRange\` |

In AR, the anchor takes the drag and follows the detected planes: \`AnchorNode(anchor, apply = { isEditable = true }) { ModelNode(…) }\`, with \`isPositionEditable\` left off on the model.

A touch on an editable node skips the camera manipulator. There is no built-in tap to select: see section 2.

## 2. Taps and Selection

Every node is touchable by default. Set \`onSingleTapConfirmed\` in \`apply\`, or listen on the whole scene with \`onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, node -> … })\`, where \`node\` is \`null\` for empty space.

\`\`\`kotlin
@Composable
fun MultiModelSelectionScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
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
\`state.allowsOffPolygonFloorDrag = true\` to slide past the edge up to 5 m away. An
estimated floor allows dragging up to 5 m with either setting. From SceneView 4.83.0 a soft
contact shadow is on by default; on 4.81 and 4.82, set \`state.showsContactShadow = true\`.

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
    val modelInstance = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/MaterialsVariantsShoe.glb")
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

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

1. **\`isEditable = true\`** — pinch and twist; for a drag, add \`isPositionEditable = true\` and a parent with a surface.
2. **Limits** — \`editableScaleRange\` in \`apply\`, no gesture detector to write.
3. **Taps** — \`onSingleTapConfirmed\` on the node (in \`apply\`) or \`rememberOnGestureListener(onSingleTapConfirmed = { e, node -> … })\` on the scene. Never a raw \`ACTION_UP\`.
4. **Automatic AR placement** — \`AutoPlacementScene\` with \`AutoPlacementModel\`.
5. **\`onTouchEvent\`** — last resort; return \`false\` for events you do not handle.
`);

// ─── Performance Tips ────────────────────────────────────────────────────────

export const PERFORMANCE_TIPS = withKotlinImports(`# SceneView Performance Optimization Guide

## 1. Model Optimization

### Polygon Budget

| Device Tier | Max Triangles | Max Draw Calls | Max Textures |
|-------------|--------------|----------------|--------------|
| Low-end     | 50K          | 20             | 8 x 512px    |
| Mid-range   | 100K         | 50             | 16 x 1024px  |
| High-end    | 300K+        | 100+           | 32 x 2048px  |

### LOD (Level of Detail)

There is no automatic LOD: the glTF loader ignores LOD extensions. Export two files and switch on the camera distance.

\`\`\`kotlin
import dev.romainguy.kotlin.math.length

val high = rememberModelInstance(modelLoader, "models/building_high.glb")
val low = rememberModelInstance(modelLoader, "models/building_low.glb")
val cameraNode = rememberCameraNode(engine)
var isFar by remember { mutableStateOf(false) }

SceneView(
    engine = engine,
    modelLoader = modelLoader,
    cameraNode = cameraNode,
    onFrame = { isFar = length(cameraNode.worldPosition) > 8f },
) {
    high?.let { ModelNode(modelInstance = it, scaleToUnits = 5f, isVisible = !isFar) }
    low?.let { ModelNode(modelInstance = it, scaleToUnits = 5f, isVisible = isFar) }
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

# Meshopt compression (quantized, fast to decode, supported by Filament)
npx @gltf-transform/cli optimize model.glb compressed.glb \\
    --compress meshopt

# Typical savings: 60-90% file size reduction
\`\`\`

## 2. Runtime Performance

### Engine and Loaders

Default \`rememberEngine()\` calls share one engine per process: each screen can call it. Create the loaders once per screen and pass them down, never inside a list item.

### Draw on Demand

\`SceneView\` stops drawing when nothing moves. Keep it that way: no \`FrameRatePolicy.Continuous()\` without a reason, and give \`onAnimationFrame\` a \`null\` when your motion ends.

### Limit Concurrent Model Loads

\`\`\`kotlin
// Supply these files in src/main/assets/ or use URLs from search_models.
val paths = listOf("models/chair.glb", "models/table.glb", "models/lamp.glb", "models/sofa.glb", "models/rug.glb")
// Load what is on screen, not the whole catalog.
paths.take(4).forEach { path ->
    rememberModelInstance(modelLoader, path)?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f) }
}
\`\`\`

## 3. Frustum Culling

Filament skips what is outside the camera view, per renderable, from the bounding boxes stored in the file. Break a large scene into several meshes instead of one giant mesh.

## 4. Several Copies of One Model

One \`ModelInstance\` belongs to **one** \`ModelNode\`. For copies that share the mesh data, load the instances together:

\`\`\`kotlin
@Composable
fun ForestScene() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val trees = remember(modelLoader) {
        modelLoader.createInstancedModel("models/tree.glb", count = 10)
    }

    SceneView(engine = engine, modelLoader = modelLoader) {
        trees.forEachIndexed { i, instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.5f,
                position = Position((i % 5) * 2.0f - 4.0f, 0f, (i / 5) * 2.0f - 1.0f),
            )
        }
    }
}
\`\`\`

## 5. Lighting Optimization

\`\`\`kotlin
// Limit shadow-casting lights — each adds a depth render pass
LightNode(
    type = LightManager.Type.DIRECTIONAL,
    apply = {
        intensity(30_000f)
        direction(0f, -1f, -1f)
        castShadows(true) // adds one depth pass
    }
)

// Use small HDR environments
val environmentLoader = rememberEnvironmentLoader(engine)
// Decoded off the main thread; null while it loads, or if the file is missing
val environment = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")
    ?: rememberEnvironment(environmentLoader)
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

## 7. Profiling

Record a system trace in the Android Studio Profiler, or with Perfetto:

\`\`\`bash
adb shell perfetto -o /data/misc/perfetto-traces/trace.perfetto-trace -t 5s gfx view sched freq
adb pull /data/misc/perfetto-traces/trace.perfetto-trace   # open it in https://ui.perfetto.dev
\`\`\`

### Key Metrics to Watch

| Metric | Target | Action if Over |
|--------|--------|----------------|
| Frame time | < 16.6ms (60fps) | Reduce polygons, textures |
| Draw calls | < 50 | Merge meshes, use instancing |
| GPU memory | < 256MB | Compress textures |
| Model load time | < 2s | Use Draco/Meshopt, smaller models |

## 8. Android GPU Inspector (AGI)

For detailed GPU profiling:

1. Install AGI from [developer.android.com/agi](https://developer.android.com/agi)
2. Enable GPU profiling in device developer options
3. Capture a frame: AGI shows exact GPU time per draw call
4. Identify bottlenecks: shader compilation, overdraw, texture sampling

## Key Takeaways

1. **Compress models** — Draco/Meshopt + KTX2 textures. Target 60-90% size reduction.
2. **Draw on demand** — keep the default \`frameRatePolicy\`.
3. **Limit loads** — max 3-4 concurrent \`rememberModelInstance\` calls.
4. **Frustum culling** — break scenes into multiple nodes for automatic culling.
5. **Copies** — one \`ModelInstance\` per \`ModelNode\`, from \`createInstancedModel(path, count)\`.
6. **Profile** — use Perfetto or AGI to find real bottlenecks, don't guess.
7. **Post-processing** — disable what you don't need (\`renderQuality = RenderQuality.Performance\`, or \`view.isPostProcessingEnabled = false\`).
`);
