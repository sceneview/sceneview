// Claude Opus 5.5 High, 2026-12-02 — cold answer, no web access.
package io.github.sceneview.snippets.llm2x.claudeq1

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode
import io.github.sceneview.rememberNodes

@Composable
fun ModelViewerScreen(
    modifier: Modifier = Modifier,
    modelPath: String = "models/my_model.glb",
) {
    // Filament engine + loaders, tied to the composition lifecycle
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // Camera placed 4 m in front of the origin, orbiting around a center node
    val centerNode = rememberNode(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = 0.0f, z = 4.0f)
        lookAt(centerNode)
    }

    // The model, scaled so its largest dimension is 1 unit (1 m)
    val childNodes = rememberNodes {
        add(
            ModelNode(
                modelInstance = modelLoader.createModelInstance(assetFileLocation = modelPath),
                scaleToUnits = 1.0f,
                centerOrigin = Position(0f, 0f, 0f),
            ).apply {
                // Play the first embedded animation, if the GLB has one
                if (animationCount > 0) playAnimation(0, loop = true)
            }
        )
    }

    Scene(
        modifier = modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        // Orbit / pinch-zoom / pan gestures
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = cameraNode.worldPosition,
            targetPosition = centerNode.worldPosition,
        ),
        childNodes = childNodes,
        // Optional image-based lighting + skybox. Remove the line if you have no HDR file.
        environment = environmentLoader.createHDREnvironment("environments/sky_2k.hdr")!!,
        onFrame = { frameTimeNanos ->
            // Per-frame updates if you need them
        },
    )
}
