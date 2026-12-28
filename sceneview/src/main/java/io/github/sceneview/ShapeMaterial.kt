package io.github.sceneview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.isUnspecified
import com.google.android.filament.MaterialInstance
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.kMaterialDefaultMetallic
import io.github.sceneview.material.kMaterialDefaultRoughness
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setMetallic
import io.github.sceneview.material.setRoughness
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toSrgbSpace
import io.github.sceneview.node.RenderableNode

// Engine.fallbackMaterialInstance writes 0.8 directly in linear space. MaterialLoader takes sRGB.
private val defaultGray = colorOf(rgb = 0.8f).toSrgbSpace()
private fun Color.srgb(): io.github.sceneview.math.Color {
    if (isUnspecified) return defaultGray
    // Keep the original alpha. Converting a wide-gamut color to 8-bit sRGB can round it to 1.
    val rgb = if (colorSpace == ColorSpaces.Srgb) this else convert(ColorSpaces.Srgb)
    return colorOf(rgb.red, rgb.green, rgb.blue, alpha)
}
private val Color.isOpaque get() = isUnspecified || alpha == 1f

/** Keep the same node across shader changes, but never outlive the loader that owns the material. */
@Composable
internal inline fun <N : RenderableNode> SceneScope.ColoredShape(
    color: Color,
    metallic: Float = kMaterialDefaultMetallic,
    roughness: Float = kMaterialDefaultRoughness,
    lit: Boolean = true,
    geometry: Geometry? = null,
    noinline apply: N.() -> Unit,
    draw: @Composable (MaterialInstance?, N.() -> Unit) -> Unit
) {
    key(materialLoader) {
        val binding = remember {
            ShapeBinding(materialLoader, color, metallic, roughness, geometry?.hasNormals ?: lit)
        }.releaseOnExit { it.destroy() }

        // Supply the constructor once. On updates null leaves the live binding alone, including
        // a shader installed between compositions by an upload completing on the main thread.
        draw(binding.initialMaterial) {
            binding.attach(this, followNormals = geometry != null)
            apply()
        }
        SideEffect { binding.commit(color, metallic, roughness) }
    }
}

/** Only committed colors may reach an existing renderable, even if composition is abandoned. */
internal class ShapeBinding(
    private val loader: MaterialLoader,
    private var color: Color,
    private var metallic: Float,
    private var roughness: Float,
    private var lit: Boolean
) {
    private var node: RenderableNode? = null
    private var material = create(color, metallic, roughness, lit)
    val initialMaterial get() = material.takeIf { node == null }

    private fun create(color: Color, metallic: Float, roughness: Float, lit: Boolean) =
        if (lit) loader.createColorInstance(color.srgb(), metallic, roughness)
        else loader.createUnlitColorInstance(color.srgb())

    fun attach(node: RenderableNode, followNormals: Boolean) {
        this.node = node
        if (followNormals) node.onGeometryNormals = { hasNormals ->
            if (lit != hasNormals) commit(color, metallic, roughness, lit = hasNormals)
        }
    }

    fun commit(color: Color, metallic: Float, roughness: Float, lit: Boolean = this.lit) {
        if (lit != this.lit || color.isOpaque != this.color.isOpaque) {
            val next = create(color, metallic, roughness, lit)
            checkNotNull(node).setMaterialInstanceAt(0, next)
            loader.destroyMaterialInstance(material)
            material = next
        } else {
            if (color != this.color) material.setColor(color.srgb())
            if (metallic != this.metallic) material.setMetallic(metallic)
            if (roughness != this.roughness) material.setRoughness(roughness)
        }
        this.color = color
        this.metallic = metallic
        this.roughness = roughness
        this.lit = lit
    }

    fun destroy() {
        // NodeLifecycle normally runs first. On abandonment it can run second or never.
        node?.destroy()
        loader.destroyMaterialInstance(material)
    }
}
