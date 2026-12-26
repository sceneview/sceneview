package io.github.sceneview.demo.demos

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DeepLinkRouter
import io.github.sceneview.demo.DemoCategory
import io.github.sceneview.demo.FirstFrameState
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_MODEL_PATH
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_QA_CUSTOMIZED
import io.github.sceneview.demo.demos.internal.CONFIGURATOR_SWATCHES
import io.github.sceneview.demo.demos.internal.ConfiguratorFinish
import io.github.sceneview.demo.demos.internal.ConfiguratorLighting
import io.github.sceneview.demo.demos.internal.ConfiguratorPartRole
import io.github.sceneview.demo.demos.internal.PartStyleOverride
import io.github.sceneview.demo.demos.internal.configuratorBundledCredit
import io.github.sceneview.demo.demos.internal.configuratorDefaultVariantIndex
import io.github.sceneview.demo.demos.internal.configuratorEffectiveEnamelColor
import io.github.sceneview.demo.demos.internal.configuratorPartLabelRes
import io.github.sceneview.demo.demos.internal.configuratorQaSeed
import io.github.sceneview.demo.demos.internal.configuratorShouldKeepTexture
import io.github.sceneview.demo.demos.internal.configuratorTargetPartNames
import io.github.sceneview.demo.demos.internal.findConfiguratorSwatch
import io.github.sceneview.demo.demos.internal.resolveTappedPartName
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
        assertEquals("4.84.0", entry.addedIn)
        assertEquals("product-configurator", DeepLinkRouter.validate(entry.id, ALL_DEMOS))
    }

    @Test
    fun `first frame cover lifts once stage renders while sceneReady waits for model textures`() {
        val rendered = mutableStateOf(false)
        val firstFrame = FirstFrameState(rendered)
        var texturesLoading = true
        firstFrame.holdUntilModels(instancesLoaded = false) { texturesLoading }

        // Two stage frames land before the 7.4 MB watch finishes loading: cover must lift so
        // DemoScaffold never shows "The scene has not rendered a frame yet" over the stage.
        firstFrame.onFrame(16_000_000L)
        firstFrame.onFrame(32_000_000L)
        assertTrue(firstFrame.rendered.value)
        assertFalse(firstFrame.sceneReady.value)

        // Model arrives and finishes texture decode: sceneReady latches on the next frame.
        firstFrame.holdUntilModels(instancesLoaded = true) { texturesLoading }
        firstFrame.onFrame(48_000_000L)
        assertFalse(firstFrame.sceneReady.value)

        texturesLoading = false
        firstFrame.onFrame(64_000_000L)
        assertTrue(firstFrame.sceneReady.value)
    }

    @Test
    fun `part label mapping covers all watch components and falls back safely`() {
        assertEquals(R.string.product_configurator_part_case, configuratorPartLabelRes("Bezel Frame"))
        assertEquals(R.string.product_configurator_part_weave, configuratorPartLabelRes("Band Carbon Fiber"))
        assertEquals(R.string.product_configurator_part_strap, configuratorPartLabelRes("Band Plastic"))
        assertEquals(R.string.product_configurator_part_pushers, configuratorPartLabelRes("Button Metal"))
        assertEquals(R.string.product_configurator_part_pusher_guards, configuratorPartLabelRes("Button Plastic"))
        assertEquals(R.string.product_configurator_part_clasp, configuratorPartLabelRes("Clasp DGG"))
        assertEquals(R.string.product_configurator_part_crystal, configuratorPartLabelRes("Glass Face"))
        assertEquals(R.string.product_configurator_part_dial, configuratorPartLabelRes("Watch Face"))
        assertEquals(R.string.product_configurator_part_caseback, configuratorPartLabelRes("Backplate Khronos"))
        assertEquals(R.string.product_configurator_part_hands, configuratorPartLabelRes("Hand Hours"))
        assertNull(configuratorPartLabelRes("UnknownPart"))
    }

    @Test
    fun `tapping the crystal routes to the dial and hands stay grouped together`() {
        assertEquals("Watch Face", resolveTappedPartName("Glass Face"))
        assertEquals("Bezel Frame", resolveTappedPartName("Bezel Frame"))
        assertNull(resolveTappedPartName(null))

        assertEquals(
            setOf("Hand Hours", "Hand Minutes", "Hand Seconds", "Hand Setting"),
            configuratorTargetPartNames("Hand Hours"),
        )
        assertEquals(setOf("Bezel Frame"), configuratorTargetPartNames("Bezel Frame"))
    }

    @Test
    fun `default edition matches opening Midnight Gold variant and falls back cleanly`() {
        val variants = listOf("Surgical White", "Midnight Gold", "Commerce Green", "Khronos Red")
        assertEquals(1, configuratorDefaultVariantIndex(variants))
        assertEquals(0, configuratorDefaultVariantIndex(listOf("Custom A", "Custom B")))
        assertEquals(-1, configuratorDefaultVariantIndex(emptyList()))
    }

    @Test
    fun `quick part roles and swatch lookup resolve curated options`() {
        assertTrue(ConfiguratorPartRole.entries.contains(ConfiguratorPartRole.Case))
        assertTrue(ConfiguratorPartRole.entries.contains(ConfiguratorPartRole.Hands))
        assertTrue(ConfiguratorPartRole.entries.contains(ConfiguratorPartRole.Caseback))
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
    fun `qa customized seed populates titanium case with cobalt accents and ignores unknown states`() {
        assertNull(configuratorQaSeed(null))
        assertNull(configuratorQaSeed("unknown"))
        val seed = configuratorQaSeed(CONFIGURATOR_QA_CUSTOMIZED)
        assertNotNull(seed)
        assertEquals("Bezel Frame", seed?.selectedNodeName)
        assertEquals(ConfiguratorFinish.Brushed, seed?.overridesByNodeName?.get("Bezel Frame")?.finish)
        assertEquals("titanium", seed?.overridesByNodeName?.get("Bezel Frame")?.swatchKey)
        assertEquals("cobalt", seed?.overridesByNodeName?.get("Band Carbon Fiber")?.swatchKey)
        assertEquals("cobalt", seed?.overridesByNodeName?.get("Button Metal")?.swatchKey)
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
