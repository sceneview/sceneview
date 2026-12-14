// Gemini 4 Carbon High, 2026-12-02 — cold answer, no web access.
package io.github.sceneview.snippets.llm2x.geminiq1

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMainLightNode
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun ModelViewerScreen(
    modifier: Modifier = Modifier,
    modelPath: String = "models/helmet.glb"
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val childNodes = rememberNodes()
    var isLoading by remember { mutableStateOf(true) }

    val cameraNode = rememberCameraNode(engine) {
        position = Position(x = 0f, y = 0f, z = 2.5f)
    }

    val mainLightNode = rememberMainLightNode(engine) {
        intensity = 100_000.0f
    }

    // Load asynchronously so larger .glb assets don't block the UI thread
    LaunchedEffect(modelPath) {
        isLoading = true
        childNodes.clear()

        val modelInstance = modelLoader.loadModelInstance(modelPath)
        if (modelInstance != null) {
            childNodes += ModelNode(
                modelInstance = modelInstance,
                // Fit the model inside a 1-unit bounding cube
                scaleToUnits = 1.0f,
                // Center the model's bounding box at the world origin (0, 0, 0)
                centerOrigin = Position(x = 0f, y = 0f, z = 0f),
                autoAnimate = true
            )
        }
        isLoading = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            mainLightNode = mainLightNode,
            cameraNode = cameraNode,
            cameraManipulator = rememberCameraManipulator(
                orbitHomePosition = cameraNode.worldPosition,
                targetPosition = Position(x = 0f, y = 0f, z = 0f)
            ),
            childNodes = childNodes,
            // Set isOpaque = false if you want your Compose background to show behind the model
            isOpaque = true
        )

        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
