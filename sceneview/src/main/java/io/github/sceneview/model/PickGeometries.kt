package io.github.sceneview.model

import android.util.Log
import io.github.sceneview.loaders.GltfPickGeometry
import io.github.sceneview.loaders.PickSource
import io.github.sceneview.loaders.UnreadablePartsException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
 * The [PickGeometry] of each model, by identity, read the first time one of its parts is asked for: a
 * model nobody asks about costs what [record] is given, and no work.
 *
 * All their triangles together stay under [maxBytes]. The model that would go past it keeps its boxes.
 *
 * Main thread only.
 *
 * @param main runs what follows a read, on the main thread, at once when already there.
 * @param background reads.
 * @param warn told why a model is left to its boxes.
 */
internal class PickGeometryStore<K : Any>(
    private val maxBytes: Long,
    private val main: CoroutineScope,
    private val background: CoroutineDispatcher,
    private val warn: (String) -> Unit,
) {
    /** @property open how to read the model, until it is asked for. */
    private class Entry<K>(var open: ((K) -> () -> PickGeometry?)?) {
        var reading: Job? = null
        var geometry: PickGeometry? = null
    }

    // Weak: a model dropped without destroyModel still frees its entry.
    private val entries = WeakHashMap<K, Entry<K>>()

    /**
     * How to read [model]: [open], called at the first request on the main thread, returns what is
     * then run in the background. It is kept as long as the model is, so it must not hold it.
     */
    fun record(model: K, open: (K) -> () -> PickGeometry?) {
        entries[model] = Entry(open)
    }

    /** Has the triangles of [model] read, unless they are, or it cannot be. Returns at once. */
    fun request(model: K) {
        val entry = entries[model] ?: return
        val open = entry.open ?: return
        entry.open = null
        entry.reading = main.launch {
            val result = runCatching { open(model) }.mapCatching { read -> withContext(background) { read() } }
            // Not when it was destroyed meanwhile.
            if (entries[model] === entry) entry.geometry = keep(result)
        }
    }

    /** Keeps what [read] returns for [model], read before this returns. */
    fun read(model: K, read: () -> PickGeometry?) {
        entries[model] = Entry<K>(open = null).apply { geometry = keep(runCatching(read)) }
    }

    private fun keep(result: Result<PickGeometry?>): PickGeometry? =
        result.onFailure { failure ->
            // The message of any other can quote the address of the file, and the key of a signed one.
            warn((failure as? UnreadablePartsException)?.message ?: failure.javaClass.simpleName)
        }.getOrNull()?.let(::fit)

    private fun fit(geometry: PickGeometry): PickGeometry {
        if (entries.values.sumOf { it.geometry?.byteCount ?: 0 } + geometry.byteCount <= maxBytes) return geometry
        warn("the models asked about already keep ${maxBytes shr 20} MB of triangles")
        return geometry.withoutTriangles()
    }

    fun forget(model: K) {
        entries.remove(model)?.reading?.cancel()
    }

    /** What is known of [model] now, `null` before it is read and when it cannot be. */
    operator fun get(model: K): PickGeometry? = entries[model]?.geometry

    fun isReading(model: K): Boolean = entries[model]?.reading?.isActive == true

    /** A parked scene can show its annotations as soon as the shared read finishes. */
    suspend fun await(model: K): PickGeometry? {
        request(model)
        entries[model]?.reading?.join()
        return get(model)
    }

    /** Whether [model] can be read and nobody asked yet. */
    fun isUnread(model: K): Boolean = entries[model]?.open != null

    /**
     * Runs [action] once none of [models] is being read, or after [MAX_WAIT_MS] with what is known.
     *
     * @param models asked again each time one of them is read: what is known then can spare the others.
     */
    fun whenRead(models: () -> Collection<K>, action: () -> Unit) {
        // A set: two instances of a model are read once, and `select` refuses the same job twice.
        fun readings() = models().mapNotNullTo(HashSet()) { model -> entries[model]?.reading?.takeIf { it.isActive } }
        if (readings().isEmpty()) return action()
        main.launch {
            withTimeoutOrNull(MAX_WAIT_MS) {
                var readings = readings()
                while (readings.isNotEmpty()) {
                    select { readings.forEach { reading -> reading.onJoin { } } }
                    readings = readings()
                }
            }
            action()
        }
    }

    companion object {
        /** A tap answered later than this would surprise. */
        const val MAX_WAIT_MS = 2_000L
    }
}

