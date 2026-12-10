// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q08 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I load a glTF model with animations and play them in an Android app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: stopAnimation (deprecated shim, IDE quick-fix "Import extension function"),
//   Box, Row, fillMaxSize, padding, Button, Text, Composable, remember, Alignment, Modifier,
//   dp, Scene, ModelNode, rememberCameraManipulator, rememberEngine, rememberModelLoader,
//   rememberNodes.
// - Wrapper OpusQ08Fixture(modelNode: ModelNode).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q08

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.Scene
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes
import io.github.sceneview.stopAnimation

@Composable
fun AnimatedModelScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)

    val modelNode = remember {
        ModelNode(
            modelInstance = modelLoader.createModelInstance("models/character.glb"),
            scaleToUnits = 1.0f,
            autoAnimate = false // true = play all animations automatically
        )
    }

    Box(Modifier.fillMaxSize()) {
        Scene(
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            cameraManipulator = rememberCameraManipulator(),
            childNodes = rememberNodes { add(modelNode) }
        )

        // Simple animation picker
        Row(Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
            repeat(modelNode.animationCount) { index ->
                Button(onClick = {
                    modelNode.stopAnimation()
                    modelNode.playAnimation(animationIndex = index, loop = true)
                }) { Text("Anim $index") }
            }
        }
    }
}

private fun OpusQ08Fixture(modelNode: ModelNode) {
    modelNode.animationCount                         // number of clips in the file
    modelNode.playAnimation(0, speed = 1f, loop = true)
    modelNode.playAnimation("Walk", loop = true)     // by clip name
    modelNode.stopAnimation(0)
}
