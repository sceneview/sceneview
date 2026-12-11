package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.DEMO_CATEGORIES
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.isArDemo

/** Single-select filters intersect with the localized, multi-word search. */
enum class SamplesFilter {
    All, ThreeD, Ar, Online;

    fun includes(demo: DemoEntry): Boolean = when (this) {
        All -> true
        ThreeD -> !demo.isArDemo
        Ar -> demo.isArDemo
        Online -> demo.category.lowercase() in ONLINE_MODEL_CATEGORIES
    }
}

// The registry has no network-use flag. Use its online-model categories when present;
// today's six categories contain none, so Online currently offers only the gallery.
private val ONLINE_MODEL_CATEGORIES = setOf("online models", "online 3d models")

internal data class SamplesSections(
    val featured: List<DemoEntry>,
    val categories: List<Pair<String, List<DemoEntry>>>,
    val labs: List<DemoEntry>,
)

/** Each listed demo appears once; every non-working status is in the final Labs group. */
internal fun samplesSections(demos: List<DemoEntry>): SamplesSections {
    val working = demos.filter { it.status == DemoStatus.Working }.sortedBy { it.order }
    val featured = FEATURED_IDS.mapNotNull { id -> working.firstOrNull { it.id == id } }
    val featuredIds = featured.map { it.id }.toSet()
    return SamplesSections(
        featured = featured,
        categories = DEMO_CATEGORIES.mapNotNull { category ->
            working.filter { it.category == category && it.id !in featuredIds }
                .takeIf { it.isNotEmpty() }?.let { category to it }
        },
        labs = demos.filter { it.status != DemoStatus.Working }.sortedBy { it.order },
    )
}

internal fun samplesResults(
    demos: List<DemoEntry>,
    entries: List<HomeSearchEntry>,
    query: String,
    filter: SamplesFilter,
): List<DemoEntry> {
    val byId = demos.associateBy { it.id }
    return filterDemos(entries, query).mapNotNull { byId[it.id] }.filter(filter::includes)
}
