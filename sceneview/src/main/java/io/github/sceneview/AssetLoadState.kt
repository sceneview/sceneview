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
 * placement. The observer runs on Main. A canceled request has no terminal event. Clear any
 * indicator owned by the screen when removing the node. Include an `else` branch in a `when`
 * expression so it can also handle future states.
 */
abstract class AssetLoadState private constructor() {
    /** The first file or a replacement was requested. */
    data object Loading : AssetLoadState()

    /** The node can use the asset. Unlike [ModelLoadState.Ready], this does not wait for
     * textures. AR may still be scanning. */
    data object Available : AssetLoadState()

    /**
     * The last successful asset, if any, stays visible. [error] is the loader's failure.
     * Its message may include a private URL. Show a message of your own to the user.
     */
    class Failed(val error: Throwable) : AssetLoadState() {
        /** The kind of failure only: the message may hold a private URL. */
        override fun toString(): String = "Failed(${error.javaClass.simpleName})"
    }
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
) { onFailure ->
    loadOrNull("rememberModelInstance", fileLocation, onFailure = onFailure) {
        modelLoader.loadModelInstanceForNode(fileLocation, unit, resourceResolver, onFailure)
    }
}
