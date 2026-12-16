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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.SideEffect
import io.github.sceneview.demo.demos.internal.scanPathLength
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.motionDuration
import io.github.sceneview.haptic.rememberHapticFeedback
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.demo.demos.internal.CaptureCopy
import io.github.sceneview.demo.demos.internal.CaptureChrome
import io.github.sceneview.demo.demos.internal.CaptureCue
import io.github.sceneview.demo.demos.internal.ScanActivity
import io.github.sceneview.demo.demos.internal.RescanRefusal
import io.github.sceneview.demo.demos.internal.ScanSaveFailure
import io.github.sceneview.demo.demos.internal.ScanTurn
import io.github.sceneview.math.Position
import io.github.sceneview.demo.demos.internal.OrbitPose
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.Icon
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.DebugGroup
import io.github.sceneview.demo.demos.internal.DebugPose
import io.github.sceneview.demo.demos.internal.ScanFollow
import io.github.sceneview.demo.demos.internal.ScanObserveGate
import io.github.sceneview.demo.demos.internal.ScanSavingOrbit
import io.github.sceneview.demo.demos.internal.ScanOpenTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.sceneview.demo.ui.GlassActionPill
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.google.android.filament.Engine
import io.github.sceneview.demo.demos.internal.ArDebugFormat
import io.github.sceneview.demo.demos.internal.ArDebugOrbitCamera
import io.github.sceneview.demo.demos.internal.ArDebugSession
import io.github.sceneview.demo.demos.internal.ScanCopy
import io.github.sceneview.demo.demos.internal.ScanPhase
import io.github.sceneview.demo.demos.internal.ScanScope
import io.github.sceneview.demo.demos.internal.ScanScopeCopy
import io.github.sceneview.demo.demos.internal.ScanStep
import io.github.sceneview.demo.demos.internal.RescanZone
import io.github.sceneview.demo.demos.internal.ScanReviewCopy
import io.github.sceneview.demo.demos.internal.ScanReviewResult
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.liveRegion
import io.github.sceneview.demo.theme.LocalStageChrome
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
 * A room's scan so far (#4540 live walls): a ten-segment meter under the HUD's `· 3 walls` (DESIGN.md "Meters",
 * one segment per 10 %), lit in `accent-progress`, then `accent-success` once the room is complete
 * ([CaptureChrome.complete]: walls closed and floor covered) — the moment to tap stop. The share is the meter alone, said aloud to TalkBack: the one
 * figure on screen is the map's area, once two walls are seen.
 */
@Composable
internal fun ScanRoomGauge(share: Float, complete: Boolean) {
    val scanCopy = ScanCopy(demoStrings())
    val done = complete
    val lit = if (done) ArOverlay.accentSuccess else ArOverlay.accentProgress
    Column(
        verticalArrangement = Arrangement.spacedBy(Space.xs),
        modifier = Modifier
            .semantics(mergeDescendants = true) { stateDescription = scanCopy.completion(share) }
            .testTag(SCAN_ROOM_GAUGE_TAG),
    ) {
        // The walls are counted on the HUD's points line (#4807): the meter is the gauge here.
        Row(
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
            modifier = Modifier.widthIn(max = ArOverlay.maxWidth).fillMaxWidth(),
        ) {
            val segments = if (done) GAUGE_SEGMENTS else (share * GAUGE_SEGMENTS).toInt()
            repeat(GAUGE_SEGMENTS) { i ->
                val color by animateColorAsState(
                    targetValue = if (i < segments) lit else ArOverlay.meterTrack,
                    animationSpec = tween(SceneViewTokens.Duration.mediumMillis),
                    label = "scanGauge$i",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(Space.sm)
                        .background(color, RoundedCornerShape(SceneViewTokens.Radius.xs)),
                )
            }
        }
    }
}

