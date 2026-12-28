package io.github.sceneview.loaders

import io.github.sceneview.Aabb
import io.github.sceneview.math.Position
import io.github.sceneview.math.Transform
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * #4949: a skinned model's bounds follow its joints, not the accessors' unskinned min / max. And
 * without skins, a turned mesh is measured by its vertices, inside the box gltfio builds from corners.
 *
 * The rig is the usual centimetre export: a 189-unit-tall triangle at the root, skinned to one
 * joint under an armature scaled by 0.01. gltfio's box is 189 m tall; the drawn mesh is 1.89 m.
 */
@RunWith(RobolectricTestRunner::class) // org.json is an Android API
class GltfRestPoseTest {

    @Test
    fun `a centimetre rig under a 0_01 armature measures its drawn size`() {
        assertBounds(floatArrayOf(-0.1f, 0f, 0f, 0.1f, 1.89f, 0f), rig().restPoseBounds())
    }

    @Test
    fun `a tip is measured after inverse binding and ignores blended vertices`() {
        val tips = mutableMapOf<Int, GltfRestPose.JointTip>()
        rig().restPoseBounds(tips = tips)
        // The inverse bind subtracts 100 from Y. The foot is now farther away than the head.
        assertArrayEquals(floatArrayOf(-10f, -100f, 0f), tips.getValue(2).point, 1e-5f)

        tips.clear()
        rig(blend = true).restPoseBounds(tips = tips)
        assertNull(tips.getValue(2).point)
        assertNull(tips.getValue(3).point)
    }

    @Test
    fun `unreadable weights fall back to the box moved by each joint`() {
        // A sparse accessor is not read: the POSITION min / max moved by the one joint stands in.
        assertBounds(floatArrayOf(-0.1f, 0f, 0f, 0.1f, 1.89f, 0f), rig(sparseWeights = true).restPoseBounds())
    }

    @Test
    fun `a skin without inverse bind matrices uses each joint's world transform`() {
        // world(joint) = scale(0.01) · translate(0, 100, 0): y from 1 to 1 + 1.89.
        assertBounds(floatArrayOf(-0.1f, 1f, 0f, 0.1f, 2.89f, 0f), rig(inverseBinds = false).restPoseBounds())
    }

    @Test
    fun `two joints blend by their weights`() {
        // Half on a joint moved +2 on X, half on one moved −1: the vertex lands at +0.5.
        assertBounds(floatArrayOf(-0.1f + 0.5f, 0f, 0f, 0.1f + 0.5f, 1.89f, 0f), rig(blend = true).restPoseBounds())
    }

    @Test
    fun `a model without skins keeps gltfio's box`() {
        assertNull(rig(skinned = false).restPoseBounds())
    }

    @Test
    fun rigidFramingSurvivesReleasingTheSourceAndUsesEveryVertex() {
        val parsed = turned()
        val box = Aabb(Position(0f, 0.5f, 0f), Position(1f, 0.5f, 0f))
        val shape = parsed.framingData().third.getValue(box)
        val points = mutableListOf<Position>()
        shape.appendTo(points, Transform(position = Position(x = 4f)))
        assertEquals(3f, points.minOf { it.x }, 1e-5f)
        assertEquals(5f, points.maxOf { it.x }, 1e-5f)
        assertEquals(1f, points.maxOf { it.y }, 1e-5f)
        // The triangle has no upper corners.
        assertTrue(points.filter { it.y > 0.9f }.all { kotlin.math.abs(it.x - 4f) < 1e-5f })
        assertTrue(turned().framingData(maxRigidVertices = 2).third.isEmpty())
        assertTrue(turned(primitive = """, "targets": [{"POSITION": 0}]""").framingData().third.isEmpty())
        assertTrue(turned(primitive = """, "extensions": {"KHR_draco_mesh_compression": {}}""").framingData().third.isEmpty())
        assertTrue(rig().framingData().third.isEmpty())
    }

    @Test
    fun equalLocalBoxesNeverBorrowOneAnothersShape() {
        val parsed = turned()
        val meshes = parsed.json!!.getJSONArray("meshes")
        // gltfio exposes the same local box for both meshes. They could have different
        // triangles, so neither can safely stand in for the other.
        meshes.put(meshes.getJSONObject(0))
        assertTrue(parsed.framingData().third.isEmpty())
    }

