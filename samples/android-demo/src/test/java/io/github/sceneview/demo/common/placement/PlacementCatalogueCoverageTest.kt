package io.github.sceneview.demo.common.placement

import io.github.sceneview.demo.demos.BUNDLED_VIEWER_MODELS
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Every model the demo's own screens show can go to AR at its real size.
 *
 * The bug this guards (#5363 review): the Poly Haven furniture joined the Model Viewer but not
 * [BUNDLED_PLACEMENT_MODELS], so "View in AR" armed an extra row at
 * [PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS] and a 1.19 m lounge chair stood 30 cm long in
 * the room. A model added to the viewer without its placement row fails here.
 */
class PlacementCatalogueCoverageTest {

    private val assetRoot = listOf(File("src/main/assets"), File("samples/android-demo/src/main/assets"))
        .firstOrNull { it.isDirectory }

    @Test
    fun `every bundled viewer model has a measured placement row`() {
        val missing = BUNDLED_VIEWER_MODELS.mapNotNull { it.assetPath }
            .filter { path -> BUNDLED_PLACEMENT_MODELS.none { it.assetLocation == path } }
        assertEquals("viewer models with no AR placement row", emptyList<String>(), missing)
        for (path in BUNDLED_VIEWER_MODELS.mapNotNull { it.assetPath }) {
            val row = BUNDLED_PLACEMENT_MODELS.first { it.assetLocation == path }
            assertTrue("$path is placed at an estimated size", row.sizeIsMeasured)
            assertTrue(
                "$path is placed at the 30 cm fallback",
                row.realWorldSizeMeters != PlacementModel.DEFAULT_REAL_WORLD_SIZE_METERS,
            )
        }
    }

    @Test
    fun `a measured row is the longest side of its own file`() {
        val root = assetRoot
        assumeTrue("demo assets not materialised", root != null)
        for (row in BUNDLED_PLACEMENT_MODELS.filter { it.sizeIsMeasured }) {
            val file = File(root, row.assetLocation)
            assumeTrue("${row.assetLocation} not materialised", file.isFile)
            val longest = longestSideMeters(file.readBytes())
            assertNotNull(row.assetLocation, longest)
            assertEquals(row.assetLocation, longest!!, row.realWorldSizeMeters, 0.02f)
        }
    }

    /**
     * Longest side of a GLB's bounding box, from its POSITION accessors' min/max under each mesh
     * node's scale and translation. Rotation is ignored: these files turn at most about Y by a
     * quarter turn, which swaps X and Z but leaves the longest side unchanged.
     */
    private fun longestSideMeters(glb: ByteArray): Float? {
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = buffer.getInt(12)
        val gltf = Json.parseToJsonElement(String(glb, 20, jsonLength, Charsets.UTF_8)).jsonObject
        val accessors = gltf["accessors"]!!.jsonArray
        val meshes = gltf["meshes"]!!.jsonArray
        val nodes = gltf["nodes"]?.jsonArray ?: return null
        val scenes = gltf["scenes"]?.jsonArray
        val sceneIdx = gltf["scene"]?.jsonPrimitive?.int ?: 0
        val roots = scenes?.getOrNull(sceneIdx)?.jsonObject?.get("nodes")?.jsonArray
            ?.map { it.jsonPrimitive.int } ?: nodes.indices.toList()
        val min = FloatArray(3) { Float.MAX_VALUE }
        val max = FloatArray(3) { -Float.MAX_VALUE }
        var any = false

        fun matMul(a: FloatArray, b: FloatArray): FloatArray {
            val out = FloatArray(16)
            for (c in 0..3) for (r in 0..3) {
                var sum = 0f
                for (k in 0..3) sum += a[k * 4 + r] * b[c * 4 + k]
                out[c * 4 + r] = sum
            }
            return out
        }

        fun nodeMat(node: JsonObject): FloatArray {
            node.floats("matrix")?.let { return it.toFloatArray() }
            val t = node.floats("translation") ?: listOf(0f, 0f, 0f)
            val q = node.floats("rotation") ?: listOf(0f, 0f, 0f, 1f)
            val s = node.floats("scale") ?: listOf(1f, 1f, 1f)
            val (x, y, z, w) = q
            val xx = x * x; val yy = y * y; val zz = z * z
            val xy = x * y; val xz = x * z; val yz = y * z
            val wx = w * x; val wy = w * y; val wz = w * z
            return floatArrayOf(
                (1f - 2f * (yy + zz)) * s[0], (2f * (xy + wz)) * s[0], (2f * (xz - wy)) * s[0], 0f,
                (2f * (xy - wz)) * s[1], (1f - 2f * (xx + zz)) * s[1], (2f * (yz + wx)) * s[1], 0f,
                (2f * (xz + wy)) * s[2], (2f * (yz - wx)) * s[2], (1f - 2f * (xx + yy)) * s[2], 0f,
                t[0], t[1], t[2], 1f,
            )
        }

        val ident = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f,
        )

        fun walk(idx: Int, parent: FloatArray) {
            val node = nodes[idx].jsonObject
            val m = matMul(parent, nodeMat(node))
            node["mesh"]?.jsonPrimitive?.int?.let { mesh ->
                for (primitive in meshes[mesh].jsonObject["primitives"]!!.jsonArray) {
                    val position = primitive.jsonObject["attributes"]!!.jsonObject["POSITION"]!!.jsonPrimitive.int
                    val accessor = accessors[position].jsonObject
                    val lo = accessor.floats("min")!!
                    val hi = accessor.floats("max")!!
                    for (dx in floatArrayOf(lo[0], hi[0])) {
                        for (dy in floatArrayOf(lo[1], hi[1])) {
                            for (dz in floatArrayOf(lo[2], hi[2])) {
                                val px = m[0] * dx + m[4] * dy + m[8] * dz + m[12]
                                val py = m[1] * dx + m[5] * dy + m[9] * dz + m[13]
                                val pz = m[2] * dx + m[6] * dy + m[10] * dz + m[14]
                                min[0] = minOf(min[0], px); max[0] = maxOf(max[0], px)
                                min[1] = minOf(min[1], py); max[1] = maxOf(max[1], py)
                                min[2] = minOf(min[2], pz); max[2] = maxOf(max[2], pz)
                            }
                        }
                    }
                    any = true
                }
            }
            node["children"]?.jsonArray?.forEach { walk(it.jsonPrimitive.int, m) }
        }

        roots.forEach { walk(it, ident) }
        return if (any) (0..2).maxOf { max[it] - min[it] } else null
    }

    private fun JsonObject.floats(key: String): List<Float>? =
        this[key]?.jsonArray?.map { it.jsonPrimitive.float }
}
