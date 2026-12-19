package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings

/*
 * What a 3D Scan captures (#4647): one object, one room, or a whole home scanned room by room in
 * one session. The choice is asked first, remembered, and every part of the capture that depends
 * on it reads it from here: the coaching, the photo spacing, how far the depth is kept, and the
 * voxel the 3D model is rebuilt at. Nothing in a preset is a label only — each field is passed to
 * the capture (RerunScan.kt) or to the model's TSDF.
 */

/** What is being scanned. [key] is what the choice is remembered under. */
enum class ScanScope(val key: String) {
    /** A single item on a table or the floor: a close orbit, a tight volume. */
    Object("object"),

    /**
     * A place to put something in: a shelf, a niche, the cupboard under a sink, a car boot.
     * Filmed from its opening at arm's length, then measured inside ([SpaceFitter]): its width,
     * height and depth, what is in the way, and the biggest box that still slides in.
     */
    Space("space"),

    /** One room: walls, floor and ceiling — the flow 3D Scan had before #4647. */
    Room("room"),

    /** Several rooms in one session, one after the other, each with its own plan. */
    Home("home"),

    /**
     * Outside (#4720): a garden, a yard, a terrace. The ground and what stands on it, with no
     * ceiling to look for and no walls to close a plan: a map of the ground, never a floor plan.
     */
    Area("area"),
    ;

    /** How this scope's capture is taken and rebuilt. */
    val preset: ScanPreset
        get() = when (this) {
            Object, Space -> ScanPreset.OBJECT
            Room, Home, Area -> ScanPreset.ROOM
        }

    /** Whether a finished capture is one room of several: Next room, then a summary. */
    val roomByRoom: Boolean get() = this == Home

    /**
     * Whether the capture is surveyed into a floor plan — walls, area, ceiling height: rooms are;
     * an object is not, nor an outdoor area, which has no walls to close one nor a ceiling.
     */
    val hasFloorPlan: Boolean get() = this == Room || this == Home

    /**
     * Whether the capture maps the ground it covered, seen from above (the Map view and its
     * coverage): rooms and an outdoor area do; an object stands on a few square centimetres.
     */
    val mapsGround: Boolean get() = !closeUp

    /**
     * Whether the capture is taken at arm's length, of one thing and not of a place walked
     * through: an object, or a space filmed from its opening.
     */
    val closeUp: Boolean get() = this == Object || this == Space

    /**
     * The card that stands for this scope in the choice: its own. #4899 had cut the choice down to
     * [Object] and [Room]; the whole home and the outdoor area are offered again (Thomas,
     * 2026-11-13: « c'était bien de pouvoir scanner un ground, un extérieur… il y en avait quatre »).
     */
    val offered: ScanScope get() = this

