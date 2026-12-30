@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.demo.demos.internal.CANYON_ARCH_REACH_WALL_FACTOR
import io.github.sceneview.demo.demos.internal.CANYON_ARCH_SIDES
import io.github.sceneview.demo.demos.internal.CANYON_ARCH_SPANS
import io.github.sceneview.demo.demos.internal.CANYON_GATE_RADIUS
import io.github.sceneview.demo.demos.internal.CANYON_ROCK_GRID_COLUMNS
import io.github.sceneview.demo.demos.internal.CANYON_ROTOR_HUBS
import io.github.sceneview.demo.demos.internal.CANYON_ROTOR_RADIUS
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.buildCanyonSet
import io.github.sceneview.demo.demos.internal.canyonGateAlpha
import io.github.sceneview.demo.demos.internal.canyonGateFlare
import io.github.sceneview.demo.demos.internal.canyonGateHalfSpin
import io.github.sceneview.demo.demos.internal.canyonGatePoses
import io.github.sceneview.demo.demos.internal.canyonGateTransform
import io.github.sceneview.demo.demos.internal.canyonHeadlightPoolSample
import io.github.sceneview.demo.demos.internal.canyonSmoothstep
import io.github.sceneview.demo.demos.internal.paintStrata
import io.github.sceneview.demo.demos.internal.paintWater
import io.github.sceneview.demo.demos.internal.spineHeight
import io.github.sceneview.math.Position
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

class CanyonFlightTest {
    private val terrain = CanyonTerrain()
    private val flight = CanyonFlight()

    @Test
    fun `the spline hits each keyframe with continuous velocity including at the seam`() {
        val step = 0.001f
        flight.keyframes.forEachIndexed { index, point ->
            val t = index * flight.keyframeSeconds
            val center = flight.positionAt(t)
            assertEquals(point, center)
            val incoming = (center - flight.positionAt(t - step)) / step
            val outgoing = (flight.positionAt(t + step) - center) / step
            assertTrue("velocity changes at keyframe ${index + 1}", length(incoming - outgoing) < 0.1f)
        }

        assertTrue(flight.loop)
        assertEquals(12f, flight.durationSeconds, 0f)
        assertEquals(flight.sample(0f), flight.sample(flight.durationSeconds))
        val before = flight.sample(flight.durationSeconds - step)
        val after = flight.sample(step)
        assertTrue(length(before.camera.position - after.camera.position) < 0.05f)
        assertTrue(dot(before.camera.forward, after.camera.forward) > 0.999f)
        assertTrue(dot(before.camera.right, after.camera.right) > 0.999f)
        assertEquals(0.25f, flight.leadTime(flight.durationSeconds - 0.125f, 0.125f), 1e-6f)
    }

    @Test
    fun `the drone and the chase camera clear the walls, the water and the arches`() {
        for (index in 0..6000) {
            val t = flight.durationSeconds * index / 6000f
            val frame = flight.sample(t)
            for ((name, point) in listOf("camera" to frame.camera.position, "drone" to frame.drone.position)) {
                assertTrue("$name over the water at ${t}s", point.y > 0.5f)
                // A cliff is a height function's worst case: look round the point, not only under it.
                for (step in 0 until 8) {
                    val angle = step * PI.toFloat() / 4f
                    val ground = terrain.height(point.x + 0.35f * cos(angle), point.z + 0.35f * sin(angle))
                    assertTrue("$name into the rock at ${t}s", point.y - ground > 0.25f)
                }
                for (arch in terrain.arches) {
                    val gap = (-20..20).minOf { sample ->
                        val across = sample / 20f
                        val shoulder = canyonSmoothstep(0.38f, 0.88f, abs(across))
                        val reach = terrain.halfWidth(arch.angle) + CanyonTerrain.WALL_RUN * CANYON_ARCH_REACH_WALL_FACTOR
                        val spine = CanyonTerrain.riverPoint(arch.angle, across * reach, arch.spineHeight(across))
                        length(point - spine) - arch.thickness * 1.25f * (1f + 1.45f * shoulder)
                    }
                    assertTrue("$name into an arch at ${t}s: $gap m", gap > 0.2f)
                }
            }
        }
    }

