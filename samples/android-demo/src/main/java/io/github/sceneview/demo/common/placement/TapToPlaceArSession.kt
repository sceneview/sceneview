package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.internal.formatMeasureLength
import androidx.compose.ui.platform.LocalLocale
import io.github.sceneview.ar.rememberHostLifecycle
import io.github.sceneview.demo.ar.onCameraStartupTimeout
import io.github.sceneview.demo.telemetry.AR_VIEW_SAMPLE_ID
import io.github.sceneview.demo.telemetry.ArFunnelLog
import io.github.sceneview.demo.telemetry.LocalSampleId
import io.github.sceneview.demo.telemetry.arCoreVersionName
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.ScreenRotationAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.filament.Engine
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.findAutoPlacementSurface
import io.github.sceneview.ar.AutoPlacementResult
import io.github.sceneview.ar.ARHapticFeedback
import io.github.sceneview.ar.ARSceneScope
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.PlacementSurface
import io.github.sceneview.ar.arcore.subsumedBy
import io.github.sceneview.ar.rememberARCameraStream
import io.github.sceneview.ar.ARCoachingOverlay
import io.github.sceneview.ar.ArGuidanceCue
import io.github.sceneview.ar.rememberArGuidanceState
import io.github.sceneview.demo.ARCameraInitScrim
import io.github.sceneview.demo.DemoBottomOverlayScope
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.LocalDemoChromeBottomWidth
import io.github.sceneview.demo.LocalDemoChromeTopInset
import io.github.sceneview.demo.isDemoCompactHeight
import io.github.sceneview.demo.reportsDemoSceneBottomCard
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStatusBanner
import io.github.sceneview.demo.common.DemoStatusTone
import io.github.sceneview.demo.common.ForcedTrackingFailure
import io.github.sceneview.demo.common.motionSensorSilentForced
import io.github.sceneview.demo.common.rememberMotionSensorSilent
import io.github.sceneview.demo.common.QaCameraBackdrop
import io.github.sceneview.demo.common.qaCameraBackdropEnabled
import io.github.sceneview.demo.common.qaCameraBackdropSurfaceType
import io.github.sceneview.demo.common.rememberQaCameraBackdropActive
import io.github.sceneview.demo.rememberArPlaybackDataset
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.overMediaEdge
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberOnGestureListener
import kotlinx.coroutines.delay
import java.io.File

/**
 * The single canonical placement AR session
 * ([#2482](https://github.com/sceneview/sceneview/issues/2482) Option A), now **automatic**:
 * the selected asset is placed on the first usable surface the camera finds — no cursor,
 * no tap, no on-screen instruction compensating for either (Quick Look parity, plan §2.1).
 *
 * The decisions — when to search, when a frame places, what a tracking loss does to a
 * placed object, when the 10 s help card opens — are [AutoPlacementController], pure and
 * JVM-tested. What "usable surface" means is [UsableSurfacePolicy]. This composable is the
 * ARCore-facing shell around both: it feeds the controller one [FrameInput] per frame,
 * creates the anchor when the controller says [FrameEffect.PLACE], and mirrors the phase
 * into [TapToPlaceState] for the overlays.
 *
 * The **interaction** model the placed object carries — drag across the surface, twist to
 * turn, and pinch against a 100 % base-size detent — lives in
 * [PlacedModelNode], and the decisions behind it in [PlacementInteraction.kt]
 * ([#3326](https://github.com/sceneview/sceneview/issues/3326)).
 *
 * Hosts: the AR View tab (consumer entry) and the `ar-placement` feature demo.
 *
 * @param playbackDataset ARCore MP4 replay for the device-QA harness (#1576). Defaults to
 *   the pending deep-link dataset (`null` on every real-user launch).
 * @param sessionConfiguration Extra session config, applied after the placement defaults
 *   (horizontal plane finding, instant placement off).
 * @param onModelPlaced Fired after a placement is committed (analytics, snackbars).
 * @param onViewIn3D The no-surface card's primary action. `null` hides the button.
 * @param onRestartSession The camera-error card's *Try again*. `null` hides the button.
 * @param overlays Coaching overlays drawn inside the session's Box, above the viewport.
 *   The default renders [TapToPlaceStatusOverlays].
 * @param extraSceneContent Extra AR-scope scene content rendered inside the same
 *   [ARSceneView].
 */
