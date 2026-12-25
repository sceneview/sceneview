package io.github.sceneview.demo.demos

import io.github.sceneview.demo.common.demoStrings
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.theme.StageChrome
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.platform.LocalLocale
import io.github.sceneview.demo.demos.internal.scanFloorArea
import io.github.sceneview.demo.demos.internal.ScanInstruction
import io.github.sceneview.demo.demos.internal.ScanLens
import io.github.sceneview.demo.demos.internal.ScanLivePoints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.SideEffect
import io.github.sceneview.demo.demos.internal.ScanSaveFailure
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.Icon
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.DebugGroup
import io.github.sceneview.demo.demos.internal.ScanObserveGate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.google.android.filament.Engine
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.demos.internal.ArDebugOrbitCamera
import io.github.sceneview.demo.demos.internal.ArDebugSession
import io.github.sceneview.demo.demos.internal.ScanCopy
import io.github.sceneview.demo.demos.internal.ScanScope
import io.github.sceneview.demo.demos.internal.ScanScopeCopy
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.SceneViewTokens.ArOverlay
import io.github.sceneview.demo.theme.SceneViewTokens.Space
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.ar.replay.LocalARSessionProbe
import io.github.sceneview.demo.common.DemoMotionSensors
import io.github.sceneview.demo.common.LocalMotionSensorSilent
import io.github.sceneview.demo.common.MotionSensorSessionProbe
import io.github.sceneview.demo.common.motionSensorSilentForced
import io.github.sceneview.demo.common.rememberDemoMotionSensorSilent
import io.github.sceneview.demo.common.placement.PlacementActionCard
import io.github.sceneview.demo.common.placement.PlacementCard

/** Camera content fills the window; only Back, the figures and Done sit inside the safe insets. */
@Composable
internal fun ScanCaptureLayout(
    onBack: () -> Unit,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    // The capture has no DemoScaffold: it watches the phone's motion sensors itself (#4522), so a
    // gyroscope that delivers nothing says "restart" instead of a capture that never starts.
    val motionSensors = remember { DemoMotionSensors() }
    val motionSensorSilent = rememberDemoMotionSensorSilent(motionSensors) || motionSensorSilentForced()
    val enclosingProbe = LocalARSessionProbe.current
    val sessionProbe = remember(motionSensors, enclosingProbe) {
        MotionSensorSessionProbe(motionSensors, enclosingProbe)
    }
    Box(Modifier.fillMaxSize().testTag(SCAN_CAPTURE_TAG)) {
        CompositionLocalProvider(
            LocalARSessionProbe provides sessionProbe,
            LocalMotionSensorSilent provides motionSensorSilent,
        ) {
            content()
        }
        Row(
            modifier = Modifier.align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .fillMaxWidth().padding(Space.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.scan_capture_back))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { top() }
            Spacer(Modifier.width(SceneViewTokens.Layout.touchTarget))
        }
        Box(
            modifier = Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(Space.md),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                if (motionSensorSilent) {
                    PlacementActionCard(PlacementCard.MOTION_SENSOR_SILENT, null, {}, {}, null, edgeMargin = 0.dp)
                }
                bottom()
            }
        }
    }
}

/**
 * The recorder's figures, the same in every scope and while saving: a red dot while it records,
 * as a camera's, then the duration and the floor area.
 */
