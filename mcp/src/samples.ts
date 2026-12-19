import { GENERATED_RECIPES, type GeneratedRecipe } from "./generated/recipes.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { WEB_ENVIRONMENT_PAGE, WEB_MODEL_VIEWER_PAGE } from "./web-setup.js";

export type SampleId = string;

export type SampleTag =
  | "3d"
  | "ar"
  | "model"
  | "geometry"
  | "animation"
  | "camera"
  | "environment"
  | "anchor"
  | "plane-detection"
  | "image-tracking"
  | "cloud-anchor"
  | "point-cloud"
  | "placement"
  | "gestures"
  | "physics"
  | "sky"
  | "fog"
  | "lines"
  | "text"
  | "reflection"
  | "post-processing"
  | "ios"
  | "swift"
  | "video"
  | "lighting"
  | "web"
  | "filament-js"
  | "face-tracking"
  | "multi-model"
  | "hierarchy"
  | "compose-ui"
  | "image"
  | "billboard"
  | "spring"
  | "cursor"
  | "recipe"
  | "shadow"
  | "ai"
  | "exposure"
  | "pipeline";

export interface Sample {
  id: SampleId;
  title: string;
  description: string;
  tags: SampleTag[];
  dependency: string;
  /** Extra Gradle dependencies required beyond the SceneView artifact */
  extraDependencies?: string[];
  /** Setup the code needs beyond its dependencies, e.g. a minimum SDK or Material 3 */
  requirements?: string[];
  /** Optional SPM dependency URL for iOS samples */
  spmDependency?: string;
  prompt: string;
  code: string;
  /** Programming language of the sample code */
  language?: "kotlin" | "swift" | "html";
  /** True when backed by samples/recipes/*.md and compiled in CI by :snippets-check */
  compiledInCi?: boolean;
  /** Recipe filename slug under samples/recipes/<recipeId>.md */
  recipeId?: string;
  /** Android demo app screen id from the recipe's **Demo:** header, if any */
  demoId?: string;
  /** GitHub link to the canonical recipe Markdown file */
  sourceUrl?: string;
}

export interface RecipeSampleOverride {
  /** Preserve an existing sample id when it differs from the recipe filename slug. */
  readonly sampleId?: string;
  /** Curated tags for `list_samples` filtering. */
  readonly tags: SampleTag[];
}

/**
 * Per-recipe sample metadata: maps recipes that replace existing hand-written
 * samples back to their stable sample IDs (so callers and docs keep working)
 * and supplies curated tags. Any new recipe added under `samples/recipes/*.md`
 * works automatically without an entry here.
 */
export const RECIPE_SAMPLE_OVERRIDES: Record<string, RecipeSampleOverride> = {
  "animated-model": {
    tags: ["3d", "model", "animation", "recipe"],
  },
  "ar-face": {
    sampleId: "ar-face-mesh",
    tags: ["ar", "face-tracking", "model", "recipe"],
  },
  "ar-tap-to-place": {
    sampleId: "ar-model-viewer",
    tags: ["ar", "model", "anchor", "plane-detection", "placement", "gestures", "recipe"],
  },
  "blender-to-sceneview": {
    tags: ["3d", "model", "pipeline", "recipe"],
  },
  "camera-exposure": {
    tags: ["ar", "camera", "exposure", "recipe"],
  },
  "contact-shadow": {
    tags: ["3d", "model", "shadow", "recipe"],
  },
  "editable-model": {
    tags: ["3d", "model", "gestures", "environment", "recipe"],
  },
  "environment-lighting": {
    tags: ["3d", "environment", "lighting", "model", "recipe"],
  },
  "ground-shadow-catcher": {
    tags: ["3d", "model", "shadow", "recipe"],
  },
  "model-viewer": {
    tags: ["3d", "model", "environment", "camera", "animation", "recipe"],
  },
  "multi-model": {
    sampleId: "multi-model-scene",
    tags: ["3d", "model", "multi-model", "environment", "recipe"],
  },
  physics: {
    sampleId: "physics-demo",
    tags: ["3d", "physics", "geometry", "animation", "recipe"],
  },
  "point-and-ask": {
    tags: ["ar", "camera", "ai", "recipe"],
  },
  "procedural-geometry": {
    tags: ["3d", "geometry", "model", "recipe"],
  },
  "product-page": {
    tags: ["ar", "model", "placement", "camera", "recipe"],
  },
  "text-labels": {
    tags: ["3d", "text", "geometry", "recipe"],
  },
};

/**
 * Hand-written samples that do not have a CI-compiled counterpart in
 * `samples/recipes/*.md` yet (20 Android + 8 iOS + 2 Web).
 */
