package io.github.sceneview.demo.ui.home

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.R
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-440dpi")
class SamplesCatalogueScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `unified list, filters with search and Labs last in dark`() = checkCatalogue(true)

    @Test @Config(qualifiers = "fr-w393dp-h851dp-notnight-440dpi")
    fun `unified list, filters with search and Labs last in French in light`() = checkCatalogue(false)

    private fun checkCatalogue(dark: Boolean) {
        val ids = listOf("cosmos", "ar-placement", "product-page", "ar-measure")
        val working = ids.mapIndexed { index, id ->
            ALL_DEMOS.single { it.id == id }.copy(status = DemoStatus.Working,
                order = index, tags = if (index < 3) setOf("needle") else emptySet())
        }
        val labs = DemoStatus.entries.filter { it != DemoStatus.Working }.mapIndexed { index, status ->
            working[index % working.size].copy(id = "lab-$status", status = status,
                order = 10 + index, tags = emptySet())
        }
        val demos = working + labs
        var filter by mutableStateOf(SamplesFilter.All)
        var query by mutableStateOf("")
        var hintComposed = false
        var opened: String? = null
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                    Surface {
                        HomeScreen(
                            demos = demos, query = query, onQueryChange = { query = it },
                            onDemoClick = { opened = it }, onBrowseOnlineClick = {},
                            filter = filter, onFilterChange = { filter = it },
                            arHint = { hintComposed = true },
                        )
                    }
                }
            }
        }
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        val count = rule.onNodeWithTag(HomeTestTags.COUNT)
        val catalogueCount = resources.getQuantityString(R.plurals.samples_demo_count, demos.size, demos.size)
        val allChip = rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.All))
        val allLabel = resources.getQuantityString(R.plurals.samples_filter_all, demos.size, demos.size)
        count.assertTextEquals(catalogueCount)
        val grid = rule.onNodeWithTag(HomeTestTags.GRID)
        // Validate the lazy item sequence itself: Labs follows every normal group and utility.
        val sections = samplesSections(demos)
        val order = buildList {
            if (sections.featured.isNotEmpty()) {
                add(HomeTestTags.FEATURED_SECTION)
                sections.featured.forEach { add(HomeTestTags.row(it.id)) }
            }
            add(HomeTestTags.ONLINE)
            sections.categories.forEach { (category, rows) ->
                add(HomeTestTags.sectionHeader(category))
                rows.forEach { add(HomeTestTags.row(it.id)) }
            }
            add(HomeTestTags.SUPPORT_ENTRY)
            add(HomeTestTags.LABS)
            sections.labs.forEach { add(HomeTestTags.row(it.id)) }
        }
        order.forEachIndexed { index, tag ->
            grid.performScrollToIndex(index)
            rule.onNodeWithTag(tag).assertIsDisplayed()
        }
        assertEquals(demos.size, order.count { it.startsWith("home-row-") })
        rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).assertIsDisplayed()
        rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.All)).assertIsSelected()
        assertFalse(hintComposed)

        val filterRowBounds = rule.onNodeWithTag(HomeTestTags.FILTERS).getUnclippedBoundsInRoot()
        for (choice in listOf(SamplesFilter.All, SamplesFilter.ThreeD, SamplesFilter.Ar)) {
            val chip = rule.onNodeWithTag(HomeTestTags.filter(choice)).assertIsDisplayed()
            val chipBounds = chip.getUnclippedBoundsInRoot()
            assertTrue("$choice chip fits without scrolling",
                chipBounds.left >= filterRowBounds.left && chipBounds.right <= filterRowBounds.right)
            chip.performClick().assertIsSelected()
            for (text in listOf("", "needle", "needle no-match")) {
                rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).performTextClearance()
                if (text.isNotEmpty()) rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).performTextInput(text)
                rule.waitForIdle()
                val expected = demos.filter { demo ->
                    val matchesText = when (text) {
                        "" -> true
                        "needle" -> "needle" in demo.tags
                        else -> false
                    }
                    matchesText && when (choice) {
                        SamplesFilter.All -> true
                        SamplesFilter.ThreeD -> !demo.isArDemo
                        SamplesFilter.Ar -> demo.isArDemo
                    }
                }
                count.assertTextEquals(when {
                    text.isEmpty() -> catalogueCount
                    expected.isEmpty() -> resources.getString(R.string.samples_no_results)
                    else -> resources.getQuantityString(R.plurals.samples_result_count, expected.size, expected.size)
                })
                allChip.assertTextEquals(allLabel)
                expected.forEach { demo ->
                    grid.performScrollToNode(hasTestTag(HomeTestTags.row(demo.id)))
                    rule.onNodeWithTag(HomeTestTags.row(demo.id)).assertIsDisplayed()
                }
                (demos - expected.toSet()).forEach { demo ->
                    rule.onNodeWithTag(HomeTestTags.row(demo.id)).assertDoesNotExist()
                }
                if (text.isNotEmpty() || choice != SamplesFilter.All) {
                    rule.onNodeWithTag(HomeTestTags.ONLINE).assertDoesNotExist()
                }
            }
        }
        assertTrue(hintComposed)
        rule.runOnIdle { query = "sketchfab"; filter = SamplesFilter.All }
        rule.onNodeWithTag(HomeTestTags.ONLINE).assertIsDisplayed()
        count.assertTextEquals(resources.getString(R.string.samples_no_results))
        for (choice in listOf(SamplesFilter.ThreeD, SamplesFilter.Ar)) {
            rule.runOnIdle { filter = choice }
            rule.onNodeWithTag(HomeTestTags.ONLINE).assertDoesNotExist()
        }
        rule.runOnIdle { query = ""; filter = SamplesFilter.Ar }
        grid.performScrollToNode(hasTestTag(HomeTestTags.row("ar-placement")))
        rule.onNodeWithTag(HomeTestTags.row("ar-placement")).performClick()
        assertEquals("ar-placement", opened)
    }
}
