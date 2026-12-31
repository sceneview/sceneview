package io.github.sceneview.ar.recording

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.RecordingConfig
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import com.google.ar.core.Track
import com.google.ar.core.exceptions.RecordingFailedException
import com.google.ar.core.exceptions.SessionNotPausedException
import io.github.sceneview.ar.OwedCamera
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.arcore.isClosedSession
import io.github.sceneview.ar.arcore.readUnlessClosed
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.util.EnumSet
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * Compose-friendly helper that records the full state of an [ARSceneView][io.github.sceneview.ar.ARSceneView]'s
 * underlying ARCore [Session] into an MP4 file.
 *
 * ### What ARCore actually records
 *
 * `Session.startRecording(RecordingConfig)` captures **everything** the session sees: the
 * camera image stream, IMU data, depth (if enabled), light estimation, plane updates,
 * anchors, augmented images, and the rest. The resulting MP4 is not a normal video — it is a
 * full session dataset that can be replayed 1:1 with [Session.setPlaybackDataset].
 *
 * ### Why this exists
 *
 * Recording / playback is the single most useful debugging tool ARCore offers: capture a real
 * outdoor / on-site session once, then iterate at the desk against the recording. Combined
 * with the [RerunBridge][io.github.sceneview.ar.rerun.RerunBridge], a recording becomes the
 * deterministic input of a Rerun-driven debugging loop. It also makes deterministic AR tests
 * possible: ship a fixture recording with the test suite and rerun it on every CI.
 *
 * ### Usage
 *
 * ```kotlin
 * val recorder = rememberARRecorder()
 * ARSceneView(
 *     onSessionUpdated = { session, frame -> recorder.attach(session) },
 *     content = { /* … */ }
 * )
 * Button(onClick = { recorder.start(File(context.getExternalFilesDir("ar-recordings"), "session.mp4")) }) {
 *     Text("Record")
 * }
 * Button(onClick = { recorder.stop() }) { Text("Stop") }
 * ```
 *
 * The recorder is non-fatal: any [RecordingFailedException] thrown by ARCore is captured into
 * [errorMessage] and surfaced via the [State.ERROR] state. The session itself keeps running.
 *
 * ### Threading
 *
 * Call recorder methods on the main thread, where `ARSceneView` updates its session.
 * A resolution change synchronously pauses the camera and resumes it only if it was running. Before `start` or
 * `stop` changes the camera config, close all images acquired from the session (including
 * `Frame.acquireCameraImage()`); ARCore cannot resume with an old image still open. The
 * recorder does not own those images and cannot release them on the caller's behalf. Call
 * after image-processing `use` blocks have completed, rather than from inside one. If an image is
 * still open, the picture stops, [errorMessage] says so, and `ARSceneView` switches the camera on
 * again once the image is closed.
 *
 * That pause and that resume call the app's `onSessionPaused` and `onSessionResumed`, from inside
 * [start] or [stop]. An app that starts or stops the recorder from those callbacks is safe: a
 * nested call leaves the camera alone, and the outer call finishes its work.
 *
 * @see com.google.ar.core.Session.startRecording
 * @see com.google.ar.core.Session.stopRecording
 * @see com.google.ar.core.Session.setPlaybackDataset
 */
public class ARRecorder {

    /** Lifecycle states for the recorder. */
    public enum class State {
        /** No recording in progress. */
        IDLE,

        /**
         * A take is open: it started, and the app has not called [stop] yet.
         *
         * ARCore writes to [recordingFile] until the session pauses (the app leaves the screen,
         * the phone locks). That ends the file, and the recording does not go on when the session
         * resumes. The state stays [RECORDING] all the same, so the app still offers its Stop
         * button and [stop] returns the file: no take is lost to a phone call. To end the take
         * as the app leaves, call [stop] from `onSessionPaused`.
         */
        RECORDING,

        /**
         * The last [start] / [stop] call failed for a reason that is NOT a disk I/O fault —
         * typically a [RecordingFailedException] thrown because the session was in playback
         * mode, the config was invalid, or the dataset path was unwriteable at the OS level.
         * See [errorMessage] for details.
         */
        ERROR,

        /**
         * ARCore reported a disk I/O fault during recording — typically a full disk, an
         * unmounted external storage card, or a permission failure on the target [recordingFile].
         * Distinguished from [ERROR] so apps can offer the user a "clear cache and retry"
         * action instead of a generic retry. [stop] returns the file with what was written before
         * the fault, or `null` if ARCore could not close it. Surface mapped from ARCore's
         * [com.google.ar.core.RecordingStatus.IO_ERROR] (#1770).
         */
        IO_ERROR,
    }

    /**
     * Opaque handle returned by [addTrack] that pairs the track's UUID with its MIME type so
     * [recordTrack] can write data into the correct MP4 stream (#1770).
     *
     * Per Google's recording-with-extra-data flow, callers register a custom data track BEFORE
     * [start], then call [recordTrack] from `onSessionUpdated` to write annotation data
     * (ML detections, ground truth, custom sensor packets) into the same MP4 alongside the
     * camera image + IMU + ARCore data. The MP4 can later be replayed via
     * [ARSceneView][io.github.sceneview.ar.ARSceneView]'s `playbackDataset` parameter and the
     * data accessed through `Frame.getUpdatedTrackData(uuid)`.
     *
     * @property uuid The user-chosen UUID that identifies this track (used by
     *   `Frame.getUpdatedTrackData(uuid)` on the playback side).
     * @property mimeType The MP4 sample-description MIME type for the track (e.g.
     *   `"application/text"` for JSON detections, `"application/octet-stream"` for binary).
     */
    public data class TrackHandle(val uuid: UUID, val mimeType: String)