    @Test
    fun `the drone and its rotor discs stay in frame, below the middle of a portrait screen`() {
        for (index in 0..1200) {
            val t = flight.durationSeconds * index / 1200f
            val frame = flight.sample(t)
            val camRight = frame.camera.right
            val camUp = cross(camRight, frame.camera.forward)
            val toDrone = frame.drone.position - frame.camera.position
            val depth = dot(toDrone, frame.camera.forward)
            // A 24 mm sensor height, as Filament's lens projection has it.
            val halfHeight = depth * 12f / frame.focalLength.toFloat()
            val x = dot(toDrone, camRight) / (halfHeight * 9f / 20f)
            val y = dot(toDrone, camUp) / halfHeight
            assertTrue("off the side at ${t}s: $x", abs(x) < 0.75f)
            assertTrue("out of the lower half at ${t}s: $y", y in -0.75f..-0.1f)

            val droneRight = frame.drone.right
            val droneForward = frame.drone.forward
            val droneUp = cross(droneRight, droneForward)
            for (hub in CANYON_ROTOR_HUBS) {
                for (step in 0 until 8) {
                    val angle = 2f * PI.toFloat() * step / 8f
                    val local = Position(
                        hub.x + CANYON_ROTOR_RADIUS * cos(angle),
                        hub.y,
                        hub.z + CANYON_ROTOR_RADIUS * sin(angle),
                    )
                    val world = frame.drone.position + droneRight * local.x + droneUp * local.y - droneForward * local.z
                    val toRim = world - frame.camera.position
                    val rimDepth = dot(toRim, frame.camera.forward)
                    val rimHalfH = rimDepth * 12f / frame.focalLength.toFloat()
                    val rimX = dot(toRim, camRight) / (rimHalfH * 9f / 20f)
                    val rimY = dot(toRim, camUp) / rimHalfH
                    assertTrue("rotor disc off portrait width at ${t}s: $rimX", abs(rimX) < 0.96f)
                    assertTrue("rotor disc off portrait height at ${t}s: $rimY", rimY in -0.96f..0.1f)
                }
            }
        }
    }

    @Test
    fun `the camera passes through every gate and never whips round`() {
        flight.keyframes.forEachIndexed { index, gate ->
            val t = index * flight.keyframeSeconds
            val forward = flight.directionAt(t)
            val crossing = (0..60).map { flight.poseAt(t + it * 0.005f).position }
                .minBy { abs(dot(it - gate, forward)) }
            assertTrue("camera outside gate $index", length(crossing - gate) < CANYON_GATE_RADIUS)
        }
        for (index in 0 until 1200) {
            val a = flight.poseAt(index * 0.01f)
            val b = flight.poseAt(index * 0.01f + 0.01f)
            val degrees = Math.toDegrees(acos(dot(a.forward, b.forward).coerceAtMost(1f)).toDouble()) / 0.01
            assertTrue("the view turns at $degrees degrees a second at ${index * 0.01f}s", degrees < 145.0)
        }
    }

    @Test
    fun `terrain and canyon replay deterministically for the same seed`() {
        val a = CanyonTerrain(42)
        val b = CanyonTerrain(42)
        val c = CanyonTerrain(43)
        for (index in 0..100) {
            val t = index * 0.12f
            assertEquals(a.height(t, -t), b.height(t, -t), 0f)
        }
        assertNotEquals(a.height(28f, 3f), c.height(28f, 3f), 1e-4f)
        assertEquals(flight.sample(3.3f), CanyonFlight().sample(3.3f))
    }

    @Test
    fun `playing and scrubbing to the same time give the same pose and bank`() {
        val player = CameraPathPlayer(flight)
        player.play()
        player.advanceFrame(1_000_000_000L)
        val played = player.advanceFrame(4_875_000_000L)
        val frame = flight.sample(player.seconds)
        player.pause()
        player.seekTo(11f)
        player.seekTo(3.875f)
        assertEquals(played, player.pose)
        assertEquals(frame, flight.sample(player.seconds))
    }

    @Test
    fun `the procedural canyon fits its triangle budget, is indexed, and closes without a gap`() {
        // Measures only the procedural rock, water, and dust draw calls; the bundled Mavic 3 GLB
        // hero adds its own geometry and node hierarchy on top.
        val set = buildCanyonSet(terrain, flight)
        val triangles = listOf(set.rock, set.water, set.dust).sumOf { it.indices.size / 3 }
        assertTrue("$triangles triangles", triangles in 40_000..70_000)
        for (mesh in listOf(set.rock, set.water, set.dust)) {
            assertTrue(mesh.indices.all { it in mesh.vertices.indices })
            assertTrue(mesh.vertices.all { abs(length(it.normal!!) - 1f) < 1e-3f })
        }
        // The first and last station of the ground are the same ring of points.
        val station = set.water.vertices.size / 321
        for (column in 0 until station) {
            assertEquals(
                set.water.vertices[column].position,
                set.water.vertices[set.water.vertices.size - station + column].position,
            )
        }
    }

