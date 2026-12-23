package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import kotlin.math.roundToInt

/** Resource-backed messages for the capture's single instruction line. */
enum class ScanInstruction {
    Starting, GoBack, Slower, MoreLight, Sweep, Walls, KeepGoing, Complete, Saving,

    /**
     * A scan with no full turn to wait for (outdoors, or an object that cannot be walked round)
     * has run long enough to hold something: the line asks whether it has all it can.
     */
    WhenReady,

    /**
     * The scan has been held off a jumped pose too long to come back by itself: finish with what
     * it has, or leave and start again.
     */
    Stuck,

    /**
     * ARCore gives no depth: the phone films, and nothing is added to the scan
     * ([DepthWindow.unmeasured]).
     */
    NoDepth,

    /**
     * A cupboard or a shelf is filmed from before its opening, and the phone has walked off
     * ([SpaceStay]): stay there, or pick a room.
     */
    StayPut,

    /** The face of a cupboard or a shelf to film now ([SpaceFaceGuide]). */
    FaceBack, FaceBottom, FaceLeft, FaceRight, FaceTop,

    /** Nothing scanned yet at the floor's nearest empty area, on that side of the phone. */
    HoleAhead, HoleLeft, HoleRight, HoleBehind,
    ;

    /** Whether this line names an empty area of the floor. */
    val namesHole: Boolean get() = this == HoleAhead || this == HoleLeft || this == HoleRight || this == HoleBehind

    companion object {
        /** The line naming an empty area on [turn]'s side of the phone. */
        fun holeOn(turn: ScanTurn): ScanInstruction = when (turn) {
            ScanTurn.Ahead -> HoleAhead
            ScanTurn.Left -> HoleLeft
            ScanTurn.Right -> HoleRight
            ScanTurn.Behind -> HoleBehind
        }

        /** The line asking for [face] of a cupboard or a shelf; its opening is never asked for. */
        fun faceOf(face: SpaceFace): ScanInstruction? = when (face) {
            SpaceFace.Back -> FaceBack
            SpaceFace.Bottom -> FaceBottom
            SpaceFace.Left -> FaceLeft
            SpaceFace.Right -> FaceRight
            SpaceFace.Top -> FaceTop
            SpaceFace.Front -> null
        }
    }
}

/**
 * The capture's one line, never empty while it records, held for at least two seconds, in the
 * words of someone who has never scanned: what to film to start with, for six seconds by a
 * monotonic clock (the trace clock stops during tracking loss); then where to move — "keep
 * turning until the circle is full", "raise your phone to the walls" once a room's scan has
 * looked away from them ([floorOnly]) for [OFF_WALLS_MS] on end, or the side an empty area is on
 * ([hole]) — until the scan is [complete], then "tap the red button to finish". A cupboard or a
 * shelf is asked for one face at a time instead ([face]). A scan with no
 * full turn to wait for asks instead whether it has everything ([whenReady]). A problem — lost,
 * too fast, too dark — takes the line while it lasts; so does a scan that gets no depth
 * ([noDepth]), once the opening line has had its time and unless it is [complete]. Saving is a terminal status and takes
 * precedence over coaching, with the same minimum time between changes.
 *
 * A line that names an empty area never outlives it: that area filled, or another one named, the
 * line follows at once, so it and the hatching ([namedHole]) always say the same thing.
 */
class ScanLiveInstruction {
    private var startedAt: Long? = null
    private var changedAt: Long? = null
    private var shown: ScanInstruction? = null

    /** Since when the phone has looked away from the walls, `null` while it faces them. */
    private var offWallsSince: Long? = null

    /** The area the line shown names (`holeId` as it was when the line took it), `null` when it names none. */
    var namedHole: Int? = null
        private set

