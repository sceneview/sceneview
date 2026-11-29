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
        val min = FloatArray(3) { Float.MAX_VALUE }
        val max = FloatArray(3) { -Float.MAX_VALUE }
        var any = false
        for (node in gltf["nodes"]?.jsonArray.orEmpty().map { it.jsonObject }) {
            val mesh = node["mesh"]?.jsonPrimitive?.int ?: continue
            val scale = node.floats("scale") ?: listOf(1f, 1f, 1f)
            val translation = node.floats("translation") ?: listOf(0f, 0f, 0f)
            for (primitive in meshes[mesh].jsonObject["primitives"]!!.jsonArray) {
                val position = primitive.jsonObject["attributes"]!!.jsonObject["POSITION"]!!.jsonPrimitive.int
                val accessor = accessors[position].jsonObject
                val lo = accessor.floats("min")!!
                val hi = accessor.floats("max")!!
                for (i in 0..2) {
                    min[i] = minOf(min[i], lo[i] * scale[i] + translation[i])
                    max[i] = maxOf(max[i], hi[i] * scale[i] + translation[i])
                }
                any = true
            }
        }
        return if (any) (0..2).maxOf { max[it] - min[it] } else null
    }

    private fun JsonObject.floats(key: String): List<Float>? =
        this[key]?.jsonArray?.map { it.jsonPrimitive.float }
}