    @Test
    fun aLargeFileSkipsTheMainThreadAndKeepsABoundedNumberOfProbes() {
        val json = turned(transform = """"translation": [0,0,0]""").json!!
        json.getJSONArray("accessors").getJSONObject(0).put("count", 300_000)
        val bin = ByteBuffer.allocate(300_000 * 12).order(ByteOrder.LITTLE_ENDIAN)
        bin.putFloat(bin.capacity() - 12, 1f)
        json.getJSONArray("bufferViews").getJSONObject(0).put("byteLength", bin.capacity())
        json.getJSONArray("buffers").getJSONObject(0).put("byteLength", bin.capacity())
        val buffer = glb(json.toString(), bin.array())
        val parsed = GltfLimits.parse(buffer)
        assertTrue(parsed.framingData().third.isEmpty())
        val shape = parsed.framingData(maxRigidVertices = GltfLimits.RIGID_VERTICES_OFF_MAIN)
            .third.values.single()
        buffer.array().fill(0)
        val points = mutableListOf<Position>()
        shape.appendTo(points, Transform(position = Position()))
        assertTrue(points.size <= 1024)
        assertEquals("the very last vertex", 1f, points.maxOf { it.x }, 1e-5f)
    }

    @Test
    fun `a payload that is not glTF has no rest pose`() {
        assertNull(GltfLimits.parse(ByteBuffer.wrap("not a glTF".toByteArray())).restPoseBounds())
    }

    @Test
    fun `a turned mesh without skins is measured by its vertices, not its box's corners`() {
        // The triangle (−1, 0) (1, 0) (0, 1) turned by 45° about Z. gltfio moves the corners of its
        // min / max box, two of which no vertex fills: x from −1.414, y up to 1.414.
        val half = sqrt(0.5f)
        assertBounds(floatArrayOf(-half, -half, 0f, half, half, 0f), turned().restPoseBounds())
    }

    @Test
    fun `a straight mesh beside a turned one keeps its box`() {
        val half = sqrt(0.5f)
        // The same triangle again, straight, 10 to the right and twice as large.
        val beside = """, {"mesh": 0, "translation": [10, 0, 0], "scale": [2, 2, 2]}"""
        assertBounds(floatArrayOf(-half, -half, 0f, 12f, 2f, 0f), turned(beside = beside).restPoseBounds())
    }

    @Test
    fun `translation, scale and quarter turns keep gltfio's box, which is exact`() {
        val quarter = """"rotation": [0, 0, $SQRT_HALF, $SQRT_HALF], "translation": [3, 0, 0], "scale": [2, 1, -1]"""
        assertNull(turned(transform = quarter).restPoseBounds())
    }

    @Test
    fun `what cannot be bettered for certain keeps gltfio's box`() {
        // gltfio widens the box by a morph target's displacements.
        assertNull(turned(primitive = """, "targets": [{"POSITION": 0}]""").restPoseBounds())
        // A sparse accessor is not read.
        assertNull(turned(accessor = """, "sparse": {"count": 1, "indices": {"bufferView": 0, "componentType": 5121}, "values": {"bufferView": 0}}""").restPoseBounds())
        // More vertices than the caller reads.
        assertNull(turned().restPoseBounds(maxRigidVertices = 2))
    }

    @Test
    fun `a box read from the vertices is kept only inside the one it replaces`() {
        val center = floatArrayOf(0f, 0f, 0f)
        val halfExtent = floatArrayOf(1f, 2f, 0f)
        assertTrue(GltfRestPose.within(floatArrayOf(-1f, -2f, 0f, 0.5f, 2.0005f, 0f), center, halfExtent))
        assertFalse(GltfRestPose.within(floatArrayOf(-1f, -2f, 0f, 0.5f, 2.01f, 0f), center, halfExtent))
        assertFalse(GltfRestPose.within(floatArrayOf(-1f, -2f, -0.1f, 0.5f, 2f, 0f), center, halfExtent))
    }

