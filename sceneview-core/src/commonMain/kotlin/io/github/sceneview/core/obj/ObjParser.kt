package io.github.sceneview.core.obj

import io.github.sceneview.core.threemf.FloatArrayBuilder
import io.github.sceneview.core.threemf.IntArrayBuilder
import io.github.sceneview.core.threemf.ThreeMfUnit
import io.github.sceneview.core.threemf.addAreaNormal
import io.github.sceneview.core.threemf.writeUnitNormal

internal object ObjParser {
    fun parse(bytes: ByteArray, unit: ThreeMfUnit, resolver: ((String) -> ByteArray?)?): ObjModel {
        val state = State()
        objLines(bytes) { tokens, line -> state.read(tokens, line) }
        if (state.groups.isEmpty()) objError("OBJ contains no faces")
        val materials = LinkedHashMap<String, ObjMaterial>()
        for (path in state.libraries) resolver?.invoke(path)?.let { ObjMtl.read(it, materials) }
        return ObjModel(unit, state.finish(), materials)
    }

    private class State {
        val positions = FloatArrayBuilder()
        val normals = FloatArrayBuilder()
        val uv = FloatArrayBuilder()
        val groups = LinkedHashMap<Pair<String, String>, Group>()
        val libraries = LinkedHashSet<String>()
        private var objectName = ""
        private var groupName = ""
        private var material: String? = null

        fun read(tokens: ObjTokens, line: Int) {
            when (tokens.next()) {
                "v" -> repeat(3) { positions.add(tokens.number(line)) }
                "vn" -> repeat(3) { normals.add(tokens.number(line)) }
                "vt" -> {
                    uv.add(tokens.number(line))
                    uv.add(tokens.next()?.let { number(it, line) } ?: 0f)
                    // OBJ permits a third texture coordinate; GLB uses only u/v.
                }
                "o" -> { objectName = tokens.rest(); groupName = "" }
                "g" -> groupName = tokens.rest()
                "usemtl" -> material = tokens.rest().ifEmpty { null }
                "mtllib" -> generateSequence { tokens.next(quoted = true) }.forEach { libraries += it.replace('\\', '/') }
                "f" -> face(tokens, line)
            }
        }

        private fun face(tokens: ObjTokens, line: Int) {
            val corners = generateSequence { tokens.next() }.mapTo(ArrayList()) { corner(it, line) }
            if (corners.size > 3 && corners.first().position == corners.last().position) {
                corners.removeAt(corners.lastIndex)
            }
            if (corners.size < 3) objError("OBJ line $line: a face needs at least three vertices")
            val group = groups.getOrPut(objectName to groupName) {
                Group(listOf(objectName, groupName).filter { it.isNotEmpty() }.joinToString("/").ifEmpty { "default" })
            }
            val triangles = ObjTriangulation.triangulate(IntArray(corners.size) { corners[it].position }, positions, line)
            for (index in triangles) {
                val corner = corners[index]
                group.corners.add(corner.position)
                group.corners.add(corner.texture)
                group.corners.add(corner.normal)
            }
            repeat(triangles.size / 3) { group.materials += material }
        }

        private fun corner(token: String, line: Int): Corner {
            val first = token.indexOf('/')
            if (first < 0) return Corner(index(token, positions.size / 3, line), -1, -1)
            val second = token.indexOf('/', first + 1)
            if (second >= 0 && token.indexOf('/', second + 1) >= 0) objError("OBJ line $line: invalid face '$token'")
            val vertex = index(token.substring(0, first), positions.size / 3, line)
            val texture = token.substring(first + 1, if (second < 0) token.length else second)
            val normal = if (second < 0) "" else token.substring(second + 1)
            val incomplete = if (second < 0) texture.isEmpty() else normal.isEmpty()
            if (incomplete) objError("OBJ line $line: incomplete face index '$token'")
            return Corner(
                vertex,
                if (texture.isEmpty()) -1 else index(texture, uv.size / 2, line),
                if (normal.isEmpty()) -1 else index(normal, normals.size / 3, line)
            )
        }

        /** Resolve each index against the corresponding table as it exists at this face. */
        private fun index(token: String, count: Int, line: Int): Int {
            val value = token.toIntOrNull() ?: objError("OBJ line $line: invalid index '$token'")
            val resolved = if (value > 0) value - 1 else count + value
            if (value == 0 || resolved !in 0 until count) objError("OBJ line $line: index $value out of range ($count)")
            return resolved
        }

        fun finish(): List<ObjGroup> {
            val packed = groups.values.map { it to it.corners.toArray() }
            val points = positions.toArray()
            val smooth = DoubleArray(points.size)
            for ((_, corners) in packed) {
                for (at in corners.indices step 9) {
                    addAreaNormal(points, corners[at] * 3, corners[at + 3] * 3, corners[at + 6] * 3, smooth)
                }
            }
            return packed.map { (group, corners) -> expand(group, corners, smooth) }
        }

        private fun expand(group: Group, corners: IntArray, smooth: DoubleArray): ObjGroup {
            val outPositions = FloatArray(corners.size)
            val outNormals = FloatArray(corners.size)
            val outUv = if ((1 until corners.size step 3).any { corners[it] >= 0 }) {
                FloatArray(corners.size / 3 * 2)
            } else null
            for (at in corners.indices step 3) {
                val vertex = corners[at] * 3
                val normal = corners[at + 2] * 3
                repeat(3) { outPositions[at + it] = positions[vertex + it] }
                val x = if (normal >= 0) normals[normal].toDouble() else smooth[vertex]
                val y = if (normal >= 0) normals[normal + 1].toDouble() else smooth[vertex + 1]
                val z = if (normal >= 0) normals[normal + 2].toDouble() else smooth[vertex + 2]
                writeUnitNormal(outNormals, at, x, y, z)
                val texture = corners[at + 1] * 2
                if (outUv != null && texture >= 0) {
                    outUv[at / 3 * 2] = uv[texture]
                    outUv[at / 3 * 2 + 1] = uv[texture + 1]
                }
            }
            return ObjGroup(group.name, outPositions, outNormals, outUv, group.materials)
        }
    }

    private class Group(val name: String) {
        val corners = IntArrayBuilder()
        val materials = ArrayList<String?>()
    }

    private class Corner(val position: Int, val texture: Int, val normal: Int)
}