    /** What ARCore does, and what is left to undo. [isTakeOpen] is what the app sees. */
    private sealed interface Lifecycle {
        data object Idle : Lifecycle
        data class Recording(val session: Session, val originalConfig: CameraConfig?) : Lifecycle
        data class RestorePending(val session: Session, val originalConfig: CameraConfig) : Lifecycle
    }

    private data class Failure(val state: State, val message: String)

    private var sessionRef: Session? = null
    private var lifecycle: Lifecycle by mutableStateOf(Lifecycle.Idle)
    private var failure: Failure? by mutableStateOf(null)
    private var _recordingFile by mutableStateOf<File?>(null)

    /**
     * The app started a take and has not called [stop]. A pause, or another session, ends ARCore's
     * recording before that: going back to [State.IDLE] there would take the Stop button away
     * before the app has saved its file.
     */
    private var isTakeOpen by mutableStateOf(false)

    /** ARCore could not write the whole file: [stop] does not return it. */
    private var isFileLost = false

    /** A camera change is pausing and resuming the session, and with it calling the app back. */
    private var isChangingCamera = false

    /** The session that a camera change paused, until it runs again. */
    private var pausedSession: Session? = null

    /** Current recorder state. Backed by a Compose `MutableState` — recompose-aware. */
    public val state: State
        get() = failure?.state
            ?: if (isTakeOpen || lifecycle is Lifecycle.Recording) State.RECORDING else State.IDLE

    /**
     * The file currently being written (when [state] is [State.RECORDING]) or the most
     * recent file written (after [stop]). `null` until [start] succeeds.
     */
    public val recordingFile: File?
        get() = _recordingFile

    /**
     * Human-readable error details, populated in [State.ERROR] or [State.IO_ERROR].
     * Cleared on the next successful [start] or [clearError].
     */
    public val errorMessage: String?
        get() = failure?.message

    /**
     * Bind the recorder to an ARCore [Session]. Call this from `onSessionUpdated` (or any
     * place where you have a live session reference) — passing the same session repeatedly
     * is a no-op, so wiring it on every frame is fine. A replacement finalizes the old
     * recording and restores its camera config if the old session is still open; [stop] then
     * returns the file.
     *
     * Without an attached session, [start] returns `false` and transitions to [State.ERROR].
     *
     * **Prefer [recordFrame].** This stateful split between `attach` + `start` was the only
     * AR side-channel in the codebase that didn't pass the session in per call —
     * [io.github.sceneview.ar.rerun.RerunBridge] uses the stateless `logFrame(session, frame)`
     * pattern. Mismatch noted in audit #876; the new [recordFrame] / [start] (Session, File)
     * overloads bring `ARRecorder` in line.
     */
    @Deprecated(
        "Prefer the stateless recordFrame(session) — passes the session per call (matches " +
            "RerunBridge.logFrame). attach() will be removed in v5.",
        ReplaceWith("recordFrame(session)"),
    )
    public fun attach(session: Session) {
        bindSession(session)
    }

    /**
     * Bind the latest session and observe native recording completion or I/O failure.
     * A replacement ends the previous recording. A recording that ARCore ended by itself stays
     * [State.RECORDING] until [stop], which returns its file and restores any pending camera
     * config outside frame processing.
     */
    public fun recordFrame(session: Session) {
        bindSession(session)
        if (lifecycle is Lifecycle.Recording) reconcileRecordingStatus(session)
    }

