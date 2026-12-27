package io.github.sceneview.render

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.Camera
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.gesture.NodeEditingFeedbackState
import io.github.sceneview.gesture.NodeEditingKind
import io.github.sceneview.gesture.NodeEditingOverlay
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The real Compose overlay over Filament. Rows are white, dark and patterned.
 * Columns show the same plate from the front, from above and almost edge-on. */
@RunWith(AndroidJUnit4::class)
class NodeEditingOverlayRenderTest {
    @Test
    fun twistStaysOnThePlateAndReadableOnLightAndDark() {
        RenderTestCapabilities.assumeGpuReadbackAvailable()
        StageScreen(dark = false).use { screen ->
            for ((name, roll) in listOf("floor" to 0f, "wall" to 0f, "tilt" to 40f)) {
                val frames = AtomicInteger()
                val pitches = if (name == "wall") listOf(90f, 35f, 2f) else listOf(20f, 88f, 2f)
                screen.show { Plates(roll, pitches, frames) }
                val shot = screen.captureWhenStill { frames.get() >= 2 }
                GoldenImageComparator().saveToDisk(shot, "editing_ring_$name")
                checkRim(shot, roll)
            }
        }
    }

    @Composable
    private fun Plates(roll: Float, pitches: List<Float>, frames: AtomicInteger) {
        val engine = rememberEngine()
        val view = rememberView(engine)
        val camera = rememberCameraNode(engine) { position = Position(z = 4f); lookAt(Position()) }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.aspectRatio(0.75f).drawBehind {
                drawRect(Color.White)
                drawRect(Color(0xFF101218), topLeft = Offset(0f, size.height / 3))
                val step = size.width / 24
                for (i in -24..24) {
                    val start = Offset(i * step, size.height * 2 / 3)
                    drawLine(Color(0xFFF2DDC1), start, start + Offset(step * 8, step * 8), step / 2)
                }
            }) {
                SceneView(
                    modifier = Modifier.fillMaxSize(),
                    engine = engine, view = view, cameraNode = camera, cameraManipulator = null,
                    autoCenterContent = false, surfaceType = SurfaceType.TextureSurface, isOpaque = false,
                    onFrame = {
                        if (frames.incrementAndGet() == 1) {
                            camera.setProjection(Camera.Projection.ORTHO, -1.5, 1.5, -2.0, 2.0, 0.1, 10.0)
                            camera.requestRender()
                        }
                    },
                ) {
                    val material = remember(materialLoader) {
                        materialLoader.createColorInstance(Color(0xFFC67537), metallic = 0f, roughness = 0.7f)
                    }
                    for (row in -1..1) pitches.forEachIndexed { column, pitch ->
                        Node(position = Position(column - 1f, row * 4f / 3f, 0f), rotation = Rotation(z = roll)) {
                            Node(rotation = Rotation(x = pitch)) {
                                Node(rotation = Rotation(y = 60f), isEditable = true) {
                                    CubeNode(size = Size(0.64f, 0.06f, 0.32f), center = Position(y = 0.03f),
                                        materialInstance = material)
                                    // Freeze an in-progress edit. preview.yml exercises the detector.
                                    val feedback = remember(parentNode) {
                                        NodeEditingFeedbackState(parentNode).apply {
                                            onEditingBegin(node, NodeEditingKind.Rotate)
                                            onRotationEdited(node, 60f)
                                        }
                                    }
                                    NodeEditingOverlay(feedback, view, Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkRim(shot: Bitmap, roll: Float) {
        // The end of the horizontal diameter rotates with the parent, even at grazing incidence.
        val unit = minOf(shot.width / 3f, shot.height / 4f)
        val radius = hypot(0.32f, 0.16f) * unit
        val angle = Math.toRadians(roll.toDouble())
        for (row in 0..1) for (col in -1..1) {
            val x = (shot.width / 2f + col * unit + radius * cos(angle)).roundToInt()
            val y = (shot.height / 2f + row * unit * 4 / 3 - radius * sin(angle)).roundToInt()
            val reach = (unit * 0.025f).roundToInt().coerceAtLeast(3)
            val readable = (x - reach..x + reach).any { px ->
                (y - reach..y + reach).any { py ->
                    val green = android.graphics.Color.green(shot.getPixel(px, py))
                    if (row == 1) green < 120 else green > 100
                }
            }
            assertTrue("No contrasting ring near ($x, $y), roll $roll", readable)
        }
    }
}
