package io.github.sceneview.model

import io.github.sceneview.loaders.GltfPickGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import java.util.WeakHashMap
import java.util.concurrent.FutureTask

/**
 * What tells the tapped part of a model, for every instance of it (#4386).
 *
 * @property nodes the mesh of each entity, in the order of `ModelInstance.getEntities()`.
 * @property inverseBinds the inverse bind matrices of each skin.
 */
internal class PickGeometry(
    val nodes: List<GltfPickGeometry.Node?>,
    val inverseBinds: List<FloatArray?>,
) {
    /** What its triangles weigh. Two nodes can share a mesh. */
    val byteCount: Long =
        nodes.flatMap { it?.shapes.orEmpty() }.mapNotNullTo(HashSet()) { it.mesh }.sumOf { it.byteCount }

    fun withoutTriangles() = PickGeometry(
        nodes.map { node ->
            node?.let { GltfPickGeometry.Node(it.shapes.map { s -> GltfPickGeometry.Shape(null, s.box, s.isSurface) }, it.skin) }
        },
        inverseBinds,
    )
}

/**
 * The [PickGeometry] of each model, by identity. All their triangles together stay under [maxBytes]:
 * every model pays for them, tapped or not. The one that would go past it keeps its boxes.
 */
internal class PickGeometryStore<K : Any>(private val maxBytes: Long) {

    private class Entry {
        var byteCount = 0L
        lateinit var reading: FutureTask<PickGeometry?>
    }

    // Weak: a model dropped without destroyModel still frees its entry.
    private val entries = WeakHashMap<K, Entry>()

    /** Records what [read] returns for [model]. In the background, a tap that comes first waits for it. */
    fun record(model: K, inBackground: Boolean, read: () -> PickGeometry?) {
        val entry = Entry()
        entry.reading = FutureTask { runCatching(read).getOrNull()?.let { fit(entry, it) } }
        synchronized(entries) { entries[model] = entry }
        if (inBackground) Dispatchers.Default.asExecutor().execute(entry.reading) else entry.reading.run()
    }

    private fun fit(entry: Entry, geometry: PickGeometry): PickGeometry = synchronized(entries) {
        if (entries.values.sumOf { it.byteCount } + geometry.byteCount > maxBytes) return geometry.withoutTriangles()
        entry.byteCount = geometry.byteCount
        geometry
    }

    fun forget(model: K) {
        synchronized(entries) { entries.remove(model) }
    }

    operator fun get(model: K): PickGeometry? {
        val reading = synchronized(entries) { entries[model] }?.reading ?: return null
        reading.run() // Here, if the background has not begun.
        return reading.get()
    }
}

/** The [PickGeometry] of each model `ModelLoader` loaded. */
internal object PickGeometries {
    private val store = PickGeometryStore<Model>(maxBytes = 24L * 1024 * 1024)

    /**
     * Records what [read] returns for [model]. To be called on the main thread as soon as the model
     * is loaded: its nodes are told apart by where the glTF puts them, and nothing has moved them yet.
     *
     * @param inBackground leaves [read] to another thread: not for memory the app may free.
     */
    fun record(model: Model, inBackground: Boolean, read: () -> GltfPickGeometry?) {
        val entities = model.instance.entityTrees()
        // Read now, those that will be asked for.
        entities.groupBy { it.structure.asList() }.values.filter { it.size > 1 }.flatten().forEach { it.places }
        store.record(model, inBackground) {
            read()?.let { geometry ->
                geometry.nodesInEntityOrder(entities)?.let { order ->
                    PickGeometry(order.map { geometry.nodes[it] }, geometry.inverseBinds)
                }
            }
        }
    }

    fun forget(model: Model) = store.forget(model)

    operator fun get(model: Model): PickGeometry? = store[model]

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
                        if (renderable != 0) renderables.getAxisAlignedBoundingBox(renderable, null).let { box ->
                            box.center.copyInto(places, at + 16)
                            box.halfExtent.copyInto(places, at + 19)
                        }
                    }
                }
            }
        }
    }
}
