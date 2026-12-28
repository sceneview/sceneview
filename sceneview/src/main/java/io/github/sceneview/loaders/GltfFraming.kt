package io.github.sceneview.loaders

import io.github.sceneview.Aabb
import io.github.sceneview.FramingShape
import io.github.sceneview.FramingShape.Companion.MAX_BANDS
import io.github.sceneview.math.Position
import org.json.JSONArray
import org.json.JSONObject

/**
 * gltfio exposes each renderable's local box, but neither its mesh index nor its vertices.
 * Match only unique boxes, in precisely the Float coordinates gltfio copies. This works
 * across instances, reparenting, hidden meshes and arbitrary transforms of individual parts.
 * Ambiguous or missing matches keep their own eight corners.
 */
internal object GltfFraming {
    /** Union before converting to centre and half extent, with the same rounding as gltfio. */
    fun meshBounds(mesh: JSONObject, accessors: JSONArray): FloatArray? {
        val primitives = mesh.optJSONArray("primitives") ?: return null
        val limits = FloatArray(6) { if (it < 3) Float.POSITIVE_INFINITY else Float.NEGATIVE_INFINITY }
        for (p in 0 until primitives.length()) {
            val index = primitives.optJSONObject(p)?.optJSONObject("attributes")
                ?.optInt("POSITION", -1) ?: return null
            val box = GltfPickGeometry.box(accessors.optJSONObject(index)) ?: return null
            for (i in 0..2) {
                limits[i] = minOf(limits[i], box[i].toFloat())
                limits[i + 3] = maxOf(limits[i + 3], box[i + 3].toFloat())
            }
        }
        return limits.takeIf { (0..2).all { i -> limits[i] <= limits[i + 3] } }
    }

    fun read(
        json: JSONObject,
        budget: Long,
        addPositions: (Int, FramingShape) -> Boolean,
    ): Map<Aabb, FramingShape> {
        val meshes = json.optJSONArray("meshes") ?: return emptyMap()
        val extensions = json.optJSONArray("extensionsUsed")
        if (extensions != null && (0 until extensions.length()).any {
                extensions.optString(it) == "EXT_mesh_gpu_instancing"
            }) return emptyMap()
        if (meshes.length() !in 1..MAX_BANDS ||
            (json.optJSONArray("skins")?.length() ?: 0) > 0 ||
            (json.optJSONArray("animations")?.length() ?: 0) > 0
        ) return emptyMap()
        val accessors = json.getJSONArray("accessors")
        var remaining = budget
        val parts = mutableMapOf<Aabb, Set<Int>>()
        // Check the budget before reading a single position, including on synchronous loads.
        for (m in 0 until meshes.length()) {
            val mesh = meshes.getJSONObject(m)
            val primitives = mesh.getJSONArray("primitives")
            val indices = mutableSetOf<Int>()
            for (p in 0 until primitives.length()) {
                val primitive = primitives.getJSONObject(p)
                if (primitive.has("targets") ||
                    primitive.optJSONObject("extensions")?.has("KHR_draco_mesh_compression") == true
                ) return emptyMap()
                val index = primitive.getJSONObject("attributes").getInt("POSITION")
                if (!indices.add(index)) continue
                val accessor = accessors.getJSONObject(index)
                val count = accessor.getLong("count")
                if (count !in 1..remaining || accessor.optString("type") != "VEC3") return emptyMap()
                remaining -= count
            }
            val b = meshBounds(mesh, accessors) ?: return emptyMap()
            val box = Aabb.fromMinMax(Position(b[0], b[1], b[2]), Position(b[3], b[4], b[5]))
            if (box.isEmpty) return emptyMap()
            parts[box] = if (box in parts) emptySet() else indices
        }
        val bands = MAX_BANDS / meshes.length()
        val result = mutableMapOf<Aabb, FramingShape>()
        for ((box, indices) in parts) {
            if (indices.isEmpty()) continue
            val shape = FramingShape(box, bands)
            for (index in indices) if (!addPositions(index, shape)) return emptyMap()
            result[box] = shape
        }
        return result
    }
}
