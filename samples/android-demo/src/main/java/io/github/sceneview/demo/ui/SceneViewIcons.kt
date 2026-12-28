package io.github.sceneview.demo.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Shared bespoke vector icons tuned to Material Outlined geometry (`24 dp`, `2 dp` stroke). */
internal object SceneViewIcons {

    /**
     * Specular sphere + curved highlight arc + upper-right glint used for PBR `Reflections`
     * instead of an opaque circle (`Icons.Filled.Lens`).
     */
    val Reflections: ImageVector
        get() {
            cachedReflections?.let { return it }
            val stroke = SolidColor(Color.Black)
            return ImageVector.Builder(
                name = "Reflections",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).apply {
                // Sphere outline
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.9f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                ) {
                    moveTo(10.5f, 6.0f)
                    arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 10.5f, 21.0f)
                    arcTo(7.5f, 7.5f, 0f, isMoreThanHalf = false, isPositiveArc = true, 10.5f, 6.0f)
                    close()
                }
                // Inner specular crescent highlight (top-left quadrant)
                path(
                    stroke = stroke,
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                ) {
                    moveTo(5.96f, 12.28f)
                    arcTo(4.7f, 4.7f, 0f, isMoreThanHalf = false, isPositiveArc = true, 9.28f, 8.96f)
                }
                // Four-point specular glint on the upper-right shoulder
                path(
                    fill = stroke,
                    pathFillType = PathFillType.NonZero,
                ) {
                    moveTo(19.0f, 2.0f)
                    quadTo(19.0f, 5.0f, 22.0f, 5.0f)
                    quadTo(19.0f, 5.0f, 19.0f, 8.0f)
                    quadTo(19.0f, 5.0f, 16.0f, 5.0f)
                    quadTo(19.0f, 5.0f, 19.0f, 2.0f)
                    close()
                }
            }.build().also { cachedReflections = it }
        }

    private var cachedReflections: ImageVector? = null
}