    private fun reconcileRecordingStatus(
        session: Session,
        status: RecordingStatus? = readUnlessClosed(isClosedSession(session), null) { session.recordingStatus },
    ) {
        val recording = lifecycle as? Lifecycle.Recording ?: return
        if (recording.session !== session) return
        if (isClosedSession(session)) {
            lifecycle = Lifecycle.Idle
            return
        }
        when (status) {
            RecordingStatus.NONE -> finishRecording(recording)
            RecordingStatus.IO_ERROR -> {
                // ARCore does not document whether IO_ERROR releases its recorder. If it does, this
                // is a no-op; if not, it closes the file on what was written before the fault, and
                // the next start() is not refused as a second recording.
                stopNativeRecording(session)?.let {
                    logWarning("The file of the failed recording could not be closed: ${it.message}")
                    isFileLost = true
                }
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                    finishRecording(recording)
                    isTakeOpen = false
                    val message = "Recording I/O error — disk full, storage detached, or permission revoked."
                    failure = Failure(State.IO_ERROR, failure?.let { "${it.message}. $message" } ?: message)
                }
            }
            else -> Unit
        }
    }

    /** Returns ARCore's failure to write the whole file, or `null` once the file is ready to read. */
    private fun stopNativeRecording(session: Session): Exception? = try {
        session.stopRecording()
        null
    } catch (e: Exception) {
        e
    }

    private fun finishRecording(recording: Lifecycle.Recording) {
        lifecycle = recording.originalConfig?.let {
            Lifecycle.RestorePending(recording.session, it)
        } ?: Lifecycle.Idle
    }

    /**
     * Finish recording and restore the camera before releasing the session reference. [stop]
     * still returns the file afterwards.
     */
    public fun detach() {
        bindSession(null)
    }

    private fun bindSession(session: Session?) {
        // The session that a camera change pauses is not going away: keep it for stop().
        if (isChangingCamera || sessionRef === session) return
        finishTake()
        lifecycle = Lifecycle.Idle
        sessionRef = session
    }

    // ── Custom data tracks (ML annotations, ground truth, sensor packets) — #1770 ────────────

    /**
     * Pending custom data tracks registered by [addTrack]. Drained into [RecordingConfig] in
     * [startInternal] before `session.startRecording()` runs — ARCore mandates the
     * `addTrack` call happen BEFORE `startRecording`, not after.
     */
    private val pendingTracks = AtomicReference<List<TrackHandle>>(emptyList())

    /**
     * Register a custom data track to be written into the next recording's MP4 (#1770).
     *
     * Wraps ARCore's [RecordingConfig.addTrack] + [com.google.ar.core.Frame.recordTrackData]
     * flow — the official way to ship side-channel data (ML detections, ground truth boxes,
     * custom sensor packets) inside the recording. On playback, the data is accessible via
     * `Frame.getUpdatedTrackData(handle.uuid)`.
     *
     * **Call BEFORE [start].** ARCore rejects new tracks once a recording is in progress.
     * Calling after [start] returns the same handle but the track will only take effect on the
     * next recording session. The handle is safe to retain across recordings — re-registering
     * the same UUID/MIME pair is idempotent.
     *
     * **Bounded to [MAX_PENDING_TRACKS] entries (#1845).** A caller that accidentally wires
     * `addTrack(UUID.randomUUID(), …)` into a recomposing block would otherwise leak handle
     * entries indefinitely — idempotent dedup is keyed on UUID equality, but unique UUIDs
     * bypass the check. Past the limit, [addTrack] raises [IllegalStateException] so the leak
     * surfaces at the call site instead of as a confusing native error at [start]. Use
     * [clearTracks] to drop registered tracks between recordings if your app needs a flexible
     * track schema. The default cap of 64 is well above ARCore's practical limit (the MP4 box
     * carries each track in its own sample-description entry — adding hundreds is a sign of
     * a programming error, not a legitimate use case).
     *
     * @param uuid The UUID that identifies this track. Must be unique within a recording.
     *   Re-use the same UUID on the playback side via `Frame.getUpdatedTrackData(uuid)`.
     * @param mimeType MP4 sample-description MIME type. Common choices:
     *   `"application/text"` for UTF-8 JSON, `"application/octet-stream"` for binary blobs.
     * @return A [TrackHandle] to pass to [recordTrack].
     * @throws IllegalStateException if more than [MAX_PENDING_TRACKS] distinct UUIDs have been
     *   registered without an intervening [clearTracks] or [stop] call.
     */
    public fun addTrack(uuid: UUID, mimeType: String): TrackHandle {
        val handle = TrackHandle(uuid, mimeType)
        // Idempotent: if the caller calls addTrack twice with the same uuid+mimeType, keep
        // only one entry — avoids native-side duplicate-key errors when the user accidentally
        // wires addTrack into a recomposing block.
        pendingTracks.updateAndGet { current ->
            when {
                current.any { it.uuid == uuid } -> current
                current.size >= MAX_PENDING_TRACKS -> throw IllegalStateException(
                    "ARRecorder.addTrack: refusing to register more than $MAX_PENDING_TRACKS " +
                        "custom data tracks (#1845). Likely cause: addTrack(UUID.randomUUID(), …) " +
                        "wired into a recomposing block — every recomposition leaks a new " +
                        "TrackHandle. Call clearTracks() between recordings or hoist the UUID " +
                        "out of the composition."
                )
                else -> current + handle
            }
        }
        return handle
    }

    /**
     * Drop every track previously registered via [addTrack] (#1845).
     *
     * Use between recordings when the track schema changes (e.g. a new ML model with a
     * different annotation MIME type) — without this, the next recording would carry both
     * the stale and the new tracks, and old [TrackHandle] instances would still be considered
     * "owned" by the recorder. Also useful in tests to reset state between runs.
     *
     * Has no effect on the underlying ARCore session — only the in-memory registry is
     * cleared. Existing recordings in progress are unaffected; the call is safe to make at
     * any [state]. Idempotent.
     */
    public fun clearTracks() {
        pendingTracks.set(emptyList())
    }

    /**
     * Write a single packet of data to a previously-registered custom track at the timestamp
     * of [frame] (#1770).
     *
     * Wraps [com.google.ar.core.Frame.recordTrackData]. Call from `onSessionUpdated` with the
     * frame parameter ARCore passes in — that's the live frame whose timestamp the packet
     * gets stamped with.
     *
     * No-op (returns `false`) when [handle] was not registered via [addTrack] or ARCore is not
     * recording, a take cut short by a pause included (the track-data write would land in the
     * abyss; we skip the JNI call to keep the contract clear). A refused second [start] does not
     * interrupt the packets.
     *
     * @param handle A handle returned by [addTrack].
     * @param frame The current ARCore frame from `onSessionUpdated`.
     * @param data The packet payload. ARCore copies the bytes synchronously, so the buffer
     *   may be reused immediately after this call returns.
     * @return `true` if the write was issued to ARCore; `false` otherwise.
     */
    public fun recordTrack(
        handle: TrackHandle,
        frame: com.google.ar.core.Frame,
        data: ByteBuffer,
    ): Boolean {
        val recording = lifecycle as? Lifecycle.Recording ?: return false
        if (isClosedSession(recording.session)) return false
        // Handle ownership validation (#1845): the docstring promises a no-op when the handle
        // was not registered via [addTrack], but the implementation previously skipped this
        // check and forwarded the call to ARCore. ARCore raises an opaque error for an
        // unknown UUID — and worse, on a cross-recorder reuse (caller passes a [TrackHandle]
        // produced by a different [ARRecorder] instance) the write would land in whichever
        // recorder happened to be active. Validate that the UUID is in this recorder's
        // [pendingTracks] before issuing the JNI call.
        if (pendingTracks.get().none { it.uuid == handle.uuid }) {
            logWarning("recordTrack(${handle.uuid}) skipped — track not registered via addTrack")
            return false
        }
        return try {
            frame.recordTrackData(handle.uuid, data)
            true
        } catch (e: Exception) {
            logWarning("recordTrack(${handle.uuid}) failed: ${e.message}")
            false
        }
    }

    /**
     * Begin recording the attached session into [file]. The parent directory is created if
     * it doesn't already exist.
     *
     * Recording cannot run while the session is in playback mode — if it is, this returns
     * `false` and transitions to [State.ERROR].
     *
     * @param file               Absolute path of the destination MP4. Passed to
     *                           [RecordingConfig.setMp4DatasetFilePath] (no scoped-storage /
     *                           [android.net.Uri] wrapping needed).
     * @param recordingRotation  Optional `Surface.ROTATION_*` constant encoding the clockwise,
     *                           sensor-relative rotation that makes the recorded camera image
     *                           upright — not the display's own rotation. For a back-facing
     *                           camera, read [android.hardware.camera2.CameraCharacteristics.SENSOR_ORIENTATION]
     *                           for the ARCore camera and compute
     *                           `(sensorOrientation - displayDegrees + 360) % 360`, snap to the
     *                           nearest multiple of 90, then map `0`/`90`/`180`/`270` back to
     *                           `Surface.ROTATION_0`/`90`/`180`/`270`. The value is converted to
     *                           degrees by [surfaceRotationToDegrees] before it is passed to
     *                           [RecordingConfig.setRecordingRotation]. Passing the raw display
     *                           rotation produces a sideways recording on most phones, whose
     *                           sensor orientation is 90°. See `recordingSurfaceRotation` in
     *                           `samples/android-demo/.../ARRecordingLibrary.kt` for a worked
     *                           example. Default `null` keeps ARCore's default of 0.
     * @param recordingResolution Optional target CPU-image resolution for the recording. ARCore
     *                           writes the **CPU image stream** into the MP4, whose default is
     *                           the lowest-resolution config the device exposes (often 640×480 on
     *                           Pixels). Pass e.g. `Size(1920, 1080)` to record at 1080p — the
     *                           recorder picks the supported 30 FPS [CameraConfig] of the camera
     *                           in use, back or front, whose pixel count is closest to the request.
     *                           `null` (default) leaves the session's existing camera config
     *                           untouched. See #1065. ARCore warns that changing the config, here
     *                           and again in [stop], can leave tracking paused for good on some
     *                           devices when anchors are in place: detach them first.
     *
     * Returns `true` if recording started, `false` if no session is attached, a recording is
     * already active, the session is in playback mode, or ARCore refused the start. On failure,
     * [state] is set to [State.ERROR] and [errorMessage] holds the reason. Called back from
     * `onSessionPaused` or `onSessionResumed` while another [start] or [stop] changes the camera,
     * it returns `false` and reports no error: the outer call goes on.
     */
    public fun start(
        file: File,
        recordingRotation: Int? = null,
        recordingResolution: Size? = null,
    ): Boolean {
        val session = sessionRef
        if (session == null) {
            reportFailure("no AR session attached — call recordFrame(session) first")
            return false
        }
        return startInternal(session, file, recordingRotation, recordingResolution)
    }

    /**
     * Stateless variant: pass the session explicitly. Equivalent to calling
     * [recordFrame] then [start], minus the runtime "no session attached" failure mode.
     * Mirrors the side-channel shape of
     * [io.github.sceneview.ar.rerun.RerunBridge.logFrame] which also takes the session per
     * call. Once a session is published this way, every subsequent [stop] uses the same
     * reference until [detach] is called or a new session is published.
     *
     * @param recordingResolution Optional target CPU-image resolution — see the [start] overload
     *                            above. `null` (default) keeps the session's camera config as-is.
     */
    public fun start(
        session: Session,
        file: File,
        recordingRotation: Int? = null,
        recordingResolution: Size? = null,
    ): Boolean {
        bindSession(session)
        return startInternal(session, file, recordingRotation, recordingResolution)
    }

    private fun startInternal(
        session: Session,
        file: File,
        recordingRotation: Int?,
        recordingResolution: Size?,
    ): Boolean {
        // An app that records from onSessionResumed calls back here from inside the resume of its
        // own camera change. Changing the camera again would resume again, and never end.
        if (isChangingCamera) return false
        if (isClosedSession(session)) {
            lifecycle = Lifecycle.Idle
            reportFailure("Cannot record a closed AR session")
            return false
        }
        return try {
            val nativeStatus = session.recordingStatus
            reconcileRecordingStatus(session, nativeStatus)
            if (nativeStatus == RecordingStatus.OK) {
                reportFailure("Cannot start: already recording — call stop() first")
                return false
            }
            if ((session as? ARSession)?.pendingHostPause != null) {
                reportFailure("Cannot start while the session is pausing")
                return false
            }
            if (session.playbackStatus != PlaybackStatus.NONE) {
                restoreCameraConfig()
                reportFailure("Cannot record while session is in playback mode")
                return false
            }
            file.parentFile?.mkdirs()
            // ARCore writes the CPU image stream into the MP4 — its default is the
            // lowest-resolution config the device exposes (often 640×480 on Pixels, #1065).
            // When the caller asked for a specific resolution, swap in the closest-matching
            // 30 FPS config of the same camera BEFORE startRecording(). The setter requires
            // a PAUSED session, even when it has already been configured by ARSceneView.
            // A take that a pause ended leaves its config in place until now: the same resolution
            // again needs no camera restart, and another one needs a single restart.
            val newConfig = recordingResolution?.let { selectCameraConfig(session, it) }
            if (newConfig == null) {
                if (!restoreCameraConfig()) return false
            } else if (!sameCameraConfig(session.cameraConfig, newConfig)) {
                val original = (lifecycle as? Lifecycle.RestorePending)?.originalConfig
                    ?: session.cameraConfig
                changeCameraConfig(session, newConfig) {
                    // Save only after the setter succeeds, but before resume: a
                    // failed resume must also roll back this successful swap.
                    lifecycle = if (sameCameraConfig(original, newConfig)) {
                        Lifecycle.Idle
                    } else {
                        Lifecycle.RestorePending(session, original)
                    }
                }
            }
            check(!isClosedSession(session)) { "Session closed during camera configuration" }
            val config = RecordingConfig(session)
                .setMp4DatasetFilePath(file.absolutePath)
                .setAutoStopOnPause(true)
            // ARCore expects the clockwise, sensor-relative rotation that makes the recorded
            // camera image upright, in degrees. Callers encode that angle as a
            // Surface.ROTATION_* constant (ordinal 0/1/2/3); convert it to 0/90/180/270 before
            // the ARCore call. The raw display rotation is not this value and is sideways on
            // most phones, whose camera sensor orientation is 90° (#1648, #3915).
            recordingRotation?.let { config.setRecordingRotation(surfaceRotationToDegrees(it)) }
            // Wire any custom data tracks registered via addTrack() into the recording config
            // BEFORE startRecording(). ARCore mandates addTrack happen pre-start (#1770).
            for (handle in pendingTracks.get()) {
                config.addTrack(
                    Track(session)
                        .setId(handle.uuid)
                        .setMimeType(handle.mimeType)
                )
            }
            session.startRecording(config)
            val original = (lifecycle as? Lifecycle.RestorePending)?.originalConfig
            isFileLost = false
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                lifecycle = Lifecycle.Recording(session, original)
                isTakeOpen = true
                _recordingFile = file
                failure = null
            }
            true
        } catch (e: Exception) {
            reportFailure(e.message ?: e::class.java.simpleName)
            restoreCameraConfig()
            false
        }
    }

    /**
     * End the take, restore the previous camera config and return the last recording file.
     *
     * The file is returned however the recording ended: here, by a pause of the session, or by an
     * I/O error, with what ARCore had written until then. Returns `null` when ARCore could not
     * write the whole file. A camera config that cannot be restored is reported in [errorMessage],
     * but does not hold the file back.
     *
     * Check `file.length() > 0` before you offer a take that a pause ended: ARCore closes that file
     * by itself and does not report a failure, so it can be incomplete.
     */
    public fun stop(): File? {
        val wasTakeOpen = isTakeOpen
        isTakeOpen = false
        // Called back by a camera change, from the app's onSessionPaused or onSessionResumed: ARCore
        // is not recording. Hand over a take still open, but not the one the outer stop() returns.
        if (isChangingCamera) return _recordingFile.takeIf { wasTakeOpen && !isFileLost }
        finishTake()
        return _recordingFile.takeUnless { isFileLost }
    }

    /** Ends ARCore's recording, if it still runs, then restores the camera config. */
    private fun finishTake() {
        val session = sessionRef ?: return
        if (isClosedSession(session)) {
            lifecycle = Lifecycle.Idle
            return
        }
        val recording = lifecycle as? Lifecycle.Recording
        if (recording != null) {
            reconcileRecordingStatus(session)
            if (lifecycle is Lifecycle.Recording) {
                val stopFailure = stopNativeRecording(session)
                isFileLost = stopFailure != null
                if (stopFailure == null) {
                    finishRecording(recording)
                } else {
                    reportFailure(stopFailure.message ?: stopFailure::class.java.simpleName)
                    reconcileRecordingStatus(session)
                    // A pause for restoration also auto-stops a recording that survived stop().
                    if (recording.originalConfig != null) finishRecording(recording)
                }
            }
        }
        restoreCameraConfig()
    }

    private fun reportFailure(message: String) {
        logWarning(message)
        val previous = failure
        if (previous == null) {
            failure = Failure(State.ERROR, message)
        } else if (message !in previous.message) {
            failure = previous.copy(message = "${previous.message}. $message")
        }
    }

    private fun restoreCameraConfig(): Boolean {
        val pending = lifecycle as? Lifecycle.RestorePending ?: return reopenCamera()
        val session = pending.session
        if (isClosedSession(session)) {
            lifecycle = Lifecycle.Idle
            return true
        }
        try {
            if (!sameCameraConfig(session.cameraConfig, pending.originalConfig)) {
                changeCameraConfig(session, pending.originalConfig) {
                    lifecycle = Lifecycle.Idle
                }
            } else {
                lifecycle = Lifecycle.Idle
            }
        } catch (e: Exception) {
            if (e is SessionNotPausedException && (session as? ARSession)?.isResumed == false) {
                // onSessionPaused of a session being closed: ARCore pauses it after that callback.
                // Its camera config goes away with it.
                lifecycle = Lifecycle.Idle
                return true
            }
            if (lifecycle is Lifecycle.Idle) {
                // The config is back, but the resume failed: up to reopenCamera().
                logWarning("Resuming after the camera config change failed: ${e.message}")
            } else {
                reportFailure("Restoring camera config failed: ${e.message}")
                // A failed pause may leave the previous native recording active.
                if (readUnlessClosed(isClosedSession(session), null) { session.recordingStatus } == RecordingStatus.OK) {
                    lifecycle = Lifecycle.Recording(session, pending.originalConfig)
                }
            }
        }
        return reopenCamera() && lifecycle is Lifecycle.Idle
    }

    /**
     * Resumes the session that a camera change left paused. When ARCore refuses again, the app
     * still holds an image: `ARSceneView` goes on trying, see [OwedCamera]. An app that drives its
     * own [Session] learns it from [errorMessage], and resumes it.
     *
     * Returns `false` when the camera is still off.
     */
    private fun reopenCamera(): Boolean {
        val session = pausedSession ?: return true
        pausedSession = null
        val refusal = resumeCamera(session) ?: return true
        reportFailure("The camera did not restart: ${refusal.message ?: refusal::class.java.simpleName}")
        (session as? ARSession)?.owedCamera = OwedCamera { resumeCamera(session) }
        return false
    }

    /** Returns the refusal of ARCore, or `null` when [session] runs, or is closed. */
    private fun resumeCamera(session: Session): Exception? {
        if (isClosedSession(session) || (session as? ARSession)?.isResumed == true) return null
        // The resume calls the app back: a start() or stop() made from there leaves the camera alone.
        isChangingCamera = true
        return try {
            session.resume()
            null
        } catch (_: SessionNotPausedException) {
            null
        } catch (e: Exception) {
            logWarning("Resuming the camera failed: ${e.message}")
            // The app's onSessionResumed can throw as well, once the camera runs.
            e.takeUnless { (session as? ARSession)?.isResumed == true }
        } finally {
            isChangingCamera = false
        }
    }

    private fun changeCameraConfig(session: Session, config: CameraConfig, onChanged: () -> Unit) {
        isChangingCamera = true
        try {
            // Finish a deferred host pause through its arbiter; never resume a paused host.
            (session as? ARSession)?.pendingHostPause?.force("recording camera config")
            check(!isClosedSession(session)) { "Session closed during camera pause" }
            changeRecordingCameraConfig(
                isResumed = (session as? ARSession)?.isResumed,
                pause = {
                    if (!isClosedSession(session)) {
                        pausedSession = session
                        session.pause()
                    }
                },
                resume = {
                    if (!isClosedSession(session)) session.resume()
                    pausedSession = null
                },
                setCameraConfig = {
                    check(!isClosedSession(session)) { "Session closed during camera pause" }
                    session.cameraConfig = config
                },
                onChanged = onChanged,
            )
        } finally {
            isChangingCamera = false
        }
    }

    // ARCore returns distinct Java wrappers for the same native config. Image size alone
    // is insufficient: camera, GPU stream, frame rate and sensor modes must also match.
    private fun sameCameraConfig(a: CameraConfig, b: CameraConfig): Boolean = a === b ||
        (a.imageSize == b.imageSize && a.cameraId == b.cameraId &&
            a.textureSize == b.textureSize && a.fpsRange == b.fpsRange &&
            a.facingDirection == b.facingDirection && a.depthSensorUsage == b.depthSensorUsage &&
            a.stereoCameraUsage == b.stereoCameraUsage)

    /** Clear the last error, exposing the current recording state. */
    public fun clearError() {
        failure = null
    }

    /**
     * Query the [session] for the supported 30 FPS camera configs that face the same way as the
     * current one, and pick the one whose CPU image size best matches [requested]. Returns `null`
     * if ARCore exposes no matching config (degenerate device) so the caller leaves the existing
     * config untouched.
     *
     * The direction never changes: from the front to the back camera, a face scene loses its face,
     * and ARSceneView, which hears of the camera in `configure()` only, draws models inside out.
     *
     * The catch is narrowed to [RuntimeException] (#1845) so JVM [Error]s — OOM, stack
     * overflow, native crash — propagate; the runtime failure mode we want to absorb is a
     * JNI-backed [Session.getSupportedCameraConfigs] throwing on a session in an odd state,
     * which is always a [RuntimeException] in ARCore. A failure here must never abort the
     * recording — it just falls back to ARCore's default config.
     */
    private fun selectCameraConfig(session: Session, requested: Size): CameraConfig? =
        try {
            val filter = CameraConfigFilter(session)
                .setFacingDirection(session.cameraConfig.facingDirection)
                .setTargetFps(EnumSet.of(CameraConfig.TargetFps.TARGET_FPS_30))
            pickCameraConfig(session.getSupportedCameraConfigs(filter), requested)
        } catch (e: RuntimeException) {
            null
        }

    private fun logWarning(msg: String) {
        try { Log.w(TAG, msg) } catch (_: RuntimeException) { /* unit test stub */ }
    }

    public companion object {
        private const val TAG = "ARRecorder"

        /**
         * Maximum number of custom data tracks the recorder will accept before refusing further
         * [addTrack] calls (#1845).
         *
         * The cap exists to make a leaky-recomposition pattern observable at the call site:
         * a `addTrack(UUID.randomUUID(), …)` wired into a Composable block would otherwise
         * accumulate one new handle per recomposition. The MP4 sample-description box could
         * hold thousands, but a SceneView recording with that many channels is invariably a
         * programming error — see Google's recording-with-extra-data flow at
         * [https://developers.google.com/ar/develop/java/recording-and-playback].
         *
         * `64` is comfortably above any legitimate use case (typically 1-5 tracks for
         * detections / ground truth / sensor packets) and well below ARCore's own resource
         * ceiling.
         */
        public const val MAX_PENDING_TRACKS: Int = 64

        /**
         * Convert an `android.view.Display` rotation — a [Surface.ROTATION_0] … [Surface.ROTATION_270]
         * constant whose underlying ordinals are `0`/`1`/`2`/`3` — to the **degrees** value
         * (`0`/`90`/`180`/`270`) expected by ARCore's [RecordingConfig.setRecordingRotation].
         *
         * Passing the `Surface.ROTATION_*` ordinal straight through records a 90° physical
         * rotation as `1°`, so the dataset plays back sideways (#1648). Any unrecognised value
         * falls back to `0` — the same default ARCore uses when no rotation is set.
         *
         * Pure function — no ARCore session interaction — so the mapping is unit-testable.
         */
        @JvmStatic
        public fun surfaceRotationToDegrees(surfaceRotation: Int): Int = when (surfaceRotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }

        /**
         * Pick the [CameraConfig] from [configs] whose CPU [image size][CameraConfig.getImageSize]
         * is the closest match to [requested] (smallest absolute pixel-count difference). Ties are
         * broken towards the higher-resolution config, and a config exactly matching [requested]
         * always wins.
         *
         * Pure function — no ARCore session interaction — so the selection logic is unit-testable
         * against a mocked [Session.getSupportedCameraConfigs] result. Returns `null` for an empty
         * list so callers can leave the session's camera config untouched on a degenerate device.
         *
         * @see selectCameraConfig
         */
        @JvmStatic
        public fun pickCameraConfig(configs: List<CameraConfig>, requested: Size): CameraConfig? {
            if (configs.isEmpty()) return null
            val targetPixels = requested.width.toLong() * requested.height.toLong()
            return configs.minWithOrNull(
                compareBy<CameraConfig> { config ->
                    val size = config.imageSize
                    val pixels = size.width.toLong() * size.height.toLong()
                    kotlin.math.abs(pixels - targetPixels)
                }.thenByDescending { config ->
                    val size = config.imageSize
                    size.width.toLong() * size.height.toLong()
                },
            )
        }

        /**
         * Copy a recorded MP4 from app-private storage into the public **Downloads** collection
         * so it can be pulled via `adb pull /sdcard/Download/SceneView/<name>.mp4`, opened in
         * the Files app, or shared to Drive / cloud storage.
         *
         * Without this helper, recordings live in [Context.getExternalFilesDir] which is
         * sandboxed to the app — invisible to ADB and not selectable from any picker. The
         * canonical use case is the deterministic-AR-tests workflow: record a real session
         * once on a device, export it here, ship the MP4 as a fixture in
         * `src/androidTest/assets/ar-recordings/`, and replay it on every CI run via
         * [io.github.sceneview.ar.ARSceneView]'s `playbackDataset` parameter — no device with
         * AR hardware required for the regression run.
         *
         * On Android 10+ (API 29) uses [MediaStore.Downloads] and needs no runtime permission
         * for files this app authors. On older versions it falls back to the legacy public
         * Downloads directory; that path requires `WRITE_EXTERNAL_STORAGE` if your `minSdk` is
         * below 29, otherwise it relies on the legacy storage scope already granted.
         *
         * @param context      Any [Context] (application or activity).
         * @param recording    The MP4 file to export. Typically the value returned by [stop]
         *                     or [recordingFile].
         * @param displayName  Optional display name. Defaults to `recording.name`.
         * @param subdirectory Subfolder under `Downloads/`. Defaults to `"SceneView"`. Pass an
         *                     empty string to land directly in `Downloads/`.
         * @return The public content [Uri] (Q+) or `file:` Uri (P-) on success, or `null` if
         *         the copy failed.
         * @throws FileNotFoundException if [recording] does not exist.
         */
        @JvmStatic
        @JvmOverloads
        public fun exportToDownloads(
            context: Context,
            recording: File,
            displayName: String = recording.name,
            subdirectory: String = "SceneView",
        ): Uri? {
            if (!recording.isFile) {
                throw FileNotFoundException("Recording does not exist: ${recording.absolutePath}")
            }
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    exportViaMediaStore(context, recording, displayName, subdirectory)
                } else {
                    exportLegacy(recording, displayName, subdirectory)
                }
            } catch (e: Exception) {
                try { Log.w(TAG, "exportToDownloads failed: ${e.message}") } catch (_: RuntimeException) {}
                null
            }
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun exportViaMediaStore(
            context: Context, src: File, name: String, subdirectory: String,
        ): Uri? {
            val resolver = context.contentResolver
            val relativePath = if (subdirectory.isBlank()) {
                Environment.DIRECTORY_DOWNLOADS
            } else {
                "${Environment.DIRECTORY_DOWNLOADS}/$subdirectory"
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "video/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
                // IS_PENDING gates visibility until we close the OutputStream below — prevents
                // partial reads if the user opens the file picker mid-copy.
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                } ?: run {
                    resolver.delete(uri, null, null)
                    return null
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return uri
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }

        @Suppress("DEPRECATION")
        private fun exportLegacy(src: File, name: String, subdirectory: String): Uri {
            val downloads = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS,
            )
            val target = if (subdirectory.isBlank()) downloads else File(downloads, subdirectory)
            target.mkdirs()
            val dest = File(target, name)
            src.copyTo(dest, overwrite = true)
            return Uri.fromFile(dest)
        }
    }
}

