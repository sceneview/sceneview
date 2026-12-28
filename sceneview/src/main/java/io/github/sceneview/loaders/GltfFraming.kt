package io.github.sceneview.loaders

import io.github.sceneview.Aabb
import io.github.sceneview.FramingShape
import io.github.sceneview.FramingShape.Companion.MAX_BANDS
import io.github.sceneview.math.Position
import org.json.JSONObject

/**
 * gltfio exposes each renderable's local box, but neither its mesh index nor its vertices.
 * Match only unique boxes, in precisely the Float coordinates gltfio copies. This works
 * across instances, reparenting, hidden meshes and arbitrary transforms of individual parts.
 * Ambiguous or missing matches keep their own eight corners.
 */
internal object GltfFraming {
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
        if (meshes.length() !in 1..MAX_BANDS) return emptyMap()
        val accessors = json.getJSONArray("accessors")
        var remaining = budget
        val parts = mutableMapOf<Aabb, Set<Int>>()
        // Check the budget before reading a single position, including on synchronous loads.
        for (m in 0 until meshes.length()) {
            val primitives = meshes.getJSONObject(m).getJSONArray("primitives")
            // Match gltfio's rounding by taking the union before computing the center.
            val low = Position(Float.POSITIVE_INFINITY)
            val high = Position(Float.NEGATIVE_INFINITY)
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
                val bounds = GltfPickGeometry.box(accessor) ?: return emptyMap()
                for (i in 0..2) {
                    low[i] = minOf(low[i], bounds[i].toFloat())
                    high[i] = maxOf(high[i], bounds[i + 3].toFloat())
                }
            }
            if ((0..2).any { low[it] > high[it] }) return emptyMap()
            val box = Aabb.fromMinMax(low, high)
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
