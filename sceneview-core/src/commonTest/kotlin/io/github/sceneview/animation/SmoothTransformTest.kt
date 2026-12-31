package io.github.sceneview.animation

import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.quaternion
import kotlin.math.abs
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SmoothTransformTest {

    private val epsilon = 0.01f

    private val origin = Transform(
        position = Position(0f, 0f, 0f),
        rotation = Rotation(0f, 0f, 0f),
        scale = Scale(1f)
    )

    private val target = Transform(
        position = Position(10f, 0f, 0f),
        rotation = Rotation(0f, 0f, 0f),
        scale = Scale(1f)
    )

    @Test
    fun noTargetReturnsUnchanged() {
        val state = SmoothTransformState(current = origin)
        val result = updateSmoothTransform(state, 0.016)
        assertEquals(origin, result.state.current)
        assertNull(result.state.target)
        assertFalse(result.arrived)
    }

    @Test
    fun targetSameAsCurrentArrivesImmediately() {
        val state = SmoothTransformState(current = origin, target = origin)
        val result = updateSmoothTransform(state, 0.016)
        assertTrue(result.arrived)
        assertNull(result.state.target)
    }

    @Test
    fun interpolatesPositionTowardTarget() {
        val state = SmoothTransformState(current = origin, target = target, speed = 5f)
        val result = updateSmoothTransform(state, 0.016)
        // Should have moved toward target but not arrived
        assertFalse(result.arrived)
        assertTrue(result.state.current.position.x > 0f, "Should move toward target")
        assertTrue(result.state.current.position.x < 10f, "Should not overshoot")
    }

    @Test
    fun smallModelsEaseIntoTheirNewSize() {
        for (size in listOf(0.01f, 0.001f)) {
            val end = Transform(scale = Scale(2 * size))
            val start = SmoothTransformState(Transform(scale = Scale(size)), end, speed = 5f)
            val first = updateSmoothTransform(start, 1.0 / 60)
            assertEquals(size * (2 - exp(-5f / 60)), first.state.current.scale.x, 1e-7f)
            assertFalse(first.arrived)
            var state = first.state
            repeat(180) { state = updateSmoothTransform(state, 1.0 / 60).state }
            assertEquals(end, state.current)
            assertNull(state.target)
        }
    }

    @Test
    fun lastStepOfAMeterGlideIsAtMostAMillimeter() {
        val end = Transform(position = Position(x = 1f))
        var state = SmoothTransformState(origin, end, speed = 5f)
        var arrivals = 0
        repeat(180) {
            val result = updateSmoothTransform(state, 1.0 / 60)
            if (result.arrived) {
                arrivals++
                assertEquals(1f, state.current.position.x, 0.001f)
            }
            state = result.state
        }
        assertEquals(1, arrivals)
        assertEquals(end, state.current)
        assertNull(state.target)
    }

    @Test
    fun higherSpeedConvergesFaster() {
        val slowState = SmoothTransformState(current = origin, target = target, speed = 1f)
        val fastState = SmoothTransformState(current = origin, target = target, speed = 20f)

        val slowResult = updateSmoothTransform(slowState, 0.016)
        val fastResult = updateSmoothTransform(fastState, 0.016)

        assertTrue(
            fastResult.state.current.position.x > slowResult.state.current.position.x,
            "Higher speed should move further per frame"
        )
    }

    @Test
    fun eventuallyArrives() {
        var state = SmoothTransformState(current = origin, target = target, speed = 50f)
        var arrived = false
        // Simulate 100 frames at 60fps
        repeat(100) {
            val result = updateSmoothTransform(state, 0.016)
            state = result.state
            if (result.arrived) {
                arrived = true
                return@repeat
            }
        }
        assertTrue(arrived, "Should arrive at target within 100 frames at high speed")
        assertEquals(target.position.x, state.current.position.x, epsilon)
    }

    @Test
    fun setTargetUpdatesTarget() {
        val state = SmoothTransformState(current = origin)
        val updated = setSmoothTarget(state, target)
        assertEquals(target, updated.target)
    }

    @Test
    fun setTargetWithSpeedUpdatesSpeed() {
        val state = SmoothTransformState(current = origin, speed = 5f)
        val updated = setSmoothTarget(state, target, speed = 20f)
        assertEquals(20f, updated.speed)
        assertEquals(target, updated.target)
    }

    @Test
    fun cancelSmoothClearsTarget() {
        val state = SmoothTransformState(current = origin, target = target)
        val cancelled = cancelSmooth(state)
        assertNull(cancelled.target)
        assertEquals(origin, cancelled.current)
    }

    @Test
    fun zeroDeltaTimeNoProgress() {
        val state = SmoothTransformState(current = origin, target = target, speed = 10f)
        val result = updateSmoothTransform(state, 0.0)
        assertEquals(state, result.state)
        assertFalse(result.arrived)
    }

    // ── Frame-rate independence ───────────────────────────────────────────────────

    @Test
    fun smoothTransformConvergesIndependentlyOfFrameRate() {
        // The step is the exponential decay 1 - exp(-speed * dt): both rates reach 1 - exp(-2) ≈ 86.5 %.
        // A linear speed * dt step would reach 96.3 % at 30 Hz and 88.8 % at 120 Hz.
        val speed = 20f
        val totalSeconds = 0.1

        val ticks30 = 3
        val ticks120 = 12
        val dt30 = totalSeconds / ticks30
        val dt120 = totalSeconds / ticks120

        var at30Hz = SmoothTransformState(current = origin, target = target, speed = speed)
        repeat(ticks30) { at30Hz = updateSmoothTransform(at30Hz, dt30).state }

        var at120Hz = SmoothTransformState(current = origin, target = target, speed = speed)
        repeat(ticks120) { at120Hz = updateSmoothTransform(at120Hz, dt120).state }

        // Both rates should land within 2 % of each other at the same wall-clock instant.
        val deltaX = abs(at30Hz.current.position.x - at120Hz.current.position.x)
        assertTrue(
            deltaX < 0.2f,
            "30 Hz x=${at30Hz.current.position.x} vs 120 Hz x=${at120Hz.current.position.x} " +
                    "diverged by $deltaX (>0.2 of the 0..10 range)"
        )

        // And both should be near the analytical target of (1 - exp(-speed*total)) * 10.
        val expected = (1.0 - exp(-speed.toDouble() * totalSeconds)).toFloat() * 10f
        assertTrue(
            abs(at120Hz.current.position.x - expected) < 0.1f,
            "120 Hz x=${at120Hz.current.position.x} should be near analytical $expected"
        )
    }
}

