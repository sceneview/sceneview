package io.github.sceneview.ar.replay

import androidx.annotation.RestrictTo
import com.google.ar.core.exceptions.FatalException

/** Debug-variant seam used by SceneView's demo QA harness to fail or hold session updates. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ARSessionUpdateFailureProbe {
    /** Returns `true` when the pending session update must take ARCore's fatal failure path. */
    fun shouldFailSessionUpdate(): Boolean

    /**
     * Returns `true` to skip the pending session update. The camera image and every pose stay
     * as they are while the scene keeps drawing, so two pictures differ only by what the test
     * changed.
     */
    fun shouldHoldSessionUpdate(): Boolean = false
}

/** Whether the pending session update must run. */
internal fun beforeARSessionUpdate(probe: ARSessionProbe?): Boolean {
    val qa = probe as? ARSessionUpdateFailureProbe ?: return true
    if (qa.shouldFailSessionUpdate()) {
        throw FatalException("QA forced an ARCore session update failure")
    }
    return !qa.shouldHoldSessionUpdate()
}
