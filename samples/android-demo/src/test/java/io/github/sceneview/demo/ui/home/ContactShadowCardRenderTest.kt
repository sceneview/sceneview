package io.github.sceneview.demo.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w393dp-h851dp-notnight-440dpi")
class ContactShadowCardRenderTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-notnight-440dpi")
    fun contactShadowListRowRendersInLightTheme() = renderRow(dark = false)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-night-440dpi")
    fun contactShadowListRowRendersInDarkTheme() = renderRow(dark = true)

    private fun renderRow(dark: Boolean) {
        val entry = ALL_DEMOS.first { it.id == "contact-shadow-preview" }
        rule.setContent {
            SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                Box(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(16.dp)
                        .width(361.dp),
                ) {
                    DemoListRow(
                        demo = entry,
                        onClick = {},
                        style = HomeRowStyle.Fused,
                    )
                }
            }
        }
        rule.waitForIdle()
        val row = rule.onNodeWithTag(HomeTestTags.row("contact-shadow-preview")).assertIsDisplayed()
        val bitmap = row.captureToImage().asAndroidBitmap()
        assertTrue(bitmap.width > 100 && bitmap.height > 50)

        val outDir = File("/private/tmp/claude-501/gemini/20261226-082802-contact-shadow/out")
        if (outDir.isDirectory) {
            val file = File(outDir, if (dark) "row_dark.png" else "row_light.png")
            file.outputStream().use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
        }
    }
}
