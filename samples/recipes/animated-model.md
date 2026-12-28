# Recipe: Animated Model with Controls

**Intent:** "Load an animated model and control its animation playback"

**Prompt:** "Display an animated 3D GLB model in Jetpack Compose with a button to pause and resume one animation."

**Demo:** `animation-physics`

## Android (Kotlin + Jetpack Compose)

From 4.88, keep `animationName = "Walk"` and change `animationSpeed` to pause and resume. The button becomes available when the model loads.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneView
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // Fox: PixelMannen, tomkranis, AsoboStudio and scurest (CC BY 4.0).
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
    var isPlaying by remember(model) { mutableStateOf(true) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    animationName = "Walk",
                    animationSpeed = if (isPlaying) 1f else 0f,
                )
            }
        }
        Button(
            enabled = model != null,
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

- Use the hosted Fox model or download it into `src/main/assets/models/`.
- Change `animationName` to switch clips. Keep the name and set `animationSpeed` to `-1f` to play backward from the current pose.
- For a clip started with `node.playAnimation(clip)`, use `node.setAnimationSpeed(clip, 0f)` to pause and `node.setAnimationSpeed(clip, 1f)` to resume. Calling `playAnimation` again restarts the clip.
- Attribute [Fox](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/Fox) to PixelMannen (model), tomkranis (rigging and animation), AsoboStudio and scurest (glTF conversion), CC BY 4.0.
