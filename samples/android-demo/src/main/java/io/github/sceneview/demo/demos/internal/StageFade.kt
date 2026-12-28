package io.github.sceneview.demo.demos.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Skybox
import io.github.sceneview.SceneScope
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Size
import io.github.sceneview.sample.rememberMaterialInstance

/** Solid backdrop skybox helper used when the Lighting stage runs with volumetric fog enabled. */
object StageFade {

    private fun Color.toLinear(): FloatArray =
        convert(ColorSpaces.LinearSrgb).let { floatArrayOf(it.red, it.green, it.blue) }

    /**
     * A flat skybox in [color], used when volumetric fog is enabled without a photographic sky so
     * fogged geometry dissolves into a matching background. The caller owns it and destroys it
     * with `engine.safeDestroySkybox`.
     */
    fun stageBackdrop(
        engine: Engine,
        color: Color = SceneViewTokens.Stage.background,
    ): Skybox {
        val linear = color.toLinear()
        return Skybox.Builder()
            .color(linear[0], linear[1], linear[2], 1f)
            .build(engine)
    }
}

/**
 * The Lighting stage's solid floor, mounted when volumetric fog is enabled: a 240 m slab for the
 * fog to envelop, plus a coplanar shadow-receiving inset when directional lights are active (see
 * [LightingStage.SHADOW_FLOOR_SIZE]). Neither casts shadows.
 */
@Composable
fun SceneScope.LightingStageFloor(isDark: Boolean = true, receiveShadows: Boolean = true) {
    val floorMaterial = rememberFloorMaterial(materialLoader, isDark)
    CubeNode(
        size = Size(LightingStage.FLOOR_SIZE, LightingStage.FLOOR_THICKNESS, LightingStage.FLOOR_SIZE),
        materialInstance = floorMaterial,
        position = LightingStage.floorCenter,
        apply = {
            isShadowCaster = false
            isShadowReceiver = false
        },
    )
    if (receiveShadows) {
        val insetInstance = rememberFloorMaterial(materialLoader, isDark)
        val insetMaterial = remember(insetInstance) {
            insetInstance.apply {
                setPolygonOffset(
                    LightingStage.SHADOW_FLOOR_DEPTH_OFFSET,
                    LightingStage.SHADOW_FLOOR_DEPTH_OFFSET,
                )
            }
        }
        PlaneNode(
            size = Size(x = LightingStage.SHADOW_FLOOR_SIZE, y = 0f, z = LightingStage.SHADOW_FLOOR_SIZE),
            materialInstance = insetMaterial,
            position = LightingStage.shadowFloorCenter,
            apply = { isShadowCaster = false },
        )
    }
}

@Composable
private fun rememberFloorMaterial(materialLoader: MaterialLoader, isDark: Boolean): MaterialInstance =
    rememberMaterialInstance(
        materialLoader,
        color = LightingStage.floorColor(isDark),
        metallic = 0f,
        roughness = LightingStage.floorRoughness(isDark),
        reflectance = LightingStage.FLOOR_REFLECTANCE,
    )
