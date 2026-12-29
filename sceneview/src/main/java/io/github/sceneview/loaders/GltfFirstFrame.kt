package io.github.sceneview.loaders

import org.json.JSONArray
import org.json.JSONObject
import java.util.BitSet
import kotlin.math.sqrt

/** The pose ModelNode plays by default, sampled without an Animator or a live instance. */
internal class GltfFirstFrame(
    private val json: JSONObject,
    private val read: (accessor: Int, elements: Int) -> FloatArray?,
    private val usedVertices: (indices: JSONObject, count: Int) -> BitSet?,
) {
    private val accessors = json.getJSONArray("accessors")
    private val meshes = json.getJSONArray("meshes")
    private val source = json.getJSONArray("nodes")
    val nodes = JSONArray()

    fun bounds(): FloatArray? {
        val clips = json.getJSONArray("animations")
        if (!GltfAnimationData.withinLimits(source.length(), clips.length())) return null
        // Only copy nodes that receive a key. Other properties (including children) stay intact.
        for (i in 0 until source.length()) {
            val node = source.getJSONObject(i)
            if (node.optJSONObject("extensions")?.has("EXT_mesh_gpu_instancing") == true) return null
            nodes.put(node)
        }
        // Like ModelNode, play all clips in file order. A later clip only replaces paths it sets.
        for (i in 0 until clips.length()) {
            val clip = clips.getJSONObject(i)
            val channels = clip.getJSONArray("channels")
            val samplers = clip.getJSONArray("samplers")
            for (c in 0 until channels.length()) {
                val channel = channels.getJSONObject(c)
                val target = channel.getJSONObject("target")
                val index = target.optInt("node", -1)
                if (index < 0) continue
                val sampler = samplers.getJSONObject(channel.getInt("sampler"))
                applyKey(index, target.getString("path"), sampler)
            }
        }
        return GltfRestPose.bounds(json, ::attribute, firstFrame = this)?.takeIf { box -> box.all { it.isFinite() } }
    }

    private val timelines = mutableSetOf<Int>()
    private var remainingKeys = 1_048_576L

    private fun applyKey(index: Int, path: String, sampler: JSONObject) {
        val input = sampler.getInt("input")
        val keys = accessors.getJSONObject(input).getLong("count")
        if (keys < 2) return // Filament skips single-key tracks.
        if (timelines.add(input)) {
            remainingKeys -= keys
            require(remainingKeys >= 0)
            val times = requireNotNull(read(input, keys.toInt()))
            require(times.size.toLong() == keys && times.first() >= 0 && times.all { it.isFinite() } &&
                (1 until times.size).all { times[it] > times[it - 1] })
        }
        val node = nodes.getJSONObject(index)
        val width = when (path) {
            "translation", "scale" -> 3
            "rotation" -> 4
            "weights" -> meshes.getJSONObject(node.getInt("mesh")).getJSONArray("primitives")
                .getJSONObject(0).getJSONArray("targets").length()
            else -> error("Unsupported animation path")
        }
        require(!node.has("matrix") || path == "weights")
        // CUBICSPLINE stores the incoming tangent before the value. Read only through that value.
        val cubic = sampler.optString("interpolation") == "CUBICSPLINE"
        val output = sampler.getInt("output")
        val elements = if (path == "weights") width else 1
        val expected = keys * elements * if (cubic) 3 else 1
        require(accessors.getJSONObject(output).getLong("count") == expected)
        val data = requireNotNull(read(output, if (cubic) 2 * elements else elements))
        val start = if (cubic) width else 0
        require(data.size == start + width && data.all { it.isFinite() })
        val length = if (path == "rotation" && cubic) {
            sqrt((start until data.size).sumOf { data[it].toDouble() * data[it] })
        } else 1.0
        require(length > 0.0)
        val value = JSONArray()
        for (i in start until data.size) value.put(data[i] / length)
        if (node === source.getJSONObject(index)) {
            val copy = JSONObject()
            for (key in node.keys()) copy.put(key, node.get(key))
            nodes.put(index, copy)
        }
        nodes.getJSONObject(index).put(path, value)
    }

    private fun attribute(index: Int) = read(index, Int.MAX_VALUE)

    // Bound the whole measurement, including repeated meshes and active position targets.
    private var remainingVertices = GltfLimits.RIGID_VERTICES_OFF_MAIN
    private var remainingIndices = remainingVertices * 6

    /** Apply position deltas in mesh space before the rigid transform or the skin. */
    fun positions(primitive: JSONObject, position: Int, weights: JSONArray?): FloatArray {
        require(primitive.optJSONObject("extensions")?.has("KHR_draco_mesh_compression") != true)
        val count = accessors.getJSONObject(position).getLong("count")
        require(count in 1..remainingVertices)
        remainingVertices -= count
        val vertices = requireNotNull(attribute(position))
        require(vertices.size.toLong() == count * 3)
        val targets = primitive.optJSONArray("targets") ?: return vertices
        for (i in 0 until targets.length()) {
            val weight = weights?.optDouble(i, 0.0)?.toFloat() ?: 0f
            val delta = targets.getJSONObject(i).optInt("POSITION", -1)
            if (weight == 0f || delta < 0) continue
            remainingVertices -= count
            require(remainingVertices >= 0)
            val displacement = requireNotNull(attribute(delta))
            require(displacement.size == vertices.size)
            for (v in vertices.indices) vertices[v] += weight * displacement[v]
        }
        return vertices
    }

    fun selection(primitive: JSONObject, position: Int): BitSet? {
        if (!primitive.has("indices")) return null
        val indices = accessors.getJSONObject(primitive.getInt("indices"))
        remainingIndices -= indices.getLong("count")
        require(remainingIndices >= 0)
        return usedVertices(indices, accessors.getJSONObject(position).getInt("count"))
    }
}
