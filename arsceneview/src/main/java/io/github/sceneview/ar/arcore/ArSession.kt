package io.github.sceneview.ar.arcore

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Looper
import android.view.Display
import android.view.WindowManager
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.CameraConfig
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.MissingGlContextException
import com.google.ar.core.exceptions.SessionPausedException
import io.github.sceneview.ar.DeferredCameraPause
import io.github.sceneview.ar.beginSessionClose
import io.github.sceneview.ar.closeSessionInOrder
import io.github.sceneview.ar.node.ARCameraNode

class ARSession(
    context: Context,
    features: Set<Feature> = setOf(),
    val onResumed: (session: Session) -> Unit,
    val onPaused: (session: Session) -> Unit,
    val onConfigChanged: (session: Session, config: Config) -> Unit
) : Session(context, features) {

    // We use device display sizes by default cause the onSurfaceChanged may be called after the
    // onResume and ARCore doesn't appreciate that we do things on session before calling
    // setDisplayGeometry()
    // = flickering screen if the phone is locked when starting the app
    var displayRotation: Int
    var displayWidth: Int
    var displayHeight: Int

    init {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds: Rect = windowManager.currentWindowMetrics.bounds
            displayRotation = context.display?.rotation ?: 0
            displayWidth = bounds.width()
            displayHeight = bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val display: Display = windowManager.defaultDisplay
            displayRotation = display.rotation
            @Suppress("DEPRECATION")
            displayWidth = display.width
            @Suppress("DEPRECATION")
            displayHeight = display.height
        }
    }

    var isResumed = false

    private val closeListeners = mutableListOf<() -> Unit>()

    /** SDK controllers register their session-owned state once, when the session is created. */
    internal fun onClosing(release: () -> Unit) {
        closeListeners += release
    }

    internal fun releaseOwnedObjects() {
        val listeners = closeListeners.toList()
        closeListeners.clear()
        listeners.forEach { release ->
            try {
                release()
            } catch (exception: Exception) {
                android.util.Log.w("ARCore", "Could not release a closing session's controller", exception)
            }
        }
    }

    @Volatile
    internal var pendingHostPause: DeferredCameraPause? = null

    private val closeGate = SessionCloseGate()

    /**
     * `true` once [close] has started (#4026).
     *
     * ARCore's `Session.close()` frees the native session but leaves the Java wrapper's handle
     * set, so a method called on this object afterwards is a native use-after-free that kills
     * the process with a signal: no Java exception, nothing a `try`/`catch` can stop. ARCore's
     * reference says it plainly: "It is not safe to call methods on this session or other
     * objects obtained from this session while the session is being closed and after the
     * session is closed." Code that holds on to a session beyond its `ARSceneView` (a poll, a
     * recorder, app state) must check this before every call.
     */
    val isClosed: Boolean get() = closeGate.isClosed

    var hasAugmentedImageDatabase = false

    /**
     * The most recent ARCore Frame if it is available
     *
     * The frame is updated at the beginning of each drawing frame.
     * Callers of this method should not retain a reference to the return value, since it will be
     * invalid to use the ARCore frame starting with the next frame.
     */
    var frame: Frame? = null
        private set

    override fun configure(config: Config) {
        // Every fallback below MUST run before `super.configure(config)` hands the config to
        // ARCore. They exist to keep an unsupported combination from reaching `nativeConfigure`,
        // and a fallback applied afterwards can only ever fix the *next* call — which never
        // happens when the current one throws and takes session creation down with it.
        // Measured on a Pixel 4a (2026-08-14): a front-camera Augmented Faces session died with
        // `UnsupportedConfigurationException` from ARCore's `lighting_estimation_hdr.cc`, three
        // lines above the front-camera light-estimation fallback meant to prevent exactly that.

        if (config.depthMode != Config.DepthMode.DISABLED &&
            !isDepthModeSupported(config.depthMode)
        ) {
            config.depthMode = Config.DepthMode.DISABLED
        }

        // Flash mode is only available on a subset of devices (and only with a BACK camera config
        // — front-camera sessions never expose a torch). ARCore throws if a session is configured
        // with an unsupported FlashMode, so we silently fall back to OFF here, matching the
        // depthMode auto-fallback above (#1732).
        //
        // ARCore doesn't ship an `isFlashModeSupported(FlashMode)` getter (cf. depthMode etc.),
        // so we test the whole config via `Session.isSupported(config)`. Logic is centralised in
        // [resolveFlashMode] so it can be exercised without a live Session.
        config.flashMode = resolveFlashMode(config.flashMode) { mode ->
            // Temporarily mutate the config to probe support, then restore — `isSupported` is a
            // read-only check against the native session, so probing is side-effect free.
            val previous = config.flashMode
            config.flashMode = mode
            val supported = isSupported(config)
            config.flashMode = previous
            supported
        }

        // Light estimation is not usable with front camera
        if (cameraConfig.facingDirection == CameraConfig.FacingDirection.FRONT
            && config.lightEstimationMode != Config.LightEstimationMode.DISABLED
        ) {
            config.lightEstimationMode = Config.LightEstimationMode.DISABLED
        }

        // Scene Semantics requires both the ML model present on-device AND a back-camera
        // session — the outdoor 12-class semantics model has no front-camera training data.
        // ARCore throws `UnsupportedConfigurationException` when a session is configured with
        // `SemanticMode.ENABLED` on a device that lacks the model, so we silently fall back
        // to DISABLED here, matching the depthMode / flashMode auto-fallbacks above (#1730).
        config.semanticMode = resolveSemanticMode(config.semanticMode) { mode ->
            isSemanticModeSupported(mode)
        }

        // Environmental HDR is the default light estimation, and the richest: main light
        // direction and colour, ambient spherical harmonics and a reflection cubemap. A device
        // that cannot run it would throw `UnsupportedConfigurationException` here and take the
        // whole session down, so step down to the ambient-intensity estimate (one colour and one
        // intensity, still following the room) and only then to none. Each mode is probed on a
        // fresh Config so another feature of the caller's config cannot veto the light.
        val requestedLight = config.lightEstimationMode
        config.lightEstimationMode = resolveLightEstimationMode(requestedLight) { mode ->
            // A probe that throws keeps the requested mode: the behaviour before this gate.
            runCatching { isSupported(Config(this).setLightEstimationMode(mode)) }.getOrDefault(true)
        }
        if (config.lightEstimationMode != requestedLight) {
            android.util.Log.w(
                "ARCore",
                "Light estimation $requestedLight is not supported on this device; " +
                    "using ${config.lightEstimationMode}"
            )
        }

        hasAugmentedImageDatabase = (config.augmentedImageDatabase?.numImages ?: 0) > 0

        super.configure(config)

        onConfigChanged(this, config)
    }

    override fun resume() {
        resumeReportingFailure()?.let { throw it }
    }

    /** Only native resume failures are returned; geometry and host callbacks may throw. */
    internal fun resumeReportingFailure(): Exception? {
        check(!isClosed) { "Cannot resume a closed ARCore session (#4026)" }
        try {
            super.resume()
        } catch (exception: Exception) {
            isResumed = false
            return exception
        }
        // Only once ARCore did resume: a throw above (camera busy, permission revoked) leaves the
        // session paused, and the frame loop must not call `update()` on it.
        isResumed = true

        // Don't remove this code-block. It is important to correctly set the DisplayGeometry for
        // the ArCore-Session if for example the permission Dialog is shown on the screen.
        // If we remove this part, the camera is flickering if returned from the permission Dialog.
        setDisplayGeometry(displayRotation, displayWidth, displayHeight)

        onResumed(this)
        return null
    }

    override fun pause() {
        // A direct close on a worker can race a deferred pause. Serialize the native call
        // with tryClose(), keeping host callbacks outside the lock (#4026, #4493).
        synchronized(closeGate) {
            if (isClosed) return
            super.pause()
            isResumed = false
        }

        onPaused(this)
    }

    /**
     * Closes the session once (#4026). A second call is a no-op instead of a second
     * `nativeCloseSession` on the same, already freed, native session.
     *
     * [isClosed] turns `true` before ARCore starts closing, so a reader that checks it never
     * enters the session while it is being closed. The last [frame] is dropped with it: it was
     * obtained from this session and must not be read any more.
     */
    override fun close() {
        // An app can close its Session directly, bypassing ARCore.destroy().
        val pending = pendingHostPause
        if (pending != null && Looper.myLooper() == Looper.getMainLooper()) {
            pending.forceBeforeClose("session close")
        }
        if (!closeGate.tryClose()) return
        // A caller closing on a worker must leave the fence and camera arbiter on main.
        // The next poll sees isClosed. Finish the native pause here before freeing the session.
        val needsPause = pending != null && isResumed
        isResumed = false
        frame = null
        closeSessionInOrder(needsPause, pause = { super.pause() }, close = { super.close() })
    }

    /**
     * Closes the session in two halves, so the main thread does not wait for ARCore (#4771).
     *
     * On a Pixel 4a, pausing a running session (the camera closing) and closing it take about
     * 350 ms, 290 of them in the pause. Run on the main thread when an `ARSceneView` leaves the
     * composition, that froze the screen being navigated to for twenty frames. This half runs on
     * the main thread and returns at once: [onPaused] runs while the session is still valid,
     * then [isClosed] turns `true`, so no reader on the main thread enters the session again.
     * The order is [beginSessionClose].
     *
     * The returned block is the native half — `pause()` if the session was running, then
     * `close()` — and `ARCore.destroy()` runs it off the main thread, pause included. ARCore's
     * reference for `Session.close()` suggests "call pause() on the main thread, and then call
     * close() on a background thread" to keep the main thread free; it does not require the
     * pause there, and the pause is the cost this change removes. The pause makes no GL call
     * that needs the app's context (the camera texture names stay alive: `ARCameraStream`
     * imports them into Filament and nothing deletes them), and nothing else calls into this
     * session once [isClosed] is set. A new session waits for both halves before it is created
     * or resumed (`SessionTeardown.awaitIdle`).
     * https://developers.google.com/ar/reference/java/com/google/ar/core/Session#close()
     *
     * @return the native teardown to run, or `null` when the session was already closed.
     */
    internal fun beginClose(): (() -> Unit)? = beginSessionClose(
        gate = closeGate,
        isResumed = isResumed,
        markPaused = { isResumed = false },
        onPaused = { onPaused(this) },
        dropFrame = { frame = null },
        pause = { super.pause() },
        close = { super.close() },
    )

    /**
     * Updates the state of the ARCore system. This includes: receiving a new camera frame, updating
     * the location of the device, updating the location of tracking anchors, updating detected
     * planes, etc.
     *
     * This call may update the pose of all created anchors and detected planes. The set of updated
     * objects is accessible through [Frame.getUpdatedTrackables].
     *
     * @return The most recent Frame received
     * @throws CameraNotAvailableException if the camera could not be opened.
     * @throws SessionPausedException if the session is currently paused.
     * @throws MissingGlContextException if there is no OpenGL context available.
     */
    fun updateOrNull() = if (isResumed && !isClosed) {
        super.update().takeIf {
            // Check if no frame or same timestamp, no drawing.
            it.timestamp != 0L //&& it.timestamp != frame?.timestamp
        }.also {
            frame = it
        }
    } else {
        null
    }

    override fun setDisplayGeometry(rotation: Int, widthPx: Int, heightPx: Int) {
        displayRotation = rotation
        displayWidth = widthPx
        displayHeight = heightPx
        if (isResumed && !isClosed) {
            super.setDisplayGeometry(displayRotation, widthPx, heightPx)
        }
    }
}

