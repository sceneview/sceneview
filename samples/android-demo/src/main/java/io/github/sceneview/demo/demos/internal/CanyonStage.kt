package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import io.github.sceneview.demo.DemoContentIssue
import io.github.sceneview.demo.FirstFrameState

/** The currently presented sky resource paired with the theme hour it belongs to. */
internal data class CanyonSkyStage<T : Any>(
    val sky: T?,
    val isDark: Boolean,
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
 * actually displayed, and reports a real decode/open failure via [FirstFrameState.reportContentFailed].
 */
@Composable
internal fun <T : Any> rememberCanyonSkyStage(
    owner: Any,
    wantedDark: Boolean,
    lightFile: String,
    darkFile: String,
    firstFrame: FirstFrameState,
    release: (T) -> Unit,
    load: suspend (file: String) -> T?,
): CanyonSkyStage<T> {
    val wantedFile = if (wantedDark) darkFile else lightFile
    val currentWantedFile by rememberUpdatedState(wantedFile)
    val presented = rememberResidentAsset(
        owner = owner,
        file = wantedFile,
        release = release,
        load = load,
        onLoadFailed = { failedFile ->
            if (failedFile == currentWantedFile) firstFrame.reportContentFailed()
        },
    )
    val sky = presented?.resource
    val skyDark = resolveCanyonSkyDark(presented?.file, darkFile, wantedDark)
    firstFrame.holdUntil(landed = sky != null)
    return CanyonSkyStage(sky = sky, isDark = skyDark)
}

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
