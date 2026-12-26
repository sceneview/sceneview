package io.github.sceneview.demo.demos

import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DeepLinkRouter
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_MODEL_PATH
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_QA_CUSTOMIZED
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_SWATCHES
import io.github.sceneview.demo.demos.internal.ConfiguratorFinish
import io.github.sceneview.demo.demos.internal.ConfiguratorLighting
import io.github.sceneview.demo.demos.internal.ConfiguratorPartRole
import io.github.sceneview.demo.demos.internal.PartStyleOverride
import io.github.sceneview.demo.demos.internal.configuratorBundledCredit
import io.github.sceneview.demo.demos.internal.configuratorEffectiveEnamelColor
import io.github.sceneview.demo.demos.internal.configuratorPartLabelRes
import io.github.sceneview.demo.demos.internal.configuratorQaSeed
import io.github.sceneview.demo.demos.internal.configuratorShouldKeepTexture
import io.github.sceneview.demo.demos.internal.findConfiguratorSwatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProductConfiguratorTest {

    @Test
    fun `product configurator is registered in 3D catalogue with linked recipe`() {
        val entry = ALL_DEMOS.single { it.id == "product-configurator" }
        assertEquals(DemoCategory.VIEW_3D, entry.category)
        assertEquals("product-configurator", entry.recipe)
        assertEquals("product-configurator", DeepLinkRouter.validate(entry.id, ALL_DEMOS))
    }

    @Test
    fun `part label mapping covers all watch components and falls back safely`() {
        assertEquals(R.string.product_configurator_part_bezel, configuratorPartLabelRes("Bezel Frame", null))
        assertEquals(R.string.product_configurator_part_weave, configuratorPartLabelRes("Band Carbon Fiber", null))
        assertEquals(R.string.product_configurator_part_strap, configuratorPartLabelRes("Band Plastic", null))
        assertEquals(R.string.product_configurator_part_pushers, configuratorPartLabelRes("Button Metal", null))
        assertEquals(R.string.product_configurator_part_pusher_guards, configuratorPartLabelRes("Button Plastic", null))
        assertEquals(R.string.product_configurator_part_clasp, configuratorPartLabelRes("Clasp DGG", null))
        assertEquals(R.string.product_configurator_part_crystal, configuratorPartLabelRes("Glass Face", null))
        assertEquals(R.string.product_configurator_part_dial, configuratorPartLabelRes("Watch Face", null))
        assertEquals(R.string.product_configurator_part_caseback, configuratorPartLabelRes("Backplate Khronos", null))
        assertEquals(R.string.product_configurator_part_hands, configuratorPartLabelRes("Hand Hours", null))
        assertEquals(R.string.product_configurator_part_bezel, configuratorPartLabelRes(null, "Bezel Frame Gold"))
        assertNull(configuratorPartLabelRes("UnknownPart", "UnknownMaterial"))
    }

    @Test
    fun `quick part roles and swatch lookup resolve curated options`() {
        assertTrue(ConfiguratorPartRole.entries.isNotEmpty())
        assertNull(findConfiguratorSwatch(null))
        assertNull(findConfiguratorSwatch("original"))
        val cobalt = findConfiguratorSwatch("cobalt")
        assertNotNull(cobalt)
        assertNotNull(cobalt?.color)
        assertTrue(CONFIGURATOR_SWATCHES.first().key == "original")
    }

    @Test
    fun `texture preservation keeps dial markings while solid zones replace cleanly`() {
        assertTrue(configuratorShouldKeepTexture("Watch Face"))
        assertTrue(configuratorShouldKeepTexture("Backplate Khronos"))
        assertTrue(configuratorShouldKeepTexture("Clasp DGG"))
        assertFalse(configuratorShouldKeepTexture("Bezel Frame"))
        assertFalse(configuratorShouldKeepTexture("Band Carbon Fiber"))
        assertFalse(configuratorShouldKeepTexture("Band Plastic"))
    }

    @Test
    fun `override defaults, enamel fallback, and custom material flags behave consistently`() {
        val clean = PartStyleOverride()
        assertTrue(clean.isDefault)
        assertNull(clean.swatch)

        val colored = PartStyleOverride(swatchKey = "gold", finish = ConfiguratorFinish.Brushed)
        assertFalse(colored.isDefault)
        assertEquals(Color(0xFFD9AA4E), colored.swatch?.color)
        assertFalse(ConfiguratorFinish.Brushed.usesCustomMaterial)
        assertTrue(ConfiguratorFinish.Enamel.usesCustomMaterial)

        assertEquals(Color(0xFFD6DDE7), configuratorEffectiveEnamelColor(null, isDark = true))
        assertEquals(Color(0xFF232832), configuratorEffectiveEnamelColor(null, isDark = false))
    }

    @Test
    fun `lighting presets match showroom theme and 360 HDR paths`() {
        assertEquals(
            "environments/studio_showroom_light_2k.hdr",
            ConfiguratorLighting.Showroom.assetPath(isDark = false),
        )
        assertEquals(
            "environments/studio_showroom_dark_2k.hdr",
            ConfiguratorLighting.Showroom.assetPath(isDark = true),
        )
        assertFalse(ConfiguratorLighting.Showroom.showEnvironmentBackdrop)
        assertTrue(ConfiguratorLighting.Courtyard.showEnvironmentBackdrop)
        assertEquals("environments/chinese_garden_2k.hdr", ConfiguratorLighting.Courtyard.assetPath(isDark = false))
        assertEquals("environments/sky_on_fire_2k.hdr", ConfiguratorLighting.Sunset.assetPath(isDark = true))
    }

    @Test
    fun `qa customized seed populates multi-part finish and ignores unknown states`() {
        assertNull(configuratorQaSeed(null))
        assertNull(configuratorQaSeed("unknown"))
        val seed = configuratorQaSeed(CONFIGURATOR_QA_CUSTOMIZED)
        assertNotNull(seed)
        assertEquals("Bezel Frame", seed?.selectedNodeName)
        assertEquals(ConfiguratorFinish.Brushed, seed?.overridesByNodeName?.get("Bezel Frame")?.finish)
        assertEquals("cobalt", seed?.overridesByNodeName?.get("Bezel Frame")?.swatchKey)
        assertEquals("gold", seed?.overridesByNodeName?.get("Band Carbon Fiber")?.swatchKey)
    }

    @Test
    fun `bundled attribution matches offline CREDITS row for Chronograph Watch`() {
        val creditsFile = listOf(
            File("src/main/assets/CREDITS.md"),
            File("samples/android-demo/src/main/assets/CREDITS.md"),
        ).first { it.isFile }
        val credit = configuratorBundledCredit(creditsFile.readText())
        assertEquals(CONFIGURATOR_MODEL_PATH, credit.path)
        assertEquals("Chronograph Watch", credit.title)
        assertEquals("CC-BY-4.0", credit.license)
        assertTrue(credit.author.contains("Darmstadt Graphics Group"))

        val fallback = configuratorBundledCredit(null)
        assertEquals(CONFIGURATOR_MODEL_PATH, fallback.path)
        assertEquals("CC-BY-4.0", fallback.license)
    }
}
