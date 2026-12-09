// SceneView 2.x call compatibility (#5216): calls that AI coding agents still write from memory.
//
// Each shim keeps one such call compiling and points to the 4.x spelling through `ReplaceWith`.
// Additions only: no 4.x signature changes. The code they keep compiling is under
// `src/test/java/io/github/sceneview/agentcompat/bench20261209/` (the 2026-12-09 agent bench).
package io.github.sceneview

import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.node.ModelNode

/**
 * SceneView 2.x spelling: stops every playing animation.
 *
 * In 4.x, clear [ModelNode.playingAnimations], or stop a single animation with
 * `stopAnimation(index)` or `stopAnimation(name)`.
 */
@Deprecated(
    "SceneView 2.x spelling. In 4.x: playingAnimations.clear(), or stopAnimation(index) / " +
        "stopAnimation(name) for a single animation.",
    ReplaceWith("playingAnimations.clear()"),
    level = DeprecationLevel.WARNING,
)
fun ModelNode.stopAnimation() {
    // Through stopAnimation(Int), which stays safe on a model that was already destroyed.
    playingAnimations.keys.toList().forEach { stopAnimation(it) }
}

/**
 * SceneView 2.x parameter names for a KTX1 environment from asset files.
 *
 * In 4.x the parameters are named `iblAssetFile` and `skyboxAssetFile`.
 */
@Suppress("EXTENSION_SHADOWED_BY_MEMBER") // Only reached through the 2.x parameter names.
@Deprecated(
    "SceneView 2.x parameter names. In 4.x: " +
        "createKTX1Environment(iblAssetFile = ..., skyboxAssetFile = ...).",
    ReplaceWith(
        "createKTX1Environment(iblAssetFile = iblFileLocation, skyboxAssetFile = skyboxFileLocation)"
    ),
    level = DeprecationLevel.WARNING,
)
fun EnvironmentLoader.createKTX1Environment(
    iblFileLocation: String? = null,
    skyboxFileLocation: String? = null,
): Environment = createKTX1Environment(iblAssetFile = iblFileLocation, skyboxAssetFile = skyboxFileLocation)
