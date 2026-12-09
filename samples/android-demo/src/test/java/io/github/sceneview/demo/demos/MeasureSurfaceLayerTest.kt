package io.github.sceneview.demo.demos

import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.rotation
import dev.romainguy.kotlin.math.times
import io.github.sceneview.demo.demos.internal.LivePlane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The pure parts of Measure's surface layer: the ring's mesh, its tilt and the planes' fingerprint. */
class MeasureSurfaceLayerTest {
    @Test fun `the ring is a closed band of quads, the disc a fan`() {
        val ring = MeasureSurfaceLayer.annulus(0.8f, 1f)
        assertEquals(96, ring.vertexCount)
        assertEquals(48 * 2, ring.triangleCount)
        val disc = MeasureSurfaceLayer.annulus(0f, 0.8f)
        assertEquals(49, disc.vertexCount)
        assertEquals(48, disc.triangleCount)
    }

    @Test fun `the ring is turned from lying flat onto the surface it aims at`() {
        listOf(Float3(0f, 1f, 0f), Float3(0f, 0f, 1f), Float3(1f, 0f, 0f), Float3(0f, -1f, 0f), Float3(0.6f, 0.8f, 0f)).forEach { n ->
            val q = MeasureSurfaceLayer.rotationFromUp(n)
            val up = (rotation(q) * dev.romainguy.kotlin.math.Float4(0f, 1f, 0f, 0f)).xyz
            assertEquals(n.x, up.x, 1e-4f)
            assertEquals(n.y, up.y, 1e-4f)
            assertEquals(n.z, up.z, 1e-4f)
        }
    }

    @Test fun `a plane growing by a few centimetres changes the fingerprint, jitter does not`() {
        val a = LivePlane(1, LivePlane.Kind.Floor, floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f))
        val jitter = LivePlane(1, LivePlane.Kind.Floor, floatArrayOf(0.001f, 0f, 0f, 1.001f, 0f, 0f, 1f, 0f, 1.001f))
        val grown = LivePlane(1, LivePlane.Kind.Floor, floatArrayOf(0f, 0f, 0f, 1.2f, 0f, 0f, 1.2f, 0f, 1.2f))
        val base = MeasureSurfaceLayer.planesSignature(listOf(a))
        assertEquals(base, MeasureSurfaceLayer.planesSignature(listOf(jitter)))
        assertNotEquals(base, MeasureSurfaceLayer.planesSignature(listOf(grown)))
    }
}
