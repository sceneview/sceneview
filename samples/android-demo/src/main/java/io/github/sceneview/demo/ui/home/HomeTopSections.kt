package io.github.sceneview.demo.ui.home

/** Featured shortcuts never remove a demo from its permanent category or search results. */
data class HomeTopSections(val featured: List<String>) {
    @Suppress("UNUSED_PARAMETER")
    fun catalogue(ids: List<String>, filtered: Boolean): List<String> = ids
}

/** A carousel no longer claims demos ahead of Featured; keep its editorial order, once each. */
fun homeTopSections(featured: List<String>): HomeTopSections = HomeTopSections(featured.distinct())
