package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The state pill says what the toggle does, not what the setting is called (#3340).
 */
class DepthOcclusionCopyTest {

    @Test
    fun `state title names the effect, not the ARCore setting`() {
        assertEquals("Occlusion ON", englishDepthOcclusionCopy.stateTitle(true))
        assertEquals("Occlusion OFF", englishDepthOcclusionCopy.stateTitle(false))
    }

    @Test
    fun `each state states its visible consequence`() {
        // The regression this guards: a pill that reads `DEPTH ON` and stops there. A
        // still frame can only carry a before/after contrast in words, so both states
        // must describe what the user should be seeing.
        val on = englishDepthOcclusionCopy.stateConsequence(true)
        val off = englishDepthOcclusionCopy.stateConsequence(false)
        assertNotEquals("The two states must not read the same", on, off)
        assertTrue("ON must say real objects win: was \"$on\"", on.contains("hide"))
        assertTrue("OFF must say the model wins: was \"$off\"", off.contains("draws over"))
    }
}
