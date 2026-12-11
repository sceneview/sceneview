package io.github.sceneview.demo.ui.home

/** Featured shortcuts supplement the complete category catalogue. */
data class HomeTopSections(val featured: List<String>) {
    fun catalogue(ids: List<String>): List<String> = ids
}

/** Avoid repeating the first category card in Featured when other shortcuts are available (D-09). */
fun homeTopSections(featured: List<String>, firstCatalogueId: String? = null): HomeTopSections {
    val shortcuts = featured.distinct()
    return HomeTopSections(
        if (shortcuts.size > 1) shortcuts.filterNot { it == firstCatalogueId } else shortcuts,
    )
}
