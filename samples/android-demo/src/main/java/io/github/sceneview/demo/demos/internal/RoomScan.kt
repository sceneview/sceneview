package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/*
 * The Rerun demo's Record mode: a room scanned live with ARCore and rebuilt in the same 3D replay
 * as the bundled session — the camera's path, a photo every few steps, the feature points in the
 * colours the camera saw them in, and the planes. Nothing leaves the phone.
 *
 * Everything here is pure Kotlin, tested on the JVM: which poses earn a photo, how a world point
 * lands on ARCore's camera image and what colour it finds there, how that image is turned upright
 * for a thumbnail, and how the photos are packed for the replay. The Android side (RerunScan.kt)
 * only hands it ARCore's buffers.
 */

/**
 * Pinhole intrinsics of ARCore's CPU camera image (`Camera.getImageIntrinsics()`), in the
 * image's own orientation — the sensor's, landscape on a phone.
 */
data class ScanIntrinsics(
    val fx: Float,
    val fy: Float,
    val cx: Float,
    val cy: Float,
    val width: Int,
    val height: Int,
) {
    val isUsable: Boolean get() = fx > 0f && fy > 0f && width > 0 && height > 0

    /** Whether pixel coordinates ([u], [v]) fall on the image. */
    fun contains(u: Float, v: Float): Boolean = u >= 0f && v >= 0f && u < width && v < height
}

/**
 * A `YUV_420_888` camera image, read in place: the luma plane at full size, the two chroma planes
 * at half size in both directions, each with its own row and pixel strides (the chroma planes of
 * an NV21 buffer share memory and have a pixel stride of 2).
 */
class YuvFrame(
    val width: Int,
    val height: Int,
    private val y: ByteBuffer,
    private val yRowStride: Int,
    private val u: ByteBuffer,
    private val v: ByteBuffer,
    private val uvRowStride: Int,
    private val uvPixelStride: Int,
) {
    /** The colour at pixel ([px], [py]), `0xFFRRGGBB`; coordinates are clamped to the image. */
    fun argb(px: Int, py: Int): Int {
        val x = px.coerceIn(0, width - 1)
        val yy = py.coerceIn(0, height - 1)
        val luma = y.get(yy * yRowStride + x).toInt() and 0xFF
        val chroma = (yy shr 1) * uvRowStride + (x shr 1) * uvPixelStride
        return ScanColor.yuvToArgb(luma, u.get(chroma).toInt() and 0xFF, v.get(chroma).toInt() and 0xFF)
    }
}

