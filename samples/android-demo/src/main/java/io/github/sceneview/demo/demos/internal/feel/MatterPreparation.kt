package io.github.sceneview.demo.demos.internal.feel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** Opening first; remaining samples are prepared serially only after its frame is revealed. */
internal class MatterPreparation {
    private val ready = mutableSetOf<FeelMaterial>()
    private val requests = mutableMapOf<FeelMaterial, Deferred<Unit>>()

    fun prepared(kind: FeelMaterial) { ready += kind }

    /** Called on Main. A user request can overtake a CPU bake, but never duplicate its upload. */
    fun request(scope: CoroutineScope, kind: FeelMaterial, prepare: suspend () -> Unit): Deferred<Unit> =
        requests.getOrPut(kind) {
            scope.async {
                prepare()
                prepared(kind)
            }
        }

    fun next(selected: FeelMaterial, revealed: Boolean): FeelMaterial? = when {
        FeelMaterial.MemoryFoam !in ready -> FeelMaterial.MemoryFoam
        !revealed -> null
        selected !in ready -> selected
        else -> FeelMaterial.entries.firstOrNull { it !in ready }
    }

    companion object {
        const val FRAMES_BETWEEN_MATERIALS = 4
    }
}

/**
 * Until every shader is ready, holds an idle orbit that is due, so each sample still finds a calm
 * stage for its hidden first draw ([MatterPrewarm]). An orbit due for [LIMIT_MILLIS] starts
 * anyway: a slow driver never freezes it. A touch starts that count over.
 */
internal class MatterShaderHold {
    private var dueAt: Long? = null
    private var ended = false

    fun end() { ended = true }

    /** [orbitAt]: when the orbit is due to start, null while a finger is down. */
    fun holds(now: Long, orbitAt: Long?): Boolean {
        if (ended) return false
        if (orbitAt == null) dueAt = null
        else if (dueAt == null && now >= orbitAt) dueAt = now
        return dueAt?.let { now - it < LIMIT_MILLIS } ?: true
    }

    companion object {
        const val LIMIT_MILLIS = 6_000L
    }
}
