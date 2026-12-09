// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q10 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I show a 3D model viewer with orbit camera controls in Android Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: ComponentActivity, setContent, MaterialTheme.
// - Wrapper ComponentActivity.SonnetQ10Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q10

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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme

@Composable
fun ModelViewer(modifier: Modifier = Modifier) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // Point the camera orbits around
    val centerNode = rememberNode(engine)

    // Camera placed 4 units back, looking at the center
    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = 0.5f, z = 4.0f)
        lookAt(centerNode)
        centerNode.addChildNode(this)
    }

    val modelNode = rememberNode {
        ModelNode(
            modelInstance = modelLoader.createModelInstance(
                assetFileLocation = "models/helmet.glb"
            ),
            scaleToUnits = 1.0f,   // auto-fit the model to 1 unit
            centerOrigin = Position(0f, 0f, 0f)
        ).apply {
            // Play the first embedded animation, if the model has one
            if (animationCount > 0) playAnimation(0)
        }
    }

    Scene(
        modifier = modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        childNodes = listOf(centerNode, modelNode),
        // Orbit controls: drag to rotate, pinch to zoom, two-finger drag to pan
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = cameraNode.worldPosition,
            targetPosition = centerNode.worldPosition
        ),
        // Optional image-based lighting and skybox
        environment = environmentLoader.createHDREnvironment(
            assetFileLocation = "environments/sky_2k.hdr"
        )!!
    )
}

private fun ComponentActivity.SonnetQ10Fixture() {
    setContent {
        MaterialTheme {
            ModelViewer()
        }
    }
}
