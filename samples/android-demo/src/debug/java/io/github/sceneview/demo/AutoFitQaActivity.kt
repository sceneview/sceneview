package io.github.sceneview.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.sceneview.SceneView
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberModelInstance

/**
 * Debug-only camera auto-fit comparison (#5032). Omit `time` to loop the Phoenix's single clip,
 * or freeze it at a fraction of its duration (0..1). Its wings are widest around 0.211.
 * `yaw` rotates the model in degrees about Y (default 0). At -90° the wings span the screen
 * and the static Vespa is seen in profile.
 *
 * ```
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90 --ef time 0
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90 --ef time 0.5
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90 --ef time 0.211
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model vespa --ef yaw -90
 * ```
 */
class AutoFitQaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val asset = when (intent.getStringExtra("model")) {
            "vespa" -> "models/vespa_et3.glb"
            else -> "models/phoenix_bird.glb"
        }
        val time = intent.getFloatExtra("time", Float.NaN).takeIf { it in 0f..1f }
        val yaw = intent.getFloatExtra("yaw", 0f).takeIf { it.isFinite() } ?: 0f

        setContent {
            SceneViewDemoTheme {
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    autoFitContent = true,
                    cameraManipulator = null,
                ) {
                    rememberModelInstance(modelLoader, asset)?.let { instance ->
                        ModelNode(
                            modelInstance = instance,
                            scaleToUnits = 1f,
                            rotation = Rotation(y = yaw),
                            autoAnimate = time == null,
                            apply = {
                                // Pose once before attachment so playback cannot advance the frame.
                                if (time != null && animationCount > 0) {
                                    animator.applyAnimation(0, time * animator.getAnimationDuration(0))
                                    animator.updateBoneMatrices()
                                    requestRender()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
