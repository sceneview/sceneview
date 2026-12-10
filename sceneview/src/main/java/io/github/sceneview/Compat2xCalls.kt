// Calls that AI assistants commonly generate for SceneView (#5216), though they were never part
// of a published API.
//
// Each shim keeps one such call compiling and points to the 4.x form through `ReplaceWith`.
// They are extension functions, so they are reachable through the import the IDE offers:
// `import io.github.sceneview.stopAnimation` or `import io.github.sceneview.createKTX1Environment`.
// Additions only: no 4.x signature changes. The code they keep compiling is under
// `src/test/java/io/github/sceneview/agentcompat/bench20261209/` (the 2026-12-09 agent bench).
package io.github.sceneview

import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.node.ModelNode

/**
 * A call that AI assistants commonly generate for SceneView (never part of a published API):
 * stops every playing animation.
 *
 * In 4.x, clear [ModelNode.playingAnimations], or stop a single animation with
 * `stopAnimation(index)` or `stopAnimation(name)`. Reachable through the import the IDE offers.
 */
@Deprecated(
    "Never part of a published SceneView API. In 4.x: playingAnimations.clear(), or " +
        "stopAnimation(index) / stopAnimation(name) for a single animation.",
    ReplaceWith("playingAnimations.clear()"),
    level = DeprecationLevel.WARNING,
)
fun ModelNode.stopAnimation() {
    playingAnimations.clear()
}

/**
 * Parameter names that AI assistants commonly generate for a KTX1 environment from asset files
 * (never part of a published API).
 *
 * In 4.x the parameters are named `iblAssetFile` and `skyboxAssetFile`. Reachable through the
 * import the IDE offers.
 */
@Suppress("EXTENSION_SHADOWED_BY_MEMBER") // Only reached through these parameter names.
@Deprecated(
    "Never part of a published SceneView API. In 4.x: " +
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
