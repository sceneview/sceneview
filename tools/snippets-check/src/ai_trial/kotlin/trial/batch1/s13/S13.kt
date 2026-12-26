package trial.batch1.s13

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneView
import io.github.sceneview.environment.rememberHDREnvironment
import io.github.sceneview.math.Position
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun PanoramaHdrLightingScreen(
    environmentAsset: String = "environments/street.jpg",
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)
    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/ToyCar.glb",
    )

    val environment = if (environmentAsset.endsWith(".hdr", ignoreCase = true)) {
        rememberHDREnvironment(environmentLoader, environmentAsset)
            ?: rememberEnvironment(environmentLoader)
    } else {
        rememberEnvironment(environmentLoader, environmentAsset)
    }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environmentLoader = environmentLoader,
        environment = environment,
    ) {
        ShadowGround()
        model?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 1.0f,
                centerOrigin = Position(0f, -1f, 0f),
            )
        }
    }
}
