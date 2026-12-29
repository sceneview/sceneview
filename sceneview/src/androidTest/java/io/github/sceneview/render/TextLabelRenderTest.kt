package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color.green
import android.graphics.Color.red
import android.graphics.Rect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberCameraManipulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextLabelRenderTest {
    @Test
    fun aLabelUnderATurnedParentFacesUsUntilFixedAndFitsItsNewText() {
        StageScreen(dark = false).use { screen ->
            var word by mutableStateOf("Hi")
            var height by mutableStateOf(0.12f)
            var fixed by mutableStateOf(false)
            screen.show {
                SceneView(
                    Modifier.fillMaxSize(),
                    autoCenterContent = false,
                    cameraManipulator = rememberCameraManipulator(orbitHomePosition = Position(z = 4f))
                ) {
                    Node(rotation = Rotation(y = 90f)) {
                        TextNode(word, color = Color.Red, backgroundColor = Color.Green,
                            height = height, rotation = if (fixed) Rotation(0f) else null)
                    }
                }
            }
            fun measure(name: String, ready: (Rect) -> Boolean): Rect {
                val image = screen.captureWhenStill { ready(screen.capture().bounds()) }
                GoldenImageComparator().saveToDisk(image, name)
                return image.bounds().also { assertTrue("$name $it", ready(it)) }
            }
            val short = measure("label_short") { it.width() > 5 && it.height() > 5 }
            word = "Hello SceneView"
            val long = measure("label_long") { it.width() > short.width() * 3 }
            assertEquals(short.height().toFloat(), long.height().toFloat(), 3f)
            val letters = screen.capture().bounds(letters = true)
            assertTrue("red letters across the green label", letters.width() > long.width() * 0.75f)
            height *= 0.5f
            measure("label_half") { it.width() in (long.width() / 2 - 4)..(long.width() / 2 + 4) }
            fixed = true
            measure("label_edge_on") { it.width() < 3 }
            fixed = false
            measure("label_facing_again") { it.width() > short.width() }
        }
    }

    private fun Bitmap.bounds(letters: Boolean = false): Rect {
        val box = Rect()
        val row = IntArray(width)
        for (y in 0 until height) {
            getPixels(row, 0, width, 0, y, width, 1)
            for (x in row.indices) {
                val difference = green(row[x]) - red(row[x])
                if (if (letters) difference < -40 else difference > 40) box.union(x, y, x + 1, y + 1)
            }
        }
        return box
    }
}