export const HANDWRITTEN_SAMPLES: Record<SampleId, Sample> = {
  "ar-augmented-image": {
    id: "ar-augmented-image",
    title: "AR Augmented Image",
    description:
      "Detects reference images in the camera feed and overlays 3D models or video above them.",
    tags: ["ar", "model", "image-tracking"],
    dependency: "io.github.sceneview:arsceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create an AR screen that detects a printed reference image and places a 3D model above it. Use SceneView \`io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.ar.core.AugmentedImage
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.addAugmentedImage
import io.github.sceneview.ar.arcore.getUpdatedAugmentedImages
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AugmentedImageScreen() {
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    var augmentedImages by remember { mutableStateOf<Map<String, AugmentedImage>>(emptyMap()) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        sessionConfiguration = { session, config ->
            config.addAugmentedImage(
                session, "rabbit",
                context.assets.open("augmentedimages/rabbit.jpg").use(BitmapFactory::decodeStream)
            )
        },
        onSessionUpdated = { _, frame ->
            frame.getUpdatedAugmentedImages().forEach { image ->
                augmentedImages = augmentedImages.toMutableMap().apply {
                    this[image.name] = image
                }
            }
        }
    ) {
        // One ModelInstance per detected image: two nodes on the same one draw a ghost.
        for ((name, image) in augmentedImages) {
            key(name) {
                AugmentedImageNode(augmentedImage = image) {
                    rememberModelInstance(modelLoader, "models/rabbit.glb")?.let { instance ->
                        ModelNode(modelInstance = instance, scaleToUnits = 0.1f)
                    }
                }
            }
        }
    }
}`,
  },

  "ar-cloud-anchor": {
    id: "ar-cloud-anchor",
    title: "AR Cloud Anchor",
    description: "Host and resolve persistent cross-device anchors using ARCore Cloud Anchors.",
    tags: ["ar", "anchor", "cloud-anchor"],
    dependency: "io.github.sceneview:arsceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create an AR screen that can host a cloud anchor (saving its ID) and resolve it later on another device. Use SceneView \`io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Future
import com.google.ar.core.Plane
import com.google.ar.core.Session
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.ar.node.CloudAnchorNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

// ⚠️ Cloud Anchors require an ARCore Cloud API key in AndroidManifest.xml:
//   <meta-data android:name="com.google.android.ar.API_KEY"
//              android:value="\${arcoreApiKey}" />
// …with manifestPlaceholders["arcoreApiKey"] = System.getenv("ARCORE_API_KEY")
// in app/build.gradle (read from env or local.properties — never hardcoded).
// Without it, host() / resolve() silently return CloudAnchorState.ERROR_NOT_AUTHORIZED.
// Setup: enable "ARCore API" on a Google Cloud project, restrict the key to your
// package + signing SHA-1 (debug + Play App Signing). See arsceneview Module.md.
// Hosting uploads feature points of the room to Google. Tell the user before:
// https://developers.google.com/ar/data-privacy
@Composable
fun CloudAnchorScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val marker = rememberModelInstance(modelLoader, "models/marker.glb")
    val mainThread = remember { Handler(Looper.getMainLooper()) }
    var session by remember { mutableStateOf<Session?>(null) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var cloudNode by remember { mutableStateOf<CloudAnchorNode?>(null) }
    var request by remember { mutableStateOf<Future?>(null) }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Tap a surface, or enter the code of another device.") }

    // Google bills each request: cancel the one in progress when the user leaves.
    DisposableEffect(Unit) { onDispose { request?.cancel() } }

    // ARCore throws while it is not tracking.
    fun start(status: String, call: () -> Future?) {
        message = status
        request = try {
            call()
        } catch (e: Exception) {
            message = "Failed: \${e.message}"
            null
        }
    }

    // It can answer on another thread.
    fun finish(state: Anchor.CloudAnchorState, onSuccess: () -> Unit) {
        mainThread.post {
            request = null
            if (state == Anchor.CloudAnchorState.SUCCESS) {
                onSuccess()
            } else {
                message = "Failed: \$state"
            }
        }
    }

    Column {
        ARSceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            cloudAnchorMode = Config.CloudAnchorMode.ENABLED,
            onSessionCreated = { session = it },
            onSessionUpdated = { _, frame -> latestFrame = frame },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, _ ->
                    if (request == null) {
                        latestFrame?.hitTest(event)
                            ?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }
                            ?.createAnchorOrNull()
                            ?.let {
                                anchor = it
                                message = "Look at the marker from several sides, then host it."
                            }
                    }
                }
            )
        ) {
            anchor?.let {
                CloudAnchorNode(anchor = it, apply = { cloudNode = this }) {
                    marker?.let { model -> ModelNode(modelInstance = model, scaleToUnits = 0.3f) }
                }
            }
        }
        Column(modifier = Modifier.padding(16.dp)) {
            Text(message)
            OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Code") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = anchor != null && request == null,
                    onClick = {
                        start("Hosting…") {
                            session?.let { arSession ->
                                cloudNode?.host(arSession, ttlDays = 7) { id, state -> // 1 to 365 days
                                    finish(state) {
                                        code = id.orEmpty()
                                        message = "Hosted. Enter this code on the other device."
                                    }
                                }
                            }
                        }
                    }
                ) { Text("Host") }
                Button(
                    enabled = code.isNotBlank() && request == null,
                    onClick = {
                        start("Look at the place where the marker was hosted.") {
                            session?.resolveCloudAnchorAsync(code.trim()) { resolved, state ->
                                finish(state) {
                                    anchor = resolved
                                    message = "Found."
                                }
                            }
                        }
                    }
                ) { Text("Resolve") }
            }
        }
    }
}`,
  },

  "ar-point-cloud": {
    id: "ar-point-cloud",
    title: "AR Point Cloud",
    description:
      "Draws ARCore's feature points in the scene, with a confidence filter and a live count.",
    tags: ["ar", "point-cloud"],
    dependency: "io.github.sceneview:arsceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create an AR screen that draws ARCore feature points in 3D, with a slider that filters them by confidence and the number of points on screen. Use SceneView \`io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

@Composable
fun PointCloudScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val pointMaterial = remember(materialLoader) { materialLoader.createUnlitColorInstance(Color.Cyan) }
    var minConfidence by remember { mutableFloatStateOf(0.2f) }
    var pointCount by remember { mutableIntStateOf(0) }

    Column {
        ARSceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            materialLoader = materialLoader,
            planeRenderer = false
        ) {
            val pointCloud = rememberPointCloud(
                confidenceThreshold = minConfidence,
                materialInstance = pointMaterial,
                onPointCloudUpdated = { pointCount = it }
            )
            PointCloudNode(pointCloud)
        }
        Column(modifier = Modifier.padding(16.dp)) {
            Text("\$pointCount points")
            Slider(value = minConfidence, onValueChange = { minConfidence = it }) // 0 to 1
        }
    }
}`,
  },

  "gltf-camera": {
    id: "gltf-camera",
    title: "glTF Camera",
    description:
      "Extracts and uses camera definitions embedded in a glTF file for cinematic viewpoints.",
    tags: ["3d", "model", "camera"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene that loads a GLB file containing embedded camera definitions, then uses those cameras for cinematic viewpoints. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun GltfCameraScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val modelInstance = rememberModelInstance(modelLoader, "models/scene_with_cameras.glb")
    val cameraNode = rememberCameraNode(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/sky_2k.hdr") ?: createEnvironment(environmentLoader)
        }
    ) {
        modelInstance?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
        }
    }
}`,
  },

  "camera-manipulator": {
    id: "camera-manipulator",
    title: "Camera Manipulator",
    description: "Orbit, pan, and zoom camera with customizable sensitivity and bounds.",
    tags: ["3d", "camera", "gestures"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a fully configurable orbit camera — drag to rotate, two-finger pan, pinch to zoom. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun CameraManipulatorScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 4f)
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        // A fixed eye, never a live value such as cameraNode.worldPosition: the manipulator
        // is keyed on it, and the camera node moves on every orbit.
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = Position(z = 4f),
            targetPosition = Position(0f)
        )
    ) {
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
        }
    }
}`,
  },

  "camera-animation": {
    id: "camera-animation",
    title: "Camera Animation",
    description:
      "Animated camera flythrough around a 3D model — smooth orbit using LaunchedEffect and trigonometric interpolation.",
    tags: ["3d", "camera", "animation", "model"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a camera that automatically orbits around a model in a smooth circle. Include a play/pause button. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CameraAnimationScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    var isOrbiting by remember { mutableStateOf(true) }
    var angle by remember { mutableFloatStateOf(0f) }

    val cameraNode = rememberCameraNode(engine) {
        position = Position(x = 0f, y = 1.5f, z = 4f)
        lookAt(Position(0f, 0f, 0f))
    }

    // Animate camera orbit
    LaunchedEffect(isOrbiting) {
        while (isOrbiting) {
            withFrameNanos { _ ->
                angle += 0.5f
                val radians = Math.toRadians(angle.toDouble())
                cameraNode.position = Position(
                    x = (4f * sin(radians)).toFloat(),
                    y = 1.5f,
                    z = (4f * cos(radians)).toFloat()
                )
                cameraNode.lookAt(Position(0f, 0f, 0f))
            }
        }
    }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = cameraNode,
            environment = rememberEnvironment(environmentLoader) {
                environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                    ?: createEnvironment(environmentLoader)
            },
            mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f }
        ) {
            rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
            }
        }
        Button(
            onClick = { isOrbiting = !isOrbiting },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp)
        ) {
            Text(if (isOrbiting) "Stop Orbit" else "Start Orbit")
        }
    }
}`,
  },

  "autopilot-demo": {
    id: "autopilot-demo",
    title: "Autopilot Demo",
    description:
      "Autonomous driving HUD with animated car, road geometry, and real-time telemetry overlay.",
    tags: ["3d", "model", "animation", "geometry"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create an autopilot-style visualization with a 3D car on a road and a HUD overlay showing speed, distance, and status. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AutopilotScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    var speed by remember { mutableFloatStateOf(60f) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            cameraNode = rememberCameraNode(engine) {
                position = Position(x = 0f, y = 2f, z = 5f)
                lookAt(Position(0f, 0f, -2f))
            },
            mainLightNode = rememberMainLightNode(engine) { intensity = 110_000f }
        ) {
            // Road surface
            val roadMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.DarkGray, roughness = 0.95f)
            }
            PlaneNode(size = Size(x = 6f, z = 50f), materialInstance = roadMat, position = Position(y = -0.01f))

            // Lane markings (white lines)
            val whiteMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.White)
            }
            for (z in -20..20 step 4) {
                CubeNode(
                    size = Size(0.1f, 0.01f, 2f),
                    materialInstance = whiteMat,
                    position = Position(x = 0f, y = 0f, z = z.toFloat())
                )
            }

            // Ego car
            rememberModelInstance(modelLoader, "models/car.glb")?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 2f)
            }

            // Traffic light post
            val greenMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Green, metallic = 0f, roughness = 0.3f)
            }
            SphereNode(radius = 0.1f, materialInstance = greenMat, position = Position(x = 2f, y = 3f, z = -8f))
        }

        // HUD overlay
        Column(
            modifier = Modifier.align(Alignment.TopStart).padding(24.dp)
                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(16.dp)
        ) {
            Text("\${speed.toInt()} km/h", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Text("AUTOPILOT ACTIVE", color = Color.Green, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            Text("Next turn: 2.3 km", color = Color.LightGray, fontSize = 12.sp)
        }
    }
}`,
  },

  "dynamic-sky": {
    id: "dynamic-sky",
    title: "Dynamic Sky & Lighting",
    description:
      "Time-of-day sun cycle with animated LightNode direction, intensity, and color to simulate sunrise through sunset.",
    tags: ["3d", "sky", "environment", "animation", "lighting"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a time-of-day sun that moves from sunrise through noon to sunset, with animated light color and intensity. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun DynamicSkyScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    var timeOfDay by remember { mutableFloatStateOf(12f) }

    // Compute sun angle and color from time of day
    val sunAngle = remember(timeOfDay) {
        val normalized = (timeOfDay - 6f) / 12f  // 6am=0, 18pm=1
        normalized.coerceIn(0f, 1f) * Math.PI.toFloat()
    }
    val sunIntensity = remember(timeOfDay) {
        val noon = 1f - abs(timeOfDay - 12f) / 6f
        (noon.coerceIn(0.1f, 1f) * 110_000f)
    }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = Position(x = 0f, y = 2f, z = 6f),
                targetPosition = Position(0f, 0f, 0f)
            ),
            environment = rememberEnvironment(environmentLoader) {
                environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                    ?: createEnvironment(environmentLoader)
            }
        ) {
            // Animated sun light — position and color change with time
            LightNode(
                type = LightManager.Type.SUN,
                apply = {
                    // Warm at sunrise/sunset, neutral at noon
                    val warmth = abs(timeOfDay - 12f) / 6f
                    color(1.0f, 1.0f - warmth * 0.3f, 1.0f - warmth * 0.5f)
                    intensity(sunIntensity)
                    castShadows(true)
                },
                position = Position(
                    x = cos(sunAngle) * 5f,
                    y = sin(sunAngle) * 5f,
                    z = 0f
                )
            )

            // Ground
            val floorMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color(0.3f, 0.5f, 0.2f), roughness = 0.9f)
            }
            PlaneNode(size = Size(x = 20f, z = 20f), materialInstance = floorMat)

            // Scene model
            rememberModelInstance(modelLoader, "models/scene.glb")?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 2f)
            }
        }

        // Time of day slider
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Time: \${String.format("%02d:%02d", timeOfDay.toInt(), ((timeOfDay % 1) * 60).toInt())}")
            Slider(
                value = timeOfDay,
                onValueChange = { timeOfDay = it },
                valueRange = 5f..19f,
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            )
        }
    }
}`,
  },

  "line-path": {
    id: "line-path",
    title: "Line & Path",
    description:
      "Animated 3D line art with sine waves and Lissajous curves using PathNode and LineNode, with parameter sliders.",
    tags: ["3d", "lines", "geometry", "animation"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene that draws animated parametric curves (sine wave, Lissajous) using PathNode with amplitude and frequency sliders. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun LinePathScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    var amplitude by remember { mutableFloatStateOf(1f) }
    var frequency by remember { mutableFloatStateOf(2f) }

    val sinePoints = remember(amplitude, frequency) {
        (0..200).map { i ->
            val t = i / 200f * Math.PI.toFloat() * 4
            Position(x = t * 0.5f - 3f, y = sin(t * frequency) * amplitude, z = 0f)
        }
    }
    val lissajousPoints = remember(amplitude, frequency) {
        (0..300).map { i ->
            val t = i / 300f * Math.PI.toFloat() * 2
            Position(
                x = sin(t * 3f) * amplitude,
                y = sin(t * frequency) * amplitude,
                z = cos(t * 2f) * 0.5f
            )
        }
    }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = Position(x = 0f, y = 1f, z = 5f),
                targetPosition = Position(0f, 0f, 0f)
            )
        ) {
            // Sine wave path (cyan)
            val cyanMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Cyan)
            }
            PathNode(
                points = sinePoints,
                materialInstance = cyanMat
            )

            // Lissajous curve (magenta)
            val magentaMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Magenta)
            }
            PathNode(
                points = lissajousPoints,
                closed = true,
                materialInstance = magentaMat
            )

            // Axis lines
            val grayMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Gray)
            }
            LineNode(start = Position(-3f, 0f, 0f), end = Position(3f, 0f, 0f), materialInstance = grayMat)
            LineNode(start = Position(0f, -2f, 0f), end = Position(0f, 2f, 0f), materialInstance = grayMat)
        }

        // Parameter sliders
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Amplitude: \${String.format("%.1f", amplitude)}")
            Slider(value = amplitude, onValueChange = { amplitude = it }, valueRange = 0.1f..3f)
            Text("Frequency: \${String.format("%.1f", frequency)}")
            Slider(value = frequency, onValueChange = { frequency = it }, valueRange = 0.5f..5f)
        }
    }
}`,
  },

  "reflection-probe": {
    id: "reflection-probe",
    title: "Reflection Probe",
    description:
      "Zone-based IBL overrides with material picker (Chrome, Gold, Copper, Rough) and probe toggle.",
    tags: ["3d", "reflection", "environment", "model"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a metallic sphere and a ReflectionProbeNode that overrides the IBL. Add a material picker to switch between Chrome, Gold, Copper, and Rough. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberScene

@Composable
fun ReflectionProbeScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val scene = rememberScene(engine)
    val cameraNode = rememberCameraNode(engine)
    var cameraPosition by remember { mutableStateOf(Position()) }
    val environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment("environments/studio.hdr") ?: createEnvironment(environmentLoader)
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        scene = scene,
        cameraNode = cameraNode,
        environment = environment,
        onFrame = { cameraPosition = cameraNode.worldPosition }
    ) {
        ReflectionProbeNode(
            filamentScene = scene,
            environment = environment,
            cameraPosition = cameraPosition
        )

        rememberModelInstance(modelLoader, "models/sphere.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
        }
    }
}`,
  },

  "post-processing": {
    id: "post-processing",
    title: "Post-Processing",
    description:
      "Real-time post-processing controls: a bloom slider, and switches for SSAO, vignette and FXAA.",
    tags: ["3d", "post-processing", "environment"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with interactive post-processing controls for bloom, SSAO, vignette and FXAA. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.android.filament.View
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator
import io.github.sceneview.rememberView

@Composable
fun PostProcessingScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val view = rememberView(engine)
    val invalidator = rememberRenderInvalidator()
    var bloom by remember { mutableFloatStateOf(0.1f) }
    var ssao by remember { mutableStateOf(true) }
    var vignette by remember { mutableStateOf(false) }
    var fxaa by remember { mutableStateOf(true) }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            view = view,
            renderInvalidator = invalidator
        ) {
            rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
                ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
            }
        }
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Bloom")
            Slider(value = bloom, onValueChange = { bloom = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = ssao, onClick = { ssao = !ssao }, label = { Text("SSAO") })
                FilterChip(selected = vignette, onClick = { vignette = !vignette }, label = { Text("Vignette") })
                FilterChip(selected = fxaa, onClick = { fxaa = !fxaa }, label = { Text("FXAA") })
            }
        }
    }

    // After SceneView, not in rememberView: the renderQuality preset writes these options again
    // when the scene starts.
    LaunchedEffect(view, bloom, ssao, vignette, fxaa) {
        view.bloomOptions = view.bloomOptions.apply {
            enabled = bloom > 0f
            strength = bloom
        }
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = ssao }
        view.vignetteOptions = view.vignetteOptions.apply { enabled = vignette }
        view.antiAliasing = if (fxaa) View.AntiAliasing.FXAA else View.AntiAliasing.NONE
        invalidator.requestRender() // a write on a Filament object does not draw by itself
    }
}`,
  },

  "video-texture": {
    id: "video-texture",
    title: "Video Texture",
    description:
      "Video playback on a 3D plane using VideoNode — prepared off the main thread, with play/pause, looping, chroma-key, auto-sizing and an error callback.",
    tags: ["3d", "video", "model"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a video playing on a floating 3D plane. Include play/pause controls and chroma-key support. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun VideoTextureScreen() {
    var isPlaying by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<Exception?>(null) }

    Column {
        SceneView(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Prepared off the main thread: the node appears once the video is ready.
            VideoNode(
                videoPath = "videos/promo.mp4", // under assets/, or an https:// URL
                autoPlay = isPlaying,           // reactive: true plays, false pauses
                isLooping = true,
                // size = null auto-sizes from video aspect ratio (longer edge = 1 unit)
                position = Position(z = -2f),
                chromaKeyColor = null, // set to android.graphics.Color.GREEN for green-screen
                onError = { cause -> error = cause } // missing file, unsupported codec, broken stream
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (error != null) {
                Text("This video cannot be played.")
            } else {
                Button(onClick = { isPlaying = !isPlaying }) {
                    Text(if (isPlaying) "Pause" else "Play")
                }
            }
        }
    }
}`,
  },

  "gesture-interaction": {
    id: "gesture-interaction",
    title: "Gesture Interaction",
    description:
      "Full gesture handling — tap to select, double-tap to scale, long-press for info, pinch-to-scale, drag-to-move on editable nodes.",
    tags: ["3d", "gestures", "model"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a model that responds to tap (select), double-tap (scale up), long-press (show info), and supports pinch-to-scale and drag-to-move. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Scale
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun GestureInteractionScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    var enlarged by remember { mutableStateOf(false) }
    var infoText by remember { mutableStateOf("Tap a model to select it") }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            cameraManipulator = rememberCameraManipulator(),
            environment = rememberEnvironment(environmentLoader) {
                environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                    ?: createEnvironment(environmentLoader)
            },
            onGestureListener = rememberOnGestureListener(
                onSingleTapConfirmed = { event, node ->
                    infoText = if (node != null) "Selected: \${node.name}" else "Tap a model to select it"
                },
                onDoubleTap = { event, node ->
                    if (node != null) {
                        enlarged = !enlarged
                        infoText = "Double-tap: toggled scale"
                    }
                },
                onLongPress = { event, node ->
                    node?.let {
                        infoText = "Position: \${it.worldPosition}, Scale: \${it.scale}"
                    }
                }
            )
        ) {
            // scaleToUnits computes the scale of the model: the double tap changes its parent.
            Node(scale = Scale(if (enlarged) 2f else 1f)) {
                rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
                    ModelNode(
                        modelInstance = instance,
                        scaleToUnits = 1.0f,
                        isEditable = true, // enables pinch-to-scale and drag-to-move
                        autoAnimate = true
                    )
                }
            }
        }

        // Info overlay
        Text(
            text = infoText,
            modifier = Modifier.align(Alignment.TopCenter).padding(24.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                .padding(12.dp),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}`,
  },

  "compose-ui-3d": {
    id: "compose-ui-3d",
    title: "Compose UI in 3D",
    description:
      "Embed interactive Jetpack Compose UI (Cards, Buttons, Text) inside 3D space using ViewNode.",
    tags: ["3d", "compose-ui", "text"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with interactive Compose UI elements (Card with text and a button) floating in 3D space using ViewNode. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberViewNodeManager

@Composable
fun ComposeUI3DScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val windowManager = rememberViewNodeManager()
    var clickCount by remember { mutableIntStateOf(0) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(),
        viewNodeWindowManager = windowManager
    ) {
        // 3D model behind the UI
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f, position = Position(z = -1f))
        }

        // Floating Compose Card in 3D space
        ViewNode(
            windowManager = windowManager,
            position = Position(x = 0f, y = 1.2f, z = 0.5f)
        ) {
            Card(
                modifier = Modifier.width(200.dp).padding(8.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Hello 3D World!", style = MaterialTheme.typography.titleMedium)
                    Text("Clicks: $clickCount", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { clickCount++ }) {
                        Text("Click Me")
                    }
                }
            }
        }
    }
}`,
  },

  "node-hierarchy": {
    id: "node-hierarchy",
    title: "Node Hierarchy",
    description:
      "Parent-child node relationships — a spinning solar system with planet groups orbiting a central sun.",
    tags: ["3d", "hierarchy", "geometry", "animation"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D solar system where planets orbit a sun using parent-child node hierarchies. Each planet group rotates independently. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.LightManager
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader

@Composable
fun NodeHierarchyScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    var earthAngle by remember { mutableFloatStateOf(0f) }
    var marsAngle by remember { mutableFloatStateOf(0f) }

    // Animate planet orbits
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { _ ->
                earthAngle += 0.3f
                marsAngle += 0.18f
            }
        }
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = Position(x = 0f, y = 4f, z = 8f),
            targetPosition = Position(0f, 0f, 0f)
        ),
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                ?: createEnvironment(environmentLoader)
        }
    ) {
        // Sun (center)
        val sunMat = remember(materialLoader) {
            materialLoader.createColorInstance(Color.Yellow, metallic = 0f, roughness = 1f)
        }
        SphereNode(radius = 0.5f, materialInstance = sunMat)

        // Earth orbit group — parent node rotates, child offset creates orbit
        Node(rotation = Rotation(y = earthAngle)) {
            // Earth sphere
            val earthMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Blue, metallic = 0f, roughness = 0.7f)
            }
            SphereNode(radius = 0.2f, materialInstance = earthMat, position = Position(x = 2.5f))

            // Moon orbits Earth (nested hierarchy)
            Node(position = Position(x = 2.5f), rotation = Rotation(y = earthAngle * 3f)) {
                val moonMat = remember(materialLoader) {
                    materialLoader.createColorInstance(Color.LightGray, metallic = 0f, roughness = 0.9f)
                }
                SphereNode(radius = 0.06f, materialInstance = moonMat, position = Position(x = 0.4f))
            }
        }

        // Mars orbit group
        Node(rotation = Rotation(y = marsAngle)) {
            val marsMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Red, metallic = 0f, roughness = 0.8f)
            }
            SphereNode(radius = 0.15f, materialInstance = marsMat, position = Position(x = 4f))
        }

        // Sun light
        LightNode(
            type = LightManager.Type.POINT,
            apply = {
                color(1.0f, 0.95f, 0.8f)
                intensity(500_000f)
                falloff(15.0f)
            }
        )
    }
}`,
  },

  // ─── iOS Samples ────────────────────────────────────────────────────────────

  "ios-model-viewer": {
    id: "ios-model-viewer",
    title: "iOS 3D Model Viewer",
    description:
      "SwiftUI 3D scene with a USDZ model, IBL environment, orbit camera, and animation playback.",
    tags: ["3d", "model", "environment", "camera", "animation", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create a SwiftUI screen that loads a USDZ model and displays it with IBL lighting, orbit camera, and animation playback. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct ModelViewerScreen: View {
    @State private var model: ModelNode?

    var body: some View {
        SceneView { root in
            if let model {
                root.addChild(model.entity)
            }
        }
        .contentID(model != nil)  // the closure above runs once: run it again when the model is there
        .environment(.studio)
        .cameraControls(.orbit)
        .onEntityTapped { entity in
            print("Tapped: \\(entity)")
        }
        .task {
            do {
                model = try await ModelNode.load("models/car.usdz")
                model?.scaleToUnits(1.0)
                model?.playAllAnimations()
            } catch {
                print("Failed to load model: \\(error)")
            }
        }
    }
}`,
  },

  "ios-ar-model-viewer": {
    id: "ios-ar-model-viewer",
    title: "iOS AR Tap-to-Place Model Viewer",
    description:
      "AR scene with plane detection. Tap a surface to place a 3D model using ARKit + RealityKit.",
    tags: ["ar", "model", "anchor", "plane-detection", "placement", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create an iOS AR screen that detects surfaces and lets the user tap to place a USDZ model. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct ARModelViewerScreen: View {
    @State private var model: ModelNode?

    var body: some View {
        ARSceneView(
            planeDetection: .horizontal,
            showCoachingOverlay: true,
            onTapOnPlane: { position, arView in
                guard let model else { return }
                let anchor = AnchorNode.world(position: position)
                let clone = model.entity.clone(recursive: true)
                clone.scale = .init(repeating: 0.3)
                anchor.add(clone)
                arView.scene.addAnchor(anchor.entity)
            }
        )
        .edgesIgnoringSafeArea(.all)
        .task {
            do {
                model = try await ModelNode.load("models/robot.usdz")
            } catch {
                print("Failed to load model: \\(error)")
            }
        }
    }
}`,
  },

  "ios-ar-augmented-image": {
    id: "ios-ar-augmented-image",
    title: "iOS AR Augmented Image",
    description:
      "Detects reference images in the camera feed and overlays 3D content above them using ARKit.",
    tags: ["ar", "model", "image-tracking", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create an iOS AR screen that detects a printed reference image and places a 3D model above it. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit
import ARKit

struct AugmentedImageScreen: View {
    var body: some View {
        ARSceneView(
            planeDetection: .horizontal,
            imageTrackingDatabase: AugmentedImageNode.createImageDatabase([
                AugmentedImageNode.ReferenceImage(
                    name: "poster",
                    cgImage: UIImage(named: "poster_reference")!.cgImage!,
                    physicalWidth: 0.3  // 30 cm
                )
            ]),
            onImageDetected: { imageName, anchor, arView in
                // Place a spinning cube above the detected image
                let cube = GeometryNode.cube(size: 0.08, color: .systemBlue)
                    .position(.init(x: 0, y: 0.06, z: 0))
                anchor.add(cube.entity)
                arView.scene.addAnchor(anchor.entity)
                print("Detected image: \\(imageName)")
            }
        )
        .edgesIgnoringSafeArea(.all)
    }
}`,
  },

  "ios-geometry-shapes": {
    id: "ios-geometry-shapes",
    title: "iOS Procedural Geometry",
    description:
      "Procedural geometry shapes — cube, sphere, cylinder, cone, and plane — with PBR materials.",
    tags: ["3d", "geometry", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create a SwiftUI scene showing procedural geometry shapes (cube, sphere, cylinder, cone, plane) with different materials. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct GeometryShapesScreen: View {
    var body: some View {
        SceneView { root in
            // Red cube
            let cube = GeometryNode.cube(size: 0.3, color: .red, cornerRadius: 0.02)
                .position(.init(x: -0.8, y: 0, z: 0))
            root.addChild(cube.entity)

            // Metallic sphere
            let sphere = GeometryNode.sphere(
                radius: 0.2,
                material: .pbr(color: .gray, metallic: 1.0, roughness: 0.2)
            )
            .position(.init(x: -0.3, y: 0, z: 0))
            root.addChild(sphere.entity)

            // Green cylinder
            let cylinder = GeometryNode.cylinder(
                radius: 0.15, height: 0.4, color: .green
            )
            .position(.init(x: 0.2, y: 0, z: 0))
            root.addChild(cylinder.entity)

            // Blue cone
            let cone = GeometryNode.cone(
                height: 0.4, radius: 0.2, color: .systemBlue
            )
            .position(.init(x: 0.7, y: 0, z: 0))
            root.addChild(cone.entity)

            // Floor plane
            let floor = GeometryNode.plane(
                width: 3.0, depth: 3.0, color: .darkGray
            )
            .position(.init(x: 0, y: -0.25, z: 0))
            root.addChild(floor.entity)
        }
        .cameraControls(.orbit)
    }
}`,
  },

  "ios-lighting": {
    id: "ios-lighting",
    title: "iOS Lighting",
    description:
      "Directional, point, and spot lights with configurable intensity, color, and shadows.",
    tags: ["3d", "lighting", "environment", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create a SwiftUI 3D scene with directional, point, and spot lights illuminating geometry. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct LightingScreen: View {
    var body: some View {
        SceneView { root in
            // Ground plane
            let floor = GeometryNode.plane(
                width: 4.0, depth: 4.0, color: .lightGray
            )
            root.addChild(floor.entity)

            // Metallic sphere to show reflections
            let sphere = GeometryNode.sphere(
                radius: 0.3,
                material: .pbr(color: .white, metallic: 0.8, roughness: 0.3)
            )
            .position(.init(x: 0, y: 0.3, z: 0))
            root.addChild(sphere.entity)

            // Directional light (sun) with shadows
            let sun = LightNode.directional(
                color: .warm,
                intensity: 1500,
                castsShadow: true
            )
            sun.entity.look(at: .zero, from: [3, 5, 3], relativeTo: nil)
            root.addChild(sun.entity)

            // Point light (red)
            let pointLight = LightNode.point(
                color: .custom(r: 1.0, g: 0.2, b: 0.2),
                intensity: 5000,
                attenuationRadius: 5.0
            )
            .position(.init(x: -1.0, y: 1.0, z: 0.5))
            root.addChild(pointLight.entity)

            // Spot light (blue)
            let spotLight = LightNode.spot(
                color: .custom(r: 0.2, g: 0.4, b: 1.0),
                intensity: 8000,
                innerAngle: .pi / 8,
                outerAngle: .pi / 4,
                attenuationRadius: 8.0
            )
            .position(.init(x: 1.0, y: 2.0, z: 0.5))
            spotLight.entity.look(at: .zero, from: spotLight.entity.position, relativeTo: nil)
            root.addChild(spotLight.entity)
        }
        .cameraControls(.orbit)
    }
}`,
  },

  "ios-physics": {
    id: "ios-physics",
    title: "iOS Physics Demo",
    description:
      "Interactive physics simulation with bouncing spheres, gravity, and configurable restitution.",
    tags: ["3d", "physics", "geometry", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create a SwiftUI 3D scene where tapping spawns coloured spheres that fall under gravity and bounce off a floor. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct PhysicsDemoScreen: View {
    @State private var sphereColors: [SimpleMaterial.Color] = [
        .red, .blue, .green, .orange, .purple, .yellow
    ]
    @State private var spawnCount = 0

    var body: some View {
        SceneView { root in
            // Static floor
            let floor = GeometryNode.plane(
                width: 4.0, depth: 4.0, color: .darkGray
            )
            PhysicsNode.static(floor.entity, restitution: 0.8)
            root.addChild(floor.entity)

            // Spawn initial spheres at different heights
            for i in 0..<6 {
                let color = sphereColors[i % sphereColors.count]
                let sphere = GeometryNode.sphere(radius: 0.15, color: color)
                    .position(.init(
                        x: Float(i % 3) * 0.5 - 0.5,
                        y: Float(i / 3) * 1.0 + 1.5,
                        z: 0
                    ))
                    .withGroundingShadow()
                PhysicsNode.dynamic(
                    sphere.entity,
                    mass: 1.0,
                    restitution: 0.7,
                    friction: 0.3
                )
                root.addChild(sphere.entity)
            }

            // Walls to keep spheres in bounds
            let wallLeft = GeometryNode.cube(size: 0.05, color: .clear)
                .position(.init(x: -2, y: 1, z: 0))
            wallLeft.entity.scale = .init(x: 0.05, y: 4, z: 4)
            PhysicsNode.static(wallLeft.entity)
            root.addChild(wallLeft.entity)

            let wallRight = GeometryNode.cube(size: 0.05, color: .clear)
                .position(.init(x: 2, y: 1, z: 0))
            wallRight.entity.scale = .init(x: 0.05, y: 4, z: 4)
            PhysicsNode.static(wallRight.entity)
            root.addChild(wallRight.entity)
        }
        .cameraControls(.orbit)
    }
}`,
  },

  "ios-text-labels": {
    id: "ios-text-labels",
    title: "iOS 3D Text Labels",
    description:
      "Camera-facing 3D text labels using TextNode and BillboardNode for always-facing-camera behavior.",
    tags: ["3d", "text", "geometry", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create a SwiftUI 3D scene with floating text labels that always face the camera, showing planet names. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct TextLabelsScreen: View {
    let planets: [(name: String, color: SimpleMaterial.Color, position: SIMD3<Float>)] = [
        ("Earth", .systemBlue, .init(x: -1.0, y: 0, z: 0)),
        ("Mars", .systemRed, .init(x: 0, y: 0, z: 0)),
        ("Venus", .systemOrange, .init(x: 1.0, y: 0, z: 0)),
    ]

    var body: some View {
        SceneView { root in
            for planet in planets {
                // Planet sphere
                let sphere = GeometryNode.sphere(
                    radius: 0.2, color: planet.color
                )
                .position(planet.position)
                root.addChild(sphere.entity)

                // Billboard text label above the planet
                let label = BillboardNode.text(
                    planet.name,
                    fontSize: 0.04,
                    color: .white
                )
                .position(.init(
                    x: planet.position.x,
                    y: planet.position.y + 0.35,
                    z: planet.position.z
                ))
                root.addChild(label.entity)
            }
        }
        .cameraControls(.orbit)
    }
}`,
  },

  "ios-video-player": {
    id: "ios-video-player",
    title: "iOS Video on 3D Surface",
    description: "Video playback on a 3D plane using VideoNode with play/pause controls.",
    tags: ["3d", "video", "ios", "swift"],
    dependency: `https://github.com/sceneview/sceneview — exact: "4.68.0"`,
    spmDependency: "https://github.com/sceneview/sceneview",
    prompt:
      "Create a SwiftUI 3D scene with a video playing on a floating 3D plane. Include play/pause controls. Use SceneViewSwift.",
    language: "swift",
    code: `import SwiftUI
import SceneViewSwift
import RealityKit

struct VideoPlayerScreen: View {
    @State private var videoNode: VideoNode?
    @State private var isPlaying = false

    var body: some View {
        ZStack {
            SceneView { root in
                if let videoNode {
                    root.addChild(videoNode.entity)
                }
            }
            .contentID(videoNode != nil)  // the closure above runs once: run it again when the node is there
            .cameraControls(.orbit)
            .onAppear {
                videoNode = VideoNode.load(
                    "videos/intro.mp4",
                    width: 1.6,
                    height: 0.9,
                    loop: true
                )
                .position(.init(x: 0, y: 0.5, z: -2))
            }

            // Play/Pause overlay
            VStack {
                Spacer()
                HStack(spacing: 30) {
                    Button(action: {
                        videoNode?.play()
                        isPlaying = true
                    }) {
                        Image(systemName: "play.fill")
                            .font(.title)
                    }
                    Button(action: {
                        videoNode?.pause()
                        isPlaying = false
                    }) {
                        Image(systemName: "pause.fill")
                            .font(.title)
                    }
                    Button(action: {
                        videoNode?.stop()
                        isPlaying = false
                    }) {
                        Image(systemName: "stop.fill")
                            .font(.title)
                    }
                }
                .padding()
                .background(.ultraThinMaterial)
                .cornerRadius(16)
                .padding(.bottom, 40)
            }
        }
    }
}`,
  },

  // ─── New Android Samples ──────────────────────────────────────────────

  "image-node": {
    id: "image-node",
    title: "Image Node",
    description:
      "Display images on 3D planes using ImageNode — from assets, resources, or Bitmaps.",
    tags: ["3d", "image", "geometry"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with images displayed on floating planes using ImageNode. Show examples from file, resource, and Bitmap. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode

@Composable
fun ImageNodeScreen() {
    val engine = rememberEngine()
    val environmentLoader = rememberEnvironmentLoader(engine)

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = Position(x = 0f, y = 1f, z = 4f),
            targetPosition = Position(0f, 0.5f, 0f)
        ),
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                ?: createEnvironment(environmentLoader)
        },
        mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f }
    ) {
        // Image from assets file
        ImageNode(
            imageFileLocation = "images/logo.png",
            size = Size(1f, 1f),
            position = Position(x = -1.2f, y = 0.5f, z = 0f)
        )

        // Image from drawable resource
        ImageNode(
            imageResId = android.R.drawable.ic_menu_gallery, // or R.drawable.your_image
            position = Position(x = 0f, y = 0.5f, z = 0f)
        )

        // Image from Bitmap (e.g., dynamically generated)
        val bitmap = remember {
            Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).apply {
                val canvas = android.graphics.Canvas(this)
                canvas.drawColor(android.graphics.Color.WHITE)
                val paint = Paint().apply {
                    color = android.graphics.Color.BLUE
                    textSize = 48f
                    textAlign = Paint.Align.CENTER
                }
                canvas.drawText("SceneView", 128f, 140f, paint)
            }
        }
        ImageNode(
            bitmap = bitmap,
            size = Size(1f, 1f),
            position = Position(x = 1.2f, y = 0.5f, z = 0f)
        )
    }
}`,
  },

  "billboard-sprite": {
    id: "billboard-sprite",
    title: "Billboard Sprite",
    description:
      "Always-facing-camera sprites using BillboardNode — useful for markers, icons, and info overlays in 3D space.",
    tags: ["3d", "billboard", "image"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with billboard sprites that always face the camera, useful for markers and info overlays. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun BillboardSpriteScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val context = LocalContext.current

    // Create marker bitmaps
    val markerBitmap = remember {
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            val canvas = android.graphics.Canvas(this)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = android.graphics.Color.RED
            canvas.drawCircle(32f, 32f, 28f, paint)
            paint.color = android.graphics.Color.WHITE
            paint.textSize = 32f
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText("!", 32f, 44f, paint)
        }
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = Position(x = 0f, y = 2f, z = 5f),
            targetPosition = Position(0f, 0.5f, 0f)
        ),
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                ?: createEnvironment(environmentLoader)
        },
        mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f }
    ) {
        // A model with billboard markers above it
        rememberModelInstance(modelLoader, "models/toy_car.glb")?.let { instance ->
            ModelNode(modelInstance = instance, scaleToUnits = 1.0f)
        }

        // Billboard markers that always face the camera
        BillboardNode(
            bitmap = markerBitmap,
            widthMeters = 0.3f,
            heightMeters = 0.3f,
            position = Position(x = 0.5f, y = 1.2f, z = 0f)
        )

        BillboardNode(
            bitmap = markerBitmap,
            widthMeters = 0.3f,
            heightMeters = 0.3f,
            position = Position(x = -0.5f, y = 0.8f, z = 0.3f)
        )
    }
}`,
  },

  "animation-state": {
    id: "animation-state",
    title: "Animation State Machine",
    description:
      "Reactive animation driven by Compose state — switch between Idle, Walk, and Run animations on a character model.",
    tags: ["3d", "model", "animation"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with a character model that switches between Idle, Walk, and Run animations based on button clicks. Use animationName for state-driven animation. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimationStateScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    var currentAnim by remember { mutableStateOf("Idle") }

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = Position(x = 0f, y = 1f, z = 3f),
                targetPosition = Position(0f, 0.8f, 0f)
            ),
            environment = rememberEnvironment(environmentLoader) {
                environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                    ?: createEnvironment(environmentLoader)
            },
            mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f }
        ) {
            rememberModelInstance(modelLoader, "models/character.glb")?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.5f,
                    centerOrigin = Position(y = -1f),
                    autoAnimate = false,
                    animationName = currentAnim,
                    animationLoop = true,
                    animationSpeed = if (currentAnim == "Run") 1.5f else 1f
                )
            }
        }

        // Animation controls
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            listOf("Idle", "Walk", "Run").forEach { anim ->
                Button(
                    onClick = { currentAnim = anim },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (currentAnim == anim)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Text(anim)
                }
            }
        }
    }
}`,
  },

  "spring-animation": {
    id: "spring-animation",
    title: "Spring Animation",
    description:
      "Smooth spring-based node animations using Compose animateFloatAsState with spring spec for natural motion.",
    tags: ["3d", "animation", "spring", "geometry"],
    dependency: "io.github.sceneview:sceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create a 3D scene with geometry nodes that animate position using spring physics via Compose's animateFloatAsState. Tap to toggle positions with springy motion. Use SceneView \`io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.createEnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberMaterialLoader

@Composable
fun SpringAnimationScreen() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    var expanded by remember { mutableStateOf(false) }

    // Spring-animated positions
    val cubeX by animateFloatAsState(
        targetValue = if (expanded) -2f else -0.5f,
        animationSpec = spring(dampingRatio = 0.4f, stiffness = 200f)
    )
    val sphereY by animateFloatAsState(
        targetValue = if (expanded) 2f else 0.5f,
        animationSpec = spring(dampingRatio = 0.3f, stiffness = 150f)
    )
    val cylinderX by animateFloatAsState(
        targetValue = if (expanded) 2f else 0.5f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 300f)
    )
    val uniformScale by animateFloatAsState(
        targetValue = if (expanded) 1.5f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 250f)
    )

    Column {
        SceneView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = Position(x = 0f, y = 2f, z = 6f),
                targetPosition = Position(0f, 0.5f, 0f)
            ),
            environment = rememberEnvironment(environmentLoader) {
                environmentLoader.createHDREnvironment("environments/sky_2k.hdr")
                    ?: createEnvironment(environmentLoader)
            },
            mainLightNode = rememberMainLightNode(engine) { intensity = 100_000f }
        ) {
            // Floor
            val floorMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.DarkGray, roughness = 0.9f)
            }
            PlaneNode(size = Size(x = 8f, z = 8f), materialInstance = floorMat)

            // Spring-animated cube
            val redMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Red, metallic = 0.2f, roughness = 0.4f)
            }
            CubeNode(
                size = Size(0.4f * uniformScale),
                materialInstance = redMat,
                position = Position(x = cubeX, y = 0.3f * uniformScale, z = 0f)
            )

            // Spring-animated sphere
            val blueMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Blue, metallic = 0.8f, roughness = 0.1f)
            }
            SphereNode(
                radius = 0.3f * uniformScale,
                materialInstance = blueMat,
                position = Position(x = 0f, y = sphereY, z = 0f)
            )

            // Spring-animated cylinder
            val greenMat = remember(materialLoader) {
                materialLoader.createColorInstance(Color.Green, metallic = 0.3f, roughness = 0.5f)
            }
            CylinderNode(
                radius = 0.2f * uniformScale,
                height = 0.6f * uniformScale,
                materialInstance = greenMat,
                position = Position(x = cylinderX, y = 0.3f * uniformScale, z = 0f)
            )
        }

        Button(
            onClick = { expanded = !expanded },
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(16.dp)
        ) {
            Text(if (expanded) "Contract" else "Expand")
        }
    }
}`,
  },

  "ar-surface-cursor": {
    id: "ar-surface-cursor",
    title: "AR Surface Cursor",
    description:
      "AR scene with a center-screen reticle using HitResultNode that follows the detected surface.",
    tags: ["ar", "cursor", "plane-detection", "placement"],
    dependency: "io.github.sceneview:arsceneview:" + LATEST_SCENEVIEW_RELEASE + "",
    prompt: `Create an AR screen with a surface cursor (reticle) in the center of the screen that follows detected surfaces, using HitResultNode. Tap to place a model at the cursor position. Use SceneView \`io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}\`.`,
    code: `import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.createAnchorOrNull
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener

@Composable
fun ARSurfaceCursorScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val view = LocalView.current
    var placedAnchors by remember { mutableStateOf(listOf<Anchor>()) }
    var latestFrame by remember { mutableStateOf<Frame?>(null) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        planeRenderer = true,
        sessionConfiguration = { session, config ->
            config.depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                Config.DepthMode.AUTOMATIC else Config.DepthMode.DISABLED
            config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
        },
        onSessionUpdated = { _, frame -> latestFrame = frame },
        // A confirmed single tap, never a raw ACTION_UP: the end of a drag or a pinch on a
        // placed model must not drop another one. Leaving onTouchEvent unset keeps those gestures.
        onGestureListener = rememberOnGestureListener(
            onSingleTapConfirmed = { _, node ->
                if (node == null) { // empty space, not a placed model
                    // Place at the cursor (screen centre), wherever the finger landed.
                    latestFrame?.hitTest(view.width / 2f, view.height / 2f)
                        ?.firstOrNull { (it.trackable as? Plane)?.isPoseInPolygon(it.hitPose) == true }
                        ?.createAnchorOrNull()
                        ?.let { placedAnchors = placedAnchors + it } // keep every placed model
                }
            }
        )
    ) {
        // Surface cursor — follows the center of the screen
        val cursorMat = remember(materialLoader) {
            materialLoader.createColorInstance(Color.White.copy(alpha = 0.6f))
        }
        HitResultNode(xPx = view.width / 2f, yPx = view.height / 2f) {
            CylinderNode(
                radius = 0.03f,
                height = 0.005f,
                materialInstance = cursorMat,
                // Not touchable, so a tap on the reticle still counts as empty space.
                apply = { isTouchable = false }
            )
        }

        // Placed models: one ModelInstance per node, two nodes on the same one draw a ghost.
        for (anchor in placedAnchors) {
            key(anchor) {
                AnchorNode(anchor = anchor) {
                    rememberModelInstance(modelLoader, "models/chair.glb")?.let { instance ->
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = 0.5f,
                            isEditable = true
                        )
                    }
                }
            }
        }
    }
}`,
  },

  // ── Web Samples (the sceneview-web npm package) ─────────────────────────

  "web-model-viewer": {
    id: "web-model-viewer",
    title: "Web 3D Model Viewer",
    description:
      "Browser-based 3D model viewer using Filament.js (WebGL2/WASM) — same engine as SceneView Android",
    tags: ["3d", "model", "web", "filament-js"],
    dependency: "sceneview-web",
    language: "html",
    prompt:
      "Create a browser-based 3D model viewer with the sceneview-web npm package. Load a GLB model, with orbit controls.",
    code: WEB_MODEL_VIEWER_PAGE,
  },

  "web-environment": {
    id: "web-environment",
    title: "Web Environment Lighting",
    description: "Browser 3D scene with IBL environment lighting and skybox from KTX files",
    tags: ["3d", "environment", "web", "filament-js", "lighting"],
    dependency: "sceneview-web",
    language: "html",
    prompt:
      "Create a browser 3D viewer with environment lighting (IBL + skybox) using the sceneview-web npm package.",
    code: WEB_ENVIRONMENT_PAGE,
  },
};

