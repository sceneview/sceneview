package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A floor plan's volumes and totals (#4540). */
class PlanAreasTest {

    private fun measured(value: Float, spread: Float) = SurveyFigure(value, spread)

    // ── Volume ──────────────────────────────────────────────────────────────

    @Test
    fun `a room's volume is its floor area times its ceiling height`() {
        val volume = PlanAreas.volume(measured(14.4f, 0.4f), measured(2.6f, 0.05f))

        assertNotNull(volume)
        assertEquals(37.44f, volume!!.value, 1e-4f)
        // First order: the area's scatter over the height, the height's over the area.
        assertEquals(14.4f * 0.05f + 2.6f * 0.4f, volume.plusMinus, 1e-4f)
        assertFalse(volume.estimate)
        assertEquals("37.4 m³ ± 1.8", SurveyReport.volume(volume))
    }

    @Test
    fun `no volume without both an area and a height, and an estimate makes one`() {
        assertNull(PlanAreas.volume(null, measured(2.6f, 0.05f)))
        assertNull(PlanAreas.volume(measured(14.4f, 0.4f), null))

        val rough = PlanAreas.volume(SurveyFigure.of(14.4f, 0.4f, estimate = true), measured(2.6f, 0.05f))!!
        assertTrue(rough.estimate)
        assertEquals(0f, rough.plusMinus, 0f)
        assertEquals("≈ 37.4 m³", SurveyReport.volume(rough))
    }

    // ── Rooms and totals ────────────────────────────────────────────────────

    @Test
    fun `a plan of several rooms adds their areas and their volumes`() {
        val kitchen = RoomAreas("Kitchen", measured(12f, 0.3f), measured(30f, 1f))
        val living = RoomAreas("Living room", measured(20f, 0.4f), measured(50f, 1.5f))
        val hall = RoomAreas("Hall", measured(4.5f, 0.1f), measured(11.25f, 0.3f))

        val plan = PlanAreas.of(listOf(kitchen, living, hall))

        assertEquals(3, plan.rooms.size)
        assertEquals(36.5f, plan.area!!.value, 1e-4f)
        assertEquals(0.8f, plan.area!!.plusMinus, 1e-4f)
        assertEquals(91.25f, plan.volume!!.value, 1e-4f)
        assertEquals(2.8f, plan.volume!!.plusMinus, 1e-4f)
        assertFalse(plan.area!!.estimate)
    }

    @Test
    fun `one unmeasured room leaves the plan without a total`() {
        val plan = PlanAreas.of(
            listOf(
                RoomAreas("Kitchen", measured(12f, 0.3f), null),
                RoomAreas("Cellar", null, null),
            ),
        )

        assertNull(plan.area)
        assertNull(plan.volume)
        assertNull(PlanAreas.of(emptyList()).area)
    }

    @Test
    fun `one estimated room makes the total an estimate`() {
        val plan = PlanAreas.of(
            listOf(
                RoomAreas("Kitchen", measured(12f, 0.3f), measured(30f, 1f)),
                RoomAreas("Attic", SurveyFigure.of(9f, 0.2f, estimate = true), SurveyFigure.of(18f, 0.5f, true)),
            ),
        )

        assertTrue(plan.area!!.estimate)
        assertEquals(0f, plan.area!!.plusMinus, 0f)
        assertEquals(21f, plan.area!!.value, 1e-4f)
    }

    @Test
    fun `the room rows give each room and the total, the same marks as the survey`() {
        val wording = RoomPlanLayoutTest.WORDING
        val plan = PlanAreas.of(
            listOf(
                RoomAreas("Room 1", measured(14.4f, 0.4f), measured(37.44f, 1.76f)),
                RoomAreas("Room 2", null, null),
            ),
        )

        val rows = SurveyReport.roomRows(plan, wording)

        assertEquals(listOf("Room 1", "Room 2", "Total"), rows.map { it.label })
        assertEquals("14.4 m² ± 0.4 · 37.4 m³ ± 1.8", rows[0].value)
        assertEquals("not measured · not measured", rows[1].value)
        assertTrue(rows[1].muted)
        assertTrue(rows[2].muted)
    }
}
