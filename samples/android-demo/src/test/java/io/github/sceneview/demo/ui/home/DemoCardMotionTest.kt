package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.isArDemo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM regression tests for #5759 card animation gating and Face effects AR spotlight. */
class DemoCardMotionTest {

    @Test
    fun `at most three curated demos animate in the catalogue`() {
        assertTrue("catalogue motion must stay capped at 3 cards", ANIMATED_CARD_MOTIONS.size <= 3)
        assertEquals(
            setOf("camera-path", "cosmos", "animation-physics"),
            ANIMATED_CARD_MOTIONS.keys,
        )
        val registeredIds = ALL_DEMOS.map { it.id }.toSet()
        assertTrue(ANIMATED_CARD_MOTIONS.keys.all { it in registeredIds })
    }

    @Test
    fun `card motion runs only when curated, visible, idle, resumed, and animations are enabled`() {
        for (id in ANIMATED_CARD_MOTIONS.keys) {
            assertTrue(
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = true,
                    isScrolling = false,
                    isLifecycleResumed = true,
                    isQaMode = false,
                ),
            )
            assertFalse(
                "must pause during scrolling",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = true,
                    isScrolling = true,
                    isLifecycleResumed = true,
                    isQaMode = false,
                ),
            )
            assertFalse(
                "must pause when off-screen",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = false,
                    isScrolling = false,
                    isLifecycleResumed = true,
                    isQaMode = false,
                ),
            )
            assertFalse(
                "must pause when lifecycle is not resumed",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = true,
                    isScrolling = false,
                    isLifecycleResumed = false,
                    isQaMode = false,
                ),
            )
            assertFalse(
                "must stay static when system animations are disabled",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = false,
                    isVisible = true,
                    isScrolling = false,
                    isLifecycleResumed = true,
                    isQaMode = false,
                ),
            )
            assertFalse(
                "must stay static in QA mode",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = true,
                    isScrolling = false,
                    isLifecycleResumed = true,
                    isQaMode = true,
                ),
            )
        }

        // Every other demo stays strictly static.
        for (id in listOf("model-viewer", "ar-face", "matter", "materials", "custom-geometry")) {
            assertFalse(
                "$id must never animate",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = true,
                    isScrolling = false,
                    isLifecycleResumed = true,
                    isQaMode = false,
                ),
            )
        }
    }

    @Test
    fun `camera path spline points stay inside the media bounds`() {
        val width = 400f
        val height = 320f
        for (step in 0..20) {
            val point = cameraPathRibbonPoint(width, height, step / 20f)
            assertTrue("x out of bounds at step $step: ${point.x}", point.x in 0f..width)
            assertTrue("y out of bounds at step $step: ${point.y}", point.y in 0f..height)
        }
    }

    @Test
    fun `face effects leads the AR featured catalogue`() {
        assertEquals("ar-face", AR_SPOTLIGHT_DEMO_ID)
        assertEquals(AR_SPOTLIGHT_DEMO_ID, FEATURED_IDS.first())
        val arFeatured = samplesSections(ALL_DEMOS.filter { it.isArDemo }).featured
        assertEquals("ar-face", arFeatured.first().id)
    }
}
