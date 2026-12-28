// ARSessionUpdate* are @RestrictTo(LIBRARY_GROUP): the SceneView QA seam, shared on
// purpose with this debug-only demo code, which lives in the samples group.
@file:Suppress("RestrictedApi")

package io.github.sceneview.demo

import android.content.Intent
import android.os.SystemClock
import com.google.ar.core.Frame
import com.google.ar.core.PlaybackStatus
import com.google.ar.core.Session
import io.github.sceneview.ar.replay.ARReplayProbe
import io.github.sceneview.ar.replay.ARSessionProbe
import io.github.sceneview.ar.replay.ARSessionUpdateFailureProbe
import io.github.sceneview.ar.replay.ARSessionUpdateHold
import io.github.sceneview.demo.ar.ReplayModelSight
import io.github.sceneview.node.Node

/** Installs the debug-only replay observer and optional session fault injection for device QA. */
internal object QaARSessionProbe {
    private const val EXTRA_FATAL_AFTER_FRAMES = "qa_fatal_after_frames"

    fun resolve(intent: Intent?, delegate: ARSessionProbe?): ARSessionProbe? {
        val probe = if (delegate is ARReplayProbe) ReplayCameraProbe(delegate) else delegate
        val frames = intent
            ?.takeIf { it.hasExtra(EXTRA_FATAL_AFTER_FRAMES) }
            ?.getIntExtra(EXTRA_FATAL_AFTER_FRAMES, -1)
            ?.takeIf { it >= 0 }
            ?: return probe
        return FatalSessionFailureProbe(probe, FailOnceAfterUpdatedFrames(frames))
    }
}

/** Counts new camera frames delivered to the scene. The screenshot confirms presentation. */
internal class ReplayCameraProbe(val replay: ARReplayProbe) : ARSessionProbe {
    override val playbackDataset get() = replay.playbackDataset

    @Volatile
    var freshFrames: Int = 0
        private set
    private var lastTimestamp = 0L
    private var lastSession: Session? = null

    /**
     * Set to freeze the camera image once this accepted the [ReplayModelSight] of
     * [holdAfterFrames] frames in a row, so the pictures with and without the model compare.
     * Set back to `null` to go on. Main thread only.
     */
    var holdWhen: ((ReplayModelSight) -> Boolean)? = null
        set(value) {
            ARSessionUpdateHold.held = false
            acceptedFrames = 0
            field = value
        }
    var holdAfterFrames = 1
    private var acceptedFrames = 0
    private var acceptedSinceMillis = 0L
    val held: Boolean get() = ARSessionUpdateHold.held

    /** The last sight read while [holdWhen] was set: the held one once [held]. */
    @Volatile var modelSight: ReplayModelSight? = null
        private set
    private var readSight: () -> ReplayModelSight? = { null }

    /**
     * The held sight where the model is now: a demo may move its model in answer to the frame that
     * was held, after [modelSight] was read. Main thread only.
     */
    fun readHeldSight(): ReplayModelSight? = readSight().also { modelSight = it }

    // Only the overlay test needs continuity. Inspect the live session on its frame
    // thread, never via JNI from the instrumentation or PixelCopy thread.
    @Volatile var checkContinuity = false
    @Volatile var discontinuity: String? = null
        private set

    override fun onSessionFrame(session: Session, frame: Frame, nodes: List<Node>) {
        val timestamp = frame.timestamp
        if (checkContinuity && discontinuity == null) {
            val status = session.playbackStatus
            discontinuity = when {
                session !== lastSession -> "ARCore session replaced"
                status != PlaybackStatus.OK -> "playbackStatus=$status"
                timestamp != 0L && timestamp < lastTimestamp -> "timestamp rewound $lastTimestamp -> $timestamp"
                else -> null
            }
        }
        if (session !== lastSession) {
            lastSession = session
            lastTimestamp = 0L
            freshFrames = 0
        }
        val fresh = timestamp != 0L && timestamp != lastTimestamp
        if (fresh) {
            lastTimestamp = timestamp
            freshFrames++
        }
        replay.onSessionFrame(session, frame, nodes)
        if (fresh) holdWhen?.let { accepts ->
            readSight = { ReplayModelSight.read(frame, nodes, session) }
            holdOnceSettled(readSight(), accepts)
        }
    }

    private fun holdOnceSettled(sight: ReplayModelSight?, accepts: (ReplayModelSight) -> Boolean) {
        modelSight = sight
        if (sight == null || !accepts(sight)) {
            acceptedFrames = 0
            return
        }
        if (acceptedFrames++ == 0) acceptedSinceMillis = SystemClock.uptimeMillis()
        ARSessionUpdateHold.held = acceptedFrames >= holdAfterFrames &&
            SystemClock.uptimeMillis() - acceptedSinceMillis >= HOLD_AFTER_MILLIS
    }

    private companion object {
        /** The entrance animation of a placed model is over. */
        const val HOLD_AFTER_MILLIS = 500L
    }
}

internal class FailOnceAfterUpdatedFrames(private val targetFrames: Int) {
    private var updatedFrames = 0
    private var failureConsumed = false

    init {
        require(targetFrames >= 0) { "targetFrames must not be negative" }
    }

    fun onFrameUpdated() {
        if (!failureConsumed) updatedFrames++
    }

    fun shouldFailNow(): Boolean {
        if (failureConsumed || updatedFrames < targetFrames) return false
        failureConsumed = true
        return true
    }
}

private class FatalSessionFailureProbe(
    private val delegate: ARSessionProbe?,
    private val countdown: FailOnceAfterUpdatedFrames,
) : ARSessionProbe, ARSessionUpdateFailureProbe {

    override val playbackDataset get() = delegate?.playbackDataset

    override fun shouldFailSessionUpdate(): Boolean = countdown.shouldFailNow()

    override fun onSessionFrame(session: Session, frame: Frame, nodes: List<Node>) {
        countdown.onFrameUpdated()
        delegate?.onSessionFrame(session, frame, nodes)
    }
}