@Composable
fun TapToPlaceArSession(
    modifier: Modifier = Modifier,
    state: TapToPlaceState = rememberTapToPlaceState(),
    engine: Engine = rememberEngine(),
    modelLoader: ModelLoader = rememberModelLoader(engine),
    materialLoader: MaterialLoader = rememberMaterialLoader(engine),
    playbackDataset: File? = rememberArPlaybackDataset(),
    sessionConfiguration: ((Session, Config) -> Unit)? = null,
    onModelPlaced: ((PlacementSpec) -> Unit)? = null,
    onViewIn3D: (() -> Unit)? = null,
    onRestartSession: (() -> Unit)? = null,
    overlays: @Composable BoxScope.(TapToPlaceState) -> Unit = { s ->
        TapToPlaceStatusOverlays(
            state = s,
            onViewIn3D = onViewIn3D,
            onRestartSession = onRestartSession,
        )
    },
    extraSceneContent: (@Composable ARSceneScope.() -> Unit)? = null,
    /** Picks the QA camera backdrop deterministically per demo (#3308). */
    backdropSeed: String = "ar-placement",
) {
    // Viewport pixels: the automatic search casts its first ray through the viewport
    // centre (§2.3), which needs the measured size — a zero viewport searches nothing.
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // §2.8: the SDK's semantic AR haptics — placement, selection, the 100 % detent,
    // scale limits, an off-surface drag, tracking loss and recovery. Opt-in, one line.
    ARHapticFeedback(state.controller)

    // QA camera backdrop (#3308): translucent surface + room photo beneath it when the
    // emulator delivers no camera frame. Inert on a device / when QA mode is off.
    val cameraStream = rememberARCameraStream(materialLoader)
    val qaBackdrop = rememberQaCameraBackdropActive(state.cameraReady)

    // AR funnel (docs/docs/recipes/measure-ar-funnel.md), demo-app analytics only. The AR View
    // tab hosts this session outside any sample, hence its own id.
    val appContext = LocalContext.current.applicationContext
    val funnel = remember { ArFunnelLog(arCoreVersion = { arCoreVersionName(appContext) }) }
    funnel.sampleId = LocalSampleId.current ?: AR_VIEW_SAMPLE_ID
    // #4522: frames for ten seconds, never tracking, no reason from ARCore — is the gyroscope
    // delivering at all? If not, say so instead of "Getting ready" for ever.
    val motionSensorSilent = rememberMotionSensorSilent(
        framesArriving = state.cameraReady,
        tracking = state.isTracking,
        failureReason = state.trackingFailureReason,
        onSilent = funnel::motionSensorSilent,
    )
    SideEffect { state.motionSensorSilent = motionSensorSilent }
    // #4510: a resumed session that delivers no frame has no callback to say so — ask on a timer.
    // The timer follows the lifecycle the session itself resumes and pauses on: in the background
    // it does not run, so time spent there is never counted as a session delivering no frame.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(funnel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(ArFunnelLog.FRAME_WATCH_MS)
                funnel.framesExpected()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it },
    ) {
        if (qaBackdrop) QaCameraBackdrop(seed = backdropSeed)
        ARSceneView(
            lifecycle = rememberHostLifecycle(),
            modifier = Modifier.fillMaxSize(),
            engine = engine,
            modelLoader = modelLoader,
            materialLoader = materialLoader,
            isOpaque = !qaCameraBackdropEnabled(),
            surfaceType = qaCameraBackdropSurfaceType(),
            cameraStream = if (qaBackdrop) null else cameraStream,
            playbackDataset = playbackDataset,
            // §2.6 — no plane fill, no reticle. The object itself is the only feedback.
            planeRenderer = false,
            // Upward-facing surfaces only (§2.3); walls use the separate vertical policy.
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL,
            instantPlacementMode = Config.InstantPlacementMode.DISABLED,
            sessionConfiguration = sessionConfiguration,
            // The SDK's own card, kept off the mode pill and the dock (#4509).
            // Stands down for the pinned QA state of #4522, which an emulator can only reach
            // from a session that could not start.
            arCoreAvailabilityOverlay = { if (!motionSensorSilentForced()) PlacementAvailabilityOverlay(it) },
            onSessionCreated = { funnel.sessionCreated() },
            onSessionResumed = { funnel.sessionResumed() },
            onSessionPaused = { funnel.sessionPaused() },
            onSessionFailure = { failure -> funnel.sessionFailed(failure) },
            onSessionUpdated = { session, frame: Frame ->
                state.cameraReady = true
                // ar_tracking_ready: the camera's own state, not the QA-shimmed one below.
                funnel.frameTracked(frame.camera.trackingState)
                // The #1881 QA shim forces a tracking failure on the emulator; the
                // controller sees it as a real loss so both surfaces rehearse the state.
                val tracking = frame.camera.trackingState == TrackingState.TRACKING &&
                    ForcedTrackingFailure.override == null
                if (state.isTracking != tracking) state.isTracking = tracking

                // Search only active planes; merged planes no longer own a surface.
                val tracked = session.getAllTrackables(Plane::class.java)
                    .filter { it.trackingState == TrackingState.TRACKING && it.subsumedBy == null }

                val controller = state.controller
                // Search only while a placement is owed: nothing is hit-tested once the
                // object stands, and nothing before an asset is offered.
                val surface = if (controller.wantsSurface && tracking && viewportSize != IntSize.Zero) {
                    findAutoPlacementSurface(frame, tracked, viewportSize.width, viewportSize.height)
                } else {
                    null
                }
                val now = SystemClock.uptimeMillis()
                var committed: AutoPlacementResult? = null
                val effect = controller.onFrame(
                    FrameInput(
                        nowMillis = now,
                        tracking = tracking,
                        surfaceAvailable = surface != null,
                        anchorTracking = state.placed?.anchor?.let {
                            it.trackingState == TrackingState.TRACKING
                        },
                    ),
                    commit = {
                        if (state.modelInstance == null) false else {
                            committed = surface?.createAnchor()
                            committed != null
                        }
                    },
                )
                when (effect) {
                    FrameEffect.PLACE -> {
                        val spec = state.spec
                        if (spec != null && committed != null) {
                            state.placed = PlacedModel(
                                id = state.nextId++,
                                placement = committed!!,
                                spec = spec,
                            )
                            // Open the one-shot "drag / pinch / twist" window. The
                            // placement haptic comes from ARHapticFeedback.
                            state.lastPlacedAtMillis = now
                            funnel.placed()
                            onModelPlaced?.invoke(spec)
                        }
                    }

                    FrameEffect.TRACKING_LOST -> {
                        state.activeGesture = null
                        state.scalePercent = null
                    }
                    FrameEffect.NONE -> Unit
                }
                val searching = controller.wantsSurface && tracking &&
                    (controller.phase == PlacementPhase.SCANNING || controller.phase == PlacementPhase.NO_SURFACE)
                if (!searching) state.searchStartedAtMillis = null
                else if (state.searchStartedAtMillis == null) state.searchStartedAtMillis = now
                if (state.phase != controller.phase) state.phase = controller.phase
            },
            onARCoreAvailability = { state.arCoreAvailability = it },
            onTrackingFailureChanged = { reason ->
                state.trackingFailureReason = reason
                funnel.trackingFailureChanged(reason)
            },
            onGestureListener = rememberOnGestureListener(
                // A tap on the object selects it (§2.4): the SDK draws Scene Viewer's white
                // footprint ring around it while it stays selected. A tap on empty space
                // deselects and creates nothing; the controller documents that as a no-op
                // rather than leaving it implicit.
                onSingleTapConfirmed = { _, node ->
                    if (node != null) {
                        state.controller.selectPlacement()
                    } else {
                        state.controller.deselectPlacement()
                        state.controller.onBackgroundTap()
                    }
                },
                // Double-tap on the object: back to real-world size, or — already there —
                // back to the size the user had pinched to (AR Quick Look's toggle).
                onDoubleTap = { _, node ->
                    if (node != null) state.controller.toggleBaseScale()
                },
                // Surface which gesture is active so the read-out can tell drag-to-move
                // from twist-to-rotate from pinch-to-scale. `node == null` ⇒ the touch
                // fell through to the background (AR has no orbit camera), so we skip it.
                onMoveBegin = { _, _, node ->
                    if (node != null) state.activeGesture = PlacementGesture.MOVING
                },
                onMoveEnd = { _, _, _ ->
                    state.activeGesture = null
                    state.dragOffSurface = false
                },
                onRotateBegin = { _, _, node ->
                    if (node != null) state.activeGesture = PlacementGesture.ROTATING
                },
                onRotateEnd = { _, _, _ -> state.activeGesture = null },
                onScaleBegin = { _, _, node ->
                    if (node != null) state.activeGesture = PlacementGesture.SCALING
                },
                onScaleEnd = { _, _, _ ->
                    state.activeGesture = null
                    // `scalePercent` / `isRealWorldSize` are left as the last live values
                    // from `onScaleChanged` — `TapToPlaceStatusOverlays`' own timer decides
                    // when the read-out actually goes away (#3830: a tap-to-reset window
                    // when the model isn't at 100 %, needs *something* to show).
                }
            )
        ) {
            // The one placement. `key(id)` gives each anchor its own node hierarchy;
            // Reset also asks the experience to reload the disposed model instance.
            state.placed?.let { placed ->
                key(placed.id) {
                    PlacedModelNode(
                        placed = placed,
                        modelInstance = state.modelInstance,
                        controller = state.controller,
                        onScaleChanged = { percent, isRealWorldSize, _ ->
                            state.scalePercent = percent
                            state.isRealWorldSize = isRealWorldSize
                        },
                        onDragOffSurface = { off ->
                            if (state.dragOffSurface != off) state.dragOffSurface = off
                        },
                    )
                }
            }

            // AutoPlacementModel already draws a bounds-sized contact shadow. Plane-wide
            // receivers also catch the long shadow of a low ARCore-estimated key light,
            // exposing dark rectangles across the room. Keep the contact shadow alone.

            extraSceneContent?.invoke(this)
        }

        // Cover the still-black AR viewport until the first camera frame (#2484) — unless
        // ARCore has already ruled the session out (#3341), in which case that frame is never
        // coming and the scrim would bury the SDK's own explanation card.
        ARCameraInitScrim(
            initializing = !state.cameraReady,
            arCoreAvailability = state.arCoreAvailability,
        )

        overlays(state)
    }
}

