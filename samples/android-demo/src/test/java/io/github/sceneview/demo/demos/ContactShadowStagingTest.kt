package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactShadowStagingTest {

    @Test
    fun surfaceModesMapOneToOneToContactShadowContexts() {
        assertEquals(ContactShadowContext.Floor, ContactShadowSurfaceMode.Floor.shadowContext)
        assertEquals(ContactShadowContext.TableTop, ContactShadowSurfaceMode.Table.shadowContext)
        assertEquals(ContactShadowContext.Wall, ContactShadowSurfaceMode.Wall.shadowContext)
    }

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
        assertEquals(0f, contactGravityHopHeight(0f), 1e-6f)

        val apex = contactGravityHopHeight(CONTACT_HOP_FIRST_LANDING_SECONDS * 0.5f)
        assertTrue("First hop apex should clear 12 cm: $apex", apex in 0.12f..0.17f)

        val landing = contactGravityHopHeight(CONTACT_HOP_FIRST_LANDING_SECONDS)
        assertEquals(0f, landing, 1e-4f)

        val reboundApex = contactGravityHopHeight(
            CONTACT_HOP_FIRST_LANDING_SECONDS +
                (CONTACT_HOP_TOTAL_SECONDS - CONTACT_HOP_FIRST_LANDING_SECONDS) * 0.5f,
        )
        assertTrue("Micro-rebound should be smaller than initial hop: $reboundApex", reboundApex > 0.005f && reboundApex < apex * 0.2f)

        assertEquals(0f, contactGravityHopHeight(CONTACT_HOP_TOTAL_SECONDS), 1e-6f)
        assertEquals(0f, contactGravityHopHeight(CONTACT_HOP_TOTAL_SECONDS + 1f), 1e-6f)
    }

    @Test
    fun midAirSecondTapLaunchesSmoothlyFromCurrentHeight() {
        val start = 0.09f
        assertEquals(start, contactGravityHopHeight(0f, startHeightMeters = start), 1e-6f)
        val rising = contactGravityHopHeight(0.05f, startHeightMeters = start)
        assertTrue("Mid-air tap must rise from current height rather than snapping to 0: $rising", rising > start)
        assertEquals(0f, contactGravityHopHeight(contactHopTotalSeconds(start), startHeightMeters = start), 1e-6f)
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
        assertEquals(0f, contactOpeningDropHeight(CONTACT_DROP_TOTAL_SECONDS + 1f), 1e-6f)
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

    @Test
    fun qaPresetsMapDebugStatesDeterministically() {
        assertEquals(ContactShadowQaPreset(ContactShadowSurfaceMode.Table, 0f), contactShadowQaPreset("table"))
        assertEquals(ContactShadowQaPreset(ContactShadowSurfaceMode.Wall, 0f), contactShadowQaPreset("wall"))
        assertEquals(
            ContactShadowQaPreset(ContactShadowSurfaceMode.Floor, CONTACT_MAX_MANUAL_GAP_METERS),
            contactShadowQaPreset("floor_lift"),
        )
        assertEquals(ContactShadowQaPreset(ContactShadowSurfaceMode.Table, 0.10f), contactShadowQaPreset("table_lift"))
        assertEquals(
            ContactShadowQaPreset(ContactShadowSurfaceMode.Wall, CONTACT_MAX_MANUAL_GAP_METERS),
            contactShadowQaPreset("wall_lift"),
        )
        assertNull(contactShadowQaPreset(null))
        assertNull(contactShadowQaPreset("unknown"))
    }
}
