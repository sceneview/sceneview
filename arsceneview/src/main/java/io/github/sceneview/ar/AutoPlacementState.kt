package io.github.sceneview.ar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sceneview.haptic.ARHapticEvent
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

import kotlin.math.abs
import kotlin.math.sqrt

/** Observable automatic-placement phases shared with the Apple placement controller. */
enum class PlacementPhase {
    /**
     * No *tracked* camera frame yet. Frames that arrive before tracking starts keep the
     * session here — they are the normal start-up, not a tracking loss. See
     * [AutoPlacementState.hasCameraFrame] for "has any frame arrived at all".
     */
    INITIALIZING,

    /** Camera tracking, request pending, searching for a usable surface. */
    SCANNING,

    /** [AutoPlacementState.NO_SURFACE_TIMEOUT_MS] of scanning without a surface. */
    NO_SURFACE,

    /** The object is anchored and its anchor is tracking, or was just placed and paused a moment ago. */
    PLACED,

    /** A surface-constrained gesture is active. */
    ADJUSTING,

    /** The camera is not tracking (or a QA failure is forced). */
    TRACKING_LOST,

    /** Camera back, but the placement's anchor has not re-tracked yet. */
    RECOVERING,

    /** [AutoPlacementState.RECOVERY_TIMEOUT_MS] of recovering — offer *Scan again*. */
    RECOVERY_FAILED,

    /**
     * No camera frame: none came before the start-up deadline, or ARCore reported that the
     * session failed. The next frame ends it.
     */
    CAMERA_ERROR,
}

/**
 * The generations an asynchronous asset result was issued under. A result is only allowed
 * to populate the scene when both still match the controller's current ones — see
 * [AutoPlacementState.acceptsAsset].
 */
data class AssetTicket(val session: Int, val selection: Int)

/** What the session must do after one frame has been fed to the controller. */
enum class FrameEffect {
    NONE,

    /** Create the anchor on the surface that was offered, and tick `medium()`. */
    PLACE,

    /** Tracking was just lost — `warning()` once, never per frame. */
    TRACKING_LOST,
}

/**
 * One frame's worth of facts, already reduced to booleans by the session layer.
 *
 * @param nowMillis monotonic clock.
 * @param tracking `frame.camera.trackingState == TRACKING` and no forced failure.
 * @param surfaceAvailable a usable surface was found this frame (only evaluated by the
 *   session when [AutoPlacementState.wantsSurface] is true, so the hit test is not run
 *   at 60 Hz for nothing).
 * @param anchorTracking the placement's anchor tracking state, `null` when nothing is placed.
 */
data class FrameInput(
    val nowMillis: Long,
    val tracking: Boolean,
    val surfaceAvailable: Boolean,
    val anchorTracking: Boolean? = null,
)

internal enum class PlacementSource { SURFACE, ESTIMATED }

internal enum class PlacementAttempt { UNAVAILABLE, FAILED, SETTLED, APPROXIMATE }

/** One user request, served on a tracked frame and retried with progressively longer waits. */
internal class RecenterRequest(
    private val surface: PlacementSurface,
    private val onFailure: () -> Unit,
) {
    private var cameraTracking = false
    private var expiresAt: Long? = null
    // Attempts at 0, 100, 300, 700 and 1500 ms fit within the request lifetime.
    private val retry = AnchorRetryPolicy(limit = 5)

    /** Losing camera tracking cancels a queued move without failure feedback. */
    fun onCameraTracking(tracking: Boolean) {
        cameraTracking = tracking
        if (!tracking) cancel()
    }

    fun request(now: Long): Boolean {
        if (surface == PlacementSurface.WALL || !cameraTracking) return false
        retry.reset()
        expiresAt = now + 2_000L
        return true
    }

    fun onFrame(now: Long, ready: Boolean, relocate: () -> Boolean) {
        val deadline = expiresAt ?: return
        if (now >= deadline) return fail()
        if (!ready || !retry.isDue(now)) return
        if (relocate()) {
            cancel()
        } else {
            retry.failed(now)
            if (retry.isExhausted) fail()
        }
    }

    private fun fail() {
        cancel()
        onFailure()
    }

    fun cancel() {
        expiresAt = null
    }
}

/**
 * State for [AutoPlacementScene]. Only `result.planeOrNull != null` on the current
 * [AutoPlacementResult] confirms a measured plane. A settled estimate may still use a guess.
 */
class AutoPlacementState {

    /**
     * Tracked search time before trying the estimated floor, in milliseconds (600 by default).
     * Set to `null` to wait for a detected surface. Wall placement always waits for a wall.
     */
    var estimatedFallbackMillis: Long? by mutableStateOf(PlacementFeel.ESTIMATED_FALLBACK_MS)

    /** The placement uses the estimated floor, including after refinement onto a world anchor. */
    var isEstimated: Boolean by mutableStateOf(false)
        private set

    /**
     * The placement has a surface, a refined point or a stable estimate. After five seconds of
     * active refinement without a match, it keeps its estimated height and [isEstimated] stays true.
     */
    var isSettled: Boolean by mutableStateOf(false)
        private set

    internal fun onPlacementAnchor(source: PlacementSource, settled: Boolean) {
        isEstimated = source == PlacementSource.ESTIMATED
        isSettled = settled
        recoveringSince = null
    }

