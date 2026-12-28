package io.github.sceneview.demo.demos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Compose runs a `SideEffect` again when the composable around it recomposes, and a state read only
 * inside the effect recomposes nothing: the switch moves, and what it switches does not. These
 * screens read such a state in the composition and hand the value to the effect.
 */
class StateReadInCompositionTest {

    private fun demo(name: String) = File("src/main/java/io/github/sceneview/demo/demos/$name.kt").readText()

    private fun assertEffectsReadNoState(name: String) {
        val source = demo(name)
        val states = Regex("""var (\w+) by remember(?:Saveable)?\b""").findAll(source).map { it.groupValues[1] }.toSet()
        assertTrue("$name keeps no state anymore: update this test", states.isNotEmpty())
        val effects = source.split("SideEffect {").drop(1).map(::untilItsBrace)
        assertTrue("$name has no SideEffect anymore: update this test", effects.isNotEmpty())
        val read = effects.flatMap { effect -> states.filter { Regex("""(?<![\w.])$it\b""").containsMatchIn(effect) } }
        assertEquals("$name: read these in the composition, not in the effect", emptyList<String>(), read)
    }

    /** The start of [code] up to the brace that closes the block it is in. */
    private fun untilItsBrace(code: String): String {
        var depth = 1
        return code.takeWhile { if (it == '{') depth++ else if (it == '}') depth--; depth > 0 }
    }

    @Test
    fun `the frame switches of Lighting reach the view`() = assertEffectsReadNoState("LightingDemo")

    @Test
    fun `the voice switch of the squat coach reaches the voice`() = assertEffectsReadNoState("ARBodyTrackerDemo")

    @Test
    fun `the depth mesh switch of Rolling balls reaches the mesh`() = assertEffectsReadNoState("RollingBallsTableDemo")

    @Test
    fun `the rotation Lighting announces is the one it draws`() {
        val header = demo("LightingDemo").substringAfter("peekHeader = ").substringBefore("LightingRig.Studio ->")
        assertTrue("The sky holds the light at 0°: announce `effectiveRotation`", "effectiveRotation.roundToInt()" in header)
    }
}
