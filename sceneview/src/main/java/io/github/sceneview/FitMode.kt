package io.github.sceneview

import io.github.sceneview.math.Position

/**
 * Chooses which points of a bounding box [fitCameraToBounds] fits to the viewport.
 * Raw-box framing defaults to [Corners]. Automatic SceneView framing (`fitMode = null`)
 * projects static mesh shapes or their transformed local corners. It selects
 * [Silhouette] plus an animation envelope when every rendered model is fully skinned and animated, no
 * other content renders, and every relevant animation channel is sampled; composed clip channels
 * are sampled together. Rigid and mixed animations use [Corners] plus measured bounds. Pass [Corners]
 * explicitly to opt out.
 */
enum class FitMode {
    /** All eight box corners: the unchanged fit, suitable for box-shaped products. */
    Corners,

    /**
     * Fits the horizontal mid-lines of the side faces and the centres of the top and bottom
     * faces: six probes in total, since adjacent side mid-lines share their endpoints.
     *
     * Suits organic subjects, such as a character or creature seen at three quarters from above,
     * where the near bottom box corner sits far below the subject's feet. This is a heuristic,
     * not a mesh silhouette: it can crop box-shaped products with geometry in the corners.
     * Only the probes at the requested viewing direction are guaranteed to fit.
     */
    Silhouette
}

internal fun Aabb.framingProbes(mode: FitMode): List<Position> {
    if (isEmpty) return emptyList()
    val lo = min
    val hi = max
    return when (mode) {
        // Preserve the historical corner order and Float coordinates exactly.
        FitMode.Corners -> List(8) { i ->
            Position(
                if (i and 1 == 0) lo.x else hi.x,
                if (i and 2 == 0) lo.y else hi.y,
                if (i and 4 == 0) lo.z else hi.z
            )
        }
        FitMode.Silhouette -> listOf(
            Position(lo.x, center.y, lo.z), Position(hi.x, center.y, lo.z),
            Position(lo.x, center.y, hi.z), Position(hi.x, center.y, hi.z),
            Position(center.x, lo.y, center.z), Position(center.x, hi.y, center.z)
        )
    }
}
