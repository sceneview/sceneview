# Recipe: Animated Model with Controls

**Intent:** "Load an animated model and control its animation playback"

**Prompt:** "Display an animated 3D GLB model in Jetpack Compose with a button to stop and restart its animations."

**Demo:** `animation-physics`

## Android (Kotlin + Jetpack Compose)

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val model = rememberModelInstance(modelLoader, "models/astronaut.glb")
    var modelNode by remember { mutableStateOf<ModelNodeImpl?>(null) }
    var isPlaying by remember { mutableStateOf(true) }

    LaunchedEffect(modelNode, isPlaying) {
        val node = modelNode?.takeIf { !it.isModelDestroyed } ?: return@LaunchedEffect
        if (isPlaying) {
            for (i in 0 until node.animationCount) node.playAnimation(i)
        } else {
            node.playingAnimations.clear()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = true,
                    apply = { modelNode = this },
                )
            }
        }
        Button(
            onClick = { isPlaying = !isPlaying },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}
```

## iOS (SwiftUI)

```swift
struct AnimatedModelViewer: View {
    @State private var model: ModelNode?
    @State private var isPlaying = true

    var body: some View {
        ZStack(alignment: .bottom) {
            SceneView { root in
                if let model {
                    root.addChild(model.entity)
                }
            }
            .environment(.studio)
            .cameraControls(.orbit)
            .task {
                model = try? await ModelNode.load("astronaut.usdz")
                model?.scaleToUnits(1.0)
                model?.playAllAnimations()
            }

            Button(action: {
                isPlaying.toggle()
                if isPlaying { model?.resumeAllAnimations() } else { model?.pauseAllAnimations() }
            }) {
                Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                    .font(.title)
                    .padding()
            }
        }
    }
}
```

## Key Points

- `autoAnimate = true` starts all animations in the glTF file on creation
- `autoAnimate` is only read when the `ModelNode` is created; capture the node via `apply = { modelNode = this }` and call `playAnimation(i)` / `playingAnimations.clear()` (or `setAnimationSpeed(i, 0f)`) to toggle playback from Compose state
- Clearing `playingAnimations` lets `SceneView`'s default `FrameRatePolicy.OnDemand()` park the render loop while paused
- For named clips, pass `animationName = "Walk"` on `ModelNode` or access `modelInstance.animator` directly
