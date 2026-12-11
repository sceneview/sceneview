// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q18 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "Write a Composable that shows a rotating 3D GLB model loaded from assets."
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: ComponentActivity, setContent.
// - Wrapper ComponentActivity.SonnetQ18Fixture().
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q18

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/**
 * Displays a GLB model from assets, spinning continuously around its Y axis.
 *
 * @param assetPath Path relative to `src/main/assets`, e.g. "models/model.glb".
 * @param degreesPerSecond Rotation speed.
 * @param scaleToUnits The model is scaled to fit within this size (in meters).
 */
@Composable
fun RotatingModel(
    assetPath: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    degreesPerSecond: Float = 30f,
    scaleToUnits: Float = 1.0f,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // Camera placed in front of the model, looking at the origin.
    val cameraNode = rememberCameraNode(engine) {
        position = Position(z = 3.0f)
        lookAt(Position(0f, 0f, 0f))
    }

    // Load the model once and keep a reference so it can be rotated.
    val modelNode = remember(assetPath) {
        ModelNode(
            modelInstance = modelLoader.createModelInstance(assetFileLocation = assetPath),
            scaleToUnits = scaleToUnits,
            centerOrigin = Position(0f, 0f, 0f), // center the model on the origin
            autoAnimate = true,                  // play embedded glTF animations, if any
        )
    }

    val childNodes = rememberNodes { add(modelNode) }

    // Track the start time so rotation is frame-rate independent.
    val startTime = remember { longArrayOf(-1L) }

    Scene(
        modifier = modifier,
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = null, // disable touch orbit so only the auto-rotation applies
        environment = rememberEnvironment(environmentLoader), // default IBL lighting
        childNodes = childNodes,
        onFrame = { frameTimeNanos ->
            if (startTime[0] < 0) startTime[0] = frameTimeNanos
            val elapsedSeconds = (frameTimeNanos - startTime[0]) / 1_000_000_000f
            modelNode.rotation = Rotation(y = (elapsedSeconds * degreesPerSecond) % 360f)
        },
    )
}

private fun ComponentActivity.SonnetQ18Fixture() {
    setContent {
        RotatingModel(assetPath = "models/model.glb")
    }
}
