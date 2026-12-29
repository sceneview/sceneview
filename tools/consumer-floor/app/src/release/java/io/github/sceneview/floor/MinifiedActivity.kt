package io.github.sceneview.floor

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.ar.core.Anchor
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderer
import io.github.sceneview.rememberScene
import io.github.sceneview.rememberView
import io.github.sceneview.environment.rememberHDREnvironment
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.google.android.filament.Box as FilamentBox

private const val TAG = "Minified"
private const val MODEL = "robot_expressive.glb"
private const val RECORDING = "bundled-pixel9-sample.mp4"

/**
 * The release build of this app: R8 in full mode, and no rule of its own. It goes through what
 * Filament's native code finds by name, so a missing consumer rule closes it here and not in the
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
    val environmentLoader = rememberEnvironmentLoader(engine)
    val view = rememberView(engine)
    val renderer = rememberRenderer(engine)
    val scene = rememberScene(engine)
    // The default environment reads KTX files, the second one an HDR file.
    val ktx = rememberEnvironment(environmentLoader)
    val hdr = rememberHDREnvironment(environmentLoader, "neutral.hdr")
    val model = rememberModelInstance(modelLoader, MODEL)
    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        view = view,
        renderer = renderer,
        scene = scene,
        environment = hdr ?: ktx,
    ) {
        model?.let { ModelNode(modelInstance = it, scaleToUnits = 1f) }
        ViewNode(position = Position(y = 0.8f)) {
            Box(Modifier.size(48.dp).background(Color.Red))
        }
    }
    LaunchedEffect(model, hdr) {
        if (model == null || hdr == null) return@LaunchedEffect
        repeat(30) { withFrameNanos { } }
        checkNativeLookups(engine, renderer, scene, view, model.entities)
    }
}

private fun checkNativeLookups(engine: Engine, renderer: Renderer, scene: Scene, view: View, entities: IntArray) {
    val renderables = engine.renderableManager
    val renderable = renderables.getInstance(entities.first { renderables.hasComponent(it) })

    val box = renderables.getAxisAlignedBoundingBox(renderable, FilamentBox())
    check(box.halfExtent.any { it > 0f }) { "Box: ${box.halfExtent.toList()}" }

    val parameters = renderables.getMaterialInstanceAt(renderable, 0).material.parameters
    check(parameters.any { it.name == "baseColorFactor" && it.type != null && it.precision != null }) {
        "ParameterInfo: ${parameters.size}"
    }

    val light = EntityManager.get().create()
    LightManager.Builder(LightManager.Type.DIRECTIONAL)
        .shadowOptions(LightManager.ShadowOptions().apply { mapSize = 512 })
        .build(engine, light)
    val lights = engine.lightManager
    check(lights.getShadowOptions(lights.getInstance(light)).mapSize == 512) { "ShadowOptions" }
    engine.destroyEntity(light)
    EntityManager.get().destroy(light)

    val history = Array(1) { Renderer.FrameInfo() }
    check(renderer.getFrameInfoHistory(history) == 1 && history[0].frameId > 0) { "FrameInfo" }

    var count = 0
    scene.forEach { count++ }
    check(count > 0) { "ForEachCallback" }

    view.pick(view.viewport.width / 2, view.viewport.height / 2, Handler(Looper.getMainLooper())) { hit ->
        Log.i(TAG, "3D works: ${parameters.size} parameters, $count entities, picked ${hit.renderable}")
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
    var frames by remember { mutableStateOf(0) }
    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        playbackDataset = recording,
        onSessionFailed = { throw it },
        onPlaybackFailed = { throw it },
        onSessionUpdated = { session, frame ->
            if (frame.camera.trackingState == TrackingState.TRACKING) frames++
            if (anchor == null) {
                anchor = session.getAllTrackables(Plane::class.java)
                    .firstOrNull { it.trackingState == TrackingState.TRACKING && it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                    ?.let { it.createAnchor(it.centerPose) }
            }
        },
    ) {
        anchor?.let { placed ->
            AnchorNode(anchor = placed) {
                model?.let { ModelNode(modelInstance = it, scaleToUnits = 0.4f) }
            }
        }
    }
    LaunchedEffect(anchor != null && model != null && frames >= 5) {
        if (anchor != null && model != null) Log.i(TAG, "AR works: $frames tracked frames, model placed on a plane")
    }
}
