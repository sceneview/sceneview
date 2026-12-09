package io.github.sceneview.demo.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.AboutActionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The former illustrated What's new row is now the same plain utility row as Browse/Support. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UtilityRowsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun phoneLight() = checkRows("phone-light", false)
    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun phoneDark() = checkRows("phone-dark", true)
    @Test @Config(qualifiers = "w1280dp-h800dp-notnight-xhdpi")
    fun tabletLight() = checkRows("tablet-light", false)
    @Test @Config(qualifiers = "w1280dp-h800dp-night-xhdpi")
    fun tabletDark() = checkRows("tablet-dark", true)
    @Test @Config(qualifiers = "w320dp-h800dp-notnight-xhdpi")
    fun largeTextLight() = checkRows("large-light", false, 2f)
    @Test @Config(qualifiers = "w320dp-h800dp-night-xhdpi")
    fun largeTextDark() = checkRows("large-dark", true, 2f)

    private fun checkRows(name: String, dark: Boolean, fontScale: Float = 1f) {
        var opens = 0
        var edgeContrast = 0f
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                SceneViewDemoTheme(darkTheme = dark) {
                    val edge = MaterialTheme.colorScheme.outline.luminance()
                    val page = MaterialTheme.colorScheme.surface.luminance()
                    edgeContrast = (maxOf(edge, page) + 0.05f) / (minOf(edge, page) + 0.05f)
                    Column(Modifier.testTag("utilities")) {
                        BrowseOnlineRow(onClick = { opens++ })
                        HomeSupportEntry(onClick = { opens++ })
                        AboutActionRow(
                            title = "What's new in 4.79",
                            subtitle = "Recently shipped and fixed in SceneView",
                            external = false,
                            outlined = true,
                            onClick = { opens++ },
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("demo-media").assertDoesNotExist()
        listOf("Browse online models", "Support SceneView", "What's new in 4.79").forEach {
            rule.onNodeWithText(it).assertIsDisplayed().performClick()
        }
        assertEquals(3, opens)
        assertTrue("utility outlines need 3:1 contrast, got $edgeContrast", edgeContrast >= 3f)
        val bitmap = rule.onNodeWithTag("utilities").captureToImage().asAndroidBitmap()
        val output = File("build/utility-row-renders/$name.png")
        requireNotNull(output.parentFile).mkdirs()
        output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
