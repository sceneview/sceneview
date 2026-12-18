package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.DeepLinkRouter
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.R
import io.github.sceneview.demo.demos.initialCosmosStop
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules behind Cosmos's 2D layer (#4601). */
class CosmosChromeTest {

    @After
    fun clearLaunchTab() {
        DemoSettings.initialTab = null
    }

    @Test
    fun `Star waits for its system and only Spacetime also waits for the sheet`() {
        val star = CosmosStop(CosmosScene.Star)
        val spacetime = star.copy(spacetime = true)
        val galaxy = CosmosStop(CosmosScene.Galaxy)
        assertTrue(galaxy.openingReady(galaxy.scene, starReady = false, sheetReady = false))
        assertFalse(star.openingReady(star.scene, starReady = false, sheetReady = false))
        assertFalse(star.openingReady(star.scene, starReady = false, sheetReady = true))
        assertTrue(star.openingReady(star.scene, starReady = true, sheetReady = false))
        assertFalse(spacetime.openingReady(spacetime.scene, starReady = false, sheetReady = true))
        assertFalse(spacetime.openingReady(spacetime.scene, starReady = true, sheetReady = false))
        assertTrue(spacetime.openingReady(spacetime.scene, starReady = true, sheetReady = true))
    }

    @Test
    fun `the sheet waits for the opening frame and every galaxy layer unless Star or Gravity is selected`() {
        val layers = CosmosMeshes.GALAXY_LAYERS
        for (scene in listOf(CosmosScene.Galaxy, CosmosScene.Burst, CosmosScene.Flow)) {
            assertFalse(shouldBuildSheet(scene, openingRendered = false, galaxyLayerCount = layers))
            for (count in 0 until layers) {
                assertFalse(shouldBuildSheet(scene, openingRendered = true, galaxyLayerCount = count))
            }
            assertTrue(shouldBuildSheet(scene, openingRendered = true, galaxyLayerCount = layers))
        }
        assertTrue(shouldBuildSheet(CosmosScene.Star, openingRendered = false, galaxyLayerCount = 0))
        assertTrue(shouldBuildSheet(CosmosScene.Star, openingRendered = true, galaxyLayerCount = 1))
    }

    @Test
    fun `switching to Galaxy before the first frame stops waiting for Star`() {
        val initial = CosmosStop(CosmosScene.Star)
        assertFalse(initial.openingReady(CosmosScene.Star, starReady = false, sheetReady = false))
        assertTrue(initial.openingReady(CosmosScene.Galaxy, starReady = false, sheetReady = false))
    }

    @Test
    fun `explicit Starlight and Spacetime tabs open Star once, otherwise Cosmos opens Galaxy`() {
        val galaxy = CosmosStop(CosmosScene.Galaxy)
        for ((tab, expected) in listOf(
            null to galaxy,
            "starlight" to CosmosStop(CosmosScene.Star),
            "spacetime" to CosmosStop(CosmosScene.Star, spacetime = true),
            "0" to CosmosStop(CosmosScene.Star),
            "1" to CosmosStop(CosmosScene.Star, spacetime = true),
            "-1" to galaxy,
            "2" to galaxy,
        )) {
            val launch = DeepLinkRouter.resolveLaunch("cosmos", "cosmos", tab)
            assertEquals("cosmos", launch.demoId)
            DemoSettings.initialTab = launch.initialTab
            assertEquals("tab=$tab", expected, initialCosmosStop())
            assertNull("tab must be consumed", DemoSettings.initialTab)
            assertEquals("subsequent launch", galaxy, initialCosmosStop())
        }
    }

    @Test
    fun `Pause requires autoplay, animation and motion even during the idle delay`() {
        assertTrue(CosmosChrome.showAutoplayPause(autoplayEnabled = true, animating = true, motionEnabled = true))
        assertFalse(CosmosChrome.showAutoplayPause(autoplayEnabled = false, animating = true, motionEnabled = true))
        assertFalse(CosmosChrome.showAutoplayPause(autoplayEnabled = true, animating = false, motionEnabled = true))
        assertFalse(CosmosChrome.showAutoplayPause(autoplayEnabled = true, animating = true, motionEnabled = false))
    }

