package io.github.sceneview.ar.replay

/** Release variants contain no session-update fault injection: every update runs. */
internal fun beforeARSessionUpdate(@Suppress("UNUSED_PARAMETER") probe: ARSessionProbe?): Boolean = true
