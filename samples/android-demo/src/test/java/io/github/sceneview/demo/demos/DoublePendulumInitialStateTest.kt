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

    @Test
    fun `restarting with an equal release state and bumped generation resets a swinging pendulum`() {
        val release = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        val sim = PendulumInteractionState(release)

        // Advance the live swing away from the release pose.
        repeat(60) {
            val stepped = advancePendulumWithTrail(
                initialState = sim.state,
                dtSeconds = TRAIL_STEP_SECONDS,
                accumulatorSeconds = 0f,
                trailPoints = sim.trailPoints,
                targetEnergy = sim.targetEnergy,
            )
            sim.state = stepped.state
        }
        assertNotEquals("swing moved away from release pose", release, sim.state)

        // Restart constructs an equal DoublePendulumState with an incremented generation.
        val restarted = sim.syncRelease(generation = 1, newState = release.copy())
        assertTrue("generation bump must reset even when releaseState is value-equal", restarted)
        assertEquals(release, sim.state)
        assertEquals(release.totalEnergy, sim.targetEnergy, 1e-4f)
        assertEquals(release.tip.x, sim.trailPoints.first().x, 1e-3f)
        assertEquals(release.tip.y, sim.trailPoints.first().y, 1e-3f)
    }

    @Test
    fun `hard fling decays back into pendulum chaos instead of spinning forever like a propeller`() {
        val release = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        val flung = release.copy(
            link1 = release.link1.copy(angularVelocity = 10f),
            link2 = release.link2.copy(angularVelocity = 10f),
        )
        val maxSustained = pendulumMaxSustainedEnergy(flung)
        assertTrue("hard fling starts well above sustained ceiling", flung.totalEnergy > maxSustained * 2f)

        var state = flung
        var targetEnergy = flung.totalEnergy
        val trail = ArrayDeque(List(TRAIL_POINTS) { state.tip })
        // After 1 second the hard fling is still rewarded above sustained energy.
        repeat(90) {
            targetEnergy = decayExcessEnergy(targetEnergy, maxSustained, TRAIL_STEP_SECONDS)
            state = advancePendulumWithTrail(state, TRAIL_STEP_SECONDS, 0f, trail, targetEnergy = targetEnergy).state
        }
        assertTrue("fling energy stays rewarded during the first second", targetEnergy > maxSustained * 1.4f)

        // After 25 more seconds the excess has decayed back to the sustained pendulum ceiling.
        repeat(90 * 25) {
            targetEnergy = decayExcessEnergy(targetEnergy, maxSustained, TRAIL_STEP_SECONDS)
            state = advancePendulumWithTrail(state, TRAIL_STEP_SECONDS, 0f, trail, targetEnergy = targetEnergy).state
        }
        assertEquals("target energy settles to sustained ceiling", maxSustained, targetEnergy, 0.25f)
        assertTrue("actual mechanical energy settled out of propeller regime", state.totalEnergy <= maxSustained + 1.5f)
    }

    @Test
    fun `finger near the hinge freezes pose by construction instead of whipping on tremor`() {
        val initial = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        // Jitter 2 mm back and forth around the pivot inside minReach.
        var state = initial
        val tremors = listOf(
            Position(0.002f, PIVOT_HEIGHT + 0.002f, 0f),
            Position(-0.002f, PIVOT_HEIGHT - 0.002f, 0f),
            Position(0.003f, PIVOT_HEIGHT - 0.001f, 0f),
            Position(-0.001f, PIVOT_HEIGHT + 0.003f, 0f),
        )
        for (target in tremors) {
            state = solvePendulumDrag(state, target, GrabbedBob.Tip, dtSeconds = 0.016f)
            assertEquals("lead angle frozen inside inner dead zone", initial.link1.angle, state.link1.angle, 0f)
            assertEquals("trail angle frozen inside inner dead zone", initial.link2.angle, state.link2.angle, 0f)
            assertEquals(0f, state.link1.angularVelocity, 0f)
            assertEquals(0f, state.link2.angularVelocity, 0f)
        }
    }

    @Test
    fun `quick tap near a bob preserves momentum and holding still releases from rest`() {
        val release = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        val sim = PendulumInteractionState(release)
        repeat(45) {
            sim.state = advancePendulumWithTrail(sim.state, TRAIL_STEP_SECONDS, 0f, sim.trailPoints, targetEnergy = sim.targetEnergy).state
        }
        val swingingBeforeTap = sim.state
        val energyBeforeTap = sim.targetEnergy

        // Tap near the bob without moving past touch slop: never grabs, never kills momentum.
        sim.beginTouchCandidate(GrabbedBob.Tip, x = 100f, y = 200f)
        assertTrue(!sim.exceedsTouchSlop(102f, 201f, touchSlopPx = 18f))
        sim.clearPendingGrab()
        assertEquals(swingingBeforeTap, sim.state)
        assertEquals(energyBeforeTap, sim.targetEnergy, 0f)

        // Commit a real drag, whip quickly, then hold completely still for 10 seconds before lifting.
        sim.beginTouchCandidate(GrabbedBob.Tip, x = 100f, y = 200f)
        assertTrue(sim.exceedsTouchSlop(140f, 200f, touchSlopPx = 18f))
        sim.commitPendingGrab(GrabbedBob.Tip, Position(-0.4f, PIVOT_HEIGHT + 0.1f, 0f), eventTimeMillis = 1_000L)
        sim.dragTo(Position(-0.45f, PIVOT_HEIGHT + 0.35f, 0f), GrabbedBob.Tip, eventTimeMillis = 1_016L)
        sim.release(eventTimeMillis = 11_016L, zeroVelocity = false)
        assertEquals("holding still for 10 s must release with zero lead velocity", 0f, sim.state.link1.angularVelocity, 0f)
        assertEquals("holding still for 10 s must release with zero trail velocity", 0f, sim.state.link2.angularVelocity, 0f)
    }

    @Test
    fun `bottom equilibrium is detected as at rest so idle loop stops redrawing`() {
        val release = pendulumReleaseState(
            length1 = PENDULUM_DEFAULT_LENGTH_1,
            length2 = PENDULUM_DEFAULT_LENGTH_2,
            gravity = PENDULUM_DEFAULT_GRAVITY,
        )
        assertTrue("release pose is not at rest", !isPendulumAtRest(release))
        val parked = release.copy(
            link1 = release.link1.copy(angle = 0.001f, angularVelocity = 0f),
            link2 = release.link2.copy(angle = -0.001f, angularVelocity = 0f),
        )
        assertTrue("motionless bottom equilibrium is at rest", isPendulumAtRest(parked))

        // Re-enabling Trail while parked at rest must seed at the resting tip, not the release pose.
        val staleReleaseTrail = List(TRAIL_POINTS) { release.tip }
        val mountedAtRest = pendulumTrailSeedForMount(parked, staleReleaseTrail)
        assertEquals(TRAIL_POINTS, mountedAtRest.size)
        assertEquals(parked.tip.x, mountedAtRest.first().x, 1e-3f)
        assertEquals(parked.tip.y, mountedAtRest.first().y, 1e-3f)
        assertNotEquals(release.tip.x, mountedAtRest.first().x, 0.1f)
    }
}
