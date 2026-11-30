package io.github.sceneview.demo.demos

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source contract for #5378: Product animation, Contact shadows and Double Pendulum draw their
 * scene under the title band, as the Model Viewer and Camera paths do.
 *
 * `bottomOverlayReservesScene` insets the scene slot by the title band as well as the bottom one.
 * On these two screens the band it left above the scene read as a solid black bar behind the
 * title (and the clip card) in light theme. The demos need a Filament engine and cannot be
 * composed on the JVM, so the choice is pinned at the source level, the way
 * [ContactShadowResetRenderWiringTest] pins its wiring.
 */
class SceneUnderTitleBandContractTest {

    // JVM tests run with the module directory as CWD.
    private fun source(demo: String) =
        File("src/main/java/io/github/sceneview/demo/demos/$demo.kt").readText()

    private val reserve = Regex("""bottomOverlayReservesScene\s*=\s*true""")

    @Test
    fun `Double Pendulum runs under the bands and frames its swing in what they leave free`() {
        val pendulum = source("DoublePendulumDemo")
        assertTrue("DoublePendulumDemo moved — point this contract at it.", pendulum.contains("DemoScaffold("))
        assertFalse(reserve.containsMatchIn(pendulum))
        assertTrue(pendulum.contains("contentPadding = frame.contentPadding"))
    }
}
