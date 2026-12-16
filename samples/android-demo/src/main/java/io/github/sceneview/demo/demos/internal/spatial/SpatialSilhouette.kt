package io.github.sceneview.demo.demos.internal.spatial

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size

/**
 * The shape a dimensioned answer is drawn as. The parser accepts four nouns (desk, box, table,
 * shelf); each gets a recognisable silhouette at exactly the given outer size, instead of the
 * raw bounding cube the demo used to show.
 */
enum class SpatialSilhouette { TABLE, SHELF, BOX }

/** The silhouette for a parsed label: desks and tables share one, shelves get theirs. */
fun spatialSilhouetteOf(label: String): SpatialSilhouette = when (label.trim().lowercase()) {
    "desk", "bureau", "table" -> SpatialSilhouette.TABLE
    "shelf", "étagère" -> SpatialSilhouette.SHELF
    else -> SpatialSilhouette.BOX
}

/** One solid of a silhouette: an axis-aligned block, in the object's own frame (floor at y = 0). */
data class SilhouettePart(val size: Size, val center: Position)

/**
 * The blocks that draw [shape] inside a `w × h × d` envelope, floor at `y = 0`, centred on x
 * and z. Every part stays inside the envelope, so the dimension lines drawn around it are the
 * object's true outer size. Pure, so it is unit-tested on the JVM.
 */
fun silhouetteParts(shape: SpatialSilhouette, w: Float, h: Float, d: Float): List<SilhouettePart> =
    when (shape) {
        SpatialSilhouette.TABLE -> {
            val top = (h * 0.05f).coerceIn(0.015f, 0.05f)
            val leg = (minOf(w, d) * 0.07f).coerceIn(0.02f, 0.06f)
            val inset = leg * 0.6f
            val legH = h - top
            val legs = listOf(-1f, 1f).flatMap { sx ->
                listOf(-1f, 1f).map { sz ->
                    SilhouettePart(
                        Size(leg, legH, leg),
                        Position(sx * (w / 2 - inset - leg / 2), legH / 2, sz * (d / 2 - inset - leg / 2)),
                    )
                }
            }
            listOf(SilhouettePart(Size(w, top, d), Position(0f, h - top / 2, 0f))) + legs
        }

        SpatialSilhouette.SHELF -> {
            val panel = (minOf(w, d) * 0.06f).coerceIn(0.012f, 0.03f)
            val innerW = w - 2 * panel
            // Sides, top, bottom, a back panel and evenly spaced boards: an open bookcase.
            val boards = ((h / 0.35f).toInt()).coerceIn(1, 6)
            val sides = listOf(-1f, 1f).map { sx ->
                SilhouettePart(Size(panel, h, d), Position(sx * (w / 2 - panel / 2), h / 2, 0f))
            }
            val back = SilhouettePart(Size(innerW, h, panel), Position(0f, h / 2, -d / 2 + panel / 2))
            val shelves = (0..boards + 1).map { i ->
                val y = (h - panel) * i / (boards + 1) + panel / 2
                SilhouettePart(Size(innerW, panel, d - panel), Position(0f, y, panel / 2))
            }
            sides + back + shelves
        }

        SpatialSilhouette.BOX -> listOf(SilhouettePart(Size(w, h, d), Position(0f, h / 2, 0f)))
    }
