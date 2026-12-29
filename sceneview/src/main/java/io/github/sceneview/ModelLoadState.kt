package io.github.sceneview

import io.github.sceneview.core.model.ModelUnit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.sceneview.loaders.ModelLoadProgress
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.loaders.UnsupportedGltfExtensionException
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Where a model load started by [rememberModelLoadState] stands: what a progress bar, an error
 * message and the model itself need, in one value.
 *
 * This state owns the instance and waits for its textures. [AssetLoadState] only follows the file
 * a node asked for by path, as in `ModelNode("chair.glb", onState = { … })`.
 */
sealed interface ModelLoadState {

    /** Reading, creating or texturing the model: [progress] says which, and how far. */
    data class Loading(val progress: ModelLoadProgress) : ModelLoadState

    /**
     * Loaded, its textures final — except after a stall: if no texture made progress for 10 s,
     * the model is ready with a texture possibly still decoding (logged, see
     * [ModelLoader.awaitModelInstance]). The model is owned by [rememberModelLoadState].
     */
    data class Ready(val instance: ModelInstance) : ModelLoadState

    /**
     * The load failed: [error] is an [UnsupportedGltfExtensionException] for a model that requires
     * a glTF extension SceneView's Android loader cannot honour (the other loads log it and load
     * the model anyway), the main file's read exception (such as `IOException` or `SecurityException`),
     * an `IllegalArgumentException` if parsing fails or an external buffer is missing,
     * or an [OutOfMemoryError] for a model too large for the Java heap.
     */
    data class Failed(val error: Throwable) : ModelLoadState
}

/**
 * Loads a model with [ModelLoader.awaitModelInstance] and remembers where it stands, for any UI that
 * must tell loading from failure: it shows the progress of a large model (a generated one: tens of
 * MB, 4K textures) and says why one did not load. [rememberModelInstance] gives only the last
 * successful model or `null` before the first success. `Ready` arrives once the textures are in.
 * A glTF that requires an unsupported extension ends in `Failed`.
 *
 * ```kotlin
 * when (val state = rememberModelLoadState(modelLoader, "https://example.com/generated.glb")) {
 *     is ModelLoadState.Loading -> LinearProgressIndicator(progress = { state.progress.fraction })
 *     is ModelLoadState.Failed -> Text("Could not load the model: ${state.error.message}")
 *     is ModelLoadState.Ready -> SceneView(...) { ModelNode(modelInstance = state.instance) }
 * }
 * ```
 *
 * The state is [ModelLoadState.Ready] once every texture is final, so the model normally does not
 * show untextured first. The exception is a stall: if no texture made progress for 10 s, the state
 * is [ModelLoadState.Ready] with a texture possibly still decoding, and the stall is logged. A
 * texture that cannot be read at all is skipped (logged). It goes back to [ModelLoadState.Loading] when [fileLocation] or [modelLoader]
 * changes. This call releases its model when the location changes or it leaves composition.
 * A canceled load destroys what it created. For a picker that keeps the previous model on
 * screen through a location change, use [rememberModelInstance].
 *
 * @param fileLocation an asset path (`models/helmet.glb`), a `file://`, `content://` or
 * `android.resource://` URI, or an `http(s)` URL.
 */
@Composable
fun rememberModelLoadState(
    modelLoader: ModelLoader,
    fileLocation: String,
    resourceResolver: (resourceFileName: String) -> String = {
        ModelLoader.getFolderPath(fileLocation, it)
    },
): ModelLoadState = rememberModelLoadState(modelLoader, fileLocation, null, resourceResolver)

/** Load a supported format; [unit] overrides units only for STL/OBJ/PLY. Failures retain their type. */
@Composable
fun rememberModelLoadState(
    modelLoader: ModelLoader,
    fileLocation: String,
    unit: ModelUnit?,
    resourceResolver: (resourceFileName: String) -> String = {
        ModelLoader.getFolderPath(fileLocation, it)
    },
): ModelLoadState {
    val state = remember(modelLoader, fileLocation, unit) {
        mutableStateOf<ModelLoadState>(ModelLoadState.Loading(ModelLoadProgress(ModelLoadProgress.Stage.Reading, 0f)))
    }
    val scope = rememberCoroutineScope()
    // One effect both runs the load and owns its result. With `produceState` plus a
    // `DisposableEffect` keyed on the produced instance, a model that
    // became ready just before this left the composition was never seen by the effect, and leaked.
    // Everything here runs on the main thread, so the dispose below either finds the model ready
    // and destroys it, or cancels a load that has not returned, which destroys what it created.
    DisposableEffect(modelLoader, fileLocation, unit) {
        val load = scope.launch {
            state.value = try {
                ModelLoadState.Ready(
                    modelLoader.awaitModelInstance(fileLocation, unit, resourceResolver) {
                        state.value = ModelLoadState.Loading(it)
                    },
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                ModelLoadState.Failed(error)
            } catch (error: OutOfMemoryError) {
                // A generated model too large for the heap: a failed load, not a crashed app.
                ModelLoadState.Failed(error)
            }
        }
        onDispose {
            load.cancel()
            (state.value as? ModelLoadState.Ready)?.let { modelLoader.destroyModel(it.instance.model) }
        }
    }
    return state.value
}
