package trial.batch2.s03

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.google.ar.core.AugmentedFace
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.arcore.position
import io.github.sceneview.ar.arcore.rotation
import io.github.sceneview.ar.frontCameraConfig
import io.github.sceneview.math.Position
import io.github.sceneview.math.colorOf
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ArFaceFilterScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val glasses = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/SunglassesKhronos.glb",
    )
    val maskMaterial = remember(materialLoader) {
        materialLoader.createColorInstance(colorOf(r = 0.4f, g = 0.7f, b = 1.0f, a = 0.3f))
    }
    var trackedFaces by remember { mutableStateOf(emptyList<AugmentedFace>()) }

    ARSceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        planeRenderer = false,
        sessionFeatures = setOf(Session.Feature.FRONT_CAMERA),
        sessionCameraConfig = ::frontCameraConfig,
        augmentedFaceMode = Config.AugmentedFaceMode.MESH3D,
        planeFindingMode = Config.PlaneFindingMode.DISABLED,
        onSessionUpdated = { session, _ ->
            trackedFaces = session.getAllTrackables(AugmentedFace::class.java)
                .filter { it.trackingState == TrackingState.TRACKING }
        },
    ) {
        trackedFaces.forEach { face ->
            key(face) {
                AugmentedFaceNode(
                    augmentedFace = face,
                    meshMaterialInstance = maskMaterial,
                )
                val centerPose = face.centerPose
                Node(position = centerPose.position, rotation = centerPose.rotation) {
                    glasses?.let { instance ->
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = 0.15f,
                            position = Position(z = 0.05f),
                        )
                    }
                }
            }
        }
    }
}