    /** Current multiplier of the selected preview/authored base size. */
    var scaleFactor: Float by mutableStateOf(1f)
        internal set

    /**
     * The placed [AutoPlacementModel]'s dimensions at 100 %, in metres — width (X), height (Y)
     * and depth (Z) of its axis-aligned box after its `assetRotation`, as it stands on a floor.
     *
     * With [PlacementSize.RealWorld] the box is built from the asset's authored dimensions.
     * [PlacementSize.FitInto] fits the longest authored axis *before* `assetRotation`, so the
     * largest value here is the requested size only when the rotation is a multiple of 90°: a
     * 1 m cube at `FitInto(1f)` turned 45° about Y reports about 1.41 × 1 × 1.41 m.
     *
     * `null` while no model is composed, for an asset with an empty bounding box, and during
     * the model's first composition: it is published from an effect, so it arrives one frame
     * after the model.
     *
     * To let the user pick a size — "make it 2 m tall" — scale relative to it:
     *
     * ```kotlin
     * state.baseSize?.let { state.scaleTo(2f / it.y) }
     * ```
     *
     * [scaleTo] clamps to [scaleRange] (25–400 % by default) and does nothing while
     * [allowsScaling] is `false`: a 0.3 m preview asked to stand 2 m tall needs ×6.7 and stops
     * at 1.2 m. Widen [scaleRange] first (`0.25f..16f`, say) when the target may lie outside it.
     */
    var baseSize: Size? by mutableStateOf(null)
        private set

    /**
     * The placed model's current dimensions in metres: [baseSize] times [scaleFactor], so it
     * follows the pinch, [scaleTo] and the double-tap. `null` while no model is composed.
     */
    val placedSize: Size?
        get() = baseSize?.let { it * scaleFactor }

    /**
     * The model was placed at its authored size ([PlacementSize.RealWorld], or the default when
     * the 10 m rule does not apply) and is shown at exactly 100 % — what the user sees is the
     * object's true size.
     */
    val isAtRealWorldSize: Boolean
        get() = baseSize != null && baseIsRealWorld && scaleFactor == 1f

    private var baseIsRealWorld: Boolean by mutableStateOf(false)
    private var baseSizeOwner: Any? = null

    /** Called by [AutoPlacementModel] once its model exists; [owner] identifies the writer. */
    internal fun publishBaseSize(owner: Any, size: Size?, realWorld: Boolean) {
        baseSizeOwner = owner
        baseIsRealWorld = realWorld
        baseSize = size
    }

    /** Clears [baseSize] unless another model has published since [owner] did. */
    internal fun clearBaseSize(owner: Any) {
        if (baseSizeOwner !== owner) return
        baseSizeOwner = null
        baseIsRealWorld = false
        baseSize = null
    }

    internal var moveAction: ((Float, Float) -> Boolean)? = null
    internal var recenterAction: (() -> Boolean)? = null
    internal var rotateAction: ((Float) -> Unit)? = null
    internal var scaleAction: ((Float) -> Unit)? = null
    internal var scaleToggleAction: (() -> Unit)? = null

    /**
     * Draw the selection ring — a thin white footprint ring on the surface around the placed
     * [AutoPlacementModel] — while the object is being adjusted. On by
     * default; set `false` to draw your own selection chrome from [isSelected].
     */
    var showsSelectionRing: Boolean by mutableStateOf(true)

    /**
     * Draw a soft contact shadow under a placed [AutoPlacementModel], or an [AutoPlacementNode]
     * given a `size`, when it stands on a floor or a table, so it reads as resting on the surface
     * whatever the estimated light. The lowest opaque and masked surfaces of a static model shape
     * it, darker under its feet; a model with an animation, a skin or a morph target, and any
     * failed capture, get a rounded rectangle on their bounds. It follows the object past the edge
     * of the detected surface. On by default; set `false` to draw your own shadow, or when
     * `groundShadows` alone should ground the object. Never drawn for a wall placement.
     */
    var showsContactShadow: Boolean by mutableStateOf(true)

    /**
     * Hide the placed object while [isCameraTooClose] is `true`, so that its back faces never fill
     * the screen. Set it to `true` for an object that fills its box, such as a washing machine or
     * a wardrobe. Off by default: the test is made on the bounding box, not on the surface, so a
     * phone held above the seat of a sofa or a chair is inside the box and would hide it.
     * An object being dragged never hides.
     */
    var hidesWhenTooClose: Boolean by mutableStateOf(false)

    /**
     * Draw the detected surfaces while the object looks for one and while it moves, then fade them
     * once it stands still (#5209): the rule [guide] describes. On by default; set `false` for a
     * scene that should never show the surfaces. On surfaces without a session callback, the first
     * marks also turn implicit depth on until the session closes: fading them, or turning this
     * off later, leaves the depth mode unchanged.
     */
    var showsPlaneGuide: Boolean by mutableStateOf(true)

    /**
     * What the placement shows right now: the surfaces, the footprint ring, and whether dimension
     * marks should be drawn. [AutoPlacementScene] keeps it current; read [PlacementGuide.dimensions]
     * to show marks of your own at the same moments.
     */
    var guide: PlacementGuide by mutableStateOf(PlacementGuide.Nothing)
        internal set