    @Test
    fun `the ground faces the sky and the river lies in its bed`() {
        val set = buildCanyonSet(terrain, flight)
        val (a, b, c) = set.water.indices.take(3).map { set.water.vertices[it].position }
        assertTrue("the river faces down", cross(b - a, c - a).y > 0f)
        assertTrue(set.water.vertices.all { it.normal!!.y > 0.99f })
        for (index in 0 until 360) {
            val angle = Math.toRadians(index.toDouble()).toFloat()
            assertTrue("dry bed at $index degrees", terrain.heightAt(angle, 0f) < -0.2f)
            assertTrue("no wall at $index degrees", terrain.heightAt(angle, 7.5f) > 4f)
            assertTrue("no wall at $index degrees", terrain.heightAt(angle, -7.5f) > 4f)
        }
    }

    @Test
    fun `the painted rock and water tile sideways and are opaque`() {
        for (pixels in listOf(paintStrata(), paintWater())) {
            assertEquals(pixels.width * pixels.height, pixels.argb.size)
            assertTrue(pixels.argb.all { it ushr 24 == 0xFF })
        }
        val strata = paintStrata()
        fun red(row: Int, column: Int) = strata.argb[row * strata.width + column] shr 16 and 0xFF
        val seam = (0 until strata.height).sumOf { abs(red(it, 0) - red(it, strata.width - 1)) } / strata.height
        assertTrue("a seam of $seam levels", seam < 12)
    }

    @Test
    fun `no gate blocks the chase lens at flight start and reticles loop seamlessly`() {
        val atStartLead = flight.leadTime(0f, 0f)
        assertEquals(0f, atStartLead, 0.0001f)
        assertEquals(0f, canyonGateAlpha(atStartLead), 0.0001f)
        assertEquals(0f, canyonGateAlpha(-0.1f), 0.0001f)
        assertTrue(canyonGateAlpha(0.5f) > 0.9f)
        assertTrue(canyonGateFlare(0.22f) > 0.95f)
        assertTrue(canyonGateFlare(0.5f) < canyonGateFlare(0.22f))
        for (index in 0 until 12) {
            val start = canyonGateHalfSpin(0f, index)
            val end = canyonGateHalfSpin(flight.durationSeconds, index)
            assertEquals(sin(start), sin(end), 1e-4f)
            assertEquals(cos(start), cos(end), 1e-4f)
        }
    }

    @Test
    fun `every rock vertex uv stays within unit vertical range`() {
        val set = buildCanyonSet(terrain, flight)
        for ((idx, vertex) in set.rock.vertices.withIndex()) {
            val v = vertex.uvCoordinate!!.y
            assertTrue("rock vertex $idx v=$v wraps vertically", v in 0.0f..1.0f)
        }
    }

    @Test
    fun `every boulder emerges visibly at the shoreline and clears the flight path`() {
        val set = buildCanyonSet(terrain, flight)
        // Grid rock uses 321 station rings * CANYON_ROCK_GRID_COLUMNS; arches follow; then boulders.
        val gridVerts = 321 * CANYON_ROCK_GRID_COLUMNS
        val archVerts = terrain.arches.size * (CANYON_ARCH_SIDES + 1) * (CANYON_ARCH_SPANS + 1)
        val gridAndArchVerts = gridVerts + archVerts
        val boulderVerts = set.rock.vertices.drop(gridAndArchVerts)
        val boulderCount = boulderVerts.size / 12
        assertTrue("only $boulderCount waterline boulders survived", boulderCount >= 16)
        for (boulder in boulderVerts.chunked(12)) {
            val peak = boulder.maxBy { it.position.y }.position
            assertTrue("boulder poking too high above water: ${peak.y}", peak.y < 0.7f)
            val shoreGround = terrain.height(peak.x, peak.z)
            assertTrue("boulder buried ($peak vs ground $shoreGround)", peak.y > maxOf(0.05f, shoreGround + 0.03f))
            for (vertex in boulder) {
                for (index in 0..240) {
                    val t = flight.durationSeconds * index / 240f
                    val frame = flight.sample(t)
                    assertTrue(
                        "boulder too close to drone at ${t}s",
                        length(vertex.position - frame.drone.position) > 1.0f,
                    )
                }
            }
        }
    }