/**
 * The placement screen's coaching layer — **one** sentence at a time in the readable AR
 * scrim (#3295), one action card when the flow needs a decision, plus the live resize
 * read-out ([#3326](https://github.com/sceneview/sceneview/issues/3326)).
 *
 * What is said is [placementCoaching] / [placementCard], pure functions with unit tests;
 * this composable only renders them, from the bottom edge up: the read-out, then the
 * card and the coaching banner, with the model identity nearest the dock.
 *
 * Reads [ForcedTrackingFailure.override] so the #1881 QA shim drives both surfaces.
 */
@Composable
fun BoxScope.TapToPlaceStatusOverlays(
    state: TapToPlaceState,
    onViewIn3D: (() -> Unit)? = null,
    onRestartSession: (() -> Unit)? = null,
    onResetScale: () -> Unit = { state.controller.scaleTo(1f) },
    modelHandoff: Boolean = false,
    armedModel: PlacementModel? = null,
) {
    // The one-shot "Drag to move. Pinch to resize. Twist to turn." window opened by the
    // placement. Keyed on the placement timestamp, so a re-placement restarts it rather
    // than inheriting the remains of the first one's window.
    var gestureHintVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.lastPlacedAtMillis) {
        if (state.lastPlacedAtMillis == 0L) {
            gestureHintVisible = false
            return@LaunchedEffect
        }
        gestureHintVisible = true
        delay(PLACEMENT_GESTURE_HINT_MS)
        gestureHintVisible = false
    }
    // The first drag, pinch or twist proves the hint was read: it leaves right away, as in
    // the 3D AR Model Viewer app, instead of talking over the gesture it described.
    LaunchedEffect(state.activeGesture) {
        if (state.activeGesture != null) gestureHintVisible = false
    }

    // The resize read-out's own lifetime past the end of the live pinch (#3830): a window
    // to tap it back to 100 % when the model isn't there, a brief confirmation blip when it
    // already is. Restarts whenever `scalePercent` changes (a fresh pinch keeps nudging it,
    // a reset tap re-fires it with `isRealWorldSize = true`) and never fires while a pinch
    // is actually live, so it can never race the gesture that is still updating the number.
    LaunchedEffect(state.scalePercent, state.activeGesture, state.isRealWorldSize) {
        if (state.scalePercent == null || state.activeGesture == PlacementGesture.SCALING) {
            return@LaunchedEffect
        }
        delay(if (state.isRealWorldSize) PLACEMENT_SCALE_CONFIRM_MS else PLACEMENT_SCALE_RESET_WINDOW_MS)
        state.scalePercent = null
    }

    // Did AR simply never start? `ARCameraInitScrim` covers the wait, then dismisses
    // itself on a timeout whether or not a frame arrived — so past that point INITIALIZING
    // has no affordance at all unless this one speaks. Leaving INITIALIZING cancels the
    // timer; an ARCore-unsupported device keeps the SDK's own explanation instead.
    val initializing = state.phase == PlacementPhase.INITIALIZING
    val replaying = rememberArPlaybackDataset() != null
    LaunchedEffect(initializing, state.arCoreAvailability, replaying) {
        if (!initializing || state.arCoreAvailability != null) return@LaunchedEffect
        delay(PLACEMENT_STARTUP_STALL_MS)
        state.controller.onCameraStartupTimeout(replaying = replaying)
        state.phase = state.controller.phase
    }

    var searchElapsedMillis by remember(state.searchStartedAtMillis) { mutableStateOf(0L) }
    LaunchedEffect(modelHandoff, state.searchStartedAtMillis) {
        val started = state.searchStartedAtMillis ?: return@LaunchedEffect
        if (!modelHandoff) return@LaunchedEffect
        delay((MODEL_HANDOFF_SEARCH_PATIENCE_MS - (SystemClock.uptimeMillis() - started)).coerceAtLeast(0L))
        searchElapsedMillis = MODEL_HANDOFF_SEARCH_PATIENCE_MS
    }
    val card = placementCard(state.phase, state.motionSensorSilent, modelHandoff, searchElapsedMillis)
    val handoffSearching = modelHandoff && !state.motionSensorSilent && card == null &&
        (state.phase == PlacementPhase.SCANNING || state.phase == PlacementPhase.NO_SURFACE)

    val trackingFailure = ForcedTrackingFailure.override ?: state.trackingFailureReason
    val lowLight = trackingFailure == TrackingFailureReason.INSUFFICIENT_LIGHT
    // The SDK's coaching card (phone sweep, "Surface found", the reason and its fix when
    // tracking struggles). While it is up the pill steps aside, the cards never do (the
    // overlay is silent on them). Silent while the SDK's "Couldn't start AR" card is up:
    // both are centred, and the coaching used to sit on that card's Try again button (#3986).
    val guidance = rememberArGuidanceState(state.controller, trackingFailureReason = trackingFailure)
    // Silent too once the phone's gyroscope is known to deliver nothing (#4522): "Getting
    // ready" would never leave, and the card below says what to do.
    val coachingCue = if (state.arCoreAvailability == null && !state.motionSensorSilent) {
        guidance.cue
    } else {
        ArGuidanceCue.NONE
    }
    // The handoff search pill owns guidance until placement or a recovery card takes over.
    if (!handoffSearching) {
        ARCoachingOverlay(
            guidance = guidance,
            cue = coachingCue,
            // The overlay keeps its own 16 dp gutter off the safe area; the dock is ours to declare.
            contentPadding = PaddingValues(bottom = LocalDemoChromeBottomInset.current),
        )
    }
    val coaching = placementCoaching(
        phase = state.phase,
        gestureHintVisible = gestureHintVisible,
        dragOffSurface = state.dragOffSurface,
        lowLight = lowLight,
        coachingActive = !handoffSearching && coachingCue != ArGuidanceCue.NONE,
    )

    // ── The one bottom anchor ─────────────────────────────────────────────────────────
    //
    // Everything this screen says lives in one stack, measured from one edge: the bottom
    // of the safe area, plus the chrome the scaffold parks there — the dock, and the mode
    // pill above it — plus one 16 dp gutter. Each child carries its own gutter as a TOP
    // padding inside its visibility wrapper, so a hidden child contributes exactly nothing
    // and the bottom-most visible thing sits 16 dp off the chrome (#3237, measured on the
    // goldens).
    //
    // The stack is also bounded from above, by the identity row: at a large font size or in a
    // short window the card gives up height (its text scrolls, its buttons stay) rather than
    // running under the title or back down over the chrome (#4509).
    val chromeBottom = LocalDemoChromeBottomInset.current
    val chromeWidth = LocalDemoChromeBottomWidth.current
    val compactHeight = isDemoCompactHeight()
    val shownCard = if (state.modelLoading || state.modelError) null else card
    // The card's place outlives the card by its exit animation, so it fades out where it was.
    var cardSlotHeld by remember { mutableStateOf(false) }
    LaunchedEffect(shownCard != null) {
        if (shownCard == null) delay(SceneViewTokens.Duration.shortMillis.toLong())
        cardSlotHeld = shownCard != null
    }
    // And so does its kind: the card that is leaving decides where the stack stands.
    var lastShownCard by remember { mutableStateOf<PlacementCard?>(null) }
    SideEffect { if (shownCard != null) lastShownCard = shownCard }
    val slotCard = shownCard ?: lastShownCard

    BoxWithConstraints(
        modifier = Modifier
            .matchParentSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = LocalDemoChromeTopInset.current),
    ) {
        val slot = coachStackSlot(
            compactHeight = compactHeight,
            cardShown = shownCard != null || cardSlotHeld,
            bandWidth = maxWidth,
            chromeWidth = chromeWidth,
            chromeBottom = chromeBottom,
            gutter = SceneViewTokens.Space.md,
            minWidth = SceneViewTokens.ArOverlay.cardMinWidth,
            maxWidth = SceneViewTokens.ArOverlay.maxWidth,
        )
        Column(
            modifier = Modifier
                .align(coachStackAlignment(slot, slotCard))
                .testTag(PlacementTestTags.COACH_STACK)
                .padding(horizontal = SceneViewTokens.Space.md)
                .padding(bottom = slot.bottom)
                .then(if (slot.besideChrome) Modifier.width(slot.width) else Modifier)
                .reportsDemoSceneBottomCard(deferSnackbar = slot.besideChrome),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CoachStackContent(
                state = state,
                card = shownCard,
                coaching = coaching,
                onViewIn3D = onViewIn3D,
                onRestartSession = onRestartSession,
                onResetScale = onResetScale,
                handoffSearching = handoffSearching,
                armedModel = armedModel,
            )
        }
    }
}

