package io.github.sceneview.ar.replay

/** Release variants contain no session-update fault injection. */
internal fun beforeARSessionUpdate(@Suppress("UNUSED_PARAMETER") probe: ARSessionProbe?) = Unit