    @Test
    fun `every visible gate vertex stays above the river while low circles skim close to it`() {
        val gateVertices = buildCanyonSet(terrain, flight).gate.vertices
        val poses = canyonGatePoses(flight)
        var lowestVisibleY = Float.MAX_VALUE
        var lowestMoment = ""
        for (step in 0 until 1200) {
            val seconds = flight.durationSeconds * step / 1200f
            for (pose in poses) {
                val lead = flight.leadTime(seconds, pose.time)
                val alpha = canyonGateAlpha(lead)
                if (alpha <= 0f) continue
                val transform = canyonGateTransform(pose, lead, seconds)
                for (vertex in gateVertices) {
                    val worldY = (transform * Float4(vertex.position, 1f)).y
                    if (worldY < lowestVisibleY) {
                        lowestVisibleY = worldY
                        lowestMoment = "gate ${pose.index} at ${seconds}s (alpha=$alpha)"
                    }
                    assertTrue(
                        "gate ${pose.index} dips under water at ${seconds}s: y=$worldY (alpha=$alpha)",
                        worldY > 0.01f,
                    )
                }
            }
        }
        assertTrue(
            "low gates should still skim near the water, got lowest y=$lowestVisibleY ($lowestMoment)",
            lowestVisibleY < 0.20f,
        )
        poses.forEach { pose ->
            val forward = flight.directionAt(pose.time)
            val crossing = (0..60).map { flight.poseAt(pose.time + it * 0.005f).position }
                .minBy { abs(dot(it - pose.center, forward)) }
            assertTrue("camera outside raised gate ${pose.index}", length(crossing - pose.center) < CANYON_GATE_RADIUS)
        }
    }

    @Test
    fun `canyon generation stops promptly when cancelled`() {
        var checks = 0
        assertThrows(CancellationException::class.java) {
            buildCanyonSet(terrain, flight) {
                checks += 1
                if (checks >= 25) throw CancellationException("left screen")
            }
        }
        assertEquals(25, checks)
    }

    @Test
    fun `rock strata stay warm without harsh repeating dark column stripes`() {
        val strata = paintStrata()
        val rowStart = (strata.height * 0.12f).toInt()
        val rowEnd = (strata.height * 0.85f).toInt()
        val columnRedMeans = (0 until strata.width).map { col ->
            var sum = 0
            for (row in rowStart until rowEnd) {
                sum += strata.argb[row * strata.width + col] shr 16 and 0xFF
            }
            sum.toFloat() / (rowEnd - rowStart)
        }
        val minCol = columnRedMeans.min()
        val maxCol = columnRedMeans.max()
        val avgRed = columnRedMeans.average()
        assertTrue("warm cliff sandstone red channel mean too dark: $avgRed", avgRed > 205.0)
        assertTrue(
            "horizontal column stripe contrast too harsh ($minCol..$maxCol)",
            (maxCol - minCol) / maxCol < 0.12f,
        )
    }

    @Test
    fun `dusk headlight pool stays on water while skimming, fades above rim, and loops cleanly`() {
        val low = canyonHeadlightPoolSample(flight, 0f)
        val high = canyonHeadlightPoolSample(flight, 8f)
        val end = canyonHeadlightPoolSample(flight, flight.durationSeconds)
        assertTrue("expected bright water pool near start, got alpha=${low.alpha}", low.alpha > 0.9f)
        assertEquals(0.018f, low.position.y, 1e-4f)
        assertEquals(0f, high.alpha, 1e-4f)
        assertEquals(low.alpha, end.alpha, 1e-4f)
        assertEquals(0f, length(low.position - end.position), 1e-4f)
        assertEquals(sin(low.yawRadians), sin(end.yawRadians), 1e-4f)
        assertEquals(cos(low.yawRadians), cos(end.yawRadians), 1e-4f)
    }

    @Test
    fun `every canyon arch pier anchors deep inside both canyon walls without a hanging tip`() {
        val set = buildCanyonSet(terrain, flight)
        val gridVerts = 321 * CANYON_ROCK_GRID_COLUMNS
        val archSpanStride = CANYON_ARCH_SPANS + 1
        val vertsPerArch = (CANYON_ARCH_SIDES + 1) * archSpanStride
        for (archIndex in terrain.arches.indices) {
            val start = gridVerts + archIndex * vertsPerArch
            for (span in listOf(0, 2, CANYON_ARCH_SPANS - 2, CANYON_ARCH_SPANS)) {
                for (side in 0 until CANYON_ARCH_SIDES) {
                    val v = set.rock.vertices[start + side * archSpanStride + span].position
                    val wallY = terrain.height(v.x, v.z)
                    assertTrue(
                        "arch $archIndex span=$span side=$side protrudes above wall ($v vs wall=$wallY)",
                        v.y < wallY - 0.5f,
                    )
                }
            }
        }
    }
}
