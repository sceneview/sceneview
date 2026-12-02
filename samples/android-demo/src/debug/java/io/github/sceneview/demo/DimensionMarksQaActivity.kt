package io.github.sceneview.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.sceneview.DimensionMarks
import io.github.sceneview.SceneView
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Debug-only visual QA of [DimensionMarks] (Will It Fit's sofa marks): a 246 × 85 × 95 cm box
 * with its marks, seen from a chosen side angle, the tags turned to the camera as in AR. The width
 * tag must stay whole in front of the box at every angle. Capture it in light and dark
 * (`adb shell cmd uimode night yes|no`).
 *
 * ```
 * adb shell am start -n io.github.sceneview.demo.qa/io.github.sceneview.demo.DimensionMarksQaActivity --ef yaw 55
 * ```
 */
class DimensionMarksQaActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val yaw = Math.toRadians(intent.getFloatExtra(EXTRA_YAW, 55f).toDouble())
        val size = Size(2.46f, 0.85f, 0.95f)
        // On a circle around the box, 1.3 m up, looking at its middle: the angle a phone sees a
        // sofa from when it stands off to one side.
        val eye = Position((DISTANCE * sin(yaw)).toFloat(), 1.3f, (DISTANCE * cos(yaw)).toFloat())
        setContent {
            SceneViewDemoTheme {
                val engine = rememberEngine()
                val materialLoader = rememberMaterialLoader(engine)
                val boxMaterial = remember(materialLoader) { materialLoader.createColorInstance(BOX_COLOUR) }
                val cameraNode = rememberCameraNode(engine) {
                    position = eye
                    lookAt(Position(0f, size.y / 2f, 0f))
                }
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    SceneView(
                        modifier = Modifier.fillMaxSize(),
                        engine = engine,
                        materialLoader = materialLoader,
                        cameraNode = cameraNode,
                        cameraManipulator = null,
                        isOpaque = false,
                        autoCenterContent = false,
                    ) {
                        CubeNode(
                            size = size,
                            position = Position(0f, size.y / 2f, 0f),
                            materialInstance = boxMaterial,
                        )
                        DimensionMarks(
                            size = size,
                            format = { metres -> "${(metres * 100).roundToInt()} cm" },
                            facing = { eye },
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val EXTRA_YAW = "yaw"
        const val DISTANCE = 3.4
        val BOX_COLOUR = androidx.compose.ui.graphics.Color(0xFFB4532A)
    }
}
