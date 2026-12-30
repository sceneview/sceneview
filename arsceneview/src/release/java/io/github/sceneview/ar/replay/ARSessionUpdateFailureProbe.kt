package io.github.sceneview.ar.replay

import com.google.ar.core.Session

/** Release variants contain no session-update fault injection: every update runs. */
internal fun beforeARSessionUpdate(@Suppress("UNUSED_PARAMETER") probe: ARSessionProbe?): Boolean = true

@Suppress("NOTHING_TO_INLINE", "UNUSED_PARAMETER")
internal inline fun beforeARSessionResume(session: Session) = Unit
