package io.github.sceneview.demo.demos

import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.demos.internal.PickingStageMath
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickingHighlightColorTest {

    @Test
    fun `pick highlight and contact glow stay distinct in both light and dark themes`() {
        val lightPick = PickingStageMath.pickHighlightColor(isDark = false)
        val darkPick = PickingStageMath.pickHighlightColor(isDark = true)
        val lightContact = PickingStageMath.contactGlowColor(isDark = false)
        val darkContact = PickingStageMath.contactGlowColor(isDark = true)

        assertNotEquals(lightPick, darkPick)
        assertNotEquals(lightPick, lightContact)
        assertNotEquals(darkPick, darkContact)
        assertTrue(lightPick.blue > lightPick.red)
        assertTrue(darkContact.red > darkContact.blue)
        assertNotEquals(Color.Transparent, lightContact)
    }
}