/** The children of the placement screen's bottom stack, top to bottom. */
@Composable
private fun ColumnScope.CoachStackContent(
    state: TapToPlaceState,
    card: PlacementCard?,
    coaching: PlacementCoachingMessage?,
    onViewIn3D: (() -> Unit)?,
    onRestartSession: (() -> Unit)?,
    onResetScale: () -> Unit,
    handoffSearching: Boolean,
    armedModel: PlacementModel?,
) {
    // Live resize read-out — on screen while two fingers are on the model, and for a
    // short window after (#3830) so there is something to tap back to 100 %.
    PlacementScaleReadout(
        percent = state.scalePercent,
        isRealWorldSize = state.isRealWorldSize,
        label = state.scaleLabel,
        heightMeters = state.controller.placedSize?.y,
        onReset = onResetScale,
    )

    // The decision cards (§2.2): no surface after 10 s, a placement that could not be
    // recovered, a camera that never started. The one child that yields height: it takes
    // what the others leave, and no more than it needs.
    PlacementActionCard(
        card = card,
        onViewIn3D = onViewIn3D,
        onKeepScanning = { state.keepScanning() },
        onScanAgain = { state.resetPlacement() },
        onRestartSession = onRestartSession,
        // The coach stack around it already keeps `space-md` from the screen edge.
        edgeMargin = 0.dp,
        modifier = Modifier.weight(1f, fill = false),
    )

    if (state.modelError) {
        Button(onClick = { state.assetRetry++ }) { Text(stringResource(R.string.ar_place_try_again)) }
    }

    // Scale and gesture feedback stack above the identity without moving it.
    DemoBottomOverlayScope(this, 0.dp).DemoStatusBanner(
        text = when {
            state.modelLoading -> stringResource(R.string.ar_place_loading_model)
            state.modelError -> stringResource(R.string.ar_place_model_failed)
            handoffSearching -> stringResource(R.string.ar_place_handoff_scanning)
            else -> coachingText(coaching)
        },
        tone = coachingTone(coaching),
        icon = coachingIcon(coaching),
        modifier = Modifier
            .testTag(PlacementTestTags.COACHING_LINE)
            .padding(top = SceneViewTokens.Space.sm),
    )
    if (armedModel != null) {
        PlacementStatusPill(armedModel, visible = card == null && !state.modelError)
    }
}