    fun update(
        nowMs: Long,
        started: Boolean = true,
        trackingLost: Boolean = false,
        poseSlipped: Boolean = false,
        /** The pose has stayed slipped too long to come back by itself ([PoseContinuity.isStuck]). */
        poseStuck: Boolean = false,
        tooFast: Boolean = false,
        tooDark: Boolean = false,
        /** The phone has walked away from the space it films ([SpaceStay.strayed]). */
        strayed: Boolean = false,
        /** No depth has come for a while: what is filmed now adds nothing ([DepthWindow.unmeasured]). */
        noDepth: Boolean = false,
        saving: Boolean = false,
        complete: Boolean = false,
        /** No full turn to wait for, and long enough to hold something ([ScanCompletion.whenReady]). */
        whenReady: Boolean = false,
        floorOnly: Boolean = false,
        /** The side of the phone the floor's nearest empty area is on, `null` with none. */
        hole: ScanTurn? = null,
        /** Which area [hole] is the side of ([ScanHoleGuide.gapId]). */
        holeId: Int = 0,
        /** The face of a cupboard or a shelf to film now ([SpaceFaceGuide.face]), `null` with none. */
        face: SpaceFace? = null,
    ): ScanInstruction? {
        if (!started) startedAt = null else if (startedAt == null) startedAt = nowMs
        val elapsed = startedAt?.let { nowMs - it } ?: 0L
        // A sweep goes down to the floor and up again every few seconds: the walls are asked
        // for only when the phone stays off them (2026-11-14, a hand-held room scan: the line
        // swapped with "keep going" at every sweep, eight times in a minute).
        if (!floorOnly) offWallsSince = null else if (offWallsSince == null) offWallsSince = nowMs
        val offWalls = offWallsSince?.let { nowMs - it >= OFF_WALLS_MS } == true
        val faceLine = face?.let(ScanInstruction::faceOf)
        val wanted = when {
            saving -> ScanInstruction.Saving
            !started -> ScanInstruction.Starting
            // Going back cannot undo a pose that stayed slipped: say the ways out instead.
            poseSlipped && poseStuck -> ScanInstruction.Stuck
            trackingLost || poseSlipped -> ScanInstruction.GoBack
            tooFast -> ScanInstruction.Slower
            tooDark -> ScanInstruction.MoreLight
            // Said at once, the opening line included: what follows would be filmed for nothing.
            strayed -> ScanInstruction.StayPut
            // Do not introduce Sweep too late to give it its full hold before second six.
            elapsed < INTRO_MS && (shown == ScanInstruction.Sweep || elapsed <= INTRO_MS - HOLD_MS) ->
                ScanInstruction.Sweep
            complete -> ScanInstruction.Complete
            // Before any place to go next: filmed without depth, it would still be missing.
            noDepth -> ScanInstruction.NoDepth
            faceLine != null -> faceLine
            // An empty area named where it is beats a general line (2026-11-13, Thomas's
            // workshop: « Raise your phone to the walls » all the way through, no wall named).
            hole != null -> ScanInstruction.holeOn(hole)
            offWalls -> ScanInstruction.Walls
            whenReady -> ScanInstruction.WhenReady
            else -> ScanInstruction.KeepGoing
        }
        val previousChange = changedAt
        val named = namedHole
        val areaGone = named != null && (hole == null || holeId != named)
        if (previousChange == null || areaGone || (wanted != shown && nowMs - previousChange >= HOLD_MS)) {
            shown = wanted
            changedAt = nowMs
            namedHole = holeId.takeIf { wanted.namesHole }
        }
        return shown
    }

    companion object {
        const val HOLD_MS = 2_000L
        const val INTRO_MS = 6_000L

        /** How long the phone looks away from the walls before the line asks for them. */
        const val OFF_WALLS_MS = 5_000L
    }
}

/** Where the capture is, of its three steps: the step row under the shutter says it. */
enum class ScanStep(@androidx.annotation.StringRes val label: Int) {
    Scan(R.string.ui_scan),
    Review(R.string.ui_review),
    Model(R.string.scan_result_layer_model),
    ;

    companion object {
        fun of(phase: ScanPhase): ScanStep = when (phase) {
            ScanPhase.Scanning, ScanPhase.Paused -> Scan
            ScanPhase.Reviewing -> Review
            ScanPhase.Saving, ScanPhase.SaveFailed -> Model
        }
    }
}

/**
 * What stops the scan from adding anything, and the one thing that gets out of it. Said as a
 * banner, never as a "Next" line: a blocker is not a step.
 */
