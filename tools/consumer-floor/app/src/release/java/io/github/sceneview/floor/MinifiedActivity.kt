package io.github.sceneview.floor

import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.utils.AutomationEngine
import com.google.android.filament.utils.ImageDiff
import com.google.android.filament.utils.ImageDiff.Result.Status
import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.distance
import dev.romainguy.kotlin.math.dot
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.firstByTypeOrNull
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ImageNode
import io.github.sceneview.node.Node
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberView
import io.github.sceneview.environment.rememberHDREnvironment
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.google.android.filament.Box as FilamentBox

private const val TAG = "Minified"
private const val MODEL = "robot_expressive.glb"
private const val DRACO_MODEL = "khronos_fox.glb"
private const val RECORDING = "bundled-pixel9-sample.mp4"
private val PANEL = Position(x = -0.25f, y = -0.45f)

/**
 * The release build of this app: R8 in full mode, and no rule of its own. It goes through what
 * Filament's native code finds by name, with animated models, one of them compressed with Draco, a
 * text, an image and a Compose view. So a missing consumer rule closes it here and not in the
 * app of a user. `.github/checks/minified.sh` reads the "… works" lines.
 *
 *     adb shell am start -n io.github.sceneview.floor/.MinifiedActivity --es screen 3d|ar|ar-live
 */
class MinifiedActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val screen = intent.getStringExtra("screen") ?: "3d"
        setContent {
            when (screen) {
                "ar" -> RecordedAR()
                "ar-live" -> MinifiedAR(recording = null)
                else -> Minified3D()
            }
        }
    }
}

@OptIn(ExperimentalSceneViewApi::class)
@Composable
private fun Minified3D() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val view = rememberView(engine)
    val renderer = rememberRenderer(engine)
    val scene = rememberScene(engine)
    // The default environment reads KTX files, the second one an HDR file.
    val ktx = rememberEnvironment(environmentLoader)
    val hdr = rememberHDREnvironment(environmentLoader, "neutral.hdr")
    val robot = rememberModelInstance(modelLoader, MODEL)
    val fox = rememberModelInstance(modelLoader, DRACO_MODEL)
    var panel by remember { mutableStateOf<ImageNode?>(null) }
    val picture = remember { Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF2E7D32.toInt()) } }
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        environmentLoader = environmentLoader,
        view = view,
        renderer = renderer,
        scene = scene,
        environment = hdr ?: ktx,
    ) {
        robot?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f, position = Position(x = -0.25f)) }
        fox?.let { ModelNode(modelInstance = it, scaleToUnits = 0.5f, position = Position(x = 0.25f)) }
        TextNode(text = "Minified", position = Position(y = 0.55f))
        ImageNode(bitmap = picture, size = Size(0.2f, 0.2f), position = PANEL, apply = { panel = this })
        ViewNode(position = Position(x = 0.25f, y = -0.45f)) {
            Box(Modifier.size(48.dp).background(Color.Red))
        }
    }
    LaunchedEffect(robot, fox, hdr) {
        if (robot == null || fox == null || hdr == null) return@LaunchedEffect
        repeat(10) { withFrameNanos { } }
        val before = listOf(robot, fox).map { pose(engine, it.entities) }
        repeat(20) { withFrameNanos { } }
        val after = listOf(robot, fox).map { pose(engine, it.entities) }
        check(before[0] != after[0]) { "The robot does not move" }
        check(before[1] != after[1]) { "The Draco fox does not move" }
        checkNodeAnimations(checkNotNull(panel))
        checkImageDiffAndAutomation(picture)
        checkNativeLookups(engine, materialLoader, renderer, scene, view, robot.entities)
    }
}

private fun pose(engine: Engine, entities: IntArray): List<Float> {
    val transforms = engine.transformManager
    return entities.filter { transforms.hasComponent(it) }
        .flatMap { transforms.getTransform(transforms.getInstance(it), FloatArray(16)).toList() }
}

/** The green panel goes up and turns by 45 degrees: Android finds the accessors that move it by name. */
private suspend fun checkNodeAnimations(panel: Node) {
    val up = PANEL + Position(y = 0.1f)
    val turned = Quaternion.fromAxisAngle(Float3(z = 1f), 45f)
    // One value: the animator reads the start by name too.
    val animators = listOf(panel.animatePositions(up), panel.animateQuaternions(panel.quaternion, turned))
    animators[0].setCurrentFraction(0f)
    // A copy: the animator may keep changing the object that the node answers.
    val start = Float3(panel.position)
    animators.forEach { it.setDuration(500).start() }
    while (animators.any { it.isRunning }) withFrameNanos { }
    // What Android wrote by name. The node alone does not tell: it reads the values from the animator.
    val position = animators[0].target as Float3
    val quaternion = animators[1].target as Quaternion
    val failures = listOfNotNull(
        "start $start".takeIf { distance(start, PANEL) > 0.001f },
        "target position $position".takeIf { distance(position, up) > 0.001f },
        "target quaternion $quaternion".takeIf { abs(dot(quaternion, turned)) < 0.999f },
        "position ${panel.position}".takeIf { distance(panel.position, up) > 0.001f },
        "quaternion ${panel.quaternion}".takeIf { abs(dot(panel.quaternion, turned)) < 0.999f },
    )
    check(failures.isEmpty()) { "Node animations that do not move the node: $failures" }
}

