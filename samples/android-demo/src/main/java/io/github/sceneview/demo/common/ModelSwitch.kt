package io.github.sceneview.demo.common

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.drawFullyOpaqueMaskedMaterials
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.ModelLoadFailure
import io.github.sceneview.demo.telemetry.logModelLoadFailed
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** The file, its framing data and the instance always change together. */
internal class StagedModel<K, T>(val key: K, val instance: T)

/**
 * One live model plus one incoming model, even if a third tap cancels a texture upload.
 * The old model stays alive until the composition containing SceneView applies its replacement.
 */
internal class ModelSwitch<K : Any, T : Any>(private val release: (T) -> Unit) {
    var shown by mutableStateOf<StagedModel<K, T>?>(null)
        private set
    private var retired by mutableStateOf<T?>(null)
    private val loads = Mutex()

    suspend fun select(key: K, load: suspend () -> T?): Boolean = loads.withLock {
        if (shown?.key == key) return@withLock true
        snapshotFlow { retired }.first { it == null }
        val next = load() ?: return@withLock false
        try {
            currentCoroutineContext().ensureActive()
            retired = shown?.instance
            shown = StagedModel(key, next)
            true
        } catch (cancelled: CancellationException) {
            release(next)
            throw cancelled
        }
    }

    fun applied(model: StagedModel<K, T>?) {
        if (model === shown) {
            retired?.let(release)
            retired = null
        }
    }

    fun clear() {
        shown?.instance?.let(release)
        shown = null
        applied(null)
    }
}

internal class ModelSelection<K : Any>(
    private val models: ModelSwitch<K, ModelInstance>,
    val shown: StagedModel<K, ModelInstance>?,
    val loading: Boolean,
    val failed: Boolean,
) {
    /** Call next to SceneView, including when it lives in a Scaffold subcomposition. */
    @Composable
    fun Applied() {
        SideEffect { models.applied(shown) }
    }
}

@Composable
internal fun <K : Any> rememberModelSwitch(loader: ModelLoader): ModelSwitch<K, ModelInstance> {
    val models = remember(loader) { ModelSwitch<K, ModelInstance> { loader.destroyModel(it.model) } }
    DisposableEffect(models) { onDispose(models::clear) }
    return models
}

@Composable
internal fun <K : Any> rememberModelSelection(
    loader: ModelLoader,
    request: K?,
    location: String?,
    retry: Int = 0,
    prepare: (ModelInstance) -> Unit = {},
): ModelSelection<K> {
    val models = rememberModelSwitch<K>(loader)
    val sample = LocalSampleId.current
    var failed by remember(models, request, location, retry) { mutableStateOf(false) }
    LaunchedEffect(models, request, location, retry) {
        if (request == null || location == null) return@LaunchedEffect
        failed = !models.select(request) { loader.loadForStage(location, sample, prepare) }
    }
    val shown = models.shown
    return ModelSelection(models, shown, !failed && (request == null || request != shown?.key), failed)
}

/** Hand the scene a complete model, or destroy it here if it never reaches the scene. */
internal suspend fun ModelLoader.loadForStage(
    location: String,
    sample: String?,
    prepare: (ModelInstance) -> Unit,
): ModelInstance? {
    var reason: ModelLoadFailure? = ModelLoadFailure.DecodeFailed
    var pending: ModelInstance? = null
    try {
        // An on-demand scene may be asleep. Pump the upload even then (#4034). Let a
        // canceled upload settle before allocating another scan on the same loader.
        if (isLoading) finishTextures()
        val instance = loadModelInstance(location) ?: return null
        pending = instance
        // Past the timeout the model is shown with the textures it has, as before.
        finishTextures()
        if (!instance.hasFramableBounds()) {
            reason = ModelLoadFailure.NoBounds
            return null
        }
        muteShowcasePlantLights(location, instance)
        instance.drawFullyOpaqueMaskedMaterials()
        prepare(instance)
        currentCoroutineContext().ensureActive()
        pending = null
        reason = null
        return instance
    } catch (cancelled: CancellationException) {
        reason = null
        throw cancelled
    } catch (_: Exception) {
        return null
    } catch (_: OutOfMemoryError) {
        return null
    } finally {
        pending?.let { destroyModel(it.model) }
        reason?.let { logModelLoadFailed(sample, it) }
    }
}

private suspend fun ModelLoader.finishTextures() {
    withTimeoutOrNull(20_000L) {
        updateLoad()
        while (isLoading) withFrameNanos { updateLoad() }
    }
}

private fun ModelInstance.hasFramableBounds(): Boolean {
    val box = model.restPoseBoundingBox
    val half = box.halfExtent
    return (half + box.center).all { it.isFinite() } && half.any { it > 0f }
}

@Composable
internal fun ModelRetry(modifier: Modifier, onRetry: () -> Unit) {
    Button(onClick = onRetry, modifier = modifier) {
        Text(stringResource(R.string.ar_place_model_failed) + " " + stringResource(R.string.demo_loading_retry))
    }
}
