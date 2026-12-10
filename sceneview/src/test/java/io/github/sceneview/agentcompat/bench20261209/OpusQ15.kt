// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q15 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I add HDR environment lighting (IBL) to a 3D model in an Android app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: createKTX1Environment (deprecated shim, IDE quick-fix "Import extension
//   function"), fillMaxSize, Composable, Modifier, Scene, EnvironmentLoader, ModelNode,
//   rememberCameraManipulator, rememberEngine, rememberEnvironment, rememberEnvironmentLoader,
//   rememberModelLoader, rememberNodes.
// - Wrapper OpusQ15Fixture(environmentLoader: EnvironmentLoader).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q15

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.Scene
import io.github.sceneview.createKTX1Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun ModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    // HDR -> IBL (indirect light) + skybox
    val environment = rememberEnvironment(environmentLoader) {
        environmentLoader.createHDREnvironment(
            assetFileLocation = "environments/studio_2k.hdr"
        )!!
    }

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        environment = environment,
        cameraManipulator = rememberCameraManipulator(),
        childNodes = rememberNodes {
            add(
                ModelNode(
                    modelInstance = modelLoader.createModelInstance("models/helmet.glb"),
                    scaleToUnits = 1.0f
                )
            )
        }
    )
}

private fun OpusQ15Fixture(environmentLoader: EnvironmentLoader) {
    environmentLoader.createHDREnvironment(
        assetFileLocation = "environments/studio_2k.hdr",
        createSkybox = false
    )

    environmentLoader.createKTX1Environment(
        iblFileLocation = "environments/studio_ibl.ktx",
        skyboxFileLocation = "environments/studio_skybox.ktx"
    )
}
