/**
 * guides.ts
 *
 * Static content for the platform roadmap, best practices, and AR setup tools.
 */

import { ANDROID_TOOLCHAIN } from "./android-toolchain.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { withKotlinImports } from "./kotlin-imports.js";
import { SAMPLES } from "./samples.js";

// ─── Platform Roadmap ─────────────────────────────────────────────────────────

export const PLATFORM_ROADMAP = `# SceneView Multi-Platform Roadmap

## Current Status (v${LATEST_SCENEVIEW_RELEASE})

| Platform | Status | Artifact | Renderer |
|----------|--------|----------|----------|
| **Android (Compose)** | Stable | \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\` | Filament |
| **Android (AR)** | Stable | \`io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}\` | Filament + ARCore |
| **iOS (SwiftUI)** | End of life at 4.68.0 | SceneViewSwift SPM \`exact: "4.68.0"\` | RealityKit + ARKit |
| **macOS (SwiftUI)** | End of life at 4.68.0 | SceneViewSwift SPM (in Package.swift) | RealityKit |
| **visionOS (SwiftUI)** | End of life at 4.68.0 | SceneViewSwift SPM (in Package.swift) | RealityKit |
| **Flutter** | End of life at 4.68.0 | \`flutter_sceneview\` | Filament / RealityKit |
| **React Native** | End of life at 4.68.0 | \`@sceneview-sdk/react-native\` | Filament / RealityKit |
| **KMP Core** | Stable | \`io.github.sceneview:sceneview-core:${LATEST_SCENEVIEW_RELEASE}\` | N/A (shared logic) |

## Architecture: Native Renderers per Platform

\`\`\`
Android: Filament (OpenGL ES / Vulkan)
Apple:   RealityKit (Metal)
Shared:  sceneview-core (KMP) — math, collision, geometry, animations, physics
\`\`\`

KMP shares **logic**, not **rendering**. Each platform uses its native renderer.

## Android — What Ships Today

- **3D rendering** via Google Filament: PBR materials, HDR environments, glTF/GLB models, post-processing.
- **AR** via ARCore: plane detection, hit testing, anchors, cloud anchors, augmented images, depth, light estimation, point cloud.
- **Compose-native DSL**: all nodes are \`@Composable\` functions inside \`SceneView { }\` or \`ARSceneView { }\`.
- **Node types**: ModelNode, LightNode, AnchorNode, CameraNode, TextNode, TubeNode, ViewNode, PlaneNode, SphereNode, CylinderNode, CubeNode, DynamicSkyNode, FogNode, ReflectionProbeNode, PhysicsNode, BillboardNode, and more.

## Apple — End of life at 4.68.0 (SceneViewSwift)

No new releases. These examples are retained for existing users.

- **3D + AR** in SwiftUI via RealityKit — iOS 18+ / macOS 15+ / visionOS 2+
- Node types: ModelNode, AnchorNode, GeometryNode, LightNode, CameraNode, ImageNode, VideoNode, PhysicsNode, AugmentedImageNode
- PBR material system with textures
- Swift Package Manager distribution
- Consumable by: Swift native, Flutter (PlatformView), React Native (Fabric), KMP Compose (UIKitView)

## KMP Core (\`sceneview-core\`)

Shared Kotlin Multiplatform module providing:
- Collision system (Ray, Box, Sphere, Capsule, MeshCollider)
- Triangulation (Earcut, Delaunator)
- Geometry generation (Cube, Sphere, Cylinder, Plane, Path, Line, Shape)
- Animation (Spring, Property, Interpolation, SmoothTransform)
- Physics simulation
- Scene graph, math utilities

## Upcoming

- **Android XR spatial computing**
- **Web and Compose Multiplatform desktop** — continued development of maintained Alpha targets

These are not tied to a version number: \`4\` is the current major line, and \`5.0.0\` is a
deliberate milestone rather than an automatic bump.

## How to Stay Updated

- **GitHub:** https://github.com/sceneview/sceneview
- **Releases:** https://github.com/sceneview/sceneview/releases
- **Website:** https://sceneview.dev
`;

// ─── Best Practices ───────────────────────────────────────────────────────────