/**
 * The guide's arrow (#4540, QA-24): a glass card at the screen's edge on the target's side — in
 * the middle when it is ahead or behind — with an arrow in `accent-guidance`, the colour of the
 * floor ribbon and the dashed gap, turned to the target's heading as the phone turns, and the
 * distance to it under it while it is not reached. It goes once the phone lines up with the
 * target, with one tick ([ScanWallsState.alignedTicks], at most once a second); the ribbon on the
 * floor stays. Said as the coaching line says it. Under reduced motion it appears and goes without a fade.
 */
@Composable
internal fun BoxScope.ScanGuideArrow(walls: ScanWallsState) {
    val scanCopy = ScanCopy(demoStrings())
    val hint = walls.hint
    val shown = walls.arrowShown && hint != null
    // Kept through the fade-out, so the arrow leaves from where it was.
    var last by remember { mutableStateOf(hint) }
    if (shown) last = hint
    val haptic = rememberHapticFeedback()
    // One tick per line-up felt here: none for those counted while the arrow was off screen.
    val ticks = walls.alignedTicks
    var felt by remember { mutableIntStateOf(ticks) }
    LaunchedEffect(ticks) {
        if (ticks > felt) haptic.selection()
        felt = ticks
    }
    // Left and right are the room's, not the reading direction's: the same side in RTL.
    val alignment = when (last?.turn) {
        ScanTurn.Left -> AbsoluteAlignment.CenterLeft
        ScanTurn.Right -> AbsoluteAlignment.CenterRight
        else -> Alignment.Center
    }
    val fade = motionDuration(SceneViewTokens.Duration.mediumMillis)
    val locale = LocalConfiguration.current.locales[0]
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(fade)),
        exit = fadeOut(tween(fade)),
        modifier = Modifier.align(alignment).padding(Space.md).testTag(SCAN_TURN_TAG),
    ) {
        val said = last
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(min = SceneViewTokens.Layout.touchTarget + Space.md)
                .background(LocalStageChrome.current.card, RoundedCornerShape(SceneViewTokens.Radius.lg))
                .padding(Space.sm)
                // One description, not the arrow's line then the distance again.
                .clearAndSetSemantics {
                    contentDescription = said?.let { scanCopy.guideHint(it, locale) }.orEmpty()
                },
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = null,
                tint = ArOverlay.accentGuidance,
                // Read in the layer: the heading moves every frame, the card does not recompose.
                modifier = Modifier
                    .size(SceneViewTokens.Layout.touchTarget - Space.sm)
                    .graphicsLayer { rotationZ = walls.headingDegrees },
            )
            said?.metres?.let { metres ->
                Text(
                    text = scanPathLength(metres, locale),
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalStageChrome.current.onCard,
                    maxLines = 1,
                )
            }
        }
    }
}

private const val GAUGE_SEGMENTS = 10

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
 * Finish's review: the capture frozen, nothing built yet. Keep scanning returns to the same
 * capture; Save scan builds and writes it. A capture with nothing in it offers only Keep
 * scanning — there is nothing to save.
 *
 * Review before you leave: a room's capture is read once for the parts it missed ([review],
 * `null` when there is no dense map to read; [checking] while it is read). With parts to fix the
 * card says how many, names the one the 3D view is on ([focus]), and offers Fix now — the same
 * capture, that part framed in amber ([onFixNow]) — or Build anyway. A finger on the card holds
 * the view on the part being read ([onHold]) so Fix now aims where the user looks; Next part
 * ([onNext]) moves on by hand, as a screen reader's user or reduced motion does.
 */
