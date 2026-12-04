package io.github.sceneview.demo.common

import org.json.JSONObject
import kotlin.math.max

/** Normalized POSITION bounds, transformed by each scene node. No vertex decoding is needed. */
internal fun showcaseBounds(json: JSONObject): FloatArray {
    val nodes = json.getJSONArray("nodes")
    val meshes = json.getJSONArray("meshes")
    val accessors = json.getJSONArray("accessors")
    fun identity() = DoubleArray(16) { if (it % 5 == 0) 1.0 else 0.0 }
    fun multiply(a: DoubleArray, b: DoubleArray) = DoubleArray(16) { i ->
        (0..3).sumOf { k -> a[k * 4 + i % 4] * b[i / 4 * 4 + k] }
    }
    fun local(node: JSONObject): DoubleArray {
        node.optJSONArray("matrix")?.let { return DoubleArray(16) { i -> it.getDouble(i) } }
        val q = node.optJSONArray("rotation")
        val x = q?.getDouble(0) ?: 0.0; val y = q?.getDouble(1) ?: 0.0
        val z = q?.getDouble(2) ?: 0.0; val w = q?.getDouble(3) ?: 1.0
        val m = doubleArrayOf(
            1-2*y*y-2*z*z, 2*x*y+2*z*w, 2*x*z-2*y*w, 0.0,
            2*x*y-2*z*w, 1-2*x*x-2*z*z, 2*y*z+2*x*w, 0.0,
            2*x*z+2*y*w, 2*y*z-2*x*w, 1-2*x*x-2*y*y, 0.0,
            0.0, 0.0, 0.0, 1.0,
        )
        val scale = node.optJSONArray("scale")
        for (c in 0..2) for (r in 0..2) m[c*4+r] *= scale?.getDouble(c) ?: 1.0
        val t = node.optJSONArray("translation")
        for (i in 0..2) m[12+i] = t?.getDouble(i) ?: 0.0
        return m
    }
    val bounds = floatArrayOf(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
        Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
    fun visit(index: Int, parent: DoubleArray) {
        val node = nodes.getJSONObject(index)
        val world = multiply(parent, local(node))
        if (node.has("mesh")) {
            require(!node.has("skin")) { "Showcase bounds only support rigid meshes" }
            val primitives = meshes.getJSONObject(node.getInt("mesh")).getJSONArray("primitives")
            for (p in 0 until primitives.length()) {
                val accessor = accessors.getJSONObject(primitives.getJSONObject(p).getJSONObject("attributes").getInt("POSITION"))
                val divisor = if (!accessor.optBoolean("normalized")) 1.0 else when (accessor.getInt("componentType")) {
                    5120 -> 127.0; 5121 -> 255.0; 5122 -> 32767.0; 5123 -> 65535.0
                    else -> error("Unsupported normalized POSITION type")
                }
                fun value(key: String, axis: Int) = max(-1.0, accessor.getJSONArray(key).getDouble(axis) / divisor)
                    .let { if (divisor == 1.0) accessor.getJSONArray(key).getDouble(axis) else it }
                for (corner in 0..7) {
                    val v = DoubleArray(3) { axis -> value(if (corner and (1 shl axis) == 0) "min" else "max", axis) }
                    for (axis in 0..2) {
                        val transformed = (world[12+axis] + (0..2).sumOf { k -> world[k*4+axis] * v[k] }).toFloat()
                        bounds[axis] = minOf(bounds[axis], transformed)
                        bounds[axis+3] = maxOf(bounds[axis+3], transformed)
                    }
                }
            }
        }
        node.optJSONArray("children")?.let { children ->
            for (i in 0 until children.length()) visit(children.getInt(i), world)
        }
    }
    val scene = json.getJSONArray("scenes").getJSONObject(json.optInt("scene", 0)).getJSONArray("nodes")
    for (i in 0 until scene.length()) visit(scene.getInt(i), identity())
    require(bounds.all { it.isFinite() } && (0..2).all { bounds[it+3] >= bounds[it] })
    return bounds
}
