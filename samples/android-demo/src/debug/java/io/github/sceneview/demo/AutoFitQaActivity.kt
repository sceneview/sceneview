package io.github.sceneview.demo

import android.content.Intent
import android.os.Bundle
import android.util.Log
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
 * or freeze it at a fraction of its duration (0..1). The clip repeats the starting pose
 * halfway through. Compare 0 with 0.211 (wings spread).
 * `yaw` rotates the model in degrees about Y (default 0). At -90° the wings span the screen
 * and the static Vespa is seen in profile.
 *
 * ```
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90 --ef time 0
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model phoenix --ef yaw -90 --ef time 0.211
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.AutoFitQaActivity --es model vespa --ef yaw -90
 * ```
 */
class AutoFitQaActivity : ComponentActivity() {
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A reused activity must build a fresh model and fit for the new capture.
        setIntent(intent)
        recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val asset = when (intent.getStringExtra("model")) {
            "vespa" -> "models/vespa_et3.glb"
            else -> "models/phoenix_bird.glb"
        }
        val clipFraction = intent.getFloatExtra("time", Float.NaN).takeIf { it in 0f..1f }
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
                            autoAnimate = clipFraction == null,
                            apply = {
                                if (clipFraction != null && animationCount > 0) {
                                    // Pose once after attachment, before ModelNode updates the
                                    // bone matrices and SceneView measures the first frame.
                                    onFrame = {
                                        onFrame = null
                                        if (!isModelDestroyed) {
                                            val duration = animator.getAnimationDuration(0)
                                            val seconds = clipFraction * duration
                                            animator.applyAnimation(0, seconds)
                                            Log.d(
                                                "AutoFitQa",
                                                "$asset fraction=$clipFraction seconds=$seconds"
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
