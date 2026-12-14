// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q08 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I load a glTF model with animations and play them in an Android app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: fillMaxSize, Composable, LaunchedEffect, remember, Modifier, Scene, ModelNode,
//   rememberCameraManipulator, rememberEngine, rememberModelLoader.
// - Wrapper SonnetQ08Fixture(modelNode: ModelNode).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q08

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader

@Composable
fun ModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val modelNode = remember {
        ModelNode(
            modelInstance = modelLoader.createModelInstance("models/robot.glb"),
            scaleToUnits = 1.0f,     // fit the model into a 1-unit box
            autoAnimate = false      // true = play every animation automatically
        )
    }

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(), // orbit/zoom with gestures
        childNodes = listOf(modelNode)
    )

    LaunchedEffect(modelNode) {
        modelNode.playAnimation(animationIndex = 0, loop = true)
    }
}

private fun SonnetQ08Fixture(modelNode: ModelNode) {
    modelNode.animationCount                              // number of animations in the file
    modelNode.playAnimation("Walk", speed = 1.5f, loop = true) // play by name, as exported from Blender etc.
    modelNode.playAnimation(animationIndex = 1)           // or play by index
    modelNode.stopAnimation(animationIndex = 1)
}