/**
 * The cases of [SmoothTransformTest] on [SmoothTransformTRSState], which spares the `Mat4`
 * decompositions of the `Transform` overload, and a check that both follow the same trajectory.
 */
class SmoothTransformTRSTest {

    private val epsilon = 0.01f

    private val originPosition = Position(0f, 0f, 0f)
    private val originQuaternion = Quaternion()
    private val originScale = Scale(1f)

    private val targetPosition = Position(10f, 0f, 0f)
    private val targetQuaternion = Quaternion()
    private val targetScale = Scale(1f)

    private val target = SmoothTransformTRSTarget(
        position = targetPosition,
        quaternion = targetQuaternion,
        scale = targetScale
    )

    private fun originState(speed: Float = 10f) = SmoothTransformTRSState(
        position = originPosition,
        quaternion = originQuaternion,
        scale = originScale,
        speed = speed
    )

    @Test
    fun noTargetReturnsUnchanged() {
        val state = originState()
        val result = updateSmoothTransform(state, 0.016)
        assertEquals(originPosition, result.state.position)
        assertNull(result.state.target)
        assertFalse(result.arrived)
    }

    @Test
    fun targetSameAsCurrentArrivesImmediately() {
        val state = originState().copy(
            target = SmoothTransformTRSTarget(originPosition, originQuaternion, originScale)
        )
        val result = updateSmoothTransform(state, 0.016)
        assertTrue(result.arrived)
        assertNull(result.state.target)
    }

    @Test
    fun interpolatesPositionTowardTarget() {
        val state = originState(speed = 5f).copy(target = target)
        val result = updateSmoothTransform(state, 0.016)
        assertFalse(result.arrived)
        assertTrue(result.state.position.x > 0f, "Should move toward target")
        assertTrue(result.state.position.x < 10f, "Should not overshoot")
    }

    @Test
    fun centimeterGlideFarFromTheOriginMovesThenFinishes() {
        // The first step advances by one representable float. Alternating 60 and 61 Hz
        // can make the glide oscillate several millimeters short of its target.
        val start = Position(x = 10_249.99f)
        val end = target.copy(position = Position(x = 10_250f))
        var state = SmoothTransformTRSState(start, target = end, speed = 5f)
        repeat(180) { frame ->
            state = updateSmoothTransform(state, 1.0 / (60 + frame % 2)).state
            if (frame == 0) assertTrue(state.position.x > start.x && state.position.x < end.position.x)
        }
        assertEquals(end.position, state.position)
        assertNull(state.target)
    }

    @Test
    fun smallMirroredAxisGrowsIndependentlyOfTheOtherAxes() {
        val end = target.copy(position = Position(), scale = Scale(-0.002f, 1f, 5f))
        var state = SmoothTransformTRSState(
            Position(), scale = Scale(-0.001f, 1f, 5f), target = end, speed = 5f
        )
        state = updateSmoothTransform(state, 1.0 / 60).state
        assertTrue(state.scale.x < -0.001f && state.scale.x > -0.002f)
        repeat(180) { state = updateSmoothTransform(state, 1.0 / 60).state }
        assertEquals(end.scale, state.scale)
        assertNull(state.target)
    }

