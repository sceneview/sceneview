package io.github.sceneview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.google.android.filament.MaterialInstance
import io.github.sceneview.material.kMaterialDefaultMetallic
import io.github.sceneview.material.kMaterialDefaultReflectance
import io.github.sceneview.material.kMaterialDefaultRoughness
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setMetallic
import io.github.sceneview.material.setReflectance
import io.github.sceneview.material.setRoughness
import io.github.sceneview.node.RenderableNode

/**
 * One material per shape. The node stays in the same composition slot across alpha changes.
 * A new loader, however, must take the node off the old loader before that loader is destroyed.
 */
@Composable
internal inline fun <N : RenderableNode> SceneScope.ColoredShape(
    color: Color,
    metallic: Float = kMaterialDefaultMetallic,
    roughness: Float = kMaterialDefaultRoughness,
    reflectance: Float = kMaterialDefaultReflectance,
    unlit: Boolean = false,
    noinline apply: N.() -> Unit,
    draw: @Composable (MaterialInstance, N.() -> Unit) -> Unit
) {
    key(materialLoader) {
        // Declared before the node so it releases the last binding after NodeLifecycle destroys it.
        val binding = remember { ShapeBinding() }
            .releaseOnExit { it.current?.let(materialLoader::destroyMaterialInstance) }
        val material = remember(unlit, color.alpha == 1f) {
            if (unlit) materialLoader.createUnlitColorInstance(color)
            else materialLoader.createColorInstance(color, metallic, roughness, reflectance)
        }.releaseOnExit {
            // On a swap the old material must survive until MaterialEffect binds the new one.
            if (it !== binding.current) {
                // Abandonment can notify us before NodeLifecycle. Only the initial instance is
                // already bound by the constructor. RenderableNode.destroy() is idempotent.
                binding.pendingNode?.destroy()
                materialLoader.destroyMaterialInstance(it)
            }
        }

        draw(material) {
            binding.pendingNode = this
            apply()
        }
        SideEffect {
            binding.commit(material, color, metallic, roughness, reflectance)
                ?.let(materialLoader::destroyMaterialInstance)
        }
    }
}

/** Holds the values actually sent to Filament. Only a successful composition changes them. */
internal class ShapeBinding {
    var pendingNode: RenderableNode? = null
    var current: MaterialInstance? = null
        private set
    private var color = Color.Unspecified
    private var metallic = 0f
    private var roughness = 0f
    private var reflectance = 0f

    /** Returns the instance that the node has just stopped drawing, if any. */
    fun commit(
        material: MaterialInstance, color: Color, metallic: Float, roughness: Float, reflectance: Float
    ): MaterialInstance? {
        pendingNode = null
        val previous = current
        if (previous === material) {
            // These setters wake on-demand views that draw this material. Unlit shapes only
            // supply a color, so the three finish parameters always keep their default values.
            if (color != this.color) material.setColor(color)
            if (metallic != this.metallic) material.setMetallic(metallic)
            if (roughness != this.roughness) material.setRoughness(roughness)
            if (reflectance != this.reflectance) material.setReflectance(reflectance)
        }
        current = material
        this.color = color
        this.metallic = metallic
        this.roughness = roughness
        this.reflectance = reflectance
        return previous.takeUnless { it === material }
    }
}
