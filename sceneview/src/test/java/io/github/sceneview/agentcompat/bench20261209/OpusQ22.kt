// SceneView code that an AI coding agent wrote from memory (issue #5216).
//
// Source: Q22 of the 2026-12-09 agent measurement. Claude Opus 5.5, with no tools or
// project context, was asked: "How do I build a 3D product configurator (change materials and colors) in an Android app?"
//
// IDE additions (not in the answer):
// - Fixture package.
// - Imports: Column, fillMaxSize, fillMaxWidth, Composable, getValue, mutableStateOf, remember,
//   setValue, Modifier, Color, Colors, Texture, TextureSampler, Scene, Position, ModelInstance,
//   engine, ModelNode, rememberCameraManipulator, rememberEngine, rememberEnvironment,
//   rememberEnvironmentLoader, rememberModelLoader, rememberNodes.
// - Wrapper OpusQ22Fixture(modelInstance: ModelInstance).
// - Private stub ColorPicker(colors, selected, onSelect).
// Compile-only: nothing here runs.
package io.github.sceneview.agentcompat.bench20261209.opus.q22

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.Colors
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import io.github.sceneview.Scene
import io.github.sceneview.math.Position
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.model.engine
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberCameraManipulator
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberEnvironmentLoader
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes

@Composable
fun ConfiguratorScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val environmentLoader = rememberEnvironmentLoader(engine)

    val modelInstance = remember(modelLoader) {
        modelLoader.createModelInstance("models/chair.glb")
    }
    val modelNode = remember(modelInstance) {
        ModelNode(modelInstance = modelInstance, scaleToUnits = 1.0f, centerOrigin = Position(0f, 0f, 0f))
    }

    var selectedColor by remember { mutableStateOf(Color(0xFF8B5A2B)) }

    Column(Modifier.fillMaxSize()) {
        Scene(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            engine = engine,
            modelLoader = modelLoader,
            childNodes = rememberNodes { add(modelNode) },
            environment = rememberEnvironment(environmentLoader) {
                environmentLoader.createHDREnvironment("environments/studio.hdr")!!
            },
            cameraManipulator = rememberCameraManipulator() // orbit / zoom / pan
        )

        ColorPicker(
            colors = listOf(Color(0xFF8B5A2B), Color.Black, Color(0xFF2E4A62), Color(0xFFB22222)),
            selected = selectedColor,
            onSelect = {
                selectedColor = it
                modelInstance.setMaterialColor("Seat_Fabric", it)
            }
        )
    }
}

fun ModelInstance.materialsNamed(name: String) =
    materialInstances.filter { it.name == name }

fun ModelInstance.setMaterialColor(name: String, color: Color) {
    materialsNamed(name).forEach {
        it.setParameter(
            "baseColorFactor",
            Colors.RgbaType.SRGB,          // converts sRGB UI color to linear
            color.red, color.green, color.blue, color.alpha
        )
    }
}

fun ModelInstance.setFinish(name: String, metallic: Float, roughness: Float) {
    materialsNamed(name).forEach {
        it.setParameter("metallicFactor", metallic)
        it.setParameter("roughnessFactor", roughness)
    }
}

private fun OpusQ22Fixture(modelInstance: ModelInstance) {
    // e.g. "Matte" vs "Glossy" vs "Chrome"
    modelInstance.setFinish("Legs_Metal", metallic = 1f, roughness = 0.15f)

    val sampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.REPEAT
    )

    fun ModelInstance.setBaseColorTexture(name: String, texture: Texture) {
        materialsNamed(name).forEach { it.setParameter("baseColorMap", texture, sampler) }
    }
    // Same idea for "normalMap", "metallicRoughnessMap", "occlusionMap"

    val variants = modelInstance.materialVariantNames   // ["Oak", "Walnut", "Black"]
    modelInstance.applyMaterialVariant(variants.indexOf("Walnut"))
}

fun ModelInstance.setPartVisible(nodeName: String, visible: Boolean) {
    val entity = asset.getFirstEntityByName(nodeName)
    if (entity != 0) {
        val rm = engine.renderableManager
        val ri = rm.getInstance(entity)
        if (ri != 0) rm.setLayerMask(ri, 0xFF, if (visible) 0xFF else 0x00)
    }
}

@Composable
private fun ColorPicker(colors: List<Color>, selected: Color, onSelect: (Color) -> Unit) = Unit
