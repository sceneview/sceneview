package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.ContactShadowContext
import org.junit.Assert.assertEquals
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
    fun threeShadowLayersAreStrictlyOrderedBelowVesselFootClearance() {
        // `contact_shadow.mat` adds +0.005 m in model space; each layer must clear the one below.
        val outerWorldY = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS + 0.005f
        val midWorldY = CONTACT_SHADOW_MID_LIFT_OFFSET_METERS + 0.005f
        val coreWorldY = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS + 0.005f
        assertTrue("Outer ambient pool must float above floor", outerWorldY > 0f)
        assertTrue("Mid overhang shadow must sit above outer pool", midWorldY > outerWorldY)
        assertTrue("Core foot crease must sit above mid shadow", coreWorldY > midWorldY)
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
    fun coreAndMidShadowFactorsDecayMonotonicallyWithGap() {
        assertEquals(1f, contactCoreFactor(0f), 1e-6f)
        assertEquals(1f, contactMidFactor(0f), 1e-6f)

        val midGap = CONTACT_CORE_FADE_DISTANCE_METERS * 0.5f
        assertTrue("Core crease fades faster than belly overhang", contactCoreFactor(midGap) < contactMidFactor(midGap))
        assertEquals(0f, contactCoreFactor(CONTACT_CORE_FADE_DISTANCE_METERS), 1e-6f)
        assertEquals(0f, contactMidFactor(CONTACT_MID_FADE_DISTANCE_METERS), 1e-6f)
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
