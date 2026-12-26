package io.github.sceneview.material

import com.google.android.filament.MaterialInstance
import io.github.sceneview.Entity
import io.github.sceneview.model.Model
import io.github.sceneview.node.ModelNode
import io.github.sceneview.safeDestroyMaterialInstance
import java.util.WeakHashMap

/**
 * The materials given to single parts of a model by [io.github.sceneview.node.ModelPart] (#4386).
 *
 * gltfio gives one material instance to all the primitives of a model instance that name the same
 * glTF material: the four wheels of a car. A part is therefore changed on a copy of its own.
 *
 * Kept per model, not per node: the renderables keep their materials when a node leaves, and a node
 * rebuilt around the same instance finds the part as it was left. The copies go with the model, just
 * before it: Filament aborts on a material instance whose texture is gone, drawn or not.
 *
 * Main thread only, like every Filament call.
 */
internal object PartMaterials {

    /** What one primitive of one instance was given. */
    private class Changed {
        /** What the model itself draws the part with: its glTF material, or that of a variant. */
        var original: MaterialInstance? = null

        /** What was last bound here: [copy], or a material of the app. */
        var assigned: MaterialInstance? = null

        var copy: MaterialInstance? = null

        /** The app holds [copy], and may draw something else with it. */
        var isCopyHandedOut = false

        /** The copies the app held that no longer draw the part. */
        val retired = mutableListOf<MaterialInstance>()
    }

    // Weak: a model dropped without destroyModel still frees its entry.
    private val byModel = WeakHashMap<Model, HashMap<Pair<Entity, Int>, Changed>>()

    private fun find(node: ModelNode.RenderableNode, primitive: Int): Changed? =
        byModel[node.model]?.get(node.entity to primitive)

    private fun MaterialInstance?.isSame(other: MaterialInstance) =
        this != null && handleOf(this) { it.nativeObject } == other.nativeObject

    /** What the model itself draws this primitive with. */
    fun original(node: ModelNode.RenderableNode, primitive: Int): MaterialInstance {
        val bound = node.getMaterialInstanceAt(primitive)
        val changed = find(node, primitive) ?: return bound
        // Something else bound another material since, a variant of the model: that is the model's.
        return changed.original?.takeIf { changed.assigned.isSame(bound) } ?: bound
    }

    /** The copy that draws this primitive alone, made on the first call from what it is drawn with. */
    fun own(node: ModelNode.RenderableNode, primitive: Int, handOut: Boolean): MaterialInstance {
        val bound = node.getMaterialInstanceAt(primitive)
        val copy = find(node, primitive)?.copy?.takeIf { it.isSame(bound) } ?: run {
            val copy = MaterialInstance.duplicate(bound)
            bound.materialOrNull?.let { materialRegistry.register(copy, it) }
            assign(node, primitive, copy)
            find(node, primitive)!!.copy = copy
            copy
        }
        if (handOut) find(node, primitive)!!.isCopyHandedOut = true
        return copy
    }

    /** Draws this primitive with [material], and remembers what the model drew it with. */
    fun assign(node: ModelNode.RenderableNode, primitive: Int, material: MaterialInstance) {
        if (material.isSame(node.getMaterialInstanceAt(primitive))) return
        val original = original(node, primitive)
        val changed = byModel.getOrPut(node.model) { HashMap() }.getOrPut(node.entity to primitive) { Changed() }
        node.setMaterialInstanceAt(primitive, material)
        changed.original = original
        changed.assigned = material
        changed.dropCopy(node)
    }

    /** Draws this primitive as the model does again. */
    fun reset(node: ModelNode.RenderableNode, primitive: Int) {
        val changed = find(node, primitive) ?: return
        val original = original(node, primitive)
        if (!original.isSame(node.getMaterialInstanceAt(primitive))) node.setMaterialInstanceAt(primitive, original)
        changed.original = null
        changed.assigned = null
        changed.dropCopy(node)
    }

    /** Destroys the copy that no longer draws the part, unless the app can still use it. */
    private fun Changed.dropCopy(node: ModelNode.RenderableNode) {
        val copy = copy ?: return
        if (isCopyHandedOut) retired += copy else node.engine.safeDestroyMaterialInstance(copy)
        this.copy = null
        isCopyHandedOut = false
    }

    /** The copies that draw parts of [model], in all its instances. */
    fun copies(model: Model): List<MaterialInstance> = byModel[model]?.values?.mapNotNull { it.copy }.orEmpty()

    /** Destroys every copy made for [model]. Its renderables take the model's own materials first. */
    fun destroy(model: Model) {
        val changes = byModel.remove(model) ?: return
        val engine = model.engine
        val renderables = engine.renderableManager
        for ((part, changed) in changes) {
            val (entity, primitive) = part
            val renderable = renderables.getInstance(entity)
            val original = changed.original
            if (renderable != 0 && original != null && primitive < renderables.getPrimitiveCount(renderable) &&
                changed.copy.isSame(renderables.getMaterialInstanceAt(renderable, primitive))
            ) {
                renderables.setMaterialInstanceAt(renderable, primitive, original)
            }
            changed.copy?.let(engine::safeDestroyMaterialInstance)
            changed.retired.forEach(engine::safeDestroyMaterialInstance)
        }
    }

    /** Forgets [model] when the engine, and the copies with it, are gone already. */
    fun forget(model: Model) {
        byModel.remove(model)?.values?.forEach { changed ->
            (changed.retired + listOfNotNull(changed.copy)).forEach(materialRegistry::forget)
        }
    }
}
