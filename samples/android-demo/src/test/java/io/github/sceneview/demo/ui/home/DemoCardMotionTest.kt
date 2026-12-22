package io.github.sceneview.demo.ui.home

import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.isArDemo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-JVM regression tests for #5759 card animation gating, overscan safety, and Face effects AR spotlight. */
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
                    isInspectionMode = false,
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
            assertFalse(
                "must stay static in inspection mode",
                shouldAnimateDemoCard(
                    demoId = id,
                    motionEnabled = true,
                    isVisible = true,
                    isScrolling = false,
                    isLifecycleResumed = true,
                    isQaMode = false,
                    isInspectionMode = true,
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
    fun `animated card transforms never reveal the card background at any phase or aspect`() {
        val geometries = listOf(
            // (widthDp, heightDp, density) covering Fused rows, compact tiles, 5:4 cards, and 2:1 banners.
            Triple(180f, 116f, 2.75f),
            Triple(140f, 116f, 3.0f),
            Triple(116f, 116f, 2.0f),
            Triple(360f, 180f, 2.75f),
            Triple(320f, 256f, 2.0f),
        )
        val corners = listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)

        for (kind in DemoCardMotionKind.entries) {
            for ((wDp, hDp, density) in geometries) {
                val widthPx = wDp * density
                val heightPx = hDp * density
                val halfW = widthPx * 0.5f
                val halfH = heightPx * 0.5f

                for (step in 0..64) {
                    val phase = step / 64f
                    val t = evaluateDemoCardTransform(kind, phase, widthPx, heightPx, density)
                    val rad = -t.rotationZ * (PI / 180.0)
                    val c = cos(rad).toFloat()
                    val s = sin(rad).toFloat()

                    // Invert scale -> rotate -> translate on each viewport corner; the pre-image
                    // must stay inside [-halfW, halfW] x [-halfH, halfH] so no edge ever shows.
                    for ((sx, sy) in corners) {
                        val vx = sx * halfW - t.translationX
                        val vy = sy * halfH - t.translationY
                        val srcX = (vx * c - vy * s) / t.scale
                        val srcY = (vx * s + vy * c) / t.scale
                        assertTrue(
                            "$kind revealed horizontal background at phase=$phase (${wDp}x${hDp}dp): |srcX|=${abs(srcX)} > $halfW",
                            abs(srcX) <= halfW,
                        )
                        assertTrue(
                            "$kind revealed vertical background at phase=$phase (${wDp}x${hDp}dp): |srcY|=${abs(srcY)} > $halfH",
                            abs(srcY) <= halfH,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `animated card transforms are loop-continuous and rest at zero offset`() {
        for (kind in DemoCardMotionKind.entries) {
            val start = evaluateDemoCardTransform(kind, phase = 0f, widthPx = 495f, heightPx = 319f, density = 2.75f)
            val end = evaluateDemoCardTransform(kind, phase = 1f, widthPx = 495f, heightPx = 319f, density = 2.75f)
            assertEquals(0f, start.translationX, 1e-4f)
            assertEquals(0f, start.translationY, 1e-4f)
            assertEquals(0f, start.rotationZ, 1e-4f)
            assertEquals(start.scale, end.scale, 1e-4f)
            assertEquals(start.translationX, end.translationX, 1e-4f)
            assertEquals(start.translationY, end.translationY, 1e-4f)
            assertEquals(start.rotationZ, end.rotationZ, 1e-4f)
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
