package io.github.sceneview.ar.replay

import androidx.annotation.RestrictTo
import com.google.ar.core.exceptions.FatalException

/** Debug-variant seam used by SceneView's demo QA harness to fail one session update. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ARSessionUpdateFailureProbe {
    /** Returns `true` when the pending session update must take ARCore's fatal failure path. */
    fun shouldFailSessionUpdate(): Boolean
}

internal fun beforeARSessionUpdate(probe: ARSessionProbe?) {
    if ((probe as? ARSessionUpdateFailureProbe)?.shouldFailSessionUpdate() == true) {
        throw FatalException("QA forced an ARCore session update failure")
    }
}
