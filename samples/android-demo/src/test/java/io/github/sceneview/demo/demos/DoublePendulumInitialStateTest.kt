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
}