/** Colour conversion of the camera's frames. */
object ScanColor {
    /**
     * Full-range BT.601 YUV → `0xFFRRGGBB`: what the camera HAL's `YUV_420_888` carries, the
     * conversion `YuvImage` → JPEG applies too. Fixed point, 16 fractional bits.
     */
    @Suppress("MagicNumber") // the BT.601 coefficients
    fun yuvToArgb(y: Int, u: Int, v: Int): Int {
        val d = u - 128
        val e = v - 128
        val r = (y + ((91_881 * e) shr 16)).coerceIn(0, 255)
        val g = (y - ((22_554 * d + 46_802 * e) shr 16)).coerceIn(0, 255)
        val b = (y + ((116_130 * d) shr 16)).coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Averages `0xFFRRGGBB` colours channel by channel. */
    fun average(colors: IntArray, count: Int = colors.size): Int {
        if (count <= 0) return 0
        var r = 0
        var g = 0
        var b = 0
        for (i in 0 until count) {
            val c = colors[i]
            r += c shr 16 and 0xFF
            g += c shr 8 and 0xFF
            b += c and 0xFF
        }
        return (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
    }
}

/**
 * Where things land on ARCore's camera image, and what the scan takes from it.
 *
 * Two poses are in play. `Camera.getPose()` ([sensor]) is the physical camera, its +X to the
 * right of the image and +Y up it, looking down -Z: a point projects onto the CPU image with
 * the intrinsics as they are. `Camera.getDisplayOrientedPose()` ([display]) is the same camera
 * turned to the screen — upright in portrait — and it is the pose the trail and the frustums use.
 * A photo meant to sit in a frustum is therefore resampled from the sensor image through the
 * rotation between the two.
 */
object ScanProjection {

    /** The world point ([x], [y], [z]) in the local frame of a camera at [pose]. */
    fun toLocal(pose: DebugPose, x: Float, y: Float, z: Float): Vec3 =
        DebugPose(0f, 0f, 0f, -pose.qx, -pose.qy, -pose.qz, pose.qw).rotate(x - pose.x, y - pose.y, z - pose.z)

    /**
     * Pixel coordinates `(u, v)` of the world point on the image of a camera at [sensor], packed
     * in a [FloatArray] of two; `null` behind the camera or outside the image.
     */
    fun project(intrinsics: ScanIntrinsics, sensor: DebugPose, x: Float, y: Float, z: Float): FloatArray? {
        val p = toLocal(sensor, x, y, z)
        if (p.z > -MIN_DEPTH_M) return null
        val u = intrinsics.cx + intrinsics.fx * p.x / -p.z
        val v = intrinsics.cy - intrinsics.fy * p.y / -p.z
        return if (intrinsics.contains(u, v)) floatArrayOf(u, v) else null
    }

    /**
     * One colour per point of the flat `[x,y,z, …]` [points], read from the camera [image] a
     * camera at [sensor] took; `0` for a point the image does not show. Each colour is the mean
     * of the pixel and its four neighbours two pixels out, so sensor noise does not paint a
     * point with one hot pixel.
     */
    fun colors(image: YuvFrame, intrinsics: ScanIntrinsics, sensor: DebugPose, points: FloatArray): IntArray {
        val count = points.size / 3
        val out = IntArray(count)
        val taps = IntArray(TAPS.size / 2)
        for (i in 0 until count) {
            val uv = project(intrinsics, sensor, points[i * 3], points[i * 3 + 1], points[i * 3 + 2]) ?: continue
            val px = uv[0].toInt()
            val py = uv[1].toInt()
            for (k in taps.indices) taps[k] = image.argb(px + TAPS[k * 2], py + TAPS[k * 2 + 1])
            out[i] = ScanColor.average(taps)
        }
        return out
    }

    /**
     * The frustum proportions of the camera as the screen holds it: the sensor image's half
     * extents at one metre, swapped when the display turns the image a quarter.
     */
    fun displayLens(intrinsics: ScanIntrinsics, sensor: DebugPose, display: DebugPose): ReplayLens {
        val halfW = intrinsics.width / 2f / intrinsics.fx
        val halfH = intrinsics.height / 2f / intrinsics.fy
        return if (isQuarterTurn(sensor, display)) ReplayLens(halfH, halfW) else ReplayLens(halfW, halfH)
    }

    /** Whether the screen's X axis runs along the image's Y axis — portrait on a phone. */
    fun isQuarterTurn(sensor: DebugPose, display: DebugPose): Boolean {
        val right = display.rotate(1f, 0f, 0f)
        val sensorRotation = DebugPose(0f, 0f, 0f, sensor.qx, sensor.qy, sensor.qz, sensor.qw)
        val inSensor = toLocal(sensorRotation, right.x, right.y, right.z)
        return abs(inSensor.y) > abs(inSensor.x)
    }

    /** Output size of an upright photo whose long side is [longSide]: portrait when the lens is. */
    fun photoSize(lens: ReplayLens, longSide: Int): Pair<Int, Int> {
        val aspect = lens.halfWidthPerDepth / lens.halfHeightPerDepth
        return if (aspect <= 1f) {
            (longSide * aspect).roundToInt().coerceAtLeast(1) to longSide
        } else {
            longSide to (longSide / aspect).roundToInt().coerceAtLeast(1)
        }
    }

    /**
     * The camera [image] as the screen held it: [outWidth] × [outHeight] `0xFFRRGGBB` pixels,
     * row-major, framed by [lens] around the [display] camera, each pixel the mean of a 2×2
     * grid of samples of the sensor image. What falls outside the sensor image is black.
     *
     * The ray through an output pixel is linear in its coordinates and a rotation keeps it so:
     * the sensor-space ray is `origin + x·stepX + y·stepY`, three vectors rotated once, and each
     * sample costs one division.
     */
    @Suppress("LongParameterList") // the image, its camera, the two poses and the output size
    fun uprightImage(
        image: YuvFrame,
        intrinsics: ScanIntrinsics,
        sensor: DebugPose,
        display: DebugPose,
        lens: ReplayLens,
        outWidth: Int,
        outHeight: Int,
    ): IntArray {
        val out = IntArray(outWidth * outHeight)
        val sx = 2f * lens.halfWidthPerDepth / outWidth
        val sy = -2f * lens.halfHeightPerDepth / outHeight
        val origin = sensorRay(sensor, display, -lens.halfWidthPerDepth, lens.halfHeightPerDepth, -1f)
        val stepX = sensorRay(sensor, display, sx, 0f, 0f)
        val stepY = sensorRay(sensor, display, 0f, sy, 0f)
        val samples = IntArray(4)
        for (oy in 0 until outHeight) {
            for (ox in 0 until outWidth) {
                var n = 0
                for (sub in 0 until 4) {
                    val fx = ox + SUB[sub * 2]
                    val fy = oy + SUB[sub * 2 + 1]
                    val color = sample(
                        image,
                        intrinsics,
                        origin.x + stepX.x * fx + stepY.x * fy,
                        origin.y + stepX.y * fx + stepY.y * fy,
                        origin.z + stepX.z * fx + stepY.z * fy,
                    )
                    if (color != NO_SAMPLE) samples[n++] = color
                }
                out[oy * outWidth + ox] = if (n == 0) OPAQUE_BLACK else ScanColor.average(samples, n)
            }
        }
        return out
    }

    /**
     * The colour the sensor ray ([rx], [ry], [rz]) finds on [image], or [NO_SAMPLE] when it
     * points behind the lens or off the image. A real colour is opaque, so never `0`.
     */
    private fun sample(image: YuvFrame, intrinsics: ScanIntrinsics, rx: Float, ry: Float, rz: Float): Int {
        if (rz > -MIN_DEPTH_M) return NO_SAMPLE
        val u = intrinsics.cx + intrinsics.fx * rx / -rz
        val v = intrinsics.cy - intrinsics.fy * ry / -rz
        return if (intrinsics.contains(u, v)) image.argb(u.toInt(), v.toInt()) else NO_SAMPLE
    }

    /** The display-camera vector ([x], [y], [z]) in the sensor camera's frame. */
    private fun sensorRay(sensor: DebugPose, display: DebugPose, x: Float, y: Float, z: Float): Vec3 {
        val world = display.rotate(x, y, z)
        return toLocal(DebugPose(0f, 0f, 0f, sensor.qx, sensor.qy, sensor.qz, sensor.qw), world.x, world.y, world.z)
    }

    /** Nothing nearer the lens than this projects: ARCore's own near plane is further out. */
    private const val MIN_DEPTH_M = 0.01f

    private const val OPAQUE_BLACK = 0xFF000000.toInt()
    private const val NO_SAMPLE = 0

    /** The colour taps: the pixel, then two pixels left, right, up and down. */
    private val TAPS = intArrayOf(0, 0, -2, 0, 2, 0, 0, -2, 0, 2)

    /** 2×2 sub-pixel grid, in output pixels. */
    private val SUB = floatArrayOf(0.25f, 0.25f, 0.75f, 0.25f, 0.25f, 0.75f, 0.75f, 0.75f)
}

/**
 * Which camera poses earn a photo: the first one, then any that moved [minStepM] or turned
 * [minTurnDegrees] from the last photo's — a photo every few steps and every glance, never two
 * of the same view. Stops at [maxPhotos] so a long scan cannot fill the memory.
 */
class KeyframeGate(
    private val minStepM: Float = MIN_STEP_M,
    minTurnDegrees: Float = MIN_TURN_DEGREES,
    private val maxPhotos: Int = MAX_PHOTOS,
) {
    /** cos(½·turn): two unit quaternions `turn` apart have `|dot|` equal to it. */
    private val minTurnDot = cos(Math.toRadians(minTurnDegrees / 2.0)).toFloat()
    private var last: DebugPose? = null

    var count: Int = 0
        private set

    val isFull: Boolean get() = count >= maxPhotos

    /** Whether a photo taken from [pose] would be kept. Does not commit: see [accept]. */
    fun wants(pose: DebugPose): Boolean {
        if (isFull) return false
        val previous = last ?: return true
        val dx = pose.x - previous.x
        val dy = pose.y - previous.y
        val dz = pose.z - previous.z
        if (dx * dx + dy * dy + dz * dz >= minStepM * minStepM) return true
        val dot = abs(pose.qx * previous.qx + pose.qy * previous.qy + pose.qz * previous.qz + pose.qw * previous.qw)
        return dot < minTurnDot
    }

    /** Records that a photo was taken from [pose]. */
    fun accept(pose: DebugPose) {
        last = pose
        count++
    }

    companion object {
        const val MIN_STEP_M = 0.15f
        const val MIN_TURN_DEGREES = 10f

        /** Photo count bound; encoded byte and resolution limits live in [ScanPhotoPolicy]. */
        const val MAX_PHOTOS = 300
    }
}

/**
 * The scan's photos, packed the way the bundled replay ships its own: one archive of JPEGs and
 * the span of each, so the replay reads a scan and the showcase through the same code.
 */
object ScanArchive {
    /** Where photo [index] (0-based) lives in the scan: `scan/frame-0001.jpg` for the first. */
    fun photoPath(index: Int): String = String.format(Locale.US, "scan/frame-%04d.jpg", index + 1)

    /** Concatenates [photos] (path → bytes, in order) and indexes each. */
    fun pack(photos: List<Pair<String, ByteArray>>): Pair<ByteArray, Map<String, MediaSpan>> {
        val out = ByteArrayOutputStream(photos.sumOf { it.second.size })
        val spans = LinkedHashMap<String, MediaSpan>()
        for ((path, bytes) in photos) {
            if (bytes.isEmpty()) continue
            spans[path] = MediaSpan(out.size(), bytes.size)
            out.write(bytes)
        }
        return out.toByteArray() to spans
    }
}


/** Copy of the Record mode, pure so a test holds it to what the brief promised. */
class ScanCopy(private val strings: DemoStrings) {
    /** The promise under the Start button, and in the sheet. */
    val PRIVACY: String get() = strings.get(R.string.ui_saved_on_your_phone_nothing_leaves_it_unless_you_share_it)

    val IDLE_TITLE: String get() = strings.get(R.string.demo_ar_rerun_title)
    val IDLE_DETAIL: String get() = strings.get(R.string.ui_move_the_phone_slowly_around_a_space_1_s , PRIVACY)
    val WAITING: String get() = strings.get(R.string.ui_move_slowly_to_get_started)

    // The landing (#4627): one name for the feature, "3D Scan", on every surface.
    val LANDING_TITLE: String get() = strings.get(R.string.demo_ar_rerun_title)
    val LANDING_BODY: String get() = strings.get(R.string.ui_move_around_a_space_and_watch_it_take_shape)

    /** The landing's one primary action. */
    val RECORD: String get() = strings.get(R.string.ui_start_scanning)
    val WATCH_SAMPLE: String get() = strings.get(R.string.ui_see_an_example)
    val OPEN_FILE: String get() = strings.get(R.string.ui_open_scan)
    val SESSIONS_TITLE: String get() = strings.get(R.string.ui_your_scans)
    val ON_THIS_PHONE: String get() = strings.get(R.string.ui_on_this_phone)
    val SESSIONS_EMPTY_TITLE: String get() = strings.get(R.string.ui_no_scans_yet)
    val SESSIONS_EMPTY: String get() = strings.get(R.string.ui_scans_you_make_are_kept_here_on_this_phone_until_you_delete_them)
    val OPENING_FILE: String get() = strings.get(R.string.ui_opening_scan)
    val DELETE: String get() = strings.get(R.string.ar_rec_delete)
    val DELETE_DETAIL: String get() = strings.get(R.string.ui_it_is_removed_from_this_phone_files_you_already_shared_are_not_af)
    val OPEN_FAILED: String get() = strings.get(R.string.ui_this_scan_could_not_be_opened)
    val SAVE_FAILED: String get() = strings.get(R.string.ui_couldn_t_save_your_scan)
    val SAVE_FAILED_DETAIL: String get() = strings.get(R.string.ui_your_scan_is_still_here_not_saved_yet_try_again_or_discard_it)
    val SAVE_AS_FILE: String get() = strings.get(R.string.ui_save_as_file)
    val SAVING_FILE: String get() = strings.get(R.string.ui_preparing_the_file)
    val SAVE_AS_FILE_FAILED: String get() = strings.get(R.string.ui_the_file_could_not_be_written_either_free_up_some_space_then_try)

    /**
     * What the "Couldn't save" card says under its title: why the save failed and what to do,
     * [scanBytes] being what the scan needs on the phone, [refusal] why a part scanned again did
     * not line up (#4815). `null` — a failure not yet read — says what it always said.
     */
    fun saveFailedDetail(
        failure: ScanSaveFailure?,
        scanBytes: Long = 0L,
        refusal: RescanRefusal? = null,
    ): String = when (failure) {
        ScanSaveFailure.Memory ->
            strings.get(R.string.ui_your_phone_ran_out_of_memory_saving_this_long_scan_it_is_still_he)
        ScanSaveFailure.Storage ->
            strings.get(R.string.ui_your_phone_s_storage_is_full) +
                (if (scanBytes > 0) strings.get(R.string.ui_this_scan_needs_about_1_s , ScanSaveFailure.mb(scanBytes)) else "") +
                strings.get(R.string.ui_free_up_some_space_then_try_again_your_scan_is_still_here)
        ScanSaveFailure.Empty ->
            strings.get(R.string.ui_this_scan_caught_no_camera_path_points_or_surfaces_so_there_is_no)
        ScanSaveFailure.Other ->
            strings.get(R.string.ui_something_went_wrong_saving_this_scan_it_is_still_here_try_again)
        ScanSaveFailure.Refused -> rescanRefusedDetail(refusal)
        null -> SAVE_FAILED_DETAIL
    }

    /** The card's title: a part that did not line up was never a failed write. */
    fun saveFailedTitle(failure: ScanSaveFailure?): String =
        if (failure == ScanSaveFailure.Refused) RESCAN_REFUSED_TITLE else SAVE_FAILED

    /**
     * The card's main action: Try again, or — for a part that did not line up, which lines up
     * no better a second time — Save as a separate scan.
     */
    fun saveFailedAction(failure: ScanSaveFailure?): String =
        if (failure == ScanSaveFailure.Refused) SAVE_SEPARATE else TRY_AGAIN

    /**
     * Why a part scanned again (#4736) did not line up on its scan, [why] being what lining it up
     * came to (`null`: the re-scan held no depth points), and what keeps it (#4815).
     */
    fun rescanRefusedDetail(why: RescanRefusal?): String {
        val reason = when (why) {
            RescanRefusal.TooLittleOverlap -> strings.get(R.string.ui_too_little_of_what_you_scanned_before_is_in_it)
            RescanRefusal.NoFloor -> strings.get(R.string.ui_it_shows_no_floor_to_line_it_up_on)
            RescanRefusal.NoWalls -> strings.get(R.string.ui_it_shows_no_wall_to_line_it_up_on)
            RescanRefusal.Unconstrained -> strings.get(R.string.ui_it_shows_too_little_of_the_walls_around_it_to_hold_it_in_place)
            RescanRefusal.Ambiguous -> strings.get(R.string.ui_two_places_in_your_scan_fit_it_equally_well)
            RescanRefusal.Contradicts -> strings.get(R.string.ui_lined_up_it_would_put_surfaces_where_your_scan_saw_open_space)
            RescanRefusal.NoNormals -> strings.get(R.string.ui_your_scan_holds_no_surface_directions_to_line_it_up_on)
            null -> strings.get(R.string.ui_it_holds_no_depth_points_to_line_up)
        }
        return strings.get(R.string.ui_this_part_didn_t_line_up_with_your_scan_1_s_save_it_as_a_separate , reason)
    }

    val RESCAN_REFUSED_TITLE: String get() = strings.get(R.string.ui_couldn_t_line_up_this_part)
    val SAVE_SEPARATE: String get() = strings.get(R.string.ui_save_as_a_separate_scan)

    /** A save that failed after its capture screen was left (#4500): said on the landing. */
    val SAVE_FAILED_AWAY: String get() = strings.get(R.string.ui_couldn_t_save_your_last_scan)

    /** `Delete "Room · Sep 28, 2:32 PM"?` */
    fun deleteTitle(title: String): String = strings.get(R.string.ui_delete_1_s , title)

    /** Why [file] did not open, in the user's words. */
    fun importFailure(failure: RerunImportFailure, file: String): String {
        val name = strings.get(R.string.ui_1_s_4 , file)
        return when (failure) {
            is RerunImportFailure.Unsupported -> strings.get(R.string.ui_1_s_is_not_a_sceneview_scan_file_or_a_rerun_recording , name)
            is RerunImportFailure.Empty -> strings.get(R.string.ui_1_s_holds_no_camera_path_points_or_surfaces_to_replay , name)
            is RerunImportFailure.RrdCompressed ->
                strings.get(R.string.ui_1_s_is_a_compressed_rerun_recording_save_it_again_from_rerun_with , name)
            is RerunImportFailure.RrdNewerVersion ->
                strings.get(R.string.ui_1_s_comes_from_a_newer_version_of_rerun_than_this_app_can_read , name)
            is RerunImportFailure.Unreadable -> strings.get(R.string.ui_1_s_could_not_be_read_it_may_be_damaged_or_cut_short , name)
        }
    }

    /**
     * A kept session's figures: `4.2 m · 3.8k points · 42 photos · 0:18`, as on iOS. The path
     * length takes the replay's units under [locale] (`13 ft 11 in` in US English), so the card
     * and the replay it opens never disagree.
     */
    fun figures(
        pathMetres: Float,
        points: Int,
        photos: Int,
        seconds: Float,
        locale: Locale = strings.locale,
    ): String {
        val parts = mutableListOf(
            scanPathLength(pathMetres, locale),
            strings.get(R.string.ui_1_s_2_s_2 , ArDebugFormat.compactCount(points, locale), label(points, strings.get(R.string.ui_point), strings.get(R.string.ui_points_2))),
        )
        if (photos > 0) parts += strings.get(R.string.ui_1_s_2_s_2 , ArDebugFormat.count(photos, locale), label(photos, strings.get(R.string.ui_photo), strings.get(R.string.ui_photos)))
        if (seconds.isFinite() && seconds > 0f) parts += ArDebugFormat.clock(seconds)
        return parts.joinToString(" · ")
    }

    val LOADING: String get() = strings.get(R.string.ui_opening_your_scan)
    val REPLAY_TITLE: String get() = strings.get(R.string.ui_your_scan)
    val SAMPLE_TITLE: String get() = strings.get(R.string.ui_example_scan)
    /**
     * Said once, briefly, when the photos run out (#4717), and not again: past the limit the
     * scan's points, their colours and its path still record, so nothing is left to warn about.
     * Worded as news, not as a limit hit (#4807): "Photo limit reached" read as a fault.
     */
    val FULL: String get() = strings.get(R.string.ui_all_photos_taken_still_scanning)

    // The capture lifecycle (#4627): Scanning ⇄ Paused, Finish opens a review that Keep scanning
    // leaves for the same capture; only Save scan ends it.
    val SCANNING: String get() = strings.get(R.string.ui_scanning)
    val PAUSED: String get() = strings.get(R.string.demo_animation_physics_paused)
    val PAUSE: String get() = strings.get(R.string.scan_capture_pause)
    val RESUME: String get() = strings.get(R.string.scan_capture_resume)
    val FINISH: String get() = strings.get(R.string.scan_capture_finish_short)

    /** The stop shutter's spoken name (#4807): it ends the capture and opens the review. */
    val FINISH_SCAN: String get() = strings.get(R.string.scan_capture_finish)
    val COACH_SCANNING: String get() = strings.get(R.string.ui_move_slowly_sideways)
    val COACH_PAUSED: String get() = strings.get(R.string.ui_nothing_is_captured_while_paused)

    // ScanCoach's lines (#4631): short, and said only while their cause holds.
    val COACH_SLOWER: String get() = strings.get(R.string.ui_move_slower)
    val COACH_NOTHING_NEW: String get() = strings.get(
        R.string.scan_room_distance_hint, formatMeasureLength(1f, strings.locale), formatMeasureLength(3f, strings.locale),
    )

    /**
     * Nothing passes the usual confidence on the surface in view, or only relaxed samples do
     * (#4717): a plain wall, a tiled floor, a bright sky. Closer, the sensor has more to read.
     */
    val COACH_LOW_TEXTURE: String get() = strings.get(R.string.ui_move_closer_this_surface_has_little_texture)

    // The dense map past its budget (#4629): said once while it merges, never as a limit.
    val ADJUSTING_DETAIL: String get() = strings.get(R.string.ui_adjusting_detail_for_a_larger_space)
    val SCAN_FULL: String get() = strings.get(R.string.ui_this_scan_is_full_save_it_to_keep_what_you_have)
    val TRACKING_LOST: String get() = strings.get(R.string.ui_scan_paused_point_at_an_area_you_already_scanned)
    val REVIEW_TITLE: String get() = strings.get(R.string.ui_review_your_scan)
    val REVIEW_DETAIL: String get() = strings.get(R.string.ui_keep_scanning_to_add_more_or_save_it_on_this_phone)
    val EMPTY_TITLE: String get() = strings.get(R.string.ui_nothing_captured_yet)
    val EMPTY_DETAIL: String get() = strings.get(R.string.ui_move_the_phone_slowly_around_the_space_then_tap_stop_and_review_a)
    val KEEP_SCANNING: String get() = strings.get(R.string.scan_keep_scanning)
    val SAVE_SCAN: String get() = strings.get(R.string.ui_save_scan)
    val SAVING: String get() = strings.get(R.string.ui_saving_scan)
    val TRY_AGAIN: String get() = strings.get(R.string.demo_point_and_ask_action_retry)
    val DISCARD: String get() = strings.get(R.string.ui_discard)
    val CANCEL: String get() = strings.get(R.string.hd_pack_dialog_cancel)
    val LEAVE_TITLE: String get() = strings.get(R.string.ui_leave_this_scan)
    val LEAVE_DETAIL: String get() = strings.get(R.string.ui_save_it_on_this_phone_or_discard_what_you_captured)
    val LEAVE_EMPTY_DETAIL: String get() = strings.get(R.string.ui_nothing_captured_yet_keep_scanning_or_discard_it_and_leave)
    val DISCARD_TITLE: String get() = strings.get(R.string.ui_discard_this_scan)
    val DISCARD_DETAIL: String get() = strings.get(R.string.ui_it_was_never_saved_so_it_can_t_be_recovered)

    /** The top line of the capture: `Scanning · 0:42`, `Paused · 0:42`. */
    fun status(phase: ScanPhase, clock: String): String =
        strings.get(R.string.demo_ar_rerun_plan_heading , if (phase == ScanPhase.Scanning) SCANNING else PAUSED, clock)

    // What the capture is doing, said in one word (#4540 live walls): working, paused, or stuck.
    val STUCK: String get() = strings.get(R.string.ui_stuck)

    /** The top line of the capture from what it is doing: `Scanning · 0:42`, `Stuck · 0:42`. */
    fun status(activity: ScanActivity, clock: String): String {
        val word = when (activity) {
            ScanActivity.Working -> SCANNING
            ScanActivity.Paused -> PAUSED
            ScanActivity.Stuck -> STUCK
        }
        return strings.get(R.string.demo_ar_rerun_plan_heading , word, clock)
    }

    /** The walls recognised so far, beside the points: `No walls yet`, `1 wall`, `3 walls`. */
    fun wallsFound(walls: Int): String =
        if (walls <= 0) WALLS_NONE else strings.get(R.string.ui_1_s_2_s_2 , walls, label(walls, strings.get(R.string.ui_wall), strings.get(R.string.ui_walls)))

    val WALLS_NONE: String get() = strings.get(R.string.ui_no_walls_yet)

    /**
     * A room whose walls close it and whose floor is covered: the scan can end (#4540). It names
     * the red shutter by its visible label ([CaptureCopy.STOP_AND_REVIEW]).
     */
    val ROOM_DONE: String get() = strings.get(R.string.ui_room_complete_tap_stop_and_review)

    /**
     * Walls closed, floor still hatched on the map ([CaptureChrome.complete]): never "Room
     * complete" over a floor the map says is still to scan.
     */
    val FLOOR_LEFT: String get() = strings.get(R.string.ui_walls_done_now_walk_over_the_hatched_floor)

    /** A depth scan getting no usable depth: the true cause of a count stuck at zero. */
    val COACH_NO_DEPTH: String get() = strings.get(R.string.ui_no_depth_yet_keep_the_lens_clear_and_move_slowly)

    /** The same, once the scan has points: depth came, then stopped — never "yet". */
    val COACH_DEPTH_LOST: String get() = strings.get(R.string.ui_depth_lost_keep_the_lens_clear_and_move_slowly)

    /** Standing still with nothing new: the scan waits on the phone. */
    val COACH_STILL: String get() = strings.get(R.string.ui_move_the_phone_to_scan_more)

    /** A wall still missing while nothing new comes: plain walls give ARCore little to hold. */
    val COACH_BLANK_WALL: String get() = strings.get(R.string.ui_plain_wall_get_closer_at_an_angle_with_a_corner_in_view)

    /** Nothing new while a wall is missing, the phone looking at the floor or the ceiling. */
    val COACH_FACE_WALLS: String get() = strings.get(R.string.ui_raise_the_phone_to_the_walls)

    /** Before the first frame tracks: the scan starts by itself, as soon as AR is ready. */

    /**
     * The turn to the part of the room no wall was seen on yet ([ScanGuide.cue]). It names the
     * dashed line the live view draws on the floor there, which nothing else explained (QA
     * 2026-10-22, remark 4); behind the phone, that line is out of view.
     */
    fun turnHint(turn: ScanTurn): String = when (turn) {
        ScanTurn.Left -> strings.get(R.string.ui_turn_left_no_wall_yet_at_the_dashed_line)
        ScanTurn.Right -> strings.get(R.string.ui_turn_right_no_wall_yet_at_the_dashed_line)
        ScanTurn.Behind -> strings.get(R.string.ui_turn_around_no_wall_seen_behind_you_yet)
        ScanTurn.Ahead -> strings.get(R.string.ui_sweep_ahead_no_wall_yet_at_the_dashed_line)
    }

    /**
     * The guide's line ([ScanGuidance.hint]): the turn to the target and how far it is, in the
     * floor plan's units under [locale] ([scanPathLength]) — the gap no wall stands on yet
     * ([turnHint] once there), or the part Fix now is filling in ([FIX_AHEAD] once there). The
     * line shows each stride ([ScanGuide.STEP_M]); a screen reader hears it through the coaching
     * line's live region at [GuideSpeech]'s pace — a new side at once, a new distance every 3 s at most.
     */
    fun guideHint(hint: ScanGuideHint, locale: Locale = strings.locale): String {
        val away = hint.metres?.let { scanPathLength(it, locale) }
        if (!hint.fix) {
            return when {
                away == null -> turnHint(hint.turn)
                hint.turn == ScanTurn.Ahead -> strings.get(R.string.ui_walk_1_s_ahead_no_wall_yet_at_the_dashed_line , away)
                hint.turn == ScanTurn.Behind -> strings.get(R.string.ui_turn_around_no_wall_seen_behind_you_yet_1_s_away , away)
                else -> strings.get(R.string.ui_1_s_no_wall_yet_at_the_dashed_line_2_s_away , turnWord(hint.turn), away)
            }
        }
        return when (hint.turn) {
            ScanTurn.Ahead -> if (away == null) FIX_AHEAD else strings.get(R.string.ui_walk_1_s_ahead_to_the_part_to_fix , away)
            ScanTurn.Behind -> strings.get(R.string.ui_turn_around_the_part_to_fix_is_behind_you) + (away?.let { strings.get(R.string.ui_1_s_away , it) } ?: "")
            else -> if (away == null) strings.get(R.string.ui_1_s_to_the_part_to_fix , turnWord(hint.turn)) else strings.get(R.string.ui_1_s_the_part_to_fix_is_2_s_away , turnWord(hint.turn), away)
        }
    }

    private fun turnWord(turn: ScanTurn) = if (turn == ScanTurn.Left) strings.get(R.string.ui_turn_left) else strings.get(R.string.ui_turn_right)

    /** At the part to fix, facing it: its amber frame says the rest. */
    val FIX_AHEAD: String get() = strings.get(R.string.ui_the_part_to_fix_is_ahead_fill_the_amber_frame)

    /**
     * The phone faces a wall drawn only where the scan saw it ([io.github.sceneview.demo.demos.internal.WallExtent]):
     * walking along it is what finishes it (QA 2026-10-22, remark 3).
     */
    val WALL_TO_FINISH: String get() = strings.get(R.string.ui_walk_along_this_wall_to_finish_it)

    /**
     * The gauge, said aloud: `Room 72 % scanned`, the room's scan done so far
     * ([ScanGuide.completion]), named so it is never read as the floor covered (#4734).
     */
    fun completion(share: Float): String = strings.get(R.string.ui_room_1_s_scanned , (share.coerceIn(0f, 1f) * PERCENT).toInt())

    private val PERCENT = 100

    // The next step of a room's scan, from the walls recognised so far (#4540 live walls).
    val WALLS_FIRST: String get() = strings.get(R.string.ui_point_at_a_wall_and_sweep_along_it)
    val WALLS_NEXT: String get() = strings.get(R.string.ui_turn_to_the_next_wall)
    val WALLS_FOLLOW: String get() = strings.get(R.string.ui_follow_the_walls_round_the_room)
    val WALLS_CLOSE: String get() = strings.get(R.string.ui_keep_going_round_then_tap_stop_and_review)

    /** The guidance line of a room's scan once it can see walls: what to do next, in a few words. */
    fun wallGuide(walls: Int): String = when {
        walls <= 0 -> WALLS_FIRST
        walls == 1 -> WALLS_NEXT
        walls < ScanGuide.ROOM_WALLS -> WALLS_FOLLOW
        else -> WALLS_CLOSE
    }

    /** The capture's one count, from zero and never against a cap: `124,300 points captured`. */
    fun pointsCaptured(points: Int): String {
        val n = points.coerceAtLeast(0)
        return strings.get(
            R.string.ui_1_s_2_s_captured, ArDebugFormat.count(n, strings.locale),
            label(n, strings.get(R.string.ui_point), strings.get(R.string.ui_points_2)),
        )
    }

    /**
     * The save in progress, with what it is doing (#4719): `Fusing 261k points…`, the capture's
     * own count; [SAVING] when it has none to tell.
     */
    fun fusing(points: Int): String =
        if (points <= 0) SAVING else strings.get(R.string.ui_fusing_1_s_2_s , figure(points), label(points, strings.get(R.string.ui_point), strings.get(R.string.ui_points_2)))

    /** What the review says about the capture so far: `124,300 points · 42 photos · 0:42`. */
    fun reviewFigures(points: Int, photos: Int, clock: String): String {
        val parts = mutableListOf(
            strings.get(
                R.string.ui_1_s_2_s_2, ArDebugFormat.count(points.coerceAtLeast(0), strings.locale),
                label(points, strings.get(R.string.ui_point), strings.get(R.string.ui_points_2)),
            ),
        )
        if (photos > 0) parts += strings.get(
            R.string.ui_1_s_2_s_2, ArDebugFormat.count(photos, strings.locale),
            label(photos, strings.get(R.string.ui_photo), strings.get(R.string.ui_photos)),
        )
        parts += clock
        return parts.joinToString(" · ")
    }

    /**
     * The one coaching line under the capture, or `null` when a card speaks instead. Tracking loss
     * first, then a full map, then the photo limit while its one notice lasts ([photoLimitReached]
     * is that notice, not the lasting state, #4717), then what the user can act on — a surface
     * with no usable depth ([depthStarved], before texture: a starved depth gate looks like a
     * blank surface, #4540), with too little texture ([lowTexture]), moving too fast — then the dense map's
     * "Adjusting detail", then the [coach]'s "nothing new" (#4631) and "standing still", then the
     * plain advice. "Nothing new" never shows while the scan's points keep rising
     * ([pointsRising]): the scan adds to the room, and the top line says it is working. A scan
     * that already [hasPoints] says its depth was lost, not that none came yet.
     */
    @Suppress("LongParameterList") // one flag per cause the line can speak of
    fun coaching(
        phase: ScanPhase,
        trackingLost: Boolean,
        photoLimitReached: Boolean,
        detail: ScanDetail = ScanDetail.Fine,
        coach: ScanCoach.Line? = null,
        lowTexture: Boolean = false,
        depthStarved: Boolean = false,
        pointsRising: Boolean = false,
        hasPoints: Boolean = false,
    ): String? = when (phase) {
        ScanPhase.Scanning -> when {
            trackingLost -> TRACKING_LOST
            detail == ScanDetail.Full -> SCAN_FULL
            photoLimitReached -> FULL
            depthStarved -> if (hasPoints) COACH_DEPTH_LOST else COACH_NO_DEPTH
            lowTexture -> COACH_LOW_TEXTURE
            coach == ScanCoach.Line.Slower -> COACH_SLOWER
            detail == ScanDetail.Adjusting -> ADJUSTING_DETAIL
            coach == ScanCoach.Line.NothingNew && !pointsRising -> COACH_NOTHING_NEW
            coach == ScanCoach.Line.Still -> COACH_STILL
            else -> COACH_SCANNING
        }
        ScanPhase.Paused -> COACH_PAUSED
        else -> null
    }

    /** `1` → `1 photo`, `12` → `12 photos`: the figure's label follows its value. */
    fun label(count: Int, one: String, many: String): String = if (count == 1) one else many

    /**
     * A figure of the Record screen, in full up to `9,999` and compact past it (`12k`), so three
     * of them in the display size fit a phone's width side by side.
     */
    fun figure(value: Int): String =
        if (value < COMPACT_FROM) ArDebugFormat.count(value.coerceAtLeast(0), strings.locale) else ArDebugFormat.compactCount(value, strings.locale)

    private val COMPACT_FROM = 10_000
}