/** Test tags for the placement screen's bottom anchor. */
object PlacementTestTags {
    /** The single coaching sentence above the optional model identity. */
    const val COACHING_LINE = "placement-coaching-line"

    /** The live resize read-out — on screen only while two fingers are on the model. */
    const val SCALE_READOUT = "placement-scale-readout"

    /** The anchored Column itself: the whole bottom stack of the placement screen. */
    const val COACH_STACK = "placement-coach-stack"

    /** The action card (no surface / recovery failed / camera error). */
    const val PLACEMENT_CARD = "placement-card"

    /** The action card's primary (filled) button. */
    const val PLACEMENT_CARD_PRIMARY = "placement-card-primary"

    /** The action card's secondary (text) button, when the card has one. */
    const val PLACEMENT_CARD_SECONDARY = "placement-card-secondary"
}

@Composable
private fun coachingText(message: PlacementCoachingMessage?): String? = when (message) {
    PlacementCoachingMessage.MOVE_SLOWLY -> stringResource(R.string.ar_place_move_slowly)
    PlacementCoachingMessage.TRACKING_PAUSED -> stringResource(R.string.ar_place_tracking_paused)
    PlacementCoachingMessage.TRACKING_PAUSED_LOW_LIGHT ->
        stringResource(R.string.ar_place_tracking_paused_low_light)

    PlacementCoachingMessage.FINDING_PLACEMENT -> stringResource(R.string.ar_place_finding_placement)
    PlacementCoachingMessage.GESTURE_HINT -> stringResource(R.string.ar_place_gesture_hint)
    PlacementCoachingMessage.KEEP_ON_SURFACE -> stringResource(R.string.ar_place_keep_on_surface)
    null -> null
}

