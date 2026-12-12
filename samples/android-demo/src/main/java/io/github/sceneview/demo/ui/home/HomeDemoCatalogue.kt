package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.isArDemo

/** Takes the exact device-filtered list supplied to Samples, including its AR entries. */
internal data class HomeDemoCatalogue(val totalCount: Int, val demos: List<DemoEntry>) {
    val moreCount: Int get() = totalCount - demos.size
}

internal fun homeDemoCatalogue(listed: List<DemoEntry>): HomeDemoCatalogue {
    val byId = listed.associateBy { it.id }
    val physics = byId["rolling-balls"] ?: byId["matter"]
    // No generation demo ships in the current registry. Include one only when registered;
    // an AI question/answer demo is not a text/photo-to-3D generator.
    val generator = listed.firstOrNull { !it.isArDemo && it.generates3d() }
    return HomeDemoCatalogue(
        totalCount = listed.size,
        demos = listOfNotNull(byId["cosmos"], byId["product-page"], physics, generator, byId["lighting"])
            .distinctBy { it.id },
    )
}

internal fun DemoEntry.generates3d(): Boolean = tags.any {
    it in setOf("text-to-3d", "image-to-3d", "photo-to-3d")
}

/** Both the navigation bar and the rail follow this one sheet rule. */
internal fun homeBottomChromeVisible(
    homeVisible: Boolean,
    viewerSheetOpen: Boolean,
    settingsSheetOpen: Boolean,
): Boolean = !homeVisible || (!viewerSheetOpen && !settingsSheetOpen)