    /** One triangle, (−1, 0) (1, 0) (0, 1), under a node turned by 45° about Z unless [transform] says otherwise. */
    private fun turned(
        transform: String = """"rotation": [0, 0, $SIN_22_5, $COS_22_5]""",
        beside: String = "",
        primitive: String = "",
        accessor: String = "",
    ): GltfLimits.Parsed {
        val bin = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN).apply {
            floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach(::putFloat)
        }.array()
        val json = """
            {
              "asset": {"version": "2.0"},
              "nodes": [{"mesh": 0, $transform}$beside],
              "meshes": [{"primitives": [{"attributes": {"POSITION": 0}$primitive}]}],
              "accessors": [
                {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3",
                 "min": [-1, 0, 0], "max": [1, 1, 0]$accessor}
              ],
              "bufferViews": [{"buffer": 0, "byteOffset": 0, "byteLength": 36}],
              "buffers": [{"byteLength": 36}]
            }
        """.trimIndent()
        return GltfLimits.parse(glb(json, bin))
    }

    private fun assertBounds(expected: FloatArray, actual: FloatArray?) {
        assertArrayEquals(expected, actual ?: error("no rest-pose bounds"), 1e-4f)
    }

    /**
     * Node 0 holds the mesh, at the root; node 1 is the armature, scaled by 0.01; node 2 its joint,
     * 100 units up (1 m once scaled) — and node 3, with [blend], a second joint.
     */
    private fun rig(
        skinned: Boolean = true,
        inverseBinds: Boolean = true,
        sparseWeights: Boolean = false,
        blend: Boolean = false,
    ): GltfLimits.Parsed {
        val positions = floatArrayOf(-10f, 0f, 0f, 10f, 0f, 0f, 0f, 189f, 0f)
        val joints = if (blend) byteArrayOf(0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0) else ByteArray(12)
        val weights = FloatArray(12) { if (it % 4 == 0) (if (blend) 0.5f else 1f) else if (blend && it % 4 == 1) 0.5f else 0f }
        // inverse(world(joint)) · scale(0.01), the bind of a centimetre mesh: translate(0, −100, 0).
        val bind = FloatArray(16) { if (it % 5 == 0) 1f else 0f }.also { it[13] = -100f }
        // The second joint sits 300 units left of the first (−3 m), bound as if it were the first.
        val bindSecond = bind.copyOf().also { it[12] = 300f }
        val bin = ByteBuffer.allocate(BIN_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            positions.forEach(::putFloat)
            put(joints)
            weights.forEach(::putFloat)
            bind.forEach(::putFloat)
            bindSecond.forEach(::putFloat)
        }.array()
        val attributes = if (skinned) """"POSITION": 0, "JOINTS_0": 1, "WEIGHTS_0": 2""" else """"POSITION": 0"""
        val sparse = if (sparseWeights) """, "sparse": {"count": 1, "indices": {"bufferView": 2, "componentType": 5121}, "values": {"bufferView": 2}}""" else ""
        val skinJoints = if (blend) "[2, 3]" else "[2]"
        val bindsAccessor = if (inverseBinds) """, "inverseBindMatrices": 3""" else ""
        // The first joint moves +2 m on X once bound, the second −1 m: see bindSecond.
        val firstJoint = if (blend) """"translation": [200, 100, 0]""" else """"translation": [0, 100, 0]"""
        val json = """
            {
              "asset": {"version": "2.0"},
              "scene": 0,
              "scenes": [{"nodes": [0, 1]}],
              "nodes": [
                {"mesh": 0${if (skinned) """, "skin": 0""" else ""}},
                {"scale": [0.01, 0.01, 0.01], "children": [2${if (blend) ", 3" else ""}]},
                {$firstJoint},
                {"translation": [-400, 100, 0]}
              ],
              "meshes": [{"primitives": [{"attributes": {$attributes}}]}],
              ${if (skinned) """"skins": [{"joints": $skinJoints$bindsAccessor}],""" else ""}
              "accessors": [
                {"bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3",
                 "min": [-10, 0, 0], "max": [10, 189, 0]},
                {"bufferView": 1, "componentType": 5121, "count": 3, "type": "VEC4"},
                {"bufferView": 2, "componentType": 5126, "count": 3, "type": "VEC4"$sparse},
                {"bufferView": 3, "componentType": 5126, "count": ${if (blend) 2 else 1}, "type": "MAT4"}
              ],
              "bufferViews": [
                {"buffer": 0, "byteOffset": 0, "byteLength": 36},
                {"buffer": 0, "byteOffset": 36, "byteLength": 12},
                {"buffer": 0, "byteOffset": 48, "byteLength": 48},
                {"buffer": 0, "byteOffset": 96, "byteLength": 128}
              ],
              "buffers": [{"byteLength": $BIN_SIZE}]
            }
        """.trimIndent()
        return GltfLimits.parse(glb(json, bin))
    }

    private fun glb(json: String, bin: ByteArray): ByteBuffer {
        val jsonBytes = json.toByteArray().let { it + ByteArray((4 - it.size % 4) % 4) { ' '.code.toByte() } }
        val total = 12 + 8 + jsonBytes.size + 8 + bin.size
        return ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67)
            putInt(2)
            putInt(total)
            putInt(jsonBytes.size)
            putInt(0x4E4F534A)
            put(jsonBytes)
            putInt(bin.size)
            putInt(0x004E4942)
            put(bin)
            flip()
        }
    }

    private companion object {
        const val BIN_SIZE = 224
        const val SQRT_HALF = 0.70710678
        const val SIN_22_5 = 0.38268343
        const val COS_22_5 = 0.92387953
    }
}
