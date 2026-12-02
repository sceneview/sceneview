package io.github.sceneview.geometries

import dev.romainguy.kotlin.math.cross
import dev.romainguy.kotlin.math.dot
import dev.romainguy.kotlin.math.length
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class TubeCapacityTest {
    private val points = List(8) { Position(it.toFloat(), 0f, 0f) }

    @Test
    fun `vertex and index counts cover per-point radii and every cap style`() {
        for (count in listOf(2, 3, 8)) for (segments in listOf(3, 8, 12)) {
            for (closed in listOf(false, true)) for (style in Tube.CapStyle.entries) {
                val path = points.take(count)
                for (radii in listOf(null, List(count) { 0.05f + it * 0.02f })) {
                    val vertices = Tube.getVertices(
                        path, radialSegments = segments, closed = closed,
                        capStyle = style, radii = radii,
                    )
                    val indices = Tube.getIndices(count, segments, closed, style).single()
                    val capVertices = if (closed) 0 else when (style) {
                        Tube.CapStyle.None -> 0
                        Tube.CapStyle.Flat -> 2 * (segments + 2)
                        Tube.CapStyle.Round -> 2 * (Tube.roundCapRings(segments) + 1) * (segments + 1)
                    }
                    val capIndices = if (closed) 0 else when (style) {
                        Tube.CapStyle.None -> 0
                        Tube.CapStyle.Flat -> 2 * segments * 3
                        Tube.CapStyle.Round -> 2 * Tube.roundCapRings(segments) * segments * 6
                    }
                    assertEquals((count + if (closed) 1 else 0) * (segments + 1) + capVertices, vertices.size)
                    assertEquals((if (closed) count else count - 1) * segments * 6 + capIndices, indices.size)
                    assertTrue(indices.all { it in vertices.indices })
                }
            }
        }
    }

    @Test
    fun `short and long radii lists are rejected with every cap style`() {
        for (style in Tube.CapStyle.entries) for (closed in listOf(false, true)) {
            for (size in listOf(0, points.size - 1, points.size + 1)) {
                val error = assertThrows(IllegalArgumentException::class.java) {
                    Tube.getVertices(points, closed = closed, capStyle = style, radii = List(size) { 0.1f })
                }
                assertEquals("Tube radii must match points", error.message)
            }
        }
    }

    @Test
    fun `appending within capacity reuses both GPU buffer identities through production allocator`() {
        for (style in Tube.CapStyle.entries) for (closed in listOf(false, true)) {
            val capacity = points.size
            fun layout(count: Int, reserved: Int) = GeometryBufferLayout.of(
                Tube.getVertices(
                    points.take(count), closed = closed, capStyle = style,
                    radii = List(count) { 0.1f + it * 0.01f }, capacity = reserved,
                ),
                Tube.getIndices(count, closed = closed, capStyle = style, capacity = reserved),
            )
            val original = Any() to Any() // Fake vertex / index GPU handles, without Filament JNI.
            val allocation = GeometryBufferAllocation(layout(2, capacity), original)
            var allocations = 0
            var uploads = 0
            for (count in (2..capacity) + (capacity downTo 2)) {
                allocation.update(
                    layout(count, capacity),
                    upload = { buffers ->
                        assertSame(original.first, buffers.first)
                        assertSame(original.second, buffers.second)
                        uploads++
                    },
                    allocate = { allocations++; Any() to Any() },
                    onReplaced = { _, _ -> error("An append under capacity replaced buffers") },
                )
                assertSame(original.first, allocation.buffers.first)
                assertSame(original.second, allocation.buffers.second)
            }
            assertEquals(0, allocations)
            assertEquals(2 * (capacity - 1), uploads)
            // Reserving more than the old capacity must really take the allocation branch.
            allocation.update(
                layout(capacity, capacity * 2),
                upload = { error("Larger capacity cannot fit the original buffers") },
                allocate = { allocations++; Any() to Any() },
                onReplaced = { previous, current ->
                    assertSame(original, previous)
                    assertNotSame(previous.first, current.first)
                    assertNotSame(previous.second, current.second)
                },
            )
            assertEquals(1, allocations)
        }
    }

    @Test
    fun `legacy overloads equal new flat and none overloads`() {
        listOf(false, true).forEach { closed ->
            listOf(false, true).forEach { caps ->
                @Suppress("DEPRECATION")
                val oldVertices = Tube.getVertices(points, 0.2f, 7, closed, caps)
                val style = if (caps) Tube.CapStyle.Flat else Tube.CapStyle.None
                assertEquals(
                    oldVertices,
                    Tube.getVertices(points, 0.2f, 7, closed, style, null, 0),
                )
                @Suppress("DEPRECATION")
                val oldIndices = Tube.getIndices(points.size, 7, closed, caps)
                assertEquals(oldIndices, Tube.getIndices(points.size, 7, closed, style, 0))
            }
        }
    }

    @Test
    fun `uniform per-point radii equal scalar radius`() {
        val scalar = Tube.getVertices(points, 0.2f, 8, false, Tube.CapStyle.Flat)
        val perPoint = Tube.getVertices(
            points, 0.2f, 8, false, Tube.CapStyle.Flat, List(points.size) { 0.2f }
        )
        assertEquals(scalar, perPoint)
    }

    @Test
    fun `per-point radii set ring distance and cone normal slope`() {
        val radii = List(points.size) { 0.1f + it * 0.1f }
        val segments = 8
        val vertices = Tube.getVertices(
            points, radialSegments = segments, capStyle = Tube.CapStyle.None, radii = radii
        )
        val tangent = Position(x = 1f)
        points.indices.forEach { i ->
            for (j in 0..segments) {
                val vertex = vertices[i * (segments + 1) + j]
                val normal = requireNotNull(vertex.normal)
                assertEquals(radii[i], length(vertex.position - points[i]), 1e-4f)
                assertEquals(1f, length(normal), 1e-4f)
                assertEquals(-0.1f / sqrt(1.01f), dot(normal, tangent), 1e-4f)
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `radii count must match points`() {
        Tube.getVertices(points, radii = listOf(0.1f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `radii must be non-negative`() {
        Tube.getVertices(points, radii = List(points.size) { if (it == 2) -0.1f else 0.1f })
    }

    @Test
    fun `a negative or NaN uniform radius still sweeps as before radii existed`() {
        // Only the new `radii` input is validated: the legacy `radius` path never threw.
        val expected = Tube.getVertices(points, radius = 0.05f).size
        assertEquals(expected, Tube.getVertices(points, radius = -0.05f).size)
        assertEquals(expected, Tube.getVertices(points, radius = Float.NaN).size)
    }

    @Test
    fun `the flat-cap flag maps onto a cap style without flattening round caps`() {
        assertEquals(Tube.CapStyle.Flat, Tube.legacyCapStyle(true))
        assertEquals(Tube.CapStyle.None, Tube.legacyCapStyle(false))
        assertEquals(Tube.CapStyle.Round, Tube.legacyCapStyle(true, Tube.CapStyle.Round))
        assertEquals(Tube.CapStyle.None, Tube.legacyCapStyle(false, Tube.CapStyle.Round))
        assertEquals(Tube.CapStyle.Flat, Tube.legacyCapStyle(true, Tube.CapStyle.None))
        assertEquals(Tube.CapStyle.None, Tube.legacyCapStyle(false, Tube.CapStyle.None))
    }

    @Test
    fun `any positive capacity is reserved, zero is exact, in build and update alike`() {
        // One rule for Builder.capacity and Tube.update: a positive value at or below the point
        // count still asks for the reserved layout, sized to the point count.
        assertTrue(Tube.isExplicitCapacityRequest(1))
        assertTrue(Tube.isExplicitCapacityRequest(16))
        assertFalse(Tube.isExplicitCapacityRequest(0))
        assertTrue(Tube.isCapacityExplicit(false, 2))
        assertEquals(5, Tube.grownCapacity(5, 5, 2, explicit = true))
        // The reserved layout puts the caps first, so it differs from the exact one.
        val exact = Tube.getIndices(points.size, capStyle = Tube.CapStyle.Flat)
        val reserved = Tube.getIndices(points.size, capStyle = Tube.CapStyle.Flat, capacity = 2)
        assertEquals(exact.single().size, reserved.single().size)
        assertTrue(exact != reserved)
    }

    @Test
    fun `round caps use endpoint radius and sphere normals`() {
        val segments = 12
        val radii = List(points.size) { 0.1f + it * 0.02f }
        val vertices = Tube.getVertices(
            points, radialSegments = segments, capStyle = Tube.CapStyle.Round, radii = radii
        )
        assertEquals(4, Tube.roundCapRings(segments))
        val bodyCount = points.size * (segments + 1)
        val capSize = (Tube.roundCapRings(segments) + 1) * (segments + 1)
        listOf(0 to points.first(), capSize to points.last()).forEach { (offset, center) ->
            vertices.subList(bodyCount + offset, bodyCount + offset + capSize).forEach { vertex ->
                val expectedRadius = if (offset == 0) radii.first() else radii.last()
                val normal = requireNotNull(vertex.normal)
                assertEquals(expectedRadius, length(vertex.position - center), 1e-4f)
                assertEquals(1f, length(normal), 1e-4f)
                assertTrue(dot(normal, vertex.position - center) > 0f)
            }
        }
        assertEquals(points.first().x - radii.first(), vertices[bodyCount + capSize - 1].position.x, 1e-4f)
        assertEquals(points.last().x + radii.last(), vertices.last().position.x, 1e-4f)
    }

    @Test
    fun `round cap equators match tapered body end rings`() {
        val segments = 12
        val taperedPoints = points.take(5)
        val radii = listOf(0.35f, 0.24f, 0.2f, 0.16f, 0.08f)
        val vertices = Tube.getVertices(
            taperedPoints,
            radialSegments = segments,
            capStyle = Tube.CapStyle.Round,
            radii = radii,
        )
        val stride = segments + 1
        val bodyCount = taperedPoints.size * stride
        val capSize = (Tube.roundCapRings(segments) + 1) * stride
        listOf(0 to 0, taperedPoints.lastIndex to capSize).forEach { (bodyRing, capOffset) ->
            for (j in 0..segments) {
                val body = vertices[bodyRing * stride + j]
                val cap = vertices[bodyCount + capOffset + j]
                assertVectorEquals(body.position, cap.position)
                assertVectorEquals(requireNotNull(body.normal), requireNotNull(cap.normal))
            }
        }
    }

    @Test
    fun `coincident points with round caps stay finite on a sphere`() {
        val point = Position(2f, 3f, 4f)
        Tube.getVertices(
            listOf(point, point), radius = 0.3f, radialSegments = 12,
            capStyle = Tube.CapStyle.Round,
        ).forEachIndexed { index, vertex ->
            val normal = requireNotNull(vertex.normal)
            val uv = requireNotNull(vertex.uvCoordinate)
            assertTrue(
                "vertex $index has non-finite position ${vertex.position}",
                vertex.position.x.isFinite() && vertex.position.y.isFinite() && vertex.position.z.isFinite(),
            )
            assertTrue(normal.x.isFinite() && normal.y.isFinite() && normal.z.isFinite())
            assertTrue(uv.x.isFinite() && uv.y.isFinite())
            assertEquals(0.3f, length(vertex.position - point), 1e-4f)
        }
    }

    @Test
    fun `capacity keeps indices and buffer layout stable`() {
        val capacity = 8
        val segmentCount = 9
        val baselineVertices = Tube.getVertices(
            points.take(2), radialSegments = segmentCount, capStyle = Tube.CapStyle.Round,
            capacity = capacity,
        )
        val baselineIndices = Tube.getIndices(
            2, segmentCount, capStyle = Tube.CapStyle.Round, capacity = capacity
        )
        val baselineLayout = GeometryBufferLayout.of(baselineVertices, baselineIndices)
        for (count in 2..points.size) {
            val vertices = Tube.getVertices(
                points.take(count), radialSegments = segmentCount,
                capStyle = Tube.CapStyle.Round, capacity = capacity,
            )
            val indices = Tube.getIndices(
                count, segmentCount, capStyle = Tube.CapStyle.Round, capacity = capacity
            )
            assertEquals(baselineVertices.size, vertices.size)
            assertEquals(baselineIndices, indices)
            assertEquals(baselineLayout, GeometryBufferLayout.of(vertices, indices))
            assertFalse(requiresBufferRebuild(baselineVertices, baselineIndices, vertices, indices))
            val liveCount = Tube.liveIndexCount(count, segmentCount, false, Tube.CapStyle.Round)
            assertTrue(liveCount <= indices.single().size)
            indices.single().take(liveCount).forEach { assertTrue(it in vertices.indices) }
            val stride = segmentCount + 1
            for (ring in count until capacity) {
                vertices.subList(ring * stride, (ring + 1) * stride).forEach {
                    assertEquals(points[count - 1], it.position)
                }
            }
        }
    }

    @Test
    fun `padding does not enlarge the live bounding box`() {
        val count = 4
        val capacity = 8
        val segments = 9
        val vertices = Tube.getVertices(
            points.take(count), radialSegments = segments,
            capStyle = Tube.CapStyle.Round, capacity = capacity,
        )
        val stride = segments + 1
        val capBase = capacity * stride
        val live = vertices.take(count * stride) + vertices.drop(capBase)
        fun bounds(source: List<Geometry.Vertex>) = listOf(
            source.minOf { it.position.x }, source.maxOf { it.position.x },
            source.minOf { it.position.y }, source.maxOf { it.position.y },
            source.minOf { it.position.z }, source.maxOf { it.position.z },
        )
        assertEquals(bounds(live), bounds(vertices))
    }

    @Test
    fun `capacity growth doubles only explicit allocations`() {
        assertEquals(9, Tube.grownCapacity(9, 6, 6, explicit = false))
        assertEquals(12, Tube.grownCapacity(9, 6, 6, explicit = true))
        assertEquals(15, Tube.grownCapacity(9, 6, 15, explicit = true))
        assertEquals(8, Tube.grownCapacity(4, 8, 4, explicit = true))
    }

    @Test
    fun `zero capacity request keeps exact allocation mode`() {
        val currentCapacity = 4
        val largerPointCount = 5
        val largerExplicit = Tube.isExplicitCapacityRequest(0)
        assertFalse(largerExplicit)
        assertEquals(
            largerPointCount,
            Tube.grownCapacity(largerPointCount, currentCapacity, 0, largerExplicit),
        )

        val sameExplicit = Tube.isExplicitCapacityRequest(0)
        assertFalse(sameExplicit)
        assertEquals(
            currentCapacity,
            Tube.grownCapacity(currentCapacity, currentCapacity, 0, sameExplicit),
        )
    }

    @Test
    fun `exact allocation shrinks with the path instead of padding it`() {
        // A tube built at exact size that loses points must not keep the larger buffers: its
        // indices use the exact layout, which has no padding rings (GeometryUploadBackPressureTest).
        val explicit = Tube.isCapacityExplicit(false, 0)
        assertFalse(explicit)
        assertEquals(8, Tube.grownCapacity(8, 11, 0, explicit))
        val points = List(8) { Position(it.toFloat(), 0f, 0f) }
        assertEquals(
            Tube.getVertices(points, capStyle = Tube.CapStyle.Flat).size,
            Tube.getVertices(
                points, capStyle = Tube.CapStyle.Flat,
                capacity = Tube.grownCapacity(8, 11, 0, explicit),
            ).size,
        )
    }

    @Test
    fun `explicit allocation stays explicit after zero capacity request`() {
        val currentCapacity = 8
        val pointCount = 9
        val remainsExplicit = Tube.isCapacityExplicit(true, 0)
        assertTrue(remainsExplicit)
        assertEquals(
            16,
            Tube.grownCapacity(pointCount, currentCapacity, 0, remainsExplicit),
        )
    }

    @Test
    fun `closed capacity repeats the seam and draws exactly live segments`() {
        val loop = listOf(
            Position(1f, 0f, 0f), Position(0f, 1f, 0f),
            Position(-1f, 0f, 0f), Position(0f, -1f, 0f),
        )
        val segments = 6
        val vertices = Tube.getVertices(
            loop, radialSegments = segments, closed = true,
            capStyle = Tube.CapStyle.None, capacity = 8,
        )
        val stride = segments + 1
        assertEquals(
            vertices.subList(0, stride).map { it.position },
            vertices.subList(loop.size * stride, (loop.size + 1) * stride).map { it.position },
        )
        assertEquals(
            loop.size * segments * 6,
            Tube.liveIndexCount(loop.size, segments, true, Tube.CapStyle.None),
        )
    }

    @Test
    fun `all live round-cap triangles wind outward`() {
        val segments = 8
        val live = points.take(4)
        val vertices = Tube.getVertices(
            live, radialSegments = segments, capStyle = Tube.CapStyle.Round, capacity = 7
        )
        val indices = Tube.getIndices(
            live.size, segments, capStyle = Tube.CapStyle.Round, capacity = 7
        ).single().take(Tube.liveIndexCount(live.size, segments, false, Tube.CapStyle.Round))
        var checked = 0
        for (i in indices.indices step 3) {
            val a = vertices[indices[i]]
            val b = vertices[indices[i + 1]]
            val c = vertices[indices[i + 2]]
            val geometric = cross(b.position - a.position, c.position - a.position)
            if (length(geometric) < 1e-8f) continue
            val normal = normalize(a.normal!! + b.normal!! + c.normal!!)
            assertTrue("triangle $i winds inward", dot(normalize(geometric), normal) > 0f)
            checked++
        }
        assertTrue(checked > 0)
    }


    private fun assertVectorEquals(expected: Position, actual: Position) {
        assertEquals(expected.x, actual.x, 1e-5f)
        assertEquals(expected.y, actual.y, 1e-5f)
        assertEquals(expected.z, actual.z, 1e-5f)
    }
}
