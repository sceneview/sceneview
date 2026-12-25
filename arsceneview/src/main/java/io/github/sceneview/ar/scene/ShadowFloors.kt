package io.github.sceneview.ar.scene

/** A paused plane can fill a gap, but a live reading always supplies the pose when available. */
internal enum class ShadowPriority { PAUSED, TRACKED, ANCHORED, PLACED, MOVING }

/**
 * Gives one floor one ground shadow ([#6001](https://github.com/sceneview/sceneview/issues/6001)).
 *
 * ARCore often tracks one surface as several overlapping planes. Drawing every quad darkens the
 * same pixel once per plane. Keep just the highest-priority receiver and extend its rectangle
 * over the original readings. The object can be on a smaller plane or between anchors mid-drag.
 */
internal class ShadowFloors<K : Any> {
    private class Floor<K>(
        val key: K,
        var bounds: PlaneSurface,
        val priority: ShadowPriority,
        val size: Float,
    ) {
        val members = arrayListOf(key)
    }

    // Rank original readings once. Resolve ties by geometry so neither ARCore's list order
    // nor the identity of wrappers affects the height or orientation of the resulting quad.
    private val order = compareByDescending<Floor<K>> { it.priority }
        .thenByDescending { it.size }
        .thenBy { it.bounds.center.y }
        .thenBy { it.bounds.center.x }
        .thenBy { it.bounds.center.z }
        .thenBy { it.bounds.pose.qx() }
        .thenBy { it.bounds.pose.qy() }
        .thenBy { it.bounds.pose.qz() }
        .thenBy { it.bounds.pose.qw() }
        .thenBy { it.bounds.outline[0] }

    private var references = emptyMap<K, K>()

    /** Only the keys in the result receive a shadow. Each rectangle is local to its own node. */
    fun share(
        planes: Map<K, PlaneSurface>,
        priority: (K) -> ShadowPriority = { ShadowPriority.TRACKED },
    ): Map<K, PlaneSurface> {
        val floors = planes.mapTo(ArrayList()) { (key, surface) ->
            // Two planes growing side by side must not swap heights at every update.
            val advantage = if (references[key] == key) PlaneSurfaceMerger.REFERENCE_ADVANTAGE else 1f
            Floor(key, surface, priority(key), surface.area * advantage)
        }
        floors.sortWith(order)

        // A growing quad can now overlap another quad, even across a gap in the original readings.
        merge@ while (true) {
            for (i in floors.indices) for (j in i + 1 until floors.size) {
                val kept = floors[i]
                val other = floors[j]
                if (!compatible(kept, other, planes) || !kept.bounds.overlaps(other.bounds)) continue
                // The kept rectangle stays in the same frame throughout. Never project the
                // artificial corners of the other rectangle onto this one.
                for (key in other.members) {
                    kept.bounds = kept.bounds.extendedOver(planes.getValue(key))
                    kept.members += key
                }
                floors.removeAt(j)
                continue@merge
            }
            break
        }
        val current = HashMap<K, K>(planes.size)
        val result = LinkedHashMap<K, PlaneSurface>(floors.size)
        for (floor in floors) {
            for (key in floor.members) current[key] = floor.key
            result[floor.key] = floor.bounds
        }
        references = current
        return result
    }

    /** Even if the middle reading wins, 0, 9 and 18 cm cannot all describe the same level. */
    private fun compatible(a: Floor<K>, b: Floor<K>, planes: Map<K, PlaneSurface>): Boolean {
        for (first in a.members) for (second in b.members) {
            val past = references[first]
            val limit = if (past != null && past == references[second]) {
                PlaneSurfaceMerger.KEEP_HEIGHT_M
            } else {
                PlaneSurfaceMerger.MERGE_HEIGHT_M
            }
            if (!planes.getValue(first).isLevelWith(planes.getValue(second), limit)) return false
        }
        return true
    }

    fun clear() {
        references = emptyMap()
    }
}
