package io.github.sceneview.demo.demos.internal

import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.SceneViewColors

/** Parameters written to the Geometry demo's studio PBR shader. */
internal data class StudioMaterial(
    val id: String,
    val color: Color,
    val colorIsLinear: Boolean = false,
    val metallic: Float,
    val roughness: Float,
    val reflectance: Float = 0.5f,
    val clearCoat: Float = 0f,
    val clearCoatRoughness: Float = 0.1f,
)

/** Geometry finishes. Metal colours are linear reflectance values from Filament's materials guide. */
internal object MaterialStudio {
    /** Gold — linear (1.000, 0.766, 0.336). */
    private val Gold = Color(0xFFFFC356)

    /** Copper — linear (0.955, 0.637, 0.538). */
    private val Copper = Color(0xFFF4A289)

    /** Chromium — linear (0.550, 0.556, 0.554). */
    private val Chromium = Color(0xFF8C8E8D)

    /** Aluminium — linear (0.913, 0.921, 0.925). */
    private val Aluminium = Color(0xFFE9EBEC)

    /** Glazed white — a dielectric albedo, not a metal reflectance. */
    private val Porcelain = Color(0xFFF2EFE9)

    val library: List<StudioMaterial> = listOf(
        StudioMaterial(
            id = "chrome",
            color = Chromium,
            colorIsLinear = true,
            metallic = 1f,
            roughness = 0.02f,
        ),
        StudioMaterial(
            id = "gold",
            color = Gold,
            colorIsLinear = true,
            metallic = 1f,
            roughness = 0.14f,
        ),
        StudioMaterial(
            id = "copper",
            color = Copper,
            colorIsLinear = true,
            metallic = 1f,
            roughness = 0.32f,
        ),
        StudioMaterial(
            id = "aluminium",
            color = Aluminium,
            colorIsLinear = true,
            metallic = 1f,
            roughness = 0.55f,
        ),
        StudioMaterial(
            id = "ceramic",
            color = Porcelain,
            metallic = 0f,
            roughness = 0.06f,
            reflectance = 0.7f,
        ),
        StudioMaterial(
            id = "car-paint",
            color = SceneViewColors.Primary,
            metallic = 0.85f,
            roughness = 0.42f,
            clearCoat = 1f,
            clearCoatRoughness = 0.03f,
        ),
    )
}
