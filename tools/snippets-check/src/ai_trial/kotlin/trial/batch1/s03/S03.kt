package trial.batch1.s03

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.material.setMetallicFactor
import io.github.sceneview.material.setRoughnessFactor
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelPart
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorConfiguratorScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/SheenChair.glb",
    )
    var modelNode by remember { mutableStateOf<ModelNode?>(null) }
    var selectedPart by remember { mutableStateOf<ModelPart?>(null) }
    val colors = listOf(
        Color(0xFFEADBC0),
        Color(0xFF1F4E79),
        Color(0xFFB3261E),
        Color(0xFF2E7D32),
    )

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            stage = SceneStage.Studio,
        ) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    onPartTap = { hit -> selectedPart = hit.part },
                    apply = { modelNode = this },
                )
            }
        }

        Text(
            text = selectedPart?.name ?: "Tap a part of the chair",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )

        FlowRow(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            colors.forEach { color ->
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(color, CircleShape)
                        .clickable(enabled = selectedPart != null) {
                            selectedPart?.setColor(color)
                        },
                )
            }
            Button(
                enabled = selectedPart != null,
                onClick = {
                    selectedPart?.copyMaterialInstance()?.apply {
                        setMetallicFactor(1.0f)
                        setRoughnessFactor(0.15f)
                    }
                },
            ) {
                Text("Metal")
            }
            OutlinedButton(
                enabled = selectedPart != null,
                onClick = { selectedPart?.reset() },
            ) {
                Text("Reset part")
            }
            OutlinedButton(
                enabled = modelNode != null,
                onClick = { modelNode?.parts?.forEach { it.reset() } },
            ) {
                Text("Reset all")
            }
        }

        val variants = model?.materialVariantNames?.toList().orEmpty()
        if (variants.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                variants.forEachIndexed { index, name ->
                    OutlinedButton(onClick = {
                        modelNode?.parts?.forEach { it.reset() }
                        model?.applyMaterialVariant(index)
                        modelNode?.requestRender()
                    }) {
                        Text(name)
                    }
                }
            }
        }
    }
}