@Composable
@Suppress("LongParameterList") // the review's answers, and what it found
internal fun ScanReviewCard(
    empty: Boolean,
    figures: String,
    onKeepScanning: () -> Unit,
    onSave: () -> Unit,
    review: ScanReviewResult? = null,
    checking: Boolean = false,
    focus: Int = 0,
    onFixNow: ((RescanZone) -> Unit)? = null,
    onHold: () -> Unit = {},
    onNext: () -> Unit = {},
) {
    val captureCopy = CaptureCopy(demoStrings())
    val scanCopy = ScanCopy(demoStrings())
    val scanReviewCopy = ScanReviewCopy(demoStrings())
    val zones = review?.zones.orEmpty().takeUnless { empty || checking }.orEmpty()
    val focusIndex = focus.coerceIn(0, (zones.size - 1).coerceAtLeast(0))
    val focused = zones.getOrNull(focusIndex)
    val holdOnTouch = Modifier.pointerInput(onHold) {
        // The initial pass: the view stops on the part before any button sees the tap.
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onHold()
        }
    }
    OverlayCard(testTag = SCAN_REVIEW_TAG, modifier = holdOnTouch) {
        ScanStepRow(ScanStep.Review)
        val title = when {
            empty -> scanCopy.EMPTY_TITLE
            zones.isNotEmpty() -> scanReviewCopy.title(zones.size)
            // Set aside is not fixed: the card still says there are parts, and why none is offered.
            review?.clear == true && !checking && review.setAside > 0 -> scanReviewCopy.title(review.setAside)
            review?.clear == true && !checking -> scanReviewCopy.CLEAR_TITLE
            else -> scanCopy.REVIEW_TITLE
        }
        Text(text = title, style = OnScrimTitle, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        Text(text = if (empty) scanCopy.EMPTY_DETAIL else figures, style = ScanDetailStyle.copy(color = ArOverlay.onScrimMuted))
        val detail = when {
            empty -> null
            checking -> scanReviewCopy.CHECKING
            focused != null -> scanReviewCopy.focus(focused, focusIndex, zones.size)
            review?.clear == true && review.setAside > 0 -> scanReviewCopy.setAside(review.setAside)
            review?.clear == true -> scanReviewCopy.CLEAR_DETAIL
            else -> captureCopy.REVIEW_DETAIL
        }
        if (detail != null) {
            Text(
                text = detail,
                style = ScanDetailStyle.copy(color = ArOverlay.onScrim),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (focused != null && zones.size > 1) {
            TextButton(onClick = onNext, modifier = Modifier.testTag(SCAN_NEXT_PART_TAG)) { Text(scanReviewCopy.NEXT_PART) }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            if (empty) {
                Button(onClick = onKeepScanning, modifier = Modifier.weight(1f)) { Text(scanCopy.KEEP_SCANNING) }
            } else if (focused != null && onFixNow != null) {
                FilledTonalButton(onClick = onSave, modifier = Modifier.weight(1f).testTag(SCAN_BUILD_ANYWAY_TAG)) {
                    Text(scanReviewCopy.BUILD_ANYWAY)
                }
                val label = scanReviewCopy.fixLabel(focused, focusIndex, zones.size)
                Button(
                    onClick = { onFixNow(focused) },
                    modifier = Modifier.weight(1f).testTag(SCAN_FIX_NOW_TAG).semantics { contentDescription = label },
                ) {
                    Text(scanReviewCopy.FIX_NOW)
                }
            } else {
                FilledTonalButton(onClick = onKeepScanning, modifier = Modifier.weight(1f)) {
                    Text(scanCopy.KEEP_SCANNING)
                }
                Button(onClick = onSave, modifier = Modifier.weight(1f)) { Text(captureCopy.BUILD_MODEL) }
            }
        }
    }
}

/**
 * Finish's review for one room of a whole home (#4647): Keep scanning returns to the same room,
 * Next room saves it and waits, paused, for the next one, Save and finish saves it and shows the
 * plan of every room. A room with nothing in it is not saved: Finish shows the rooms already
 * saved, when there are some.
 */
@Composable
@Suppress("LongParameterList") // the review's four answers
internal fun HomeReviewCard(
    roomNumber: Int,
    empty: Boolean,
    figures: String,
    onKeepScanning: () -> Unit,
    onNextRoom: () -> Unit,
    onSaveAndFinish: () -> Unit,
    onFinish: (() -> Unit)?,
) {
    val scanCopy = ScanCopy(demoStrings())
    val scanScopeCopy = ScanScopeCopy(demoStrings())
    OverlayCard(testTag = SCAN_REVIEW_TAG) {
        Text(
            text = if (empty) scanCopy.EMPTY_TITLE else scanScopeCopy.reviewTitle(roomNumber),
            style = OnScrimTitle,
        )
        Text(
            text = when {
                !empty -> figures
                onFinish != null -> scanScopeCopy.EMPTY_DETAIL
                else -> scanCopy.EMPTY_DETAIL
            },
            style = OnScrimBody,
        )
        if (!empty) Text(text = scanScopeCopy.REVIEW_DETAIL, style = OnScrimBody)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            val keepScanning = Modifier.weight(1f).heightIn(min = SceneViewTokens.Layout.touchTarget)
            when {
                !empty -> {
                    FilledTonalButton(onClick = onKeepScanning, modifier = keepScanning) {
                        Text(scanCopy.KEEP_SCANNING)
                    }
                    Button(onClick = onNextRoom, modifier = keepScanning) { Text(scanScopeCopy.NEXT_ROOM) }
                }
                onFinish != null -> {
                    FilledTonalButton(onClick = onKeepScanning, modifier = keepScanning) {
                        Text(scanCopy.KEEP_SCANNING)
                    }
                    Button(onClick = onFinish, modifier = keepScanning) { Text(scanScopeCopy.FINISH_HOME) }
                }
                else -> Button(onClick = onKeepScanning, modifier = keepScanning) { Text(scanCopy.KEEP_SCANNING) }
            }
        }
        if (!empty) {
            FilledTonalButton(
                onClick = onSaveAndFinish,
                modifier = Modifier.fillMaxWidth().heightIn(min = SceneViewTokens.Layout.touchTarget),
            ) {
                Text(scanScopeCopy.SAVE_AND_FINISH)
            }
        }
    }
}

/**
 * Save scan, in progress: the card stays where the review was, with what it is doing — fusing the
 * capture's [points] (#4719), while the view turns round the cloud ([ScanLiveView]'s `saving`).
 */
@Composable
internal fun ScanSavingCard(points: Int = 0) {
    val scanCopy = ScanCopy(demoStrings())
    OverlayCard(testTag = SCAN_SAVING_TAG) {
        ScanStepRow(ScanStep.Model)
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(Space.md + Space.xs / 2),
                color = ArOverlay.onScrim,
                strokeWidth = Space.xs / 2,
            )
            Spacer(Modifier.width(Space.sm))
            Text(text = scanCopy.fusing(points), style = OnScrimTitle)
        }
    }
}

