package io.github.sceneview.demo.common.placement

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Enforces SceneView's canonical 3D geometry contract on every bundled hero GLB in
 * [BUNDLED_PLACEMENT_MODELS]:
 *  1. Real-world physical scale (0.02 m .. 15.0 m, matching [PlacementModel.realWorldSizeMeters]).
 *  2. Grounded base at `minY == 0` (±1.5 cm or 1.5% of longest side) for floor/tabletop objects.
 *  3. Horizontally centred XZ pivot (`|centerX|, |centerZ| <= max(3 cm, 10% of longest side)`).
 *  4. Zero Khronos/Quaternius/Helmet/Shiba/broken-asset entries.
 *
 * Pair this with `tools/normalize-glb.py --check` before registering any new hero GLB.
 */
class AssetGeometryContractTest {

    private val assetRoot = listOf(File("src/main/assets"), File("samples/android-demo/src/main/assets"))
        .firstOrNull { it.isDirectory }

    private val wallAnchored = setOf("models/polyhaven_wall_clock.glb")

    private val rejected = setOf(
        "models/khronos_lantern.glb",
        "models/khronos_toy_car.glb",
        "models/khronos_fox.glb",
        "models/khronos_sheen_chair.glb",
        "models/khronos_glam_velvet_sofa.glb",
        "models/khronos_iridescent_dish.glb",
        "models/quaternius_ranger.glb",
        "models/shiba.glb",
        "models/moto_helmet_v2.glb",
        "models/canon_at1.glb",
        "models/rolex_watch_v2.glb",
        "models/mini_cooper_s.glb",
    )

    @Test
    fun `no bundled placement model is a banned or rejected asset`() {
        val bad = BUNDLED_PLACEMENT_MODELS.map { it.assetLocation }.filter { it in rejected }
        assertTrue("rejected models in BUNDLED_PLACEMENT_MODELS: $bad", bad.isEmpty())
    }

    @Test
    fun `every bundled placement model meets the floor, center and scale contract`() {
        val root = assetRoot
        assumeTrue("demo assets not materialised", root != null)
        val violations = mutableListOf<String>()
        for (row in BUNDLED_PLACEMENT_MODELS) {
            val file = File(root, row.assetLocation)
            assumeTrue("${row.assetLocation} not materialised", file.isFile)
            val b = readBounds(file.readBytes()) ?: continue
            val longest = maxOf(b.width, b.height, b.depth)
            if (longest < 0.02f || longest > 15.0f) {
                violations += "${row.assetLocation}: scale out of real-world range (${longest}m)"
            }
            if (row.assetLocation !in wallAnchored) {
                val tolY = maxOf(0.015f, longest * 0.015f)
                if (abs(b.minY) > tolY) {
                    violations += "${row.assetLocation}: minY=${b.minY} exceeds ±$tolY"
                }
            }
            val tolXZ = maxOf(0.03f, longest * 0.10f)
            if (abs(b.centerX) > tolXZ || abs(b.centerZ) > tolXZ) {
                violations += "${row.assetLocation}: centerXZ=(${b.centerX}, ${b.centerZ}) exceeds ±$tolXZ"
            }
        }
        assertTrue("geometry contract violations:\n${violations.joinToString("\n")}", violations.isEmpty())
    }

    private data class GlbBounds(
        val width: Float,
        val height: Float,
        val depth: Float,
        val minY: Float,
        val centerX: Float,
        val centerZ: Float,
    )

    private fun readBounds(glb: ByteArray): GlbBounds? {
        val buffer = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = buffer.getInt(12)
        val gltf = Json.parseToJsonElement(String(glb, 20, jsonLength, Charsets.UTF_8)).jsonObject
        val accessors = gltf["accessors"]?.jsonArray ?: return null
        val meshes = gltf["meshes"]?.jsonArray ?: return null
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
            node["mesh"]?.jsonPrimitive?.int?.let { meshIdx ->
                for (prim in meshes[meshIdx].jsonObject["primitives"]!!.jsonArray) {
                    val posIdx = prim.jsonObject["attributes"]!!.jsonObject["POSITION"]?.jsonPrimitive?.int ?: continue
                    val acc = accessors[posIdx].jsonObject
                    val lo = acc.floats("min") ?: continue
                    val hi = acc.floats("max") ?: continue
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
        if (!any) return null
        return GlbBounds(
            width = max[0] - min[0],
            height = max[1] - min[1],
            depth = max[2] - min[2],
            minY = min[1],
            centerX = (min[0] + max[0]) * 0.5f,
            centerZ = (min[2] + max[2]) * 0.5f,
        )
    }

    private fun JsonObject.floats(key: String): List<Float>? =
        this[key]?.jsonArray?.map { it.jsonPrimitive.float }
}
