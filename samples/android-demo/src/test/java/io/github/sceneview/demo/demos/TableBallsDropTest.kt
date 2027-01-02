package io.github.sceneview.demo.demos

import com.google.ar.core.Pose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** What Drop does to the balls of Rolling Balls, On your table: [dropBalls]. */
class TableBallsDropTest {

    private val balls = mutableListOf<TableBall>()

    /** The phone two metres to the right, turned a quarter left: it looks along -X. */
    private val elsewhere = Pose(floatArrayOf(2f, 0f, 0f), floatArrayOf(0f, HALF_SQRT_2, 0f, HALF_SQRT_2))

    @Test
    fun `a second Drop leaves the first balls where they are`() {
        balls.dropBalls(5, Pose.IDENTITY)
        val first = balls.toList()
        val starts = first.map { it.start.copy() }

        balls.dropBalls(1, elsewhere)

        assertEquals(6, balls.size)
        // The same objects: each one holds its node, which the collider's region is made from.
        first.forEachIndexed { i, ball -> assertSame(ball, balls[i]) }
        assertEquals(starts, first.map { it.start })
    }

    @Test
    fun `a ball is thrown from where the phone is at its own Drop`() {
        balls.dropBalls(1, Pose.IDENTITY)
        balls.dropBalls(1, elsewhere)

        val (first, second) = balls.map { it.start }
        assertEquals(-SPAWN_AHEAD_M, first.position.z, 1e-5f)
        assertEquals(-THROW_SPEED_M_S, first.velocity.z, 1e-5f)
        assertEquals(2f - SPAWN_AHEAD_M, second.position.x, 1e-5f)
        assertEquals(-THROW_SPEED_M_S, second.velocity.x, 1e-5f)
    }

    @Test
    fun `before the first frame a ball starts where the session began`() {
        balls.dropBalls(1, null)
        val start = balls.single().start
        assertEquals(SPAWN_LIFT_M, start.position.y, 1e-5f)
        assertEquals(-SPAWN_AHEAD_M, start.position.z, 1e-5f)
        assertEquals(-THROW_SPEED_M_S, start.velocity.z, 1e-5f)
    }

    private companion object {
        const val HALF_SQRT_2 = 0.70710677f
    }
}