/**
 * A write that failed stays on screen until it is answered: the built scan is still held, Try
 * again writes it again, Discard drops it. Never a toast, never "Saved". It says why ([failure],
 * [scanBytes]) and, when a file can still keep the scan, offers Save as file ([onSaveAsFile]) —
 * a way out when the same failure would only come back (#4815). A part scanned again that did
 * not line up ([refusal]) lines up no better a second time: its main action saves it as a
 * separate scan instead of Try again.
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
    refusal: RescanRefusal? = null,
) {
    val scanCopy = ScanCopy(demoStrings())
    OverlayCard(testTag = SCAN_SAVE_FAILED_TAG) {
        Text(
            text = scanCopy.saveFailedTitle(failure),
            style = SceneViewTokens.Type.title.copy(color = ArOverlay.accentGuidance),
        )
        Text(text = scanCopy.saveFailedDetail(failure, scanBytes, refusal), style = OnScrimBody)
        if (fileSaveFailed) Text(text = scanCopy.SAVE_AS_FILE_FAILED, style = OnScrimBody)
        if (failure == ScanSaveFailure.Refused) {
            // "Save as a separate scan" is too long for half the card: one action a row.
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag(SCAN_SAVE_RETRY_TAG)) {
                Text(scanCopy.saveFailedAction(failure))
            }
            FilledTonalButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) { Text(scanCopy.DISCARD) }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                FilledTonalButton(onClick = onDiscard, modifier = Modifier.weight(1f)) { Text(scanCopy.DISCARD) }
                if (failure != ScanSaveFailure.Empty) {
                    Button(onClick = onRetry, modifier = Modifier.weight(1f).testTag(SCAN_SAVE_RETRY_TAG)) {
                        Text(scanCopy.saveFailedAction(failure))
                    }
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

/** Shown once a drag or a pinch has left the follow view: back to following the phone. */
@Composable
internal fun ScanRecenterPill(onRecenter: () -> Unit) {
    GlassActionPill(
        icon = Icons.Rounded.MyLocation,
        label = stringResource(R.string.demo_ar_rerun_recenter),
        contentDescription = stringResource(R.string.demo_ar_rerun_recenter_description),
        onClick = onRecenter,
        modifier = Modifier.testTag(SCAN_RECENTER_TAG),
    )
}

