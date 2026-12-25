package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import io.github.sceneview.demo.telemetry.AR_VIEW_SAMPLE_ID
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.ModelLoadFailure
import io.github.sceneview.demo.telemetry.logModelLoadFailed
import io.github.sceneview.demo.telemetry.logSampleInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.CancellationException
import com.google.android.filament.Engine
import io.github.sceneview.ModelLoadState
import io.github.sceneview.haptic.rememberHapticFeedback
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.model
import io.github.sceneview.rememberModelLoadState

/**
 * The AR half of the placement demo: [TapToPlaceArSession], fed with the model the picker has armed,
 * and the picker sheet.
 *
 * The armed [PlacementModel] is loaded here and offered to the session with an `AssetTicket`, minted
 * per selection: a model that finishes loading after the user picked another one, or left the
 * camera, is refused instead of placed ([#2476](https://github.com/sceneview/sceneview/issues/2476)).
 * Changing the model while an object stands swaps it in place. A row still downloading is not
 * offered: nothing stands in for it.
 *
 * @param models the picker's catalogue. It may grow or shrink: the selection is by id.
 * @param onViewIn3D the no-surface card's primary action.
 * @param onRestartSession the camera-error card's "Try again": the host recreates the session.
 * @param modelHandoff another screen's "View in AR" opened the camera with its model.
 */
@Composable
fun TapToPlaceExperience(
    models: List<PlacementModel>,
    picker: PlacementPickerState,
    state: TapToPlaceState,
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
    onViewIn3D: () -> Unit,
    onRestartSession: () -> Unit,
    modelHandoff: Boolean,
) {
    val armed = models.armed(picker)
    val haptic = rememberHapticFeedback()
    val telemetrySampleId = LocalSampleId.current ?: AR_VIEW_SAMPLE_ID
    // `sample_interaction` / `model`: a model picked after the first one armed.
    val firstArmedId = remember { mutableStateOf<String?>(null) }
    LaunchedEffect(armed?.id) {
        val id = armed?.id ?: return@LaunchedEffect
        if (firstArmedId.value == null) firstArmedId.value = id
        else logSampleInteraction(telemetrySampleId, "model")
    }

    // One ticket per (selection, resolution). Keyed on what the row resolves to, so a
    // streamed row is re-offered — with a fresh ticket — the moment its file lands, and a
    // row still downloading offers nothing at all.
    LaunchedEffect(state, armed?.id, armed?.assetLocation, armed?.pending, armed?.materialVariant, state.assetRetry) {
        val model = armed ?: return@LaunchedEffect
        if (model.pending) {
            // Nothing to offer yet — and the previous offer must not be placed under this
            // row's name while its file downloads.
            state.holdForPendingAsset()
            return@LaunchedEffect
        }
        val replacing = state.placedCount > 0
        val ticket = state.controller.selectModel()
        state.controller.withdrawRequest()
        state.searchStartedAtMillis = null
        state.modelLoading = true
        state.modelError = false
        val instance = try {
            modelLoader.loadModelInstance(model.assetLocation)?.also {
                io.github.sceneview.demo.common.muteShowcasePlantLights(model.assetLocation, it)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (!state.controller.acceptsAsset(ticket)) {
            instance?.let { modelLoader.destroyModel(it.model) }
            return@LaunchedEffect
        }
        state.modelLoading = false
        if (instance == null) {
            state.modelError = true
            logModelLoadFailed(telemetrySampleId, ModelLoadFailure.DecodeFailed)
            return@LaunchedEffect
        }
        // Reset reloads the armed row, so each new instance receives the same variant.
        instance.applyPlacementVariant(model)
        state.modelInstance = instance
        val accepted = state.offerAsset(
            ticket = ticket,
            spec = PlacementSpec(
                assetLocation = model.assetLocation,
                displayName = model.displayName,
                realWorldSizeMeters = model.realWorldSizeMeters,
                sizeIsMeasured = model.sizeIsMeasured,
            ),
        )
        // §2.8 — a picker change that swaps the standing object is a selection.
        if (accepted && replacing) haptic.selection()
    }

    val ownedInstance = state.modelInstance
    DisposableEffect(ownedInstance) {
        onDispose { ownedInstance?.let { modelLoader.destroyModel(it.model) } }
    }
    DisposableEffect(state) {
        onDispose { state.clearAll(); state.modelInstance = null }
    }

    TapToPlaceArSession(state, engine, modelLoader, materialLoader) {
        TapToPlaceStatusOverlays(
            state = state,
            onViewIn3D = onViewIn3D,
            onRestartSession = onRestartSession,
            modelHandoff = modelHandoff,
            armedModel = armed,
        )
    }

    PlacementModelPickerSheet(models = models, picker = picker)
}

internal fun placementMaterialVariantIndex(names: Array<out String>, requested: String): Int? =
    names.indexOf(requested).takeIf { it >= 0 }

/**
 * Each scene owns its instance. Apply the colourway before exposing Ready to any node.
 * A new variant (including a return to the authored material) gets a fresh instance.
 */
@Composable
internal fun rememberPlacementModelLoadState(
    modelLoader: ModelLoader,
    model: PlacementModel?,
): ModelLoadState? {
    if (model == null || model.pending) return null
    return key(model.id, model.assetLocation, model.materialVariant) {
        val load = rememberModelLoadState(modelLoader, model.assetLocation)
        remember(load) {
            if (load is ModelLoadState.Ready) load.instance.applyPlacementVariant(model)
            load
        }
    }
}

/** Called on the composition thread for each independently loaded preview or AR instance. */
private fun ModelInstance.applyPlacementVariant(model: PlacementModel) {
    val variant = model.materialVariant ?: return
    placementMaterialVariantIndex(materialVariantNames, variant)?.let { applyMaterialVariant(it) }
}