    @Test
    fun `time controls follow reduced motion and QA mode with localized explanations`() {
        assertTrue(CosmosChrome.motionAvailable(motionEnabled = true, qaMode = false))
        assertFalse(CosmosChrome.motionAvailable(motionEnabled = false, qaMode = false))
        assertFalse(CosmosChrome.motionAvailable(motionEnabled = true, qaMode = true))
        assertFalse(CosmosChrome.motionAvailable(motionEnabled = false, qaMode = true))

        assertTrue(CosmosChrome.animateChecked(animating = true, motionAvailable = true))
        assertFalse(CosmosChrome.animateChecked(animating = false, motionAvailable = true))
        assertFalse(CosmosChrome.animateChecked(animating = true, motionAvailable = false))
        assertFalse(CosmosChrome.animateChecked(animating = false, motionAvailable = false))

        assertEquals(
            R.string.demo_cosmos_autoplay_pause,
            CosmosChrome.autoplayLabel(autoplayEnabled = true, animating = true, motionAvailable = true),
        )
        assertEquals(
            R.string.demo_cosmos_autoplay_play,
            CosmosChrome.autoplayLabel(autoplayEnabled = false, animating = true, motionAvailable = true),
        )
        assertEquals(
            R.string.demo_cosmos_autoplay_play,
            CosmosChrome.autoplayLabel(autoplayEnabled = true, animating = false, motionAvailable = true),
        )
        assertEquals(
            R.string.demo_cosmos_autoplay_unavailable,
            CosmosChrome.autoplayLabel(autoplayEnabled = true, animating = true, motionAvailable = false),
        )
        assertEquals(
            R.string.demo_cosmos_autoplay_unavailable,
            CosmosChrome.autoplayLabel(autoplayEnabled = false, animating = false, motionAvailable = false),
        )

        for (id in listOf(
            R.string.demo_cosmos_autoplay_unavailable,
            R.string.demo_cosmos_speed_unavailable,
            R.string.demo_cosmos_dock_motion_off,
            R.string.demo_cosmos_motion_off_note,
        )) {
            assertTrue(EnglishDemoStrings.get(id).isNotBlank())
            assertTrue(FrenchDemoStrings.get(id).isNotBlank())
        }
    }

    @Test
    fun `the scene switch offers the four scenes once each, Spacetime after Star`() {
        assertEquals(
            listOf(
                CosmosStop(CosmosScene.Galaxy),
                CosmosStop(CosmosScene.Star),
                CosmosStop(CosmosScene.Star, spacetime = true),
                CosmosStop(CosmosScene.Burst),
                CosmosStop(CosmosScene.Flow),
            ),
            CosmosChrome.switchOrder,
        )
        assertEquals(
            listOf("cosmos_scene_galaxy", "cosmos_scene_star", "cosmos_spacetime", "cosmos_scene_burst", "cosmos_scene_flow"),
            CosmosChrome.switchOrder.map(CosmosChrome::switchTestTag),
        )
    }

    @Test
    fun `the checked segment follows the picked stop immediately`() {
        assertEquals(CosmosStop(CosmosScene.Star, spacetime = true), CosmosChrome.stopPicked(CosmosScene.Star, true))
        assertEquals(CosmosStop(CosmosScene.Star), CosmosChrome.stopPicked(CosmosScene.Star, false))
        // Spacetime belongs to the Star scene: a stale flag elsewhere checks the scene.
        assertEquals(CosmosStop(CosmosScene.Flow), CosmosChrome.stopPicked(CosmosScene.Flow, true))
    }

    @Test
    fun `picking the scene on screen changes nothing`() {
        CosmosScene.entries.forEach { scene ->
            assertFalse(CosmosChrome.pickChangesScene(scene, scene))
            CosmosScene.entries.filter { it != scene }.forEach { other ->
                assertTrue(CosmosChrome.pickChangesScene(other, scene))
            }
        }
    }

    @Test
    fun `all five switch labels follow the locale`() {
        val labels = CosmosChrome.switchOrder.map(CosmosChrome::label)
        assertEquals(
            listOf("Galaxy", "Star", "Gravity", "Burst", "Flow"),
            labels.map { EnglishDemoStrings.get(it) },
        )
        assertEquals(
            listOf("Galaxie", "Étoile", "Gravité", "Choc", "Flux"),
            labels.map { FrenchDemoStrings.get(it) },
        )
    }

    @Test
    fun `manual captions stay in French after a gesture and throughout the Star close-ups`() {
        fun caption(stop: CosmosStop, focus: CosmosFocus = CosmosFocus.System) =
            FrenchDemoStrings.get(requireNotNull(CosmosChrome.caption(stop, stop, null, focus)))

        assertEquals(
            listOf(
                "Une galaxie spirale de 60 000 étoiles",
                "Touchez la planète à anneaux pour vous en approcher",
                "Gravité : chaque masse plie l’espace-temps",
                "Les traces d’une collision de particules",
                "Des courants qui forment des tourbillons",
            ),
            CosmosChrome.switchOrder.map { caption(it) },
        )
        val star = CosmosStop(CosmosScene.Star)
        assertEquals("Une étoile bleue et ses boucles magnétiques", caption(star, CosmosFocus.Star))
        assertEquals("Une planète à anneaux sous une lumière bleue", caption(star, CosmosFocus.Planet))
    }

    @Test
    fun `the status line follows the voyage, then the scene`() {
        val star = CosmosStop(CosmosScene.Star)
        val gravity = star.copy(spacetime = true)
        val flow = CosmosChrome.stopPicked(CosmosScene.Flow, spacetime = true)
        val shot = R.string.ui_skimming_its_rings
        assertEquals(
            shot,
            CosmosChrome.caption(gravity, gravity, shot, CosmosFocus.Planet),
        )
        assertEquals(
            R.string.demo_cosmos_spacetime_legend,
            CosmosChrome.caption(gravity, gravity, null, CosmosFocus.System),
        )
        assertEquals(
            R.string.ui_a_ringed_world_in_blue_starlight,
            CosmosChrome.caption(star, star, null, CosmosFocus.Planet),
        )
        // Spacetime belongs to the Star scene: elsewhere the scene speaks for itself.
        assertEquals(
            R.string.ui_currents_swirling_into_whirlpools,
            CosmosChrome.caption(flow, flow, null, CosmosFocus.System),
        )
    }
}
