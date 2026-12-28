import { ANDROID_TOOLCHAIN } from "./android-toolchain.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { withKotlinImports } from "./kotlin-imports.js";
/**
 * debug-issue.ts
 *
 * Targeted debugging guide for common SceneView issues.
 * Given a symptom, returns a focused diagnostic checklist.
 */

export type DebugCategory =
  | "model-not-showing"
  | "ar-not-working"
  | "crash"
  | "performance"
  | "build-error"
  | "black-screen"
  | "lighting"
  | "gestures"
  | "ios"
  | "web"
  | "material"
  | "animation";

export const DEBUG_CATEGORIES: DebugCategory[] = [
  "model-not-showing",
  "ar-not-working",
  "crash",
  "performance",
  "build-error",
  "black-screen",
  "lighting",
  "gestures",
  "ios",
  "web",
  "material",
  "animation",
];

const DEBUG_GUIDES: Record<DebugCategory, { title: string; guide: string }> = {
  "model-not-showing": {
    title: "Model Not Showing / Invisible",
    guide: `## Debugging: Model Not Showing

### Quick Diagnostic Checklist

1. **Is \`rememberModelInstance\` returning null?**
   - It returns \`null\` while loading AND if the file fails to load. A failure is logged.
   - To tell them apart: \`rememberModelLoadState(modelLoader, path)\` is \`Loading\`, \`Ready\` or \`Failed\`, with the \`error\`.
   - Show a loading indicator while null.

2. **Is the asset path correct?**
   - Assets must be in \`src/main/assets/\` (not \`res/\`)
   - Path is relative to assets root: \`"models/chair.glb"\` (no leading slash)
   - Check file extension: \`.glb\` or \`.gltf\` (case-sensitive on Android)

3. **Did it show once, then vanish?**
   - A \`ModelInstance\` belongs to one \`ModelNode\`: a second node on the same instance takes the model away from the first. Call \`rememberModelInstance\` once per node.
   - In AR, wrap the content of each anchor in \`key(anchor) { … }\`.

4. **Is the model too small or too large?**
   - glTF units are meters. A model authored in millimeters is 1000 times too big, and the camera ends up inside it.
   - Try \`scaleToUnits = 1.0f\` to fit it in a 1 m cube.

5. **Is the camera pointing at the model?**
   - The default camera is at (0, 0.4, 2.75) and looks at the origin.
   - \`centerOrigin = Position(0f, 0f, 0f)\` on ModelNode centers a model whose pivot is elsewhere.
   - Or move the camera: \`cameraNode = rememberCameraNode(engine) { position = Position(0f, 1f, 3f); lookAt(Position(0f, 0f, 0f)) }\`

6. **Is it there, but black?**
   - \`SceneView\` already has a key light and a neutral environment: adding a \`LightNode\` is optional.
   - A black model means one was replaced: \`mainLightNode = null\`, or an \`environment\` without an indirect light.

7. **Is the SceneView composable actually visible?**
   - Check Modifier: \`Modifier.fillMaxSize()\` — not \`Modifier.size(0.dp)\` or hidden behind another composable.

8. **Is the GLB file valid?**
   - Test in https://gltf-viewer.donmccurdy.com/

### Minimal Working Example

If this shows the model, the issue is in your code.

\`\`\`kotlin
import android.util.Log

@Composable
fun DebugModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/YOUR_FILE.glb")
    Log.d("SceneView", "Model loaded: \${modelInstance != null}")

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
    ) {
        modelInstance?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                centerOrigin = Position(0f, 0f, 0f),
            )
        }
    }
}
\`\`\``,
  },

  "ar-not-working": {
    title: "AR Not Working",
    guide: `## Debugging: AR Not Working

### Quick Diagnostic Checklist

1. **Camera permission granted?**
   - The library declares \`CAMERA\`: in a \`ComponentActivity\`, \`ARSceneView\` asks for it and shows a recovery card when it is denied. Do not write your own request.
   - \`permissionHandler = null\` turns that off.

2. **ARCore installed?**
   - \`ARSceneView\` offers to install or update it. Do not catch ARCore exceptions nor call \`requestInstall\`.
   - \`onARCoreAvailability\` says why AR cannot start. \`ARCoreAvailability.Unsupported\`: this phone never will, show the model in \`SceneView { }\` (\`get_sample("ar-without-arcore")\`).
   - Emulators need Google Play Services for AR manually installed.

3. **Manifest correct?**
   \`arsceneview\` already declares the \`CAMERA\` permission and the \`com.google.ar.core\` meta-data, as "optional". Add only this, so phones without AR can still install the app:
   \`\`\`xml
   <uses-feature android:name="android.hardware.camera" android:required="false" />
   <uses-feature android:name="android.hardware.camera.ar" android:required="false" />
   \`\`\`
   A second \`com.google.ar.core\` meta-data with another value fails the manifest merge. Only an app that is useless without AR overrides it: \`android:value="required" tools:replace="android:value"\`.

   **For Cloud Anchors / Geospatial / Streetscape**, also add:
   \`\`\`xml
   <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
   <application>
       <meta-data android:name="com.google.android.ar.API_KEY"
                  android:value="\${arcoreApiKey}" />
   </application>
   \`\`\`
   …with \`manifestPlaceholders["arcoreApiKey"] = System.getenv("ARCORE_API_KEY") ?: ""\` in
   \`app/build.gradle\`. Without the API key the backend handshake returns no data; without
   the location permission \`Session.configure(GeospatialMode.ENABLED)\` throws
   \`FineLocationPermissionNotGrantedException\`.

4. **Planes not detecting?**
   - Point at a **textured surface** (not plain white walls).
   - Wait 2-3 seconds for ARCore to initialize.
   - Check \`planeFindingMode\` is not \`DISABLED\`.
   - Ensure good lighting — ARCore struggles in dim conditions.

5. **Objects not appearing on tap?**
   - Is the tap wired up? Use \`onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, node -> if (node == null) … })\` on \`ARSceneView\`, not a raw \`ACTION_UP\` in \`onTouchEvent\` (that also fires when a drag or a pinch ends, and returning \`true\` swallows the model's gestures).
   - Is \`latestFrame\` set? Keep it from \`onSessionUpdated = { _, frame -> latestFrame = frame }\`.
   - Are you creating an anchor? Hit-test that ARCore \`Frame\` (\`latestFrame?.hitTest(event)\`), keep the first in-polygon \`com.google.ar.core.Plane\` hit and call \`createAnchorOrNull()\` on it (\`import io.github.sceneview.ar.arcore.createAnchorOrNull\`). The scene-level \`hitResult\` of \`onTouchEvent\` is a scene-node hit with no \`createAnchor()\`.
   - Is the model loaded? Check \`rememberModelInstance\` is not null.

6. **Anchor drift / objects moving?**
   - ALWAYS use \`AnchorNode(anchor = ...)\` — never set \`worldPosition\` manually.
   - ARCore's coordinate system shifts during tracking; anchors compensate.
   - Floating above the floor, or sunk into it: the pivot of the file is not at its base. \`centerOrigin = Position(0f, -1f, 0f)\` on \`ModelNode\` puts the bottom of the model on the anchor. \`AutoPlacementModel\` does it for you.

7. **Testing on emulator?**
   - ARCore emulator support is limited. Test on a real device.
   - If using emulator: Extended Controls > Virtual Sensors > enable AR.

### Read the Failure

Use \`onSessionFailure = { failure -> … }\` on \`ARSceneView\` (a typed \`ARSessionFailure\`) and \`onTrackingFailureChanged\`. A device without ARCore support shows the built-in availability card.`,
  },

  crash: {
    title: "Crash / SIGABRT / Native Error",
    guide: `## Debugging: Crashes

### SIGABRT / Native Crash

**Most common cause:** Filament resource lifecycle violation.

#### 1. Wrong thread
- ALL Filament JNI calls must be on the **main thread**.
- Check for \`Dispatchers.IO\` or \`Dispatchers.Default\` near Filament calls.
- Fix: wrap in \`withContext(Dispatchers.Main) { ... }\`

#### 2. Wrong destroy order
- The \`remember*\` helpers and the node composables destroy what they create: do not destroy it yourself.
- If imperative, destroy a MaterialInstance before its Texture: \`materialLoader.destroyMaterialInstance(mi)\` then \`engine.safeDestroyTexture(tex)\`. The Engine goes last.

#### 3. Double destroy
- Never call \`engine.destroy()\` on a \`rememberEngine()\` engine, nor \`node.destroy()\` on a composable node.

#### 4. Accessing destroyed resources
- If a composable leaves the tree, its nodes are destroyed.
- Do not keep a node or a model instance in a ViewModel or a singleton.

### Native Crash in AR, Outside Filament

The backtrace names \`libarcore_c.so\`, often on the thread \`ms_depth\`: the depth mode changed while
the camera ran. Update to SceneView 4.82.1 or later: it leaves ARCore in its depth mode until it is
safe to change it. Before that version:
- Hiding the plane marks switches depth off in 4.81.0 and 4.82.0, for example with
  \`planeRenderer = anchor == null\`. Pass \`planeDepthOcclusion = false\` from the start.
- Never change a \`depthMode\` that runs, to \`DISABLED\` or between \`AUTOMATIC\` and
  \`RAW_DEPTH_ONLY\`: wrap the scene in \`key(depthMode) { … }\`.
  Pausing the session around \`configure()\` does not prevent the crash.

### NullPointerException

- \`rememberModelInstance\` returns null while loading — always null-check.
- \`latestFrame?.hitTest(event)\` returns an empty list when no surface is hit — chain \`?.firstOrNull { … }?.createAnchorOrNull()\` instead of indexing \`[0]\`.

### Out of Memory

- Large models (>100K triangles) on old devices → reduce poly count.
- Multiple 4K HDR environments → use 2K or smaller.

### Threading Crashes (most common)

| Symptom | Cause | Fix |
|---------|-------|-----|
| SIGABRT on model load | \`modelLoader.createModel*\` on IO thread | Use \`rememberModelInstance\`, or \`modelLoader.loadModelInstance(path)\` in a coroutine |
| SIGABRT on texture create | \`Texture.Builder\` on background thread | Move to main thread |
| SIGABRT on material load | \`materialLoader.createMaterial\` on IO thread | Call it on the main thread |

### Diagnostic Steps

1. Read the native reason printed just above the backtrace:
   \`\`\`
   adb logcat | grep -iE "filament|panic|fatal signal|libarcore"
   \`\`\`

2. Run with the Android Studio memory profiler to detect leaks.`,
  },

  performance: {
    title: "Performance Problems",
    guide: `## Debugging: Performance

### Measuring Performance

1. **Log the FPS.** \`onFrame\` receives a timestamp, not a duration: compare two of them. \`SceneView\` draws on demand, so a still scene reports no frame at all, which is normal.
   \`\`\`kotlin
   import android.util.Log

   val lastFrame = remember { longArrayOf(0L) }
   SceneView(
       engine = engine,
       frameRatePolicy = FrameRatePolicy.Continuous(), // only while measuring
       onFrame = { now ->
           if (lastFrame[0] != 0L) Log.d("FPS", "%.1f".format(1e9 / (now - lastFrame[0])))
           lastFrame[0] = now
       },
   )
   \`\`\`

2. **Android GPU Inspector** — shows exactly where GPU time goes.
3. **Android Studio Profiler** — CPU and memory usage.

### Common Performance Issues

#### Low FPS (<30)

| Cause | Fix |
|-------|-----|
| High poly model (>100K tris) | Reduce in Blender, use Draco/Meshopt compression |
| Uncompressed textures | Use KTX2 with Basis Universal, max 1024x1024 |
| Too many draw calls | Merge meshes in 3D editor (1 material = 1 draw call) |
| A scene that never stops drawing | Keep the default \`FrameRatePolicy.OnDemand()\`, and set \`onAnimationFrame\` to \`null\` when the motion ends |
| Shadows, SSAO and bloom at full quality | \`SceneView(renderQuality = RenderQuality.Performance)\` turns them off and adds dynamic resolution |
| Shadow-casting lights | Each shadow light = extra depth pass. Limit to 1-2. |

#### High Memory (>500MB)

| Cause | Fix |
|-------|-----|
| 4K HDR environments | Use 2K (\`sky_2k.hdr\`) |
| Multiple scenes | Each \`SceneView\` = separate Filament View + Renderer |
| Unreleased models | Let unused models leave composition (auto-cleanup) |
| Bitmap texture leaks | Recycle bitmaps after Filament consumes them |
| Concurrent model loads | Max 3-4 simultaneous \`rememberModelInstance\` calls |

#### Model Optimization Checklist

- [ ] GLB format (not glTF multi-file)
- [ ] <100K triangles per model
- [ ] Textures <=1024x1024
- [ ] KTX2 compressed textures (Basis Universal)
- [ ] Draco or Meshopt mesh compression
- [ ] Single material per mesh where possible
- [ ] Remove unused animations / morph targets`,
  },

  "build-error": {
    title: "Build / Gradle Errors",
    guide: `## Debugging: Build Errors

### Toolchain

${ANDROID_TOOLCHAIN}

### "Cannot resolve io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}"

Check repositories in \`settings.gradle.kts\`:
\`\`\`kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
\`\`\`

### "Duplicate class" Errors

SceneView brings Filament. Remove your own \`com.google.android.filament\` dependencies.`,
  },

  "black-screen": {
    title: "Black Screen / No Rendering",
    guide: `## Debugging: Black Screen

### AR Black Screen

1. **Camera permission not granted.** \`ARSceneView\` asks for it and shows a recovery card, unless you passed \`permissionHandler = null\`.

2. **ARCore not initialized** — takes 1-2 seconds.
   - Show a loading overlay until first frame.

3. **Device camera in use** — another app or the system camera is using it.
   - Close other camera apps.

### 3D Black Screen

1. **The model is not there** — the most common cause. \`rememberModelInstance\` returns \`null\` while the file loads, and also when it is missing: the scene then draws its black background and nothing else. Check that the path exists under \`src/main/assets/\`, without that prefix in the code, and read \`rememberModelLoadState(modelLoader, path)\`: \`Failed\` holds the error. To rule the file out, load \`"https://sceneview.dev/models/platforms/SheenChair.glb"\` instead.

2. **No skybox** — with the default environment the background is black and the model is lit. To see what Compose draws behind the view, pass \`stage = SceneStage.Studio\` (4.84). It does nothing beside \`environment\`, \`isOpaque\`, a light, \`cameraNode\` or \`cameraManipulator\`: there, pass both \`surfaceType = SurfaceType.TextureSurface\` and \`isOpaque = false\`.

3. **Camera inside the model** — set \`scaleToUnits = 1f\` and \`centerOrigin = Position(0f, 0f, 0f)\` on ModelNode.

4. **SceneView composable has zero size** — \`Modifier.fillMaxSize()\` missing.

5. **OpenGL ES version** — Filament requires OpenGL ES 3.0+.

### Diagnostic Code

\`\`\`kotlin
import android.util.Log

SceneView(
    modifier = Modifier.fillMaxSize(),
    engine = engine,
    onFrame = { Log.d("SV", "Frame rendered") }, // not logged at all: SceneView is not rendering
) {
    CubeNode(size = Size(1.0f)) // lit by the default lights
}
\`\`\``,
  },

  lighting: {
    title: "Lighting Issues",
    guide: `## Debugging: Lighting Issues

\`SceneView\` starts with a 10,000 lux key light that casts shadows and a neutral environment. Filament lights a scene with its strongest \`DIRECTIONAL\` or \`SUN\` light only: add \`POINT\` or \`SPOT\` lights for the rest.

### Model Too Dark / Black

- **A default was removed** — \`mainLightNode = null\`, \`fillLightNode = null\`, or an \`environment\` without an indirect light.
- **Intensity too low** — raise the key light: \`mainLightNode = rememberMainLightNode(engine) { intensity = 30_000f }\`. Direct sunlight is about 100,000 lux.
- **Wrong light type** — \`POINT\` lights need to be near the model; \`DIRECTIONAL\` lights work everywhere.
- **Metal looks black** — it only reflects its environment: load an HDR one.

### Model Too Bright / Overexposed

- A directional \`LightNode\` stronger than the default key light takes its place: 100,000 lux is ten times brighter. Set \`mainLightNode\` instead.
- In AR, \`ENVIRONMENTAL_HDR\` drives the main light and the environment from the camera: do not add your own directional light on top.
- In AR, remove \`cameraExposure\`: every value but \`null\` draws the objects at least 1,700 times too bright.

### In AR: Object Too Dark in the Room, or Camera Image Too Dark

- **The object** — set the exposure of your own camera node, in stops. One stop up is twice the ISO. \`get_sample("camera-exposure")\` has the screen, with a slider:
  \`\`\`kotlin
  import kotlin.math.pow

  var stops by remember { mutableFloatStateOf(0f) } // 1f: twice as bright, -1f: half as bright
  val cameraNode = rememberARCameraNode(engine)
  LaunchedEffect(cameraNode, stops) {
      cameraNode.setExposure(
          ARDefaultCameraNode.DEFAULT_APERTURE,
          ARDefaultCameraNode.DEFAULT_SHUTTER_SPEED,
          ARDefaultCameraNode.DEFAULT_ISO * 2f.pow(stops),
      )
  }
  ARSceneView(engine = engine, cameraNode = cameraNode) { }
  \`\`\`
- **The object, only in dark rooms** — the light follows the room. Keep it constant with \`sessionConfiguration = { _, config -> config.lightEstimationMode = Config.LightEstimationMode.DISABLED }\`.
- **The camera image** — exposure does not change it: ARCore sets the phone's camera by itself. Turn on the torch with \`flashMode = Config.FlashMode.TORCH\`, or brighten the final picture with a \`ColorGrading\`: https://sceneview.dev/docs/recipes/camera-exposure/#brighten-the-camera-image

### Flat / No Shadows

- Shadows are on by default, for the key light. \`RenderQuality.Performance\` turns them off.
- A \`LightNode\` casts shadows only with \`apply = { castShadows(true) }\`.
- A shadow needs a surface to fall on: a floor in 3D, a \`ShadowReceiverPlane\` in AR.

### Environment / IBL Not Working

\`\`\`kotlin
val environmentLoader = rememberEnvironmentLoader(engine)
val studioLight = rememberEnvironment(environmentLoader) // built in, no file
// null while it loads, or if the file is missing (logcat tag: EnvironmentPresets)
val hdr = rememberHDREnvironment(environmentLoader, "environments/sky_2k.hdr")
SceneView(
    engine = engine,
    environmentLoader = environmentLoader,
    environment = hdr ?: studioLight,
)
\`\`\`
- The path is relative to \`src/main/assets/\`. \`createHDREnvironment\` throws \`FileNotFoundException\` when the file is not there, which closes the app: the \`?:\` after it only covers a file that cannot be decoded.
- Use 2K HDR files (not 4K — wastes memory on mobile).`,
  },

  gestures: {
    title: "Gesture / Interaction Issues",
    guide: `## Debugging: Gesture Issues

### Model Not Responding to Touch

1. **\`isEditable\` not set:**
   \`\`\`kotlin
   PlaneNode(size = Size(x = 4f, z = 4f)) { // the drag slides on the surface of the parent
       ModelNode(
           modelInstance = modelInstance,
           isEditable = true, // pinch to scale + two-finger twist to rotate
           apply = { isPositionEditable = true }, // one-finger drag
       )
   }
   \`\`\`
   A model at the root of \`SceneView { }\` takes the drag and does not move. In AR, set \`apply = { isEditable = true }\` on the \`AnchorNode\` and leave \`isPositionEditable\` off on the model.

2. **\`onTouchEvent\` consuming events:**
   - If \`onTouchEvent\` returns \`true\`, it consumes the event before nodes see it.
   - Return \`false\` for events you don't handle.

3. **Node has no collision shape:**
   - By default, ModelNode uses its bounding box for hit testing.
   - Geometry nodes (CubeNode, SphereNode) have built-in collision.

### Tap-to-Place Not Working in AR

1. Place from \`onGestureListener = rememberOnGestureListener(onSingleTapConfirmed = { event, node -> if (node == null) … })\`, never from a raw \`ACTION_UP\` in \`onTouchEvent\`: that also fires at the end of every drag and pinch, and returning \`true\` there blocks the gesture detector.
2. Ensure plane detection is enabled: \`planeFindingMode = HORIZONTAL_AND_VERTICAL\`.
3. Plane renderer helps user see where planes are: \`planeRenderer = true\`.
4. Create the anchor from an in-polygon ARCore plane hit: \`latestFrame?.hitTest(event)?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }?.createAnchorOrNull()\` (\`latestFrame\` from \`onSessionUpdated\`; \`Plane\` is \`com.google.ar.core.Plane\`).
5. A reticle or other decoration under the finger makes \`node\` non-null: set \`isTouchable = false\` on it.

### Camera Orbit Not Working

- Default SceneView has orbit camera. If overridden:
  \`\`\`kotlin
  SceneView(
      cameraManipulator = rememberCameraManipulator()  // Enables orbit
  )
  \`\`\`
- In AR, camera is controlled by ARCore — orbit is disabled.`,
  },

  web: {
    title: "Web Viewer Issues (sceneview.js, sceneview-web)",
    guide: `## Debugging: Web Viewer

Open the browser console first: the viewer logs what failed, and \`await SceneView.modelViewer(…)\` rejects with the reason.

| You see | Cause and fix |
|---|---|
| \`SceneView is not defined\` | \`sceneview.js\` did not load, or your script ran first. Load \`filament.js\`, then \`sceneview.js\`, then your code. |
| \`SceneView: Filament.js not loaded\` | The \`filament.js\` tag is missing or its request failed. Take both files from the same place: an unrelated Filament.js version does not match the viewer. |
| \`HTTP 404 loading …\` | The model URL is resolved from the page, not from your script. Open it in a tab. |
| \`Failed to fetch\` or a CORS error | The server of the model must send \`Access-Control-Allow-Origin\`. A page opened as \`file://\` cannot fetch local models: use a local web server. |
| \`Failed to parse model\` | The file is not a GLB or glTF 2.0, often an HTML error page saved as \`.glb\`. The message names an unsupported extension when there is one. |
| \`the model has no material …\` | \`setMaterial\` takes a glTF material name. The warning lists the names in the file. |
| Nothing visible, no error | Give the canvas a CSS height. Then \`viewer.frameModel()\` puts the camera around the model, whatever its size. |
| "3D preview unavailable" over the canvas | WebGL 2 is missing, or the model failed to load: the rejected promise says which. Pass \`fallback: false\` to show your own message. |
| Works once, then fails in React | Call \`viewer.dispose()\` in the effect cleanup, or use \`ModelViewer\` from \`sceneview-web/react\` (from 4.83). |
| \`document is not defined\` with a server renderer | Import the viewer in the browser only. In Next.js, use it from a \`"use client"\` component. |

A minimal page that works is in \`get_web_setup\`. The viewer has no AR: that tool also shows how to open AR from a web page.`,
  },

  ios: {
    title: "iOS / SceneViewSwift Issues",
    guide: `## Debugging: iOS Issues

### Model Not Loading

1. **Check the loader.** SceneViewSwift 4.65.0+ imports glTF 2.0 (GLB or JSON) through
   \`ModelNode.load\`. RealityKit handles USDZ and .reality. If you see
   \`UnsupportedModelExtensionError\`, re-export without the required extension
   named by \`extensionName\` (for example Draco or meshopt).
2. **Missing \`try await\`** — \`ModelNode.load()\` is \`async throws\`:
   \`\`\`swift
   .task {
       do {
           model = try await ModelNode.load("models/car.usdz")
       } catch {
           print("Load failed: \\(error)")
       }
   }
   \`\`\`
3. **File not in bundle** — check Xcode: target > Build Phases > Copy Bundle Resources.
4. **Using \`addChild(model)\` instead of \`addChild(model.entity)\`** — node wrappers aren't Entity subclasses.

### AR Camera Black Screen (iOS)

- **Missing Info.plist entry:**
  \`\`\`xml
  <key>NSCameraUsageDescription</key>
  <string>Camera needed for AR</string>
  \`\`\`
- **Simulator** — ARKit doesn't work on simulators. Use a real device.
- **Device unsupported** — check \`ARWorldTrackingConfiguration.isSupported\`.

### ARSceneView Crash on macOS / visionOS

- \`ARSceneView\` uses \`ARView\` which is iOS-only.
- macOS: use \`SceneView\` (3D only).
- visionOS: use \`RealityView\` with \`ARKitSession\` directly.

### SPM Package Resolution Fails

- Require Xcode 26.0+ (iOS 18 / visionOS 2 targets, Swift 6).
- Clean: Xcode > Product > Clean Build Folder.
- Reset packages: File > Packages > Reset Package Caches.
- URL: \`https://github.com/sceneview/sceneview.git\`, exact version \`4.68.0\`

### Swift Concurrency Warnings

- RealityKit entities are main-actor-bound.
- Always load models in \`.task { }\` (inherits @MainActor) or annotate functions with \`@MainActor\`.
- "Non-sendable type" on a node means it crosses an actor boundary: create and change it on the main actor.`,
  },

  material: {
    title: "Material / Texture Issues",
    guide: `## Debugging: Material / Texture Issues

### Model Appears White or Untextured

1. **Missing textures in GLB** — the GLB file may reference external textures.
   - Use \`.glb\` (binary) not \`.gltf\` (multi-file) to bundle textures.
   - Validate in https://gltf-viewer.donmccurdy.com/

2. **Custom material files (.filamat)** — must match your Filament version.
   - Recompile \`.mat\` files with the \`matc\` of the Filament version that SceneView depends on.

### A Parameter Has No Effect, or Throws

- A model's materials take \`setBaseColorFactor\`, \`setMetallicFactor\`, \`setRoughnessFactor\`. \`setColor\`, \`setMetallic\` and \`setRoughness\` belong to \`materialLoader.createColorInstance\` materials.
- After a write straight into a \`MaterialInstance\`, call \`requestRender()\` on the node: SceneView draws on demand and cannot see it.

### Material Loading Crashes

1. **Wrong thread** — \`materialLoader.createMaterial()\` must run on the main thread.
   \`\`\`kotlin
   // In a composable, on the main thread, once
   val material = remember(materialLoader) {
       materialLoader.createMaterial("materials/custom.filamat")
   }
   \`\`\`

2. **Destroy order** — materials must be destroyed BEFORE textures.
   \`\`\`kotlin
   fun release(engine: Engine, materialLoader: MaterialLoader, material: MaterialInstance, texture: Texture) {
       materialLoader.destroyMaterialInstance(material)
       engine.safeDestroyTexture(texture)
   }
   \`\`\`

### Transparent Materials

- \`materialLoader.createColorInstance(color)\` blends when the color's alpha is below 1.
- For a glTF model, set the material's \`alphaMode\` (BLEND or MASK) and \`doubleSided\` in the 3D editor: they choose the shader when the file is loaded.
- For cutout transparency (e.g., leaves), use MASK, not BLEND.`,
  },

  animation: {
    title: "Animation Issues",
    guide: `## Debugging: Animation Issues

### Animation Not Playing

1. **Model has no animations** — check in a 3D viewer (Blender, gltf-viewer), or log them:
   \`\`\`kotlin
   import android.util.Log

   modelInstance?.animator?.let { animator ->
       for (i in 0 until animator.animationCount) {
           Log.d("SV", "Animation $i: \${animator.getAnimationName(i)}")
       }
   }
   \`\`\`

2. **Wrong name** — \`animationName\` must match one of those names exactly.

3. **\`autoAnimate = false\`** without an \`animationName\` plays nothing.

\`ModelNode\` advances the animation by itself. Do not call \`animator.applyAnimation\` in \`onFrame\`: that is 2.x code, and it fights the node.

\`\`\`kotlin
ModelNode(
    modelInstance = modelInstance,
    animationName = "Walk",
    animationLoop = true,
    animationSpeed = 1f,
)
\`\`\`

### My Own Motion Freezes

\`SceneView\` draws on demand, and \`onFrame\` is only called after a frame was drawn: it cannot keep a motion going. Use Compose animation state, or \`onAnimationFrame\`, which keeps the scene drawing while it is set.

### The Model Stays Frozen After a Pause

The scene sleeps half a second after the last change, and a clip started from your code does not wake it. Call \`node.requestRender()\` after \`node.playAnimation(…)\`, after a pose written with \`node.animator\`, and when \`animationName\` goes from \`null\` to a name.

### Animation Looks Wrong

- **Missing morph targets** — re-export from Blender with shape keys enabled.
- **Choppy** — low FPS: see the performance category.

### Smooth Object Movement

For smooth node transforms (not skeletal animation):
\`\`\`kotlin
import io.github.sceneview.node.Node

// Keep a reference to the node and ask it to interpolate. Don't also pass \`position\`:
// the composable assigns it directly.
// A plain holder, not Compose state: \`apply\` runs during composition.
val shipNode = remember { arrayOfNulls<Node>(1) }
var target by remember { mutableStateOf(Position()) } // set it to move the ship

ModelNode(modelInstance = modelInstance, apply = { shipNode[0] = this })
LaunchedEffect(modelInstance, target) {
    shipNode[0]?.transform(position = target, smooth = true, smoothSpeed = 5.0f)
}
\`\`\``,
  },
};

