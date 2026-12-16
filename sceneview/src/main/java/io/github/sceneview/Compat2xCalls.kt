// AI assistants commonly use these parameter names for createKTX1Environment (#5216).
// The IDE offers `import io.github.sceneview.createKTX1Environment` for those calls.
// The extension's ReplaceWith points to the 4.x parameter names.
package io.github.sceneview

import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader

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