enum class ScanBlocker(@androidx.annotation.StringRes val cause: Int, @androidx.annotation.StringRes val wayOut: Int) {
    TrackingLost(R.string.ui_tracking_lost, R.string.ui_point_at_an_area_you_already_scanned),
    TooDark(R.string.ui_too_dark_to_track, R.string.ui_turn_on_a_light_or_move_somewhere_brighter),
    TooFast(R.string.ui_moving_too_fast, R.string.ui_slow_down_until_this_goes_away),
    LowTexture(R.string.ui_too_little_detail_here, R.string.ui_move_closer_to_the_surface),
    NoDepth(R.string.ui_no_depth_yet, R.string.ui_keep_the_lens_clear_and_move_slowly),
    DepthLost(R.string.ui_depth_lost, R.string.ui_keep_the_lens_clear_and_move_slowly),
    Full(R.string.ui_this_scan_is_full, R.string.ui_tap_stop_and_review_to_keep_what_you_have),
}

/** The capture's one message at the bottom: what blocks it, or else where to go next. */
sealed interface CaptureCue {
    data class Blocked(val blocker: ScanBlocker) : CaptureCue
    /** [text] where to go next; [spoken], when set, what a screen reader says of it as it changes (a live region). */
    data class Next(val text: String, val spoken: String? = null) : CaptureCue
}

/** What the capture's haptics follow: a blocker showing, and the room completing. */
data class CaptureChromeState(val blocker: ScanBlocker?, val complete: Boolean) {
    companion object {
        fun of(cue: CaptureCue?, complete: Boolean): CaptureChromeState =
            CaptureChromeState((cue as? CaptureCue.Blocked)?.blocker, complete)
    }
}

/** The haptic a change of [CaptureChromeState] plays: one per change that matters, never per line. */
enum class ScanHaptic { Blocked, Cleared, Complete }

/** How a room came to complete: its floor covered, or covered as far as the room's shape lets it. */
enum class RoomDone { Covered, Plateau }

/**
 * A room's completion over a scan, held once reached: a floor share wobbling round
 * [CaptureChrome.FLOOR_DONE_SHARE] does not take it back. The floor map's reference is a convex
 * hull, which an L-shaped room never fills (6 x 6 m short of a 4 x 4 m corner tops out near 71 %):
 * walls closed over a floor at least [CaptureChrome.FLOOR_PLATEAU_MIN] covered that has stopped
 * growing for [stallMs] of scanning complete it too, as [RoomDone.Plateau].
 */
class RoomCompletion(private val stallMs: Long = CaptureChrome.FLOOR_STALL_MS) {

    /** The completion reached, if any: held for the rest of the scan. */
    var done: RoomDone? = null
        private set

    private var best = 0f
    private var since: Long? = null

    /** One look at the room at [nowMs]; [scanning] is false while paused or without tracking. */
    fun update(wallsDone: Boolean, floorShare: Float, scanning: Boolean, nowMs: Long): RoomDone? {
        done?.let { return it }
        if (CaptureChrome.complete(wallsDone, floorShare)) return RoomDone.Covered.also { done = it }
        val started = since
        when {
            !wallsDone || !scanning || started == null || floorShare > best + PROGRESS -> since = nowMs
            floorShare >= CaptureChrome.FLOOR_PLATEAU_MIN && nowMs - started >= stallMs -> done = RoomDone.Plateau
        }
        best = maxOf(best, floorShare)
        return done
    }

    private companion object {
        /** Floor share gained that counts as the floor still growing. */
        const val PROGRESS = 0.01f
    }
}

/**
 * The top and bottom of the 3D Scan capture screen, said in one voice: the state at the top, one
 * cue at the bottom, the primary action named after the step it opens, and a room "complete" only
 * when the floor map has nothing left hatched as still to scan.
 */
object CaptureChrome {

    /**
     * The floor share ([CoverageGrid.coveredShareOf] of the map's extent) past which the map's
     * hatching is down to scraps: the room can be called complete once its walls also close it.
     */
    const val FLOOR_DONE_SHARE = 0.8f

    /** Floor share under which a floor that stopped growing is still too bare to call the room done. */
    const val FLOOR_PLATEAU_MIN = 0.5f

