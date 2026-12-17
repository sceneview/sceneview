package io.github.sceneview.demo.ui.home

/**
 * Use the measured sheet width after Material applies sheetMaxWidth. During a drag
 * the top edge takes precedence over the requested detent, even before release.
 */
internal fun homeSheetCoversRail(
    windowWidthPx: Int,
    windowHeightPx: Int,
    railAndTabsPx: Int,
    sheetWidthPx: Int,
    settledHeightPx: Float,
    visibleTopPx: Float?,
): Boolean {
    if (windowWidthPx <= 0 || windowWidthPx > windowHeightPx || sheetWidthPx < windowWidthPx) return false
    if (railAndTabsPx <= 0 || railAndTabsPx >= windowHeightPx) return false
    val cover = if (visibleTopPx == null) settledHeightPx else windowHeightPx - visibleTopPx
    return cover >= railAndTabsPx
}

/** The returning rail may already have reduced the available height. Never subtract it twice. */
internal fun homeFramingHeight(
    available: Int,
    window: Int,
    railAndTabs: Int,
    holdSceneHeight: Boolean,
): Int {
    if (!holdSceneHeight) return available
    if (railAndTabs <= 0 || window <= railAndTabs) return available
    return minOf(available, window - railAndTabs)
}
