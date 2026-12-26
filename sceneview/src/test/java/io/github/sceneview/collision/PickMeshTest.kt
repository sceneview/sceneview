package io.github.sceneview.collision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** The rays and triangles behind `ModelNode.onPartTap`: which part of a model is under a finger. */
class PickMeshTest {

    private val identity = matrix()

    /** Column-major scale, then turn around Y, then translation. */
    private fun matrix(
        x: Double = 0.0, y: Double = 0.0, z: Double = 0.0,
        scaleX: Double = 1.0, scaleY: Double = 1.0, scaleZ: Double = 1.0,
        degreesY: Double = 0.0,
    ): FloatArray {
        val c = cos(degreesY * PI / 180)
        val s = sin(degreesY * PI / 180)
        return doubleArrayOf(
            c * scaleX, 0.0, -s * scaleX, 0.0,
            0.0, scaleY, 0.0, 0.0,
            s * scaleZ, 0.0, c * scaleZ, 0.0,
            x, y, z, 1.0,
        ).map { it.toFloat() }.toFloatArray()
    }

    /** Down -Z from z = 10, at x and y: what a camera in front of the model sees there. */
    private fun ray(x: Double, y: Double, z: Double = 10.0) = PickRay(x, y, z, 0.0, 0.0, -1.0)

    /** A square of side 1 around (x, y) at z, facing +Z. */
    private fun square(x: Float, y: Float, z: Float) = floatArrayOf(
        x - 0.5f, y - 0.5f, z, x + 0.5f, y - 0.5f, z, x + 0.5f, y + 0.5f, z, x - 0.5f, y + 0.5f, z,
    )

    private val squareIndices = intArrayOf(0, 1, 2, 0, 2, 3)

    private fun squareMesh(x: Float, y: Float, z: Float) = PickMesh.of(square(x, y, z), squareIndices)!!

    private fun assertClose(expected: Double, actual: Double, within: Double = 1e-4) =
        assertTrue("expected $expected, was $actual", abs(expected - actual) <= within)

    @Test
    fun aRayMeetsTheSquareItCrossesAndMissesTheOther() {
        val left = squareMesh(-1f, 0f, 0f)
        val right = squareMesh(1f, 0f, 2f)
        assertClose(10.0, left.distance(ray(-1.0, 0.0), identity, cullBackFaces = true))
        assertEquals(PickMesh.MISS, right.distance(ray(-1.0, 0.0), identity, cullBackFaces = true), 0.0)
        assertClose(8.0, right.distance(ray(1.0, 0.0), identity, cullBackFaces = true))
        // Between the two, inside the box of the whole model: neither is under the finger.
        assertEquals(PickMesh.MISS, left.distance(ray(0.0, 0.0), identity, cullBackFaces = true), 0.0)
        assertEquals(PickMesh.MISS, right.distance(ray(0.0, 0.0), identity, cullBackFaces = true), 0.0)
    }

    @Test
    fun theSeamOfTwoTrianglesHasNoGap() {
        val mesh = squareMesh(0f, 0f, 0f)
        for (i in -49..49) assertClose(10.0, mesh.distance(ray(i / 100.0, i / 100.0), identity, cullBackFaces = true))
    }

    @Test
    fun aSingleSidedTriangleIsNotSeenFromBehind() {
        val mesh = squareMesh(0f, 0f, 0f)
        val behind = PickRay(0.0, 0.0, -10.0, 0.0, 0.0, 1.0)
        assertEquals(PickMesh.MISS, mesh.distance(behind, identity, cullBackFaces = true), 0.0)
        assertClose(10.0, mesh.distance(behind, identity, cullBackFaces = false))
    }

    @Test
    fun aMirroredPartKeepsItsFront() {
        val mesh = squareMesh(1f, 0f, 0f)
        assertClose(10.0, mesh.distance(ray(-1.0, 0.0), matrix(scaleX = -1.0), cullBackFaces = true))
    }

    @Test
    fun aMovedTurnedAndScaledPartIsMetWhereItIsDrawnAndInWorldDistance() {
        val mesh = squareMesh(0f, 0f, 1f)
        // One centimetre a unit, turned by 90 degrees: its front, on +Z, now faces +X.
        val world = matrix(x = 3.0, y = 2.0, scaleX = 0.01, scaleY = 0.01, scaleZ = 0.01, degreesY = 90.0)
        val fromTheRight = PickRay(5.0, 2.002, 0.003, -1.0, 0.0, 0.0)
        assertClose(1.99, mesh.distance(fromTheRight, world, cullBackFaces = true))
        assertEquals(PickMesh.MISS, mesh.distance(ray(0.0, 0.0), world, cullBackFaces = true), 0.0)
    }