    /** How long a floor past [FLOOR_PLATEAU_MIN] stays still, while scanning, before the room is done. */
    const val FLOOR_STALL_MS = 10_000L

    /** The least time between two haptics, the room's completion included. */
    const val HAPTIC_GAP_MS = 1_000L

    /** The gauge's top short of a complete room: never full, never green, before it is. */
    private const val SHORT_OF_DONE = 0.95f












    /** A room the walls close and the floor covers: the moment to stop, and the only one. */
    fun complete(wallsDone: Boolean, floorShare: Float): Boolean = wallsDone && floorShare >= FLOOR_DONE_SHARE

    /**
     * The room gauge's share: [completion] ([ScanGuide.completion]) short of full until the room is
     * [complete]. Walls closed over a floor still hatched read the walls' part plus the floor
     * covered so far.
     */
    fun share(
        completion: Float,
        wallsDone: Boolean,
        floorShare: Float,
        complete: Boolean = complete(wallsDone, floorShare),
    ): Float = when {
        complete -> 1f
        wallsDone -> {
            val floor = (floorShare / FLOOR_DONE_SHARE).coerceIn(0f, 1f)
            (ScanGuide.WALLS_SHARE + (1f - ScanGuide.WALLS_SHARE) * floor).coerceAtMost(SHORT_OF_DONE)
        }
        else -> completion.coerceIn(0f, SHORT_OF_DONE)
    }

    /**
     * The coaching line ([ScanCopy.coaching], [ScanScopeCopy.coaching]) as the capture's one cue:
     * what stops the scan is a [ScanBlocker], everything else the next step. [dark] is ARCore's
     * own reason for losing tracking: too little light.
     */

    /**
     * [cue], said aloud through [spoken] when it is the guide's line ([ScanCopy.guideHint] of
     * [shown]): a screen reader then hears the turn and the distance as [GuideSpeech] paces them,
     * not every stride the line shows.
     */


    /**
     * The room's coaching [line] once [done]: a room complete as far as its floor goes says so,
     * instead of [ScanCopy.ROOM_DONE]'s "complete".
     */

    /** `Next: Walk over the hatched floor`. */

    /** The step row, said aloud: `Step 2 of 3: Review`. */

    /**
     * The capture's top line, the useful state: `Room · 72 % scanned`, `Area · 12 m² covered`,
     * `Room · Stuck`, `Room · Tracking lost` while [trackingLost] holds the capture; past the
     * capture, what is happening (`Room · Building the model`).
     */


    /**
     * Live Room's second line, what was really captured and nothing it cannot know: the time,
     * the floor scanned and the points — `0:42 · 6.2 m² floor · 12,345 points`. No share of a
     * room whose extent the scan does not know.
     */


    /** The second line: `3 of 4 walls · 0:42` on a room, `0:42 · 1,234 points captured` elsewhere. */

    /** The haptic from [before] to [after]: a blocker showing or changing, clearing, the room completing. */
    fun haptic(before: CaptureChromeState, after: CaptureChromeState): ScanHaptic? = when {
        after.blocker != null && after.blocker != before.blocker -> ScanHaptic.Blocked
        after.blocker == null && before.blocker != null -> ScanHaptic.Cleared
        after.complete && !before.complete -> ScanHaptic.Complete
        else -> null
    }

    /**
     * The haptic to play now, if any: [haptic], at least [HAPTIC_GAP_MS] after the last one played
     * at [playedAtMs] — the room's completion included — and none in QA mode.
     */
    fun hapticToPlay(
        before: CaptureChromeState,
        after: CaptureChromeState,
        nowMs: Long,
        playedAtMs: Long,
        qaMode: Boolean,
    ): ScanHaptic? = haptic(before, after)?.takeIf { !qaMode && nowMs - playedAtMs >= HAPTIC_GAP_MS }

    /** How long a haptic due at [nowMs] waits for [HAPTIC_GAP_MS] to pass since [playedAtMs]. */
    fun hapticWaitMs(nowMs: Long, playedAtMs: Long): Long = (HAPTIC_GAP_MS - (nowMs - playedAtMs)).coerceAtLeast(0L)

    private const val PERCENT = 100
}

