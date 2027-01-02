/** The platform roadmap, the best practices, the troubleshooting guide and the AR setup guide. */

import { ANDROID_TOOLCHAIN } from "./android-toolchain.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { withKotlinImports } from "./kotlin-imports.js";
import { ANDROID_AR_EXISTING_APP } from "./platform-setup.js";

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
- **Always null-check \`rememberModelInstance\`** — it returns \`null\` during the first load and if the asset fails to load. For a new path it returns the previous model until the new one is ready.
- **Show loading indicators** — cover the SceneView with a loading overlay keyed on the model instance being null. To see \`null\` again when the path changes, wrap the call: \`key(path) { rememberModelInstance(modelLoader, path) }\`.
- **Handle AR session failures** — \`ARSceneView\` offers to install a missing ARCore. \`onARCoreAvailability\` gives \`ARCoreAvailability.Unsupported\` on a phone that cannot run it: show the model in \`SceneView { }\` there.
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
- **In a coroutine** use \`modelLoader.loadModelInstance(path)\`. It makes JNI calls on the main thread. If the read fails, check \`loadModelInstance\` and \`loadModel\` for \`null\`, or \`loadInstancedModel\` for an empty list. Use \`awaitModelInstance\` for the main file's \`IOException\`.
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
- \`ARSceneView(onTap = { hit -> hit.createAnchorOrNull()?.let { anchor = it } })\` runs on the main thread. Use the hit during the callback.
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
- \`ARSceneView\` offers the installation itself. arsceneview already declares the \`com.google.ar.core\` meta-data: do not add a second one
- Install Google Play Services for AR from Play Store
- Some emulators don't support ARCore — test on a real device

### Gradle Sync or Build Fails

${ANDROID_TOOLCHAIN}

## Performance Issues

### Low FPS / Jank
- Reduce model polygon count (< 100K triangles)
- Use KTX2 compressed textures (1024x1024 max)
- Keep the default \`FrameRatePolicy.OnDemand()\`
- On Android 4.89+, try \`SceneView(renderQuality = RenderQuality.Adaptive)\` for slow drags with \`@OptIn(ExperimentalSceneViewApi::class)\`. The next touch can start at a lower resolution. Release restores full detail. For several 3D scenes, provide \`LocalRenderQuality\`. AR ignores it.
- Lighten the rendering: \`SceneView(renderQuality = RenderQuality.Performance)\` turns shadows, SSAO and bloom off and adds dynamic resolution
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

### AR Objects Too Bright, All White, or Too Dark in the Room
- \`ENVIRONMENTAL_HDR\` drives the main light and the environment from the camera: do not add your own directional light on top
- Remove \`cameraExposure\` if objects turn white. In 4.86+, use \`objectExposure\` in stops on \`ARSceneView\` or \`AutoPlacementScene\`. Try \`1f\` for twice the exposure, \`-1f\` for half. See \`get_sample("camera-exposure")\`.

### AR Camera Image Too Dark
- No exposure setting changes it: ARCore sets the phone's camera by itself. Turn on the torch with \`flashMode = Config.FlashMode.TORCH\`, or brighten the final picture with a \`ColorGrading\`: https://sceneview.dev/docs/recipes/camera-exposure/#brighten-the-camera-image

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

export const AR_SETUP_GUIDE = withKotlinImports(ANDROID_AR_EXISTING_APP);
