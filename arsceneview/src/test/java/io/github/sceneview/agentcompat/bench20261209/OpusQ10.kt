// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q10 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I show a 3D model viewer with orbit camera controls in Android Compose?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: ComponentActivity, setContent.
// - Wrapper ComponentActivity.OpusQ10Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q10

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

@Composable
fun ModelViewer(assetPath: String = "models/helmet.glb") {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // The camera starts 4 m back from the origin
    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 4.0f)
    }

    // The point the camera orbits around
    val centerNode = rememberNode(engine).addChildNode(cameraNode)

    val modelNode = rememberNode {
        ModelNode(
            modelInstance = modelLoader.createModelInstance(assetPath),
            scaleToUnits = 1.0f,        // scale the model to fit in 1 unit
            centerOrigin = Position(0f) // center the model on the origin
        )
    }

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = cameraNode.worldPosition,
            targetPosition = centerNode.worldPosition
        ),
        childNodes = listOf(centerNode, modelNode),
        // Optional: image-based lighting and skybox from an HDR in assets
        environment = environmentLoader.createHDREnvironment("environments/sky_2k.hdr")!!,
        onFrame = { /* per-frame updates, e.g. auto-rotate */ }
    )
}

private fun ComponentActivity.OpusQ10Fixture() {
    setContent { ModelViewer() }
}
