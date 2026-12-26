@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.ar

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.ar.core.ArCoreApk.Availability
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.RecordingStatus
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.exceptions.FatalException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import io.github.sceneview.ar.arcore.ARSession

/**
 * Assumed distance in meters from the device camera to the surface on which the user will
 * try to place models.
 *
 * This value affects the apparent scale of objects while the tracking method of the Instant
 * Placement point is `SCREENSPACE_WITH_APPROXIMATE_DISTANCE`. Values in the [0.2, 2.0] meter
 * range are a good choice for most AR experiences.
 */
const val kDefaultHitTestInstantDistance = 2.0f

/**
 * Manages an ARCore [Session] lifecycle.
 *
 * Before starting a session this class checks camera permission and ARCore availability
 * through an [ARPermissionHandler], which decouples the permission logic from
 * [android.app.Activity] and makes the class testable with a mock handler.
 *
 * @param onSessionCreated     Called once when the [Session] is created.
 * @param onSessionResumed     Called each time the session resumes.
 * @param onSessionPaused      Called each time the session pauses.
 * @param onArSessionFailed    Called when session creation or resume fails, once per failed
 *                             attempt: every host resume, permission grant or [retrySession]
 *                             that cannot resume the session reports again. A fatal frame-update
 *                             error closes the session and reports once, without per-frame retries.
 * @param onSessionConfigChanged Called when the session configuration changes.
 */