const PERFORMANCE_PRACTICES = `## Performance Best Practices

### Model Optimization
- **Use GLB over glTF** for production — GLB is a single binary file, faster to load than multi-file glTF.
- **Compress with Draco or Meshopt** — reduces model size by 70-90%. Filament supports both.
- **Limit polygon count** — aim for <100K triangles per model on mobile.
- **Texture size** — keep textures at 1024x1024 or smaller. Use KTX2 with Basis Universal compression.
- **Reduce draw calls** — merge meshes in your 3D editor. Each material = 1 draw call minimum.

### Runtime Performance
- **Use the remember functions** — \`rememberEngine()\`, \`rememberModelLoader(engine)\`, etc. Default \`rememberEngine()\` calls share one engine per process.
- **Limit simultaneous model loads** — \`rememberModelInstance\` is async, but loading 10+ models simultaneously can spike memory.
- **Draw on demand** — keep the default \`FrameRatePolicy.OnDemand()\`. Drive your own motion from \`onAnimationFrame\`, never from \`onFrame\`, which is only called after a frame was drawn.
- **One \`ModelInstance\` per \`ModelNode\`** — for copies, \`modelLoader.createInstancedModel(path, count)\`.
- **Profile with Android GPU Inspector** — Filament renders via OpenGL ES / Vulkan; AGI shows exactly where GPU time goes.

### Environment & Lighting
- **Use small HDR environments** — \`sky_2k.hdr\` (2K) is usually sufficient. 4K+ HDRs waste GPU memory on mobile.
- **Prefer \`ENVIRONMENTAL_HDR\`** for AR — gives the most realistic lighting but costs more. Use \`DISABLED\` if not needed.
- **Limit shadow-casting lights** — each shadow-casting light adds a depth render pass.
`;

const ARCHITECTURE_PRACTICES = `## Architecture Best Practices

### Compose Integration
- **Treat SceneView/ARSceneView like any Compose layout** — it participates in the Compose lifecycle. Don't fight it with imperative code.
- **State hoisting** — hoist anchor state, model selection, and UI state to the parent composable. The SceneView should be a pure renderer.
- **ViewModel for business logic** — keep your own data there (selected product, position to restore), never a node, a model instance, an engine or an ARCore anchor: they die with the composition.
- **Side effects** — use \`LaunchedEffect\` and \`DisposableEffect\` for async operations, not raw coroutines in composables.

### Project Structure
\`\`\`
app/
  src/main/
    assets/
      models/         # GLB/glTF files
      environments/   # HDR environment maps
      materials/      # Custom .filamat materials
    kotlin/
      ui/
        scene/
          SceneScreen.kt       # Compose screen with SceneView { }
          SceneViewModel.kt    # State management
        ar/
          ARScreen.kt          # Compose screen with ARSceneView { }
          ARViewModel.kt       # Anchor and session state
\`\`\`

### Error Handling
- **Always null-check \`rememberModelInstance\`** — it returns \`null\` while loading and if the asset fails to load.
- **Show loading indicators** — cover the SceneView with a loading overlay keyed on the model instance being null.
- **Handle AR session failures** — ARCore may not be installed or the device may not support AR. Check \`ArCoreApk.getInstance().checkAvailability(context)\`.
`;

const MEMORY_PRACTICES = `## Memory Management Best Practices

### Lifecycle Rules
- **Never call \`engine.destroy()\` manually** when using \`rememberEngine()\` — it handles cleanup on composition disposal.
- **Never call \`destroy()\` on nodes** created as composables — the composition lifecycle manages them.
- **Destroy order matters** for imperative code: MaterialInstance first, then Texture, then Engine. Reversing this causes SIGABRT.

### Reducing Memory Usage
- **Release unused model instances** — if you swap models, the old instance is released when recomposition removes its \`ModelNode\`.
- **Limit concurrent scenes** — each \`SceneView\` composable creates its own Filament View and Renderer. Avoid multiple visible scenes.
- **Watch for Bitmap leaks** — if loading textures from Bitmaps, ensure they are recycled after Filament consumes them.
- **Use \`rememberEnvironment\`** — it caches the HDR environment and releases it on disposal. Don't load environments in \`LaunchedEffect\`.
`;