/** What filament-utils looks up. SceneView does not use it, but it is in every app that has SceneView. */
private fun checkImageDiffAndAutomation(picture: Bitmap) {
    val other = picture.copy(Bitmap.Config.ARGB_8888, true).apply { eraseColor(0xFFFF0000.toInt()) }
    val small = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    val statuses = listOf(picture, other, small).map { ImageDiff.compareBasic(picture, it, ImageDiff.Config(), null).status }
    check(statuses == listOf(Status.PASSED, Status.PIXEL_DIFFERENCE, Status.SIZE_MISMATCH)) { "ImageDiff: $statuses" }

    val automation = AutomationEngine()
    check(automation.viewerOptions.groundShadowStrength > 0f) { "ViewerOptions" }
    check(automation.cameraSettings.focalLength > 0f) { "CameraSettings" }
}

private fun checkNativeLookups(
    engine: Engine,
    materialLoader: MaterialLoader,
    renderer: Renderer,
    scene: Scene,
    view: View,
    entities: IntArray,
) {
    val renderables = engine.renderableManager
    val renderable = renderables.getInstance(entities.first { renderables.hasComponent(it) })

    val box = renderables.getAxisAlignedBoundingBox(renderable, FilamentBox())
    check(box.halfExtent.any { it > 0f }) { "Box: ${box.halfExtent.toList()}" }

    val material = materialLoader.createColorInstance(Color.Red)
    val parameters = material.material.parameters
    check(parameters.any { it.name == "color" && it.type != null && it.precision != null }) {
        "ParameterInfo: ${parameters.map { it.name }}"
    }
    materialLoader.destroyMaterialInstance(material)

    val light = EntityManager.get().create()
    LightManager.Builder(LightManager.Type.DIRECTIONAL)
        .shadowOptions(LightManager.ShadowOptions().apply { mapSize = 512 })
        .build(engine, light)
    val lights = engine.lightManager
    check(lights.getShadowOptions(lights.getInstance(light)).mapSize == 512) { "ShadowOptions" }
    engine.destroyEntity(light)
    EntityManager.get().destroy(light)

    val history = Array(1) { Renderer.FrameInfo() }
    val frames = renderer.getFrameInfoHistory(history)  // Can be empty on an emulator. A missing field throws.

    var count = 0
    scene.forEach { count++ }
    check(count > 0) { "ForEachCallback" }

    view.pick(view.viewport.width / 2, view.viewport.height / 2, Handler(Looper.getMainLooper())) { hit ->
        Log.i(TAG, "3D works: ${parameters.size} parameters, $count entities, $frames frame of history, picked ${hit.renderable}")
    }
}

@Composable
private fun RecordedAR() {
    val context = LocalContext.current
    val recording by produceState<File?>(null) {
        value = withContext(Dispatchers.IO) {
            File(context.filesDir, RECORDING).also { file ->
                context.assets.open(RECORDING).use { input -> file.outputStream().use(input::copyTo) }
            }
        }
    }
    recording?.let { MinifiedAR(it) }
}

@Composable
private fun MinifiedAR(recording: File?) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, MODEL)
    var anchor by remember { mutableStateOf<Anchor?>(null) }
    var frames by remember { mutableIntStateOf(0) }  // Since the model was placed.
    val screen = LocalView.current
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        playbackDataset = recording,
        onSessionFailed = { throw it },
        onPlaybackFailed = { throw it },
        onSessionUpdated = { session, frame ->
            // The floor is the lowest plane: a seat and a table face up too. The first planes, still small, move.
            val floor = session.getAllTrackables(Plane::class.java)
                .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }
                .filter { it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                .minByOrNull { it.centerPose.ty() }
                ?.takeIf { minOf(it.extentX, it.extentZ) >= 1f }
            val placed = anchor
            if (frame.camera.trackingState == TrackingState.TRACKING && model != null && floor != null) {
                // What the camera looks at, so that the pictures show the model.
                if (placed == null) anchor = frame.hitTest(screen.width / 2f, screen.height / 2f)
                    .firstByTypeOrNull(planeTypes = setOf(floor.type), predicate = { it.trackable == floor })
                    ?.createAnchor()
                else if (++frames % 20 == 0) {
                    val height = ((placed.pose.ty() - floor.centerPose.ty()) * 100).roundToInt()
                    Log.i(TAG, "AR works: $frames tracked frames with the model, $height cm above the floor")
                }
            }
        },
    ) {
        anchor?.let { placed ->
            AnchorNode(anchor = placed) {
                model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.4f) }
            }
        }
    }
}
