package io.github.sceneview.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.google.android.filament.MaterialInstance
import io.github.sceneview.loaders.MaterialLoader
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
 * `materialLoader` and the `key` are observed — a change to either swaps
 * the instance (destroying the old one) so re-keyable previews work
 * without leaks.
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
    // Do NOT put `metallic / roughness / reflectance` in the key: sliders move them at 60 Hz, and
    // every tick would destroy and re-allocate the instance. The effect below applies them.
    val instance = remember(materialLoader, color) {
        materialLoader.createColorInstance(color, metallic, roughness, reflectance)
    }
    // Reflect dynamic PBR updates without churning the instance.
    DisposableEffect(instance, metallic, roughness, reflectance) {
        instance.setMetallic(metallic)
        instance.setRoughness(roughness)
        instance.setReflectance(reflectance)
        onDispose { /* parameter setters are no-op on destroy; instance cleanup is the
                       outer onDispose below */ }
    }
    DisposableEffect(instance) {
        onDispose { materialLoader.destroyMaterialInstance(instance) }
    }
    return instance
}

/**
 * Unlit variant of [rememberMaterialInstance]. Same disposal contract,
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
    val instance = remember(materialLoader, color) {
        materialLoader.createUnlitColorInstance(color)
    }
    DisposableEffect(instance) {
        onDispose { materialLoader.destroyMaterialInstance(instance) }
    }
    return instance
}