/** The [PickGeometry] of each model `ModelLoader` loaded. Main thread only. */
internal object PickGeometries {
    private val store = PickGeometryStore<Model>(
        maxBytes = 24L * 1024 * 1024,
        main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        // One at a time: the whole file is in memory while it is read.
        background = Dispatchers.IO.limitedParallelism(1),
        warn = { Log.w("ModelPart", "The parts of a model are told by their boxes, not by their triangles: $it") },
    )

    /** Records where [model] can be read from. Nothing is, until [request]. */
    fun record(model: Model, source: PickSource) = store.record(model) { it.reading(source, mayHaveMoved = true) }

    /** Reads [model] from [source] now, on this thread: it is loading, and nothing has moved it yet. */
    fun read(model: Model, source: PickSource) = store.read(model, model.reading(source, mayHaveMoved = false))

    fun request(model: Model) = store.request(model)

    suspend fun await(model: Model) = store.await(model)

    fun forget(model: Model) = store.forget(model)

    operator fun get(model: Model): PickGeometry? = store[model]

    fun isReading(model: Model): Boolean = store.isReading(model)

    fun isUnread(model: Model): Boolean = store.isUnread(model)

    fun whenRead(models: () -> Collection<Model>, action: () -> Unit) = store.whenRead(models, action)

    /** What is left to do in the background, once the entities of this model are listed here. */
    private fun Model.reading(source: PickSource, mayHaveMoved: Boolean): () -> PickGeometry? {
        val entities = instance.entityTrees()
        // Read now, on the main thread, those that will be asked for.
        entities.groupBy { it.structure.asList() }.values.filter { it.size > 1 }.flatten().forEach { it.places }
        return {
            source.read()?.let { geometry ->
                val order = geometry.nodesInEntityOrder(entities, mayHaveMoved) ?: throw UnreadablePartsException(
                    "its nodes are not those of its file any more, or nothing tells two of them apart once moved"
                )
                PickGeometry(order.map { geometry.nodes[it] }, geometry.inverseBinds)
            }
        }
    }

    /**
     * The entities of this instance, tree by tree, as [GltfPickGeometry.nodesInEntityOrder] reads them.
     * A camera or a light starts its own, as in [GltfPickGeometry]: the app may have hung it elsewhere.
     */
    private fun ModelInstance.entityTrees(): List<GltfPickGeometry.Tree> {
        val transforms = engine.transformManager
        val renderables = engine.renderableManager
        val entities = entities
        fun transformOf(position: Int) = transforms.getInstance(entities[position])
        fun renderableOf(position: Int) = renderables.getInstance(entities[position])
        val positionOf = entities.withIndex().associate { (position, entity) -> entity to position }
        val cut = (camerasEntities + lightEntities).toSet()
        // The entity each one hangs on, always listed before it, or -1.
        val parents = entities.mapIndexed { position, entity ->
            if (entity in cut) -1 else positionOf[transforms.getParent(transformOf(position))]?.takeIf { it < position } ?: -1
        }
        // Counted from the children: the app may have hung nodes of its own under one of them.
        val childCounts = parents.groupingBy { it }.eachCount()
        val rootOf = IntArray(entities.size)
        for (position in entities.indices) rootOf[position] = if (parents[position] < 0) position else rootOf[parents[position]]
        return entities.indices.groupBy { rootOf[it] }.values.map { positions ->
            val structure = positions.flatMap { position ->
                val renderable = renderableOf(position)
                listOf(
                    childCounts[position] ?: 0,
                    if (renderable != 0) renderables.getPrimitiveCount(renderable) else 0,
                )
            }
            // The root comes first.
            val name = model.getName(entities[positions.first()])
            GltfPickGeometry.Tree(positions.toIntArray(), structure.toIntArray(), name) {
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