/**
 * Applies a camera config while paused, then restores the session's running state.
 * [isResumed] is null for a plain ARCore Session, which has no lifecycle getter. In that case
 * the setter's documented precondition failure tells us whether a pause/resume is needed;
 * a rejected setter does not change the config. Known-paused sessions are never resumed.
 * Callers must release acquired camera images before entering this operation.
 */
internal fun changeRecordingCameraConfig(
    isResumed: Boolean?,
    pause: () -> Unit,
    resume: () -> Unit,
    setCameraConfig: () -> Unit,
    onChanged: () -> Unit,
) {
    var resumeAfter = isResumed == true
    if (resumeAfter) pause()
    try {
        try {
            setCameraConfig()
        } catch (e: SessionNotPausedException) {
            if (isResumed != null) throw e
            pause()
            resumeAfter = true
            setCameraConfig()
        }
        onChanged()
    } finally {
        if (resumeAfter) resume()
    }
}

/**
 * Creates and remembers an [ARRecorder] tied to the composable lifecycle.
 *
 * Leaving composition detaches the recorder, finalizing any recording and restoring
 * the previous camera config even after native auto-stop.
 */
@Composable
public fun rememberARRecorder(): ARRecorder {
    val recorder = remember { ARRecorder() }
    DisposableEffect(recorder) {
        onDispose {
            recorder.detach()
        }
    }
    return recorder
}

