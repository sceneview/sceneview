package io.github.sceneview.demo.ui.home

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.R
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.sponsors.SponsorsFeed
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.ui.RootScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-440dpi")
class SamplesCatalogueScreenTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var back: OnBackPressedDispatcher
    private var arRequested by mutableStateOf(false)

    private fun showRoot(dark: Boolean = true, onDemoClick: (String) -> Unit = {}) {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        if (runCatching { WorkManager.getInstance(context) }.isFailure) {
            WorkManager.initialize(context, Configuration.Builder().build())
        }
        val feed = MutableStateFlow<SponsorsFeed>(SponsorsFeed.Loaded(emptyList()))
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                    back = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                    RootScreen(
                        onDemoClick = onDemoClick, onSponsorsClick = {}, sponsorsFeed = feed,
                        sceneActive = false, arCatalogueRequested = arRequested,
                        onArCatalogueConsumed = { arRequested = false },
                    )
                }
            }
        }
    }

    private fun showSamples(onDemoClick: (String) -> Unit = {}) {
        showRoot(onDemoClick = onDemoClick)
        rule.onNodeWithTag("root-tab-Samples").performClick()
    }

    private fun assertCatalogue(query: String, filter: SamplesFilter) {
        rule.onNodeWithTag("root-tab-Samples").assertIsSelected()
        rule.onNodeWithTag(HomeTestTags.filter(filter)).assertIsSelected()
        val field = rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).fetchSemanticsNode()
        assertEquals(query, field.config[SemanticsProperties.EditableText].text)
    }

    @Test
    // Native graphics also puts the window in touch mode, as a finger does. Out of it, Android hands
    // the cleared focus to the nearest focusable, which can be the field again.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `tapping below Clear dismisses search focus without clearing the query`() {
        showSamples()
        val field = rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD)
        field.performTouchInput { click() }
        field.assertIsFocused()
        field.performTextInput("cosmox")
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        val empty = rule.onNodeWithText(resources.getString(R.string.home_empty_query, "cosmox"))
        empty.assertIsDisplayed()
        field.assertIsFocused()

        rule.onNodeWithTag(HomeTestTags.GRID).performTouchInput { click(center) }

        field.assertIsNotFocused()
        empty.assertIsDisplayed()
        assertCatalogue("cosmox", SamplesFilter.All)
    }

    @Test
    fun `tapping Clear with search focused empties the query`() {
        showSamples()
        val field = rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD)
        field.performTextInput("cosmox")
        val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        field.assertIsFocused()
        rule.onNodeWithText(resources.getString(R.string.home_clear)).performTouchInput { click() }
        assertCatalogue("", SamplesFilter.All)
    }

    @Test
    fun `tapping a result with search focused opens its demo`() {
        var opened: String? = null
        showSamples { opened = it }
        val field = rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD)
        field.performTextInput("cosmos")
        field.assertIsFocused()
        rule.onNodeWithTag(HomeTestTags.row("cosmos")).performTouchInput { click() }
        rule.runOnIdle { assertEquals("cosmos", opened) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `tapping beside a result dismisses search without opening the gallery`() {
        showSamples()
        val field = rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD)
        field.performTextInput("sketchfab")
        val online = rule.onNodeWithTag(HomeTestTags.ONLINE).assertIsDisplayed()
        val grid = rule.onNodeWithTag(HomeTestTags.GRID)
        val rowY = online.fetchSemanticsNode().boundsInRoot.center.y - grid.fetchSemanticsNode().boundsInRoot.top
        field.assertIsFocused()

        grid.performTouchInput { click(Offset(2f, rowY)) }

        field.assertIsNotFocused()
        online.assertIsDisplayed()
        assertCatalogue("sketchfab", SamplesFilter.All)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-notnight-mdpi")
    fun `Samples and About stay opaque over Home in light mode`() = checkHomeTransitions(dark = false)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-night-mdpi")
    fun `Samples and About stay opaque over Home in dark mode`() = checkHomeTransitions(dark = true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "ar-ldrtl-w393dp-h851dp-night-mdpi")
    fun `Samples and About slide from and towards the left in Arabic`() =
        checkHomeTransitions(dark = true, rtl = true)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-night-mdpi")
    fun `predictive Back reveals a stable Home behind opaque Samples and About`() =
        checkHomeTransitions(dark = true, gesture = BackGesture.Commit)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-night-mdpi")
    fun `cancelling predictive Back restores opaque Samples and About over a stable Home`() =
        checkHomeTransitions(dark = true, gesture = BackGesture.Cancel)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "en-rUS-w393dp-h851dp-night-mdpi")
    fun `About interrupts the Samples slide without resizing or fading over Home`() {
        showRoot()
        val homeBounds = rule.onNodeWithTag("home-model-viewer").fetchSemanticsNode().boundsInRoot
        val about = rule.onNodeWithTag("root-tab-About")
        about.performClick()
        val frames = PageFrames("about-whats-new", homeBounds)
        rule.onNodeWithTag("root-tab-Home").performClick().assertIsSelected()

        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("root-tab-Samples").performClick()
        // Let Scaffold measure each frame before interrupting the 200 ms slide at 80 ms.
        repeat(5) {
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
        val grid = rule.onNodeWithTag(HomeTestTags.GRID).assertIsDisplayed().fetchSemanticsNode()
        assertTrue("Samples must still be sliding in", grid.boundsInRoot.left > homeBounds.left)
        about.performClick()
        var sawSlide = false
        repeat(20) { frame ->
            rule.mainClock.advanceTimeByFrame()
            val distance = frames.checkFrame("Interrupted slide at frame $frame")
            if (distance == null || distance > 0) rule.onNodeWithTag("home-demo-rail").assertIsDisplayed()
            if (distance != null && distance > 0) sawSlide = true
        }
        rule.mainClock.autoAdvance = true
        assertTrue("About must slide over Home", sawSlide)
        about.assertIsSelected()
        frames.row.assertIsDisplayed()
        rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()

        // Switching between settled pages must not bring the rail back.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("root-tab-Samples").performClick()
        repeat(24) {
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
        }
        rule.mainClock.autoAdvance = true
    }

    private inner class PageFrames(
        private val rowTag: String,
        private val homeBounds: Rect,
        private val rtl: Boolean = false,
    ) {
        private val hero = rule.onNodeWithTag("home-model-viewer")
        val row = rule.onNodeWithTag(rowTag).assertIsDisplayed()
        private val resting = row.fetchSemanticsNode().boundsInRoot
        // Track the empty gutter on the edge that stays on screen as the row is clipped.
        private val gutter = if (rtl) homeBounds.right.toInt() - 1 - 4 else homeBounds.left.toInt() + 4
        val y = resting.center.y.toInt()
        private val surface = rule.onRoot().captureToImage().asAndroidBitmap().getPixel(gutter, y)

        fun checkFrame(message: String): Int? {
            val bounds = rule.onAllNodesWithTag(rowTag)
                .fetchSemanticsNodes().singleOrNull()?.boundsInRoot
            if (bounds == null || bounds.isEmpty) {
                assertEquals(message, homeBounds, hero.fetchSemanticsNode().boundsInRoot)
                return null
            }
            val dx = (if (rtl) bounds.right - resting.right else bounds.left - resting.left).toInt()
            val distance = if (rtl) -dx else dx
            assertTrue("$message slid the wrong way ($dx)", distance >= 0)
            // The rail can still be resizing Home while the page covers it completely.
            if (distance > 0) {
                assertEquals(message, homeBounds, hero.fetchSemanticsNode().boundsInRoot)
            }
            // Check even at zero displacement: a cross-fade would mix in the poster here.
            val image = rule.onRoot().captureToImage().asAndroidBitmap()
            assertEquals(message, surface, image.getPixel(gutter + dx, y))
            return distance
        }
    }

    private enum class BackGesture { Commit, Cancel }

    private fun checkHomeTransitions(dark: Boolean, rtl: Boolean = false, gesture: BackGesture? = null) {
        showRoot(dark)
        val hero = rule.onNodeWithTag("home-model-viewer")
        val homeBounds = hero.fetchSemanticsNode().boundsInRoot

        fun checkPage(page: String, rowTag: String) {
            val frames = PageFrames(rowTag, homeBounds, rtl)
            for (tab in listOf("Home", page)) {
                rule.mainClock.autoAdvance = false
                val predictive = gesture != null && tab == "Home"
                val cancel = predictive && gesture == BackGesture.Cancel
                if (predictive) {
                    startPredictiveBack(page, homeBounds.width, frames)
                    rule.runOnIdle {
                        if (cancel) back.dispatchOnBackCancelled() else back.onBackPressed()
                    }
                } else {
                    rule.onNodeWithTag("root-tab-$tab").performClick()
                }
                val motion = if (cancel) "cancelled Back on $page" else "$page towards $tab"
                var sawSlide = false
                repeat(20) { frame ->
                    rule.mainClock.advanceTimeByFrame()
                    val distance = frames.checkFrame("$motion at frame $frame")
                    if (cancel) assertNotNull("Cancelled Back lost $page at frame $frame", distance)
                    if (distance != null && distance > 0) sawSlide = true
                }
                rule.mainClock.autoAdvance = true
                if (cancel) {
                    rule.onNodeWithTag("root-tab-$page").assertIsSelected()
                    assertEquals(0, frames.checkFrame("$page after cancelled Back"))
                    rule.onNodeWithTag("home-demo-rail").assertDoesNotExist()
                    rule.onNodeWithTag("home-live-badge").assertDoesNotExist()
                    return
                }
                assertTrue("$page must slide towards $tab", predictive || sawSlide)
                if (tab == "Home") {
                    frames.row.assertDoesNotExist()
                    assertEquals(homeBounds, hero.fetchSemanticsNode().boundsInRoot)
                } else {
                    frames.row.assertIsDisplayed()
                }
            }
        }

        rule.onNodeWithTag("root-tab-Samples").performClick()
        rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).performTextInput("sketchfab")
        checkPage("Samples", HomeTestTags.ONLINE)
        assertCatalogue("sketchfab", SamplesFilter.All)

        rule.onNodeWithTag("root-tab-About").performClick()
        checkPage("About", "about-whats-new")
    }

    private fun startPredictiveBack(page: String, width: Float, frames: PageFrames) {
        fun event(progress: Float) = BackEventCompat(
            width * progress, frames.y.toFloat(), progress, BackEventCompat.EDGE_LEFT,
        )
        rule.runOnIdle { back.dispatchOnBackStarted(event(0f)) }
        var previous = 0
        for (progress in listOf(0.1f, 0.25f, 0.4f)) {
            rule.runOnIdle { back.dispatchOnBackProgressed(event(progress)) }
            var distance: Int? = null
            repeat(4) { frame ->
                rule.mainClock.advanceTimeByFrame()
                distance = frames.checkFrame("$page Back at $progress, frame $frame")
            }
            val moved = checkNotNull(distance) { "$page disappeared at Back progress $progress" }
            assertTrue("$page must move before Back commits at $progress", moved > previous)
            previous = moved
        }
        rule.onNodeWithTag("root-tab-$page").assertIsSelected()
        rule.onNodeWithTag("home-demo-rail").assertIsDisplayed()
        rule.onNodeWithTag("home-live-badge").assertExists()
    }

    @Test fun `Home rail more card resets search and filter while tab switches retain both`() {
        showSamples()
        rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).performTextInput("cosmos")
        rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.Ar)).performClick()
        rule.onNodeWithTag("root-tab-Home").performClick()
        rule.onNodeWithTag("root-tab-Samples").performClick()
        assertCatalogue("cosmos", SamplesFilter.Ar)

        rule.onNodeWithTag("root-tab-Home").performClick()
        rule.onNode(androidx.compose.ui.test.hasScrollToIndexAction())
            .performScrollToNode(hasTestTag("home-rail-more"))
        rule.onNodeWithTag("home-rail-more").performClick()
        assertCatalogue("", SamplesFilter.All)
    }

    @Test fun `AR catalogue request clears the previous search and selects AR`() {
        showSamples()
        rule.onNodeWithTag(HomeTestTags.SEARCH_FIELD).performTextInput("cosmos")
        rule.onNodeWithTag(HomeTestTags.filter(SamplesFilter.ThreeD)).performClick()
        assertCatalogue("cosmos", SamplesFilter.ThreeD)
        rule.onNodeWithTag("root-tab-Home").performClick()
        rule.runOnIdle { arRequested = true }
        assertCatalogue("", SamplesFilter.Ar)
    }

    @Test fun `unified list, filters with search and Labs last in dark`() = checkCatalogue(true)

    @Test @Config(qualifiers = "fr-w393dp-h851dp-notnight-440dpi")
    fun `unified list, filters with search and Labs last in French in light`() = checkCatalogue(false)

    private fun checkCatalogue(dark: Boolean) {
        val ids = listOf("cosmos", "ar-placement", "product-page", "ar-measure")
        val working = ids.mapIndexed { index, id ->
            ALL_DEMOS.single { it.id == id }.copy(
                status = DemoStatus.Working,
                order = index,
                tags = buildSet {
                    if (index < 3) add("needle")
                    if (id == "cosmos") add("meshy")
                },
            )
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
        var settled: Pair<String, Int>? = null
        rule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                SceneViewDemoTheme(darkTheme = dark, dynamicColor = false) {
                    Surface {
                        HomeScreen(
                            demos = demos, query = query, onQueryChange = { query = it },
                            onDemoClick = { opened = it }, onBrowseOnlineClick = {},
                            onSearchSettled = { term, size -> settled = term to size },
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
                    text.isEmpty() -> resources.getQuantityString(R.plurals.samples_demo_count, expected.size, expected.size)
                    expected.isEmpty() -> resources.getString(R.string.samples_no_results)
                    else -> resources.getQuantityString(R.plurals.samples_result_count, expected.size, expected.size)
                })
                if (text.isEmpty()) {
                    val hint = resources.getQuantityString(R.plurals.samples_search_placeholder, expected.size, expected.size)
                    rule.onNodeWithText(hint, useUnmergedTree = true).assertIsDisplayed()
                }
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
        val emptyMessage = rule.onNodeWithText(resources.getString(R.string.home_empty_query, "sketchfab"))
        rule.onNodeWithTag(HomeTestTags.ONLINE).assertIsDisplayed()
        count.assertTextEquals(resources.getQuantityString(R.plurals.samples_result_count, 1, 1))
        emptyMessage.assertDoesNotExist()
        allChip.assertTextEquals(allLabel)
        for (choice in listOf(SamplesFilter.ThreeD, SamplesFilter.Ar)) {
            rule.runOnIdle { filter = choice }
            rule.onNodeWithTag(HomeTestTags.ONLINE).assertDoesNotExist()
            count.assertTextEquals(resources.getString(R.string.samples_no_results))
            emptyMessage.assertIsDisplayed()
        }
        rule.runOnIdle { query = "meshy"; filter = SamplesFilter.All }
        rule.onNodeWithTag(HomeTestTags.ONLINE).assertIsDisplayed()
        count.assertTextEquals(resources.getQuantityString(R.plurals.samples_result_count, 2, 2))
        allChip.assertTextEquals(allLabel)
        rule.onNodeWithTag(HomeTestTags.row("cosmos")).performClick()
        assertEquals("meshy" to 2, settled)

        rule.runOnIdle { query = ""; filter = SamplesFilter.Ar }
        grid.performScrollToNode(hasTestTag(HomeTestTags.row("ar-placement")))
        rule.onNodeWithTag(HomeTestTags.row("ar-placement")).performClick()
        assertEquals("ar-placement", opened)
    }
}
