package io.github.sceneview.demo

import android.content.Intent
import io.github.sceneview.ar.replay.ARSessionProbe

/** Release variants accept only ordinary AR probes and contain no QA fault trigger. */
internal object QaARSessionProbe {
    fun resolve(
        @Suppress("UNUSED_PARAMETER") intent: Intent?,
        delegate: ARSessionProbe?,
    ): ARSessionProbe? = delegate
}
