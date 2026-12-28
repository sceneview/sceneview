# Recipe: Frame Rate and Node Count

**Intent:** "Watch the frame rate and node count and see when rendering goes idle"

**Prompt:** "Show a live frame rate, frame time and node count with DebugOverlay inside a Jetpack Compose SceneView. Let the scene stop drawing when the camera rests."

**Demo:** `debug-overlay`

## Android (Kotlin + Jetpack Compose)

Add `DebugOverlay()` inside `SceneView` or `ARSceneView`. Drag to orbit the chair, then let the camera settle.

```kotlin
import androidx.compose.runtime.Composable
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.rememberModelInstance

@OptIn(ExperimentalSceneViewApi::class)
@Composable
fun ProfiledScene() {
    SceneView(stage = SceneStage.Studio) {
        DebugOverlay()
        rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/SheenChair.glb")?.let {
            ModelNode(modelInstance = it, scaleToUnits = 1f)
        }
    }
}
```

From 4.88 the overlay counts content nodes, including children inside the model. Frame time is the interval between presented frames.
After 1.2 seconds without one it shows `idle` and sleeps until the next presentation. A live AR camera normally keeps drawing.
