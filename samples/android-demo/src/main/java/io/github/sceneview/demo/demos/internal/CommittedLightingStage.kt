package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.google.android.filament.Engine
import io.github.sceneview.createEnvironment
import io.github.sceneview.demo.demos.LightingRig
import io.github.sceneview.environment.Environment
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.safeDestroySkybox
import java.text.DateFormat
import java.util.Date
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Snapshot of the Lighting stage currently presented on screen. Skybox, IBL, lights, cast shadow,
 * backdrop and status pill all read this single object so they never disagree mid-transition.
 */
internal data class CommittedLightingStage(
    val rig: LightingRig,
    val environmentOption: LightingStage.EnvironmentOption,
    val environmentFile: String,
    val hour: Float,
    val showSky: Boolean,
)

/** Ready-to-render environment pair produced by [rememberCommittedLightingStage]. */
internal data class PresentedLightingStage(
    val committed: CommittedLightingStage,
    val environment: Environment,
    val loaded: Boolean,
    val skyOnScreen: Boolean,
)

/**
 * Advances [previous] to the requested stage only when [presentedFile] matches
 * [wantedEnvironmentFile]; otherwise keeps [previous] completely intact so the scene never mixes
 * one rig's sky or IBL with another rig's lights, backdrop or status label.
 */
internal fun resolveCommittedLightingStage(
    previous: CommittedLightingStage,
    wantedRig: LightingRig,
    wantedEnvironmentOption: LightingStage.EnvironmentOption,
    wantedEnvironmentFile: String,
    wantedHour: Float,
    wantedShowSky: Boolean,
    presentedFile: String?,
): CommittedLightingStage = if (presentedFile == wantedEnvironmentFile) {
    CommittedLightingStage(
        rig = wantedRig,
        environmentOption = wantedEnvironmentOption,
        environmentFile = wantedEnvironmentFile,
        hour = wantedHour,
        showSky = wantedShowSky,
    )
} else {
    previous
}

/**
 * Keeps the Lighting demo's HDR environment resident and commits rig/sky transitions atomically:
 * the previous complete stage stays on screen until the requested HDR has loaded, with no extra
 * recomposition pass.
 *
 * While [rig] is [LightingRig.Sun], all three Sun skies (`LightingStage.skyEnvironmentFiles`,
 * ~12.6 MB total VRAM) stay warm in RAM so dragging **Time of day** crosses dawn, day and night
 * without stalling; leaving Sun releases the unused skies automatically two frames later.
 */
@Composable
internal fun rememberCommittedLightingStage(
    engine: Engine,
    environmentLoader: EnvironmentLoader,
    rig: LightingRig,
    environmentOption: LightingStage.EnvironmentOption,
    hour: Float,
    showSky: Boolean,
    fogEnabled: Boolean,
    isDark: Boolean,
    sceneReady: Boolean,
    defaultSunHour: Float,
    onLoadFailed: () -> Unit,
): PresentedLightingStage {
    val wantedFile = when (rig) {
        LightingRig.Image -> environmentOption.file
        LightingRig.Studio -> LightingStage.defaultEnvironment.file
        LightingRig.Sun -> LightingStage.skyEnvironmentFor(hour).file
    }
    val goldenHourSkyFile = remember(defaultSunHour) {
        LightingStage.skyEnvironmentFor(defaultSunHour).file
    }
    val residentSkies = remember(sceneReady, rig, goldenHourSkyFile) {
        buildList {
            add(LightingStage.defaultEnvironment.file)
            if (sceneReady) add(goldenHourSkyFile)
            if (rig == LightingRig.Sun) addAll(LightingStage.skyEnvironmentFiles)
        }
    }
    val currentWantedFile by rememberUpdatedState(wantedFile)
    val reportFailed by rememberUpdatedState(onLoadFailed)
    val presented = rememberResidentEnvironment(
        environmentLoader = environmentLoader,
        file = wantedFile,
        warm = residentSkies,
        onLoadFailed = { file -> if (file == currentWantedFile) reportFailed() },
    )
    // Plain holder (not Compose state) so recording the latest committed snapshot never triggers a
    // redundant second recomposition pass.
    val lastCommitted = remember {
        arrayOf(
            CommittedLightingStage(
                rig = rig,
                environmentOption = environmentOption,
                environmentFile = wantedFile,
                hour = hour,
                showSky = showSky,
            ),
        )
    }
    val active = resolveCommittedLightingStage(
        previous = lastCommitted[0],
        wantedRig = rig,
        wantedEnvironmentOption = environmentOption,
        wantedEnvironmentFile = wantedFile,
        wantedHour = hour,
        wantedShowSky = showSky,
        presentedFile = presented?.file,
    )
    SideEffect { lastCommitted[0] = active }

    val skyVisible = when (active.rig) {
        LightingRig.Image -> active.showSky
        LightingRig.Studio -> false
        LightingRig.Sun -> true
    }
    val skyOnScreen = skyVisible && presented?.file == active.environmentFile

    val fallbackEnvironment = remember(environmentLoader) { createEnvironment(environmentLoader) }
    DisposableEffect(fallbackEnvironment) {
        onDispose { environmentLoader.destroyEnvironment(fallbackEnvironment) }
    }
    val stageBackdropColor = LightingStage.stageBackdropColor(isDark)
    val stageBackdrop = remember(engine, stageBackdropColor) {
        StageFade.stageBackdrop(engine, stageBackdropColor)
    }
    DisposableEffect(stageBackdrop) {
        onDispose { engine.safeDestroySkybox(stageBackdrop) }
    }
    val loadedEnvironment = presented?.resource
    val environment = remember(loadedEnvironment, fallbackEnvironment, skyOnScreen, fogEnabled, stageBackdrop) {
        loadedEnvironment?.let { loaded ->
            when {
                skyOnScreen -> loaded
                fogEnabled -> loaded.copy(skybox = stageBackdrop)
                else -> loaded.copy(skybox = null)
            }
        } ?: fallbackEnvironment.copy(skybox = if (fogEnabled) stageBackdrop else null)
    }
    return PresentedLightingStage(
        committed = active,
        environment = environment,
        loaded = loadedEnvironment != null,
        skyOnScreen = skyOnScreen,
    )
}

/**
 * Formats a fractional solar [hour] in `0f..24f` (e.g. `16.5f`) with the locale's system clock
 * format (`16:30` or `4:30 PM`), using UTC so device timezone and DST never shift the solar hour.
 */
internal fun formatSolarTime(hour: Float, timeFormat: DateFormat): String {
    val totalMinutes = ((hour.coerceIn(0f, 24f) % 24f) * 60f).roundToInt() % (24 * 60)
    val utcFormat = (timeFormat.clone() as DateFormat).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    return utcFormat.format(Date(totalMinutes * 60_000L))
}
