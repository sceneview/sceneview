package trial.batch2.s06

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.ar.core.Config
import io.github.sceneview.ar.AutoPlacementModel
import io.github.sceneview.ar.AutoPlacementScene
import io.github.sceneview.ar.PlacementSize
import io.github.sceneview.ar.rememberARCameraStream
import io.github.sceneview.ar.rememberAutoPlacementState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun ArOcclusionContactShadowScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val cameraStream = rememberARCameraStream(materialLoader)
    val chair = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/SheenChair.glb",
    )
    val state = rememberAutoPlacementState().apply {
        hidesWhenTooClose = true
        allowsOffPolygonFloorDrag = true
    }

    SideEffect {
        cameraStream.isDepthOcclusionEnabled = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AutoPlacementScene(
            assetReady = chair != null,
            modifier = Modifier.fillMaxSize(),
            state = state,
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            groundShadows = true,
            cameraStream = cameraStream,
            sessionConfiguration = { session, config ->
                config.depthMode = if (session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                    Config.DepthMode.AUTOMATIC
                } else {
                    Config.DepthMode.DISABLED
                }
            },
        ) { placement ->
            chair?.let { instance ->
                AutoPlacementModel(
                    placement = placement,
                    state = state,
                    modelInstance = instance,
                    size = PlacementSize.RealWorld,
                )
            }
        }

        if (state.hasPlacement && state.isCameraTooClose) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 32.dp),
            ) {
                Text("Step back to view the chair", modifier = Modifier.padding(12.dp))
            }
        }
    }
}
