package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import io.github.sceneview.demo.DemoContentIssue
import io.github.sceneview.demo.FirstFrameState

/** Presented sky, its synchronized theme hour, and recoverable HDR/model issue state. */
internal data class CanyonSkyStage<T : Any>(
    val sky: T?,
    val isDark: Boolean,
    val contentIssue: State<DemoContentIssue?>,
)

/** What the offline film runner should do once QA composition updates. */
internal sealed interface CanyonFilmAction {
    data object Wait : CanyonFilmAction
    data object Record : CanyonFilmAction
    data class Fail(val error: IllegalStateException) : CanyonFilmAction
}

/** Keeps sun, fog, dust, bloom, gates, and headlight synchronized with the sky currently on screen. */
internal fun resolveCanyonSkyDark(
    presentedFile: String?,
    darkFile: String,
    fallbackDark: Boolean,
): Boolean = when (presentedFile) {
    null -> fallbackDark
    darkFile -> true
    else -> false
}

/**
 * Loads the day or dusk canyon sky while keeping [CanyonSkyStage.isDark] tied to the HDR
 * actually displayed. Recoverable sky failures follow the currently requested theme instead of
 * permanently pinning [FirstFrameState.contentIssue] when the user switches back to a valid sky.
 */
@Composable
internal fun <T : Any> rememberCanyonSkyStage(
    owner: Any,
    wantedDark: Boolean,
    lightFile: String,
    darkFile: String,
    firstFrame: FirstFrameState,
    droneFailed: Boolean = false,
    release: (T) -> Unit,
    load: suspend (file: String) -> T?,
): CanyonSkyStage<T> {
    val wantedFile = if (wantedDark) darkFile else lightFile
    val asset = rememberResidentAsset(
        owner = owner,
        file = wantedFile,
        release = release,
        load = load,
    )
    val sky = asset.presented?.resource
    val skyDark = resolveCanyonSkyDark(asset.presented?.file, darkFile, wantedDark)
    // Release the sky hold once either a sky lands or the wanted sky already failed (including
    // after a fast A -> B -> A toggle) so Continuous rendering stops and films fail cleanly.
    firstFrame.holdUntil(landed = sky != null || asset.isWantedFailed)
    val hasFailure by rememberUpdatedState(droneFailed || asset.isWantedFailed)
    val contentIssue = remember(firstFrame) {
        derivedStateOf {
            if (hasFailure) DemoContentIssue.Failed else firstFrame.contentIssue.value
        }
    }
    return CanyonSkyStage(sky = sky, isDark = skyDark, contentIssue = contentIssue)
}

internal fun resolveCanyonCanFly(sceneReady: Boolean, hasDrone: Boolean): Boolean =
    sceneReady && hasDrone

internal fun shouldAttachHeadlightPool(skyDark: Boolean, hasDrone: Boolean): Boolean =
    skyDark && hasDrone

internal fun resolveCanyonFilmAction(
    sceneReady: Boolean,
    contentIssue: DemoContentIssue?,
    hasSky: Boolean,
    hasCanyon: Boolean,
    hasDrone: Boolean,
): CanyonFilmAction {
    if (!sceneReady) return CanyonFilmAction.Wait
    val missing = buildList {
        if (!hasDrone) add("drone model")
        if (!hasSky) add("sky HDR")
        if (!hasCanyon) add("canyon")
    }
    return if (contentIssue == DemoContentIssue.Failed || missing.isNotEmpty()) {
        val detail = if (missing.isEmpty()) "scene content failed to load" else "missing ${missing.joinToString(", ")}"
        CanyonFilmAction.Fail(IllegalStateException("Cannot record canyon film: $detail"))
    } else {
        CanyonFilmAction.Record
    }
}

/**
 * Runs [onRecord] once the full scene is ready or [onFail] once content loading fails, without
 * cancelling an active recording across live Day/Dusk theme flips.
 */
@Composable
internal fun CanyonFilmEffect(
    playerKey: Any,
    action: CanyonFilmAction,
    onRecord: suspend () -> Unit,
    onFail: (IllegalStateException) -> Unit,
) {
    val currentRecord by rememberUpdatedState(onRecord)
    val currentFail by rememberUpdatedState(onFail)
    val currentAction by rememberUpdatedState(action)
    val dispatchKey = when (action) {
        CanyonFilmAction.Wait -> null
        CanyonFilmAction.Record -> true
        is CanyonFilmAction.Fail -> false
    }
    LaunchedEffect(playerKey, dispatchKey) {
        when (val active = currentAction) {
            CanyonFilmAction.Wait -> Unit
            CanyonFilmAction.Record -> currentRecord()
            is CanyonFilmAction.Fail -> currentFail(active.error)
        }
    }
}