@Composable
internal fun ScanHud(seconds: Float, floorSquareMetres: Float?, label: String? = null, recording: Boolean = false) {
    val locale = LocalLocale.current.platformLocale
    // Opaque and inverse, as the instruction line: legible over a sunlit wall and over the stage.
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.testTag(SCAN_HUD_TAG),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm),
        ) {
            if (recording) {
                Box(Modifier.size(ScanDotSize).background(ArOverlay.accentRecord, CircleShape).testTag(SCAN_REC_DOT_TAG))
            }
            Text(
                text = (label?.let { "$it · " } ?: "") + if (floorSquareMetres == null) {
                    ArDebugFormat.clock(seconds)
                } else {
                    stringResource(
                        R.string.scan_capture_figures,
                        ArDebugFormat.clock(seconds),
                        scanFloorArea(floorSquareMetres, locale),
                    )
                },
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The recorder (2026-11-13, Thomas: « il y avait un recorder, un vrai recorder »), laid out as a
 * camera app's: the window on what the camera sees where a camera keeps its last shot, the red
 * stop shutter in the middle, Pause and Resume across from it — and, for a whole home, Next room
 * above them. One instruction line at most sits over the row. While saving, only the line stays.
 * The stop shutter's ring is the scan's one gauge: it fills with [progress], the turn made so far,
 * and the line says to keep turning until it is full.
 * [onCameraWindow] hears where the camera window is, in the window's coordinates, for the live
 * model's ground to leave it open; `null` once it is gone.
 */
@Composable
@Suppress("LongParameterList", "LongMethod") // the recorder's three controls and their states
internal fun ScanControls(
    instruction: ScanInstruction?,
    doneEnabled: Boolean,
    onFinish: () -> Unit,
    onNextRoom: (() -> Unit)? = null,
    onResumeRoom: (() -> Unit)? = null,
    scope: ScanScope = ScanScope.Room,
    limitedDepth: Boolean = false,
    paused: Boolean = false,
    onTogglePause: (() -> Unit)? = null,
    onCameraWindow: (Rect?) -> Unit = {},
    cameraWindowShown: Boolean = true,
    /** How far round the scan has been, `0..1` ([ScanCompletion.progress]): the circle on the red button. */
    progress: Float? = null,
) {
    val scanScopeCopy = ScanScopeCopy(demoStrings())
    Column(
        modifier = Modifier.widthIn(max = ArOverlay.maxWidth).fillMaxWidth().testTag(SCAN_CONTROLS_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        if (onResumeRoom != null) {
            SideEffect { onCameraWindow(null) }
            Text(stringResource(R.string.scan_capture_between_rooms), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                FilledTonalButton(onClick = onFinish) { Text(scanScopeCopy.FINISH_HOME) }
                Button(onClick = onResumeRoom, modifier = Modifier.testTag("scan_start_next_room")) {
                    Text(scanScopeCopy.START_ROOM)
                }
            }
            return@Column
        }
        when {
            paused && instruction != ScanInstruction.Saving -> ScanPausedLine()
            // Without raw depth no model grows: the line says why under what to do.
            instruction != null -> ScanInstructionLine(
                instruction, scope,
                note = R.string.scan_capture_photos_only.takeIf { limitedDepth && instruction != ScanInstruction.Saving },
            )
        }
        // While saving, the model owns the stage: the line says so, no control under it.
        if (instruction == ScanInstruction.Saving) {
            SideEffect { onCameraWindow(null) }
            return@Column
        }
        // A whole home is scanned room by room (#4677): Next room saves this one and goes on.
        if (onNextRoom != null) {
            FilledTonalButton(
                onClick = onNextRoom,
                enabled = doneEnabled,
                modifier = Modifier.heightIn(min = SceneViewTokens.Layout.touchTarget).testTag(SCAN_NEXT_ROOM_TAG),
            ) { Text(stringResource(R.string.scan_capture_next_room)) }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                ScanCameraWindow(onCameraWindow, shown = cameraWindowShown)
            }
            ScanRecorderLabelled(stringResource(R.string.scan_capture_finish_short)) {
                RecordShutter(
                    isRecording = true,
                    startEnabled = true,
                    onStart = {},
                    onStop = onFinish,
                    // On a dark disc in both themes: the white ring is lost on the light stage otherwise.
                    modifier = Modifier.testTag(SCAN_FINISH_TAG).background(ArOverlay.scrimDark, CircleShape),
                    stopLabel = stringResource(R.string.scan_capture_finish),
                    stopEnabled = doneEnabled,
                    progress = progress,
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (onTogglePause != null) {
                    ScanRecorderLabelled(
                        stringResource(if (paused) R.string.scan_capture_resume else R.string.scan_capture_pause),
                    ) { ScanPauseButton(paused = paused, onClick = onTogglePause) }
                }
            }
        }
    }
}

/**
 * The camera's window: a frame the live model's ground leaves open, the camera seen through it
 * with the captured points on the world. It holds nothing itself; it reports where it is.
 */
@Composable
private fun ScanCameraWindow(onCameraWindow: (Rect?) -> Unit, shown: Boolean) {
    DisposableEffect(Unit) { onDispose { onCameraWindow(null) } }
    // Its frame only once the camera is in it: no empty box over the full-screen camera.
    val ring by animateColorAsState(
        targetValue = if (shown) StageChrome.Media.edgeRing else Color.Transparent,
        animationSpec = tween(SceneViewTokens.Duration.mediumMillis),
        label = "scanCameraWindowRing",
    )
    Box(
        Modifier
            .size(CameraWindowWidth, CameraWindowHeight)
            .onGloballyPositioned { onCameraWindow(it.boundsInWindow()) }
            .border(SceneViewTokens.Layout.hairlineWidth, ring, RoundedCornerShape(CameraWindowCorner))
            .testTag(SCAN_CAMERA_WINDOW_TAG),
    )
}

/**
 * A recorder control with what it does under it, in a small pill readable over the camera as
 * over the stage. The control keeps its own spoken name; the pill is not read twice.
 */
@Composable
private fun ScanRecorderLabelled(label: String, control: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        control()
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            modifier = Modifier.clearAndSetSemantics {},
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = Space.sm, vertical = Space.xs / 2),
            )
        }
    }
}

