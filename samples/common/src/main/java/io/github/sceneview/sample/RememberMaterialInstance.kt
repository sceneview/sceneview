package io.github.sceneview.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.google.android.filament.MaterialInstance
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.material.setColor
import io.github.sceneview.material.setMetallic
import io.github.sceneview.material.setReflectance
import io.github.sceneview.material.setRoughness

/**
 * Creates a colored PBR [MaterialInstance] tied to the composition's
 * lifecycle. Equivalent to `materialLoader.createColorInstance(color)` but
 * automatically calls `destroyMaterialInstance(...)` in a
 * [DisposableEffect] `onDispose` when the composition leaves or any of the
 * keys change.
 *
 * Each `MaterialInstance` is a JNI handle plus a small uniform buffer that leaks if it is never
 * destroyed. As with `rememberModelInstance` and `rememberEngine`, the composable owns the
 * resource's lifecycle, not the demo.
 *
 * Usage
 * =====
 * ```kotlin
 * val sphereMaterial = rememberMaterialInstance(materialLoader,
 *     SceneViewColors.Primary)
 * ```
 *
 * [color] may change while nodes draw with the instance, as on a theme switch: the same instance is
 * recolored. Another one would be destroyed before the nodes let go of it. So keep a color opaque
 * or see-through for good: that picks another Filament material, hence another instance.
 *
 * @param materialLoader the [MaterialLoader] to allocate against. Usually
 *   obtained from `rememberMaterialLoader(engine)`.
 * @param color the PBR colour applied to the instance.
 * @param metallic 0..1, default 0.4 — same default as
 *   `MaterialLoader.createColorInstance`.
 * @param roughness 0..1, default 0.4 — same default.
 * @param reflectance 0..1, default 0.5 — same default.
 */
@Composable
fun rememberMaterialInstance(
    materialLoader: MaterialLoader,
    color: Color,
    metallic: Float = 0.4f,
    roughness: Float = 0.4f,
    reflectance: Float = 0.5f,
): MaterialInstance {
    // Neither the color nor `metallic / roughness / reflectance` in the key: the nodes that draw
    // with the instance outlive a change, and sliders move at 60 Hz.
    val instance = remember(materialLoader, color.alpha == 1f) {
        materialLoader.createColorInstance(color, metallic, roughness, reflectance)
    }
    DisposableEffect(instance, color, metallic, roughness, reflectance) {
        instance.setColor(color)
        instance.setMetallic(metallic)
        instance.setRoughness(roughness)
        instance.setReflectance(reflectance)
        onDispose { /* the effect below destroys the instance */ }
    }
    DisposableEffect(instance) {
        onDispose { materialLoader.destroyMaterialInstance(instance) }
    }
    return instance
}

/**
 * Unlit variant of [rememberMaterialInstance]. Same contract,
 * different shader path — see `MaterialLoader.createUnlitColorInstance`.
 *
 * Picks `unlit` materials for overlays / UI billboards where you DON'T
 * want the colour to react to scene lighting (e.g. plane visualisation,
 * debug grids, AR placement reticles).
 */
@Composable
fun rememberUnlitMaterialInstance(
    materialLoader: MaterialLoader,
    color: Color,
): MaterialInstance {
    val instance = remember(materialLoader, color.alpha == 1f) {
        materialLoader.createUnlitColorInstance(color)
    }
    DisposableEffect(instance, color) {
        instance.setColor(color)
        onDispose { /* the effect below destroys the instance */ }
    }
    DisposableEffect(instance) {
        onDispose { materialLoader.destroyMaterialInstance(instance) }
    }
    return instance
}