/**
 * `Guidance` for everything the user can act on with their hands, `Progress` while the
 * session is doing the work (finding the placement again).
 */
private fun coachingTone(message: PlacementCoachingMessage?): DemoStatusTone = when (message) {
    PlacementCoachingMessage.FINDING_PLACEMENT -> DemoStatusTone.Progress
    else -> DemoStatusTone.Guidance
}

private fun coachingIcon(message: PlacementCoachingMessage?): ImageVector? = when (message) {
    PlacementCoachingMessage.MOVE_SLOWLY -> Icons.Rounded.ScreenRotationAlt
    PlacementCoachingMessage.TRACKING_PAUSED,
    PlacementCoachingMessage.TRACKING_PAUSED_LOW_LIGHT -> Icons.Rounded.PauseCircleOutline

    PlacementCoachingMessage.GESTURE_HINT,
    PlacementCoachingMessage.KEEP_ON_SURFACE -> Icons.Rounded.OpenWith

    PlacementCoachingMessage.FINDING_PLACEMENT, null -> null
}

/**
 * The §2.2 decision card: a title, an optional detail line, a filled primary action and an
 * optional secondary one, on the AR scrim like every other line the screen shows. Built
 * from the same `DESIGN.md` tokens as the coaching pill (`ar-scrim`, `radius-lg`,
 * `over-media-edge`, `dock-item` touch targets), with the primary action filled in the
 * theme's `primary` role.
 *
 * The card keeps its own side margin ([edgeMargin], `space-md`), like every AR Overlay Card
 * (`CardShell`): most callers put it in the scaffold's `bottomOverlay` band, which spans the
 * whole scene, and a card without a margin of its own went edge to edge there — Wall mode,
 * the room dollhouse, the pool, the Cloud Anchors and comparison screens (#4531). The Place
 * coach stack already pads its children by the same `space-md` and passes `0.dp`, so the
 * card sits at one distance from the screen edge wherever it is shown.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlacementActionCard(
    card: PlacementCard?,
    onViewIn3D: (() -> Unit)?,
    onKeepScanning: () -> Unit,
    onScanAgain: () -> Unit,
    onRestartSession: (() -> Unit)?,
    surface: PlacementSurface = PlacementSurface.SURFACE,
    edgeMargin: Dp = SceneViewTokens.Space.md,
    modifier: Modifier = Modifier,
) {
    // Latch the last card for the length of the exit animation, as the pill does.
    var lastCard by remember { mutableStateOf(PlacementCard.NO_SURFACE) }
    if (card != null) lastCard = card

    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val scrim = if (dark) SceneViewTokens.ArOverlay.scrimDark else SceneViewTokens.ArOverlay.scrimLight
    val shape = RoundedCornerShape(SceneViewTokens.Radius.lg)
    val buttonShape = RoundedCornerShape(SceneViewTokens.Radius.md)

    AnimatedVisibility(
        visible = card != null,
        modifier = modifier,
        enter = fadeIn(
            tween(SceneViewTokens.Duration.mediumMillis, easing = SceneViewTokens.Ease.expressive)
        ) + slideInVertically(
            tween(SceneViewTokens.Duration.mediumMillis, easing = SceneViewTokens.Ease.expressive),
            initialOffsetY = { it / 3 },
        ),
        exit = fadeOut(
            tween(SceneViewTokens.Duration.shortMillis, easing = SceneViewTokens.Ease.expressive)
        ) + slideOutVertically(
            tween(SceneViewTokens.Duration.shortMillis, easing = SceneViewTokens.Ease.expressive),
            targetOffsetY = { it / 3 },
        ),
    ) {
        val title: String
        val detail: String?
        val primary: String?
        val onPrimary: (() -> Unit)?
        val secondary: String?
        val onSecondary: (() -> Unit)?
        when (lastCard) {
            PlacementCard.NO_SURFACE -> {
                title = stringResource(R.string.ar_place_no_surface_title)
                detail = if (surface == PlacementSurface.WALL) {
                    stringResource(R.string.ar_place_no_surface_detail_wall)
                } else {
                    stringResource(R.string.ar_place_no_surface_detail)
                }
                primary = stringResource(R.string.ar_place_view_in_3d)
                onPrimary = onViewIn3D
                secondary = stringResource(R.string.ar_place_keep_scanning)
                onSecondary = onKeepScanning
            }

            PlacementCard.STILL_LOOKING_FOR_FLOOR -> {
                title = stringResource(R.string.ar_place_handoff_no_floor_title)
                detail = stringResource(R.string.ar_place_handoff_no_floor_detail)
                primary = stringResource(R.string.ar_place_handoff_keep_scanning)
                onPrimary = onKeepScanning
                secondary = stringResource(R.string.ar_place_handoff_view_in_3d)
                onSecondary = onViewIn3D
            }

            PlacementCard.RECOVERY_FAILED -> {
                title = stringResource(R.string.ar_place_recovery_failed_title)
                detail = null
                primary = stringResource(R.string.ar_place_scan_again)
                onPrimary = onScanAgain
                secondary = null
                onSecondary = null
            }

            PlacementCard.CAMERA_ERROR -> {
                title = stringResource(R.string.ar_place_camera_error_title)
                detail = null
                primary = stringResource(R.string.ar_place_try_again)
                onPrimary = onRestartSession
                secondary = null
                onSecondary = null
            }

            // No action: restarting the session, or the app, does not bring a gyroscope back.
            PlacementCard.MOTION_SENSOR_SILENT -> {
                title = stringResource(R.string.ar_place_motion_sensor_title)
                detail = stringResource(R.string.ar_place_motion_sensor_detail)
                primary = null
                onPrimary = null
                secondary = null
                onSecondary = null
            }
        }
        val hasSecondary = secondary != null && onSecondary != null
        val hasPrimary = primary != null && onPrimary != null

        Column(
            modifier = Modifier
                .padding(top = SceneViewTokens.Space.sm)
                .padding(horizontal = edgeMargin)
                .testTag(PlacementTestTags.PLACEMENT_CARD)
                .widthIn(max = SceneViewTokens.ArOverlay.maxWidth)
                .fillMaxWidth()
                .shadow(elevation = SceneViewTokens.Elevation.lg, shape = shape, clip = false)
                .background(color = scrim, shape = shape)
                .overMediaEdge(shape)
                .padding(SceneViewTokens.Space.md),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            // The words give way before the buttons do: in a window too short for the whole
            // card they scroll, and the actions stay on screen and in reach (#4509).
            val textScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .scrollEdgeFade(textScroll)
                    .verticalScroll(textScroll),
                verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = SceneViewTokens.ArOverlay.onScrim,
                )
                if (detail != null) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SceneViewTokens.ArOverlay.onScrimMuted,
                    )
                }
            }
            // A FlowRow: at a large font size, or in the corner of a sideways phone, the two
            // buttons no longer fit one line, and a Row would squeeze the second one's label.
            if (hasPrimary || hasSecondary) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = SceneViewTokens.Space.sm),
                    horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
                ) {
                    if (secondary != null && onSecondary != null && !hasPrimary) {
                        // The card's only way forward (Quick place has no 3D fallback): a bare
                        // text label read as a caption on the scrim, not as the button it is.
                        Button(
                            onClick = onSecondary,
                            shape = buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .heightIn(min = SceneViewTokens.Layout.touchTarget)
                                .testTag(PlacementTestTags.PLACEMENT_CARD_SECONDARY),
                        ) {
                            Text(secondary, style = MaterialTheme.typography.labelLarge)
                        }
                    } else if (secondary != null && onSecondary != null) {
                        TextButton(
                            onClick = onSecondary,
                            shape = buttonShape,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = SceneViewTokens.ArOverlay.onScrim,
                            ),
                            modifier = Modifier
                                .heightIn(min = SceneViewTokens.Layout.touchTarget)
                                .testTag(PlacementTestTags.PLACEMENT_CARD_SECONDARY),
                        ) {
                            Text(secondary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (primary != null && onPrimary != null) {
                        Button(
                            onClick = onPrimary,
                            shape = buttonShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            modifier = Modifier
                                .heightIn(min = SceneViewTokens.Layout.touchTarget)
                                .testTag(PlacementTestTags.PLACEMENT_CARD_PRIMARY),
                        ) {
                            Text(primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dissolves the edge of a scrolling column that has more beyond it: words cut by a hard edge
 * read as the end of the message, words that fade read as "there is more" (#4522 — the card of
 * a phone held sideways at the largest text). Draws nothing extra while everything fits.
 */
