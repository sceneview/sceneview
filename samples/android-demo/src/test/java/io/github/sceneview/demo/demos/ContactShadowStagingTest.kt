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
    fun shadowLayersAreVerticallySeparatedBelowModelRestClearance() {
        assertTrue(
            "Core crease must render above outer ambient pool",
            CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS > CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS,
        )
        // `contact_shadow.mat` adds +0.005 m in model space; rest clearance must sit at/above it.
        val outerWorldY = CONTACT_SHADOW_OUTER_LIFT_OFFSET_METERS + 0.005f
        val coreWorldY = CONTACT_SHADOW_CORE_LIFT_OFFSET_METERS + 0.005f
        assertTrue("Outer shadow must float cleanly above plinth top", outerWorldY > 0f)
        assertTrue("Core shadow must clear outer shadow", coreWorldY > outerWorldY)
        assertTrue(
            "Model base clearance must sit above core shadow to prevent feet clipping",
            CONTACT_SURFACE_REST_CLEARANCE_METERS >= coreWorldY,
        )
    }

    @Test
    fun dwellBounceRestsOnSurfaceThenLiftsAndSettles() {
        assertEquals(0f, contactStudioLift(0L), 1e-6f)
        assertEquals(0f, contactStudioLift(CONTACT_STUDIO_BOUNCE_PERIOD_NANOS / 4L), 1e-6f)

        val peak = contactStudioLift((CONTACT_STUDIO_BOUNCE_PERIOD_NANOS * 67L) / 100L)
        assertTrue("Apex lift should stay clear of surface: $peak", peak > 0.08f)
        assertTrue("Apex lift must stay within studio limit: $peak", peak <= CONTACT_STUDIO_MAX_LIFT_METERS + 1e-4f)

        assertEquals(0f, contactStudioLift(CONTACT_STUDIO_BOUNCE_PERIOD_NANOS), 1e-6f)
    }

    @Test
    fun coreCreaseFadesOutWithSurfaceGap() {
        assertEquals(1f, contactCoreFactor(0f), 1e-6f)
        val mid = contactCoreFactor(CONTACT_CORE_FADE_DISTANCE_METERS * 0.5f)
        assertTrue("Core crease should weaken rapidly as object lifts: $mid", mid < 0.4f && mid > 0.1f)
        assertEquals(0f, contactCoreFactor(CONTACT_CORE_FADE_DISTANCE_METERS), 1e-6f)
        assertEquals(0f, contactCoreFactor(0.25f), 1e-6f)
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
