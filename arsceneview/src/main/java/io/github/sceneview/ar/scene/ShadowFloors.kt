package io.github.sceneview.ar.scene

/**
 * Gives one floor one ground shadow ([#6001](https://github.com/sceneview/sceneview/issues/6001)).
 *
 * ARCore often tracks one floor as several overlapping planes. With a shadow receiver on each, the
 * same shadow darkens the picture once per plane: a pixel at 40 % falls to 16 %, then to 6 %,
 * inside the hard outline of whichever plane lies there.
 *
 * Planes whose rectangles overlap at the same height, by the rule of [PlaneSurfaceMerger], are one
 * floor. One is its reference, and only it receives the shadow, over a rectangle that holds them
 * all: nothing that caught a shadow stops catching it. A plane an object stands on comes first,
 * since two readings can be 12 cm apart and a shadow that low would slide away from the feet.
 * Then the largest.
 *
 * Surfaces at different heights, a table over a floor, stay apart. One higher than every surface
 * that carries an object receives nothing: the light comes from above, and Filament's soft shadow
 * filter paints a receiver that lies before everything that casts entirely dark. On recorded
 * sessions the top of a bed and of a desk turned into dark slabs over an object on the floor.
 */
internal class ShadowFloors<K : Any> {
    private class Floor<K>(val reference: K, val surface: PlaneSurface, val rank: Float, val past: Set<K>)

    private var references = emptyMap<K, K>()

    /**
     * The rectangle to shade for each reference plane. A plane that is absent receives nothing.
     *
     * @param standing Planes that carry an object.
     */
    fun share(planes: Map<K, PlaneSurface>, standing: Set<K> = emptySet()): Map<K, PlaneSurface> {
        val top = standing.mapNotNull { planes[it] }.filter { it.isHorizontal }.maxOfOrNull { it.center.y }
        val low = if (top == null) planes else planes.filterValues {
            !it.isHorizontal || it.center.y <= top + PlaneSurfaceMerger.KEEP_HEIGHT_M
        }
        val floors = low.mapTo(ArrayList()) { (key, surface) ->
            val past = references[key]
            // Two planes growing side by side must not swap heights at every update.
            val size = if (past == key) surface.area * PlaneSurfaceMerger.REFERENCE_ADVANTAGE else surface.area
            Floor(key, surface, if (key in standing) size + STANDING_RANK else size, setOfNotNull(past))
        }
        val members = low.keys.associateWithTo(HashMap()) { it }
        // A floor grows as it takes a plane in, and may then reach another one: start over.
        while (true) {
            val (kept, taken) = findPair(floors) ?: break
            floors -= kept
            floors -= taken
            floors += Floor(kept.reference, kept.surface.extendedOver(taken.surface), kept.rank, kept.past + taken.past)
            for (member in members) if (member.value == taken.reference) member.setValue(kept.reference)
        }
        references = members
        return floors.associate { it.reference to it.surface }
    }

    fun clear() {
        references = emptyMap()
    }

    /** Two readings of one floor, the reference first. */
    private fun findPair(floors: List<Floor<K>>): Pair<Floor<K>, Floor<K>>? {
        for (i in floors.indices) for (j in i + 1 until floors.size) {
            val (large, small) = if (floors[i].rank >= floors[j].rank) floors[i] to floors[j] else floors[j] to floors[i]
            val limit = if (large.past.any { it in small.past }) {
                PlaneSurfaceMerger.KEEP_HEIGHT_M
            } else {
                PlaneSurfaceMerger.MERGE_HEIGHT_M
            }
            if (large.surface.isLevelWith(small.surface, limit) && large.surface.overlaps(small.surface)) {
                return large to small
            }
        }
        return null
    }

    private companion object {
        /** Above the area of any plane, in square metres. */
        const val STANDING_RANK = 1e6f
    }
}