/** Pause and Resume, the recorder's secondary: a tonal disc across from the shutter. */
@Composable
private fun ScanPauseButton(paused: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (paused) R.string.scan_capture_resume else R.string.scan_capture_pause)
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(SceneViewTokens.Layout.touchTarget + Space.sm).testTag(SCAN_PAUSE_TAG),
    ) {
        Icon(
            imageVector = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            contentDescription = label,
            modifier = Modifier.size(SceneViewTokens.Layout.dockIconSize + Space.xs),
        )
    }
}

/** The line while paused: what Pause means, on the instruction line's own ground. */
@Composable
private fun ScanPausedLine() {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.testTag(SCAN_HINT_TAG),
    ) {
        Text(
            text = stringResource(R.string.scan_capture_paused),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm),
        )
    }
}

/** The camera window, 3:4 as the camera's own frame. */
internal val CameraWindowWidth = 72.dp
internal val CameraWindowHeight = 96.dp
internal val CameraWindowCorner = SceneViewTokens.Radius.md

/**
 * A write that failed stays on screen until it is answered: the built scan is still held, Try
 * again writes it again, Discard drops it. Never a toast, never "Saved". It says why ([failure],
 * [scanBytes]) and, when a file can still keep the scan, offers Save as file ([onSaveAsFile]) —
 * a way out when the same failure would only come back (#4815).
 */
@Composable
internal fun ScanSaveFailedCard(
    onDiscard: () -> Unit,
    onRetry: () -> Unit,
    failure: ScanSaveFailure? = null,
    scanBytes: Long = 0L,
    fileSaving: Boolean = false,
    fileSaveFailed: Boolean = false,
    onSaveAsFile: (() -> Unit)? = null,
) {
    val scanCopy = ScanCopy(demoStrings())
    OverlayCard(testTag = SCAN_SAVE_FAILED_TAG) {
        Text(
            text = scanCopy.saveFailedTitle(failure),
            style = SceneViewTokens.Type.title.copy(color = ArOverlay.accentGuidance),
        )
        Text(text = scanCopy.saveFailedDetail(failure, scanBytes), style = OnScrimBody)
        if (fileSaveFailed) Text(text = scanCopy.SAVE_AS_FILE_FAILED, style = OnScrimBody)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilledTonalButton(onClick = onDiscard, modifier = Modifier.weight(1f)) { Text(scanCopy.DISCARD) }
            if (failure != ScanSaveFailure.Empty) {
                Button(onClick = onRetry, modifier = Modifier.weight(1f).testTag(SCAN_SAVE_RETRY_TAG)) {
                    Text(scanCopy.saveFailedAction(failure))
                }
            }
        }
        if (onSaveAsFile != null) {
            FilledTonalButton(
                onClick = onSaveAsFile,
                enabled = !fileSaving,
                modifier = Modifier.fillMaxWidth().testTag(SCAN_SAVE_AS_FILE_TAG),
            ) { Text(if (fileSaving) scanCopy.SAVING_FILE else scanCopy.SAVE_AS_FILE) }
        }
    }
}

/**
 * Back during a capture: keep scanning, save it, or discard it — never a silent loss. After a
 * failed write, Save scan reads Try again. A capture that caught nothing ([empty]) has nothing
 * to save: Keep scanning or Discard only.
 */
@Composable
internal fun ScanLeaveDialog(
    saveFailed: Boolean,
    empty: Boolean,
    saveFailure: ScanSaveFailure? = null,
    onKeepScanning: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
) {
    val scanCopy = ScanCopy(demoStrings())
    val discard: @Composable () -> Unit = {
        TextButton(onClick = onDiscard) {
            Text(scanCopy.DISCARD, color = MaterialTheme.colorScheme.error)
        }
    }
    AlertDialog(
        onDismissRequest = onKeepScanning,
        title = { Text(scanCopy.LEAVE_TITLE) },
        text = { Text(if (empty) scanCopy.LEAVE_EMPTY_DETAIL else scanCopy.LEAVE_DETAIL) },
        confirmButton = {
            if (empty) {
                TextButton(onClick = onKeepScanning) { Text(scanCopy.KEEP_SCANNING) }
            } else {
                TextButton(onClick = onSave) { Text(if (saveFailed) scanCopy.saveFailedAction(saveFailure) else scanCopy.SAVE_SCAN) }
            }
        },
        dismissButton = {
            if (empty) {
                discard()
            } else {
                Row {
                    discard()
                    TextButton(onClick = onKeepScanning) {
                        Text(if (saveFailed) scanCopy.CANCEL else scanCopy.KEEP_SCANNING)
                    }
                }
            }
        },
        modifier = Modifier.testTag(SCAN_LEAVE_TAG),
    )
}

