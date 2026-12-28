package io.github.sceneview

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.environment.rememberRetainedResource
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.loadOrNull
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model

/**
 * The current file request in [SceneScope.ModelNode], [SceneScope.SplatNode] or automatic AR
 * placement. The observer runs on Main. A cancelled request has no terminal event.
 */
enum class AssetLoadState {
    /** The first file or a replacement was requested. */
    Loading,

    /** The node can use the asset. Textures may still be decoding and AR may still be scanning. */
    Ready,

    /** The loader logged the reason. The last successful asset, if any, stays visible. */
    Failed,
}

/** One ownership and loading path for [rememberModelInstance], the scene DSL and arsceneview. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun rememberModelForNode(
    modelLoader: ModelLoader,
    fileLocation: String,
    onState: ((AssetLoadState) -> Unit)?,
    unit: ModelUnit? = null,
    resourceResolver: (String) -> String = { ModelLoader.getFolderPath(fileLocation, it) },
): ModelInstance? = rememberRetainedResource(
    owner = modelLoader,
    fileLocation,
    unit,
    release = { modelLoader.destroyModel(it.model) },
    onState = onState,
) {
    loadOrNull("rememberModelInstance", fileLocation) {
        modelLoader.loadModelInstance(fileLocation, unit, resourceResolver)
    }
}