class ARCore(
    val onSessionCreated: (session: Session) -> Unit,
    val onSessionResumed: (session: Session) -> Unit,
    val onSessionPaused: (session: Session) -> Unit,
    val onArSessionFailed: (exception: Exception) -> Unit,
    val onSessionConfigChanged: (session: Session, config: Config) -> Unit
) {

    /** Enable/disable the automatic camera permission check. */
    var checkCameraPermission = true

    /** Enable/disable Google Play Services for AR availability check, auto-install and update. */
    var checkAvailability = true

    lateinit var features: Set<Session.Feature>

    /** The permission handler used for camera and ARCore availability checks. */
    var permissionHandler: ARPermissionHandler? = null

    /**
     * Legacy two-action camera denial callback, called on the main thread.
     *
     * The historical `permanentlyDenied` argument recommends settings when `true`, including
     * ambiguous answers for which settings is a fallback. It does not prove Android has
     * stopped showing the dialog. `false` offers another [retryCameraPermission] request.
     * This conservative mapping keeps existing hosts from retrying a suppressed dialog
     * forever. Nothing opens automatically; call [openAppSettings] from a user action.
     *
     * This boolean cannot distinguish an ambiguous answer from a confirmed settings-only
     * denial, and is only notified when its own value changes. [ARSceneView] hosts receive
     * the complete recovery through `onCameraPermissionStateChanged` instead.
     */
    var onCameraPermissionDenied: ((permanentlyDenied: Boolean) -> Unit)? = null

    /**
     * Called on the main thread whenever [cameraPermissionRecovery] changes.
     *
     * [ARCameraPermissionRecovery.Request] offers [retryCameraPermission];
     * [ARCameraPermissionRecovery.SettingsWithRequest] keeps that action and also offers
     * [openAppSettings] with neutral copy; [ARCameraPermissionRecovery.Settings] offers
     * settings alone. `null` clears the denial after permission is granted, including on
     * return from settings. The property is updated before this callback runs.
     *
     * No initial value is replayed when the callback is assigned: read the property when
     * attaching to an existing instance. [ARSceneView] uses this callback for its card.
     */
    internal var onCameraPermissionRecoveryChanged: ((recovery: ARCameraPermissionRecovery?) -> Unit)? = null

    /**
     * Called on the main thread when a denial reported through [onCameraPermissionDenied] no
     * longer holds — the camera was granted, from the dialog or from system settings (#4452).
     *
     * Before #4452 only a successfully created session took the explanation down, so a grant
     * followed by anything else (ARCore missing, a session that fails) left "camera access
     * needed" on screen over the real reason.
     */
    var onCameraPermissionGranted: (() -> Unit)? = null

    /**
     * `true` after the user denied the camera permission and until it is granted — while
     * set, session creation is held back so `resume()` never throws for a missing camera.
     */
    var isCameraPermissionDenied: Boolean = false
        private set

    /** The last verdict sent to [onCameraPermissionDenied]; `null` while nothing is denied. */
    private var publishedCameraDenial: Boolean? = null

    /**
     * Current camera recovery, published through [onCameraPermissionRecoveryChanged].
     * `null` before any denial and after permission is granted. Used by [ARSceneView] to
     * retain both actions without changing the legacy callback's boolean contract.
     */
    internal var cameraPermissionRecovery: ARCameraPermissionRecovery? = null
        private set

    /** The camera request that has not been answered yet, if any. */
    private var cameraRequest: CameraRequest? = null

    /** Refusals in a row that came back with no rationale flag — see [cameraPermissionRecovery]. */
    private var unexplainedCameraRefusals = 0

    /** `true` between [resume] and [pause]. */
    private var isHostResumed = false

    /** Observable by [ARSceneView]: another resumed scene currently owns the camera (#4491). */
    internal var isCameraInUseByAnotherSession by mutableStateOf(false)
        private set

    /** `true` from [detachHost] until the next [create]: nothing may start or publish. */
    private var isHostDetached = false

    /**
     * Creates and resumes the session outside a host resume, through the camera arbiter like
     * every other resume. A seam for JVM tests, which cannot create an ARCore session.
     */
    internal var startSession: (Context) -> Unit = { context ->
        createSession(context)
        resumeSession()
    }

    /** Monotonic clock, in nanoseconds. Replaced in tests. */
    internal var nanoTime: () -> Long = System::nanoTime

    /** What a camera request started from, so its answer can be read in context. */
    private class CameraRequest(
        val handler: ARPermissionHandler,
        val rationaleBefore: Boolean,
        val startedAtNanos: Long,
    ) {
        /** The host was paused after the request went out — the system dialog took over. */
        var hostPausedSince = false

        /** The host left while the request was out: its answer is for nobody. */
        var isAbandoned = false
    }

    /**
     * Called on the main thread whenever the ARCore availability verdict changes (#3374).
     *
     * `null` means "nothing to report": ARCore is installed and current, or the check is still
     * running. A non-null value is terminal until the user acts — the device is not capable,
     * Google Play Services for AR is missing or too old, or the check itself failed.
     *
     * Before #3374 an unsupported device produced no signal at all: the install request threw,
     * the exception was swallowed into [onArSessionFailed], and hosts that had not wired that
     * callback (every demo) sat on their own "initializing" copy forever.
     * [ARSceneView] wires this to its built-in `arCoreAvailabilityOverlay`.
     */
    var onARCoreAvailability: ((availability: ARCoreAvailability?) -> Unit)? = null

    /** The last verdict published through [onARCoreAvailability]. `null` when AR can start. */
    var arCoreAvailability: ARCoreAvailability? = null
        private set

    private var cameraPermissionRequested = false
    private var installRequested = false

    /**
     * Runs a block on the main thread after a delay. A test replaces it to run the block itself.
     */
    internal var postDelayed: (delayMs: Long, block: () -> Unit) -> Unit = { delayMs, block ->
        Handler(Looper.getMainLooper()).postDelayed(block, delayMs)
    }

    /** How many times in a row ARCore answered "still checking" to this resumed host. */
    private var availabilityRechecks = 0

    /** Set while a recheck is waiting: a pause or a detach drops it, and one is enough. */
    private var pendingAvailabilityRecheck: Any? = null

    /** Last context a session was created from, so a retry can create another one. */
    private var lastContext: Context? = null

    /** Context of the last [resume], so a grant that arrives while resumed can start AR. */
    private var resumeContext: Context? = null

    private var sessionNeedsRecreation = false

    internal var session: ARSession? = null
        private set

    /** Releases SDK-owned session objects on the main thread, before native close begins. */
    internal var onSessionClosing: ((ARSession) -> Unit)? = null

    /**
     * Updates only the native session, outside the host's per-frame callbacks. No update and no
     * frame when [beforeUpdate] returns `false`.
     */
    @MainThread
    internal fun updateSessionOrNull(beforeUpdate: () -> Boolean = { true }): Frame? = try {
        reopenOwedCamera()
        session?.takeIf { beforeUpdate() }?.updateOrNull()
    } catch (exception: FatalException) {
        // A fatal native session cannot recover on the next frame (#4501). Close it before
        // notifying the host, so even a throwing callback cannot leave the retry loop running.
        destroy()
        publishAvailability(ARCoreAvailability.SessionFailed)
        Log.e("ARCore", "ARCore session update failed; the session was closed", exception)
        onException(exception)
        null
    }

    /** Gives back the camera that a recorder could not switch on again: see [OwedCamera]. */
    private fun reopenOwedCamera() {
        val session = session?.takeUnless { it.isClosed } ?: return
        val owed = session.owedCamera ?: return
        if (!isHostResumed || isCameraInUseByAnotherSession || owed.tryAgain(nanoTime)) return
        session.owedCamera = null
        // From here it is a failed resume like any other: the host hears of it, and the built-in
        // card offers to try again.
        resumeSession()
    }

    /**
     * Initializes the ARCore session lifecycle.
     *
     * @param context  Android context for session creation.
     * @param handler  Permission handler for camera permission and ARCore install checks.
     *                 Pass `null` to skip all permission checks (useful for tests or
     *                 contexts where the camera permission is guaranteed).
     * @param features ARCore session features to enable.
     */
    fun create(context: Context, handler: ARPermissionHandler?, features: Set<Session.Feature>) {
        this.features = features
        this.permissionHandler = handler
        isHostDetached = false
        // A host that comes back after [detachHost] finds its registration released (#4467).
        (handler as? ActivityARPermissionHandler)?.register()

        if (handler != null) {
            if (checkPermissionAndInstall(handler)) {
                createSession(context)
            }
        } else {
            createSession(context)
        }
    }

    /**
     * Resumes the ARCore session, creating it first if necessary.
     *
     * @param context Android context for session creation.
     * @param handler Permission handler, or `null` to skip permission checks.
     */
    @MainThread
    fun resume(context: Context, handler: ARPermissionHandler?) {
        // Cancel before reclaiming the camera. The arbiter skips start for a still-running
        // session, but can reacquire it if another scene took over during the overlay.
        session?.pendingHostPause?.cancelForResume()
        isHostResumed = true
        availabilityRechecks = 0
        resumeContext = context
        if (session == null) {
            if (handler == null || checkPermissionAndInstall(handler)) {
                createSession(context)
            }
        }
        resumeSession()
    }

    /**
     * Park permission/retry handling now. Even with no draw to drain, a running session's
     * native pause can take hundreds of milliseconds, so post it outside onPause (#4493).
     */
    @MainThread
    internal fun pauseForHost(drain: CameraDrawDrain?) {
        val running = session ?: return pause()
        if (running.pendingHostPause != null) return
        if (!running.isResumed) return pause()
        isHostResumed = false
        cameraRequest?.hostPausedSince = true
        DeferredCameraPause(running, drain) {
            if (session === running) pause()
        }.start()
    }

    /**
     * Pauses the current ARCore session.
     *
     * The session also gives up its turn for the camera. Another session it had taken the
     * camera from, and that is still resumed, runs again right after the current main-thread
     * dispatch (see [CameraArbiter.pause]).
     */
    @MainThread
    fun pause() {
        isHostResumed = false
        pendingAvailabilityRecheck = null
        cameraRequest?.hostPausedSince = true
        // The next host resume switches the camera on: a recorder owes nothing any more.
        session?.owedCamera = null
        cameraArbiter.pause(cameraClient)
    }

    /**
     * Resumes the session after the one that was running has paused.
     *
     * Two `ARSceneView`s are composed together while one AR screen animates into another, and
     * both follow a resumed activity. The device has a single camera for ARCore, so the session
     * that resumes last takes it and the other one keeps its last frame for the rest of its
     * transition.
     *
     * A resume that throws (`CameraNotAvailableException` when another app holds the camera) is
     * reported through [onArSessionFailed] instead of escaping into the lifecycle observer, and
     * the camera goes back to the session it was taken from.
     */
    private fun resumeSession() {
        if (sessionNeedsRecreation) {
            val context = lastContext ?: resumeContext ?: return
            destroy()
            createSession(context)
        }
        cameraArbiter.resume(cameraClient)
    }

    /** This session as [CameraArbiter] sees it. */
    private val cameraClient = object : CameraClient {
        override val isRunning: Boolean get() = session?.isResumed == true
        // A hand-back from another scene must not restart a camera whose host pause is still
        // deferred (#4493). A session started outside a host resume can still run.
        override val canRun: Boolean
            get() = session?.let { !it.isClosed && it.pendingHostPause == null } == true
        override var isWaitingForCamera: Boolean
            get() = isCameraInUseByAnotherSession
            set(value) { isCameraInUseByAnotherSession = value }
        override fun start(): Exception? {
            val session = session ?: return null
            var failure: Exception? = null
            // A session closed a moment ago may still be releasing the camera (#4771). Past the
            // wait, this session stays next in line and the close resumes it when done.
            resumeOnceCameraFree(
                awaitTeardowns = { sessionTeardown.awaitIdle() },
                resume = { failure = session.resumeReportingFailure() },
                onStillClosing = {
                    cameraArbiter.isResumeDeferred = true
                    Log.w(
                        "ARCore",
                        "A closing ARCore session still holds the camera after " +
                            "${SessionTeardown.AWAIT_TIMEOUT_MS} ms; resuming once it is closed",
                    )
                },
            )
            return failure
        }
        override fun stop() { session?.takeIf { it.isResumed }?.pause() }
        override fun onStartFailed(exception: Exception) {
            if (exception is FatalException) sessionNeedsRecreation = true
            publishAvailability(ARCoreAvailability.SessionFailed)
            Log.w("ARCore", "Could not resume the ARCore session; the next resume tries again", exception)
            this@ARCore.onException(exception)
        }
        override fun onException(exception: Exception) {
            Log.w("ARCore", "Exception during camera hand-back", exception)
        }
    }

    /**
     * The host is gone — `ARSceneView` left composition (#4452). Call it before [destroy].
     *
     * [destroy] closes the session and nothing else, and what outlives the host can still
     * reach this instance: the answer to a camera request that was out, or an
     * [ARCameraPermissionState] the host kept from `onCameraPermissionStateChanged`. Either
     * one used to be able to create and resume a session for a scene that no longer exists,
     * and keep the camera open behind the app. From here until the next [create], a late
     * answer is dropped, [retryCameraPermission] does nothing and no verdict is published.
     *
     * It also releases the activity-result registration `ARSceneView` made for itself.
     */
    internal fun detachHost() {
        isHostDetached = true
        isHostResumed = false
        pendingAvailabilityRecheck = null
        resumeContext = null
        cameraRequest?.let {
            it.isAbandoned = true
            // Nobody saw its answer: the next host may ask.
            cameraPermissionRequested = false
        }
        cameraRequest = null
        // The registration of the view's own handler goes with the view (#4467): what the
        // activity's registry keeps under a key is never collected otherwise.
        (permissionHandler as? ActivityARPermissionHandler)?.releaseRegistration()
    }

    /**
     * Creates the ARCore session.
     *
     * @param context Android context.
     */
    fun createSession(context: Context) {
        lastContext = context
        // Never two native ARCore calls at once (#4771): a session closed a moment ago (an
        // activity recreated by a rotation) may still be pausing on the teardown thread. Past the
        // wait the session is created anyway: by then the pause is over, and ARCore documents
        // that creating a session is not blocked by a close running on another thread.
        if (!sessionTeardown.awaitIdle()) {
            Log.w(
                "ARCore",
                "A closing ARCore session is still busy after ${SessionTeardown.AWAIT_TIMEOUT_MS} " +
                    "ms; creating the new session alongside it",
            )
        }
        try {
            val created = ARSession(
                context,
                features,
                onResumed = {
                    publishAvailability(null)
                    onSessionResumed(it)
                },
                onPaused = onSessionPaused,
                onConfigChanged = onSessionConfigChanged
            )
            try {
                onSessionCreated(created)
            } catch (failure: Exception) {
                // A session whose setup threw is never published, so nothing else would close
                // it. It never ran the camera: it has none to hand back to another session.
                created.releaseOwnedObjects()
                cameraArbiter.closeUnclaimed { onClosed ->
                    runSessionClose(
                        teardown = created.beginClose(),
                        isRecording = false,
                        runInBackground = sessionTeardown::run,
                        onClosed = onClosed,
                    )
                }
                throw failure
            }
            session = created
            // A recreated session has not acquired the camera yet. Keep a previous failure
            // visible until onResumed confirms success.
            if (arCoreAvailability != ARCoreAvailability.SessionFailed) publishAvailability(null)
        } catch (exception: Exception) {
            onSessionCreateFailed(exception)
        }
    }

    /**
     * Reports a session-creation failure as a state the UI can show, then forwards it (#3374).
     *
     * `ArCoreApk` answering `SUPPORTED_INSTALLED` is not a promise that `Session()` will
     * succeed — an emulator with Google Play Services for AR installed still fails to create
     * one. That left the exact hang #3374 is about, one step further along: no verdict, no
     * session, and the host's "initializing" copy up forever. Publishing
     * [ARCoreAvailability.SessionFailed] closes that last silent path.
     */
    internal fun onSessionCreateFailed(exception: Exception) {
        publishAvailability(ARCoreAvailability.SessionFailed)
        onException(exception)
    }

    /**
     * Checks camera permission and ARCore installation, requesting them if needed.
     *
     * @param handler The permission handler to delegate checks to.
     * @return `true` if all checks pass and the session can be created.
     */
    fun checkPermissionAndInstall(handler: ARPermissionHandler): Boolean {
        // Camera permission
        if (checkCameraPermission && !handler.hasCameraPermission()) {
            requestCameraPermissionOnce(handler)
            // Denied (or still being asked): hold the session back instead of letting
            // `Session()` throw `CameraNotAvailable` on the next resume.
            return false
        }
        onCameraPermissionAvailable()
        return try {
            checkARCoreInstall(handler)
        } catch (e: Exception) {
            // `requestInstall` throws `Unavailable*Exception` on a device it cannot serve.
            // Classify it so the UI can explain, then still report it to the host.
            // A cancelled update leaves the old APK installed. Keep the Update action.
            if (e !is UnavailableUserDeclinedInstallationException ||
                arCoreAvailability != ARCoreAvailability.NeedsUpdate
            ) publishAvailability(e.toARCoreAvailability())
            onException(e)
            false
        }
    }

    /**
     * Asks for the camera permission once per instance, and never loses track of the answer
     * (#4452).
     *
     * A request used to be latched the moment it went out, and the explanation only ever came
     * from its answer: an answer that did not arrive — the handler was replaced, another
     * registration took the result — left the session held back with nothing on screen, and
     * no later resume asked again or said why.
     */
    private fun requestCameraPermissionOnce(handler: ARPermissionHandler) {
        val pending = cameraRequest
        if (pending != null) {
            // The system dialog pauses the host and its answer is delivered before the host
            // resumes. Being here on a resume that followed that pause — or with another
            // handler than the one that was asked — means the answer is not coming.
            if (pending.handler === handler && !pending.hostPausedSince) return
            cameraRequest = null
            // Nothing says the dialog is blocked: offer to ask again.
            publishCameraDenial(ARCameraPermissionRecovery.Request)
            return
        }
        if (cameraPermissionRequested) {
            // Already refused. A rationale flag raised since then (the answer went to another
            // registration, say) means the dialog will show: do not keep sending to settings.
            if (cameraPermissionRecovery != null &&
                cameraPermissionRecovery != ARCameraPermissionRecovery.Request &&
                !handler.shouldShowPermissionRationale()
            ) {
                unexplainedCameraRefusals = 0
                publishCameraDenial(ARCameraPermissionRecovery.Request)
            }
            return
        }
        cameraPermissionRequested = true
        // The dialog of a request made before the activity was recreated is already up, or
        // was answered while the activity was gone (#4467). The handler takes that request
        // over; here it must not read as "answered at once", which means a blocked dialog.
        val inherited = (handler as? ActivityARPermissionHandler)?.inheritsCameraRequest == true
        val shownForNanos =
            if (inherited) CAMERA_PROMPT_INSTANT_RETURN_MS * NANOS_PER_MILLI else 0L
        val request = CameraRequest(
            handler = handler,
            // `shouldShowPermissionRationale()` is historically inverted on this interface:
            // it answers `true` when there is NO rationale to show.
            rationaleBefore = !handler.shouldShowPermissionRationale(),
            startedAtNanos = nanoTime() - shownForNanos,
        )
        cameraRequest = request
        // Android cancels a request it cannot show — another permission is being asked, the
        // activity is being recreated — with an empty result. That is not an answer.
        (handler as? ActivityARPermissionHandler)?.onCameraRequestCancelled = {
            if (cameraRequest === request) cancelPendingCameraRequest()
        }
        handler.requestCameraPermission { granted ->
            if (request.isAbandoned || isHostDetached) return@requestCameraPermission
            val isCurrent = cameraRequest === request
            if (isCurrent) cameraRequest = null
            when {
                granted -> onCameraPermissionGrantedByUser(handler)
                // A late refusal for a request that was given up on still knows more than
                // "no answer" did — unless a newer request is out.
                isCurrent || cameraRequest == null -> onCameraPermissionRefused(handler, request)
            }
        }
    }

    /**
     * The pending request was cancelled before the user could answer it. Nobody refused
     * anything: offer to ask again, and do not count it towards "the dialog is blocked".
     */
    internal fun cancelPendingCameraRequest() {
        cameraRequest ?: return
        cameraRequest = null
        publishCameraDenial(ARCameraPermissionRecovery.Request)
    }

    private fun onCameraPermissionRefused(handler: ARPermissionHandler, request: CameraRequest) {
        val rationaleAfter = !handler.shouldShowPermissionRationale()
        val recovery = resolveCameraPermissionRecovery(
            rationaleBefore = request.rationaleBefore,
            rationaleAfter = rationaleAfter,
            elapsedMs = (nanoTime() - request.startedAtNanos) / NANOS_PER_MILLI,
            earlierUnexplainedRefusals = unexplainedCameraRefusals,
        )
        unexplainedCameraRefusals = if (rationaleAfter) 0 else (unexplainedCameraRefusals + 1).coerceAtMost(2)
        publishCameraDenial(recovery)
    }

    /**
     * The dialog was answered with a grant. Its dismissal normally resumes the host, and
     * [resume] creates the session; a handler that never paused the host (an in-app prompt,
     * a late answer) gets the session started from here instead.
     */
    private fun onCameraPermissionGrantedByUser(handler: ARPermissionHandler) {
        onCameraPermissionAvailable()
        if (isHostResumed && session == null && checkPermissionAndInstall(handler)) {
            startSessionIfHostResumed()
        }
    }

    /** Creates and resumes the session now when no host resume is coming to do it. */
    private fun startSessionIfHostResumed() {
        val context = resumeContext ?: return
        if (isHostDetached || !isHostResumed || session != null) return
        startSession(context)
    }

    /** The camera can be used: forget the refusal and take its explanation down. */
    private fun onCameraPermissionAvailable() {
        cameraRequest = null
        unexplainedCameraRefusals = 0
        isCameraPermissionDenied = false
        val hadRecovery = cameraPermissionRecovery != null
        val hadLegacyDenial = publishedCameraDenial != null
        cameraPermissionRecovery = null
        publishedCameraDenial = null
        if (isHostDetached) return
        if (hadRecovery) onCameraPermissionRecoveryChanged?.invoke(null)
        if (hadLegacyDenial && !isHostDetached && cameraPermissionRecovery == null) {
            onCameraPermissionGranted?.invoke()
        }
    }

    /** Publishes full recovery changes independently of the legacy boolean. */
    private fun publishCameraDenial(recovery: ARCameraPermissionRecovery) {
        isCameraPermissionDenied = true
        if (isHostDetached || cameraPermissionRecovery == recovery) return
        cameraPermissionRecovery = recovery
        onCameraPermissionRecoveryChanged?.invoke(recovery)
        // A host callback may have granted permission, retried, or left the scene.
        if (isHostDetached || cameraPermissionRecovery != recovery) return
        val settingsAvailable = recovery != ARCameraPermissionRecovery.Request
        if (publishedCameraDenial == settingsAvailable) return
        publishedCameraDenial = settingsAvailable
        onCameraPermissionDenied?.invoke(settingsAvailable)
    }

    /**
     * Asks ARCore whether it can serve this device and launches the install / update flow
     * when there is one, publishing the verdict on the way (#3374).
     *
     * @return `true` when the session may be created now.
     */
    private fun checkARCoreInstall(handler: ARPermissionHandler): Boolean {
        if (!checkAvailability) {
            publishAvailability(null)
            return true
        }
        // Reuse confirmed support on return from Play and on an explicit Install or Update.
        // Checking again can return UNKNOWN_CHECKING with no resume to follow.
        if (installRequested || arCoreAvailability.needsInstall()) return installOrCheckResult(handler)

        val availability = handler.checkARCoreAvailability()
        val unavailable = availability.toARCoreAvailability()
        if (unavailable == null) {
            publishAvailability(null)
            // Still `UNKNOWN_CHECKING`? ARCore has not answered yet: hold the session back
            // rather than requesting an install for a device we have not classified, and
            // ask again shortly. No resume is coming to do it: the screen would stay on the
            // camera-less view with nothing said, on the very phones that need the install
            // prompt or the "not supported" answer.
            if (availability.isTransient) recheckAvailabilitySoon(handler)
            return availability == Availability.SUPPORTED_INSTALLED
        }
        availabilityRechecks = 0
        publishAvailability(unavailable)
        // Only the install / update states have a Play Store flow to launch.
        // `UNSUPPORTED_DEVICE_NOT_CAPABLE` makes `requestInstall` throw, and a failed check
        // has nothing to install — both are surfaced, not retried behind the user's back.
        return unavailable.needsInstall() && installOrCheckResult(handler)
    }

    /**
     * Asks ARCore again [AVAILABILITY_RECHECK_MS] after a "still checking" answer, as its
     * documentation asks callers to, while the host stays resumed. ARCore itself ends the
     * wait with `UNKNOWN_TIMED_OUT`; [AVAILABILITY_RECHECK_LIMIT] is the bound if it never does,
     * and the next resume starts over.
     */
    private fun recheckAvailabilitySoon(handler: ARPermissionHandler) {
        // Not resumed, as when the permission dialog answers: the resume that follows asks again.
        if (!isHostResumed || pendingAvailabilityRecheck != null || availabilityRechecks >= AVAILABILITY_RECHECK_LIMIT) return
        availabilityRechecks++
        val token = Any()
        pendingAvailabilityRecheck = token
        postDelayed(AVAILABILITY_RECHECK_MS) {
            if (pendingAvailabilityRecheck === token) {
                pendingAvailabilityRecheck = null
                if (isHostResumed && !isHostDetached && session == null && permissionHandler === handler &&
                    checkPermissionAndInstall(handler)
                ) startSessionIfHostResumed()
            }
        }
    }

    private fun ARCoreAvailability?.needsInstall() =
        this == ARCoreAvailability.NotInstalled || this == ARCoreAvailability.NeedsUpdate

    private fun installOrCheckResult(handler: ARPermissionHandler): Boolean {
        // On return from Play, false asks for the result and reports cancellation before Session().
        installRequested = handler.requestARCoreInstall(userRequestedInstall = !installRequested)
        if (!installRequested) publishAvailability(null)
        return !installRequested
    }

    /** Publishes [availability] to [onARCoreAvailability] when it actually changed. */
    private fun publishAvailability(availability: ARCoreAvailability?) {
        if (arCoreAvailability == availability) return
        arCoreAvailability = availability
        onARCoreAvailability?.invoke(availability)
    }

    /**
     * Retries the action reported through [onARCoreAvailability]. Install and Update reuse
     * the device's confirmed support. If ARCore is now installed, a resumed host starts
     * the session immediately without waiting for another lifecycle event.
     *
     * @param handler the permission handler; defaults to the one passed to [create].
     */
    fun retryARCoreAvailability(handler: ARPermissionHandler? = permissionHandler) {
        // Retry creation or resume directly: the availability check already said "installed"
        // and would say so again (#3374).
        if (arCoreAvailability == ARCoreAvailability.SessionFailed) {
            retrySession()
            return
        }
        handler ?: return
        installRequested = false
        if (checkPermissionAndInstall(handler)) startSessionIfHostResumed()
    }

    /**
     * Retries a failed session while the host is resumed. A fatal native error recreates the
     * session; other failures reuse it unless it is absent or closed. A running session is a no-op.
     * A paused or detached host does nothing; its next lifecycle resume can try again.
     */
    fun retrySession(context: Context? = lastContext) {
        if (isHostDetached || !isHostResumed || session?.isResumed == true) return
        // The scene still owns planes and anchors from a live session. Closing it here would
        // invalidate their native handles (#4026); only a fatal native error needs recreation.
        if (session?.isClosed != false) {
            createSession(context ?: return)
        }
        resumeSession()
    }

    /**
     * Shows the camera permission dialog again after a denial reported through
     * [onCameraPermissionDenied]. A grant resumes the activity, which creates the session;
     * when the camera was granted in the meantime no dialog shows and the session starts
     * right away (#4452).
     *
     * @param handler the permission handler; defaults to the one passed to [create].
     */
    fun retryCameraPermission(handler: ARPermissionHandler? = permissionHandler) {
        handler ?: return
        // A state the host kept after the scene left composition must not open a dialog,
        // let alone a session.
        if (isHostDetached) return
        cameraRequest = null
        cameraPermissionRequested = false
        // Granted in the meantime, with no pause to resume from: start now.
        if (checkPermissionAndInstall(handler)) startSessionIfHostResumed()
    }

    /**
     * Opens the app's system settings so the user can grant a permanently denied camera
     * permission. Only ever call this from an explicit user action (#3308).
     */
    fun openAppSettings(handler: ARPermissionHandler? = permissionHandler) {
        // Like [retryCameraPermission]: a state kept after the scene left opens nothing.
        if (isHostDetached) return
        handler?.openAppSettings()
    }

    /**
     * Explicitly closes the ARCore session to release native resources.
     *
     * A session that is still resumed is paused first (#4026). `ARSceneView` leaving
     * composition while its Activity stays in the foreground — a demo swapping a replay for a
     * gallery, a screen dropping its AR view — closes a session no lifecycle `ON_PAUSE` ever
     * reached, and ARCore's documented order is `pause()` then `close()`.
     *
     * A pending host pause is completed synchronously before closing (#4493).
     * Otherwise the call returns at once (#4771). [onSessionPaused] runs on the main thread while
     * the session is still valid; then the session counts as closed ([ARSession.isClosed]) and
     * ARCore's pause and close — about 350 ms of camera teardown on a Pixel 4a — run on a
     * background thread, so the screen a navigation lands on keeps animating. A session that
     * resumes, or is created, before they are done waits for them. ARCore's pause runs there
     * too, against the letter of its `Session.close()` advice; why is on [ARSession.beginClose].
     *
     * An exception thrown by ARCore's pause or close is logged, not rethrown: the session is
     * gone either way, and the caller has long returned. A session that is recording is the
     * exception to all of this: it closes inline, so the file its pause finalizes is complete
     * when a recorder stopped by the same disposal returns it.
     *
     * Review the API reference for important considerations before calling close() in apps with
     * more complicated lifecycle requirements: [Session.close]
     *
     * Closing the session that runs the camera hands the camera back to the session it had
     * taken it from, when that one is still resumed (see [CameraHandover]), once the closed
     * session has released it.
     */
    @MainThread
    fun destroy() {
        // Force while the arbiter still sees this session, before clearing the reference.
        session?.pendingHostPause?.forceBeforeClose(if (isHostDetached) "dispose" else "session close")
        sessionNeedsRecreation = false
        cameraArbiter.destroy(cameraClient) { onClosed ->
            val closing = session
            session = null
            if (closing != null) {
                try {
                    onSessionClosing?.invoke(closing)
                } catch (exception: Exception) {
                    Log.w("ARCore", "Could not release a closing session's scene", exception)
                }
                closing.releaseOwnedObjects()
            }
            // A session still recording finalizes its file when it pauses, and a recorder
            // stopped by the same disposal returns that file at once: that one closes inline.
            val recording = closing != null && !closing.isClosed && runCatching {
                closing.recordingStatus == RecordingStatus.OK
            }.getOrDefault(false)
            runSessionClose(
                teardown = closing?.beginClose(),
                isRecording = recording,
                runInBackground = sessionTeardown::run,
                onClosed = onClosed,
            )
        }
    }

    /** Forwards an exception to the [onArSessionFailed] callback. */
    fun onException(exception: Exception) {
        onArSessionFailed(exception)
    }

    // ── Deprecated compatibility overloads ────────────────────────────────────────────────────────

    /**
     * @deprecated Use [create] with an [ARPermissionHandler] instead.
     */
    @Deprecated(
        "Use create(context, handler, features) instead",
        ReplaceWith("create(context, (context as? androidx.activity.ComponentActivity)?.let { ActivityARPermissionHandler(it) }, features)")
    )
    fun create(context: Context, features: Set<Session.Feature>) {
        val handler = (context as? androidx.activity.ComponentActivity)?.let {
            ActivityARPermissionHandler(it)
        }
        create(context, handler, features)
    }

    /**
     * @deprecated Use [resume] with an [ARPermissionHandler] instead.
     */
    @Deprecated(
        "Use resume(context, handler) instead",
        ReplaceWith("resume(context, (context as? androidx.activity.ComponentActivity)?.let { ActivityARPermissionHandler(it) })")
    )
    fun resume(context: Context) {
        val handler = (context as? androidx.activity.ComponentActivity)?.let {
            ActivityARPermissionHandler(it)
        }
        resume(context, handler)
    }
}

