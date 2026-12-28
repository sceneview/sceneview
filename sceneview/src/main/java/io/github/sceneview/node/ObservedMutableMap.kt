package io.github.sceneview.node

/**
 * A read-and-write view of [storage] that reports additions and removals (null) to [onChange].
 *
 * `ModelNode.playingAnimations` is a public mutable map, and a write to it used to be found by
 * the node on its next frame, because the node was ticked on every frame. A model at rest is not
 * ticked any more (#4451), so the write that starts an animation has to say so itself.
 *
 * A paused model can also be asleep when its last clip is removed. The default key and
 * value views remove through the entry iterator.
 *
 * @param owner The object this view reports to, so a view handed back to its owner is kept as is.
 */
internal class ObservedMutableMap<K, V : Any>(
    val owner: Any,
    val storage: MutableMap<K, V>,
    private val onChange: (V?) -> Unit
) : AbstractMutableMap<K, V>() {

    private inner class Entry(private val entry: MutableMap.MutableEntry<K, V>) :
        MutableMap.MutableEntry<K, V> by entry {
        override fun setValue(newValue: V) = entry.setValue(newValue).also { onChange(newValue) }
        override fun equals(other: Any?) = entry == other
        override fun hashCode() = entry.hashCode()
        override fun toString() = entry.toString()
    }

    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> = Entries()

    private inner class Entries : AbstractMutableSet<MutableMap.MutableEntry<K, V>>() {
        override val size get() = storage.size
        override fun add(element: MutableMap.MutableEntry<K, V>): Boolean =
            throw UnsupportedOperationException()

        override fun iterator(): MutableIterator<MutableMap.MutableEntry<K, V>> {
            val entries = storage.entries.iterator()
            return object : MutableIterator<MutableMap.MutableEntry<K, V>> by entries {
                override fun next(): MutableMap.MutableEntry<K, V> = Entry(entries.next())

                override fun remove() {
                    entries.remove()
                    onChange(null)
                }
            }
        }
    }

    override val size: Int get() = storage.size

    override fun put(key: K, value: V): V? {
        val previous = storage.put(key, value)
        onChange(value)
        return previous
    }

    // The rest only skips AbstractMap's linear scans of `entries`.
    override fun get(key: K): V? = storage[key]
    override fun containsKey(key: K): Boolean = storage.containsKey(key)
    override fun remove(key: K): V? = storage.remove(key)?.also { onChange(null) }
    override fun clear() {
        if (storage.isEmpty()) return
        storage.clear()
        onChange(null)
    }
    override fun isEmpty(): Boolean = storage.isEmpty()
}

/**
 * This map seen through an [ObservedMutableMap] reporting to [owner] — itself, when it already is
 * that view.
 */
internal fun <K, V : Any> MutableMap<K, V>.observedBy(
    owner: Any,
    onChange: (V?) -> Unit
): ObservedMutableMap<K, V> =
    (this as? ObservedMutableMap<K, V>)?.takeIf { it.owner === owner }
        ?: ObservedMutableMap(owner = owner, storage = this, onChange = onChange)
