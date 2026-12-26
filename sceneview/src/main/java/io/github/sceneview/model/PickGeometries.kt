package io.github.sceneview.model

import io.github.sceneview.loaders.GltfPickGeometry
import java.util.WeakHashMap

/**
 * What tells the tapped part of a model, for every instance of it (#4386).
 *
 * @property nodes the mesh of each entity, in the order of `ModelInstance.getEntities()`.
 * @property inverseBinds the inverse bind matrices of each skin.
 */
internal class PickGeometry(
    val nodes: List<GltfPickGeometry.Node?>,
    val inverseBinds: List<FloatArray?>,
)

/** The [PickGeometry] of each model `ModelLoader` loaded, by identity. */
internal object PickGeometries {
    // Weak: a model dropped without destroyModel still frees its entry.
    private val byModel = WeakHashMap<Model, PickGeometry>()

    /**
     * Records [geometry] for [model]. To be called on the main thread as soon as the model is
     * loaded: its nodes are told apart by where the glTF puts them, and nothing has moved them yet.
     */
    fun record(model: Model, geometry: GltfPickGeometry?) {
        val order = geometry?.nodesInEntityOrder(model.instance.entityTrees())
        if (order == null) byModel.remove(model) else {
            byModel[model] = PickGeometry(order.map { geometry.nodes[it] }, geometry.inverseBinds)
        }
    }

    fun forget(model: Model) {
        byModel.remove(model)
    }

    operator fun get(model: Model): PickGeometry? = byModel[model]

    /** The entities of this instance, root by root, as [GltfPickGeometry.nodesInEntityOrder] reads them. */
    private fun ModelInstance.entityTrees(): List<GltfPickGeometry.Tree> {
        val transforms = engine.transformManager
        val renderables = engine.renderableManager
        val entities = entities
        fun transformOf(position: Int) = transforms.getInstance(entities[position])
        fun renderableOf(position: Int) = renderables.getInstance(entities[position])
        val roots = entities.indices.filter { transforms.getParent(transformOf(it)) == root }
        return roots.mapIndexed { i, first ->
            val positions = (first until roots.getOrElse(i + 1) { entities.size }).toList()
            val structure = positions.flatMap { position ->
                val renderable = renderableOf(position)
                listOf(
                    transforms.getChildCount(transformOf(position)),
                    if (renderable != 0) renderables.getPrimitiveCount(renderable) else 0,
                )
            }
            GltfPickGeometry.Tree(positions.toIntArray(), structure.toIntArray()) {
                FloatArray(positions.size * GltfPickGeometry.PLACE_SIZE) { Float.NaN }.also { places ->
                    val matrix = FloatArray(16)
                    positions.forEachIndexed { index, position ->
                        val at = index * GltfPickGeometry.PLACE_SIZE
                        transforms.getTransform(transformOf(position), matrix).copyInto(places, at)
                        val renderable = renderableOf(position)
                        if (renderable != 0) {
                            val box = renderables.getAxisAlignedBoundingBox(renderable, null)
                            for (axis in 0 until 3) {
                                places[at + 16 + axis] = box.center[axis] - box.halfExtent[axis]
                                places[at + 19 + axis] = box.center[axis] + box.halfExtent[axis]
                            }
                        }
                    }
                }
            }
        }
    }
}
