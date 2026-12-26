package io.github.sceneview.demo.demos.internal.model

import io.github.sceneview.demo.demos.internal.DenseCloud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** The Photo layer's faces ([SplatFaces]): from outside, a room's ceiling and near walls go, as the model's. */
class SplatFacesTest {
    @Test
    fun `seen from above a corner, the ceiling and the two near walls go, the floor and far walls stay`() {
        for (yawDegrees in listOf(0f, 30f, -55f)) {
            val room = room(yawDegrees)
            val faces = SplatFaces.of(SurfelSplats.of(room.cloud))
            // Up and out past the room's corner at its low u and low v: the dollhouse view.
            val (ex, ez) = toWorld(yawDegrees, -3f, -3f)
            assertEquals("faces drawn at $yawDegrees°", setOf(Kind.Floor, Kind.FarU, Kind.FarV), drawn(room, faces, ex, 4f, ez))
        }
    }

    @Test
    fun `from above the middle every wall stays and only the ceiling goes`() {
        val room = room(20f)
        val faces = SplatFaces.of(SurfelSplats.of(room.cloud))
        val (ex, ez) = toWorld(20f, 0f, 0f)
        assertEquals(Kind.entries.toSet() - Kind.Ceiling, drawn(room, faces, ex, 6f, ez))
        assertNull("every face is the whole cloud: no filter", faces.shown(SplatFaces.ALL))
    }

    @Test
    fun `splats with no normal are drawn from everywhere`() {
        val cloud = DenseCloud(
            positions = floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f),
            colors = intArrayOf(0xFF808080.toInt(), 0xFF808080.toInt()),
        )
        val faces = SplatFaces.of(SurfelSplats.of(cloud))
        assertNull(faces.shown(faces.visible(0f, -10f, 0f)))
    }

    @Test
    fun `a face comes or goes only once the eye is clearly past its plane`() {
        val room = room(0f)
        val faces = SplatFaces.of(SurfelSplats.of(room.cloud))
        val nearU = 1 shl 0 // +U: the wall at u = -2, facing into the room
        val inside = faces.visible(-1.9f, 1.3f, 0f)
        assertEquals(nearU, inside and nearU)
        // Just outside the wall's plane: too close to call, the wall stays as it was drawn.
        val hovering = faces.visible(-2.05f, 1.3f, 0f, was = inside)
        assertEquals(nearU, hovering and nearU)
        assertEquals("hovering back and forth on the plane changes nothing", hovering, faces.visible(-1.97f, 1.3f, 0f, was = hovering))
        // Well past it: the wall goes, and it takes as much to bring it back.
        val outside = faces.visible(-2.3f, 1.3f, 0f, was = hovering)
        assertEquals(0, outside and nearU)
        assertEquals(0, faces.visible(-1.95f, 1.3f, 0f, was = outside) and nearU)
        assertEquals(nearU, faces.visible(-1.7f, 1.3f, 0f, was = outside) and nearU)
    }

    @Test
    fun `a splat's normal is its rotation applied to +Z`() {
        val q = FloatArray(4)
        val n = FloatArray(3)
        SurfelSplats.rotationToNormal(0.3f, -0.8f, 0.52f, q, 0)
        SplatFaces.normalOf(q, 0, n, 0)
        val len = kotlin.math.sqrt(0.3f * 0.3f + 0.8f * 0.8f + 0.52f * 0.52f)
        assertEquals(0.3f / len, n[0], 1e-5f)
        assertEquals(-0.8f / len, n[1], 1e-5f)
        assertEquals(0.52f / len, n[2], 1e-5f)
    }

    private enum class Kind { Floor, Ceiling, NearU, FarU, NearV, FarV }

    private class Room(val cloud: DenseCloud, val kinds: List<Kind>)

    /** The surfaces of [room] drawn, in whole or in part, from the eye at ([x], [y], [z]): splat `i` is surfel `i`. */
    private fun drawn(room: Room, faces: SplatFaces, x: Float, y: Float, z: Float): Set<Kind> {
        val shown = faces.shown(faces.visible(x, y, z))
        return room.kinds.filterIndexed { i, _ -> shown == null || shown[i] }.toSet()
    }

    /**
     * A 4 × 3 m room, 2.6 m high, turned [yawDegrees] about Y: its six surfaces as surfels every
     * 20 cm with inward normals (as a scan fuses them), no two at the same spot.
     */
    private fun room(yawDegrees: Float): Room {
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val kinds = ArrayList<Kind>()
        fun add(kind: Kind, u: Float, y: Float, v: Float, nu: Float, ny: Float, nv: Float) {
            val (x, z) = toWorld(yawDegrees, u, v)
            val (nx, nz) = toWorld(yawDegrees, nu, nv)
            positions += listOf(x, y, z)
            normals += listOf(nx, ny, nz)
            kinds += kind
        }
        val us = (0..20).map { -2f + it * 0.2f }
        val vs = (0..15).map { -1.5f + it * 0.2f }
        val ys = (0..12).map { 0.1f + it * 0.2f }
        val wallUs = (0..18).map { -1.8f + it * 0.2f }
        val wallVs = (0..13).map { -1.3f + it * 0.2f }
        for (u in us) for (v in vs) {
            add(Kind.Floor, u, 0f, v, 0f, 1f, 0f)
            add(Kind.Ceiling, u, 2.6f, v, 0f, -1f, 0f)
        }
        for (v in wallVs) for (y in ys) {
            add(Kind.NearU, -2f, y, v, 1f, 0f, 0f)
            add(Kind.FarU, 2f, y, v, -1f, 0f, 0f)
        }
        for (u in wallUs) for (y in ys) {
            add(Kind.NearV, u, y, -1.5f, 0f, 0f, 1f)
            add(Kind.FarV, u, y, 1.5f, 0f, 0f, -1f)
        }
        val count = kinds.size
        return Room(
            DenseCloud(
                positions = positions.toFloatArray(),
                colors = IntArray(count) { 0xFF808080.toInt() },
                normals = normals.toFloatArray(),
            ),
            kinds,
        )
    }

    private fun toWorld(yawDegrees: Float, u: Float, v: Float): Pair<Float, Float> {
        val yaw = Math.toRadians(yawDegrees.toDouble())
        val c = cos(yaw).toFloat()
        val s = sin(yaw).toFloat()
        return (u * c - v * s) to (u * s + v * c)
    }
}
