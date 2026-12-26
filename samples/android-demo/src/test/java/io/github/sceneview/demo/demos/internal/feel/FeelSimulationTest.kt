package io.github.sceneview.demo.demos.internal.feel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeelSimulationTest {
    @Test fun fingertipImprintRequiresDwellAndFadesAfterRecovery() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, .3f, -.2f, 1f, 0f, 0L)
        for (now in 0L..500L step 10L) simulation.advance(now)
        assertEquals(0f, simulation.imprintStrength, 0f)
        for (now in 510L..2000L step 10L) simulation.advance(now)
        assertEquals(1f, simulation.imprintStrength, .001f)
        simulation.release(2000L)
        val x = simulation.imprintX; val z = simulation.imprintZ
        for (now in 2010L..2100L step 10L) simulation.advance(now)
        assertEquals(1f, simulation.imprintStrength, .001f)
        var previous = simulation.imprintStrength
        for (now in 2110L..16000L step 10L) {
            simulation.advance(now)
            assertTrue(simulation.imprintStrength <= previous + .00001f)
            assertEquals(x, simulation.imprintX, 0f)
            assertEquals(z, simulation.imprintZ, 0f)
            previous = simulation.imprintStrength
        }
        assertEquals(0f, simulation.imprintStrength, .001f)
        assertTrue(!simulation.needsFrames(FeelMaterial.MemoryFoam, 16000L, false))
    }

    @Test fun oneAndAHalfSecondPressKeepsPrintThroughLipRecoveryAndTwoVisibleSeconds() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, .3f, -.2f, 1f, 0f, 0L)
        for (now in 0L..1500L step 10L) simulation.advance(now)
        simulation.release(1500L)
        for (now in 1510L..3500L step 10L) simulation.advance(now)
        assertEquals(1f, simulation.imprintStrength, .001f)
        for (now in 3510L..3750L step 10L) simulation.advance(now)
        assertEquals(.5f, simulation.imprintStrength, .001f)
        for (now in 3760L..4000L step 10L) simulation.advance(now)
        assertEquals(0f, simulation.imprintStrength, 0f)
    }

    @Test fun movingFingerAndOpeningDoNotStampAWhorl() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, -1f, 0f, 1f, 0f, 0L)
        for (now in 0L..2000L step 10L) {
            simulation.move(-1f + now / 1000f, 0f, 1f, 0f)
            simulation.advance(now)
        }
        simulation.release(2000L)
        assertEquals(0f, simulation.imprintStrength, 0f)
        val opening = FeelSimulation(openingEnabled = true)
        for (now in 0L..10000L step 10L) opening.advance(now)
        assertEquals(0f, opening.imprintStrength, 0f)
    }

    @Test fun dragHasMaterialSpecificLagIndependentOfFrameRateAndFreezesOnRelease() {
        for (kind in FeelMaterial.entries) {
            val positions = listOf(10L, 20L).map { step ->
                val simulation = FeelSimulation()
                simulation.begin(kind, 0f, 0f, 1f, 0f, 0L)
                simulation.advance(0L)
                simulation.move(1f, -.5f, 1f, 0f)
                for (now in step..100L step step) simulation.advance(now)
                val x = simulation.dentX[kind.ordinal]
                assertEquals(-x * .5f, simulation.dentZ[kind.ordinal], .0001f)
                if (kind.rigid) assertEquals(1f, x, 0f)
                else assertTrue("${kind.name}: $x", x in .5f.. .99f)
                simulation.release(100L)
                simulation.advance(116L)
                assertEquals(x, simulation.dentX[kind.ordinal], 0f)
                x
            }
            assertEquals(kind.name, positions[0], positions[1], .00001f)
        }
    }

    @Test fun draggedFoamAndVelvetKeepABoundedTrailWhichSurvivesReleaseAndFades() {
        for (kind in listOf(FeelMaterial.MemoryFoam, FeelMaterial.Velvet)) {
            val simulation = FeelSimulation()
            val i = kind.ordinal
            simulation.begin(kind, -2f, 0f, 1f, 0f, 0L)
            for (now in 0L..2000L step 10L) simulation.advance(now)
            assertTrue(simulation.trails[i].indices.step(4).all { simulation.trails[i][it + 2] == 0f })
            for (now in 2010L..6000L step 10L) {
                val x = -2f + ((now - 2000L) % 2000L) / 500f
                simulation.move(x, 0f, 1f, 0f)
                simulation.advance(now)
            }
            val trail = simulation.trails[i]
            assertEquals(8 * 4, trail.size)
            val strengths = trail.indices.step(4).map { it + 2 }
            assertTrue(strengths.all { trail[it] in 0f..1f })
            assertTrue(strengths.count { trail[it] > 0f } >= 4)
            simulation.release(6000L)
            val peak = strengths.maxOf { trail[it] }
            for (now in 6010L..7000L step 10L) simulation.advance(now)
            assertTrue(strengths.maxOf { trail[it] } in .1f..peak)
            for (now in 7010L..11000L step 10L) simulation.advance(now)
            assertTrue(strengths.all { trail[it] == 0f })
            assertTrue(trail === simulation.trails[i])
        }
    }

    @Test fun reprojectedStationaryFingerDoesNotPaintATrail() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, 0f, 0f, 1f, 0f, 0L)
        for (now in 0L..3000L step 10L) {
            simulation.fingerZ[0] = now / 3000f
            simulation.advance(now)
        }
        assertTrue(simulation.trails[0].indices.step(4).all { simulation.trails[0][it + 2] == 0f })
    }

    @Test fun gelReleaseWaveCapturesTheLaggedContactAndNewPressCancelsIt() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.Gel, -.5f, .2f, 1f, 0f, 0L)
        for (now in 0L..2000L step 10L) simulation.advance(now)
        simulation.move(.5f, .2f, 1f, 0f)
        simulation.advance(2010L)
        simulation.release(2010L)
        assertTrue(simulation.gelReleaseDepth > .3f)
        // The wave spreads from the dent, which stays put behind the finger.
        val released = simulation.dentX[1]
        assertTrue(released < .5f)
        for (now in 2020L..2100L step 10L) simulation.advance(now)
        assertEquals(released, simulation.dentX[1], 0f)
        simulation.release(2100L)
        assertEquals(2010L, simulation.gelReleasedAt)
        simulation.begin(FeelMaterial.Gel, 1f, 0f, 1f, 0f, 2200L)
        assertEquals(Long.MIN_VALUE, simulation.gelReleasedAt)
    }

    @Test fun lightSensorPressureMakesAWideVisibleFoamBowlAndStillRecoversSlowly() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, 0f, 0f, .10f, 0f, 0L)
        simulation.move(0f, 0f, .20f, 0f)
        simulation.move(0f, 0f, .12f, 0f)
        for (now in 0L..2500L step 10) simulation.advance(now)
        val depth = simulation.pads[0].depthMm
        assertTrue("light pressure remains a small physical measurement", depth in 2f..3f)
        val visible = MatterSurfaces.visualDepth(depth, FeelMaterial.MemoryFoam)
        assertTrue("light pressure gives a deep visual bowl", visible > FeelSimulation.PAD_THICKNESS * .35f)
        assertTrue(FeelMaterial.MemoryFoam.radius > 1.2f)
        simulation.release(2500L)
        for (now in 2510L..2630L step 10) simulation.advance(now)
        assertEquals(visible, MatterSurfaces.visualDepth(simulation.pads[0].depthMm, FeelMaterial.MemoryFoam), .0001f)
        for (now in 2640L..3200L step 10) simulation.advance(now)
        assertTrue(MatterSurfaces.visualDepth(simulation.pads[0].depthMm, FeelMaterial.MemoryFoam) > .10f)
        for (now in 3210L..13000L step 10) simulation.advance(now)
        assertTrue(MatterSurfaces.visualDepth(simulation.pads[0].depthMm, FeelMaterial.MemoryFoam) < .003f)
    }

    @Test fun stationaryFingerRampsAndReleaseLetsThePadRecover() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, 0f, 0f, 1f, 0f, 0)
        for (time in 0L..3000L step 16) simulation.advance(time)
        assertTrue(simulation.pads[0].depthMm > 15f)
        simulation.release(3000)
        val tails = (3000L..13000L step 16).mapNotNull { simulation.advance(it) }
        assertEquals(1, tails.size)
        assertEquals(FeelPrimitive.LowTick, tails.single().pulses.single().kind)
        assertTrue(simulation.pads[0].depthMm < 0.001f)
    }

    @Test fun eachGestureReevaluatesSensorsAndPreviousPadStillRecovers() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, 0f, 0f, 0.2f, 0f, 0)
        simulation.move(0f, 0f, 0.4f, 0f)
        simulation.move(0f, 0f, 0.8f, 0f)
        for (time in 0L..3000L step 16) simulation.advance(time)
        val oldDepth = simulation.pads[0].depthMm
        assertTrue("the sensor's 0.8, not the hold ramp's 1: $oldDepth mm", oldDepth < 19.5f)
        simulation.begin(FeelMaterial.Leather, 0f, 0f, 1f, 0f, 3000)
        for (time in 3000L..3160L step 16) simulation.advance(time)
        val leather = simulation.pads[FeelMaterial.Leather.ordinal].depthMm
        assertTrue("a constant sensor ramps from the start of its own press: $leather mm", leather < 1f)
        for (time in 3176L..6000L step 16) simulation.advance(time)
        assertTrue(simulation.pads[0].depthMm < oldDepth)
        assertEquals(FeelMaterial.Leather.stopMm, simulation.pads[FeelMaterial.Leather.ordinal].depthMm, 0.0001f)
    }

    @Test fun foamRetainsItsDentBrieflyBeforeRecovery() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.MemoryFoam, 0f, 0f, 1f, 0f, 0)
        for (time in 0L..2000L step 10) simulation.advance(time)
        val dent = simulation.pads[0].depthMm
        assertTrue(dent > 17f)
        simulation.release(2000)
        for (time in 2010L..2130L step 10) simulation.advance(time)
        assertEquals(dent, simulation.pads[0].depthMm, 0.0001f)
        for (time in 2140L..3000L step 10) simulation.advance(time)
        assertTrue(simulation.pads[0].depthMm in 0.1f..dent)
    }

    @Test fun openingLoadsOnlyFoamThudsOnceAndThenUsesTheSameRecoverySpring() {
        val simulation = FeelSimulation(openingEnabled = true)
        val effects = (0L..900L step 10).mapNotNull { simulation.advance(it) }
        assertEquals(listOf(FeelPrimitive.Thud), effects.map { it.pulses.single().kind })
        assertTrue(simulation.pads[0].depthMm > 12f)
        for (pad in simulation.pads.drop(1)) assertEquals(0f, pad.depthMm, 0f)
        assertTrue(simulation.opening.visible)
        assertEquals(0f, simulation.opening.heightAbovePad, 0f)
        for (time in 910L..2220L step 10) assertNull(simulation.advance(time))
        assertTrue(simulation.opening.finished)
        assertTrue(simulation.pads[0].depthMm > 0f)
        for (time in 2230L..13000L step 10) simulation.advance(time)
        assertTrue(simulation.pads[0].depthMm < 0.001f)
    }

    @Test fun theOpeningFoamRiseReadsAsMovingUntilVisiblyFlatLongBeforeItsLastFrame() {
        val simulation = FeelSimulation(openingEnabled = true)
        var time = 0L
        while (!simulation.opening.finished) { time += 10; simulation.advance(time) }
        val finished = time
        assertTrue(simulation.moving(FeelMaterial.MemoryFoam, time, true))
        while (simulation.moving(FeelMaterial.MemoryFoam, time, true)) { time += 10; simulation.advance(time) }
        // The pre-warm waits for this, not for needsFrames: the spring's last 0.1 mm takes seconds.
        assertTrue(simulation.pads[0].depthMm <= FeelSimulation.STILL_MM)
        assertTrue(simulation.needsFrames(FeelMaterial.MemoryFoam, time, true))
        assertTrue("${time - finished} ms", time - finished in 1_000L..4_000L)
        // Pads nobody touched are still, a rigid tap ripples for RIPPLE_MILLIS.
        assertTrue(!simulation.moving(FeelMaterial.Velvet, time, true))
        simulation.contactMillis[FeelMaterial.Marble.ordinal] = time
        assertTrue(simulation.moving(FeelMaterial.Marble, time + 100L, true))
        assertTrue(!simulation.moving(FeelMaterial.Marble, time + MatterMeshes.RIPPLE_MILLIS, true))
    }

    @Test fun trailFramePredicatesCheckEverySlotAndKeepTheirDistinctThresholds() {
        val simulation = FeelSimulation()
        val material = FeelMaterial.MemoryFoam
        val trail = simulation.trails[material.ordinal]
        assertFalse(simulation.moving(material, 0L, motion = false))
        assertFalse(simulation.needsFrames(material, 0L, motion = false))
        for (slot in 0 until FeelSimulation.TRAIL_POINTS) {
            val strength = slot * 4 + 2
            trail[strength] = FeelSimulation.STILL_TRAIL
            assertFalse(simulation.moving(material, 0L, motion = false))
            assertTrue(simulation.needsFrames(material, 0L, motion = false))
            trail[strength] = FeelSimulation.STILL_TRAIL + .001f
            assertTrue(simulation.moving(material, 0L, motion = false))
            assertTrue(simulation.needsFrames(material, 0L, motion = false))
            trail[strength] = 0f
        }
        assertFalse(simulation.moving(material, 0L, motion = false))
        assertFalse(simulation.needsFrames(material, 0L, motion = false))
    }

    @Test fun touchCancelsTheOpeningAndCannotLeaveAHiddenLoad() {
        val simulation = FeelSimulation(openingEnabled = true)
        for (time in 0L..600L step 10) simulation.advance(time)
        simulation.begin(FeelMaterial.BrushedSteel, 0f, 0f, 1f, 0f, 610)
        assertTrue(simulation.opening.finished)
        assertEquals(0f, simulation.opening.loadKg, 0f)
        val oldDepth = simulation.pads[0].depthMm
        for (time in 610L..1610L step 10) simulation.advance(time)
        assertTrue(simulation.pads[0].depthMm < oldDepth)
        assertEquals(FeelMaterial.BrushedSteel, simulation.active)
    }

    @Test fun gelReleaseHapticsFollowTheSamePadStateAsTheShaderAndSelectionCancelsThem() {
        val simulation = FeelSimulation()
        simulation.begin(FeelMaterial.Gel, 0f, 0f, 1f, 0f, 0)
        for (now in 0L..4000L step 16) simulation.advance(now)
        simulation.release(4000)
        var count = 0
        var old = simulation.pads[FeelMaterial.Gel.ordinal]
        for (now in 4016L..7000L step 16) {
            val effect = simulation.advance(now)
            val state = simulation.pads[FeelMaterial.Gel.ordinal]
            if (effect != null) {
                count++
                assertEquals(FeelPrimitive.LowTick, effect.pulses.single().kind)
                assertTrue(old.velocity < 0f && state.velocity >= 0f)
                assertEquals(.65f * kotlin.math.abs(minOf(old.depthMm, state.depthMm)) / 6.15f,
                    effect.pulses.single().scale, .00001f)
            }
            old = state
        }
        assertEquals(3, count)
        simulation.begin(FeelMaterial.Gel, 0f, 0f, 1f, 0f, 7100)
        for (now in 7100L..11100L step 16) simulation.advance(now)
        simulation.release(11100)
        simulation.select(FeelMaterial.Marble, 11110)
        for (now in 11120L..14500L step 16) assertNull(simulation.advance(now))
    }

    @Test fun realMovesBrushLeatherOnBothAxesButReprojectionDoesNot() {
        for (alongX in listOf(false, true)) {
            val simulation = FeelSimulation()
            simulation.begin(FeelMaterial.Leather, 0f, 0f, 1f, 0f, 0)
            assertEquals(FeelPrimitive.Tick, simulation.advance(0)?.pulses?.single()?.kind)
            var grains = 0
            for (now in 10L..500L step 10) {
                val travel = now / 500f
                simulation.move(if (alongX) travel else 0f, if (alongX) 0f else travel, 1f, 0f)
                simulation.advance(now)?.let { grains++ }
            }
            assertTrue(grains > 0)
            // Reprojecting a stationary finger is not physical travel.
            for (now in 510L..1000L step 10) {
                simulation.fingerX[FeelMaterial.Leather.ordinal] += .005f
                assertNull(simulation.advance(now))
            }
        }
    }
}
