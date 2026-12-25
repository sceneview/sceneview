package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.ui.rootBack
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
        assertTrue(root.contains("HomePage.Catalogue"))
        assertTrue(root.contains("HomeScene("))
        assertTrue(home.contains("ModelViewerDemo(onBack = {}, homeState = state, onSamples = onSamples, homeLifecycle = lifecycle)"))
        assertTrue(root.contains("onSamples = openSamples"))
        assertTrue(root.contains("NavigationBar(modifier = Modifier.testTag(\"root-tabs\"))"))
        assertTrue(root.indexOf("NavigationBar(") < root.indexOf("rootTransition.AnimatedContent"))
        assertFalse(read("MainActivity.kt").contains("ProvideHomeHeroEngine"))
        assertTrue("Samples must cover the same parked scene", root.indexOf("HomeScene(") < root.indexOf("rootTransition.AnimatedContent"))
        assertTrue(home.contains("else Lifecycle.State.CREATED"))
    }

    @Test fun `the cover stays until a textured model reaches the screen`() {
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

    @Test fun `the turntable angle is read inside the scene, so Home does not recompose at rest`() {
        val viewer = read("demos/ModelViewerDemo.kt").substringBefore("private fun MultiModelSection")
        val scene = viewer.substringAfter("onTouchEvent = { event, hit ->").substringBefore("ReleaseRetiredViewerLighting(")
        assertTrue(scene.contains("val yaw = modelYaw.value + frontYaw"))
        // The other read is the snapshotFlow that keeps the angle for the next visit.
        assertEquals(2, Regex("modelYaw\\.value").findAll(viewer).count())
        assertTrue(viewer.contains("snapshotFlow { modelYaw.value to animationProgress }"))
        assertFalse(viewer.contains("rememberHeroYaw("))
    }

    @Test fun `reduced motion and QA mode hold the turntable and the clip`() {
        val viewer = read("demos/ModelViewerDemo.kt")
        assertTrue(viewer.contains("val spinning = spinScene && (motionEnabled || spinAsked)"))
        assertTrue(viewer.contains("val clipPlaying = animationPlaying && (motionEnabled || animationAsked)"))
        assertTrue(viewer.contains("if (!clipPlaying || (homeState != null"))
        assertTrue(viewer.contains("trigger = spinning &&"))
    }

    @Test fun `every former page keeps a category row and a searchable registered demo`() {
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
            val sections = samplesSections(listed)
            assertEquals(ids.toSet(), (sections.featured + sections.categories.flatMap { it.second } + sections.labs).map { it.id }.toSet())
            for (id in LEGACY_FEATURED_DEMO_IDS) {
                assertTrue("former page $id is missing", id in ids)
                assertTrue(listed.single { it.id == id }.tags.isNotEmpty())
            }
        }
        assertFalse(read("ui/home/HomeScreen.kt").contains("HomeFeaturedPager("))
        assertFalse(read("ui/home/HomeScreen.kt").contains("WhatsNewSheet("))
    }

    @Test fun `Back traverses gallery then Samples then Home and ignores a hidden gallery`() {
        val catalogue = io.github.sceneview.demo.ui.HomePage.Catalogue
        val gallery = io.github.sceneview.demo.ui.HomePage.Gallery
        val home = io.github.sceneview.demo.ui.RootTab.Home
        val samples = io.github.sceneview.demo.ui.RootTab.Samples
        val about = io.github.sceneview.demo.ui.RootTab.About
        assertEquals(samples to catalogue, (samples to gallery).rootBack())
        assertEquals(home to catalogue, (samples to catalogue).rootBack())
        assertEquals(home to gallery, (about to gallery).rootBack())
        val root = read("ui/RootScreen.kt")
        assertTrue(root.contains("PredictiveBackHandler(enabled = selectedTab != RootTab.Home)"))
        assertTrue(root.contains("rootState.animateTo(previous)"))
    }

    @Test fun `the home dock keeps its four tools and Settings remains in overflow`() {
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