/**
 * Compose [State] that mirrors the [Session]'s [PlaybackStatus] (#1770).
 *
 * Surfaces all four ARCore states:
 *  - [PlaybackStatus.NONE]   — no playback dataset is bound (live AR session).
 *  - [PlaybackStatus.OK]     — a dataset is bound and is currently replaying.
 *  - [PlaybackStatus.FINISHED] — the dataset has reached its end. Use this to trigger rewind /
 *    next-dataset / loop logic from app code — there is no other public signal for
 *    end-of-replay.
 *  - [PlaybackStatus.IO_ERROR] — the dataset MP4 is unreadable mid-replay (corruption,
 *    permission revoked, file deleted).
 *
 * Polls [Session.getPlaybackStatus][com.google.ar.core.Session.getPlaybackStatus] each
 * Compose frame via `withFrameNanos` so the value never lags the on-screen camera feed by
 * more than one frame. When `session` is `null`, returns [PlaybackStatus.NONE] — apps don't
 * need a null guard.
 *
 * Typical usage in an `ARRecordPlaybackDemo`-style screen:
 * ```kotlin
 * val status by rememberARPlaybackStatus(arSession)
 * LaunchedEffect(status) {
 *     if (status == PlaybackStatus.FINISHED) {
 *         loopCount++           // or: rewindRequested = true
 *     }
 * }
 * ```
 */
