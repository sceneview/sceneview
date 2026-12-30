package io.github.sceneview.ar.replay

import androidx.annotation.RestrictTo
import com.google.ar.core.Session
import com.google.ar.core.exceptions.FatalException
import java.util.concurrent.atomic.AtomicReference

/** Debug-variant seam used by SceneView's demo QA harness to fail one session update. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
interface ARSessionUpdateFailureProbe {
    /** Returns `true` when the pending session update must take ARCore's fatal failure path. */
    fun shouldFailSessionUpdate(): Boolean
}

/**
 * Debug-variant seam used by SceneView's demo QA harness to freeze the camera image.
 *
 * Not a probe method: a demo wraps its probe in others, and any of them would swallow it.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
object ARSessionUpdateHold {
    /**
     * `true` skips every session update. The camera image and every pose stay as they are while
     * the scene keeps drawing, so two pictures differ only by what the test changed.
     */
    @Volatile var held = false
}

/** Whether the pending session update must run. */
internal fun beforeARSessionUpdate(probe: ARSessionProbe?): Boolean {
    if ((probe as? ARSessionUpdateFailureProbe)?.shouldFailSessionUpdate() == true) {
        throw FatalException("QA forced an ARCore session update failure")
    }
    return !ARSessionUpdateHold.held
}

private val refusedSession = AtomicReference<Session?>()

/**
 * Refuse every resume of this session, including the recorder's deferred attempts.
 * The replacement created by Try again must open the real camera.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun withCameraResumeRefused(session: Session, block: () -> Unit) {
    check(refusedSession.compareAndSet(null, session))
    try {
        block()
    } finally {
        refusedSession.set(null)
    }
}

internal fun beforeARSessionResume(session: Session) {
    if (session === refusedSession.get()) throw FatalException("QA forced an ARCore camera resume failure")
}
