package io.github.sceneview.material

import androidx.compose.runtime.snapshots.Snapshot
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import io.github.sceneview.FrameRateGate
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Wakes the scenes that went to sleep when one of SceneView's setters changes a material.
 *
 * A [MaterialInstance] is Filament's: it knows neither the scenes nor the engine that draw it, so
 * every parked `SceneView` draws again for a moment. Only a parked one: a scene that is awake
 * draws another frame anyway, and a setter called on each of its frames must not hold it open.
 * Same for a value that was already there, which a `SideEffect` writes on every recomposition.
 *
 * `ARSceneView` is not concerned: it draws every camera image.
 *
 * Filament's own `MaterialInstance.setParameter` goes past this, and nothing can observe it: the
 * app calls `requestRender()` after it.
 */
internal object MaterialWrites {
    private val gates = CopyOnWriteArrayList<FrameRateGate>()

    /** The last value each parameter got from one of our setters. */
    private val values: MutableMap<MaterialInstance, MutableMap<String, Any>> =
        Collections.synchronizedMap(WeakHashMap())

    fun watch(gate: FrameRateGate) {
        gates.addIfAbsent(gate)
    }

    fun unwatch(gate: FrameRateGate) {
        gates.remove(gate)
    }

    fun written(instance: MaterialInstance, name: String, value: Any) {
        if (values.getOrPut(instance) { mutableMapOf() }.put(name, value) == value) return
        // A setter may run in a composition, which must not subscribe to the gates.
        Snapshot.withoutReadObservation {
            gates.forEach { if (it.isSettled) it.requestRender() }
        }
    }
}

internal fun MaterialInstance.write(name: String, value: Float) {
    setParameter(name, value)
    MaterialWrites.written(this, name, value)
}

internal fun MaterialInstance.write(name: String, value: Int) {
    setParameter(name, value)
    MaterialWrites.written(this, name, value)
}

internal fun MaterialInstance.write(name: String, texture: Texture, sampler: TextureSampler) {
    setParameter(name, texture, sampler)
    MaterialWrites.written(this, name, texture)
}

/** [values] are the parameter's components: a copy, since the vector types are mutable. */
internal inline fun MaterialInstance.write(name: String, vararg values: Any, set: () -> Unit) {
    set()
    MaterialWrites.written(this, name, values.asList())
}