    companion object {
        /** The scope asked first when nothing was chosen before: one object, the quickest to a model. */
        val DEFAULT = Object

        /** The scopes the choice offers, from the smallest to the largest: [Object] first, as #4677 offered them. */
        val OFFERED: List<ScanScope> = listOf(Object, Space, Room, Home, Area)

        /** The scope remembered under [key]; [DEFAULT] for none, or for a key this build does not know. */
        fun fromKey(key: String?): ScanScope = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * How a capture is taken and rebuilt.
 *
 * @property farM depth further than this from the phone is left out of the points and the model:
 *   for an object, the room behind it.
 * @property photoStepM a photo is taken each time the phone has moved this far ([KeyframeGate])…
 * @property photoTurnDegrees …or turned this much: an orbit close to an object needs them denser.
 * @property maxPhotos the photo cap: past it the points and the path keep recording.
 * @property modelVoxelM the voxel of the TSDF the 3D model is meshed from ([RerunTsdf]): finer for
 *   an object seen from close, where the depth carries the detail.
 */
data class ScanPreset(
    val farM: Float,
    val photoStepM: Float,
    val photoTurnDegrees: Float,
    val maxPhotos: Int,
    val modelVoxelM: Float,
) {
    init {
        require(farM > DepthBackProjection.NEAR_M && farM <= DepthBackProjection.FAR_M) { "farM $farM" }
        require(photoStepM > 0f && photoTurnDegrees > 0f && maxPhotos > 0) { "photo spacing" }
        require(modelVoxelM > 0f) { "modelVoxelM $modelVoxelM" }
    }

    companion object {
        /**
         * An object at arm's length: depth kept to 1.5 m, a photo every 8 cm or 6°, and a model
         * at half the room's voxel — ARCore's 160 × 90 raw depth puts a pixel ~8 mm apart at 1 m.
         */
        val OBJECT = ScanPreset(
            farM = 1.5f,
            photoStepM = 0.08f,
            photoTurnDegrees = 6f,
            maxPhotos = KeyframeGate.MAX_PHOTOS,
            modelVoxelM = RerunTsdf.VOXEL_M / 2f,
        )

        /** A room: the depth ARCore gives (to 5 m), a photo every 15 cm or 10°, the 2.5 cm model. */
        val ROOM = ScanPreset(
            farM = DepthBackProjection.FAR_M,
            photoStepM = KeyframeGate.MIN_STEP_M,
            photoTurnDegrees = KeyframeGate.MIN_TURN_DEGREES,
            maxPhotos = KeyframeGate.MAX_PHOTOS,
            modelVoxelM = RerunTsdf.VOXEL_M,
        )
    }
}

/**
 * A whole home in progress (#4647): the rooms saved so far in this session, in order. Immutable
 * and pure, so the screen holds it as state and a test holds its numbering and its totals.
 *
 * [id] tells one home from the next (#4683): a room's survey runs off the main thread and can
 * finish after a new home has started; it lands only in the home it was measured for ([measuredIn]).
 */
data class HomeScan(val rooms: List<HomeRoom> = emptyList(), val id: Int = 0) {
    /** A new, empty home, told apart from this one. */
    fun next(): HomeScan = HomeScan(id = id + 1)

    /** The number the room being scanned now takes: one past the rooms saved. */
    val nextNumber: Int get() = rooms.size + 1

    /** Whether every room saved has been measured. */
    val measured: Boolean get() = rooms.all { it.survey != null }

    /** The home with the room just saved as [id], numbered [nextNumber]; it is measured later ([measured]). */
    fun add(id: String?, title: String): HomeScan = copy(rooms = rooms + HomeRoom(nextNumber, id, title, survey = null))

    /** The home with room [number] given its [survey], once measured off the main thread. */
    fun measured(number: Int, survey: RoomSurvey): HomeScan =
        copy(rooms = rooms.map { if (it.number == number) it.copy(survey = survey) else it })

    /**
     * [measured] for home [home] only: a survey of another home — one left before its rooms were
     * all measured — changes nothing here.
     */
    fun measuredIn(home: Int, number: Int, survey: RoomSurvey): HomeScan =
        if (home == id) measured(number, survey) else this

    /**
     * The home's Rooms block: one row per room, named [roomName] of its number, then the total —
     * none while a room is still being measured or was not measured, rather than one that leaves it out.
     */
    fun areas(roomName: (Int) -> String): PlanAreas = PlanAreas.of(
        rooms.map { room ->
            room.survey?.let { PlanAreas.room(roomName(room.number), it) }
                ?: RoomAreas(roomName(room.number), area = null, volume = null)
        },
    )
}

/** One room of a [HomeScan]: its [number] in the home, the kept session [id], and its [survey] once read. */
data class HomeRoom(val number: Int, val id: String?, val title: String, val survey: RoomSurvey?)

/** The words of the scope choice and of each scope's capture, pure so a test holds them. */
class ScanScopeCopy(private val strings: DemoStrings) {
    private val scanCopy get() = ScanCopy(strings)

    val CHOOSER_TITLE: String get() = strings.get(R.string.ui_what_are_you_scanning)
    val CHOOSER_BODY: String get() = strings.get(R.string.ui_the_guidance_and_the_3d_result_are_set_for_what_you_pick)

    fun title(scope: ScanScope): String = when (scope) {
        ScanScope.Object -> strings.get(R.string.ui_an_object)
        ScanScope.Space -> strings.get(R.string.ui_a_cupboard_or_shelf)
        ScanScope.Room -> strings.get(R.string.ui_a_room)
        ScanScope.Home -> strings.get(R.string.ui_a_whole_home)
        ScanScope.Area -> strings.get(R.string.ui_an_outdoor_area)
    }

    fun detail(scope: ScanScope): String = when (scope) {
        ScanScope.Object -> strings.get(
            R.string.scan_object_distance, formatMeasureLength(0.3f, strings.locale), formatMeasureLength(1.5f, strings.locale),
        )
        ScanScope.Space -> strings.get(R.string.ui_its_inside_to_see_what_fits_in_it)
        ScanScope.Room -> strings.get(R.string.ui_floor_walls_and_the_details_inside)
        ScanScope.Home -> strings.get(R.string.ui_add_rooms_one_at_a_time)
        ScanScope.Area -> strings.get(R.string.ui_a_garden_a_yard_or_a_terrace)
    }

    /** How the scan goes, and what it gives: what a tradesperson needs to know before starting. */
    fun how(scope: ScanScope): String = when (scope) {
        ScanScope.Object -> strings.get(R.string.scan_object_range_hint, formatMeasureLength(1.5f, strings.locale))
        ScanScope.Space -> strings.get(R.string.ui_stand_in_front_of_its_opening_and_film_the_inside_you_get_its_ins)
        ScanScope.Room -> strings.get(R.string.ui_walk_along_the_walls_you_get_a_3d_model_and_a_floor_plan_with_mea)
        ScanScope.Home -> strings.get(R.string.ui_finish_a_room_then_start_the_next_you_get_a_plan_of_each_room_and)
        ScanScope.Area -> strings.get(R.string.ui_walk_slowly_across_it_you_get_a_3d_model_and_a_map_of_the_ground)
    }

    /** The chooser's primary action. */
    fun start(scope: ScanScope): String = when (scope) {
        ScanScope.Object -> strings.get(R.string.ui_scan_an_object)
        ScanScope.Space -> strings.get(R.string.ui_scan_a_cupboard_or_shelf)
        ScanScope.Room -> strings.get(R.string.ui_scan_a_room)
        ScanScope.Home -> strings.get(R.string.ui_scan_your_home)
        ScanScope.Area -> strings.get(R.string.ui_scan_an_area)
    }

    /**
     * What the capture's status line calls the scan: `Object`, `Room`, `Room 2`. A space is
     * called what it was chosen as: "Space" names nothing a first scan knows.
     */
    fun label(scope: ScanScope, roomNumber: Int): String = when (scope) {
        ScanScope.Object -> strings.get(R.string.demo_ar_measure_mode_object)
        ScanScope.Space -> strings.get(R.string.ui_cupboard_or_shelf)
        ScanScope.Room -> strings.get(R.string.demo_ar_measure_mode_room)
        ScanScope.Home -> strings.get(R.string.ui_room_1_s , roomNumber)
        ScanScope.Area -> strings.get(R.string.ui_area)
    }

    /** The name a capture is kept under: `Object · Oct 19, 3:12 PM`, `Room 2 · Oct 19, 3:12 PM`, `Area · …`. */
    fun sessionTitle(scope: ScanScope, roomNumber: Int, date: String): String = strings.get(R.string.demo_ar_rerun_plan_heading , label(scope, roomNumber), date)

    /** The coaching line while nothing else needs saying. */
    fun scanning(scope: ScanScope): String = when (scope) {
        ScanScope.Object -> strings.get(R.string.ui_circle_the_object_slowly_at_arm_s_length)
        ScanScope.Space -> strings.get(R.string.ui_film_the_inside_slowly_the_back_the_sides_the_bottom_and_the_top)
        ScanScope.Room, ScanScope.Home -> strings.get(R.string.ui_walk_slowly_along_the_walls_with_some_floor_in_view)
        ScanScope.Area -> strings.get(R.string.ui_walk_slowly_with_the_ground_in_view)
    }

    /** The coaching line when the last seconds added nothing. */
    fun nothingNew(scope: ScanScope): String = when (scope) {
        ScanScope.Object -> strings.get(
            R.string.scan_object_distance_hint, formatMeasureLength(0.3f, strings.locale), formatMeasureLength(1.5f, strings.locale),
        )
        ScanScope.Space -> strings.get(
            R.string.scan_space_distance_hint, formatMeasureLength(0.3f, strings.locale), formatMeasureLength(1.5f, strings.locale),
        )
        ScanScope.Room, ScanScope.Home -> scanCopy.COACH_NOTHING_NEW
        ScanScope.Area -> strings.get(
            R.string.scan_area_distance_hint, formatMeasureLength(1f, strings.locale), formatMeasureLength(3f, strings.locale),
        )
    }

    /**
     * The capture's coaching [line] ([scanCopy.coaching]) in [scope]'s words: its two guidance
     * lines follow what is scanned, and a home paused before room [nextRoom] says how to get there.
     * A room's scan given the [walls] it recognised guides from wall to wall instead: [done] once
     * they close the room, else the [guide]'s turn and distance to the next gap ([ScanGuide.cue]),
     * or to the part Fix now is filling in; and when nothing new comes while a wall is missing, it
     * says how to catch a plain wall — or, the phone looking at
     * the floor or the ceiling (not [facingWall]), to raise it to the walls (#4540 live walls).
     * Facing a wall seen only in part ([wallToFinish]), it asks to walk along it first.
     * Every other line — tracking lost, the photo cap, the detail — says the same in every scope.
     */
    @Suppress("LongParameterList") // one input per thing the line can say
    fun coaching(
        scope: ScanScope,
        line: String?,
        nextRoom: Int? = null,
        walls: Int? = null,
        guide: ScanGuideHint? = null,
        done: Boolean = false,
        facingWall: Boolean = true,
        wallToFinish: Boolean = false,
        floorLeft: Boolean = false,
    ): String? {
        val found = walls ?: -1
        val rooms = found >= 0 && scope.hasFloorPlan
        return when {
            nextRoom != null && nextRoom > 1 && line == scanCopy.COACH_PAUSED -> between(nextRoom - 1, nextRoom)
            // Fix now leads to its part, whatever the walls say (the room may be closed already).
            line == scanCopy.COACH_SCANNING && guide?.fix == true -> scanCopy.guideHint(guide)
            // Walls closed over a floor the map still hatches: the floor is what is left (QA-11).
            rooms && done && line in DONE_OVER -> if (floorLeft) scanCopy.FLOOR_LEFT else scanCopy.ROOM_DONE
            line == scanCopy.COACH_SCANNING && rooms && wallToFinish -> scanCopy.WALL_TO_FINISH
            line == scanCopy.COACH_SCANNING && rooms && guide != null && found >= 1 -> scanCopy.guideHint(guide)
            line == scanCopy.COACH_SCANNING && rooms -> scanCopy.wallGuide(found)
            line == scanCopy.COACH_SCANNING -> scanning(scope)
            line == scanCopy.COACH_NOTHING_NEW && rooms && found < ScanGuide.ROOM_WALLS ->
                if (facingWall) scanCopy.COACH_BLANK_WALL else scanCopy.COACH_FACE_WALLS
            line == scanCopy.COACH_NOTHING_NEW -> nothingNew(scope)
            else -> line
        }
    }

    /** The lines a complete room speaks over: nothing is wrong, there is just nothing left to add. */
    private val DONE_OVER = setOf(scanCopy.COACH_SCANNING, scanCopy.COACH_STILL, scanCopy.COACH_NOTHING_NEW)

    // Whole home (#4647): the room's review, the pause between rooms, and the summary.
    val NEXT_ROOM: String get() = strings.get(R.string.scan_capture_next_room)
    val SAVE_AND_FINISH: String get() = strings.get(R.string.ui_save_and_finish)
    val FINISH_HOME: String get() = strings.get(R.string.scan_capture_finish_short)
    val START_ROOM: String get() = strings.get(R.string.ui_start)
    val HOME_TITLE: String get() = strings.get(R.string.ui_your_home)
    val SCAN_ANOTHER_ROOM: String get() = strings.get(R.string.ui_scan_another_room)
    val OPEN_PLAN: String get() = strings.get(R.string.ui_open_plan)
    val MEASURING: String get() = strings.get(R.string.ui_measuring)

    /** `Review Room 2`. */
    fun reviewTitle(roomNumber: Int): String = strings.get(R.string.ui_review_room_1_s , roomNumber)

    val REVIEW_DETAIL: String get() = strings.get(R.string.ui_save_this_room_and_go_on_to_the_next_one_or_save_and_finish_to_se)
    val EMPTY_DETAIL: String get() = strings.get(R.string.ui_scan_this_room_or_finish_with_the_rooms_already_saved)

    /** Between two rooms: the capture waits, paused, while the phone is carried to the next one. */
    fun between(saved: Int, next: Int): String =
        strings.get(R.string.ui_room_1_s_saved_walk_to_room_2_s_then_tap_start_nothing_is_capture , saved, next)

    /** `2 rooms` under the summary's title. */
    fun roomCount(count: Int): String = strings.get(R.string.ui_1_s_2_s_2 , count, scanCopy.label(count, strings.get(R.string.ui_room), strings.get(R.string.ui_rooms)))
}