/**
 * Before a capture: the shutter that starts one, once ARCore has found the space. A capture in
 * progress has [ScanControls] instead.
 */
@Composable
internal fun ScanShutter(startEnabled: Boolean, onStart: () -> Unit) {
    RecordShutter(isRecording = false, startEnabled = startEnabled, onStart = onStart, onStop = {})
}

/** What the live view draws: the points, in the colours the camera saw. */
private val SCAN_LIVE_GROUPS = setOf(DebugGroup.Points)

/** ARCore's camera rate, which paces the phone's eye the live view draws from (#4743). */
private const val SCAN_LIVE_FPS = 30

/** A notch above the capture card's 10 dp dot: this one is read from a metre away. */
private val ScanDotSize = Space.md - Space.xs / 2

internal const val SCAN_HUD_TAG = "ar_rerun_scan_hud"
internal const val SCAN_REC_DOT_TAG = "ar_rerun_scan_rec_dot"
internal const val SCAN_CAMERA_WINDOW_TAG = "ar_rerun_scan_camera_window"
internal const val SCAN_ROOM_GAUGE_TAG = "ar_rerun_scan_room_gauge"
internal const val SCAN_TURN_TAG = "ar_rerun_scan_turn"
internal const val SCAN_STAGE_TAG = "ar_rerun_scan_stage"
internal const val SCAN_RECENTER_TAG = "ar_rerun_scan_recenter"
internal const val SCAN_POINTS_TAG = "ar_rerun_scan_points"
internal const val SCAN_CONTROLS_TAG = "ar_rerun_scan_controls"
internal const val SCAN_PAUSE_TAG = "ar_rerun_scan_pause"
internal const val SCAN_FINISH_TAG = "ar_rerun_scan_finish"
internal const val SCAN_NEXT_ROOM_TAG = "ar_rerun_scan_next_room"
internal const val SCAN_HINT_TAG = "ar_rerun_scan_hint"
internal const val SCAN_REVIEW_TAG = "ar_rerun_scan_review"
internal const val SCAN_FIX_NOW_TAG = "ar_rerun_scan_fix_now"
internal const val SCAN_BUILD_ANYWAY_TAG = "ar_rerun_scan_build_anyway"
internal const val SCAN_NEXT_PART_TAG = "ar_rerun_scan_next_part"
internal const val SCAN_SAVING_TAG = "ar_rerun_scan_saving"
internal const val SCAN_SAVE_FAILED_TAG = "ar_rerun_scan_save_failed"
internal const val SCAN_SAVE_AS_FILE_TAG = "ar_rerun_scan_save_as_file"
internal const val SCAN_SAVE_RETRY_TAG = "ar_rerun_scan_save_retry"
internal const val SCAN_LEAVE_TAG = "ar_rerun_scan_leave"
internal const val SCAN_DISCARD_TAG = "ar_rerun_scan_discard"