const THREADING_PRACTICES = `## Threading Best Practices

### Android / Filament Threading Rules

### The Golden Rule
**All Filament JNI calls must run on the main thread.** This includes:
- \`modelLoader.createModelInstance()\`
- \`materialLoader.createMaterial()\`
- \`engine.createTexture()\`
- \`Texture.Builder().build(engine)\`
- Any \`engine.*\` call

### Safe Patterns
- **In composables:** Use \`rememberModelInstance(modelLoader, path)\` — it handles threading internally.
- **In a coroutine:** \`modelLoader.loadModelInstance(path)\` is a suspend function, returns \`null\` on failure, and makes its JNI calls on the main thread.
- **Manual threading:** Wrap in \`withContext(Dispatchers.Main) { }\`.

### Your Own Bytes
\`\`\`kotlin
import android.content.Context
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.utils.readBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun loadOwnBytes(context: Context, modelLoader: ModelLoader, path: String): FilamentInstance {
    // Reading the file can run on IO.
    val buffer = withContext(Dispatchers.IO) { context.assets.readBuffer(path) }
    // Every create* call reaches Filament: on another thread than Main, the app crashes (SIGABRT).
    return withContext(Dispatchers.Main) { modelLoader.createModelInstance(buffer) }
}
\`\`\`

### ARCore Threading
- \`Session.update()\` must run on the main thread (SceneView handles this via \`onSessionUpdated\`).
- \`createAnchorOrNull()\` on an ARCore hit from \`frame.hitTest(event)\` is safe on the main thread (gesture callbacks such as \`onSingleTapConfirmed\` run on main).
- Cloud anchor hosting/resolving is async — SceneView's \`CloudAnchorNode\` handles the callbacks correctly.

---

### Swift / RealityKit Threading Rules

**RealityKit is \`@MainActor\`-bound.** All entity mutations must happen on the main thread.

#### Safe Patterns (Swift)
- **In SwiftUI:** Use \`.task { }\` — it is \`@MainActor\`-isolated by default.
- **Standalone functions:** Annotate with \`@MainActor\` when modifying entities.
- **Model loading:** \`ModelNode.load()\` is \`async throws\` — call it with \`try await\` inside a \`.task { }\` block.

#### Anti-Patterns (Swift)
\`\`\`swift
// WRONG — detached task is not @MainActor
Task.detached {
    let model = try await ModelNode.load("car.usdz")
    model.entity.position = .init(x: 0, y: 1, z: 0) // Race condition!
}

// CORRECT — .task { } is @MainActor in SwiftUI
.task {
    do {
        let model = try await ModelNode.load("car.usdz")
        model.entity.position = .init(x: 0, y: 1, z: 0) // Safe — main actor
    } catch {
        print("Load failed: \\(error)")
    }
}
\`\`\`
`;

export const BEST_PRACTICES: Record<string, string> = {
  all: [
    "# SceneView Best Practices\n",
    PERFORMANCE_PRACTICES,
    ARCHITECTURE_PRACTICES,
    MEMORY_PRACTICES,
    THREADING_PRACTICES,
  ].join("\n---\n\n"),
  performance: `# SceneView Best Practices\n\n${PERFORMANCE_PRACTICES}`,
  architecture: `# SceneView Best Practices\n\n${ARCHITECTURE_PRACTICES}`,
  memory: `# SceneView Best Practices\n\n${MEMORY_PRACTICES}`,
  threading: `# SceneView Best Practices\n\n${THREADING_PRACTICES}`,
};

// ─── AR Setup Guide ───────────────────────────────────────────────────────────

// ─── Troubleshooting Guide ────────────────────────────────────────────────────

