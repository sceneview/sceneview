package trial.batch1.s08

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun AnimationControlsScreen() {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val fox = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/Fox.glb",
    )
    val clips = remember(fox) {
        fox?.animator?.let { animator ->
            List(animator.animationCount) { index -> animator.getAnimationName(index) }
        }.orEmpty()
    }

    var selectedClip by remember { mutableStateOf("Walk") }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var pausedAt by remember(fox, selectedClip) { mutableStateOf<Pair<Int, Float>?>(null) }
    val nodeRef = remember(fox) { arrayOfNulls<ModelNode>(1) }

    Column(modifier = Modifier.fillMaxSize()) {
        SceneView(
            modifier = Modifier.weight(1f),
            engine = engine,
            modelLoader = modelLoader,
            stage = SceneStage.Studio,
        ) {
            fox?.let { instance ->
                ModelNode(
                    modelInstance = instance,
                    scaleToUnits = 1.0f,
                    autoAnimate = false,
                    animationName = selectedClip,
                    animationLoop = true,
                    animationSpeed = speed,
                    apply = { nodeRef[0] = this },
                )
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                clips.forEach { clipName ->
                    FilterChip(
                        selected = selectedClip == clipName,
                        onClick = { selectedClip = clipName },
                        label = { Text(clipName) },
                    )
                }
            }

            Row(
                modifier = Modifier.padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    enabled = fox != null,
                    onClick = {
                        val node = nodeRef[0]?.takeIf { !it.isModelDestroyed } ?: return@Button
                        val currentPause = pausedAt
                        if (currentPause == null) {
                            val entry = node.playingAnimations.entries.firstOrNull() ?: return@Button
                            val elapsedSeconds =
                                (System.nanoTime() - entry.value.startTime) / 1_000_000_000f * speed
                            node.playingAnimations.clear()
                            node.animator.applyAnimation(entry.key, elapsedSeconds)
                            node.animator.updateBoneMatrices()
                            node.requestRender()
                            pausedAt = entry.key to elapsedSeconds
                        } else {
                            val (clipIndex, seconds) = currentPause
                            val startNanos =
                                System.nanoTime() - ((seconds / speed.coerceAtLeast(0.01f)) * 1_000_000_000L).toLong()
                            node.playingAnimations[clipIndex] = ModelNode.PlayingAnimation(
                                startTime = startNanos,
                                speed = speed,
                            )
                            node.requestRender()
                            pausedAt = null
                        }
                    },
                ) {
                    Text(if (pausedAt == null) "Pause" else "Resume")
                }
                Text("Speed: %.1fx".format(speed), modifier = Modifier.padding(top = 12.dp))
            }

            Slider(
                value = speed,
                onValueChange = { newSpeed ->
                    speed = newSpeed
                    nodeRef[0]?.setAnimationSpeed(selectedClip, newSpeed)
                },
                valueRange = 0.25f..2.5f,
            )
        }
    }
}
