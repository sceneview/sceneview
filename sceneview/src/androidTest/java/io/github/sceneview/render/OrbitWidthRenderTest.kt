package io.github.sceneview.render

import android.graphics.Color.blue
import android.graphics.Color.red
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.SceneView
import io.github.sceneview.gesture.CameraGestureDetector
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraManipulator
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrbitWidthRenderTest {
    @Test
    fun halfAViewportTurnsTheSideTowardTheViewer() {
        StageScreen(dark = false).use { screen ->
            lateinit var orbit: CameraGestureDetector.CameraManipulator
            screen.show {
                orbit = rememberCameraManipulator(orbitHomePosition = Position(z = 3f))
                SceneView(Modifier.fillMaxSize(), autoCenterContent = false, cameraManipulator = orbit) {
                    SphereNode(radius = 0.16f, position = Position(z = 0.5f),
                        color = androidx.compose.ui.graphics.Color.Red)
                    SphereNode(radius = 0.16f, position = Position(x = -0.5f),
                        color = androidx.compose.ui.graphics.Color.Blue)
                }
            }
            fun center() = screen.capture().run { getPixel(width / 2, height / 2) }
            val front = screen.captureWhenStill { center().let { red(it) > blue(it) + 30 } }
            front.getPixel(front.width / 2, front.height / 2).let { assertTrue(red(it) > blue(it) + 30) }
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                // Replay half a 360 px view even on a high-density test display.
                orbit.setViewport(360, 640)
                orbit.grabBegin(90, 320, false)
                orbit.grabUpdate(270, 320)
                orbit.grabEnd()
            }
            val side = screen.captureWhenStill { center().let { blue(it) > red(it) + 30 } }
            GoldenImageComparator().saveToDisk(side, "orbit_half_width")
            side.getPixel(side.width / 2, side.height / 2).let { assertTrue(blue(it) > red(it) + 30) }
        }
    }
}