/**
 * Returns a human-readable description of the given [TrackingFailureReason].
 *
 * @param context Android context for string resource resolution.
 */
@Suppress("REDUNDANT_ELSE_IN_WHEN")
fun TrackingFailureReason.getDescription(context: Context) = when (this) {
    TrackingFailureReason.NONE -> ""
    TrackingFailureReason.BAD_STATE -> context.getString(R.string.sceneview_bad_state_message)
    TrackingFailureReason.INSUFFICIENT_LIGHT -> context.getString(
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
            R.string.sceneview_insufficient_light_message
        } else {
            R.string.sceneview_insufficient_light_android_s_message
        }
    )
    TrackingFailureReason.EXCESSIVE_MOTION -> context.getString(R.string.sceneview_excessive_motion_message)
    TrackingFailureReason.INSUFFICIENT_FEATURES -> context.getString(R.string.sceneview_insufficient_features_message)
    TrackingFailureReason.CAMERA_UNAVAILABLE -> context.getString(R.string.sceneview_camera_unavailable_message)
    else -> context.getString(R.string.sceneview_unknown_tracking_failure, this)
}

private const val NANOS_PER_MILLI = 1_000_000L

/** ARCore's documentation: after `UNKNOWN_CHECKING`, "check again soon", its sample waits 200 ms. */
internal const val AVAILABILITY_RECHECK_MS = 200L