    @Test
    fun aPartFlattenedToNothingIsNotMet() {
        val mesh = squareMesh(0f, 0f, 0f)
        assertEquals(PickMesh.MISS, mesh.distance(ray(0.0, 0.0), matrix(scaleX = 0.0), cullBackFaces = false), 0.0)
    }

    @Test
    fun nothingPastTheDistanceAskedIsMet() {
        val mesh = squareMesh(0f, 0f, 0f)
        assertEquals(PickMesh.MISS, mesh.distance(ray(0.0, 0.0), identity, cullBackFaces = true, maxDistance = 9.0), 0.0)
        assertClose(10.0, mesh.distance(ray(0.0, 0.0), identity, cullBackFaces = true, maxDistance = 11.0))
    }

    @Test
    fun trianglesWithoutIndicesFollowEachOther() {
        val corners = square(0f, 0f, 0f).let { s -> squareIndices.flatMap { v -> List(3) { s[v * 3 + it] } } }
        val mesh = PickMesh.of(corners.toFloatArray(), indices = null)!!
        assertEquals(2, mesh.triangleCount)
        assertClose(10.0, mesh.distance(ray(0.2, -0.3), identity, cullBackFaces = true))
    }

    /** A ball of [rings] by twice as many sectors, its front outside. */
    private fun ball(rings: Int): Pair<FloatArray, IntArray> {
        val sectors = rings * 2
        val positions = FloatArray((rings + 1) * (sectors + 1) * 3)
        var at = 0
        for (r in 0..rings) for (s in 0..sectors) {
            val polar = PI * r / rings
            val around = 2 * PI * s / sectors
            positions[at++] = (sin(polar) * cos(around)).toFloat()
            positions[at++] = cos(polar).toFloat()
            positions[at++] = (-sin(polar) * sin(around)).toFloat()
        }
        val indices = ArrayList<Int>()
        for (r in 0 until rings) for (s in 0 until sectors) {
            val a = r * (sectors + 1) + s
            val b = a + sectors + 1
            indices += listOf(a, b, a + 1, a + 1, b, b + 1)
        }
        return positions to indices.toIntArray()
    }

    @Test
    fun aBallIsMetOnItsNearSideWhereverTheRayComesFrom() {
        val random = Random(4386)
        // 20 201 vertices take short indices, 80 401 do not fit them.
        for (rings in listOf(100, 200)) {
            val (positions, indices) = ball(rings)
            val mesh = PickMesh.of(positions, indices)!!
            assertEquals(indices.size / 3, mesh.triangleCount)
            repeat(200) {
                val from = randomDirection(random).map { it * 5 }
                val to = randomDirection(random).map { it * 0.5 }
                val direction = List(3) { to[it] - from[it] }
                val length = sqrt(direction.sumOf { it * it })
                val (dx, dy, dz) = direction.map { it / length }
                val ray = PickRay(from[0], from[1], from[2], dx, dy, dz)
                val half = from[0] * dx + from[1] * dy + from[2] * dz
                val expected = -half - sqrt(half * half - 24)
                // The flat triangles lie at most this far inside the ball.
                assertClose(expected, mesh.distance(ray, identity, cullBackFaces = true), within = 1e-2)
            }
        }
    }

    private fun randomDirection(random: Random): List<Double> {
        while (true) {
            val v = List(3) { random.nextDouble(-1.0, 1.0) }
            val length = sqrt(v.sumOf { it * it })
            if (length in 0.1..1.0) return v.map { it / length }
        }
    }

    @Test
    fun aSixteenBitPositionIsCloseEnoughOnAThingOfFourMetres() {
        val mesh = PickMesh.of(
            floatArrayOf(-2f, -2f, 1.2345f, 2f, -2f, 1.2345f, 2f, 2f, 1.2345f, -2f, 2f, -1f), squareIndices,
        )!!
        assertClose(8.7655, mesh.distance(ray(1.9, -1.9), identity, cullBackFaces = true), within = 4.0 / 65535)
    }

    @Test
    fun aSkinnedPartIsMetWhereItsJointsPutIt() {
        // A strip along X: its left end follows joint 0, its right one joint 200.
        val positions = floatArrayOf(-1f, -0.5f, 0f, 1f, -0.5f, 0f, 1f, 0.5f, 0f, -1f, 0.5f, 0f)
        val joints = FloatArray(16) { if (it % 4 == 1) 200f else 0f }
        val weights = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 0f)
        val mesh = PickMesh.of(positions, squareIndices, joints, weights)!!
        assertTrue(mesh.isSkinned)

