package io.github.sceneview.demo.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Source guard for the catalogue's visual contract, independent of previews and release versions. */
class HomeCatalogueContractTest {
    private val source = File("src/main/java/io/github/sceneview/demo")
        .takeIf { it.isDirectory }
        ?: File("samples/android-demo/src/main/java/io/github/sceneview/demo")

    private fun read(path: String) = File(source, path).readText()

    @Test
    fun `the home top bar shows the live badge and recipe shortcut instead of duplicating Samples`() {
        val scaffold = read("DemoScaffold.kt")
        val homeRow = scaffold.substringAfter("if (onSamples != null) {")
            .substringBefore("} else {")
        assertTrue(homeRow.contains("HomeLiveBadge("))
        assertTrue(homeRow.contains("R.string.home_code_pill"))
        assertFalse(homeRow.contains("R.string.home_samples"))
        assertFalse(homeRow.contains("home-scene-samples"))
        val root = read("ui/RootScreen.kt")
        assertTrue(root.contains("homeDemoCatalogue(listedDemos)"))
        assertTrue(root.contains("demos = listedDemos"))
    }

    @Test
    fun `3D and AR cards always fade into the same opaque theme surface`() {
        listOf("ui/home/HomeListRow.kt", "ui/home/DemoMediaCard.kt", "whatsnew/WhatsNewFeatureCard.kt").forEach { path ->
            val card = read(path)
            assertTrue(path, card.contains("MaterialTheme.colorScheme.surfaceContainer"))
            listOf("HomeAmbient", "backgroundFor(", "DemoCategoryAccent", "FrostedCopy", "cardGlassAlpha").forEach {
                assertFalse("$path derives a card background from its picture or category: $it", card.contains(it))
            }
            assertFalse("$path makes the card surface translucent", card.substringBefore("internal fun StatusChip").contains("surfaceContainer.copy(alpha"))
        }
        assertTrue("AR must share the catalogue row", read("ui/home/HomeScreen.kt").contains("style = HomeRowStyle.Fused"))
    }

    @Test
    fun `no catalogue card carries a freshness badge`() {
        listOf("ui/home/HomeListRow.kt", "ui/home/DemoMediaCard.kt", "ui/home/HomeScreen.kt").forEach { path ->
            val card = read(path)
            listOf("FreshnessChip", "DemoFreshness", "freshness =", "AutoAwesome", "samples_chip_new", "samples_chip_updated").forEach {
                assertFalse("$path renders freshness: $it", card.contains(it))
            }
        }
    }

    @Test
    fun `Featured opens Samples without a hero or solicitation`() {
        val home = read("ui/home/HomeScreen.kt")
        assertFalse(home.contains("HomeFeaturedPager("))
        assertFalse(home.contains("HomeHeroStage("))
        // Only the Face effects AR spotlight uses Banner + full-width span; every other row stays Fused.
        assertTrue(home.contains("internal const val AR_SPOTLIGHT_DEMO_ID = \"ar-face\""))
        assertTrue(home.contains("val spotlight = !searching && demo.id == AR_SPOTLIGHT_DEMO_ID"))
        assertTrue(home.contains("style = if (spotlight) HomeRowStyle.Banner else HomeRowStyle.Fused"))
        assertTrue(home.indexOf("HomeSupportEntry(") > home.indexOf("sections.categories.forEach"))
        assertTrue(home.indexOf("HomeTeamCard(") > home.indexOf("sections.categories.forEach"))
        assertTrue(home.indexOf("BrowseOnlineRow(") > home.indexOf("sections.featured.forEach"))
        assertTrue(home.indexOf("sections.labs.forEach") > home.indexOf("HomeSupportEntry("))
        assertFalse(home.contains("AutoAwesome"))
    }

    @Test
    fun `the three utility entries share About's outlined row without leading glyphs`() {
        listOf("ui/home/HomeListRow.kt", "ui/home/HomeSupportEntry.kt").forEach {
            val row = read(it).substringAfter("fun " + if (it.contains("Support")) "HomeSupportEntry" else "BrowseOnlineRow")
                .substringBefore("\n}\n")
            assertTrue(row.contains("AboutActionRow("))
            assertTrue(row.contains("outlined = true"))
            assertFalse(row.contains("icon ="))
        }
        val root = read("ui/RootScreen.kt")
        val edge = root.substringAfter("if (outlined) Modifier.clip(shape).border(").substringBefore(") else Modifier")
        assertTrue("utility edges use the contrast-bearing theme role", edge.contains("MaterialTheme.colorScheme.outline,"))
        assertFalse(edge.contains("outlineVariant"))
        assertTrue(root.contains("tab == RootTab.About && whatsNewSince.hasUnseen"))
        val action = root.substringAfter("val openWhatsNew: () -> Unit = {").substringBefore("if (releaseSheet.isShown)")
        assertTrue(action.contains("whatsNewSinceSheet.open()"))
        assertTrue(action.contains("whatsNewSince.markSeen()"))
    }
}
