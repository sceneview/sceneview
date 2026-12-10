// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q20 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I replace a model-viewer WebView in my Android app with native 3D rendering?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, LaunchedEffect, getValue, mutableStateOf, remember,
//   setValue, Modifier, Scene, ModelLoader, Position, ModelInstance, ModelNode,
//   rememberCameraManipulator, rememberCameraNode, rememberEngine, rememberEnvironmentLoader,
//   rememberModelLoader, rememberNode, rememberNodes, URL, ByteBuffer, Dispatchers,
//   withContext.
// - Composable wrapper SonnetQ20Fixture(modelLoader: ModelLoader, url: String).
// Omitted from the answer: its auto-rotate one-liner `onFrame = { centerNode.rotation = ... }`
//   (the same form is compiled in other fixtures).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q20

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNode
import io.github.sceneview.rememberNodes
import java.net.URL
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ModelViewer(modifier: Modifier = Modifier) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val centerNode = rememberNode(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = 0.5f, z = 2.0f)
        lookAt(centerNode)
        centerNode.addChildNode(this)
    }

    Scene(
        modifier = modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        cameraManipulator = rememberCameraManipulator(   // = camera-controls
            orbitHomePosition = cameraNode.worldPosition,
            targetPosition = centerNode.worldPosition
        ),
        childNodes = rememberNodes {
            add(centerNode)
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/helmet.glb"),
                    scaleToUnits = 1.0f,       // ≈ model-viewer's auto-framing
                    autoAnimate = true         // = autoplay
                )
            )
        },
        environment = environmentLoader.createHDREnvironment("environments/sky_2k.hdr")!!,
        onFrame = { /* per-frame logic, e.g. auto-rotate */ }
    )
}

@Composable
private fun SonnetQ20Fixture(modelLoader: ModelLoader, url: String) {
    var modelInstance by remember { mutableStateOf<ModelInstance?>(null) }
    LaunchedEffect(url) {
        val bytes = withContext(Dispatchers.IO) { URL(url).readBytes() }
        modelInstance = modelLoader.createModelInstance(ByteBuffer.wrap(bytes))
    }
}