    /**
     * Keep [PlacementGuide.dimensions] on for as long as the object is placed, instead of only
     * after it lands and while it is selected or moved (#5209). For an app whose answer is the
     * size itself, such as a furniture fit; off by default.
     */
    var alwaysShowsDimensions: Boolean by mutableStateOf(false)

    /**
     * Let the user resize the placed object with a pinch, [scaleTo] or the double-tap.
     *
     * Set `false` for anything that must stay at real size (furniture, a pool, a shed): the
     * pinch, [scaleTo] and the double-tap stop resizing it, move and rotate keep working, and
     * an object already resized animates back to 100 %. Same meaning as Quick Look's
     * `allowsContentScaling = false`, Scene Viewer's `resizable=false` and model-viewer's
     * `ar-scale="fixed"`.
     *
     * ```kotlin
     * val state = remember { AutoPlacementState().apply { allowsScaling = false } }
     * ```
     */
    var allowsScaling: Boolean by mutableStateOf(true)

    /**
     * Let a floor placement leave the detected plane polygon while it is dragged. Off by
     * default: until ARCore sees the real floor, its lowest upward-facing plane may be a low
     * table, and extending that plane would leave the object floating past the table edge.
     *
     * Enable this only when the host's placement policy knows the support is a floor. Moving
     * between detected polygons remains available either way.
     */
    var allowsOffPolygonFloorDrag: Boolean by mutableStateOf(false)

    /** Gesture-driven haptic events (snap, limit, invalid move); set by [ARHapticFeedback]. */
    internal var gestureHapticSink: ((ARHapticEvent) -> Unit)? = null
    private val canManipulate: Boolean
        get() = isSelected && (phase == PlacementPhase.PLACED || phase == PlacementPhase.ADJUSTING)

    /** Accessibility alternative: metres along the surface's right and up (wall) / forward axes. */
    fun moveBy(x: Float, y: Float): Boolean = canManipulate && x.isFinite() && y.isFinite() &&
        moveAction?.invoke(x, y) == true

    /**
     * Requests a new spot in front of the camera on a tracked floor or, if necessary, on the
     * estimated floor. Once a placement confirms the floor, Recenter keeps that height
     * until the object moves more than 2 cm away from it or the placement is reset.
     * Returns `true` when queued for a frame. Returns `false` for a wall, without
     * a placement, or while tracking is unavailable. Losing camera tracking cancels a queued
     * move silently. Otherwise the request expires after two seconds.
     * If it expires or runs out of retries, [ARHapticFeedback] signals [ARHapticEvent.InvalidMove].
     */
    fun recenter(): Boolean = hasPlacement &&
        (phase == PlacementPhase.PLACED || phase == PlacementPhase.ADJUSTING) &&
        recenterAction?.invoke() == true

    /** Accessibility alternative: degrees about the surface normal, preserving contact. */
    fun rotateBy(degrees: Float) {
        if (canManipulate && degrees.isFinite()) rotateAction?.invoke(degrees)
    }

    /**
     * How far the pinch, [scaleTo] and the double-tap may resize the placed object, as a
     * multiplier of its base size: 25–400 % by default, Scene Viewer's range.
     *
     * Widen it when the base size is not the only sensible one — a 1:16 miniature that the
     * user may pinch all the way up to real size takes `0.25f..16f`. The 100 % detent stays
     * at the base size. An empty or non-positive range is ignored. Changing it does not resize
     * an object already placed: [scaleFactor] keeps its value, even outside the new range,
     * until the next pinch, [scaleTo] or double-tap brings it back inside.
     *
     * ```kotlin
     * val state = remember { AutoPlacementState().apply { scaleRange = 0.25f..16f } }
     * ```
     */
    var scaleRange: ClosedFloatingPointRange<Float> by mutableStateOf(ScaleSnap.RANGE)

    /** [scaleRange], or the default one when it is unusable. */
    internal val usableScaleRange: ClosedFloatingPointRange<Float>
        get() = scaleRange.takeIf {
            it.start > 0f && it.start.isFinite() && it.endInclusive.isFinite() && it.start <= it.endInclusive
        } ?: ScaleSnap.RANGE

    /**
     * Accessibility alternative: uniform base-size multiplier, clamped to [scaleRange]
     * (25–400 % by default) without notice — a factor outside it lands on the nearest bound.
     * Ignored while [allowsScaling] is `false`.
     */
    fun scaleTo(factor: Float) {
        if (allowsScaling && canManipulate && factor.isFinite()) {
            val range = usableScaleRange
            scaleAction?.invoke(factor.coerceIn(range.start, range.endInclusive))
        }
    }

    /**
     * A double tap anywhere in [AutoPlacementScene] selects the placed object and returns it to
     * 100 % if it was resized — or, already at 100 %, back to the size the user had pinched
     * it to before (a toggle, not a one-way reset). Never resized, it plays the 100 %
     * rebound so the tap is acknowledged. While [allowsScaling] is `false` it only selects.
     */
    fun toggleBaseScale() {
        if (!hasPlacement || (phase != PlacementPhase.PLACED && phase != PlacementPhase.ADJUSTING)) return
        isSelected = true
        isSelectionShown = true
        if (allowsScaling) scaleToggleAction?.invoke()
    }

    var phase: PlacementPhase by mutableStateOf(PlacementPhase.INITIALIZING)
        private set

    /** Bumped by [dismiss]; part of every [AssetTicket]. */
    var sessionGeneration: Int = 0
        private set

