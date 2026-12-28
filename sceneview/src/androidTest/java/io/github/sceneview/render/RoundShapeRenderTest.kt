package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color.green
import android.graphics.Color.red
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraManipulator
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class RoundShapeRenderTest {
    @Test
    fun aLargeCapRecoversTheMissingAreaBetweenTheOldCorners() {
        StageScreen(dark = false).use { screen ->
            var sides by mutableIntStateOf(24)
            screen.show {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SceneView(
                        Modifier.aspectRatio(1f),
                        autoCenterContent = false,
                        cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(z = 4f))
                    ) {
                        CylinderNode(
                            radius = 1f, height = 0.1f, rotation = Rotation(x = 90f),
                            color = Color.Red, sideCount = sides
                        )
                    }
                }
            }

            fun area(name: String): Int {
                val picture = screen.captureWhenStill {
                    screen.capture().run { getPixel(width / 2, height / 2).let { red(it) > green(it) + 30 } }
                }
                GoldenImageComparator().saveToDisk(picture, name)
                return picture.redArea()
            }

            val polygon = area("cap_24")
            sides = 0
            val automatic = area("cap_auto")
            sides = 96
            val reference = area("cap_96")
            // An inscribed 24-gon loses 1.14% of the disk, a 40-gon only 0.41%.
            assertTrue("24=$polygon auto=$automatic 96=$reference", automatic > polygon * 1.004 &&
                abs(reference - automatic) < abs(reference - polygon) * 0.6)
        }
    }

    private fun Bitmap.redArea(): Int {
        val row = IntArray(width)
        var area = 0
        for (y in 0 until height) {
            getPixels(row, 0, width, 0, y, width, 1)
            for (pixel in row) if (red(pixel) > green(pixel) + 30) area++
        }
        return area
    }
}
