package io.github.sceneview

import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.sceneview.core.model.ModelUnit
import io.github.sceneview.environment.rememberRetainedResource
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.destroyOnFailure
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

    /** The node can use the asset. The first model can still be loading
     * textures. AR may still be scanning. */
    data object Available : AssetLoadState()

    /**
     * The node keeps the last successful asset, if any. [error] is the loader's failure.
     * Its message may include a private URL. Show a message of your own to the user.
     */
    class Failed(val error: Throwable) : AssetLoadState() {
        /** The kind of failure only: the message may hold a private URL. */
        override fun toString(): String = "Failed(${error.javaClass.simpleName})"
    }
}

/**
 * The retained asset, its file settings and whether it belongs to the current request.
 * Pass only file-specific values in [settings]. Callers pass scene properties like position
 * and visibility directly to the node so they still work during a load and after a failure.
 *
 * Give each request its own cell. It follows edits even during loading, then stops receiving
 * writes when the path changes. Publish it alongside the resource, before notifying the app
 * (which may immediately request another file). A failure leaves both where they were.
 *
 * Only retain values. Compose can update a content lambda in place, and callbacks may read
 * live product state. Callers withhold those while the previous asset is on screen.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP_PREFIX)
@Composable
fun <T : Any, P> rememberDisplayedAsset(
    fileLocation: String,
    settings: P,
    onState: ((AssetLoadState) -> Unit)?,
    load: @Composable (observer: (AssetLoadState) -> Unit) -> T?,
): Triple<T, P, Boolean>? {
    val requested = key(fileLocation) { rememberUpdatedState(settings) }
    var displayed by remember { mutableStateOf<State<P>?>(null) }
    val asset = load { state ->
        if (state === AssetLoadState.Available) displayed = requested
        onState?.invoke(state)
    } ?: return null
    val shown = displayed ?: return null
    return Triple(asset, shown.value, shown === requested)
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
): ModelInstance? {
    val gate = LocalFrameRateGate.current
    return rememberRetainedResource(
        owner = modelLoader,
        fileLocation,
        unit,
        release = { modelLoader.destroyModel(it.model) },
        onState = onState,
    ) { onFailure ->
        loadOrNull("rememberModelInstance", fileLocation, onFailure = onFailure) {
            val waitForTextures = modelLoader.hasVisibleModel(gate)
            val instance = modelLoader.loadModelInstanceForNode(fileLocation, unit, resourceResolver, onFailure)
                ?: return@loadOrNull null
            // Keep the previous model until this one can replace it. A canceled wait still owns
            // the new model here, before rememberRetainedResource has received anything to release.
            if (waitForTextures) {
                destroyOnFailure(instance.model, modelLoader::destroyModel) {
                    check(modelLoader.awaitTextures(instance.model, fileLocation)) {
                        "The model was destroyed while its textures loaded"
                    }
                }
            }
            instance
        }
    }
}