    /** Bumped by [selectModel]; part of every [AssetTicket]. */
    var selectionGeneration: Int = 0
        private set

    /** A placement request is pending and has not been consumed. */
    var placementRequested: Boolean = false
        private set

    /** An anchor exists for this session (it may be paused — see [PlacementPhase.RECOVERING]). */
    var hasPlacement: Boolean by mutableStateOf(false)
        private set

    /** Total anchors ever created by this controller — the number the tests count. */
    var placementsCreated: Int by mutableIntStateOf(0)
        private set

    /** Gestures that ended back in [PlacementPhase.PLACED]; the guide's clock dates them (#5209). */
    internal var adjustmentsEnded: Int by mutableIntStateOf(0)
        private set

    /**
     * The object was selected by the user — a tap, a gesture, the double-tap — rather than by
     * [place], which selects it so it can be dragged at once. User selection keeps dimensions
     * visible. The ring follows adjustment independently (#5209).
     */
    internal var isSelectionShown: Boolean by mutableStateOf(false)
        private set

    /** `nowMillis` of the last [FrameEffect.PLACE], `0` when nothing was placed. */
    var placedAtMillis: Long = 0L
        private set

    /**
     * At least one camera frame reached [onFrame] this session, tracking or not. The init
     * scrim keys on this rather than on [PlacementPhase.INITIALIZING], which also covers
     * the first untracked frames of a normal start.
     */
    var hasCameraFrame: Boolean by mutableStateOf(false)
        private set

    /**
     * The floor's height in ARCore world space (metres): the lowest tracked upward-facing
     * plane, `null` before one is tracked; a floor that stops tracking for a while keeps its last
     * height. [AutoPlacementScene] keeps it up to date. An object
     * placed on a table that should stand on the floor instead — a scanned room at its real
     * size — drops by `floorHeight - placement.pose.ty()`.
     *
     * It moves only when the floor does by [FLOOR_STEP_M] or more, so the plane's frame-to-frame
     * jitter does not recompose whoever reads it.
     */
    var floorHeight: Float? by mutableStateOf(null)
        private set

    /** The current frame's lowest plausible floor, before smoothing or retaining lost planes. */
    internal var trackedFloorHeight: Float? = null
        private set

    /** Only a committed placement can confirm a floor. A new anchor must not shift this reference. */
    internal var confirmedFloorHeight: Float? = null
        private set

    internal fun onSupport(height: Float, onUpwardPlane: Boolean) {
        val confirmed = confirmedFloorHeight
        if (confirmed != null && PlacementMath.matchesFloor(height, confirmed)) return
        val tracked = trackedFloorHeight
        confirmedFloorHeight = if (onUpwardPlane && tracked != null && PlacementMath.matchesFloor(height, tracked)) {
            height
        } else null
    }

    /** The floor [AutoPlacementScene] tracks this frame ([floorHeight]); `null` while there is none. */
    internal fun onFloor(height: Float?, cameraY: Float? = null) {
        trackedFloorHeight = height?.takeIf { cameraY != null && cameraY - it >= FLOOR_BELOW_CAMERA_M }
        if (height == null) return
        val current = floorHeight
        if (current == null || abs(height - current) >= FLOOR_STEP_M) floorHeight = height
    }

    /**
     * The camera's height in ARCore world space (metres), `null` before the camera tracks. With
     * [floorHeight] it tells a placement on the floor (the camera a standing person's height
     * above it) from one on a table. [AutoPlacementScene] keeps it up to date, in
     * [CAMERA_STEP_M] steps so walking around does not recompose whoever reads it every frame.
     */
    var cameraHeight: Float? by mutableStateOf(null)
        private set

    /** Called with the camera's position on every tracked frame, by `PlacementProbe`. */
    internal var contentProbe: ((camera: Position) -> Unit)? = null

    /** The placed content draws nothing yet: its model is still loading. */
    internal var isContentPending: Boolean by mutableStateOf(false)

    /**
     * `true` once the phone is closer than 15 cm to the placed object's bounding box, or inside it
     * (30 % of the longest side for a small object), until it is twice as far, whatever
     * [hidesWhenTooClose] says. The box of a sofa includes the air above its seat. Always `false`
     * for an object a person fits in, such as a car or a room, even with the phone in it, and for
     * content without a `size`.
     */
    var isCameraTooClose: Boolean by mutableStateOf(false)
        internal set

    /** The tracked camera's position this frame ([cameraHeight]); `null` while it does not track. */
    internal fun onCamera(position: Position?) {
        val height = position?.y
        if (height == null || !height.isFinite()) return
        contentProbe?.invoke(position)
        val current = cameraHeight
        if (current == null || abs(height - current) >= CAMERA_STEP_M) cameraHeight = height
    }

    private var searchStartedAt: Long? = null
    private var trackedSearchStartedAt: Long? = null
    private val surfaceRetry = AnchorRetryPolicy()
    private val estimatedRetry = AnchorRetryPolicy()
    private var recoveringSince: Long? = null
    private var phaseBeforeLoss: PlacementPhase = PlacementPhase.SCANNING
    private var dismissed = false

    /** The scene releases its placement immediately, including while AR frames are paused. */
    internal var releasePlacement: (() -> Unit)? = null