/** Ten seconds of rechecks; ARCore reports `UNKNOWN_TIMED_OUT` on its own well before. */
internal const val AVAILABILITY_RECHECK_LIMIT = 50


/**
 * One camera per device, so one arbitration per process.
 *
 * It holds a session from its resume to its pause or its destroy, whichever comes first, so a
 * host that drops an `ARCore` without either keeps it alive; `ARSceneView` always destroys on
 * disposal. [ARCore.resume], [ARCore.pause] and [ARCore.destroy] are main-thread calls, like
 * the ARCore session calls they make.
 */
private val cameraArbiter = CameraArbiter { block -> Handler(Looper.getMainLooper()).post(block) }

/**
 * Pause-then-close for an ARCore session (#4026), split out so the order is a JVM test.
 *
 * A failing `pause()` must not keep the session from being closed: the caller is tearing it
 * down either way, and leaking the native session is worse than a pause that did not happen.
 */
internal fun closeSessionInOrder(
    isResumed: Boolean,
    pause: () -> Unit,
    close: () -> Unit,
    onPauseFailed: (RuntimeException) -> Unit = {
        android.util.Log.w("ARCore", "Session pause before close failed", it)
    },
) {
    if (isResumed) {
        try {
            pause()
        } catch (e: RuntimeException) {
            onPauseFailed(e)
        }
    }
    close()
}
