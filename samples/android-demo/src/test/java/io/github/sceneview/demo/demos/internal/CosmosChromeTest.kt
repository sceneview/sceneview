package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.demos.initialCosmosStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules behind Cosmos's 2D layer (#4601). */
class CosmosChromeTest {

    @Test
    fun `explicit Starlight and Spacetime tabs open Star once, otherwise Cosmos opens Galaxy`() {
        val galaxy = CosmosStop(CosmosScene.Galaxy)
        for ((tab, expected) in listOf(
            null to galaxy,
            0 to CosmosStop(CosmosScene.Star),
            1 to CosmosStop(CosmosScene.Star, spacetime = true),
            -1 to galaxy,
            2 to galaxy,
        )) {
            DemoSettings.initialTab = tab
            assertEquals("tab=$tab", expected, initialCosmosStop())
            assertEquals("subsequent launch", galaxy, initialCosmosStop())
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
    fun `the checked segment is what is on screen`() {
        assertEquals(CosmosStop(CosmosScene.Star, spacetime = true), CosmosChrome.stopOnScreen(CosmosScene.Star, true))
        assertEquals(CosmosStop(CosmosScene.Star), CosmosChrome.stopOnScreen(CosmosScene.Star, false))
        // Spacetime belongs to the Star scene: a stale flag elsewhere checks the scene.
        assertEquals(CosmosStop(CosmosScene.Flow), CosmosChrome.stopOnScreen(CosmosScene.Flow, true))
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
    fun `the status line follows the voyage, then the scene`() {
        val legend = "Spacetime: every mass bends the fabric"
        assertEquals(
            "A shot",
            CosmosChrome.status(CosmosScene.Star, "A shot", spacetime = true, CosmosFocus.Planet, legend),
        )
        assertEquals(
            legend,
            CosmosChrome.status(CosmosScene.Star, null, spacetime = true, CosmosFocus.System, legend),
        )
        assertEquals(
            CosmosFocus.Planet.caption,
            CosmosChrome.status(CosmosScene.Star, null, spacetime = false, CosmosFocus.Planet, legend),
        )
        // Spacetime belongs to the Star scene: elsewhere the scene speaks for itself.
        assertEquals(
            CosmosScene.Flow.caption,
            CosmosChrome.status(CosmosScene.Flow, null, spacetime = true, CosmosFocus.System, legend),
        )
    }
}