/**
 * Pure-Kotlin support-gate for [Config.FlashMode] used by [ARSession.configure] (#1732).
 *
 * Returns the requested mode if the session supports it; otherwise [Config.FlashMode.OFF].
 *
 * Extracted so the gate can be unit-tested without an ARCore [Session] instance — the JNI-bound
 * `Session.isFlashModeSupported()` is impossible to mock under pure-JVM tests.
 *
 * @param requested The mode the caller asked for (typically from `Config.flashMode`).
 * @param isSupported Adapter returning `true` if the session supports `requested` (typically
 *   `session::isFlashModeSupported`).
 */
internal fun resolveFlashMode(
    requested: Config.FlashMode,
    isSupported: (Config.FlashMode) -> Boolean
): Config.FlashMode =
    if (requested == Config.FlashMode.OFF || isSupported(requested)) requested
    else Config.FlashMode.OFF

/**
 * Pure-Kotlin support-gate for [Config.SemanticMode] used by [ARSession.configure] (#1730).
 *
 * Returns the requested mode if the session supports it; otherwise [Config.SemanticMode.DISABLED].
 *
 * Scene Semantics requires the on-device ML model (downloaded by Google Play Services for AR on
 * devices that ship it) and a back-camera session. ARCore's `Session.isSemanticModeSupported` is
 * the canonical capability probe; we wrap it here so the gate logic stays unit-testable without
 * a live JNI-bound [Session].
 *
 * @param requested The mode the caller asked for (typically from `Config.semanticMode`).
 * @param isSupported Adapter returning `true` if the session supports `requested` (typically
 *   `session::isSemanticModeSupported`).
 */