    /** The placed object's gesture node: a drag, twist or pinch begun on empty space edits it. */
    internal var editTarget: io.github.sceneview.node.Node? = null

    /** Gesture permission is revoked immediately on tracking loss. */
    var isSelected: Boolean by mutableStateOf(false)
        private set

    fun selectPlacement() {
        if (hasPlacement) {
            isSelected = true
            isSelectionShown = true
        }
    }
    fun deselectPlacement() {
        isSelected = false
        isSelectionShown = false
    }

    private var adjustmentCount = 0

    var isAdjusting: Boolean = false
        private set

    fun beginAdjustment(): Boolean {
        if (phase != PlacementPhase.PLACED && phase != PlacementPhase.ADJUSTING) return false
        isSelected = true
        isSelectionShown = true
        adjustmentCount++
        isAdjusting = true
        phase = PlacementPhase.ADJUSTING
        return true
    }

    fun endAdjustment() {
        adjustmentCount = (adjustmentCount - 1).coerceAtLeast(0)
        isAdjusting = adjustmentCount > 0
        if (!isAdjusting && phase == PlacementPhase.ADJUSTING) {
            phase = PlacementPhase.PLACED
            adjustmentsEnded++
        }
    }

    /** Whether the session should bother running the surface search this frame. */
    val wantsSurface: Boolean
        get() = placementRequested && !hasPlacement && !dismissed

    val ticket: AssetTicket
        get() = AssetTicket(sessionGeneration, selectionGeneration)

    /** Ask for one placement. Idempotent while a request is already pending. */
    fun requestPlacement() {
        if (dismissed || hasPlacement) return
        placementRequested = true
    }

    /**
     * The user picked another model — every in-flight asset result is now stale. Also the
     * way back into a [dismiss]ed controller: the host keeps one state across chooser ↔
     * camera round trips, so leaving the camera must not brick the next entry. A ticket
     * minted before the dismissal still carries the old session generation and stays
     * refused.
     */
    fun selectModel(): AssetTicket {
        dismissed = false
        selectionGeneration++
        return ticket
    }

    /**
     * The selection now points at an asset that has not arrived yet (a streamed row still
     * downloading). Nothing may be placed until it lands: the pending request is withdrawn
     * so a surface found in the meantime does not stand the *previous* model in the room
     * under the new row's name. A standing placement is untouched — the swap happens when
     * the asset lands (§2.2).
     */
    fun withdrawRequest() {
        if (hasPlacement) return
        placementRequested = false
        searchStartedAt = null
        restartTrackedSearch()
        if (phase == PlacementPhase.NO_SURFACE) phase = PlacementPhase.SCANNING
    }

    /**
     * Gate for an asynchronous asset result. A result can only land when it was issued for
     * the current session **and** the current selection, and the session is still alive.
     */
    fun acceptsAsset(ticket: AssetTicket): Boolean =
        !dismissed && ticket == this.ticket

    /**
     * The scene shows again with this state, which [dismiss] closed when the scene last left: a
     * state kept above `if (showAr)`, in a ViewModel, or across `key(model) { … }`. Frames are
     * acted on again. What was issued before the dismiss stays refused: its generation is over.
     * So is a failure the previous session reported after the scene left.
     */
    internal fun reopen() {
        if (!dismissed) return
        dismissed = false
        phase = PlacementPhase.INITIALIZING
    }

    /**
     * Leave the camera: nothing issued before this may ever populate the scene again, and
     * no frame is acted on until the next [selectModel] opens a new session generation.
     */
    fun dismiss() {
        releasePlacement?.invoke()
        adjustmentCount = 0
        isAdjusting = false
        isSelected = false
        isSelectionShown = false
        scaleFactor = 1f
        cameraHeight = null
        moveAction = null
        rotateAction = null
        scaleAction = null
        scaleToggleAction = null
        dismissed = true
        sessionGeneration++
        placementRequested = false
        hasPlacement = false
        confirmedFloorHeight = null
        trackedFloorHeight = null
        onPlacementAnchor(PlacementSource.SURFACE, settled = false)
        placedAtMillis = 0L
        searchStartedAt = null
        restartTrackedSearch()
        phaseBeforeLoss = PlacementPhase.SCANNING
        hasCameraFrame = false
        phase = PlacementPhase.INITIALIZING
    }

    /**
     * *Reset placement* / *Scan again*: the anchor goes, the asset stays, the search restarts.
     * [AutoPlacementScene] releases its anchor and content; custom adapters own their anchors.
     */
    fun resetPlacement(nowMillis: Long) {
        if (dismissed) return
        releasePlacement?.invoke()
        adjustmentCount = 0
        isAdjusting = false
        isSelected = false
        isSelectionShown = false
        scaleFactor = 1f
        hasPlacement = false
        confirmedFloorHeight = null
        trackedFloorHeight = null
        onPlacementAnchor(PlacementSource.SURFACE, settled = false)
        placementRequested = true
        searchStartedAt = nowMillis
        restartTrackedSearch()
        placedAtMillis = 0L
        if (phase != PlacementPhase.INITIALIZING && phase != PlacementPhase.TRACKING_LOST) {
            phase = PlacementPhase.SCANNING
        }
        phaseBeforeLoss = PlacementPhase.SCANNING
    }

