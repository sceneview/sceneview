package io.github.sceneview.material

import androidx.compose.runtime.snapshots.Snapshot
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import io.github.sceneview.FrameRateGate
import io.github.sceneview.SceneRenderInvalidators

/**
 * Tells the views that one of our setters wrote [value] to a parameter of this material, so that
 * a view at rest draws it. A `null` [value] is one that cannot be compared: a texture, whose
 * content may have changed behind the same object.
 *
 * Filament's own `MaterialInstance.setParameter` goes past this, and nothing can observe it: the
 * app calls `requestRender()` after it.
 */
private fun MaterialInstance.written(name: String, value: Any?) {
    val material = nativeObject
    // A setter may run in a composition, which must not subscribe to the state of the views.
    Snapshot.withoutReadObservation {
        SceneRenderInvalidators.forEachView { scene, view -> view.materialWritten(scene, material, name, value) }
    }
}

internal fun MaterialInstance.write(name: String, value: Float) {
    setParameter(name, value)
    written(name, value)
}

internal fun MaterialInstance.write(name: String, value: Int) {
    setParameter(name, value)
    written(name, value)
}

internal fun MaterialInstance.write(name: String, texture: Texture, sampler: TextureSampler) {
    setParameter(name, texture, sampler)
    written(name, null)
}

/** [values] are the parameter's components: a copy, since the vector types are mutable. */
internal fun MaterialInstance.write(name: String, vararg values: Any, set: () -> Unit) {
    set()
    written(name, values.asList())
}

/**
 * Decides whether a material write changes the picture of one view at rest, see [written].
 *
 * Only a view at rest is woken: one that is awake draws another frame anyway, and a write made on
 * each of its frames must not hold it open. And only for a material it draws, with a value that is
 * not already on screen, or a `SideEffect` that writes a colour on every recomposition would keep
 * the view awake for good.
 *
 * Materials are told apart by their native object: `node.materialInstances` returns new Java
 * objects on every read. A native address can be reused once its material is destroyed, so nothing
 * here outlives a node that enters or leaves the scene, nor a change that something else announced
 * to the [FrameRateGate]. A view cannot draw another material without one of the two.
 */
internal class ShownMaterials {

    /** @property submitted [FrameRateGate.submittedCount] at the write. A later frame shows it. */
    private class Written(val value: Any, val submitted: Int)

    private val writes = HashMap<Long, HashMap<String, Written>>()

    /** What the view at rest draws, read from Filament on the first write that asks. */
    private var drawn: Set<Long>? = null

    /** [FrameRateGate.askedCount] when [writes] and [drawn] were last known to hold. */
    private var asked = -1

    @Synchronized
    fun written(gate: FrameRateGate, material: Long, name: String, value: Any?, readDrawn: () -> Set<Long>) {
        if (asked != gate.askedCount || writes.size > MAX_MATERIALS) {
            forget()
            asked = gate.askedCount
        }
        val atRest = gate.isSettled
        if (atRest && material !in (drawn ?: readDrawn().also { drawn = it })) return
        if (value != null) {
            val last = writes.getOrPut(material) { HashMap() }
            val previous = last[name]
            if (previous?.value != value) {
                last[name] = Written(value, gate.submittedCount)
            } else if (previous.submitted != gate.submittedCount) {
                return // On screen already.
            }
        }
        if (atRest) {
            gate.requestRender()
            asked = gate.askedCount
        }
    }

    @Synchronized
    fun forget() {
        writes.clear()
        drawn = null
    }

    private companion object {
        /** A view that never draws, in a stopped activity, must not collect every material. */
        const val MAX_MATERIALS = 4096
    }
}

/** The native objects of the materials [engine] draws in this scene. */
internal fun Scene.materials(engine: Engine): Set<Long> {
    val renderables = engine.renderableManager
    val materials = HashSet<Long>()
    forEach { entity ->
        val renderable = renderables.getInstance(entity)
        if (renderable != 0) {
            for (primitive in 0 until renderables.getPrimitiveCount(renderable)) {
                renderables.getMaterialInstanceAt(renderable, primitive)?.let { materials += it.nativeObject }
            }
        }
    }
    return materials
}