export function buildSamples(
  handwritten: Record<SampleId, Sample>,
  recipes: readonly GeneratedRecipe[],
  overrides: Record<string, RecipeSampleOverride> = RECIPE_SAMPLE_OVERRIDES
): { samples: Record<SampleId, Sample>; aliases: Record<string, SampleId> } {
  const samples: Record<SampleId, Sample> = {};
  const aliases: Record<string, SampleId> = {};
  const seenRecipeIds = new Set<string>();

  for (const recipe of recipes) {
    const normalizedRecipeId = recipe.id.toLowerCase();
    if (seenRecipeIds.has(normalizedRecipeId)) {
      throw new Error(`Duplicate recipe id "${recipe.id}"`);
    }
    seenRecipeIds.add(normalizedRecipeId);

    const override = overrides[recipe.id];
    const sampleId = override?.sampleId ?? recipe.id;

    if (sampleId in samples) {
      throw new Error(
        `Sample id collision: recipe "${recipe.id}" maps to "${sampleId}", which is already registered.`
      );
    }
    if (sampleId in handwritten) {
      throw new Error(
        `Sample id collision: recipe "${recipe.id}" resolves to "${sampleId}", which collides with a hand-written sample. Remove "${sampleId}" from HANDWRITTEN_SAMPLES or map it via RECIPE_SAMPLE_OVERRIDES.`
      );
    }

    const dependency = recipe.isAr
      ? `io.github.sceneview:arsceneview:${LATEST_SCENEVIEW_RELEASE}`
      : `io.github.sceneview:sceneview:${LATEST_SCENEVIEW_RELEASE}`;

    const sample: Sample = {
      id: sampleId,
      title: recipe.title,
      description: recipe.intent ?? recipe.prompt ?? recipe.title,
      tags: override ? [...override.tags] : [recipe.isAr ? "ar" : "3d", "recipe"],
      dependency,
      ...(recipe.extraDependencies.length > 0
        ? { extraDependencies: [...recipe.extraDependencies] }
        : {}),
      ...(recipe.requirements?.length ? { requirements: [...recipe.requirements] } : {}),
      prompt: recipe.prompt ?? recipe.intent ?? "",
      code: recipe.code,
      compiledInCi: true,
      recipeId: recipe.id,
      ...(recipe.demo ? { demoId: recipe.demo } : {}),
      sourceUrl: recipe.sourceUrl,
    };

    samples[sampleId] = sample;
    if (recipe.id !== sampleId) {
      aliases[recipe.id] = sampleId;
    }
  }

  for (const [id, sample] of Object.entries(handwritten)) {
    if (id in samples) {
      throw new Error(`Sample id collision: hand-written sample "${id}" collides with a recipe.`);
    }
    samples[id] = sample;
  }

  for (const [alias, target] of Object.entries(aliases)) {
    if (alias in samples && alias !== target) {
      throw new Error(
        `Recipe alias collision: "${alias}" (for "${target}") collides with an existing sample id.`
      );
    }
  }

  return { samples, aliases };
}

const built = buildSamples(HANDWRITTEN_SAMPLES, GENERATED_RECIPES, RECIPE_SAMPLE_OVERRIDES);

export const SAMPLES: Record<SampleId, Sample> = built.samples;
export const RECIPE_ID_ALIASES: Record<string, SampleId> = built.aliases;
export const SAMPLE_IDS: SampleId[] = Object.keys(SAMPLES);
/** Canonical ids plus recipe-file aliases: what `get_sample` accepts. */
export const ACCEPTED_SAMPLE_IDS: string[] = [...SAMPLE_IDS, ...Object.keys(RECIPE_ID_ALIASES)];

export function getSample(id: string): Sample | undefined {
  const canonicalId = RECIPE_ID_ALIASES[id] ?? id;
  return SAMPLES[canonicalId];
}