export const TROUBLESHOOTING_GUIDE = withKotlinImports(`# SceneView Troubleshooting Guide

## Common Crashes

### SIGABRT / Native Crash on Destroy
**Cause:** Destroying Filament resources in wrong order or from wrong thread.
**Fix:**
- Never call \`engine.destroy()\` manually when using \`rememberEngine()\`
- Never call \`node.destroy()\` on composable nodes — Compose handles lifecycle
- If using imperative API: destroy MaterialInstance before Texture, then Engine last
- All Filament calls must be on the main thread

### Model Not Showing / Invisible
**Check list:**
1. \`rememberModelInstance\` returns null while loading — are you null-checking it?
2. Is the model path correct? Assets go in \`src/main/assets/models/\`
3. Is \`scaleToUnits\` too small or too large? Try \`1.0f\`
4. Is the camera pointing at the model? The default one is at (0, 0.4, 2.75) and looks at the origin: try \`centerOrigin = Position(0f, 0f, 0f)\`
5. Is it black? \`SceneView\` has lights and a neutral environment by default: check that you did not pass \`mainLightNode = null\` or an \`environment\` without an indirect light

### AR Camera Feed Shows but No Planes Detected
**Fix:**
- Point the device at a textured surface (plain white walls are hard to track)
- Check \`planeFindingMode\` is not \`DISABLED\`
- Wait 2-3 seconds for ARCore to initialize tracking

### "ARCore not installed" on Device
**Fix:**
- Ensure \`<meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />\` is in manifest (with \`xmlns:tools\` on \`<manifest>\`: arsceneview declares "optional", so the merge fails without the override)
- Install Google Play Services for AR from Play Store
- Some emulators don't support ARCore — test on a real device

### Gradle Sync or Build Fails

${ANDROID_TOOLCHAIN}

## Performance Issues

### Low FPS / Jank
- Reduce model polygon count (< 100K triangles)
- Use KTX2 compressed textures (1024x1024 max)
- Keep the default \`FrameRatePolicy.OnDemand()\`
- Lighten or disable post-processing if not needed: \`SceneView(renderQuality = RenderQuality.Performance)\`, or \`view.isPostProcessingEnabled = false\` on the Filament \`View\`
- Profile with Android GPU Inspector

### High Memory Usage
- Limit concurrent model loads (max 3-4 simultaneously)
- Use smaller HDR environments (2K, not 4K)
- Release unused environments: let them leave composition

## AR-Specific Issues

### Anchor Drift / Objects Moving
- Use \`AnchorNode\` instead of setting \`worldPosition\` manually
- ARCore anchors are world-locked; plain nodes follow the coordinate system which shifts during tracking
- For persistent anchors across sessions, use \`CloudAnchorNode\`

### AR Objects Too Bright / Overexposed
- \`ENVIRONMENTAL_HDR\` drives the main light and the environment from the camera: do not add your own directional light on top
- Leave \`cameraExposure\` at \`null\`

### Augmented Images Not Detected
- Image must be >= 300x300 pixels with good contrast and detail
- Specify physical width when registering: \`addImage("name", bitmap, 0.15f)\` (meters)
- Only one image database per session — add all images before starting

---

## iOS-Specific Issues (SceneViewSwift)

### Model Not Showing in SceneView
**Check list:**
1. For GLB/glTF, use \`ModelNode.load\` with SceneViewSwift 4.65.0 or later. Include any external buffers and images with a bundled model. A remote model must be self-contained. RealityKit loads USDZ and .reality.
2. Is \`ModelNode.load()\` called with \`try await\`? It's async — if you forget \`await\`, the model won't load.
3. Are you adding \`.entity\` (not the wrapper)? \`root.addChild(model.entity)\`, not \`root.addChild(model)\`.
4. Check the model path — it must be in the app bundle (add to Xcode project, ensure "Copy Bundle Resources" includes it).
5. Is the model too large or too small? Try \`.scaleToUnits(1.0)\`.

### AR Camera Shows Black Screen (iOS)
**Fix:**
- Check Info.plist has \`NSCameraUsageDescription\` — without it the app crashes or shows a black screen.
- Ensure the device supports AR: \`ARWorldTrackingConfiguration.isSupported\`.
- Test on a real device — the simulator does not support ARKit camera.

### ARSceneView Crash on macOS / visionOS
**Fix:**
- \`ARSceneView\` uses \`ARView\` which is iOS-only. Use \`SceneView\` for 3D on macOS/visionOS.
- For visionOS AR, use \`ARKitSession\` with \`RealityView\` directly.

### Swift Concurrency Warnings
**Fix:**
- "Non-sendable type" on a node means it crosses an actor boundary: RealityKit entities are main-actor-bound. Create and change nodes on the main actor.
- Always load models inside \`.task { }\` (which is \`@MainActor\`) or annotate functions with \`@MainActor\`.

### SPM Package Resolution Fails
**Fix:**
- Ensure Xcode 26.0+ (required for the iOS 18 / visionOS 2 targets and Swift 6).
- Clean derived data: Xcode → Product → Clean Build Folder, then File → Packages → Reset Package Caches.
- Check the URL is exactly: \`https://github.com/sceneview/sceneview\`

### Image Tracking Not Working (iOS)
**Fix:**
- Reference images need high contrast and detail — avoid solid colors or simple patterns.
- Specify \`physicalWidth\` in meters when creating the reference image.
- Only one set of detection images per AR session configuration.
- The image must be physically present and visible to the camera — screenshots don't track well.
`);

