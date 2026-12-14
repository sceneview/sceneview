package io.github.sceneview.demo.demos.internal

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.*

/** Read the same shipped GLB bounds and scaleToUnits extent as the scene, including node TRS. */
internal fun rigSceneHeight(): Float = RigSubject.entries.maxOf { subject ->
    val root = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "assets/manifest.json").isFile }
    val assetPath = "samples/android-demo/src/main/assets/${subject.assetPath}"
    val manifest = Json.parseToJsonElement(File(root, "assets/manifest.json").readText()).jsonObject
    val entry = manifest.getValue("files").jsonArray.first { it.jsonObject["path"]?.jsonPrimitive?.content == assetPath }.jsonObject
    val asset = File(root, assetPath).takeIf { it.isFile }
        ?: File(System.getProperty("user.home"), ".cache/sceneview-assets/${entry.getValue("sha256").jsonPrimitive.content}")
    val bytes = ByteBuffer.wrap(asset.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    val jsonSize = bytes.getInt(12)
    val glb = Json.parseToJsonElement(String(bytes.array(), 20, jsonSize)).jsonObject
    val nodes = glb.getValue("nodes").jsonArray
    val accessors = glb.getValue("accessors").jsonArray
    val meshes = glb.getValue("meshes").jsonArray
    val lo = DoubleArray(3) { Double.POSITIVE_INFINITY }
    val hi = DoubleArray(3) { Double.NEGATIVE_INFINITY }
    fun values(node: JsonObject, key: String, fallback: List<Double>) =
        node[key]?.jsonArray?.map { it.jsonPrimitive.double } ?: fallback
    fun transform(point: DoubleArray, node: JsonObject): DoubleArray {
        check("matrix" !in node) { "Add glTF matrix support for this casting" }
        val scale = values(node, "scale", listOf(1.0, 1.0, 1.0))
        val q = values(node, "rotation", listOf(0.0, 0.0, 0.0, 1.0))
        val t = values(node, "translation", listOf(0.0, 0.0, 0.0))
        val v = DoubleArray(3) { point[it] * scale[it] }
        val cross = doubleArrayOf(q[1]*v[2]-q[2]*v[1], q[2]*v[0]-q[0]*v[2], q[0]*v[1]-q[1]*v[0])
        val twice = DoubleArray(3) { 2.0 * cross[it] }
        val again = doubleArrayOf(q[1]*twice[2]-q[2]*twice[1], q[2]*twice[0]-q[0]*twice[2], q[0]*twice[1]-q[1]*twice[0])
        return DoubleArray(3) { v[it] + q[3]*twice[it] + again[it] + t[it] }
    }
    fun visit(index: Int, parents: List<JsonObject>) {
        val node = nodes[index].jsonObject
        val chain = listOf(node) + parents
        node["mesh"]?.jsonPrimitive?.int?.let { mesh ->
            meshes[mesh].jsonObject.getValue("primitives").jsonArray.forEach { primitive ->
                val accessor = primitive.jsonObject.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int
                val bounds = accessors[accessor].jsonObject
                val min = bounds.getValue("min").jsonArray.map { it.jsonPrimitive.double }
                val max = bounds.getValue("max").jsonArray.map { it.jsonPrimitive.double }
                repeat(8) { corner ->
                    var point = DoubleArray(3) { if (corner and (1 shl it) == 0) min[it] else max[it] }
                    chain.forEach { point = transform(point, it) }
                    repeat(3) { lo[it] = minOf(lo[it], point[it]); hi[it] = maxOf(hi[it], point[it]) }
                }
            }
        }
        node["children"]?.jsonArray?.forEach { visit(it.jsonPrimitive.int, chain) }
    }
    val scene = glb["scene"]?.jsonPrimitive?.int ?: 0
    glb.getValue("scenes").jsonArray[scene].jsonObject.getValue("nodes").jsonArray.forEach { visit(it.jsonPrimitive.int, emptyList()) }
    val size = DoubleArray(3) { hi[it] - lo[it] }
    (size[1] / size.max() * subject.extent).toFloat()
}
