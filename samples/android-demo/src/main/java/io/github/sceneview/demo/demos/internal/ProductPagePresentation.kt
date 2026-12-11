package io.github.sceneview.demo.demos.internal

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.sceneview.Aabb
import io.github.sceneview.DimensionMarksDefaults
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.centerOriginTranslation

/** Display copy only: material selection still uses the original glTF variant name. */
internal fun productPageVariantLabel(name: String): String = name.replaceFirstChar { it.titlecase() }

internal data class ProductPageMarkColors(
    val line: Color,
    val text: Color,
    val background: Color,
)

internal fun productPageMarkColors(scheme: ColorScheme): ProductPageMarkColors =
    if (scheme.surface.luminance() < 0.5f) {
        ProductPageMarkColors(Color.White, Color.White, DimensionMarksDefaults.LabelBackground)
    } else {
        ProductPageMarkColors(scheme.onSurface, scheme.onSurface, scheme.surface)
    }

/**
 * One shared, bottom-centred frame for the shoe and marks. The longest side is one local unit;
 * their parent scales both to the product's physical length. This scales the marks' fixed 7 cm
 * gap and 8 mm strokes down too, instead of drawing furniture-sized brackets around a sneaker.
 */
internal data class ProductPagePlacement(val size: Size, val modelScale: Scale, val modelPosition: Position)

internal fun productPagePlacement(bounds: Aabb): ProductPagePlacement {
    val longest = maxOf(bounds.extents.x, bounds.extents.y, bounds.extents.z)
    val scale = Scale(if (longest > 0f) 1f / longest else 1f)
    return ProductPagePlacement(
        size = bounds.extents * scale,
        modelScale = scale,
        modelPosition = centerOriginTranslation(bounds.center, bounds.halfExtent, scale, Position(y = -1f)),
    )
}

internal const val PRODUCT_PAGE_LABEL_SCALE = 0.75f

/**
 * Conservative bounds about the shoe's centre, in the shared frame. DimensionMarks' furthest
 * slot is 0.07 + 0.03 + half a tag outside the box; a fully pitched billboard adds at most half
 * its diagonal (0.34 x 0.085, scaled by 0.75). 0.37 covers both, including the floor edging;
 * 0.21 above/below covers the height slot and its turned tag. Keep all corners, not a silhouette.
 */
internal fun productPageMarkedBounds(size: Size): Aabb = Aabb(
    halfExtent = size / 2f + Position(0.37f, 0.21f, 0.37f),
)