export const AR_SETUP_GUIDE =
  withKotlinImports(`# SceneView AR — Complete Setup Guide (Android + iOS)

---

# Android AR Setup (ARCore + Filament)

## 1. Gradle Dependencies

\`\`\`kotlin
// build.gradle.kts (app module)
dependencies {
    implementation("io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}")
    // arsceneview includes sceneview transitively — no need to add both
}
\`\`\`

## 2. AndroidManifest.xml

\`\`\`xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- Required: camera access for AR -->
    <uses-permission android:name="android.permission.CAMERA" />

    <!-- Required: declares AR hardware dependency -->
    <uses-feature android:name="android.hardware.camera.ar" android:required="true" />

    <!-- Optional: internet for cloud anchors -->
    <uses-permission android:name="android.permission.INTERNET" />

    <!-- Required ONLY if you use Geospatial / Streetscape / Cloud Anchors.
         Geospatial mode throws FineLocationPermissionNotGrantedException at
         configure() time without this — request at runtime BEFORE mounting
         ARSceneView (see Cloud setup section below). -->
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />

    <application>
        <!-- Required: tells Play Store this app needs ARCore -->
        <!-- Use "required" to block installs on non-AR devices -->
        <!-- Use "optional" to allow install but degrade gracefully -->
        <!-- arsceneview declares "optional": overriding it needs xmlns:tools="http://schemas.android.com/tools" on <manifest> -->
        <meta-data android:name="com.google.ar.core" android:value="required" tools:replace="android:value" />

        <!-- Required ONLY for Cloud Anchors / Geospatial / Streetscape.
             Inject via manifestPlaceholders in app/build.gradle (read from
             ARCORE_API_KEY env var or local.properties — never hardcode). -->
        <meta-data android:name="com.google.android.ar.API_KEY"
                   android:value="\${arcoreApiKey}" />
    </application>
</manifest>
\`\`\`

### ARCore Cloud API key — needed for Cloud Anchors / Geospatial / Streetscape

The three Cloud features above hit Google's ARCore backend. Without a configured key, plain
plane-finding / hit-testing / face mesh / image detection still work — only Cloud features fail.

Setup once on a Google Cloud project:

1. Enable the ARCore API: <https://console.cloud.google.com/apis/library/arcore.googleapis.com>
2. Activate billing (Geospatial endpoints are paid; free tier is generous for dev/test).
3. Create an API key restricted to your Android package + signing SHA-1.

With an API key, Google keeps a Cloud Anchor 24 hours at most. Longer, up to 365 days, needs keyless
authorization, which replaces the key: an OAuth client ID for each signing key, and
\`com.google.android.gms:play-services-auth\` in the dependencies
(<https://developers.google.com/ar/develop/authorization?platform=android>).

Inject the key at build time via \`app/build.gradle\` (key never committed):

\`\`\`groovy
android.defaultConfig {
    def key = System.getenv("ARCORE_API_KEY") ?: ""
    if (key.isEmpty()) {
        def f = rootProject.file("local.properties")
        if (f.exists()) {
            def p = new Properties(); f.withInputStream { p.load(it) }
            key = p.getProperty("ARCORE_API_KEY", "")
        }
    }
    manifestPlaceholders["arcoreApiKey"] = key
}
\`\`\`

### AR Required vs Optional

| Value | Behavior |
|-------|----------|
| \`"required"\` | App only visible in Play Store on ARCore-supported devices. ARCore auto-installed. |
| \`"optional"\` | App visible to all devices. You must check ARCore availability at runtime. |

For optional AR, check availability before showing AR features:
\`\`\`kotlin
val availability = ArCoreApk.getInstance().checkAvailability(context)
if (availability.isSupported) { /* show AR */ }
\`\`\`

## 3. Place a Model Automatically

Use \`AutoPlacementScene\` with \`AutoPlacementModel\`. It places the asset at its authored size
(\`scaleToUnits = null\`, **Actual size**; a model longer than 10 m first shows fitted into 1 m)
and takes gestures anywhere on screen.
After 600 ms of tracked search without a usable plane, \`SURFACE\` tries an estimated floor.
The model can ease onto a plane or a refined world anchor. After five seconds of eligible
tracking time without a match, it keeps its estimated height. Use \`result.planeOrNull\`
even when \`state.isSettled\` is true. Set \`state.estimatedFallbackMillis = null\` to wait
for a detected surface. Use \`surface = PlacementSurface.WALL\` for walls.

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

## 4. Custom AR Session Configuration

Use \`AutoPlacementScene\`'s \`sessionConfiguration\` and \`onSessionUpdated\` for ARCore access,
and \`sceneContent\` for nodes independent of placement. With no callback, the surface
guide requests supported depth for the marks and keeps it until the session closes. Set
\`state.showsPlaneGuide = false\` from the start to opt out.
A surface callback starts with depth disabled. For model occlusion, explicitly request
depth and enable \`cameraStream.isDepthOcclusionEnabled\`.

Use \`ARSceneView\` directly for a custom cursor or image tracking. Its marks receive no
shadows. Add one \`ShadowReceiverPlane\` per tracked plane for light-driven shadows.

\`\`\`kotlin
import android.graphics.BitmapFactory
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Config
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.scene.SceneUnderstanding

val context = LocalContext.current

ARSceneView(
    engine = engine,
    modelLoader = modelLoader,
    sceneUnderstanding = SceneUnderstanding(occlusion = true),
    sessionConfiguration = { session, config ->

        // ── Depth ─────────────────────────────────────────────
        // Request depth explicitly. SceneUnderstanding enables camera occlusion above.
        config.depthMode =
            if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                Config.DepthMode.AUTOMATIC
            else Config.DepthMode.DISABLED

        // ── Light Estimation ──────────────────────────────────
        // ENVIRONMENTAL_HDR: most realistic (reflects real lighting on models)
        // AMBIENT_INTENSITY: lighter weight, just brightness + color temp
        // DISABLED: no lighting adjustment
        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR

        // ── Plane Detection ───────────────────────────────────
        // HORIZONTAL: floors, tables
        // VERTICAL: walls
        // HORIZONTAL_AND_VERTICAL: both
        config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL

        // ── Instant Placement ─────────────────────────────────
        // Allows placing objects before planes are fully detected
        config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP

        // ── Cloud Anchors ─────────────────────────────────────
        // Required for cross-device persistent anchors
        config.cloudAnchorMode = Config.CloudAnchorMode.ENABLED

        // ── Augmented Images ──────────────────────────────────
        // Register reference images for detection
        val imageDb = AugmentedImageDatabase(session)
        val poster = context.assets.open("images/poster.jpg").use(BitmapFactory::decodeStream)
        imageDb.addImage("poster", poster, 0.15f) // 15cm physical width
        config.augmentedImageDatabase = imageDb

        // ── Focus Mode ────────────────────────────────────────
        config.focusMode = Config.FocusMode.AUTO
    }
) {
    // AR content goes here
}
\`\`\`

## 5. Other AR Patterns

### Surface Cursor (HitResultNode)
\`\`\`kotlin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize

var viewSize by remember { mutableStateOf(IntSize.Zero) }

ARSceneView(
    modifier = Modifier.fillMaxSize().onSizeChanged { viewSize = it },
    engine = engine,
    modelLoader = modelLoader,
) {
    // xPx and yPx are required: the screen point the cursor follows, here the center.
    if (viewSize != IntSize.Zero) {
        HitResultNode(
            xPx = viewSize.width / 2f,
            yPx = viewSize.height / 2f,
            apply = { isTouchable = false },
        ) {
            modelInstance?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 0.3f)
            }
        }
    }
}
\`\`\`

### Augmented Image Detection
\`\`\`kotlin
import android.graphics.BitmapFactory
import com.google.ar.core.AugmentedImage
import io.github.sceneview.ar.arcore.addAugmentedImage
import io.github.sceneview.ar.arcore.getUpdatedAugmentedImages

val context = LocalContext.current
var images by remember { mutableStateOf<Map<String, AugmentedImage>>(emptyMap()) }

ARSceneView(
    engine = engine,
    sessionConfiguration = { session, config ->
        val poster = context.assets.open("images/poster.jpg").use(BitmapFactory::decodeStream)
        config.addAugmentedImage(session, "poster", poster)
    },
    onSessionUpdated = { _, frame ->
        frame.getUpdatedAugmentedImages().forEach { img ->
            images = images + (img.name to img)
        }
    }
) {
    for ((name, image) in images) {
        key(name) {
            AugmentedImageNode(augmentedImage = image) {
                // One instance for each image: two nodes cannot share one.
                rememberModelInstance(modelLoader, "models/character.glb")?.let {
                    ModelNode(modelInstance = it, scaleToUnits = 0.1f)
                }
            }
        }
    }
}
\`\`\`

## 6. Permissions

In a ComponentActivity, SceneView's default permission handler requests camera access
when the AR scene starts. The library manifest supplies the camera permission declaration.
The AR scene shows recovery controls if access is denied.

---

# iOS AR Setup (ARKit + RealityKit)

> **End of life:** SceneViewSwift 4.68.0 (November 2026) is the last release. No new releases; published versions stay installable. Do not start new code on it. See https://github.com/sceneview/sceneview/blob/main/DEPRECATION.md

## 1. SPM Dependency

\`\`\`swift
.package(url: "https://github.com/sceneview/sceneview", exact: "4.68.0")
\`\`\`

## 2. Info.plist — Camera Permission

\`\`\`xml
<key>NSCameraUsageDescription</key>
<string>This app uses the camera for augmented reality.</string>
\`\`\`

Without this entry, the app will crash on camera access.

## 3. Minimum Platform

AR requires **iOS 18.0+**. ARKit is not available on macOS or visionOS via \`ARSceneView\` (visionOS uses \`ARKitSession\` directly).

## 4. Basic AR Template

\`\`\`swift
import SwiftUI
import SceneViewSwift
import RealityKit

struct MyARView: View {
    @State private var model: ModelNode?

    var body: some View {
        ARSceneView(
            planeDetection: .horizontal,
            showCoachingOverlay: true,
            onTapOnPlane: { position, arView in
                guard let model else { return }
                let anchor = AnchorNode.world(position: position)
                anchor.add(model.entity.clone(recursive: true))
                arView.scene.addAnchor(anchor.entity)
            }
        )
        .edgesIgnoringSafeArea(.all)
        .task {
            model = try? await ModelNode.load("models/object.usdz")
            model?.scaleToUnits(0.3)
        }
    }
}
\`\`\`

## 5. AR Configuration Options

| Parameter | Options | Default |
|-----------|---------|---------|
| \`planeDetection\` | \`.none\`, \`.horizontal\`, \`.vertical\`, \`.both\` | \`.horizontal\` |
| \`showPlaneOverlay\` | \`true\` / \`false\` | \`true\` |
| \`showCoachingOverlay\` | \`true\` / \`false\` | \`true\` |
| \`imageTrackingDatabase\` | \`Set<ARReferenceImage>?\` | \`nil\` |

## 6. Image Tracking (iOS)

\`\`\`swift
let images = AugmentedImageNode.createImageDatabase([
    AugmentedImageNode.ReferenceImage(
        name: "poster",
        cgImage: UIImage(named: "poster_ref")!.cgImage!,
        physicalWidth: 0.3
    )
])

ARSceneView(
    imageTrackingDatabase: images,
    onImageDetected: { name, anchor, arView in
        let cube = GeometryNode.cube(size: 0.1, color: .blue)
        anchor.add(cube.entity)
        arView.scene.addAnchor(anchor.entity)
    }
)
\`\`\`
`);
