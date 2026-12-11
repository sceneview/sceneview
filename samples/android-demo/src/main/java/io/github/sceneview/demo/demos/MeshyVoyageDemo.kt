@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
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
    key(attempt) { MeshyExperience(onBack, onRetry = { attempt++ }) }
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
    var placementTimedOut by remember { mutableStateOf(false) }
    val ar = MeshyVoyage.act(seconds) == MeshyVoyage.Act.Floor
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
    val end = placedAt?.let { it + cardStart + MeshyVoyage.CARD_SECONDS } ?: Float.MAX_VALUE
    val modelsReady = orbitModels.size == 3 && floorModels.size == 2 && !modelLoader.isLoading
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
    orbitFrame.holdUntil(modelsReady && glow != null && studioReady, what = "Meshy studio")
    floorFrame.holdUntil(modelsReady && glow != null, what = "Meshy AR models")
    val permission = rememberArCameraPermission()
    val warpAlpha = remember { Animatable(1f) }
    val revealFloor = ar && (floorFrame.sceneReady.value || !permission.granted || floorUnavailable || placementTimedOut)
    LaunchedEffect(revealFloor) {
        if (revealFloor) warpAlpha.animateTo(0f, tween(250))
    }
    // The orbit remains real content while the camera warms; do not replace it with a loading scrim.
    val firstFrame = if (ar && warpAlpha.value == 0f) floorFrame else orbitFrame
    // Permission dialogs restore window focus; the AR cut replaces the rendering surface.
    DemoFullScreenSystemBars(capture, rehideOnFocus = true, reapplyKey = ar to permission.granted)
    val cover = rememberUpdatedState(
        (capture && placementTimedOut) || failed || modelFailed || (ar && (!permission.granted || floorUnavailable)) ||
            (modelsReady && glow != null && firstFrame.sceneReady.value && (ar || studioReady))
    )
    val issue = rememberUpdatedState(
        if (failed || modelFailed) DemoContentIssue.Failed else null
    )
    val canAdvance = cover.value && !failed && !modelFailed && !placementTimedOut && playing &&
        (!ar || (floorRunning && floorFrame.sceneReady.value)) &&
        (!capture || seconds < end)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(canAdvance, lifecycle, ar, capture, end) {
        if (!canAdvance) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var previous = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    // A suspended app or a shader-link hitch must not skip the landing or wave.
                    val dt = ((now - previous) / 1e9f).coerceIn(0f, 0.1f)
                    val limit = if (!ar) MeshyVoyage.AR_START else if (capture) end else Float.MAX_VALUE
                    seconds = (seconds + dt).coerceAtMost(limit)
                    previous = now
                }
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
                if (!ar && modelsReady) { playing = true; seconds = MeshyVoyage.ORBIT_END }
            }, caption = stringResource(R.string.demo_meshy_voyage_place_ar)),
        ),
        bottomOverlay = if (capture) null else ({
            MeshyControls(
                status = stringResource(if (ar && !placed) R.string.demo_meshy_voyage_find_floor
                    else MeshyVoyage.act(seconds).titleRes),
                focus = if (playing) MeshyVoyage.shotIndex(seconds) else focus,
                canFocus = !ar && seconds < MeshyVoyage.ORBIT_END,
                onFocus = { focus = it; playing = false },
            )
        }),
    ) {
        // Warm the live camera underneath the opaque space backdrop during the warp.
        // Texture surfaces preserve Compose stacking, so the final cut reveals a live frame.
        if (seconds >= MeshyVoyage.ORBIT_END) {
            ArCameraStagePermissionGate(permission) {
                MeshyFloorScene(
                    engine, modelLoader, materialLoader, floorModels.takeIf { metadataValid }.orEmpty(), glow,
                    sinceLanding, durations.first, durations.second, capture,
                    active = ar, onFrame = floorFrame.onFrame,
                    onPlacement = {
                        placed = it
                        if (it && placedAt == null) placedAt = seconds
                        if (!it) placedAt = null
                    }, onRunning = { floorRunning = it },
                    onUnavailable = { floorUnavailable = it },
                    onPlacementTimeout = { placementTimedOut = true },
                )
            }
        }
        if (!ar || warpAlpha.value > 0f) {
            MeshyOrbitScene(
                engine, modelLoader, materialLoader, orbitModels.takeIf { metadataValid }.orEmpty(), glow,
                minOf(seconds, MeshyVoyage.AR_START),
                focus.takeUnless { playing }, orbitFrame.onFrame,
                onReady = { studioReady = it }, onFailure = { failed = true },
                modifier = Modifier.graphicsLayer { alpha = warpAlpha.value },
            )
        }
        if (capture && (placementTimedOut ||
                (cover.value && !failed && !modelFailed && !floorUnavailable && (!ar || permission.granted)))) {
            MeshyCaptureCaption(seconds, sinceLanding, cardStart, modifier = Modifier.fillMaxSize(),
                forceCard = placementTimedOut)
        }
    }
}
