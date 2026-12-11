package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** No Android or Filament calls: schedule, camera table, captions and metre-scale maths. */
class MeshyVoyageTest {
    @Test
    fun `acts meet at 12 and 16 seconds and the end card lasts three seconds`() {
        assertEquals(MeshyVoyage.Act.Orbit, MeshyVoyage.act(0f))
        assertEquals(MeshyVoyage.Act.Orbit, MeshyVoyage.act(11.999f))
        assertEquals(MeshyVoyage.Act.Warp, MeshyVoyage.act(12f))
        assertEquals(MeshyVoyage.Act.Warp, MeshyVoyage.act(15.999f))
        assertEquals(MeshyVoyage.Act.Floor, MeshyVoyage.act(16f))
        assertEquals(MeshyVoyage.Act.Floor, MeshyVoyage.act(35f))
        assertFalse(MeshyVoyage.showCard(31.999f))
        assertTrue(MeshyVoyage.showCard(32f))
        assertTrue(MeshyVoyage.showCard(35f))
        assertEquals(3f, MeshyVoyage.END - MeshyVoyage.CARD_START, 0f)
    }

    @Test
    fun `captions lead their keys and reality caption starts at the cut`() {
        assertEquals("Generated with Meshy API", MeshyVoyage.caption(0f))
        assertEquals("Generated with Meshy API", MeshyVoyage.caption(4.999f))
        assertEquals("Lit & bloomed in SceneView", MeshyVoyage.caption(5f))
        assertEquals("Lit & bloomed in SceneView", MeshyVoyage.caption(10.999f))
        assertEquals("Jumping into your room…", MeshyVoyage.caption(11f))
        assertEquals("Jumping into your room…", MeshyVoyage.caption(15.999f))
        assertEquals("Real scale · 60 fps on Android", MeshyVoyage.caption(16f))
    }

    @Test
    fun `table has two macro glides and a wide rover orbit covering act one`() {
        val shots = MeshyVoyage.shots
        assertEquals(3, shots.size)
        assertEquals(MeshyVoyage.ORBIT_END, shots.sumOf { it.seconds.toDouble() }.toFloat(), 0f)
        for (shot in shots.take(2)) {
            assertEquals(28f, shot.keys.first().focal, 0f)
            assertEquals(46f, shot.keys.last().focal, 0f)
            assertTrue(shot.keys.all { kotlin.math.abs(it.roll) <= 4f })
            assertTrue(shot.keys.all { it.anchor == VoyageAnchor.World })
        }
        assertTrue(shots.last().keys.first().eye[0] > 0f)
        assertTrue(shots.last().keys.last().eye[0] < 0f)
        assertEquals(0, MeshyVoyage.shotIndex(-1f))
        assertEquals(1, MeshyVoyage.shotIndex(4f))
        assertEquals(2, MeshyVoyage.shotIndex(12f))
    }

    @Test
    fun `existing Cosmos evaluator produces finite camera poses across portrait aspects`() {
        val camera = CosmosVoyageCamera()
        for (aspect in listOf(0.40f, 9f / 16f, 1f, 16f / 9f)) {
            for (shot in MeshyVoyage.shots) {
                for (frame in 0..240) {
                    camera.evaluate(shot, frame / 60f, frame / 60f, aspect, false)
                    assertTrue(camera.pose.all { it.isFinite() })
                    assertTrue(camera.focal.isFinite() && camera.focal > 0f)
                }
            }
        }
    }

    @Test
    fun `Cosmos warp widens the lens raises streaks and ends in black`() {
        val camera = CosmosVoyageCamera()
        val pose = floatArrayOf(0f, 0.4f, 2f, 0f, 0f, 0f, 0f, 1f, 0f)
        camera.warpAway(pose, 32f, 0f)
        assertEquals(32f, camera.focal, 0f)
        assertEquals(0f, camera.streaks, 0f)
        assertEquals(1f, camera.fade, 0f)
        camera.warpAway(pose, 32f, 1f)
        assertEquals(16f, camera.focal, 0f)
        assertEquals(1f, camera.streaks, 0f)
        assertEquals(0f, camera.fade, 0f)
    }

    @Test
    fun `landing finishes before three seconds of walking then a full wave and idle`() {
        val landing = 1.8f
        val wave = 2.4f
        assertEquals("Swim_Idle", MeshyVoyage.animation(-1f, landing, wave))
        assertEquals("Jumping_Down", MeshyVoyage.animation(0f, landing, wave))
        assertEquals("Casual_Walk", MeshyVoyage.animation(landing, landing, wave))
        assertEquals("Big_Wave_Hello", MeshyVoyage.animation(landing + 3f, landing, wave))
        assertEquals("Idle", MeshyVoyage.animation(landing + 3f + wave, landing, wave))
        assertEquals(0f, MeshyVoyage.animationTime(0f, landing, wave), 0f)
        assertEquals(0f, MeshyVoyage.animationTime(landing, landing, wave), 0.00001f)
        assertEquals(1f, MeshyVoyage.animationTime(landing + 1f, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.animationTime(landing + 3f, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.animationTime(landing + 3f + wave, landing, wave), 0.00001f)
        assertEquals(0f, MeshyVoyage.walkDistance(-10f, landing), 0f)
        assertEquals(0f, MeshyVoyage.walkDistance(landing, landing), 0f)
        assertEquals(0.125f, MeshyVoyage.walkDistance(landing + 1.5f, landing), 0.00001f)
        assertEquals(0.25f, MeshyVoyage.walkDistance(landing + 3f, landing), 0.00001f)
        assertEquals(0.25f, MeshyVoyage.walkDistance(100f, landing), 0f)
        assertFalse(MeshyVoyage.beaconDue(landing + 3f + wave + 3.99f, landing, wave))
        assertTrue(MeshyVoyage.beaconDue(landing + 3f + wave + 4f, landing, wave))
    }

    @Test
    fun `height scale preserves 25 cm hero and reduces 30 cm beacon to 20 cm`() {
        assertEquals(1f, MeshyVoyage.heightScale(0.25f, 0.25f), 0f)
        val scale = MeshyVoyage.heightScale(0.20f, 0.30f)
        assertEquals(0.20f, 0.30f * scale, 0.00001f)
        assertTrue(kotlin.math.abs(MeshyVoyage.drift(3f)) <= 0.012f)
    }

    @Test
    fun `invalid model bounds cannot create infinite or inverted parent scales`() {
        for (height in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertTrue(runCatching { MeshyVoyage.heightScale(0.25f, height) }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(runCatching { MeshyVoyage.heightScale(height, 0.25f) }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test
    fun `release clip durations leave the beacon on screen before the closing card`() {
        // Read from the guide-media-2026-12 GLB's animation sampler input bounds.
        val landing = 3.2666667f
        val wave = 5.3333333f
        val beaconAt = MeshyVoyage.AR_START + landing + MeshyVoyage.WALK_SECONDS + wave + MeshyVoyage.BEACON_DELAY
        assertEquals(31.6f, beaconAt, 0.0001f)
        assertTrue(beaconAt < MeshyVoyage.CARD_START)
        assertEquals(listOf("Swim_Idle", "Jumping_Down", "Casual_Walk", "Big_Wave_Hello", "Idle"), MeshyVoyage.animationNames)
    }
}