/**
 * Discard on the "Couldn't save" card: the scan was never written, so dropping it is final and
 * asks first.
 */
@Composable
internal fun ScanDiscardDialog(onCancel: () -> Unit, onDiscard: () -> Unit) {
    val scanCopy = ScanCopy(demoStrings())
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(scanCopy.DISCARD_TITLE) },
        text = { Text(scanCopy.DISCARD_DETAIL) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(scanCopy.DISCARD, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text(scanCopy.CANCEL) }
        },
        modifier = Modifier.testTag(SCAN_DISCARD_TAG),
    )
}

/**
 * Captured colour points through the phone's exact lens, in both Room and Object.
 * Saving keeps this view mounted with the last dense snapshot and the live camera underneath.
 * Only the point layer is translucent; no surface is painted behind it. Coverage is still
 * observed for the m² figure and saved trace, without drawing its map or inferred geometry.
 */
@Composable
internal fun ScanLiveView(
    session: ArDebugSession,
    orbit: ArDebugOrbitCamera,
    lens: ScanLens,
    coverage: ScanCoverageState,
    media: RerunReplayMedia,
    engine: Engine,
    modelLoader: ModelLoader,
    materialLoader: MaterialLoader,
) {
    val drawn = remember(media) {
        media.liveDense?.let { live -> media.withLiveDense(overCamera = { true }, liveDense = live) } ?: media
    }
    val observed = remember(coverage) { ScanObserveGate() }
    ArDebugSceneView(
        session = session,
        orbit = orbit,
        captureLens = lens,
        engine = engine,
        modelLoader = modelLoader,
        materialLoader = materialLoader,
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = CAPTURE_POINTS_ALPHA }.testTag(SCAN_STAGE_TAG),
        replay = drawn,
        transparent = true,
        measuresRoom = false,
        visible = {
            it in SCAN_LIVE_GROUPS && ScanLivePoints.visible(
                lensReady = lens.ready,
                hasDenseMap = media.liveDense != null,
                denseReady = media.liveDense?.invoke() != null,
            )
        },
        observe = { frame ->
            val cells = media.liveDense?.invoke()?.coveredCells
            if (observed.isNew(frame, frame.camera, cells)) {
                coverage.observe(frame, snapshotCells = cells, record = media.trace)
            }
        },
        maxFps = SCAN_LIVE_FPS,
    )
}

/**
 * The captured points over the recorder's camera window, in the colours the camera saw, sharp —
 * no blur, no ink — and light enough that the window stays a viewfinder: the model above is
 * where the scan is seen.
 */
internal const val CAPTURE_POINTS_ALPHA = 0.4f
internal const val SCAN_CAPTURE_TAG = "scan_capture"

/** What the live view draws: the points, in the colours the camera saw. */
private val SCAN_LIVE_GROUPS = setOf(DebugGroup.Points)

/** ARCore's camera rate, which paces the phone's eye the live view draws from (#4743). */
private const val SCAN_LIVE_FPS = 30

/** A notch above the capture card's 10 dp dot: this one is read from a metre away. */
private val ScanDotSize = Space.md - Space.xs / 2

internal const val SCAN_HUD_TAG = "ar_rerun_scan_hud"
internal const val SCAN_REC_DOT_TAG = "ar_rerun_scan_rec_dot"
internal const val SCAN_CAMERA_WINDOW_TAG = "ar_rerun_scan_camera_window"
internal const val SCAN_STAGE_TAG = "ar_rerun_scan_stage"
internal const val SCAN_CONTROLS_TAG = "ar_rerun_scan_controls"
internal const val SCAN_PAUSE_TAG = "ar_rerun_scan_pause"
internal const val SCAN_FINISH_TAG = "ar_rerun_scan_finish"
internal const val SCAN_NEXT_ROOM_TAG = "ar_rerun_scan_next_room"
internal const val SCAN_HINT_TAG = "ar_rerun_scan_hint"
internal const val SCAN_SAVE_FAILED_TAG = "ar_rerun_scan_save_failed"
internal const val SCAN_SAVE_AS_FILE_TAG = "ar_rerun_scan_save_as_file"
internal const val SCAN_SAVE_RETRY_TAG = "ar_rerun_scan_save_retry"
internal const val SCAN_LEAVE_TAG = "ar_rerun_scan_leave"
internal const val SCAN_DISCARD_TAG = "ar_rerun_scan_discard"
