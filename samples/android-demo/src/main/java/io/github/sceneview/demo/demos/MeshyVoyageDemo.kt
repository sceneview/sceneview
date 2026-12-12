@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.ArCameraStagePermissionGate
import io.github.sceneview.demo.common.rememberArCameraPermission
import io.github.sceneview.demo.demos.internal.MeshyAssets
import io.github.sceneview.demo.demos.internal.MeshyVoyage
import io.github.sceneview.demo.demos.internal.meshyCaptureFrame
import io.github.sceneview.demo.demos.internal.rememberMeshyGlow
import io.github.sceneview.demo.rememberFirstFrameState
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoadState
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.model.model
import io.github.sceneview.model.restPoseBoundingBox
import io.github.sceneview.toAabb
import kotlinx.coroutines.CancellationException
import java.io.File

/** Meshy PBR assets travel from a Cosmos studio into a real, metre-scale AR placement. */
@Composable
fun MeshyVoyageDemo(onBack: () -> Unit) {
    if (LocalInspectionMode.current) {
        DemoPreviewPlaceholder(title = stringResource(R.string.demo_meshy_voyage_title), onBack = onBack)
        return
    }
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt, DemoSettings.meshyCapture, DemoSettings.meshyCaptureBand) {
        MeshyExperience(onBack, onRetry = { attempt++ })
    }
}

@Composable
private fun MeshyExperience(onBack: () -> Unit, onRetry: () -> Unit) {
    val capture = DemoSettings.meshyCapture
    val context = LocalContext.current
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    val glow = rememberMeshyGlow(engine, materialLoader) { failed = true }
    LaunchedEffect(Unit) {
        try { files = MeshyAssets.load(context.applicationContext) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }

    var seconds by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(true) }
    var focus by remember { mutableIntStateOf(0) }
    var studioReady by remember { mutableStateOf(false) }
    var floorRunning by remember { mutableStateOf(false) }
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
    // The orbit's content-ready frame latches for this attempt. AR readiness only controls the handoff.
    val orbitReady = orbitFrame.sceneReady.value
    val cover = rememberUpdatedState(orbitReady || failed || modelFailed)
    val rehideSystemBars = DemoFullScreenSystemBars(
        capture, rehideOnFocus = true, reapplyKey = act to permission.granted,
    )
    val issue = rememberUpdatedState(
        if (failed || modelFailed) DemoContentIssue.Failed else null
    )
    val waitingForCut = capture && placedAt == null && fallbackAt == null
    val canAdvance = orbitReady && !failed && !modelFailed && playing && !finished &&
        (!ar || waitingForCut || closing || (floorRunning && floorFrame.sceneReady.value))
    val cameraReady = rememberUpdatedState(
        permission.granted && !floorUnavailable && floorRunning && floorFrame.sceneReady.value
    )
    val closingNow = rememberUpdatedState(closing)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val host = LocalView.current
    LaunchedEffect(canAdvance, lifecycle, ar, capture, waitingForCut, end) {
        if (!canAdvance) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    val elapsed = ((now - previous) / 1e9f).coerceAtLeast(0f)
                    previous = now
                    if (ar && waitingForCut) {
                        val insets = ViewCompat.getRootWindowInsets(host)
                        val barsHidden = host.hasWindowFocus() && insets != null &&
                            !insets.isVisible(WindowInsetsCompat.Type.statusBars()) &&
                            !insets.isVisible(WindowInsetsCompat.Type.navigationBars())
                        when (MeshyVoyage.handoff(seconds, cameraReady.value && barsHidden)) {
                            MeshyVoyage.Handoff.Reveal -> placedAt = seconds
                            MeshyVoyage.Handoff.Fallback -> {
                                Log.w("MeshyVoyage", "AR cut timed out waiting for an anchored camera")
                                fallbackAt = seconds
                            }
                            MeshyVoyage.Handoff.Hold -> seconds = (seconds + elapsed)
                                .coerceAtMost(MeshyVoyage.AR_START + MeshyVoyage.WARP_HOLD_SECONDS)
                        }
                    } else {
                        val limit = if (ar) end else MeshyVoyage.AR_START
                        // A rendering hitch must not skip the landing pose or part of the wave.
                        val step = if (closingNow.value) elapsed else elapsed.coerceAtMost(0.1f)
                        seconds = (seconds + step).coerceAtMost(limit)
                    }
                }
                // Recompose with the reveal/fallback time before ticking the next phase.
                if (waitingForCut && (placedAt != null || fallbackAt != null)) break
            }
        }
    }

    DemoScaffold(
        title = stringResource(R.string.demo_meshy_voyage_title), onBack = onBack,
        firstFrameRendered = cover, contentIssue = issue,
        loadingLabel = stringResource(R.string.demo_meshy_voyage_loading),
        chromeHidden = capture, dockHidden = capture, modeSwitch = null,
        actionsMenu = true,
        monitorArMotionSensors = ar && !capture,
        onReset = onRetry,
        controls = { Text(stringResource(R.string.demo_meshy_voyage_controls)) },
        topOverlay = if (!capture && placed && MeshyVoyage.showCard(sinceLanding, cardStart)) ({ MeshyCreditCard() }) else null,
        dock = if (capture) emptyList() else listOf(
            DockItem(Icons.Filled.PlayArrow, stringResource(R.string.demo_meshy_voyage_replay), onRetry,
                caption = stringResource(R.string.demo_meshy_voyage_replay)),
            DockItem(Icons.Filled.ViewInAr, stringResource(R.string.demo_meshy_voyage_place_ar), {
                if (!ar && orbitReady) { playing = true; seconds = MeshyVoyage.ORBIT_END }
            }, caption = stringResource(R.string.demo_meshy_voyage_place_ar)),
        ),
        bottomOverlay = if (capture) null else ({
            MeshyControls(
                status = stringResource(if (ar && !placed) R.string.demo_meshy_voyage_find_floor else act.titleRes),
                focus = if (playing) MeshyVoyage.shotIndex(seconds) else focus,
                canFocus = !ar && seconds < MeshyVoyage.ORBIT_END,
                onFocus = { focus = it; playing = false },
            )
        }),
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { viewport = it }) {
            // The camera renders full-window behind the opaque warp, even for an off-centre crop.
            if (seconds >= MeshyVoyage.ORBIT_END && fallbackAt == null && !finished) {
                ArCameraStagePermissionGate(permission) {
                    MeshyFloorScene(
                        engine, modelLoader, materialLoader, floorModels.takeIf { metadataValid }.orEmpty(), glow,
                        sinceLanding, durations.first, durations.second, capture, captureFrame,
                        viewport.width, viewport.height, active = ar, onFrame = floorFrame.onFrame,
                        onPlacement = {
                            placed = it
                            if (!capture) placedAt = if (it) seconds else null
                        }, onRunning = { floorRunning = it },
                        onUnavailable = { floorUnavailable = it },
                        onCameraResumed = rehideSystemBars,
                    )
                }
            }
            val spaceVisible = if (capture) placedAt == null else !ar || warpAlpha.value > 0f
            if (spaceVisible && !finished) {
                MeshyOrbitScene(
                    engine, modelLoader, materialLoader, orbitModels.takeIf { metadataValid }.orEmpty(), glow,
                    minOf(seconds, MeshyVoyage.AR_START),
                    focus.takeUnless { playing }, orbitFrame.onFrame,
                    onReady = { studioReady = it }, onFailure = { failed = true },
                    captureFrame = captureFrame, viewport = viewport,
                    modifier = Modifier.graphicsLayer { alpha = warpAlpha.value },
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
}