internal fun resolveSemanticMode(
    requested: Config.SemanticMode,
    isSupported: (Config.SemanticMode) -> Boolean
): Config.SemanticMode =
    if (requested == Config.SemanticMode.DISABLED || isSupported(requested)) requested
    else Config.SemanticMode.DISABLED

/**
 * Pure-Kotlin support-gate for [Config.LightEstimationMode] used by [ARSession.configure].
 *
 * [Config.LightEstimationMode.ENVIRONMENTAL_HDR] steps down to
 * [Config.LightEstimationMode.AMBIENT_INTENSITY], then to [Config.LightEstimationMode.DISABLED];
 * [Config.LightEstimationMode.AMBIENT_INTENSITY] steps down to `DISABLED` and is never upgraded.
 * `DISABLED` is returned without probing.
 *
 * @param requested The mode the caller asked for (typically from `Config.lightEstimationMode`).
 * @param isSupported Adapter returning `true` if the session supports a mode (typically
 *   `Session.isSupported(Config(session).setLightEstimationMode(mode))`).
 */
internal fun resolveLightEstimationMode(
    requested: Config.LightEstimationMode,
    isSupported: (Config.LightEstimationMode) -> Boolean
): Config.LightEstimationMode {
    val ladder = when (requested) {
        Config.LightEstimationMode.DISABLED -> return requested
        Config.LightEstimationMode.ENVIRONMENTAL_HDR ->
            listOf(requested, Config.LightEstimationMode.AMBIENT_INTENSITY)
        else -> listOf(requested)
    }
    return ladder.firstOrNull(isSupported) ?: Config.LightEstimationMode.DISABLED
}

