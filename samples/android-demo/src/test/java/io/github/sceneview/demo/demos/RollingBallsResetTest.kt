package io.github.sceneview.demo.demos

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Reset in the settings of Rolling balls puts back what the visitor chose, not only the balls. */
class RollingBallsResetTest {

    private val source = File("src/main/java/io/github/sceneview/demo/demos/RollingBallsDemo.kt").readText()

    @Test
    fun `settings reset restores the ball, the board and the tilt the screen opens with`() {
        val reset = source.substringAfter("onResetSettings = {", "").substringBefore("\n        },\n")
        for (setting in listOf("selectedKind", "boardFinish", "tiltEnabled")) {
            val opening = Regex("""var $setting by remember \{ mutableStateOf\((.+)\) \}""").find(source)?.groupValues?.get(1)
            assertNotNull("$setting was renamed: update this test", opening)
            assertTrue("Reset must put $setting back to $opening", "$setting = $opening\n" in reset)
        }
        assertTrue("Reset must play the scene again", "\n            reset()" in reset)
    }
}
