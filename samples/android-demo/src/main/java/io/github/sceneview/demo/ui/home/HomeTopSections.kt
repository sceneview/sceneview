package io.github.sceneview.demo.ui.home

/** Pinned demos appear once while browsing; searches still include every match. */
data class HomeTopSections(val featured: List<String>) {
    fun catalogue(ids: List<String>, filtered: Boolean): List<String> =
        if (filtered) ids else ids.filterNot { it in featured }
}

/** A carousel no longer claims demos ahead of Featured; keep its editorial order, once each. */
fun homeTopSections(featured: List<String>): HomeTopSections = HomeTopSections(featured.distinct())
