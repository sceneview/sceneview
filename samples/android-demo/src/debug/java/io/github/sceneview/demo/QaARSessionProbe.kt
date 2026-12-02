// ARSessionUpdateFailureProbe is @RestrictTo(LIBRARY_GROUP): the SceneView QA seam, shared on
// purpose with this debug-only demo code, which lives in the samples group.
@file:Suppress("RestrictedApi")

package io.github.sceneview.demo

import android.content.Intent
import com.google.ar.core.Frame
import com.google.ar.core.Session
import io.github.sceneview.ar.replay.ARSessionProbe
import io.github.sceneview.ar.replay.ARSessionUpdateFailureProbe
import io.github.sceneview.node.Node

/** Parses and installs debug-only AR session fault injection for device QA. */
internal object QaARSessionProbe {
    private const val EXTRA_FATAL_AFTER_FRAMES = "qa_fatal_after_frames"

    fun resolve(intent: Intent?, delegate: ARSessionProbe?): ARSessionProbe? {
        val frames = intent
            ?.takeIf { it.hasExtra(EXTRA_FATAL_AFTER_FRAMES) }
            ?.getIntExtra(EXTRA_FATAL_AFTER_FRAMES, -1)
            ?.takeIf { it >= 0 }
            ?: return delegate
        return FatalSessionFailureProbe(delegate, FailOnceAfterUpdatedFrames(frames))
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