    @Test
    fun oneDegreeTurnEasesToTheEquivalentQuaternionWithOppositeSign() {
        val turn = Transform(rotation = Rotation(y = 1f)).quaternion
        val end = target.copy(position = Position(), quaternion = -turn)
        val start = originState(speed = 5f).copy(target = end)
        var state = updateSmoothTransform(start, 1.0 / 60).state
        assertTrue(state.quaternion.y > 0f && state.quaternion.y < turn.y)
        repeat(180) { state = updateSmoothTransform(state, 1.0 / 60).state }
        assertEquals(end.quaternion, state.quaternion)
        assertNull(state.target)
        // A step that lands on +turn must report arrival at -turn on that same frame.
        assertTrue(updateSmoothTransform(start, 10.0).arrived)
    }

    @Test
    fun higherSpeedConvergesFaster() {
        val slowState = originState(speed = 1f).copy(target = target)
        val fastState = originState(speed = 20f).copy(target = target)

        val slowResult = updateSmoothTransform(slowState, 0.016)
        val fastResult = updateSmoothTransform(fastState, 0.016)

        assertTrue(
            fastResult.state.position.x > slowResult.state.position.x,
            "Higher speed should move further per frame"
        )
    }

    @Test
    fun eventuallyArrives() {
        var state = originState(speed = 50f).copy(target = target)
        var arrived = false
        repeat(100) {
            val result = updateSmoothTransform(state, 0.016)
            state = result.state
            if (result.arrived) {
                arrived = true
                return@repeat
            }
        }
        assertTrue(arrived, "Should arrive at target within 100 frames at high speed")
        assertEquals(targetPosition.x, state.position.x, epsilon)
    }

    @Test
    fun setTargetUpdatesTarget() {
        val state = originState()
        val updated = setSmoothTarget(state, target)
        assertEquals(target, updated.target)
    }

    @Test
    fun setTargetWithSpeedUpdatesSpeed() {
        val state = originState(speed = 5f)
        val updated = setSmoothTarget(state, target, speed = 20f)
        assertEquals(20f, updated.speed)
        assertEquals(target, updated.target)
    }

    @Test
    fun cancelSmoothClearsTarget() {
        val state = originState().copy(target = target)
        val cancelled = cancelSmooth(state)
        assertNull(cancelled.target)
        assertEquals(originPosition, cancelled.position)
    }

    @Test
    fun zeroDeltaTimeNoProgress() {
        val state = originState(speed = 10f).copy(target = target)
        val result = updateSmoothTransform(state, 0.0)
        assertEquals(state, result.state)
        assertFalse(result.arrived)
    }

    @Test
    fun smoothTransformConvergesIndependentlyOfFrameRate() {
        val speed = 20f
        val totalSeconds = 0.1

        val ticks30 = 3
        val ticks120 = 12
        val dt30 = totalSeconds / ticks30
        val dt120 = totalSeconds / ticks120

        var at30Hz = originState(speed).copy(target = target)
        repeat(ticks30) { at30Hz = updateSmoothTransform(at30Hz, dt30).state }

        var at120Hz = originState(speed).copy(target = target)
        repeat(ticks120) { at120Hz = updateSmoothTransform(at120Hz, dt120).state }

        val deltaX = abs(at30Hz.position.x - at120Hz.position.x)
        assertTrue(
            deltaX < 0.2f,
            "30 Hz x=${at30Hz.position.x} vs 120 Hz x=${at120Hz.position.x} " +
                "diverged by $deltaX (>0.2 of the 0..10 range)"
        )

        val expected = (1.0 - exp(-speed.toDouble() * totalSeconds)).toFloat() * 10f
        assertTrue(
            abs(at120Hz.position.x - expected) < 0.1f,
            "120 Hz x=${at120Hz.position.x} should be near analytical $expected"
        )
    }

    // ── Behavioural equivalence with the Transform-based variant ──────────────────

    @Test
    fun trsVariantMatchesTransformVariantTrajectory() {
        val transformOrigin = Transform(
            position = Position(0f, 0f, 0f),
            rotation = Rotation(0f, 45f, 0f),
            scale = Scale(1f)
        )
        val transformTarget = Transform(
            position = Position(10f, 5f, -3f),
            rotation = Rotation(0f, 135f, 0f),
            scale = Scale(2f)
        )

        var transformState = SmoothTransformState(current = transformOrigin, target = transformTarget, speed = 8f)
        var trsState = SmoothTransformTRSState(
            position = transformOrigin.position,
            quaternion = transformOrigin.quaternion,
            scale = transformOrigin.scale,
            target = SmoothTransformTRSTarget(
                position = transformTarget.position,
                quaternion = transformTarget.quaternion,
                scale = transformTarget.scale
            ),
            speed = 8f
        )

        repeat(30) {
            transformState = updateSmoothTransform(transformState, 0.016).state
            trsState = updateSmoothTransform(trsState, 0.016).state

            assertEquals(transformState.current.position.x, trsState.position.x, epsilon)
            assertEquals(transformState.current.position.y, trsState.position.y, epsilon)
            assertEquals(transformState.current.position.z, trsState.position.z, epsilon)
            assertEquals(transformState.current.scale.x, trsState.scale.x, epsilon)
        }
    }
}
