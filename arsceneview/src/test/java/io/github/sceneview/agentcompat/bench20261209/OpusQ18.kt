// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q18 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "Write a Composable that shows a rotating 3D GLB model loaded from assets."
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Bundle, ComponentActivity, setContent.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q18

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
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/**
 * Displays a GLB model from assets, rotating around its Y axis.
 *
 * @param assetFileLocation path relative to the assets folder, e.g. "models/model.glb"
 * @param degreesPerSecond rotation speed
 * @param scaleToUnits the model is scaled to fit within a cube of this size (meters)
 */
@Composable
fun RotatingModelViewer(
    assetFileLocation: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    degreesPerSecond: Float = 30f,
    scaleToUnits: Float = 1.0f,
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // Camera placed in front of the model, looking at the origin
    val cameraNode = rememberCameraNode(engine) {
        position = Position(x = 0f, y = 0f, z = 2.5f)
        lookAt(Position(0f, 0f, 0f))
    }

    // Load the model once and keep a reference so we can rotate it
    val modelNode = remember(engine, assetFileLocation) {
        ModelNode(
            modelInstance = modelLoader.createModelInstance(assetFileLocation),
            scaleToUnits = scaleToUnits,
            centerOrigin = Position(0f, 0f, 0f), // pivot around the model's center
        ).apply {
            // Play the model's embedded animations, if it has any
            if (animationCount > 0) playAnimation(0, loop = true)
        }
    }

    val childNodes = rememberNodes { add(modelNode) }

    // Track the previous frame time to get frame-rate independent rotation
    val lastFrameTime = remember { longArrayOf(0L) }

    Scene(
        modifier = modifier,
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        childNodes = childNodes,
        environment = environmentLoader.createHDREnvironment(
            assetFileLocation = "environments/sky_2k.hdr"
        ) ?: environmentLoader.createEnvironment(),
        onFrame = { frameTimeNanos ->
            val previous = lastFrameTime[0]
            lastFrameTime[0] = frameTimeNanos
            if (previous != 0L) {
                val deltaSeconds = (frameTimeNanos - previous) / 1_000_000_000f
                val current = modelNode.rotation
                modelNode.rotation = Rotation(
                    x = current.x,
                    y = (current.y + degreesPerSecond * deltaSeconds) % 360f,
                    z = current.z,
                )
            }
        },
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RotatingModelViewer(assetFileLocation = "models/model.glb")
        }
    }
}
