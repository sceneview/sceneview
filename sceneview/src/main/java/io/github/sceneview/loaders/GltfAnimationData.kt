package io.github.sceneview.loaders

import com.google.android.filament.Box
import io.github.sceneview.model.AnimationEnvelope
import org.json.JSONObject
import kotlin.math.acos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Compact, detached animation inputs. Only the node transforms, animation tracks and at most one
 * local tip per joint or one box per rigid part survive [read]. No mesh buffers or inverse
 * bind matrices are retained.
 */
internal class GltfAnimationData private constructor(
    private val nodes: List<Node>,
    private val order: IntArray,
    private val joints: IntArray,
    private val coverageNodes: IntArray,
    private val clips: List<Clip>,
    val isFullySkinned: Boolean,
) {
    private class Node(
        val parent: Int, val translation: FloatArray, val rotation: FloatArray,
        val scale: FloatArray, val matrix: DoubleArray?, val tip: FloatArray?,
        val rigidBounds: FloatArray?,
    )
    private class Clip(
        val name: String,
        val tracks: List<Track>,
        val duration: Float,
        val coverageComplete: Boolean,
    ) {
        val targets = tracks.mapTo(mutableSetOf()) { it.node to it.path }
    }
    private class Track(
        val node: Int, val path: String, val interpolation: String,
        val times: FloatArray, val values: FloatArray,
    ) {
        val width = if (path == "rotation") 4 else 3

        fun value(time: Float): FloatArray {
            val found = times.binarySearch(time)
            val left = (if (found >= 0) found else -found - 2).coerceIn(times.indices)
            val right = (left + 1).coerceAtMost(times.lastIndex)
            val cubic = interpolation == "CUBICSPLINE"
            fun at(key: Int, part: Int = 1, c: Int) =
                values[(if (cubic) key * 3 + part else key) * width + c]
            val dt = times[right] - times[left]
            val t = if (dt > 0f) ((time - times[left]) / dt).coerceIn(0f, 1f) else 0f
            val a = FloatArray(width) { at(left, c = it) }
            val b = FloatArray(width) { at(right, c = it) }
            val out = when {
                interpolation == "STEP" || left == right || time <= times.first() -> a
                cubic -> FloatArray(width) { c ->
                    val t2 = t * t
                    val t3 = t2 * t
                    (2 * t3 - 3 * t2 + 1) * a[c] + (t3 - 2 * t2 + t) * dt * at(left, 2, c) +
                        (-2 * t3 + 3 * t2) * b[c] + (t3 - t2) * dt * at(right, 0, c)
                }
                path == "rotation" -> {
                    var dot = a.indices.sumOf { (a[it] * b[it]).toDouble() }
                    if (dot < 0.0) { for (c in b.indices) b[c] = -b[c]; dot = -dot }
                    val angle = acos(dot.coerceIn(0.0, 1.0))
                    if (dot > 0.9995) FloatArray(width) { a[it] + t * (b[it] - a[it]) }
                    else FloatArray(width) {
                        ((sin((1 - t) * angle) * a[it] + sin(t * angle) * b[it]) / sin(angle)).toFloat()
                    }
                }
                else -> FloatArray(width) { a[it] + t * (b[it] - a[it]) }
            }
            if (path == "rotation") {
                val length = sqrt(out.sumOf { it.toDouble() * it })
                require(length.isFinite() && length > 0.0)
                for (c in out.indices) out[c] = (out[c] / length).toFloat()
            }
            require(out.all { it.isFinite() })
            return out
        }
    }

    fun clipIndex(name: String): Int = clips.indexOfFirst { it.name == name }

    /** Whether every renderable-affecting channel is represented by the sampled node origins. */
    internal fun coversRenderables(clips: Collection<Int>): Boolean = clips.all { clip ->
        this.clips.getOrNull(clip)?.coverageComplete == true
    }

    /** Whether [covering] writes every transform channel written by [covered]. */
    internal fun replaces(covering: Int, covered: Int): Boolean {
        val next = clips.getOrNull(covering) ?: return false
        val previous = clips.getOrNull(covered) ?: return false
        return next.coverageComplete && previous.coverageComplete &&
            previous.targets.isNotEmpty() && next.targets.containsAll(previous.targets)
    }

    /** Exact retained primitive-array payload, excluding object headers, references and strings. */
    val retainedArrayBytes: Int
        get() {
            val arrays = clips.flatMap { it.tracks }.flatMap { listOf(it.times, it.values) }.toSet()
            return arrays.sumOf { it.size * 4 } + order.size * 4 + joints.size * 4 +
                coverageNodes.size * 4 +
                nodes.sumOf {
                    (it.translation.size + it.rotation.size + it.scale.size + (it.tip?.size ?: 0)) * 4 +
                        (it.matrix?.size ?: 0) * 8 + (it.rigidBounds?.size ?: 0) * 4
                }
        }

    /** Joint origins for a particular clip/time, available to analytic JVM tests. */
    internal fun jointPositions(clip: Int, time: Float): List<FloatArray> {
        val world = worldMatrices(listOfNotNull(clips.getOrNull(clip)?.let { it to time }))
        return joints.map { index -> FloatArray(3) { world[index]!![12 + it].toFloat() } }
    }

    private fun worldMatrices(animations: List<Pair<Clip, Float>>): Array<DoubleArray?> {
        val translations = nodes.map { it.translation }.toTypedArray()
        val rotations = nodes.map { it.rotation }.toTypedArray()
        val scales = nodes.map { it.scale }.toTypedArray()
        animations.forEach { (clip, time) ->
            clip.tracks.forEach { track ->
                val value = track.value(time)
                when (track.path) {
                    "translation" -> translations[track.node] = value
                    "rotation" -> rotations[track.node] = value
                    "scale" -> scales[track.node] = value
                }
            }
        }
        val world = arrayOfNulls<DoubleArray>(nodes.size)
        for (index in order) {
            val node = nodes[index]
            val local = node.matrix ?: trs(translations[index], rotations[index], scales[index])
            world[index] = if (node.parent < 0) local else multiply(world[node.parent]!!, local)
        }
        return world
    }

    private fun extent(world: Array<DoubleArray?>): FloatArray {
        val box = FloatArray(6) { if (it < 3) Float.POSITIVE_INFINITY else Float.NEGATIVE_INFINITY }
        for (index in coverageNodes) {
            val m = world[index]!!
            val rigid = nodes[index].rigidBounds
            for (axis in 0..2) {
                // A rigid part may turn around an origin far from its geometry. Project its
                // entire local interval on this axis, including negative and changing scales.
                var lo = m[12 + axis]
                var hi = lo
                if (rigid != null) for (i in 0..2) {
                    val a = m[i * 4 + axis] * rigid[i]
                    val b = m[i * 4 + axis] * rigid[i + 3]
                    lo += minOf(a, b)
                    hi += maxOf(a, b)
                }
                require(lo.toFloat().isFinite() && hi.toFloat().isFinite())
                box[axis] = minOf(box[axis], lo.toFloat())
                box[axis + 3] = maxOf(box[axis + 3], hi.toFloat())
            }
        }
        return box
    }

    fun sample(clip: Int, samples: Int, rest: Box): AnimationEnvelope? {
        val animation = clips.getOrNull(clip)?.takeIf { it.tracks.isNotEmpty() } ?: return null
        val count = samples.coerceIn(2, 120)
        return envelope(
            List(count) { sample ->
                listOf(animation to animation.duration * sample / (count - 1))
            },
            rest,
        )
    }

    /** Samples the pose produced by applying clips in order, including cross-clip transforms. */
    fun sampleComposed(clips: Collection<Int>, samples: Int, rest: Box): AnimationEnvelope? {
        val animations = clips.mapNotNull { this.clips.getOrNull(it) }
            .filter { it.tracks.isNotEmpty() }
        if (animations.isEmpty()) return null
        val count = samples.coerceIn(2, 120)
        val phases = linkedSetOf<List<Float>>()
        phases += List(animations.size) { 0f }
        phases += List(animations.size) { 1f }
        // Retained clips can stop at a different phase from the clip that follows them. Include
        // each endpoint independently before filling the remaining bounded sample budget.
        animations.indices.forEach { varied ->
            phases += List(animations.size) { if (it == varied) 1f else 0f }
            phases += List(animations.size) { if (it == varied) 0f else 1f }
        }
        var sample = 1
        while (phases.size < count) {
            phases += List(animations.size) { clip ->
                ((sample * (clip + 1)) % (count - 1)).toFloat() / (count - 1)
            }
            sample++
        }
        return envelope(
            phases.take(count).map { phase ->
                animations.mapIndexed { index, animation ->
                    animation to animation.duration * phase[index]
                }
            },
            rest,
        )
    }

    private fun envelope(poses: List<List<Pair<Clip, Float>>>, rest: Box): AnimationEnvelope {
        val restJoints = extent(worldMatrices(emptyList()))
        val center = rest.center
        val half = rest.halfExtent
        val lowMargin = FloatArray(3) { maxOf(0f, restJoints[it] - (center[it] - half[it])) }
        val highMargin = FloatArray(3) { maxOf(0f, center[it] + half[it] - restJoints[3 + it]) }
        return AnimationEnvelope(listOf(rest) + poses.map { animations ->
            val world = worldMatrices(animations)
            val box = extent(world)
            for (axis in 0..2) { box[axis] -= lowMargin[axis]; box[axis + 3] += highMargin[axis] }
            // Extend the padded joint box only where a moving tip actually escapes it.
            for (index in joints) {
                val tip = nodes[index].tip ?: continue
                val m = world[index]!!
                for (axis in 0..2) {
                    val value = (m[axis] * tip[0] + m[4 + axis] * tip[1] +
                        m[8 + axis] * tip[2] + m[12 + axis]).toFloat()
                    if (!value.isFinite()) continue
                    box[axis] = minOf(box[axis], value)
                    box[axis + 3] = maxOf(box[axis + 3], value)
                }
            }
            Box(
                (box[0] + box[3]) / 2, (box[1] + box[4]) / 2, (box[2] + box[5]) / 2,
                (box[3] - box[0]) / 2, (box[4] - box[1]) / 2, (box[5] - box[2]) / 2,
            )
        })
    }

    companion object {
        fun withinLimits(nodeCount: Int, clipCount: Int) = nodeCount in 1..4096 && clipCount in 1..256

        /** Retain only detached animation inputs and the local tip of each contributing joint. */
        fun read(
            json: JSONObject,
            readAccessor: (Int) -> FloatArray?,
            tips: Map<Int, GltfRestPose.JointTip>,
        ): GltfAnimationData? {
            val skins = json.optJSONArray("skins")
            val animations = json.optJSONArray("animations")?.takeIf { it.length() > 0 } ?: return null
            val source = json.optJSONArray("nodes") ?: return null
            require(withinLimits(source.length(), animations.length()))
            val joints = linkedSetOf<Int>()
            val renderables = linkedSetOf<Int>()
            for (n in 0 until source.length()) {
                val node = source.getJSONObject(n)
                if (node.has("mesh")) renderables += n
                if (!node.has("mesh") || !node.has("skin")) continue
                val skin = skins?.getJSONObject(node.getInt("skin")) ?: return null
                val skinJoints = skin.getJSONArray("joints")
                for (j in 0 until skinJoints.length()) joints += skinJoints.getInt(j).also {
                    require(it in 0 until source.length())
                }
            }
            if (renderables.isEmpty()) return null
            val parents = IntArray(source.length()) { -1 }
            for (n in parents.indices) {
                val children = source.getJSONObject(n).optJSONArray("children") ?: continue
                for (c in 0 until children.length()) {
                    val child = children.getInt(c)
                    require(child in parents.indices && child != n && parents[child] == -1)
                    parents[child] = n
                }
            }
            // Validate before any ancestor walk, including rigid meshes outside the joint tree.
            val visited = IntArray(parents.size)
            for (start in parents.indices) {
                val chain = mutableListOf<Int>()
                var at = start
                while (at >= 0 && visited[at] == 0) {
                    visited[at] = 1
                    chain += at
                    at = parents[at]
                }
                require(at < 0 || visited[at] == 2) { "Cyclic glTF hierarchy" }
                chain.forEach { visited[it] = 2 }
            }
            val animatedTransforms = mutableSetOf<Int>()
            for (a in 0 until animations.length()) {
                val channels = animations.getJSONObject(a).getJSONArray("channels")
                for (c in 0 until channels.length()) {
                    val target = channels.getJSONObject(c).getJSONObject("target")
                    val node = target.optInt("node", -1)
                    if (node in parents.indices && target.optString("path") != "weights") {
                        animatedTransforms += node
                    }
                }
            }
            val sampledRenderables = renderables.filterTo(linkedSetOf()) { renderable ->
                val node = source.getJSONObject(renderable)
                if (!node.has("skin")) return@filterTo true
                var at = renderable
                while (at >= 0 && at !in animatedTransforms) at = parents[at]
                at >= 0
            }
            fun affectsSampledRenderable(target: Int): Boolean = sampledRenderables.any { renderable ->
                var at = renderable
                while (at >= 0 && at != target) at = parents[at]
                at == target
            }
            // Joint and renderable ancestors can affect the sampled skeleton or rigid geometry.
            // Keep them parent-first and without recursion.
            val order = linkedSetOf<Int>()
            for (tracked in joints + sampledRenderables) {
                val chain = mutableListOf<Int>()
                var at = tracked
                while (at >= 0 && at !in order) {
                    require(chain.size < source.length()) { "Cyclic glTF hierarchy" }
                    chain += at
                    at = parents[at]
                }
                order.addAll(chain.asReversed())
            }
            val remap = order.withIndex().associate { it.value to it.index }
            val accessors = json.getJSONArray("accessors")
            val meshes = json.optJSONArray("meshes")
            val nodes = order.map { n ->
                val node = source.getJSONObject(n)
                val rigid = if (node.has("mesh") && !node.has("skin")) {
                    meshes?.optJSONObject(node.getInt("mesh"))?.let { GltfFraming.meshBounds(it, accessors) }
                } else null
                Node(
                    remap[parents[n]] ?: -1,
                    node.vector("translation", floatArrayOf(0f, 0f, 0f)),
                    node.vector("rotation", floatArrayOf(0f, 0f, 0f, 1f)),
                    node.vector("scale", floatArrayOf(1f, 1f, 1f)),
                    node.optJSONArray("matrix")?.let { m ->
                        require(m.length() == 16)
                        DoubleArray(16) { m.getDouble(it).also { v -> require(v.isFinite()) } }
                    },
                    tips[n]?.point,
                    rigid,
                )
            }
            val arrays = mutableMapOf<Int, FloatArray>()
            var components = 0L
            fun accessor(index: Int, type: String): FloatArray {
                val item = accessors.getJSONObject(index)
                require(item.getString("type") == type && item.getInt("componentType") == 5126)
                return arrays.getOrPut(index) {
                    val width = if (type == "SCALAR") 1 else if (type == "VEC3") 3 else 4
                    components += item.getLong("count") * width
                    require(components in 1..1_048_576) // At most 4 MiB of keyframe payload per model.
                    requireNotNull(readAccessor(index)).also { values ->
                        require(values.size.toLong() == item.getLong("count") * width && values.all { it.isFinite() })
                    }
                }
            }
            val clips = List(animations.length()) { a ->
                val animation = animations.getJSONObject(a)
                val samplers = animation.getJSONArray("samplers")
                val channels = animation.getJSONArray("channels")
                var duration = 0f
                val tracks = mutableListOf<Track>()
                val targets = mutableSetOf<Pair<Int, String>>()
                var coverageComplete = true
                for (c in 0 until channels.length()) {
                    val channel = channels.getJSONObject(c)
                    val target = channel.getJSONObject("target")
                    val sampler = samplers.getJSONObject(channel.getInt("sampler"))
                    val times = accessor(sampler.getInt("input"), "SCALAR")
                    require(times.isNotEmpty() && times.first() >= 0f)
                    require((1 until times.size).all { times[it] > times[it - 1] })
                    duration = maxOf(duration, times.last())
                    val sourceNode = target.optInt("node", -1)
                    val path = target.getString("path")
                    if (path == "weights") {
                        if (sourceNode in renderables) coverageComplete = false
                        continue // Morph displacement is outside the origin heuristic.
                    }
                    // A rotation or scale can change the overhang beyond a sampled origin.
                    // Keep the measured corner pose as well, even with rigid mesh bounds.
                    if (path != "translation" && affectsSampledRenderable(sourceNode)) {
                        coverageComplete = false
                    }
                    val node = remap[sourceNode] ?: continue
                    require(path in listOf("translation", "rotation", "scale") && nodes[node].matrix == null)
                    require(targets.add(node to path))
                    val interpolation = sampler.optString("interpolation", "LINEAR")
                    require(interpolation in listOf("LINEAR", "STEP", "CUBICSPLINE"))
                    val values = accessor(sampler.getInt("output"), if (path == "rotation") "VEC4" else "VEC3")
                    val width = if (path == "rotation") 4 else 3
                    require(values.size == times.size * width * if (interpolation == "CUBICSPLINE") 3 else 1)
                    tracks += Track(node, path, interpolation, times, values)
                }
                Clip(animation.optString("name"), tracks, duration, coverageComplete)
            }
            val coverageNodes = (joints + sampledRenderables)
                .map { remap.getValue(it) }
                .toIntArray()
            return GltfAnimationData(
                nodes,
                IntArray(nodes.size) { it },
                joints.map { remap.getValue(it) }.toIntArray(),
                coverageNodes,
                clips,
                renderables.all { source.getJSONObject(it).has("skin") },
            )
        }

        private fun JSONObject.vector(key: String, default: FloatArray): FloatArray {
            val value = optJSONArray(key) ?: return default
            require(value.length() == default.size)
            return FloatArray(default.size) { value.getDouble(it).toFloat().also { v -> require(v.isFinite()) } }
        }

        private fun trs(t: FloatArray, r: FloatArray, s: FloatArray): DoubleArray {
            val x = r[0].toDouble(); val y = r[1].toDouble(); val z = r[2].toDouble(); val w = r[3].toDouble()
            return doubleArrayOf(
                (1 - 2 * (y * y + z * z)) * s[0], 2 * (x * y + z * w) * s[0], 2 * (x * z - y * w) * s[0], 0.0,
                2 * (x * y - z * w) * s[1], (1 - 2 * (x * x + z * z)) * s[1], 2 * (y * z + x * w) * s[1], 0.0,
                2 * (x * z + y * w) * s[2], 2 * (y * z - x * w) * s[2], (1 - 2 * (x * x + y * y)) * s[2], 0.0,
                t[0].toDouble(), t[1].toDouble(), t[2].toDouble(), 1.0,
            )
        }

        private fun multiply(a: DoubleArray, b: DoubleArray) = DoubleArray(16) { i ->
            (0..3).sumOf { k -> a[k * 4 + i % 4] * b[i / 4 * 4 + k] }
        }
    }
}
