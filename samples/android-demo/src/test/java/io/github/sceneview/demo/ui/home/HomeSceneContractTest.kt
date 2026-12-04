package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.listedDemos
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** JVM guards for the landing route and the native-frame handover, without a GPU. */
class HomeSceneContractTest {
    private val source = File("src/main/java/io/github/sceneview/demo").takeIf { it.isDirectory }
        ?: File("samples/android-demo/src/main/java/io/github/sceneview/demo")
    private fun read(path: String) = File(source, path).readText()

    @Test fun `3D mounts Model Viewer with Samples and keeps the root tabs`() {
        val root = read("ui/RootScreen.kt")
        val home = read("ui/home/HomeScene.kt")
        assertTrue(root.contains("HomePage.Scene"))
        assertTrue(root.contains("HomeScene("))
        assertTrue(home.contains("ModelViewerDemo(onBack = {}, homeState = state, onSamples = onSamples, homeLifecycle = lifecycle)"))
        assertTrue(root.contains("onSamples = { page = HomePage.Samples }"))
        assertTrue(root.contains("NavigationBar(modifier = Modifier.testTag(\"root-tabs\"))"))
        assertTrue(root.indexOf("NavigationBar(") < root.indexOf("rootTransition.AnimatedContent"))
        assertFalse(read("MainActivity.kt").contains("ProvideHomeHeroEngine"))
        assertTrue("Samples must cover the same parked scene", root.indexOf("HomeScene(") < root.indexOf("rootTransition.AnimatedContent"))
        assertTrue(home.contains("else Lifecycle.State.CREATED"))
    }

    @Test fun `the cover waits for a textured model and backend presentation without a timeout`() {
        val viewer = read("demos/ModelViewerDemo.kt")
        val poster = read("ui/home/HomeScene.kt").substringAfter("internal fun HomeScenePoster")
        assertTrue(viewer.contains("rememberFirstFrameState(engine)"))
        assertTrue(viewer.contains("if (firstModelFrame.value && stagePresented) homeStagePresented.value = true"))
        assertTrue(viewer.contains("presented = homeStagePresented.value"))
        assertTrue(viewer.contains("firstFrameRendered = firstModelFrame.takeIf { homeState == null }"))
        assertTrue(poster.contains("R.drawable.home_scene_poster_dark else R.drawable.home_scene_poster_light"))
        assertTrue(poster.contains("ContentScale.Crop"))
        assertTrue(poster.contains("Alignment.Center"))
        assertFalse(poster.contains("delay("))
        assertFalse(poster.contains("timedOut"))
    }

    @Test fun `every former page stays listed once and searchable`() {
        for (xr in listOf(false, true)) {
            val listed = listedDemos(ALL_DEMOS, xrDevice = xr)
            val ids = listed.map { it.id }
            val searchEntries = listed.map {
                HomeSearchEntry(it.id, it.id, "", it.category, it.category, it.tags, it.order)
            }
            listed.forEach { demo ->
                demo.tags.forEach { tag ->
                    assertTrue("${demo.id} is unreachable by its $tag tag",
                        filterDemos(searchEntries, tag).any { it.id == demo.id })
                }
            }
            val top = homeTopSections(FEATURED_IDS)
            val shown = top.featured + top.catalogue(ids, filtered = false)
            assertEquals(ids.associateWith { 1 }, shown.groupingBy { it }.eachCount())
            assertEquals(ids, top.catalogue(ids, filtered = true))
            for (id in LEGACY_FEATURED_DEMO_IDS) {
                assertTrue("former page $id is missing", id in ids)
                assertTrue(listed.single { it.id == id }.tags.isNotEmpty())
            }
        }
        assertFalse(read("ui/home/HomeScreen.kt").contains("HomeFeaturedPager("))
        assertFalse(read("ui/home/HomeScreen.kt").contains("WhatsNewSheet("))
    }

    @Test fun `Back traverses gallery then Samples then the scene root`() {
        assertEquals(io.github.sceneview.demo.ui.HomePage.Samples, io.github.sceneview.demo.ui.HomePage.Gallery.back())
        assertEquals(io.github.sceneview.demo.ui.HomePage.Scene, io.github.sceneview.demo.ui.HomePage.Samples.back())
        assertEquals(io.github.sceneview.demo.ui.HomePage.Scene, io.github.sceneview.demo.ui.HomePage.Scene.back())
        val root = read("ui/RootScreen.kt")
        assertTrue(root.contains("PredictiveBackHandler(enabled = selectedTab == RootTab.Showcase && page != HomePage.Scene)"))
        assertTrue(root.contains("rootState.animateTo(RootTab.Showcase to previous)"))
        assertTrue(read("demos/ModelViewerDemo.kt").contains("homeState == null && modelSwapped"))
    }

    @Test fun `the home dock keeps its three tools and Settings remains in overflow`() {
        val scaffold = read("DemoScaffold.kt")
        val viewer = read("demos/ModelViewerDemo.kt")
        assertTrue(scaffold.contains("controlsItem = if (actionsMenu || onSamples != null) null"))
        assertTrue(scaffold.contains("onSettings = if (onSamples != null)"))
        assertTrue(viewer.contains("stringResource(R.string.home_scene_light)"))
        assertTrue(viewer.contains("stringResource(R.string.scan_result_view_ar)"))
        assertTrue(viewer.contains("chromeToggleOnTap = homeState == null"))
    }

    @Test fun `home telemetry cannot count as a sample visit or consume a pending deep link source`() {
        val home = read("ui/home/HomeScene.kt")
        val telemetry = read("telemetry/SampleTelemetry.kt")
        assertTrue(home.contains("source = OpenSource.HomeScene, countsAsVisit = false"))
        assertTrue(telemetry.contains("if (countsAsVisit) TeamCard.onSampleOpened()"))
        assertTrue(telemetry.contains("if (source == null) Telemetry.nextOpenSource = OpenSource.Other"))
        assertTrue(telemetry.contains("if (countsAsVisit) io.github.sceneview.demo.support.SupportPrompt.onSampleUsed"))
    }
}
