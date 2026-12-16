package io.github.sceneview.demo.ui.home

/**
 * The root removes its bottom padding after the rail fades. Keep the scene at its resting
 * height even between a sheet request and its first measurement. During dismissal the rail
 * can already be back, so never subtract it from a height that already excludes it.
 */
internal fun homeFramingHeight(
    available: Int,
    window: Int,
    railAndTabs: Int,
    viewerSheet: Boolean,
    settingsSheet: Boolean,
): Int {
    if (!viewerSheet && !settingsSheet) return available
    if (railAndTabs <= 0 || window <= railAndTabs) return available
    return minOf(available, window - railAndTabs)
}