/**
 * When a scan is finished, said the way someone who has never scanned can act on: the circle
 * round the red button is the turn the phone has made ([ScanAllRound]), and the scan looks
 * complete once it is full. A room or a home also completes once most of its floor is covered; an
 * outdoor area has no turn to close, so it never "looks complete" by itself.
 */
object ScanCompletion {
    const val ROOM_FLOOR_SHARE = 0.85f
    const val ROOM_MIN_SECONDS = 20f
    const val OBJECT_MIN_SECONDS = 10f
    const val OPEN_MIN_SECONDS = 30f

    /**
     * How long a capture runs before the red button finishes it: a tap meant for the screen
     * before, or a reflex to "start recording", ends nothing (2026-11-14, two scans of a terrace
     * saved after 0.8 s and 6.5 s, one photo in the first).
     */
    const val FINISH_AFTER_SECONDS = 3f

    /**
     * The circle's share, `0..1`: [turnShare] ([ScanAllRound.share]), full once the scan is
     * [complete]; `null` where there is no way round to measure: an outdoor area. A cupboard or
     * a shelf is filmed from its opening: its circle is the faces the scan holds
     * ([SpaceFaceGuide.share]), handed in as [turnShare].
     */
    fun progress(scope: ScanScope, turnShare: Float, complete: Boolean = false): Float? = when {
        scope == ScanScope.Area -> null
        complete -> 1f
        else -> turnShare.coerceIn(0f, 1f)
    }

    /**
     * Whether the scan looks complete. A cupboard or a shelf does once every face has had its
     * turn and the scan holds its back and its bottom ([facesDone], [SpaceFaceGuide.complete]).
     */
    fun complete(
        scope: ScanScope,
        seconds: Float,
        floorShare: Float,
        turnShare: Float = 0f,
        facesDone: Boolean = false,
    ): Boolean = when {
        scope.hasFloorPlan -> seconds >= ROOM_MIN_SECONDS && (turnShare >= 1f || floorShare >= ROOM_FLOOR_SHARE)
        scope == ScanScope.Object -> seconds >= OBJECT_MIN_SECONDS && turnShare >= 1f
        scope == ScanScope.Space -> facesDone
        else -> false
    }

    /**
     * Whether the line asks if the scan has all it can: outdoors, and round an object that
     * stands against a wall, the circle never fills, and half a minute holds something to keep;
     * a cupboard or a shelf, once every face has been asked for ([facesAsked],
     * [SpaceFaceGuide.asked]) without the scan looking complete.
     */
    fun whenReady(scope: ScanScope, seconds: Float, facesAsked: Boolean = false): Boolean = when {
        scope.hasFloorPlan -> false
        scope == ScanScope.Space -> facesAsked
        else -> seconds >= OPEN_MIN_SECONDS
    }

    /** Whether the red button finishes a capture [seconds] long (`null`: no clock, as in a QA state). */
    fun canFinish(seconds: Float?): Boolean = seconds == null || seconds >= FINISH_AFTER_SECONDS
}


/** Localized presentation of the capture rules. */
class CaptureCopy(private val strings: DemoStrings) {
    private val scanCopy get() = ScanCopy(strings)
    private val PERCENT = 100
    val NEXT: String get() = strings.get(R.string.ui_next)

    val STOP_AND_REVIEW: String get() = strings.get(R.string.ui_stop_and_review)

    val BUILD_MODEL: String get() = strings.get(R.string.ui_build_3d_model)

    val REVIEW_DETAIL: String get() = strings.get(R.string.ui_build_the_3d_model_and_save_it_on_this_phone_or_keep_scanning_to)

    val PAUSED_NEXT: String get() = strings.get(R.string.ui_tap_resume_to_scan_again_nothing_is_captured_while_paused)

    val IN_REVIEW: String get() = strings.get(R.string.samples_chip_in_review)

    val BUILDING: String get() = strings.get(R.string.ui_building_the_model)

    val NOT_SAVED: String get() = strings.get(R.string.ui_not_saved)

    val NOTHING_COVERED: String get() = strings.get(R.string.ui_nothing_covered_yet)

