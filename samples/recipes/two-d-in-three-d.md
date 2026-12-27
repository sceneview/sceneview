# Recipe: Interactive Compose UI in 3D

**Intent:** "Switch a sphere's material by tapping a Compose button in the 3D scene"

**Prompt:** "Use SceneView and Jetpack Compose to place a button above a 3D sphere, inside the scene. Tap the button to switch the sphere between blue and gold and drag to orbit."

**Demo:** `two-d-in-three-d`

## Android (Kotlin + Jetpack Compose)

Needs SceneView 4.87 or later for `ViewNode { … }`.

Tap **Use gold** to change the sphere's finish. Drag to orbit and the button stays
above the sphere, facing you. Pinch to zoom and the button grows with the sphere.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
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
import io.github.sceneview.math.Position

@Composable
fun FinishPicker() {
    var golden by remember { mutableStateOf(false) }

    SceneView(
        modifier = Modifier.fillMaxSize(),
        stage = SceneStage.Studio,
    ) {
        val blue = remember(materialLoader) { materialLoader.createColorInstance(Color(0xFF1346D1)) }
        val gold = remember(materialLoader) {
            materialLoader.createColorInstance(Color(0xFFFFB443), metallic = 0.8f)
        }
        SphereNode(radius = 0.32f, materialInstance = if (golden) gold else blue)
        ViewNode(position = Position(y = 0.55f)) {
            Button(onClick = { golden = !golden }, modifier = Modifier.size(160.dp, 56.dp)) {
                Text(if (golden) "Use blue" else "Use gold")
            }
        }
    }
}
```

## How the button works

- `ViewNode` forwards taps to the button. You can still drag across it to orbit.
- The button inherits your theme and keeps its colors under the studio lights.
- To fix the button's angle in the scene, pass `rotation = Rotation(y = 30f)` to `ViewNode`.
- At scale 1, `SceneView` uses 250 dp per meter. This 160 dp button is 64 cm wide at any display density.
- In `ARSceneView`, put the same `ViewNode` inside `AnchorNode(anchor)` to keep it at a tracked point. See [Point and ask](point-and-ask.md).