    /** *Keep scanning* on the no-surface card: a fresh 10 s interval, detection never stopped. */
    fun keepScanning(nowMillis: Long) {
        if (phase != PlacementPhase.NO_SURFACE) return
        searchStartedAt = nowMillis
        restartTrackedSearch()
        phase = PlacementPhase.SCANNING
    }

    /**
     * The init scrim gave up and no frame ever came. A no-op once any frame arrived: a
     * session that delivers frames but has not started tracking yet is starting, not broken.
     * The verdict is a deadline, not a fact: the next frame ends it (see [onFrame]).
     */
    fun cameraFailed() {
        if (phase == PlacementPhase.INITIALIZING && !hasCameraFrame) phase = PlacementPhase.CAMERA_ERROR
    }

    /**
     * ARCore reported that the session could not be created, resumed or updated. Frames seen
     * before that prove nothing about the camera now: the next resume must deliver its own.
     * The placement and its anchor stay; the first tracked frame brings the phase back.
     */
    internal fun onSessionFailed() {
        hasCameraFrame = false
        phase = PlacementPhase.CAMERA_ERROR
    }

    /** A new ARCore session has its own first frame and world, even when retry keeps the asset. */
    internal fun onSessionCreated() {
        hasCameraFrame = false
        phase = PlacementPhase.INITIALIZING
        cameraHeight = null
        floorHeight = null
        // The previous session closed with resetPlacement(). Time spent on the retry card
        // must not count towards the new session's surface search.
        searchStartedAt = null
    }

    /** A successful session resume releases a cold-start error without losing the request. */
    fun cameraResumed() {
        if (phase == PlacementPhase.CAMERA_ERROR) phase = PlacementPhase.INITIALIZING
    }

    /**
     * A tap that landed on nothing. Deliberately a no-op that returns [FrameEffect.NONE]:
     * the whole point of this flow is that empty space is not a placement affordance.
     */
    fun onBackgroundTap(): FrameEffect = FrameEffect.NONE

    /** The anchor factory must succeed before the request is consumed. Called on the render thread. */
    fun onFrame(input: FrameInput, commit: () -> Boolean = { true }): FrameEffect =
        onFrame(input, estimatedAvailable = false, anchorPaused = false) {
            // Custom adapters own their anchor creation and can decline a frame for any reason.
            if (commit()) PlacementAttempt.SETTLED else PlacementAttempt.UNAVAILABLE
        }

    internal fun onFrame(
        input: FrameInput,
        estimatedAvailable: Boolean,
        anchorPaused: Boolean,
        anchorPending: Boolean = false,
        commit: (PlacementSource) -> PlacementAttempt,
    ): FrameEffect = when {
        dismissed -> FrameEffect.NONE
        !input.tracking -> {
            onCameraFrame()
            loseTracking()
        }
        else -> {
            onCameraFrame()
            if (phase == PlacementPhase.TRACKING_LOST) phase = phaseBeforeLoss
            when {
                hasPlacement -> followAnchor(input, anchorPaused, anchorPending)
                !placementRequested -> idle()
                else -> tryPlacement(input, estimatedAvailable, commit)
            }
        }
    }

    /** A frame proves the camera runs, even after a start-up deadline called it broken. */
    private fun onCameraFrame() {
        if (!hasCameraFrame) hasCameraFrame = true
        if (phase == PlacementPhase.CAMERA_ERROR) phase = PlacementPhase.INITIALIZING
    }

    private fun loseTracking(): FrameEffect {
        // Untracked frames before the first tracked one are the normal start-up: nothing
        // was lost, so no TRACKING_LOST phase, no warning haptic, no "paused" copy.
        if (phase == PlacementPhase.TRACKING_LOST || phase == PlacementPhase.INITIALIZING) {
            return FrameEffect.NONE
        }
        phaseBeforeLoss = phase
        // The search clock does not run in the dark.
        searchStartedAt = null
        restartTrackedSearch()
        recoveringSince = null
        adjustmentCount = 0
        isAdjusting = false
        phase = PlacementPhase.TRACKING_LOST
        return FrameEffect.TRACKING_LOST
    }

    /** An object stands: mirror its anchor's tracking, never create a second one. */
    private fun followAnchor(input: FrameInput, anchorPaused: Boolean, anchorPending: Boolean): FrameEffect {
        val since = recoveringSince ?: input.nowMillis
        val timedOut = input.nowMillis - since >= RECOVERY_TIMEOUT_MS
        val activePhase = if (isAdjusting) PlacementPhase.ADJUSTING else PlacementPhase.PLACED
        when {
            input.anchorTracking != false -> {
                recoveringSince = null
                phase = activePhase
            }
            phase == PlacementPhase.RECOVERY_FAILED -> Unit
            phase == PlacementPhase.RECOVERING -> {
                recoveringSince = since
                if (timedOut) phase = PlacementPhase.RECOVERY_FAILED
            }
            // The scene is about to replace this anchor: "point back at your object" would be wrong.
            anchorPending -> phase = activePhase
            // Give an unresolved world anchor one pause interval before normal recovery.
            anchorPaused && isEstimated && !isSettled && !timedOut -> {
                recoveringSince = since
                phase = activePhase
            }
            else -> {
                adjustmentCount = 0
                isAdjusting = false
                recoveringSince = input.nowMillis
                phase = PlacementPhase.RECOVERING
            }
        }
        return FrameEffect.NONE
    }

