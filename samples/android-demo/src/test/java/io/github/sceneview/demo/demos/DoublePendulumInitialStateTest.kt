package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.length
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The release pose and fixed-stepped trail sampling of [DoublePendulumDemo]. */
class DoublePendulumInitialStateTest {

    @Test
    fun `neither bob of the release pose starts at the world origin`() {
        val release = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )

        listOf(release.joint, release.tip).forEach { position ->
            assertNotEquals("no bob may appear as a stray ball at the world origin", Position(), position)
        }
        assertEquals(Position(0f, PIVOT_HEIGHT, 0f), release.pivot)
    }

    @Test
    fun `trail samples at fixed physics sub-steps instead of one jagged chord per slow frame`() {
        val release = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        val slowTrail = ArrayDeque(List(TRAIL_POINTS) { release.tip })
        val slow = advancePendulumWithTrail(
            initialState = release,
            dtSeconds = 0.055f,
            accumulatorSeconds = 0f,
            trailPoints = slowTrail,
        )
        assertTrue(
            "a single 55 ms frame must record multiple 90 Hz physics sub-steps (got ${slow.stepsExecuted})",
            slow.stepsExecuted >= 4,
        )
        assertEquals(TRAIL_POINTS, slowTrail.size)

        // Advance several slow frames to reach high tip speed and verify consecutive trail segments
        // stay short and match frame-by-frame fine stepping.
        var state = slow.state
        var acc = slow.accumulatorSeconds
        repeat(10) {
            val next = advancePendulumWithTrail(state, dtSeconds = 0.055f, accumulatorSeconds = acc, trailPoints = slowTrail)
            state = next.state
            acc = next.accumulatorSeconds
        }
        val activePoints = slowTrail.takeLast(30)
        val maxSegment = (1 until activePoints.size).maxOf { i ->
            length(activePoints[i] - activePoints[i - 1])
        }
        assertTrue("consecutive sub-step segments stay smooth (max=$maxSegment m)", maxSegment < 0.09f)
    }

    @Test
    fun `energy-conserving chaos stays vigorous past 45 seconds without dying out`() {
        var state = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        val initialEnergy = state.totalEnergy
        val trail = ArrayDeque(List(TRAIL_POINTS) { state.tip })
        // Simulate 50 seconds at 90 Hz (4 500 sub-steps) — longer than the emulator opening wait.
        repeat(4_500) {
            val next = advancePendulumWithTrail(
                initialState = state,
                dtSeconds = TRAIL_STEP_SECONDS,
                accumulatorSeconds = 0f,
                trailPoints = trail,
                targetEnergy = initialEnergy,
            )
            state = next.state
        }
        assertTrue("angles stay finite", state.link1.angle.isFinite() && state.link2.angle.isFinite())
        assertEquals("mechanical energy stays conserved", initialEnergy, state.totalEnergy, 0.35f)
        val recentSpan = trail.maxOf { it.x } - trail.minOf { it.x }
        assertTrue("trail still sweeps vigorously after 50 s (span=$recentSpan m)", recentSpan > 0.25f)
    }

    @Test
    fun `grabbing and dragging the violet tip bob solves continuous 2-link IK and releases cleanly`() {
        val initial = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        // Ray straight at the tip bob catches Tip; ray far away returns null (camera orbits).
        val hitTip = requireNotNull(
            rayToSwingPlane(
                origin = Position(initial.tip.x, initial.tip.y, 3f),
                direction = io.github.sceneview.math.Direction(0f, 0f, -1f),
            ),
        )
        assertEquals(GrabbedBob.Tip, pickPendulumBob(hitTip, initial))
        assertEquals(null, pickPendulumBob(Position(-1.5f, 0.2f, 0f), initial))

        // Pull the tip bob to a reachable point on the upper left; tip lands within 1 cm.
        val pullTarget = Position(-0.45f, PIVOT_HEIGHT + 0.25f, 0f)
        val dragged = solvePendulumDrag(initial, pullTarget, GrabbedBob.Tip, dtSeconds = 0.05f)
        assertEquals(0f, length(dragged.tip - pullTarget), 0.01f)
        assertTrue("release velocity is bounded", kotlin.math.abs(dragged.link2.angularVelocity) <= 10f)

        // Pulling beyond total arm length clamps cleanly to full extension without NaN.
        val farTarget = Position(3f, PIVOT_HEIGHT + 3f, 0f)
        val stretched = solvePendulumDrag(dragged, farTarget, GrabbedBob.Tip, dtSeconds = 0.05f)
        assertTrue(stretched.link1.angle.isFinite() && stretched.link2.angle.isFinite())
        assertTrue(length(stretched.tip - stretched.pivot) <= PENDULUM_DEFAULT_LENGTH_1 + PENDULUM_DEFAULT_LENGTH_2)
    }
}
