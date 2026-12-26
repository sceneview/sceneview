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

/** The colour of the upper in the model's own texture for a colourway, or null for one it does not have. */
internal fun productPageVariantColor(name: String): Color? = when (name) {
    "midnight" -> Color(0xFF1C6A94)
    "beach" -> Color(0xFFBB9899)
    "street" -> Color(0xFF323232)
    else -> null
}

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
