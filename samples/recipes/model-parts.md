# Recipe: Tap a Part of a Model

**Intent:** "Tell which part of a 3D glTF model the user tapped, illuminate it, and place a marker at the exact surface hit point"

**Prompt:** "Build a Jetpack Compose 3D viewer using SceneView that detects which part of a GLB model was tapped with `onPartTap`, highlights that part, shows its name and exact 3D hit coordinates, and lets the user clear the highlight."

**Demo:** `picking-collision`

## Android (Kotlin + Jetpack Compose)

> Needs SceneView 4.84 or later: `onPartTap` and `ModelPart` do not exist before it.

Sheen Chair by Wayfair, LLC (Eric Chadwick), CC0 1.0, is loaded from the SceneView model library.

```kotlin
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelPart
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberRenderInvalidator

@Composable
fun TapModelPart() {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val modelLoader = rememberModelLoader(engine)
    val renderInvalidator = rememberRenderInvalidator()
    val chair = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")
    var selectedHit by remember { mutableStateOf<ModelPartHit?>(null) }
    var litPart by remember { mutableStateOf<ModelPart?>(null) }
    val markerMat = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF005BC1)) }
    DisposableEffect(markerMat) { onDispose { materialLoader.destroyMaterialInstance(markerMat) } }

    Box(Modifier.fillMaxSize()) {
        SceneView(Modifier.fillMaxSize(), engine = engine, materialLoader = materialLoader,
            modelLoader = modelLoader, renderInvalidator = renderInvalidator) {
            chair?.let {
                ModelNode(
                    modelInstance = it,
                    scaleToUnits = 1f,
                    onPartTap = { hit ->
                        if (litPart !== hit.part) litPart?.reset()
                        litPart = hit.part
                        hit.part.setColor(Color(0xFF005BC1))
                        selectedHit = hit
                        renderInvalidator.requestRender()
                    },
                )
            }
            selectedHit?.let { hit ->
                TorusNode(
                    majorRadius = 0.045f,
                    minorRadius = 0.006f,
                    materialInstance = markerMat,
                    position = Position(hit.worldPosition.x, hit.worldPosition.y + 0.005f, hit.worldPosition.z),
                )
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val partName = selectedHit?.part?.name ?: selectedHit?.part?.materialName ?: "Tap any part"
            Surface(shape = MaterialTheme.shapes.small) {
                Text(partName, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            if (selectedHit != null) {
                Button(onClick = {
                    litPart?.reset()
                    litPart = null
                    selectedHit = null
                    renderInvalidator.requestRender()
                }) { Text("Reset") }
            }
        }
    }
}
```

## See Also

- `docs/nodes.md` § `ModelNode` (`onPartTap`, `ModelPartHit`, `ModelPart`)
- `docs/recipes/product-page.md`