export function getDebugGuide(category: DebugCategory): string {
  const entry = DEBUG_GUIDES[category];
  if (!entry) {
    return `Unknown debug category "${category}". Available: ${DEBUG_CATEGORIES.join(", ")}`;
  }
  return withKotlinImports(`# ${entry.title}\n\n${entry.guide}`);
}

/**
 * The many ways to say "I see nothing", or not what was expected. They come before the topics:
 * "not visible" used to land in the lighting guide, because "visible" contains "ibl".
 */
function seesNothing(lower: string): DebugCategory | null {
  const inAr = /\b(?:ar|arscene|arsceneview|arcore|augmented reality)\b/.test(lower);
  // What does not show is something else than the model, and has a guide of its own.
  if (
    /\b(?:animation|gradle|ios|material|planes?|shadows?|swift\w*|textures?|xcode)\b/.test(lower)
  ) {
    return null;
  }
  const subject = "\\b(?:model|object|mesh|glb|gltf|node|scene|sceneview|view)s?\\b";
  if (new RegExp(`${subject}.*\\btoo (?:big|huge|large|small|tiny)\\b`).test(lower)) {
    return "model-not-showing";
  }
  if (
    /\b(?:screen|view|scene|sceneview|viewport)\b.*\b(?:black|blank)\b|\bwhite screen\b/.test(lower)
  ) {
    return inAr ? "ar-not-working" : "black-screen";
  }
  const missing = new RegExp(
    [
      `${subject}.*(?:\\b(?:not|never)|n't)\\b.*\\b(?:appear|display|placed|show|visible)`,
      `${subject} (?:disappear|vanish)`,
      "\\b(?:displays?|see|shows?) nothing\\b",
      "\\bnothing (?:is |gets )?(?:appear|display|on (?:the )?screen|show|visible)",
    ].join("|")
  );
  if (!missing.test(lower)) return null;
  return inAr ? "ar-not-working" : "model-not-showing";
}

