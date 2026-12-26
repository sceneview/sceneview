package io.github.sceneview.demo.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.whatsnew.WhatsNewCategory
import io.github.sceneview.demo.whatsnew.WhatsNewFeatureCard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Real card pixels share the scheme surface across images, cutouts, absent media and AR. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DemoCardSurfaceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun light() = checkCards(false)
    @Test @Config(qualifiers = "w411dp-h891dp-night-xhdpi")
    fun dark() = checkCards(true)

    private fun checkCards(dark: Boolean) {
        val ids = listOf("model-viewer", "animation-physics", "ar-orbital", "point-and-ask", "synthetic-missing-demo")
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        // A cold preview decodes off the Compose clock and starts a fade when it arrives.
        runBlocking {
            ids.forEach { id ->
                DemoPreviews.resourceFor(id, dark)?.let { DemoPreviews.bitmap(resources, it) }
            }
        }
        var demoId by mutableStateOf(ids.first())
        var kind by mutableStateOf(Kind.Row)
        var surface = Color.Unspecified
        rule.setContent {
            SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                surface = MaterialTheme.colorScheme.surfaceContainer
                val demo = ALL_DEMOS.firstOrNull { it.id == demoId }
                    ?: ALL_DEMOS.first { it.id == "point-and-ask" }.copy(id = demoId)
                Box(Modifier.width(320.dp).testTag("surface-probe")) {
                    when (kind) {
                        Kind.Row -> DemoListRow(demo, {})
                        Kind.Banner -> DemoListRow(demo, {}, style = HomeRowStyle.Banner)
                        Kind.Grid -> DemoMediaCard(demo, {})
                        Kind.News -> WhatsNewFeatureCard("See the changes", WhatsNewCategory.Changed,
                            listOf(demo to "See the changes"), {})
                    }
                }
            }
        }
        for (id in ids) {
            for (cardKind in Kind.entries) {
                rule.runOnIdle { demoId = id; kind = cardKind }
                rule.onNodeWithText("New").assertDoesNotExist()
                rule.onNodeWithText("Updated").assertDoesNotExist()
                val bitmap = rule.onNodeWithTag("surface-probe").captureToImage().asAndroidBitmap()
                assertEquals("$id/$cardKind uses the theme surface", surface.toArgb(),
                    bitmap.getPixel(bitmap.width / 2, bitmap.height - 4))
                val output = File("build/demo-card-renders/${if (dark) "dark" else "light"}-$id-$cardKind.png")
                requireNotNull(output.parentFile).mkdirs()
                output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    private enum class Kind { Row, Banner, Grid, News }
}