    private fun idle(): FrameEffect {
        if (phase == PlacementPhase.INITIALIZING) phase = PlacementPhase.SCANNING
        return FrameEffect.NONE
    }

    private fun tryPlacement(
        input: FrameInput,
        estimatedAvailable: Boolean,
        commit: (PlacementSource) -> PlacementAttempt,
    ): FrameEffect {
        val now = input.nowMillis
        val started = trackedSearchStartedAt ?: now.also { trackedSearchStartedAt = it }
        val delay = estimatedFallbackMillis
        val source = when {
            input.surfaceAvailable -> PlacementSource.SURFACE
            estimatedAvailable && delay != null && now - started >= delay.coerceAtLeast(0L) ->
                PlacementSource.ESTIMATED
            else -> return search(now)
        }
        val retry = if (source == PlacementSource.SURFACE) surfaceRetry else estimatedRetry
        if (!retry.isDue(now)) return search(now)
        return when (commit(source)) {
            PlacementAttempt.UNAVAILABLE -> {
                if (source == PlacementSource.ESTIMATED) estimatedRetry.unavailable(now)
                search(now)
            }
            PlacementAttempt.FAILED -> {
                retry.failed(now)
                search(now)
            }
            PlacementAttempt.SETTLED -> place(now, source, settled = true)
            PlacementAttempt.APPROXIMATE -> place(now, source, settled = false)
        }
    }

    internal fun restartTrackedSearch() {
        trackedSearchStartedAt = null
        surfaceRetry.reset()
        estimatedRetry.reset()
    }

    private fun place(now: Long, source: PlacementSource, settled: Boolean): FrameEffect {
        placementRequested = false
        hasPlacement = true
        onPlacementAnchor(source, settled)
        isSelected = true
        isSelectionShown = false
        placementsCreated++
        placedAtMillis = now
        searchStartedAt = null
        phase = PlacementPhase.PLACED
        return FrameEffect.PLACE
    }

    private fun search(now: Long): FrameEffect {
        val started = searchStartedAt ?: now.also { searchStartedAt = it }
        if (phase != PlacementPhase.NO_SURFACE) {
            phase = if (now - started >= NO_SURFACE_TIMEOUT_MS) {
                PlacementPhase.NO_SURFACE
            } else {
                PlacementPhase.SCANNING
            }
        }
        return FrameEffect.NONE
    }

    companion object {
        /** How far the floor moves before [floorHeight] follows it: under its frame-to-frame jitter. */
        internal const val FLOOR_STEP_M = 0.01f

        /** How far the camera moves up or down before [cameraHeight] follows it. */
        internal const val CAMERA_STEP_M = 0.05f

        /** Scanning without a usable surface for this long shows the help card (§2.2). */
        const val NO_SURFACE_TIMEOUT_MS = 10_000L

        /** Recovery deadline, also the grace period before recovery for a paused estimate. */
        const val RECOVERY_TIMEOUT_MS = 10_000L
    }
}

// ── Usable surface (plan §2.3) ───────────────────────────────────────────────────────────

/**
 * What "a usable surface" means, as pure predicates the session unpacks ARCore objects into.
 *
 *  - a **tracked, supported plane** — never a ceiling, never
 *    a feature point or a depth guess (walls excepted, see below);
 *  - the pose lies **inside the plane's polygon**;
 *  - between [MIN_DISTANCE_M] and [MAX_DISTANCE_M] from the camera — closer is a hand or a
 *    table edge, farther is a guess the user cannot see the error of;
 *  - **in front of the camera and inside the viewport** (the fallback path only — a ray hit
 *    is inside by construction).
 *
 * Ordering: the ray through the viewport centre first; failing that, the visible plane
 * centres by proximity ([rankFallback]). No dwell: the first frame that has one places.
 *
 * A **wall** is looser, because ARCore grows wall polygons slowly and finds no features at all
 * on a plain painted wall (#4070) — see [wallHit]: a vertical plane hit up to
 * [WALL_POLYGON_TOLERANCE_M] outside its polygon, or a depth hit whose surface normal is
 * horizontal. That is the Android side of ARKit's `.existingPlaneInfinite` / `.estimatedPlane`.
 */
object UsableSurfacePolicy {
    const val MIN_DISTANCE_M = 0.25f
    const val MAX_DISTANCE_M = 3.0f

    /**
     * A depth hit whose surface normal has a world-Y component within ±this is a vertical
     * surface. 0.25 is about 14° off vertical: a wall, a door or a cupboard front, never a
     * floor or a table top.
     */
    internal const val WALL_DEPTH_NORMAL_MAX_Y = 0.25f

    /**
     * How far outside a tracked wall's polygon a hit on that wall still counts, in metres.
     * The polygon only covers the textured patch ARCore has seen so far; the wall goes on.
     */
    internal const val WALL_POLYGON_TOLERANCE_M = 1.0f