export function autoDetectIssue(description: string): DebugCategory | null {
  const lower = description.toLowerCase();

  // A browser problem has its own causes, whatever else the sentence names. The names of the web
  // viewer settle it. Looser words count only when no other platform is named: "chrome" is also
  // a material, and "canvas" or "browser" are Android words too, so those do not count at all.
  if (
    /\b(?:sceneview\.js|sceneview-web|filament\.js|webgl2?|wasm|cors)\b|\bweb\b.*\bcanvas\b/.test(
      lower
    ) ||
    (/\b(?:next\.?js|vite|webpack|react|javascript|web ?(?:page|site|viewer|app)|on (?:the )?web)\b/.test(
      lower
    ) &&
      !/\b(?:android|kotlin|compose|arcore|arsceneview|gradle|react[ -]native|flutter|swift\w*|sceneviewswift|ios|iphone|xcode|sigabrt|sigsegv|jni)\b/.test(
        lower
      ))
  ) {
    return "web";
  }

  // Threading issues → crash category (very common, check early). A crash is one whatever else the
  // sentence names: "crashes when the planes hide" is not a detection problem.
  if (
    /\bcrash|\bsig(?:abrt|segv)\b|\bsegfault|\btombstone|\bfatal signal|lib(?:arcore|filament)/.test(
      lower
    ) ||
    lower.includes("wrong thread") ||
    lower.includes("off main thread") ||
    lower.includes("dispatchers.io") ||
    lower.includes("background thread")
  ) {
    return "crash";
  }

  // `java.io.FileNotFoundException: models/chair.glb` is an exception, and a wrong path first.
  if (/(?:file ?not ?found|no such file).*\.(?:glb|gltf)\b/.test(lower)) return "model-not-showing";

  const unseen = seesNothing(lower);
  if (unseen) return unseen;

  if (
    lower.includes("not showing") ||
    lower.includes("invisible") ||
    lower.includes("can't see") ||
    lower.includes("model doesn't appear") ||
    lower.includes("model not visible") ||
    lower.includes("nothing shows up") ||
    lower.includes("model is null") ||
    lower.includes("remembermodelinstance returns null") ||
    lower.includes("no model")
  ) {
    return "model-not-showing";
  }
  // AR-not-working catches "the AR camera feed is dark" and the half-dozen
  // ways a user describes a non-functional AR session. Pre-#940 only "ar not",
  // "ar doesn't", and the technical terms (arcore/plane/anchor/hit test)
  // matched — the natural phrasings "ar camera is black", "my AR is black",
  // "ARScene shows nothing", etc. fell through to null.
  //
  // The regex `\b(ar|arscene|arsceneview|arcore)\b.*\b(black|dark)\b` catches
  // any sentence where "AR" (in any of its forms) and a "no signal" keyword
  // both appear, independent of the connecting words ("is", "feed is",
  // "camera was", etc.). "dark" is added per the #940 review — "AR mode is
  // dark" / "AR feed dimmed" are common synonyms users reach for.
  //
  // The bare `\bcamera\b.*\b(black|dark)\b` check is NOW gated on the
  // sentence containing an AR-flavoured token — without that gate it
  // false-positives on "the orbit camera in my 3D scene renders a black
  // background" (a 3D-only issue that should route to model-not-showing
  // or material). Caught by the #940 follow-up review.
  // "Too dark" is a picture to brighten. "The AR feed is dark" may be no picture at all, and
  // "too dark to track" is a session that needs light.
  if (
    /\btoo (?:dark|dim|bright|white)\b|\bover-?exposed\b|\bwashed[ -]out\b/.test(lower) &&
    !/\b(?:track|detect|plane|surface)/.test(lower)
  ) {
    return "lighting";
  }
  const hasArContext =
    /\b(ar|arscene|arsceneview|arcore|arkit|arcore)\b/.test(lower) ||
    lower.includes("augmented reality");
  const arBlackHints =
    (hasArContext && /\b(black|dark|dimmed)\b/.test(lower)) ||
    /\b(ar|arscene|arsceneview|arcore)\b.*\b(black|dark|dimmed)\b/.test(lower);
  if (
    lower.includes("ar not") ||
    lower.includes("ar doesn't") ||
    lower.includes("arcore") ||
    lower.includes("plane") ||
    lower.includes("anchor") ||
    lower.includes("camera permission") ||
    lower.includes("augmented reality") ||
    lower.includes("hit test") ||
    lower.includes("hitresult") ||
    arBlackHints
  ) {
    return "ar-not-working";
  }
  if (
    lower.includes("fatal") ||
    lower.includes("exception") ||
    lower.includes("destroy") ||
    lower.includes("double free") ||
    (lower.includes("oom") && !lower.includes("zoom")) ||
    lower.includes("out of memory") ||
    lower.includes("nullpointerexception") ||
    /\bnpe\b/.test(lower)
  ) {
    return "crash";
  }
  if (
    lower.includes("slow") ||
    lower.includes("fps") ||
    lower.includes("frame rate") ||
    lower.includes("framerate") ||
    /\blag(?:s|gy|ging)?\b/.test(lower) ||
    lower.includes("jank") ||
    lower.includes("performance") ||
    lower.includes("memory") ||
    lower.includes("stuttering") ||
    lower.includes("frame drop") ||
    lower.includes("choppy") ||
    lower.includes("battery drain")
  ) {
    return "performance";
  }
  if (
    lower.includes("build") ||
    lower.includes("gradle") ||
    lower.includes("compile") ||
    lower.includes("dependency") ||
    lower.includes("cannot resolve") ||
    lower.includes("duplicate class") ||
    lower.includes("java version") ||
    /\bagp\b/.test(lower) ||
    lower.includes("version mismatch") ||
    lower.includes("unresolved reference")
  ) {
    return "build-error";
  }
  if (
    lower.includes("black screen") ||
    lower.includes("blank") ||
    lower.includes("nothing renders") ||
    lower.includes("no rendering") ||
    lower.includes("screen is black") ||
    lower.includes("empty screen")
  ) {
    return "black-screen";
  }
  if (
    lower.includes("material") ||
    lower.includes("texture") ||
    lower.includes("white model") ||
    lower.includes("untextured") ||
    /\b(?:pink|magenta)\b/.test(lower) ||
    lower.includes("filamat") ||
    lower.includes("transparent") ||
    lower.includes("alpha")
  ) {
    return "material";
  }
  if (
    lower.includes("animation") ||
    lower.includes("animate") ||
    lower.includes("morph") ||
    lower.includes("bone") ||
    lower.includes("skeleton") ||
    lower.includes("keyframe") ||
    lower.includes("animator")
  ) {
    return "animation";
  }
  if (
    lower.includes("dark") ||
    /\b(?:model|object|mesh)\b.*\bblack\b|\bblack (?:model|object|mesh)\b/.test(lower) ||
    lower.includes("bright") ||
    lower.includes("light") ||
    lower.includes("shadow") ||
    lower.includes("overexposed") ||
    lower.includes("hdr") ||
    lower.includes("environment") ||
    /\bibl\b/.test(lower)
  ) {
    return "lighting";
  }
  if (
    lower.includes("touch") ||
    lower.includes("gesture") ||
    /\btap(?:s|ped|ping)?\b/.test(lower) ||
    lower.includes("drag") ||
    lower.includes("rotate") ||
    lower.includes("interact") ||
    lower.includes("click") ||
    lower.includes("select") ||
    lower.includes("pinch") ||
    lower.includes("zoom")
  ) {
    return "gestures";
  }
  if (
    /\bios\b/.test(lower) ||
    lower.includes("swift") ||
    lower.includes("xcode") ||
    lower.includes("spm") ||
    lower.includes("realitykit") ||
    lower.includes("usdz") ||
    lower.includes("visionos") ||
    lower.includes("macos") ||
    lower.includes("apple")
  ) {
    return "ios";
  }
  // "My GLB is not loading". Last: a texture, a dependency or an iOS model that does not load
  // belongs to its own guide.
  if (
    /\b(?:model|mesh|glb|gltf|3mf|stl|obj|ply|asset|file)s?\b/.test(lower) &&
    /(?:\b(?:not|never|cannot|can't|won't|unable to)|n't|\bfail(?:s|ed|ing)? to) (?:be )?load|\bload(?:s|ing)? (?:fail|forever|error)|\bstuck\b.*\bload/.test(
      lower
    )
  ) {
    return "model-not-showing";
  }

  // "AR session failed to start", "the object drifts in AR": AR, and none of the topics above.
  if (hasArContext || /\b(?:float|hover)(?:s|ing)?\b.*\b(?:floor|ground|table)\b/.test(lower)) {
    return "ar-not-working";
  }

  return null;
}
