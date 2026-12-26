package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowStagingTest {

    @Test
    fun twoShadowLayersAreStrictlyOrderedBelowVesselFootClearance() {
        // `contact_shadow.mat` adds +0.005 m in model space; each layer must clear the one below.
        val outerWorldY = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS + 0.005f
        val coreWorldY = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS + 0.005f
        assertTrue("Outer ambient pool must float above floor", outerWorldY > 0f)
        assertTrue("Core foot crease must sit above outer pool", coreWorldY > outerWorldY)
        assertTrue(
            "Vessel base clearance must sit above core crease to avoid clipping",
            CONTACT_SURFACE_REST_CLEARANCE_METERS >= coreWorldY,
        )
    }

    @Test
    fun dwellBounceRestsOnSurfaceThenLiftsAndSettles() {
        assertEquals(0f, contactStudioLift(0L), 1e-6f)
        assertEquals(0f, contactStudioLift(CONTACT_STUDIO_BOUNCE_PERIOD_NANOS / 4L), 1e-6f)

        val peak = contactStudioLift((CONTACT_STUDIO_BOUNCE_PERIOD_NANOS * 67L) / 100L)
        assertTrue("Apex lift should be prominent: $peak", peak > 0.10f)
        assertTrue("Apex lift stays within studio limit: $peak", peak <= CONTACT_STUDIO_MAX_LIFT_METERS + 1e-4f)

        assertEquals(0f, contactStudioLift(CONTACT_STUDIO_BOUNCE_PERIOD_NANOS), 1e-6f)
    }

    @Test
    fun tapGravityHopReachesApexBouncesOnceAndSettles() {
        val firstLanding = contactHopFirstLandingSeconds(0f)
        val total = contactHopTotalSeconds(0f)
        assertEquals(0f, contactGravityHopHeight(0f), 1e-6f)

        val apex = contactGravityHopHeight(firstLanding * 0.5f)
        assertTrue("First hop apex should clear 12 cm: $apex", apex in 0.12f..0.17f)
        assertEquals(0f, contactGravityHopHeight(firstLanding), 1e-4f)

        val reboundApex = contactGravityHopHeight(firstLanding + (total - firstLanding) * 0.5f)
        assertTrue("Micro-rebound should be smaller than initial hop: $reboundApex", reboundApex > 0.005f && reboundApex < apex * 0.2f)
        assertEquals(0f, contactGravityHopHeight(total), 1e-6f)
        assertEquals(0f, contactGravityHopHeight(total + 1f), 1e-6f)
    }

    @Test
    fun rapidMidAirTapsAndMaxLiftTapNeverExceedManualLiftCeiling() {
        // Simulate tapping rapidly every 0.20 s from various starting heights up to max Lift.
        for (start in listOf(0.05f, 0.10f, 0.15f, CONTACT_MAX_MANUAL_GAP_METERS)) {
            assertEquals(start, contactGravityHopHeight(0f, startHeightMeters = start), 1e-6f)
            val total = contactHopTotalSeconds(start)
            for (i in 0..40) {
                val h = contactGravityHopHeight(total * i / 40f, startHeightMeters = start)
                assertTrue(
                    "Hop from $start exceeded ceiling at step $i: $h",
                    h in 0f..(CONTACT_MAX_MANUAL_GAP_METERS + 1e-4f),
                )
            }
            assertEquals(0f, contactGravityHopHeight(total, startHeightMeters = start), 1e-6f)
        }
        // At max Lift (18 cm), tapping launches straight into a drop rather than rising past 18 cm.
        assertEquals(0f, contactHopLaunchVelocity(CONTACT_MAX_MANUAL_GAP_METERS), 1e-6f)
    }

    @Test
    fun openingDropStartsElevatedLandsReboundsAndSettles() {
        assertEquals(CONTACT_OPENING_DROP_METERS, contactOpeningDropHeight(0f), 1e-6f)
        assertEquals(0f, contactOpeningDropHeight(CONTACT_DROP_FIRST_LANDING_SECONDS), 1e-4f)
        val reboundMid = contactOpeningDropHeight(
            CONTACT_DROP_FIRST_LANDING_SECONDS +
                (CONTACT_DROP_TOTAL_SECONDS - CONTACT_DROP_FIRST_LANDING_SECONDS) * 0.5f,
        )
        assertTrue("Opening drop should have a subtle rebound: $reboundMid", reboundMid in 0.008f..0.025f)
        assertEquals(0f, contactOpeningDropHeight(CONTACT_DROP_TOTAL_SECONDS), 1e-6f)
    }

    @Test
    fun coreShadowFactorDecaysMonotonicallyWithGap() {
        assertEquals(1f, contactCoreFactor(0f), 1e-6f)
        val midGap = CONTACT_CORE_FADE_DISTANCE_METERS * 0.5f
        assertTrue("Core crease decays midway: ${contactCoreFactor(midGap)}", contactCoreFactor(midGap) in 0.1f..0.5f)
        assertEquals(0f, contactCoreFactor(CONTACT_CORE_FADE_DISTANCE_METERS), 1e-6f)
    }

    @Test
    fun wallGroundingAlignsBackFaceToZeroZ() {
        val grounding = contactWallGrounding(
            center = Position(0f, 0f, 0.025f),
            halfExtent = Size(0.16f, 0.16f, 0.025f),
            sizeMeters = CONTACT_CLOCK_SIZE_METERS,
        )
        assertEquals(0f, grounding.offset.z, 1e-5f)
    }
}
