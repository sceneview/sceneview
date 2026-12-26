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
import kotlin.random.Random

/**
 * Seeded 60 fps fuzz test covering 400 random sequences of taps, continuous drags (one MOVE per
 * 16 ms frame), holds, pull-backs, cancellations, and camera yaws.
 *
 * Guarantees the whole family of embedding / endless-rattle / floor-penetration bugs stays closed:
 * every sequence must finish settled, overlap-free, above the studio floor, and silent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TotemFuzzStabilityTest {
    private val query = TotemShapeOverlapQuery

    @Test
    fun `400 random 60 fps gesture sequences settle cleanly without overlaps, floor clips, or late contacts`() {
        val rng = Random(20261226L)
        val parts = TotemPartId.entries
        val failures = mutableListOf<String>()

        repeat(400) { trial ->
            val sim = TotemKineticSimulation(qaMode = false)
            var minBottomY = 0f
            val ops = rng.nextInt(2, 7)

            fun trackFloor() {
                for (part in parts) {
                    val bottom = query.restYOf(part) + sim.pieces.getValue(part).y
                    if (bottom < minBottomY) minBottomY = bottom
                }
            }

            repeat(ops) {
                val part = parts[rng.nextInt(parts.size)]
                when (rng.nextInt(3)) {
                    0 -> {
                        sim.triggerTap(part)
                        repeat(rng.nextInt(2, 36)) {
                            sim.step(0.016f, query)
                            trackFloor()
                        }
                    }
                    else -> {
                        val yaw = ((rng.nextDouble() * 2.0 - 1.0) * PI).toFloat()
                        val dr = (rng.nextDouble(-0.008, 0.008)).toFloat()
                        val du = (rng.nextDouble(-0.006, 0.006)).toFloat()
                        sim.beginDrag(part, cameraYawRadians = yaw)
                        repeat(rng.nextInt(5, 36)) {
                            sim.updateDrag(part, dr, du, query)
                            sim.step(0.016f, query)
                            trackFloor()
                        }
                        if (rng.nextBoolean()) {
                            repeat(rng.nextInt(10, 41)) {
                                sim.step(0.016f, query)
                                trackFloor()
                            }
                            repeat(rng.nextInt(3, 13)) {
                                sim.updateDrag(part, -dr, -du, query)
                                sim.step(0.016f, query)
                                trackFloor()
                            }
                        }
                        sim.endDrag(part, cancelled = rng.nextFloat() < 0.2f)
                        repeat(rng.nextInt(0, 26)) {
                            sim.step(0.016f, query)
                            trackFloor()
                        }
                    }
                }
            }

            var settled = false
            var lateContacts = 0
            for (frame in 1..750) {
                if (sim.step(0.016f, query) != null && frame > 180) lateContacts++
                trackFloor()
                if (!sim.needsFrames) {
                    settled = true
                    break
                }
            }

            // Extra 1 s quiet window after settling: must emit zero contacts or wakeups.
            var postSettleContacts = 0
            if (settled) {
                repeat(60) {
                    if (sim.step(0.016f, query) != null) postSettleContacts++
                    trackFloor()
                }
            }

            val overlaps = parts.mapNotNull { part ->
                query.overlappingParts(part, sim).takeIf { it.isNotEmpty() }?.let { "$part>$it" }
            }
            if (!settled || overlaps.isNotEmpty() || minBottomY < -0.0001f || lateContacts > 0 || postSettleContacts > 0) {
                failures.add(
                    "trial #$trial: settled=$settled minBottomY=$minBottomY " +
                        "lateContacts=$lateContacts postSettle=$postSettleContacts overlaps=$overlaps",
                )
            }
        }

        assertEquals(
            "Expected 0/400 failures, got ${failures.size}/400:\n${failures.take(10).joinToString("\n")}",
            0,
            failures.size,
        )
    }
}
