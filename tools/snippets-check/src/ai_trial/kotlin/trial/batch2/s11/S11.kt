package trial.batch2.s11

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.audio.AudioFalloff
import io.github.sceneview.audio.AudioListener
import io.github.sceneview.audio.SpatialAudioNode
import io.github.sceneview.audio.rememberAudioSource
import io.github.sceneview.audio.setSpatialAudioListenerPose
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader

@Composable
fun SpatialAudio3dScreen(
    audioAssetPath: String = "audio/bell.wav",
) {
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberCameraNode(engine) {
        position = Position(0f, 0.5f, 2.5f)
    }
    val model = rememberModelInstance(
        modelLoader,
        "https://sceneview.dev/models/platforms/BoomBox.glb",
    )

    SceneView(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        modelLoader = modelLoader,
        cameraNode = cameraNode,
        onFrame = {
            val pose = cameraNode.worldTransform
            setSpatialAudioListenerPose(
                position = cameraNode.worldPosition,
                forward = Position(-pose.z.x, -pose.z.y, -pose.z.z),
                up = Position(pose.y.x, pose.y.y, pose.y.z),
            )
        },
    ) {
        AudioListener()
        model?.let { instance ->
            ModelNode(
                modelInstance = instance,
                scaleToUnits = 0.8f,
            )
        }
        rememberAudioSource(audioAssetPath)?.let { audioSource ->
            SpatialAudioNode(
                source = audioSource,
                position = Position(0f),
                falloff = AudioFalloff.Inverse(refDistance = 1f, maxDistance = 20f),
                loop = true,
                autoPlay = true,
            )
        }
    }
}