    /**
     * The wall acceptance rule, as the facts the session unpacks one ARCore hit into. Returns
     * how the hit holds a wall, or `null` when it does not:
     *
     *  - [WallHitKind.PLANE]: a tracked vertical plane, pose inside its polygon (the only rule
     *    before #4070);
     *  - [WallHitKind.EXTENDED_PLANE]: the same plane, at most [WALL_POLYGON_TOLERANCE_M]
     *    outside its polygon;
     *  - [WallHitKind.DEPTH_POINT]: an ARCore `DepthPoint` (depth API on) whose normal is
     *    horizontal within [WALL_DEPTH_NORMAL_MAX_Y].
     *
     * Every kind needs a tracking trackable within [minDistance]..[maxDistance] of the camera.
     */
    internal fun wallHit(
        isVerticalPlane: Boolean,
        isDepthPoint: Boolean,
        isTrackableTracking: Boolean,
        isPoseInPolygon: Boolean,
        outsidePolygonMeters: Float,
        normalY: Float,
        distanceMeters: Float,
        minDistance: Float = MIN_DISTANCE_M,
        maxDistance: Float = MAX_DISTANCE_M,
    ): WallHitKind? {
        if (!isTrackableTracking || !distanceMeters.isFinite()) return null
        if (distanceMeters < minDistance || distanceMeters > maxDistance) return null
        return when {
            isVerticalPlane && isPoseInPolygon -> WallHitKind.PLANE
            isVerticalPlane && outsidePolygonMeters.isFinite() && outsidePolygonMeters >= 0f &&
                outsidePolygonMeters <= WALL_POLYGON_TOLERANCE_M -> WallHitKind.EXTENDED_PLANE
            isDepthPoint && normalY.isFinite() &&
                kotlin.math.abs(normalY) < WALL_DEPTH_NORMAL_MAX_Y -> WallHitKind.DEPTH_POINT
            else -> null
        }
    }

    fun accept(
        isUpwardHorizontalPlane: Boolean,
        isTrackableTracking: Boolean,
        isPoseInPolygon: Boolean,
        distanceMeters: Float,
    ): Boolean =
        isUpwardHorizontalPlane &&
            isTrackableTracking &&
            isPoseInPolygon &&
            distanceMeters >= MIN_DISTANCE_M &&
            distanceMeters <= MAX_DISTANCE_M

    /** Additive alignment-aware policy; the original horizontal-only overload is unchanged. */
    fun accept(
        surface: PlacementSurface,
        isUpwardHorizontalPlane: Boolean,
        isVerticalPlane: Boolean,
        isTrackableTracking: Boolean,
        isPoseInPolygon: Boolean,
        distanceMeters: Float,
    ): Boolean = accept(
        isUpwardHorizontalPlane = when (surface) {
            PlacementSurface.SURFACE -> isUpwardHorizontalPlane
            PlacementSurface.WALL -> isVerticalPlane
        },
        isTrackableTracking = isTrackableTracking,
        isPoseInPolygon = isPoseInPolygon,
        distanceMeters = distanceMeters,
    )

    /**
     * Orders the fallback candidates — one per visible tracked plane centre — nearest first,
     * dropping anything behind the camera, outside the viewport or outside the distance band.
     */
    fun <T> rankFallback(candidates: List<FallbackCandidate<T>>): List<T> =
        candidates
            .filter { it.ndc != null && it.ndc.isInsideViewport && it.distanceMeters in MIN_DISTANCE_M..MAX_DISTANCE_M }
            .sortedBy { it.ndc!!.x * it.ndc.x + it.ndc.y * it.ndc.y }
            .map { it.payload }
}

/**
 * How a candidate holds a wall, most trusted first — the order the centre ray's hits are
 * ranked in. [FLOOR_SEAM] is not a ray hit on the wall: the ray met the tracked floor where it
 * ends against the wall, and the wall is inferred from there ([seamWallCandidate]).
 */
internal enum class WallHitKind { PLANE, EXTENDED_PLANE, DEPTH_POINT, FLOOR_SEAM }

/** A plane centre projected for [UsableSurfacePolicy.rankFallback]. `ndc == null` ⇒ behind the camera. */
data class FallbackCandidate<T>(
    val payload: T,
    val distanceMeters: Float,
    val ndc: Ndc?,
)

/** Normalised device coordinates of a projected world point. */
data class Ndc(val x: Float, val y: Float) {
    val isInsideViewport: Boolean get() = x >= -1f && x <= 1f && y >= -1f && y <= 1f
}

/**
 * Column-major 4×4 maths for the fallback projection, written out so the JVM tests can run
 * it without `android.opengl.Matrix` (a stub off-device).
 */
object ViewportProjection {

    /** `a × b`, both column-major 16-element arrays, as `android.opengl.Matrix.multiplyMM`. */
    fun multiply(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(16)
        for (col in 0 until 4) {
            for (row in 0 until 4) {
                var sum = 0f
                for (k in 0 until 4) sum += a[k * 4 + row] * b[col * 4 + k]
                out[col * 4 + row] = sum
            }
        }
        return out
    }

    /**
     * Projects a world point through `viewProjection`. `null` when the point is behind the
     * camera (clip `w <= 0`), which is also how "outside the viewport" is refused upstream.
     */
    fun project(viewProjection: FloatArray, x: Float, y: Float, z: Float): Ndc? {
        val m = viewProjection
        val cx = m[0] * x + m[4] * y + m[8] * z + m[12]
        val cy = m[1] * x + m[5] * y + m[9] * z + m[13]
        val cw = m[3] * x + m[7] * y + m[11] * z + m[15]
        if (cw <= 1e-6f) return null
        return Ndc(cx / cw, cy / cw)
    }

    fun distance(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float): Float {
        val dx = ax - bx
        val dy = ay - by
        val dz = az - bz
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

