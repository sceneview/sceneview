// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q20 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I replace a model-viewer WebView in my Android app with native 3D rendering?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, LaunchedEffect, getValue, mutableStateOf, remember,
//   setValue, Modifier, Scene, ModelLoader, Position, ModelInstance, ModelNode,
//   rememberCameraManipulator, rememberCameraNode, rememberEngine, rememberEnvironmentLoader,
//   rememberModelLoader, rememberNode, ByteBuffer.
// - Composable wrapper OpusQ20Fixture(modelLoader: ModelLoader, url: String, buffer:
//   ByteBuffer).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q20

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
import java.nio.ByteBuffer

@Composable
fun ModelViewer(modifier: Modifier = Modifier) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val centerNode = rememberNode(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(y = 0.0f, z = 2.0f)
        lookAt(centerNode)
        centerNode.addChildNode(this)
    }

    Scene(
        modifier = modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        // equivalent of `camera-controls`
        cameraManipulator = rememberCameraManipulator(
            orbitHomePosition = cameraNode.worldPosition,
            targetPosition = centerNode.worldPosition
        ),
        childNodes = listOf(
            centerNode,
            rememberNode {
                ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/my_model.glb"),
                    scaleToUnits = 1.0f,     // normalizes size, similar to model-viewer auto-framing
                    autoAnimate = true       // plays the embedded animations
                )
            }
        ),
        // equivalent of `environment-image` / `skybox-image`
        environment = environmentLoader.createHDREnvironment("environments/studio.hdr")!!,
        onFrame = { /* per-frame logic, e.g. auto-rotate */ }
    )
}

@Composable
private fun OpusQ20Fixture(modelLoader: ModelLoader, url: String, buffer: ByteBuffer) {
    var modelInstance by remember { mutableStateOf<ModelInstance?>(null) }

    LaunchedEffect(url) {
        // Download the bytes yourself (OkHttp/Ktor) into a ByteBuffer, then:
        modelInstance = modelLoader.createModelInstance(buffer)
        // (or use the loader's suspend URL-loading helper if your SceneView version has one)
    }

    modelInstance?.let { /* add a ModelNode with it */ }
}
