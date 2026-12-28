package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Quaternion
import io.github.sceneview.demo.demos.internal.TotemKineticSimulation
import io.github.sceneview.demo.demos.internal.TotemOverlapQuery
import io.github.sceneview.demo.demos.internal.TotemPartId
import io.github.sceneview.demo.demos.internal.TotemShapeOverlapQuery
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Transform
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.random.Random

/**
 * Seeded fuzz test covering 400 realistic phone gesture sequences:
 * 1 to 3 MOVE events per frame (up to 24 mm), irregular frame steps from 8 ms to 50 ms,
 * taps, continuous pushes, holds, pull-backs, cancellations, and arbitrary camera yaws.
 *
 * Enforces tight release guarantees on every sequence:
 * - settled within 120 frames (<= 1.92 s at 60 fps),
 * - at most 3 total contacts during settle,
 * - zero overlaps at rest,
 * - zero floor penetration (including rotated base plinth corners),
 * - zero post-settle contacts and zero overlap queries once settled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TotemFuzzStabilityTest {
    private val query = TotemShapeOverlapQuery

    private fun baseLowestCornerY(sim: TotemKineticSimulation): Float {
        val base = sim.pieces.getValue(TotemPartId.ObsidianBase)
        val rot = Transform(
            position = Position(0f, base.y, 0f),
            quaternion = Quaternion.fromEuler(Rotation(base.pitch, base.yaw, base.roll)),
        )
        var lowest = Float.POSITIVE_INFINITY
        for (sx in floatArrayOf(-0.22f, 0.22f)) {
            for (sz in floatArrayOf(-0.22f, 0.22f)) {
                val worldY = (rot * Float4(sx, 0f, sz, 1f)).y
                if (worldY < lowest) lowest = worldY
            }
        }
        return lowest
    }

    @Test
    fun `400 irregular-dt multi-move gesture sequences settle within 120 frames and at most 3 contacts`() {
        val rng = Random(20261227L)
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
                val baseCorner = baseLowestCornerY(sim)
                if (baseCorner < minBottomY) minBottomY = baseCorner
            }

            fun randomDt(): Float = rng.nextDouble(0.008, 0.050).toFloat()

            repeat(ops) {
                val part = parts[rng.nextInt(parts.size)]
                when (rng.nextInt(3)) {
                    0 -> {
                        sim.triggerTap(part)
                        repeat(rng.nextInt(1, 24)) {
                            sim.step(randomDt(), query)
                            trackFloor()
                        }
                    }
                    else -> {
                        val yaw = ((rng.nextDouble() * 2.0 - 1.0) * PI).toFloat()
                        val drMax = rng.nextDouble(-0.024, 0.024).toFloat()
                        val duMax = rng.nextDouble(-0.024, 0.024).toFloat()
                        sim.beginDrag(part, cameraYawRadians = yaw)
                        repeat(rng.nextInt(3, 26)) {
                            val movesThisFrame = rng.nextInt(1, 4)
                            repeat(movesThisFrame) {
                                val scale = rng.nextDouble(0.3, 1.0).toFloat()
                                sim.updateDrag(part, drMax * scale, duMax * scale, query)
                            }
                            sim.step(randomDt(), query)
                            trackFloor()
                        }
                        if (rng.nextBoolean()) {
                            repeat(rng.nextInt(5, 25)) {
                                sim.step(randomDt(), query)
                                trackFloor()
                            }
                            repeat(rng.nextInt(2, 10)) {
                                sim.updateDrag(part, -drMax * 0.5f, -duMax * 0.5f, query)
                                sim.step(randomDt(), query)
                                trackFloor()
                            }
                        }
                        sim.endDrag(part, cancelled = rng.nextFloat() < 0.2f)
                        repeat(rng.nextInt(0, 12)) {
                            sim.step(randomDt(), query)
                            trackFloor()
                        }
                    }
                }
            }

            var settledFrame: Int? = null
            var settleContacts = 0
            for (frame in 1..120) {
                if (sim.step(0.016f, query) != null) settleContacts++
                trackFloor()
                if (!sim.needsFrames) {
                    settledFrame = frame
                    break
                }
            }

            var postSettleContacts = 0
            if (settledFrame != null) {
                repeat(60) {
                    if (sim.step(0.016f, query) != null) postSettleContacts++
                    trackFloor()
                }
            }

            val overlaps = parts.mapNotNull { part ->
                query.overlappingParts(part, sim).takeIf { it.isNotEmpty() }?.let { "$part>$it" }
            }
            if (
                settledFrame == null ||
                settleContacts > 3 ||
                overlaps.isNotEmpty() ||
                minBottomY < -0.0001f ||
                postSettleContacts > 0
            ) {
                failures.add(
                    "trial #$trial: settledFrame=$settledFrame settleContacts=$settleContacts " +
                        "minBottomY=$minBottomY postSettle=$postSettleContacts overlaps=$overlaps",
                )
            }
        }

        assertEquals(
            "Expected 0/400 failures, got ${failures.size}/400:\n${failures.take(10).joinToString("\n")}",
            0,
            failures.size,
        )
    }

    @Test
    fun `settled totem performs zero overlap queries per frame`() {
        val sim = TotemKineticSimulation(qaMode = false)
        sim.triggerTap(TotemPartId.CobaltArch)
        repeat(120) { sim.step(0.016f, query) }
        assertEquals(false, sim.needsFrames)

        var calls = 0
        val countingQuery = TotemOverlapQuery { part, s ->
            calls++
            query.overlappingParts(part, s)
        }
        repeat(10) { sim.step(0.016f, countingQuery) }
        assertEquals("Settled pieces must not query overlaps at rest", 0, calls)
    }
}