@Composable
public fun rememberARPlaybackStatus(session: Session?): androidx.compose.runtime.State<PlaybackStatus> {
    // Match the produceState idiom used by rememberCameraGeospatialPose / rememberEarthState
    // (#1844) — same per-frame poll, less ceremony, no orphan `LaunchedEffect` after the first
    // composition. The bare `try` (vs `runCatching`) avoids allocating a `Throwable` wrapper on
    // every failure frame — relevant when a corrupt dataset surfaces IO_ERROR every frame (#1846).
    return androidx.compose.runtime.produceState(
        initialValue = PlaybackStatus.NONE,
        key1 = session,
    ) {
        if (session == null) {
            value = PlaybackStatus.NONE
            return@produceState
        }
        // The session is usually owned by an `ARSceneView` in another composition (a
        // `SubcomposeLayout` slot), which can close it before this producer is cancelled. A
        // closed session is never read: ARCore leaves its native handle set, so the call would
        // be a use-after-free that kills the process with a signal, past any `catch` (#4026).
        while (!isClosedSession(session)) {
            androidx.compose.runtime.withFrameNanos { _ ->
                // A RuntimeException still maps to NONE (#1845); JVM `Error`s propagate.
                val current = readUnlessClosed(isClosedSession(session), PlaybackStatus.NONE) {
                    session.playbackStatus
                }
                if (value != current) value = current
            }
        }
        value = PlaybackStatus.NONE
    }
}
