package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.PickingStageMath
import io.github.sceneview.demo.demos.internal.TotemPartId
import org.junit.Assert.assertTrue
import org.junit.Test

class PickingHighlightColorTest {

    @Test
    fun `each piece glows brighter in its own hue without shifting blue to pink or green to peach`() {
        val cobaltGlow = PickingStageMath.selfGlowColor(TotemPartId.CobaltArch, lighten = 0.45f)
        val emeraldGlow = PickingStageMath.selfGlowColor(TotemPartId.EmeraldLens, lighten = 0.45f)
        val terracottaGlow = PickingStageMath.selfGlowColor(TotemPartId.TerracottaVessel, lighten = 0.32f)
        val brassGlow = PickingStageMath.selfGlowColor(TotemPartId.BrassCollar, lighten = 0.45f)

        assertTrue("Cobalt glow must stay strongly blue (r=${cobaltGlow.red}, b=${cobaltGlow.blue})", cobaltGlow.blue > cobaltGlow.red + 0.25f)
        assertTrue("Emerald glow must stay strongly green (r=${emeraldGlow.red}, g=${emeraldGlow.green})", emeraldGlow.green > emeraldGlow.red + 0.15f)
        assertTrue("Terracotta glow must stay warm red-orange (r=${terracottaGlow.red}, b=${terracottaGlow.blue})", terracottaGlow.red > terracottaGlow.blue + 0.25f)
        assertTrue("Brass glow must stay warm gold (r=${brassGlow.red}, b=${brassGlow.blue})", brassGlow.red > brassGlow.blue + 0.15f)

        for (part in TotemPartId.entries) {
            val lit = PickingStageMath.selfGlowColor(part, lighten = 0.35f)
            assertTrue("$part glow must brighten red channel", lit.red >= part.baseTint.red)
            assertTrue("$part glow must brighten green channel", lit.green >= part.baseTint.green)
            assertTrue("$part glow must brighten blue channel", lit.blue >= part.baseTint.blue)
        }
    }
}
