@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.sceneview.ModelLoadState
import io.github.sceneview.demo.DemoContentIssue
import io.github.sceneview.demo.DemoFullScreenSystemBars
import io.github.sceneview.demo.DemoPreviewPlaceholder
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.FIRST_FRAME_SCRIM_TIMEOUT_MS
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.ArCameraStagePermissionGate
import io.github.sceneview.demo.common.DemoStatusCard
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.rememberArCameraPermission
import io.github.sceneview.demo.demos.internal.MeshyAssets
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.demo.demos.internal.meshyCaptureFrame
import io.github.sceneview.demo.demos.internal.rememberMeshyGlow
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.GlassActionPill
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.toAabb
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Meshy PBR assets travel from a Cosmos studio into a real, metre-scale AR placement. */
@Composable
fun MeshyVoyageDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_meshy_voyage_title), onBack = onBack)
        return
    }
    var attempt by remember { mutableIntStateOf(0) }
    val playback = rememberArPlaybackDataset()
    key(attempt, DemoSettings.meshyCapture, DemoSettings.meshyCaptureBand, playback) {
        MeshyExperience(onBack, onRetry = { attempt++ }, playback = playback)
    }
}

@Composable
private fun MeshyExperience(onBack: () -> Unit, onRetry: () -> Unit, playback: File?) {
    val capture = DemoSettings.meshyCapture
    val replayCapture = capture && playback != null
    val replayClock = remember { if (replayCapture) MeshyVoyage.ReplayClock() else null }
    var replayReady by remember { mutableStateOf(false) }
    var orbitStarted by remember { mutableStateOf(false) }
    val orbitFrameTimes = remember { if (capture) MeshyVoyage.OrbitFrameTimes() else null }
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val assets by remember(context) { MeshyAssets.load(context.applicationContext) }.collectAsState(initial = null)
    val files = (assets as? MeshyAssets.Ready)?.files.orEmpty()
    val download = assets as? MeshyAssets.Downloading
    val downloadFailed = assets == MeshyAssets.Failed
    val downloadLabel = download?.let {
        stringResource(R.string.demo_meshy_voyage_downloading, it.model, it.total)
    }
    // Mirror FirstFrameCover's 12 s timeout so the status pill can take over download
    // progress when the scaffold replaces the loading label with its stalled-scene card.
    var coverTimedOut by remember { mutableStateOf(false) }
    if (files.isEmpty() && !downloadFailed) {
        LaunchedEffect(Unit) {
            delay(FIRST_FRAME_SCRIM_TIMEOUT_MS)
            coverTimedOut = true
        }
    }
    var failed by remember { mutableStateOf(false) }
    val glow = rememberMeshyGlow(engine, materialLoader) { failed = true }

    var seconds by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(true) }
    var focus by remember { mutableIntStateOf(0) }
    var studioReady by remember { mutableStateOf(false) }
    var floorRunning by remember { mutableStateOf(false) }
    var placementReady by remember { mutableStateOf(false) }
    var placed by remember { mutableStateOf(false) }
    var placedAt by remember { mutableStateOf<Float?>(null) }
    var floorUnavailable by remember { mutableStateOf(false) }
    var fallbackAt by remember { mutableStateOf<Float?>(null) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val captureFrame = if (capture && viewport != IntSize.Zero) {
        meshyCaptureFrame(viewport.width, viewport.height, DemoSettings.meshyCaptureBand)
    } else null
    val act = MeshyVoyage.act(seconds)
    val ar = act == MeshyVoyage.Act.Floor
    // Distinct instances, preloaded before the take: switching renderers does not reparse GLBs.
    // Keep ownership outside both scenes, whose node trees may leave independently.
    val orbitStates = key("orbit") {
        files.map { file ->
            key(file) { rememberModelLoadState(modelLoader, "file://${file.absolutePath}") }
        }
    }
    val floorStates = key("floor") {
        files.take(2).map { file ->
            key(file) { rememberModelLoadState(modelLoader, "file://${file.absolutePath}") }
        }
    }
    val orbitModels = orbitStates.mapNotNull { (it as? ModelLoadState.Ready)?.instance }
        .takeIf { it.size == 3 }.orEmpty()
    val floorModels = floorStates.mapNotNull { (it as? ModelLoadState.Ready)?.instance }
        .takeIf { it.size == 2 }.orEmpty()
    val durations = remember(floorModels.firstOrNull()) {
        val animator = floorModels.firstOrNull()?.animator
        fun duration(name: String): Float {
            if (animator == null) return 0f
            val index = (0 until animator.animationCount).firstOrNull { animator.getAnimationName(it) == name }
            return index?.let { animator.getAnimationDuration(it).coerceAtLeast(0.1f) } ?: 0f
        }
        duration("Jumping_Down") to duration("Big_Wave_Hello")
    }
    val sinceLanding = MeshyVoyage.sinceLanding(seconds, placedAt)
    val cardStart = MeshyVoyage.cardStart(durations.first, durations.second)
    val closingAt = if (capture) fallbackAt ?: placedAt?.plus(cardStart) else null
    val end = closingAt?.let { it + MeshyVoyage.CARD_SECONDS + MeshyVoyage.CARD_FADE_SECONDS }
        ?: Float.MAX_VALUE
    val finished = seconds >= end
    val closing = closingAt != null && seconds >= closingAt
    val fade = if (finished) 1f else closingAt?.let { MeshyVoyage.closingFade(seconds - it) } ?: 0f
    val modelsReady = orbitModels.size == 3 && floorModels.size == 2
    val metadataValid = remember(orbitModels, floorModels) {
        (orbitModels + floorModels).all {
            val height = it.model.restPoseBoundingBox.toAabb().extents.y
            height.isFinite() && height > 0f
        } && listOfNotNull(orbitModels.firstOrNull(), floorModels.firstOrNull()).all { instance ->
            val animator = instance.animator
            val names = (0 until animator.animationCount).map { animator.getAnimationName(it) }
            names.containsAll(MeshyVoyage.animationNames)
        }
    }
    val modelFailed = (orbitStates + floorStates).any { it is ModelLoadState.Failed } || !metadataValid
    val orbitFrame = rememberFirstFrameState(engine)
    val floorFrame = rememberFirstFrameState(engine)
    orbitFrame.holdUntilModels(modelLoader, modelsReady && metadataValid)
    orbitFrame.holdUntil(glow != null && studioReady, what = "Meshy studio")
    floorFrame.holdUntilModels(modelLoader, modelsReady && metadataValid)
    floorFrame.holdUntil(glow != null, what = "Meshy AR effects")
    val permission = rememberArCameraPermission()
    val warpAlpha = remember { Animatable(1f) }
    val revealInteractive = !capture && ar &&
        (floorFrame.sceneReady.value || !permission.granted || floorUnavailable)
    LaunchedEffect(revealInteractive) {
        if (revealInteractive) warpAlpha.animateTo(0f, tween(250))
    }
    // Keep the loading cover over the prepared orbit until the replay reaches its start cue.
    val orbitReady = orbitFrame.sceneReady.value &&
        (!replayCapture || replayReady || orbitStarted || !permission.granted || floorUnavailable)
    val cover = rememberUpdatedState(orbitReady || failed || modelFailed)
    val rehideSystemBars = DemoFullScreenSystemBars(
        capture, rehideOnFocus = true, reapplyKey = act to permission.granted,
    )
    val issue = rememberUpdatedState(
        if (failed || modelFailed) DemoContentIssue.Failed else null
    )
    val waitingForCut = capture && placedAt == null && fallbackAt == null
    val landingProjection = remember { mutableStateOf<MeshyVoyage.LandingProjection?>(null) }
    val anchoredCameraReady = rememberUpdatedState(
        permission.granted && !floorUnavailable && floorRunning && floorFrame.sceneReady.value
    )
    val floorCanAdvance = rememberUpdatedState(
        MeshyVoyage.floorPerformanceCanAdvance(anchoredCameraReady.value, replayCapture, placedAt != null)
    )
    val canAdvance = orbitReady && !failed && !modelFailed && playing && !finished &&
        (!ar || waitingForCut || closing || floorCanAdvance.value)
    val closingNow = rememberUpdatedState(closing)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(canAdvance, lifecycle, waitingForCut, end) {
        if (!canAdvance) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            orbitFrameTimes?.resetBaseline()
            var previous = withFrameNanos { it }
            if (!orbitStarted) {
                orbitStarted = true
                replayClock?.logEvent("Orbit start")
            }
            while (true) {
                withFrameNanos { now ->
                    val elapsed = ((now - previous) / 1e9f).coerceAtLeast(0f)
                    previous = now
                    val before = seconds
                    val warpEnded = before >= MeshyVoyage.AR_START
                    if (warpEnded && !waitingForCut && !closingNow.value && !floorCanAdvance.value) {
                        return@withFrameNanos
                    }
                    val limit = if (warpEnded) end else MeshyVoyage.AR_START
                    // Replay and its opening shots share the same real-time pace, even on a missed frame.
                    val useElapsed = (replayCapture && !warpEnded) || (warpEnded && waitingForCut) || closingNow.value
                    val step = if (useElapsed) elapsed else elapsed.coerceAtMost(0.1f)
                    seconds = (before + step).coerceAtMost(limit)
                    if (before < MeshyVoyage.ORBIT_END && seconds >= MeshyVoyage.ORBIT_END) {
                        replayClock?.logEvent("Warp start")
                        orbitFrameTimes?.logSummary(replayCapture)
                    }
                    if (waitingForCut) {
                        val projected = landingProjection.value
                        val cutReady = anchoredCameraReady.value && projected != null
                        when (MeshyVoyage.handoff(seconds, cutReady, replayCapture)) {
                            MeshyVoyage.Handoff.Reveal -> {
                                placedAt = seconds
                                val holdMillis = ((seconds - MeshyVoyage.AR_START) * 1_000f).roundToInt()
                                val landing = requireNotNull(projected)
                                val reveal = String.format(Locale.ROOT,
                                    "Reveal (%d ms after warp) anchor crop=(%.3f, %.3f) distance=%.2f m",
                                    holdMillis, landing.x, landing.y, landing.distanceMeters)
                                if (replayClock != null) replayClock.logEvent(reveal, warnIfLate = true)
                                else Log.i("MeshyVoyage", reveal)
                            }
                            MeshyVoyage.Handoff.Fallback -> {
                                Log.w("MeshyVoyage", "AR cut timed out waiting for an anchored camera")
                                fallbackAt = seconds
                            }
                            MeshyVoyage.Handoff.Hold -> Unit
                        }
                    }
                }
                // Recompose with the reveal/fallback time before ticking the next phase.
                if (waitingForCut && (placedAt != null || fallbackAt != null)) break
            }
        }
    }

    // The camera can be ready behind the streaks. Keep guidance hidden until the orbit disappears.
    val warpVisible by remember { derivedStateOf { warpAlpha.value > 0f } }
    val spaceVisible = if (capture) placedAt == null else !ar || warpVisible
    val status = MeshyVoyage.statusRes(
        act, placed, permission.granted, floorUnavailable,
        floorSceneReady = floorFrame.sceneReady.value, placementReady = placementReady,
        spaceVisible = spaceVisible,
    )
    val canEnterAr = MeshyVoyage.canEnterAr(act, orbitReady)
    DemoScaffold(
        title = stringResource(R.string.demo_meshy_voyage_title), onBack = onBack,
        firstFrameRendered = if (downloadFailed) null else cover,
        contentIssue = if (downloadFailed) null else issue,
        hasScene = !downloadFailed,
        loadingLabel = downloadLabel ?: stringResource(R.string.demo_meshy_voyage_loading),
        chromeHidden = capture, dockHidden = capture, modeSwitch = null,
        actionsMenu = true,
        monitorArMotionSensors = ar && !capture,
        onReset = onRetry,
        controls = { Text(stringResource(R.string.demo_meshy_voyage_controls)) },
        topOverlay = if (!capture && status != null && placed && MeshyVoyage.showCard(sinceLanding, cardStart)) {
            { MeshyCreditCard() }
        } else null,
        dock = if (capture) emptyList() else listOfNotNull(
            DockItem(Icons.Filled.PlayArrow, stringResource(R.string.demo_meshy_voyage_replay), onRetry),
            if (ar) null else DockItem(
                Icons.Filled.ViewInAr, stringResource(R.string.demo_meshy_voyage_place_ar),
                onClick = { playing = true; seconds = MeshyVoyage.ORBIT_END },
                enabled = canEnterAr,
            ),
        ),
        bottomOverlay = if (capture || downloadFailed || status == null) null else ({
            MeshyControls(
                status = downloadLabel?.takeIf { coverTimedOut } ?: stringResource(status),
                focus = if (playing) MeshyVoyage.shotIndex(seconds) else focus,
                canFocus = !ar && seconds < MeshyVoyage.ORBIT_END,
                onFocus = { focus = it; playing = false },
            )
        }),
    ) {
        if (downloadFailed) {
            Box(
                modifier = Modifier.fillMaxSize().background(SceneViewTokens.Stage.background),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.padding(SceneViewTokens.Space.lg),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
                ) {
                    DemoStatusCard(
                        text = stringResource(R.string.demo_meshy_voyage_download_failed),
                        tone = DemoStatusTone.Blocked,
                    )
                    GlassActionPill(Icons.Filled.Refresh, stringResource(R.string.demo_loading_retry), onRetry)
                }
            }
            return@DemoScaffold
        }
        Spacer(Modifier.matchParentSize().onSizeChanged { viewport = it })
        // Keep the full-size camera TextureView directly beneath the opaque orbit TextureView.
        // The cut removes the cover, leaving the same AR surface and session in place.
        if ((replayCapture || seconds >= MeshyVoyage.ORBIT_END) && fallbackAt == null && !finished) {
            val stageStartedAtMillis = remember { SystemClock.elapsedRealtime() }
            ArCameraStagePermissionGate(permission) {
                MeshyFloorScene(
                    engine, modelLoader, materialLoader, floorModels.takeIf { metadataValid }.orEmpty(), glow,
                    sinceLanding, durations.first, durations.second, capture, captureFrame,
                    viewport.width, viewport.height, warpEnded = ar,
                    playback = playback, replayClock = replayClock, onReplayReady = { replayReady = true },
                    stageStartedAtMillis = stageStartedAtMillis,
                    isAwaitingCaptureCut = { capture && placedAt == null && fallbackAt == null },
                    onRevealFrame = floorFrame.onFrame,
                    onLandingProjection = { landingProjection.value = it },
                    onPlacement = {
                        placed = it
                        if (!capture) placedAt = if (it) seconds else null
                    },
                    onPlacementReady = { placementReady = it },
                    onRunning = { floorRunning = it },
                    onUnavailable = { floorUnavailable = it },
                    onCameraResumed = rehideSystemBars,
                )
            }
        }
        if (spaceVisible && !finished) {
            MeshyOrbitScene(
                engine, modelLoader, materialLoader, orbitModels.takeIf { metadataValid }.orEmpty(), glow,
                minOf(seconds, MeshyVoyage.AR_START),
                focus.takeUnless { playing }, onFrame = { nanos ->
                    orbitFrame.onFrame(nanos)
                    if (orbitStarted && seconds < MeshyVoyage.ORBIT_END) orbitFrameTimes?.observe(nanos)
                },
                onReady = { studioReady = it }, onFailure = { failed = true },
                captureFrame = captureFrame, viewport = viewport,
                modifier = if (capture) Modifier else Modifier.graphicsLayer { alpha = warpAlpha.value },
            )
        }
        if (captureFrame != null && orbitReady && !failed && !modelFailed && !finished) {
            val caption = if (closing) R.string.demo_meshy_voyage_end_card
                else MeshyVoyage.captionRes(seconds, sinceLanding)
            caption?.let { MeshyCaptureCaption(captureFrame, it, closing) }
        }
        if (fade > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade)))
    }
}

private fun MeshyVoyage.ReplayClock.logEvent(event: String, warnIfLate: Boolean = false) {
    val elapsed = elapsedSeconds
    if (elapsed == null) {
        Log.i("MeshyVoyage", "$event before the first replay image")
        return
    }
    val message = String.format(Locale.ROOT, "%s at %.3f s into replay", event, elapsed)
    if (warnIfLate && elapsed > MeshyVoyage.REPLAY_LATE_SECONDS) {
        Log.w("MeshyVoyage", "$message (later than ${MeshyVoyage.REPLAY_LATE_SECONDS} s)")
    } else {
        Log.i("MeshyVoyage", message)
    }
}

private fun MeshyVoyage.OrbitFrameTimes.logSummary(replayCapture: Boolean) {
    val stats = summary()
    val source = if (replayCapture) "replay underneath" else "no replay underneath"
    if (stats == null) {
        Log.w("MeshyVoyage", "Orbit frame times ($source) unavailable (fewer than two frames)")
    } else {
        Log.i("MeshyVoyage", String.format(Locale.ROOT,
            "Orbit frame times (%s, %d intervals) median=%.2f ms p95=%.2f ms",
            source, stats.intervals, stats.medianMillis, stats.p95Millis))
    }
}