/**
 * Define the session config used by ARCore
 *
 * Prefer calling this method before the global (Activity or Fragment) onResume() cause the session
 * base configuration in made there.
 * Any later calls (after onSessionResumed()) to this function are not completely sure be taken in
 * account by ARCore (even if most of them will work)
 *
 * Please check that all your Session Config parameters are taken in account by ARCore at
 * runtime.
 *
 * @param config the apply block for the new config
 */
fun Session.configure(config: (Config) -> Unit) = configure(this.config.apply(config))

fun Session.canHostCloudAnchor(cameraNode: ARCameraNode) =
    estimateFeatureMapQualityForHosting(cameraNode.pose) != Session.FeatureMapQuality.INSUFFICIENT

/**
 * Adds a single named image with known physical size to the augmented image database from an
 * Android bitmap, with a specified physical width in meters.
 *
 * Returns the zero-based positional index of the image within the database.
 *
 * For images added via this method, ARCore can estimate the pose of the physical image at
 * runtime as soon as ARCore detects the physical image, without requiring the user to move the
 * device to view the physical image from different viewpoints. Note that ARCore will refine the
 * estimated size and pose of the physical image as it is viewed from different viewpoints.
 *
 * This method takes time to perform non-trivial image processing (20ms - 30ms), and should be
 * run on a background thread to avoid blocking the UI thread.
 *
 * @param name Name metadata for this image, does not have to be unique.
 * @param bitmap Bitmap containing the image in ARGB_8888 format. The alpha channel is ignored in
 *     this bitmap, as only non-transparent images are currently supported.
 * @param widthInMeters Width in meters for this image, must be strictly greater than zero.
 * `null` indicates the physical size of the image is not known, at the expense of an increased
 * image detection time.
 * @throws com.google.ar.core.exceptions.ImageInsufficientQualityException if the image quality is
 *     image is insufficient, e.g. if the image has not enough features.
 * @throws java.lang.IllegalArgumentException if the bitmap is not in ARGB_888 format or the width
 *     in meters is less than or equal to zero.
 */
fun Config.addAugmentedImage(
    session: Session,
    name: String,
    bitmap: Bitmap,
    widthInMeters: Float? = null
) {
    val augmentedImageDatabase = augmentedImageDatabase.takeIf {
        // Using the default augmentedImageDatabase even if not null is not
        // working so we check if it's our AugmentedImageDatabase (if we already
        // added images)
        it.numImages > 0
    } ?: AugmentedImageDatabase(session)

    if (widthInMeters != null) {
        augmentedImageDatabase.addImage(name, bitmap, widthInMeters)
    } else {
        augmentedImageDatabase.addImage(name, bitmap)
    }
    this.augmentedImageDatabase = augmentedImageDatabase
}
