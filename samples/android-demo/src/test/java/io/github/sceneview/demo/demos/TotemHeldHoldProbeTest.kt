package io.github.sceneview.demo.demos

import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemShapeOverlapQuery
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Verifies that holding any of the six totem pieces against a neighbor for 10 seconds under
 * realistic finger tremor (±1 mm) or a slow continuous push (3 cm/s) never buzzes in a loop,
 * at both 60 and 120 fps.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TotemHeldHoldProbeTest {
    private val query = TotemShapeOverlapQuery
    private val directions = listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)

    @Test
    fun `held piece with 1 mm finger tremor stays quiet across all six pieces at 60 and 120 fps`() {
        val rng = Random(4L)
        val failures = mutableListOf<String>()

        for (fps in intArrayOf(60, 120)) {
            val dt = 1f / fps
            val approachSteps = (0.6f * fps).toInt()
            val stepTravel = 0.14f / approachSteps
            val holdSteps = 10 * fps

            for (part in TotemPartId.entries) {
                for ((dx, dy) in directions) {
                    val sim = TotemKineticSimulation(qaMode = false)
                    sim.beginDrag(part, cameraYawRadians = 0f)
                    repeat(approachSteps) {
                        sim.updateDrag(part, dx * stepTravel, dy * stepTravel * 0.6f, query)
                        sim.step(dt, query)
                    }

                    var totalHoldContacts = 0
                    var afterFiveSeconds = 0
                    var ox = 0f
                    var oy = 0f
                    for (i in 1..holdSteps) {
                        val elapsed = i * dt
                        val phase = elapsed * 2f * PI.toFloat() * 6f
                        val nx = 0.001f * (0.7f * sin(phase) + 0.3f * (rng.nextFloat() * 2f - 1f))
                        val ny = 0.001f * (0.7f * cos(phase * 0.83f) + 0.3f * (rng.nextFloat() * 2f - 1f))
                        val dragHit = sim.updateDrag(part, nx - ox, ny - oy, query) != null
                        ox = nx; oy = ny
                        val stepHit = sim.step(dt, query) != null
                        val hits = (if (dragHit) 1 else 0) + (if (stepHit) 1 else 0)
                        if (hits > 0) {
                            totalHoldContacts += hits
                            if (elapsed > 5f) afterFiveSeconds += hits
                        }
                    }

                    if (afterFiveSeconds > 0 || totalHoldContacts > 6) {
                        failures.add(
                            "$part @${fps}fps dir=($dx,$dy): totalHoldContacts=$totalHoldContacts after5s=$afterFiveSeconds",
                        )
                    }
                }
            }
        }

        assertEquals(
            "Expected 0 buzzing tremor holds, got ${failures.size}:\n${failures.take(10).joinToString("\n")}",
            0,
            failures.size,
        )
    }

    @Test
    fun `held piece under slow continuous push stays quiet across all six pieces at 60 and 120 fps`() {
        val failures = mutableListOf<String>()

        for (fps in intArrayOf(60, 120)) {
            val dt = 1f / fps
            val approachSteps = (0.6f * fps).toInt()
            val stepTravel = 0.14f / approachSteps
            val holdSteps = 10 * fps
            val slowStep = 0.03f * dt // 3 cm/s continuous push

            for (part in TotemPartId.entries) {
                for ((dx, dy) in directions) {
                    val sim = TotemKineticSimulation(qaMode = false)
                    sim.beginDrag(part, cameraYawRadians = 0f)
                    repeat(approachSteps) {
                        sim.updateDrag(part, dx * stepTravel, dy * stepTravel * 0.6f, query)
                        sim.step(dt, query)
                    }

                    var totalHoldContacts = 0
                    var afterOneAndHalfSeconds = 0
                    for (i in 1..holdSteps) {
                        val elapsed = i * dt
                        val dragHit = sim.updateDrag(part, dx * slowStep, dy * slowStep, query) != null
                        val stepHit = sim.step(dt, query) != null
                        val hits = (if (dragHit) 1 else 0) + (if (stepHit) 1 else 0)
                        if (hits > 0) {
                            totalHoldContacts += hits
                            if (elapsed > 1.5f) afterOneAndHalfSeconds += hits
                        }
                    }

                    if (afterOneAndHalfSeconds > 0 || totalHoldContacts > 6) {
                        failures.add(
                            "$part @${fps}fps dir=($dx,$dy): totalHoldContacts=$totalHoldContacts after1.5s=$afterOneAndHalfSeconds",
                        )
                    }
                }
            }
        }

        assertEquals(
            "Expected 0 buzzing slow-push holds, got ${failures.size}:\n${failures.take(10).joinToString("\n")}",
            0,
            failures.size,
        )
    }
}
