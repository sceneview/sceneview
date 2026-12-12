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
    fun `the home catalogue pill counts the same device list as Samples`() {
        val scaffold = read("DemoScaffold.kt")
        val pill = scaffold.substringAfter("if (onSamples != null) {\n            GlassActionPill(")
            .substringBefore("Spacer(Modifier.weight(1f))")
        assertTrue(pill.contains("rememberListedDemos().size"))
        assertTrue(pill.contains("pluralStringResource(R.plurals.home_all_demos, count, count)"))
        assertFalse(pill.contains("R.string.home_samples"))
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
        assertTrue("AR must share the catalogue row", read("ui/ArViewTab.kt").contains("DemoListRow("))
    }

    @Test
    fun `no catalogue card carries a freshness badge`() {
        listOf("ui/home/HomeListRow.kt", "ui/home/DemoMediaCard.kt", "ui/ArViewTab.kt").forEach { path ->
            val card = read(path)
            listOf("FreshnessChip", "DemoFreshness", "freshness =", "AutoAwesome", "samples_chip_new", "samples_chip_updated").forEach {
                assertFalse("$path renders freshness: $it", card.contains(it))
            }
        }
    }

    @Test
    fun `Featured opens Samples without a hero or solicitation`() {
        val home = read("ui/home/HomeScreen.kt")
        val between = home.substringAfter("LazyVerticalGrid(").substringBefore("if (!searching && featuredShelf.isNotEmpty())")
        assertFalse(between.contains("HomeTeamCard("))
        assertFalse(between.contains("HomeSupportEntry("))
        assertFalse(between.contains("WhatsNewRow("))
        val items = Regex("item\\(key = ([^,]+),").findAll(between).map { it.groupValues[1] }.toList()
        assertTrue("only the pinned-header spacer may precede Featured: $items", items == listOf("\"header-spacer\""))
        assertFalse(home.contains("HomeFeaturedPager("))
        assertFalse(home.contains("HomeHeroStage("))
        assertTrue(home.indexOf("HomeSupportEntry(") > home.indexOf("rows.forEach { demo ->"))
        assertTrue(home.indexOf("HomeTeamCard(") > home.indexOf("rows.forEach { demo ->"))
        assertTrue(home.indexOf("BrowseOnlineRow(") > home.indexOf("featuredShelf.forEach"))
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
