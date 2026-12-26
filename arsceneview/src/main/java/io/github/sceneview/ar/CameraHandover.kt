package io.github.sceneview.ar

import androidx.annotation.MainThread

/**
 * Who runs the device camera among the AR sessions of one process.
 *
 * A device has one camera for ARCore, so two sessions cannot be resumed at once. Two
 * [ARSceneView]s are nevertheless on screen together whenever one AR screen animates into
 * another (a navigation transition, a predictive back preview): the outgoing one is still
 * composed and still resumed while the incoming one starts.
 *
 * The rule is "the last one to resume runs": [claim] returns the session that has to pause
 * first, and once the running one is gone [holder] is the session that takes over again.
 *
 * The rule knows nothing about what is on screen, which gives two known limits:
 *
 *  - **Predictive back from one AR screen to another.** The screen previewed underneath is
 *    composed during the gesture and resumes last, so it takes the camera: the screen under the
 *    finger shows its last frame for the length of the gesture. A cancelled gesture gives the
 *    camera back.
 *  - **Several AR screens kept composed by the host** (two AR pages of a `ViewPager2`). The
 *    last one to register runs, whichever is visible. Bind each to its own page lifecycle.
 *
 * A claim is a strong reference, held from resume until pause or destroy. The queue is locked,
 * so a stray call from another thread cannot corrupt it, but the order only means something on
 * the main thread, where every ARCore session call it arbitrates is made. Kept generic and free
 * of ARCore types so the ordering is a plain JVM test.
 */
internal class CameraHandover<T : Any> {

    /** Sessions that want the camera, oldest first. The last one is the one running. */
    private val claims = ArrayList<T>()

    /** The session entitled to run, or `null` when none wants the camera. */
    val holder: T? get() = synchronized(claims) { claims.lastOrNull() }

    /**
     * [owner] takes the camera.
     *
     * @return the session that was running and must be paused before [owner] resumes, or
     * `null` when the camera was free or [owner] already had it.
     */
    fun claim(owner: T): T? = synchronized(claims) {
        val previous = claims.lastOrNull()
        remove(owner)
        claims.add(owner)
        previous?.takeIf { it !== owner }
    }

    /** [owner] no longer wants the camera. Safe to call for a session that never claimed. */
    fun release(owner: T) {
        synchronized(claims) { remove(owner) }
    }

    // By identity: two sessions are never the same claim, whatever their `equals` says.
    private fun remove(owner: T) {
        val index = claims.indexOfFirst { it === owner }
        if (index >= 0) claims.removeAt(index)
    }
}

/** What [CameraArbiter] needs to know and do about one AR session. */
internal interface CameraClient {

    /** `true` while the session is resumed: it is the one running the camera. */
    val isRunning: Boolean

    /** `true` when there is a session that can be resumed: created, and not closed. */
    val canRun: Boolean

    /** The host still wants the camera, but another session has taken its turn. */
    var isWaitingForCamera: Boolean

    /** Returns a native resume failure, or null. Host callback exceptions propagate. */
    fun start(): Exception?

    /** Pauses the session. */
    fun stop()

    /** [start] returned [exception]: native resume failed. */
    fun onStartFailed(exception: Exception)

    /** Logs a hand-back exception. Must not throw from the posted callback. */
    fun onException(exception: Exception)
}

/**
 * Applies [CameraHandover] to sessions: who is paused, who is resumed, and what happens when a
 * resume fails. This is everything `ARCore` does about sharing the camera, kept apart from the
 * ARCore types so that it is a JVM test.
 *
 * @param postToMainThread runs a block on the main thread after the current dispatch.
 */
internal class CameraArbiter(private val postToMainThread: (() -> Unit) -> Unit) {

    private val handover = CameraHandover<CameraClient>()

    /**
     * [client] resumes: the session that was running pauses first.
     *
     * A resume that fails must not leave the screen it took the camera from frozen, nor escape
     * into the lifecycle observer that called it: the claim is dropped, the failure goes to
     * [CameraClient.onStartFailed], and the camera returns to the previous session.
     */
    @MainThread
    fun resume(client: CameraClient) {
        if (!client.canRun || client.isRunning) return
        handover.claim(client)?.let { previous ->
            if (previous.isRunning) previous.stop()
            previous.isWaitingForCamera = true
        }
        if (!start(client)) {
            handover.release(client)
            handBack(reportExceptions = false)
        }
    }

    /**
     * [client] pauses and gives up its turn.
     *
     * A session it had taken the camera from is resumed, but only after the current dispatch:
     * an activity pausing two sessions in a row must not reopen the camera between them. By the
     * time the posted block runs, the second one has left the queue too. What it serves is a
     * screen paused on its own by a narrower lifecycle while the activity, and a session under
     * it, stay resumed.
     */
    @MainThread
    fun pause(client: CameraClient) {
        handover.release(client)
        client.isWaitingForCamera = false
        if (client.isRunning) client.stop()
        if (handover.holder != null) postToMainThread { handBack() }
    }

    /**
     * [client] is closed by [close]; the camera goes back to the session entitled to it once
     * [close] reports, on the main thread, that it is done.
     *
     * The close may finish later (#4771: ARCore releases the camera off the main thread), and
     * no session can open the camera before the closing one has let it go, so the hand back
     * waits for it. [client] leaves the queue at once: a session resuming meanwhile does not
     * try to stop it.
     */
    @MainThread
    fun destroy(client: CameraClient, close: (onClosed: () -> Unit) -> Unit) {
        handover.release(client)
        client.isWaitingForCamera = false
        close { handBack() }
    }

    /**
     * A resume gave up waiting for a session that is still closing (`resumeOnceCameraFree`):
     * the next close to finish owes it the camera.
     */
    var isResumeDeferred = false

    /**
     * [close] closes a session that never claimed the camera, so it has none to hand back: a
     * session the app paused itself stays paused. Only a resume put off by this very close
     * ([isResumeDeferred]) is served when it is done.
     */
    @MainThread
    fun closeUnclaimed(close: (onClosed: () -> Unit) -> Unit) {
        close { if (isResumeDeferred) handBack() }
    }

    /**
     * Resumes the session entitled to the camera when it is not running: a predictive back
     * gesture that previews an AR screen and is then cancelled leaves the first screen in place,
     * and its camera has to come back. A session that cannot take it is skipped.
     */
    private fun handBack(reportExceptions: Boolean = true) {
        isResumeDeferred = false
        val next = handover.holder ?: return
        if (next.isRunning) return
        if (!next.canRun || !start(next, reportExceptions)) {
            handover.release(next)
            next.isWaitingForCamera = false
            handBack(reportExceptions)
        }
    }

    /** Direct calls propagate host exceptions; a posted hand-back has no caller to catch them. */
    private fun start(client: CameraClient, reportExceptions: Boolean = false): Boolean {
        // Clear before start: onSessionResumed may throw after the native resume succeeded.
        client.isWaitingForCamera = false
        try {
            val failure = client.start() ?: return true
            client.onStartFailed(failure)
            return false
        } catch (exception: Exception) {
            if (!reportExceptions) throw exception
            client.onException(exception)
            // A host callback can throw after the camera has resumed. Keep its claim while
            // it is running so another session cannot take the camera without pausing it.
            return client.isRunning
        }
    }
}
