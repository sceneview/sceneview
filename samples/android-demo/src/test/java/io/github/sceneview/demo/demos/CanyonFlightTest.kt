@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import io.github.sceneview.RenderQuality
import io.github.sceneview.camera.CameraPathPlayer
import io.github.sceneview.demo.DemoQuality
import io.github.sceneview.demo.demos.internal.CANYON_ARCH_VERTEX_COUNT
import io.github.sceneview.demo.demos.internal.CANYON_BOULDER_VERTEX_COUNT
import io.github.sceneview.demo.demos.internal.CANYON_GATE_RADIUS
import io.github.sceneview.demo.demos.internal.CANYON_ROCK_GRID_COLUMNS
import io.github.sceneview.demo.demos.internal.CANYON_ROCK_STATIONS
import io.github.sceneview.demo.demos.internal.CANYON_ROTOR_HUBS
import io.github.sceneview.demo.demos.internal.CANYON_ROTOR_RADIUS
import io.github.sceneview.demo.demos.internal.CanyonFlight
import io.github.sceneview.demo.demos.internal.CanyonQualityTier
import io.github.sceneview.demo.demos.internal.CanyonTerrain
import io.github.sceneview.demo.demos.internal.buildCanyonSet
import io.github.sceneview.demo.demos.internal.canyonGateAlpha
import io.github.sceneview.demo.demos.internal.canyonGateFlare
import io.github.sceneview.demo.demos.internal.canyonGateHalfSpin
import io.github.sceneview.demo.demos.internal.canyonGatePoses
import io.github.sceneview.demo.demos.internal.canyonGateTransform
import io.github.sceneview.demo.demos.internal.canyonHeadlightPoolSample
import io.github.sceneview.demo.demos.internal.resolveCanyonQualityTier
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
    fun `the drone and the chase camera clear the walls and the water`() {
        for (index in 0..6000) {
            val t = flight.durationSeconds * index / 6000f
            val frame = flight.sample(t)
            for ((name, point) in listOf("camera" to frame.camera.position, "drone" to frame.drone.position)) {
                assertTrue("$name over the water at ${t}s", point.y > 0.5f)
                for (step in 0 until 8) {
                    val angle = step * PI.toFloat() / 4f
                    val ground = terrain.height(point.x + 0.35f * cos(angle), point.z + 0.35f * sin(angle))
                    assertTrue("$name into the rock at ${t}s", point.y - ground > 0.25f)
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
        val set = buildCanyonSet(terrain, flight)
        val triangles = listOf(set.rock, set.riverbed, set.water, set.foliage, set.dust)
            .sumOf { it.indices.size / 3 }
        assertTrue("$triangles triangles", triangles in 45_000..85_000)
        for (mesh in listOf(set.rock, set.riverbed, set.water, set.foliage)) {
            assertTrue(mesh.indices.all { it in mesh.vertices.indices })
            assertTrue(mesh.vertices.all { abs(length(it.normal!!) - 1f) < 1e-3f })
        }
        assertTrue(set.dust.indices.all { it in set.dust.vertices.indices })
        // Above-water mirror cliffs & boulders never dip below y = 0.
        assertTrue(
            "rock mirror mesh must stay at y >= 0",
            set.rock.vertices.all { it.position.y >= -1e-4f },
        )
        // First and last station of the river surface match cleanly.
        val station = set.water.vertices.size / (CANYON_ROCK_STATIONS + 1)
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
        // Two shoreline bank grids use 2 * 385 * CANYON_ROCK_GRID_COLUMNS; boulders follow directly.
        // Four arches plus above-water banks and shoreline boulders.
        val archVerts = terrain.arches.size * CANYON_ARCH_VERTEX_COUNT
        val gridVerts = 2 * (CANYON_ROCK_STATIONS + 1) * CANYON_ROCK_GRID_COLUMNS
        val archList = set.rock.vertices.subList(gridVerts, gridVerts + archVerts)
        terrain.arches.forEachIndexed { idx, arch ->
            val verts = archList.subList(idx * CANYON_ARCH_VERTEX_COUNT, (idx + 1) * CANYON_ARCH_VERTEX_COUNT)
            for (v in verts) {
                for (step in 0..240) {
                    val t = flight.durationSeconds * step / 240f
                    val frame = flight.sample(t)
                    assertTrue(
                        "arch $idx too close to drone at ${t}s",
                        length(v.position - frame.drone.position) > 0.7f,
                    )
                    assertTrue(
                        "arch $idx too close to camera at ${t}s",
                        length(v.position - frame.camera.position) > 0.7f,
                    )
                }
            }
            // Both arch abutments must plunge into solid terrain cliffs (height below surrounding rock).
            val ends = listOf(verts.first().position, verts[36].position)
            ends.forEach { end ->
                val cliffHeight = terrain.height(end.x, end.z)
                assertTrue(
                    "arch $idx end not anchored in cliff: archY=${end.y} vs cliffY=$cliffHeight at $arch",
                    end.y < cliffHeight + 0.3f,
                )
            }
        }
        val boulderVerts = set.rock.vertices.drop(gridVerts + archVerts)
        val boulderVertCount = CANYON_BOULDER_VERTEX_COUNT
        val boulderCount = boulderVerts.size / boulderVertCount
        assertTrue("only $boulderCount fractured boulders survived", boulderCount >= 20)
        for (boulder in boulderVerts.chunked(boulderVertCount)) {
            val peak = boulder.maxBy { it.position.y }.position
            assertTrue("boulder poking too high above water: ${peak.y}", peak.y < 1.25f)
            val shoreGround = terrain.height(peak.x, peak.z)
            assertTrue("boulder buried ($peak vs ground $shoreGround)", peak.y > maxOf(0.05f, shoreGround + 0.02f))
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
    fun `desert scrub sits grounded above water and clears the drone corridor`() {
        val set = buildCanyonSet(terrain, flight)
        assertTrue("expected substantial desert foliage", set.foliage.indices.size / 3 >= 800)
        for (vertex in set.foliage.vertices) {
            assertTrue("foliage underwater: ${vertex.position.y}", vertex.position.y > 0.04f)
            for (index in 0..120) {
                val t = flight.durationSeconds * index / 120f
                val frame = flight.sample(t)
                assertTrue(
                    "foliage too close to drone at ${t}s",
                    length(vertex.position - frame.drone.position) > 1.2f,
                )
            }
        }
    }

    @Test
    fun `aerospace gate contains metallic hull and LED zones and clears the river`() {
        val gateVertices = buildCanyonSet(terrain, flight).gate.vertices
        assertTrue(gateVertices.any { it.color!!.a < 0.5f })
        assertTrue(gateVertices.any { it.color!!.a >= 0.5f })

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
    fun `quality tiers scale smoothly across budget, mid-range, flagship, and film capture`() {
        assertEquals(
            CanyonQualityTier.ESSENTIAL,
            resolveCanyonQualityTier("Adreno (TM) 610", isLowRamDevice = false, isFilmCapture = false),
        )
        assertEquals(
            CanyonQualityTier.BALANCED,
            resolveCanyonQualityTier("Adreno (TM) 618", isLowRamDevice = false, isFilmCapture = false),
        )
        assertEquals(
            CanyonQualityTier.HIGH,
            resolveCanyonQualityTier("Adreno (TM) 740", isLowRamDevice = false, isFilmCapture = false),
        )
        assertEquals(
            CanyonQualityTier.HIGH,
            resolveCanyonQualityTier("Immortalis-G720", isLowRamDevice = false, isFilmCapture = false),
        )
        assertEquals(
            CanyonQualityTier.ESSENTIAL,
            resolveCanyonQualityTier("Adreno (TM) 740", isLowRamDevice = true, isFilmCapture = false),
        )
        assertEquals(
            CanyonQualityTier.HIGH,
            resolveCanyonQualityTier("ANGLE (Google, SwiftShader)", isLowRamDevice = false, isFilmCapture = true),
        )
        assertEquals(
            CanyonQualityTier.ESSENTIAL,
            resolveCanyonQualityTier("Adreno (TM) 740", isLowRamDevice = false, isFilmCapture = true, qaQuality = DemoQuality(RenderQuality.Performance)),
        )
    }

    @Test
    fun `dusk headlight pool stays on water while skimming, shrinks above rim, and loops cleanly`() {
        val low = canyonHeadlightPoolSample(flight, 0f)
        val high = canyonHeadlightPoolSample(flight, 8f)
        val end = canyonHeadlightPoolSample(flight, flight.durationSeconds)
        assertTrue("expected full water pool footprint near start, got presence=${low.presence}", low.presence > 0.9f)
        assertEquals(0.018f, low.position.y, 1e-4f)
        assertEquals(0f, high.presence, 1e-4f)
        assertEquals(0f, high.scale.x, 1e-4f)
        assertEquals(low.presence, end.presence, 1e-4f)
        assertEquals(0f, length(low.position - end.position), 1e-4f)
        assertEquals(sin(low.yawRadians), sin(end.yawRadians), 1e-4f)
        assertEquals(cos(low.yawRadians), cos(end.yawRadians), 1e-4f)
    }

    @Test
    fun `scalar Catmull-Rom positionAt matches vector formulation across the loop`() {
        val kf = flight.keyframes
        val kfSec = flight.keyframeSeconds
        for (i in 0..1200) {
            val seconds = flight.durationSeconds * i / 1200f
            val phase = seconds.mod(flight.durationSeconds) / kfSec
            val seg = kotlin.math.floor(phase).toInt()
            val t = phase - seg
            val a = kf[(seg - 1).mod(kf.size)]
            val b = kf[seg % kf.size]
            val c = kf[(seg + 1) % kf.size]
            val d = kf[(seg + 2) % kf.size]
            val ref = b + ((c - a) + ((a * 2f - b * 5f + c * 4f - d) +
                (b * 3f - c * 3f + d - a) * t) * t) * (0.5f * t)
            val got = flight.positionAt(seconds)
            assertEquals("x at $seconds", ref.x, got.x, 1e-4f)
            assertEquals("y at $seconds", ref.y, got.y, 1e-4f)
            assertEquals("z at $seconds", ref.z, got.z, 1e-4f)
        }
    }
}
