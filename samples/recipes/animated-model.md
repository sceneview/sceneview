# Recipe: Animated Model with Controls

**Intent:** "Load an animated model and control its animation playback"

**Prompt:** "Display an animated 3D GLB model in Jetpack Compose with a button to pause and resume one animation."

**Demo:** `animation-physics`

## Android (Kotlin + Jetpack Compose)

From 4.88, `SceneView { ModelNode("models/Fox.glb", animationName = "Walk", scaleToUnits = 1f) }` plays one clip. Change the name to switch clips. The example below keeps the instance so the screen can enable its pause button when the model loads and resume at the same time.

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
import io.github.sceneview.node.ModelNode as ModelNodeImpl
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimatedModelViewer() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    // Fox: PixelMannen, tomkranis, AsoboStudio and scurest (CC BY 4.0).
    val model = rememberModelInstance(modelLoader, "https://sceneview.dev/models/platforms/Fox.glb")
    val clip = 1 // Walk (Survey = 0, Run = 2)
    val nodeRef = remember(model) { arrayOfNulls<ModelNodeImpl>(1) }
    var isPlaying by remember(model) { mutableStateOf(true) }
    var pausedSeconds by remember(model) { mutableStateOf(0f) }

    Box(modifier = Modifier.fillMaxSize()) {
        SceneView(modifier = Modifier.fillMaxSize(), engine = engine, modelLoader = modelLoader) {
            model?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = false,
                    apply = {
                        nodeRef[0] = this
                        playAnimation(clip)
                    },
                )
            }
        }
        Button(
            enabled = model != null,
            onClick = {
                val node = nodeRef[0]?.takeIf { !it.isModelDestroyed } ?: return@Button
                if (isPlaying) {
                    val playing = node.playingAnimations[clip] ?: return@Button
                    pausedSeconds = (System.nanoTime() - playing.startTime) / 1_000_000_000f
                    pauseAt(node, clip, pausedSeconds)
                } else {
                    resumeFrom(node, clip, pausedSeconds)
                }
                isPlaying = !isPlaying
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        ) {
            Text(if (isPlaying) "Pause" else "Play")
        }
    }
}

// Single looping clip at normal speed. Call on the main thread.
private fun pauseAt(node: ModelNodeImpl, clip: Int, seconds: Float) {
    node.playingAnimations.clear()
    node.animator.applyAnimation(clip, seconds)
    node.animator.updateBoneMatrices()
    node.requestRender()
}

private fun resumeFrom(node: ModelNodeImpl, clip: Int, seconds: Float) {
    val start = System.nanoTime() - (seconds * 1_000_000_000L).toLong()
    node.playingAnimations[clip] = ModelNodeImpl.PlayingAnimation(startTime = start)
    node.requestRender()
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

- Fox is hosted by SceneView; use its HTTPS URL or download it into `src/main/assets/models/`.
- `autoAnimate = true` starts every clip together. Use `autoAnimate = false` and select a single clip by index, or use `animationName = "Walk"` to switch named clips declaratively.
- `apply` runs during composition, once on node creation. Store the node in a plain remembered holder, and change Compose state in the button callback.
- `pauseAt` holds the current pose and clears playback. `resumeFrom` restores the elapsed time. Changing the speed to zero and back jumps in time; calling `playAnimation` again restarts.
- Attribute [Fox](https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/Fox) to PixelMannen (model), tomkranis (rigging and animation), AsoboStudio and scurest (glTF conversion), CC BY 4.0.