    val FLOOR_MOSTLY: String get() = strings.get(R.string.ui_floor_mostly_covered_tap_stop_and_review)

    fun cue(line: String?, dark: Boolean = false): CaptureCue? = when (line) {
        null -> null
        scanCopy.TRACKING_LOST -> CaptureCue.Blocked(if (dark) ScanBlocker.TooDark else ScanBlocker.TrackingLost)
        scanCopy.COACH_SLOWER -> CaptureCue.Blocked(ScanBlocker.TooFast)
        scanCopy.COACH_LOW_TEXTURE -> CaptureCue.Blocked(ScanBlocker.LowTexture)
        scanCopy.COACH_NO_DEPTH -> CaptureCue.Blocked(ScanBlocker.NoDepth)
        scanCopy.COACH_DEPTH_LOST -> CaptureCue.Blocked(ScanBlocker.DepthLost)
        scanCopy.SCAN_FULL -> CaptureCue.Blocked(ScanBlocker.Full)
        scanCopy.COACH_PAUSED -> CaptureCue.Next(PAUSED_NEXT)
        else -> CaptureCue.Next(line)
    }


    fun spoken(cue: CaptureCue, shown: ScanGuideHint?, spoken: ScanGuideHint?): CaptureCue {
        if (cue !is CaptureCue.Next || shown == null || spoken == null || cue.text != scanCopy.guideHint(shown)) return cue
        return cue.copy(spoken = scanCopy.guideHint(spoken))
    }

    fun roomLine(line: String?, done: RoomDone?): String? =
        if (done == RoomDone.Plateau && line == scanCopy.ROOM_DONE) FLOOR_MOSTLY else line


    fun nextLine(text: String): String = strings.get(R.string.ui_1_s_2_s_3 , NEXT, text)


    fun stepDescription(step: ScanStep): String = strings.get(R.string.ui_step_1_s_of_2_s_3_s , step.ordinal + 1, ScanStep.entries.size, strings.get(step.label))


    fun headline(
        label: String?,
        phase: ScanPhase,
        activity: ScanActivity,
        roomShare: Float? = null,
        covered: Float? = null,
        trackingLost: Boolean = false,
    ): String {
        val state = when {
            phase == ScanPhase.Reviewing -> IN_REVIEW
            phase == ScanPhase.Saving -> BUILDING
            phase == ScanPhase.SaveFailed -> NOT_SAVED
            trackingLost -> strings.get(ScanBlocker.TrackingLost.cause)
            activity == ScanActivity.Paused -> scanCopy.PAUSED
            activity == ScanActivity.Stuck -> scanCopy.STUCK
            roomShare != null -> strings.get(R.string.ui_1_s_scanned , (roomShare.coerceIn(0f, 1f) * PERCENT).roundToInt())
            covered != null && covered > 0f -> strings.get(R.string.scan_coverage_area , scanFloorArea(covered, strings.locale))
            covered != null -> NOTHING_COVERED
            else -> scanCopy.SCANNING
        }
        return label?.let { strings.get(R.string.demo_ar_rerun_plan_heading , it, state) } ?: state
    }

    fun honestDetail(clock: String, floorSquareMetres: Float, points: Int, floorLabel: String, pointsLabel: String): String {
        val n = points.coerceAtLeast(0)
        return strings.get(
            R.string.ui_1_s_2_s_3_s_4_s_5_s, clock, scanFloorArea(floorSquareMetres, strings.locale),
            floorLabel, ArDebugFormat.count(n, strings.locale), pointsLabel,
        )
    }

    fun detail(clock: String, walls: Int?, points: Int): String = when {
        walls == null -> strings.get(R.string.demo_ar_rerun_plan_heading , clock, scanCopy.pointsCaptured(points))
        walls <= 0 -> strings.get(R.string.demo_ar_rerun_plan_heading , scanCopy.WALLS_NONE, clock)
        walls <= ScanGuide.ROOM_WALLS -> strings.get(R.string.ui_1_s_of_2_s_walls_3_s , walls, ScanGuide.ROOM_WALLS, clock)
        else -> strings.get(R.string.demo_ar_rerun_plan_heading , scanCopy.wallsFound(walls), clock)
    }

}
