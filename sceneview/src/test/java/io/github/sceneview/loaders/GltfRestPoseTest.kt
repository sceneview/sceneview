package io.github.sceneview.loaders

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * #4949: a skinned model's bounds follow its joints, not the accessors' unskinned min / max.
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
    fun `weights are divided by their sum as gltfio does, whatever its sign`() {
        for (weight in listOf(-0.7f, 2.9e-42f)) {
            assertBounds(floatArrayOf(-0.1f, 0f, 0f, 0.1f, 1.89f, 0f), rig(headWeight = weight).restPoseBounds())
        }
        assertBounds(floatArrayOf(-0.1f, 0f, 0f, 0.1f, 0f, 0f), rig(headWeight = 0f).restPoseBounds())
    }

    @Test
    fun `a model without skins keeps gltfio's box`() {
        assertNull(rig(skinned = false).restPoseBounds())
    }

    @Test
    fun `a payload that is not glTF has no rest pose`() {
        assertNull(GltfLimits.parse(ByteBuffer.wrap("not a glTF".toByteArray())).restPoseBounds())
    }

    @Test
    fun `a part turned off the axes measures its vertices and not the corners of its box`() {
        // A diamond of radius 1 turned by 45°: a square of side √2. The corners of its min / max
        // box would reach √2 on each side, twice as far.
        val turned = """{"mesh": 0, "rotation": [0, 0, $SIN_22, $COS_22]}"""
        assertBounds(floatArrayOf(-HALF, -HALF, 0f, HALF, HALF, 0f), diamond(turned).restPoseBounds())
    }

    @Test
    fun `parts that follow the axes keep gltfio's box`() {
        assertNull(diamond("""{"mesh": 0, "rotation": [0, 0, $HALF, $HALF], "scale": [2, 1, 1]}""").restPoseBounds())
    }

    @Test
    fun `normalized min and max are divided as the vertices are`() {
        // The turned part makes the box exact; the other one is measured from its min / max, which
        // glTF stores as the integers they are read from.
        val parts = """{"mesh": 1, "translation": [5, 0, 0]}, {"mesh": 0, "rotation": [0, 0, $SIN_22, $COS_22]}"""
        assertBounds(floatArrayOf(-HALF, -1f, 0f, 6f, 1f, 0f), diamond(parts, "[0, 1]").restPoseBounds())
    }

    @Test
    fun `a rigid part moved by its joint measures its first frame, not the rest pose it leaves`() {
        // The bar lies across the model at rest, 8 wide; its animation opens with it along Y.
        val model = diamond(
            """{"mesh": 0, "skin": 0}, {"scale": [4, 1, 1]}""", "[0, 1]",
            """{"target": {"node": 1, "path": "rotation"}, "sampler": 0}""",
        )
        val (rest, _, start) = model.framingData()
        assertBounds(floatArrayOf(-4f, -1f, 0f, 4f, 1f, 0f), rest)
        assertBounds(floatArrayOf(-1f, -4f, 0f, 1f, 4f, 0f), start)
    }

    @Test
    fun `the last animation wins, and a cubic spline starts at its value and not its tangent`() {
        val model = diamond(
            """{"mesh": 0}""", "[0]",
            """{"target": {"node": 0, "path": "translation"}, "sampler": 1}""",
            """{"target": {"node": 0, "path": "translation"}, "sampler": 2}""",
        )
        assertBounds(floatArrayOf(2f, 2f, 3f, 4f, 4f, 3f), model.startPoseBounds())
    }

    @Test
    fun `a model that grows in, or that nothing moves, has no first frame of its own`() {
        val grows = diamond("""{"mesh": 0}""", "[0]", """{"target": {"node": 0, "path": "scale"}, "sampler": 3}""")
        assertNull(grows.startPoseBounds())
        assertNull(diamond("""{"mesh": 0}""").startPoseBounds())
        // gltfio does not play a track of a single key.
        val held = diamond("""{"mesh": 0}""", "[0]", """{"target": {"node": 0, "path": "translation"}, "sampler": 4}""")
        assertNull(held.startPoseBounds())
        val morphs = diamond("""{"mesh": 0}""", "[0]", """{"target": {"node": 0, "path": "weights"}, "sampler": 3}""")
        assertNull(morphs.startPoseBounds())
    }

    @Test
    fun `a skin that cannot be read has no start pose rather than one too large`() {
        val model = diamond(
            """{"mesh": 0, "skin": 0}, {"scale": [4, 1, 1]}""", "[0, 1]",
            """{"target": {"node": 1, "path": "rotation"}, "sampler": 0}""", sparse = true,
        )
        assertNull(model.startPoseBounds())
        assertBounds(floatArrayOf(-4f, -1f, 0f, 4f, 1f, 0f), model.restPoseBounds())
    }

    @Test
    fun `a turned part that cannot be read, or one too many, keeps the corners of its box`() {
        val turned = """{"mesh": 0, "rotation": [0, 0, $SIN_22, $COS_22]}"""
        assertNull(diamond(turned, sparse = true).restPoseBounds()) // gltfio's box is the same one.
        val json = org.json.JSONObject(
            """{"nodes": [$turned], "meshes": [{"primitives": [{"attributes": {"POSITION": 0}}]}],
                "accessors": [{"count": 4, "min": [-1, -1, 0], "max": [1, 1, 0]}]}""",
        )
        assertNull(GltfRestPose.bounds(json, { error("over the limit") }, turnedVertices = 3))
    }

    @Test
    fun `a model with morph targets keeps gltfio's box, which holds them`() {
        val turned = """{"mesh": 0, "rotation": [0, 0, $SIN_22, $COS_22]}"""
        assertNull(diamond(turned, morph = true).restPoseBounds())
        // Its start pose would leave the targets out: the two boxes could not be compared.
        val moves = """{"target": {"node": 0, "path": "translation"}, "sampler": 1}"""
        assertNull(diamond("""{"mesh": 0}""", "[0]", moves, morph = true).startPoseBounds())
    }

    @Test
    fun `a root outside the scenes counts, and a part scaled to 0 does not`() {
        val parts = """{"mesh": 0, "rotation": [0, 0, $SIN_22, $COS_22]}, {"mesh": 0, "translation": [5, 0, 0]},
            {"mesh": 0, "translation": [90, 0, 0], "scale": [0, 0, 0]}"""
        assertBounds(floatArrayOf(-HALF, -1f, 0f, 6f, 1f, 0f), diamond(parts).restPoseBounds())
        val hidden = """{"mesh": 0}, {"mesh": 0, "translation": [90, 0, 0], "scale": [0, 0, 0]}"""
        assertBounds(floatArrayOf(-1f, -1f, 0f, 1f, 1f, 0f), diamond(hidden).restPoseBounds())
    }

    @Test
    fun `normalized positions alone are measured in their units`() {
        assertBounds(floatArrayOf(-1f, -1f, 0f, 1f, 1f, 0f), diamond("""{"mesh": 1}""").restPoseBounds())
    }

    /**
     * A diamond of radius 1 in the XY plane, as floats (mesh 0) and as normalised shorts (mesh 1),
     * placed by [nodes]. Each of [channels] is an animation of its own, on one of five samplers: a
     * quarter turn about Z, a translation by 9, a cubic one that starts at (3, 3, 3), a scale of 0,
     * and a translation of a single key. [sparse] makes the floats unreadable.
     */
    private fun diamond(
        nodes: String, roots: String = "[0]", vararg channels: String, sparse: Boolean = false,
        morph: Boolean = false,
    ): GltfLimits.Parsed {
        val bin = ByteBuffer.allocate(DIAMOND_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f, 0f, -1f, 0f, 0f, 1f, 0f).forEach(::putFloat)
            shortArrayOf(-32767, 0, 0, 0, 32767, 0, 0, 0, 0, -32767, 0, 0, 0, 32767, 0, 0).forEach(::putShort)
            floatArrayOf(0f, 1f).forEach(::putFloat)
            floatArrayOf(0f, 0f, HALF, HALF, 0f, 0f, 0f, 1f).forEach(::putFloat)
            floatArrayOf(9f, 9f, 9f, 3f, 3f, 3f, 9f, 9f, 9f, 0f, 0f, 0f, 1f, 1f, 1f, 0f, 0f, 0f).forEach(::putFloat)
            floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f).forEach(::putFloat)
            put(ByteArray(16)) // Joint 0 for the four corners…
            FloatArray(16) { if (it % 4 == 0) 1f else 0f }.forEach(::putFloat) // …at full weight.
        }.array()
        val samplers = """[{"input": 2, "output": 3}, {"input": 2, "output": 4},
            {"input": 2, "output": 4, "interpolation": "CUBICSPLINE"}, {"input": 2, "output": 5}, {"input": 8, "output": 4}]"""
        val unreadable = if (sparse) """, "sparse": {"count": 1}""" else ""
        val animations = channels.joinToString { """{"samplers": $samplers, "channels": [$it]}""" }
        val json = """
            {
              "asset": {"version": "2.0"},
              "scenes": [{"nodes": $roots}],
              "nodes": [$nodes],
              "skins": [{"joints": [1]}],
              ${if (channels.isEmpty()) "" else """"animations": [$animations],"""}
              "meshes": [
                {"primitives": [{"attributes": {"POSITION": 0${if ("skin" in nodes) """, "JOINTS_0": 6, "WEIGHTS_0": 7""" else ""}}${if (morph) """, "targets": [{"POSITION": 0}]""" else ""}}]},
                {"primitives": [{"attributes": {"POSITION": 1}}]}
              ],
              "accessors": [
                {"bufferView": 0, "componentType": 5126, "count": 4, "type": "VEC3", "min": [-1, -1, 0], "max": [1, 1, 0]$unreadable},
                {"bufferView": 1, "componentType": 5122, "normalized": true, "count": 4, "type": "VEC3",
                 "min": [-32767, -32767, 0], "max": [32767, 32767, 0]},
                {"bufferView": 2, "componentType": 5126, "count": 2, "type": "SCALAR", "min": [0], "max": [1]},
                {"bufferView": 3, "componentType": 5126, "count": 2, "type": "VEC4"},
                {"bufferView": 4, "componentType": 5126, "count": 6, "type": "VEC3"},
                {"bufferView": 5, "componentType": 5126, "count": 2, "type": "VEC3"},
                {"bufferView": 6, "componentType": 5121, "count": 4, "type": "VEC4"},
                {"bufferView": 7, "componentType": 5126, "count": 4, "type": "VEC4"},
                {"bufferView": 2, "componentType": 5126, "count": 1, "type": "SCALAR", "min": [0], "max": [0]}
              ],
              "bufferViews": [
                {"buffer": 0, "byteOffset": 0, "byteLength": 48},
                {"buffer": 0, "byteOffset": 48, "byteLength": 32, "byteStride": 8},
                {"buffer": 0, "byteOffset": 80, "byteLength": 8},
                {"buffer": 0, "byteOffset": 88, "byteLength": 32},
                {"buffer": 0, "byteOffset": 120, "byteLength": 72},
                {"buffer": 0, "byteOffset": 192, "byteLength": 24},
                {"buffer": 0, "byteOffset": 216, "byteLength": 16},
                {"buffer": 0, "byteOffset": 232, "byteLength": 64}
              ],
              "buffers": [{"byteLength": $DIAMOND_SIZE}]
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
        headWeight: Float? = null,
    ): GltfLimits.Parsed {
        val positions = floatArrayOf(-10f, 0f, 0f, 10f, 0f, 0f, 0f, 189f, 0f)
        val joints = if (blend) byteArrayOf(0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0) else ByteArray(12)
        val weights = FloatArray(12) { if (it % 4 == 0) (if (blend) 0.5f else 1f) else if (blend && it % 4 == 1) 0.5f else 0f }
        if (headWeight != null) weights[8] = headWeight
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
        const val DIAMOND_SIZE = 296
        const val HALF = 0.70710677f
        const val SIN_22 = 0.38268343f
        const val COS_22 = 0.9238795f
    }
}