private fun Modifier.scrollEdgeFade(scroll: ScrollState): Modifier = this
    .graphicsLayer {
        val scrollable = scroll.canScrollBackward || scroll.canScrollForward
        compositingStrategy = if (scrollable) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        // A mask, not a colour: only its alpha reaches the screen.
        val fade = SceneViewTokens.Space.md.toPx().coerceAtMost(size.height / 3)
        if (scroll.canScrollBackward) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = fade),
                blendMode = BlendMode.DstIn,
            )
        }
        if (scroll.canScrollForward) {
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Black, Color.Transparent),
                    startY = size.height - fade,
                    endY = size.height,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * The live pinch read-out: the placed model's size as a percentage of its real-world
 * size — "Actual size" when that size was measured, "Preview size" when it is an estimate
 * (§2.3), so the number never claims more than the asset knows.
 *
 * Hidden whenever [percent] is `null` — a live pinch, or the short post-pinch window
 * [TapToPlaceStatusOverlays] keeps it up for. Tappable to reset to 100 % ([onReset]) for as
 * long as it is showing and not already there (#3830) — mirrors AR Quick Look's persistent
 * "100 %" affordance rather than only ever reading the number back.
 */
@Composable
private fun PlacementScaleReadout(
    percent: Int?,
    isRealWorldSize: Boolean,
    label: ScaleLabelMode,
    heightMeters: Float?,
    onReset: () -> Unit,
) {
    // Latch the last value for the length of the exit fade, or the pill blanks its own
    // content on the frame the fade starts (same reason DemoStatusBanner latches).
    var lastPercent by remember { mutableStateOf(100) }
    var lastWasRealWorldSize by remember { mutableStateOf(true) }
    var lastHeightMeters by remember { mutableStateOf<Float?>(null) }
    if (percent != null) {
        lastPercent = percent
        lastWasRealWorldSize = isRealWorldSize
        lastHeightMeters = heightMeters
    }

    AnimatedVisibility(
        visible = percent != null,
        enter = fadeIn(tween(SceneViewTokens.Duration.shortMillis)),
        exit = fadeOut(tween(SceneViewTokens.Duration.shortMillis)),
    ) {
        Surface(
            modifier = Modifier
                .padding(top = SceneViewTokens.Space.sm)
                .testTag(PlacementTestTags.SCALE_READOUT)
                // Already at real-world size ⇒ nothing left to reset ⇒ no tap target, so
                // TalkBack never offers an action that would be a no-op.
                .then(
                    if (!lastWasRealWorldSize) {
                        Modifier.clickable(
                            onClickLabel = stringResource(R.string.ar_scale_reset_action),
                            onClick = onReset,
                        )
                    } else {
                        Modifier
                    },
                ),
            color = SceneViewTokens.ArOverlay.scrimDark,
            contentColor = SceneViewTokens.ArOverlay.onScrim,
            shape = RoundedCornerShape(50),
        ) {
            Text(
                text = when (label) {
                    // Only a real-size model's metres mean anything physical; a preview's
                    // would just be the preview's own size.
                    ScaleLabelMode.ACTUAL -> lastHeightMeters?.let { height ->
                        stringResource(R.string.ar_scale_actual_size_height, lastPercent, formatMeasureLength(height, LocalLocale.current.platformLocale))
                    } ?: stringResource(R.string.ar_scale_actual_size_percent, lastPercent)

                    ScaleLabelMode.PREVIEW ->
                        stringResource(R.string.ar_scale_preview_size, lastPercent)
                },
                modifier = Modifier.padding(
                    horizontal = SceneViewTokens.Space.md,
                    vertical = SceneViewTokens.Space.sm,
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