        val atRest = FloatArray(201 * 16) { identity[it % 16] }
        assertClose(10.0, mesh.distanceSkinned(ray(0.9, 0.0), atRest))
        // Its right end lifted by 5: the strip climbs, and leaves where it was.
        val lifted = atRest.copyOf().also { matrix(y = 5.0).copyInto(it, 200 * 16) }
        assertEquals(PickMesh.MISS, mesh.distanceSkinned(ray(0.9, 0.0), lifted), 0.0)
        assertClose(10.0, mesh.distanceSkinned(ray(0.9, 4.75), lifted))
        assertClose(10.0, mesh.distanceSkinned(ray(0.0, 2.5), lifted), within = 1e-2)
        // Drawn without its skin, by a node that has none, it is where it was modelled.
        assertClose(10.0, mesh.distance(ray(0.9, 0.0), identity, cullBackFaces = true))
    }

    @Test
    fun aMeshWithoutJointsIsNotSkinned() {
        val mesh = squareMesh(0f, 0f, 0f)
        assertTrue(!mesh.isSkinned)
        assertEquals(PickMesh.MISS, mesh.distanceSkinned(ray(0.0, 0.0), identity), 0.0)
    }

    @Test
    fun jointMatricesUndoTheBindPose() {
        val world = matrix(x = 3.0, y = 1.0, degreesY = 90.0)
        val bind = matrix(x = -1.0)
        // The point the joint was bound at, (1, 0, 0), goes where the joint is.
        val moved = PickMesh.jointMatrices(world, bind)
        val point = List(3) { moved[it] * 1.0 + moved[12 + it] }
        assertClose(3.0, point[0])
        assertClose(1.0, point[1])
        assertClose(0.0, point[2])
        assertTrue(PickMesh.jointMatrices(world, null) === world)
    }

    @Test
    fun whatIsNotAMeshIsRefused() {
        assertNull(PickMesh.of(FloatArray(0), null))
        assertNull(PickMesh.of(square(0f, 0f, 0f), intArrayOf(0, 1)))
        assertNull(PickMesh.of(square(0f, 0f, 0f), intArrayOf(0, 1, 4)))
        assertNull(PickMesh.of(square(0f, 0f, Float.NaN), squareIndices))
        assertNotNull(PickMesh.of(square(0f, 0f, 0f), squareIndices))
    }

    @Test
    fun aBoxIsEnteredOnItsNearSide() {
        val box = doubleArrayOf(-1.0, -1.0, -1.0, 1.0, 1.0, 1.0)
        assertClose(9.0, ray(0.5, 0.5).boxEntry(box))
        assertEquals(PickMesh.MISS, ray(1.5, 0.5).boxEntry(box), 0.0)
        assertEquals(0.0, ray(0.5, 0.5, z = 0.0).boxEntry(box), 0.0)
        assertEquals(PickMesh.MISS, ray(0.5, 0.5, z = -2.0).boxEntry(box), 0.0)
    }

    @Test
    fun aBoxFollowsEveryMatrixThatMovesIt() {
        val box = doubleArrayOf(0.0, 0.0, 0.0, 1.0, 2.0, 3.0)
        val turned = PickMesh.movedBox(box, matrix(x = 10.0, degreesY = 90.0))
        listOf(10.0, 0.0, -1.0, 13.0, 2.0, 0.0).forEachIndexed { i, expected -> assertClose(expected, turned[i]) }
        val spread = PickMesh.movedBox(box, matrix() + matrix(y = -5.0))
        listOf(0.0, -5.0, 0.0, 1.0, 2.0, 3.0).forEachIndexed { i, expected -> assertClose(expected, spread[i]) }
    }

    @Test
    fun theNearestTriangleWinsOverAnyBox() {
        val picker = PartPicker<String>()
        assertNull(picker.part)
        assertEquals(PickMesh.MISS, picker.distance, 0.0)
        picker.addBox("glass", distance = 1.0, size = 1.0)
        picker.addTriangle("seat", distance = 5.0)
        picker.addTriangle("legs", distance = 3.0)
        picker.addTriangle("floor", distance = 8.0)
        assertEquals("legs", picker.part)
        assertEquals(3.0, picker.distance, 0.0)
        assertEquals(3.0, picker.reach, 0.0)
    }

    @Test
    fun withoutTrianglesTheSmallestBoxWinsThenTheNearest() {
        val picker = PartPicker<String>()
        picker.addBox("body", distance = 1.0, size = 9.0)
        picker.addBox("far wheel", distance = 4.0, size = 0.5)
        picker.addBox("near wheel", distance = 1.5, size = 0.5)
        assertEquals("near wheel", picker.part)
        assertEquals(1.5, picker.distance, 0.0)
    }

    @Test
    fun whatIsHiddenIsNotPicked() {
        val picker = PartPicker<String>(maxDistance = 2.0)
        picker.addTriangle("seat", distance = 3.0)
        picker.addBox("glass", distance = 2.0, size = 1.0)
        assertNull(picker.part)
    }
}
