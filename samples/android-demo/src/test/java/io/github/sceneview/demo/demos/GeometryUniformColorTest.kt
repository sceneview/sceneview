package io.github.sceneview.demo.demos

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.sceneview.demo.demos.internal.GeometryShape
import io.github.sceneview.demo.theme.Atelier
import io.github.sceneview.demo.theme.SceneViewTokens
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One touch of the Metallic slider paints every built-in shape in the brand tones. They have to
 * stand out of the backdrop of the theme in use: 3:1, the WCAG bar for a graphic.
 */
class GeometryUniformColorTest {

    @Test
    fun `the uniform tones read on the light backdrop`() =
        assertReads(isDark = false, backdrop = listOf(Color.White, Atelier.SurfaceHigh))

    @Test
    fun `the uniform tones read on the dark backdrop`() =
        assertReads(isDark = true, backdrop = listOf(Atelier.InkSurfaceHigh, SceneViewTokens.Stage.background))

    private fun assertReads(isDark: Boolean, backdrop: List<Color>) {
        for (shape in GeometryShape.entries) {
            for (ground in backdrop) {
                val ratio = contrast(shape.uniformColor(isDark), ground)
                assertTrue("$shape is at $ratio:1 on $ground", ratio >= 3f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dim, bright) = listOf(a.luminance(), b.luminance()).sorted()
        return (bright + 0.05f) / (dim + 0.05f)
    }
}
