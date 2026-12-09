// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q22 of the 2026-12-09 agent measurement. Claude Sonnet 5.5, with no tools or
// project context, was asked: "How do I build a 3D product configurator (change materials and colors) in an Android app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Box, Column, fillMaxSize, Composable, LaunchedEffect, getValue, mutableStateOf,
//   remember, setValue, Modifier, Color, Engine, MaterialInstance, Texture, TextureSampler,
//   Scene, ModelInstance, ModelNode, rememberCameraManipulator, rememberEngine,
//   rememberEnvironment, rememberEnvironmentLoader, rememberMaterialLoader,
//   rememberModelLoader, rememberNodes.
// - Wrapper SonnetQ22Fixture(engine: Engine, mi: MaterialInstance, modelInstance:
//   ModelInstance).
// - Private stub loadTexture(engine, path).
// - Private stub ColorSwatches(onPick).
// - Private stub FinishPicker(onPick).
// - Private stub Color.toLinear() for the Compose color helper.
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.sonnet.q22

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import io.github.sceneview.Scene
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun ProductViewer(config: ProductConfig) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val modelInstance = remember(modelLoader) {
        modelLoader.createModelInstance("models/chair.glb")
    }

    // Re-apply materials whenever the user's selection changes
    LaunchedEffect(config) { applyConfig(modelInstance, config) }

    Scene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraManipulator = rememberCameraManipulator(),   // orbit / zoom / pan
        environment = rememberEnvironment(environmentLoader) {
            environmentLoader.createHDREnvironment("environments/studio.hdr")!!
        },
        childNodes = rememberNodes {
            add(ModelNode(modelInstance = modelInstance, scaleToUnits = 1.0f))
        }
    )
}

fun ModelInstance.setPartColor(materialName: String, color: Color) {
    materialInstances
        .filter { it.name == materialName }
        .forEach { mi ->
            // glTF base color is linear RGBA
            val c = color.toLinear()
            mi.setParameter("baseColorFactor", c.red, c.green, c.blue, 1f)
        }
}

private fun SonnetQ22Fixture(engine: Engine, mi: MaterialInstance, modelInstance: ModelInstance) {
    mi.setParameter("roughnessFactor", 0.2f)   // glossy
    mi.setParameter("metallicFactor", 1.0f)    // metal

    val texture = loadTexture(engine, "textures/fabric_blue.ktx2") // e.g. via KTX loader or ImageLoader
    val sampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.REPEAT
    )
    mi.setParameter("baseColorMap", texture, sampler)

    val variants = modelInstance.materialVariantNames   // e.g. ["Oak", "Walnut", "Black"]
    modelInstance.applyMaterialVariant(variants.indexOf("Walnut"))
}

data class ProductConfig(val seatColor: Color, val legFinish: String)

@Composable
fun ConfiguratorScreen() {
    var config by remember { mutableStateOf(ProductConfig(Color.Red, "Oak")) }
    Column {
        Box(Modifier.weight(1f)) { ProductViewer(config) }
        ColorSwatches(onPick = { config = config.copy(seatColor = it) })
        FinishPicker(onPick = { config = config.copy(legFinish = it) })
    }
}

fun applyConfig(model: ModelInstance, c: ProductConfig) {
    model.setPartColor("Seat", c.seatColor)
    model.applyMaterialVariant(model.materialVariantNames.indexOf(c.legFinish))
}

private fun loadTexture(engine: Engine, path: String): Texture = TODO()

@Composable
private fun ColorSwatches(onPick: (Color) -> Unit) = Unit

@Composable
private fun FinishPicker(onPick: (String) -> Unit) = Unit

private fun Color.toLinear(): Color = TODO()
