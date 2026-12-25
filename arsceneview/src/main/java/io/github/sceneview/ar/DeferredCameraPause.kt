package io.github.sceneview.ar

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import com.google.android.filament.Engine
import com.google.android.filament.Fence
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.isValid

private const val CAMERA_PAUSE_TIMEOUT_MS = 2_000L
private const val POLL_MS = 16L

internal interface CameraDrawDrain {
    /** True when finished, false on failure, null while still in flight. */
    fun poll(): Boolean?
    fun release()
}

/**
 * Filament 1.77.3, filament/src/details/{Engine,Fence}.cpp: a fence alone only marks
 * render-thread progress. flushAndWait(0) queues driver.finish() without waiting for it.
 * A second fence behind that finish lets us observe GPU completion across main-loop turns.
 * Flush it once because the parked render loop will no longer submit commands (#4493).
 */
internal class FilamentCameraDrawDrain(private val engine: Engine) : CameraDrawDrain {
    private var fence: Fence? = null

    @MainThread
    override fun poll(): Boolean? {
        if (!engine.isValid || engine.isPaused) return false
        val current = fence ?: run {
            if (engine.flushAndWait(0L)) return true
            engine.createFence().also {
                fence = it
                engine.flush()
            }
        }
        return when (current.wait(Fence.Mode.DONT_FLUSH, 0L)) {
            Fence.FenceStatus.CONDITION_SATISFIED -> true
            Fence.FenceStatus.TIMEOUT_EXPIRED -> null
            else -> false
        }
    }

    @MainThread
    override fun release() {
        fence?.let { if (engine.isValid) engine.destroyFence(it) }
        fence = null
    }
}

/**
 * One host interruption. Even the initial submission runs after onPause returns. A Handler
 * keeps working without display frames and serializes every poll with resume and teardown.
 */
internal class DeferredCameraPause(
    private val session: ARSession,
    private val drain: CameraDrawDrain?,
    private val pause: () -> Unit,
) : Runnable {
    private val handler = Handler(Looper.getMainLooper())
    private val startedMs = SystemClock.uptimeMillis()
    private var finished = false

    @MainThread
    fun start() {
        session.pendingHostPause = this
        if (!handler.post(this)) force("handler unavailable")
    }

    override fun run() {
        if (session.pendingHostPause !== this) return
        if (session.isClosed) return force("session close")
        if (drain == null) return finish(drained = true)
        val deadline = startedMs + CAMERA_PAUSE_TIMEOUT_MS
        if (SystemClock.uptimeMillis() >= deadline) return finish(drained = false)
        val drained = try {
            drain.poll()
        } catch (failure: RuntimeException) {
            Log.w("SceneView", "Could not check camera draws", failure)
            false
        }
        if (drained != null) {
            finish(drained)
        } else if (session.pendingHostPause === this) {
            val next = minOf(SystemClock.uptimeMillis() + POLL_MS, deadline)
            if (!handler.postAtTime(this, next)) force("handler unavailable")
        }
    }

    @MainThread
    fun cancelForResume() = finish(drained = false, cancelled = true)

    @MainThread
    fun force(reason: String) = finish(drained = false, forcedBy = reason)

    /** As in [ARSession.beginClose], a host callback failure must not prevent native close. */
    @MainThread
    fun forceBeforeClose(reason: String) {
        try {
            force(reason)
        } catch (failure: RuntimeException) {
            Log.w("ARCore", "Pause before session close failed", failure)
        }
    }

    private fun finish(drained: Boolean, cancelled: Boolean = false, forcedBy: String? = null) {
        if (finished || session.pendingHostPause !== this) return
        // Disarm before any host callback can re-enter. Keep the request visible to a direct
        // worker close until the native pause has taken place.
        finished = true
        handler.removeCallbacks(this)
        val waitMs = SystemClock.uptimeMillis() - startedMs
        try {
            drain?.release()
        } catch (failure: RuntimeException) {
            Log.w("SceneView", "Could not release camera draw fence", failure)
        }
        if (cancelled) {
            session.pendingHostPause = null
            Log.d("SceneView", "AR deferred pause cancelled by resume waitMs=$waitMs")
            return
        }
        if (forcedBy != null) Log.d("SceneView", "AR deferred pause forced by $forcedBy")
        Log.d("SceneView", "AR camera before pause drained=$drained waitMs=$waitMs")
        try {
            pause()
        } finally {
            if (session.pendingHostPause === this) session.pendingHostPause = null
        }
    }
}
