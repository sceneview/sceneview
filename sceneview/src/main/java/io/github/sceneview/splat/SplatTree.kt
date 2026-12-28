package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A cloud that can be drawn with any number of splats and still look whole, only softer.
 *
 * Leaving splats out opens holes: each one covers a few pixels, and a tenth of them is a cloud of
 * specks. Here a budget of N draws N splats that stand for **all** of them: neighbours are merged
 * into one larger splat with their mean position, shape and colour, so the surface stays closed
 * and what goes is the detail.
 *
 * ### How
 *
 * - The splats are put in the order of a Z-order curve, where neighbours in space are neighbours
 *   in the list. The cells of the curve make a binary tree whose every node is a **range** of that
 *   list, split at one position; a position splits one node only, so the whole tree is that order
 *   plus one number per position.
 * - Each split has an error: how much would be lost by drawing its range as one splat, its size
 *   times how much its colours differ. [splits] holds them worst first. The first N − 1 cut the
 *   list in N ranges, and [merge] turns each into a splat. Detail goes first where it shows least.
 *
 * ### Cost
 *
 * Nothing of the cloud is copied: 8 bytes per splat, and only once a budget leaves splats out.
 * [merge] reads the cloud once. Built and used off the main thread, by one sort at a time.
 *
 * Fewer splats are cheaper for the vertex stage and the sort, not for the blending: a closed
 * surface has the same pixels to fill whatever it is made of. On the scan of the Photographic 3D
 * demo at 1080 x 2400, 8 192 merged splats blend three quarters of the pixels of the 232 483.
 *
 * @param keys Scratch of at least `cloud.count` longs, free to use during the construction only.
 */
internal class SplatTree(private val cloud: SplatCloud, keys: LongArray = LongArray(cloud.count)) {

    /** Every splat once, neighbours in space next to each other. */
    private val order: IntArray

    /** Every position that splits a node of the tree, `1 until count`, the worst loss first. */
    private val splits: IntArray

    init {
        val count = cloud.count
        require(keys.size >= count) { "keys must hold $count splats, was ${keys.size}" }
        fillCurveKeys(keys)
        keys.sort(0, count)
        val indexMask = (1L shl indexBits(count)) - 1
        order = IntArray(count) { (keys[it] and indexMask).toInt() }

        val errors = FloatArray(count)
        if (count > 1) Errors(keys, errors).of(0, count, depth = 0)
        for (position in 1 until count) {
            // A float >= 0 sorts as its raw bits; inverted, the largest error comes first.
            val bits = java.lang.Float.floatToRawIntBits(errors[position]).inv().toLong() and 0xFFFFFFFFL
            keys[position - 1] = (bits shl 31) or position.toLong()
        }
        keys.sort(0, max(count - 1, 0))
        splits = IntArray(max(count - 1, 0)) { (keys[it] and 0x7FFFFFFFL).toInt() }
    }

    /**
     * [budget] splats that stand for every splat [shown] keeps (`null` keeps them all), or those
     * splats themselves when there are no more of them than that.
     */
    fun merge(budget: Int, shown: BooleanArray? = null): SplatCloud {
        require(budget >= 1) { "budget must be >= 1, was $budget" }
        require(shown == null || shown.size >= cloud.count) {
            "shown must hold ${cloud.count} splats, was ${shown?.size}"
        }
        val startsRange = BooleanArray(cloud.count + 1)
        var ranges = if (shown == null || order.any { shown[it] }) 1 else 0
        // A split with nothing to draw on one side adds no splat: the next one takes its place.
        val useful = shown?.let(::usefulSplits)
        for (position in splits) {
            if (ranges >= budget) break
            if (useful != null && !useful[position]) continue
            startsRange[position] = true
            ranges++
        }
        startsRange[cloud.count] = true
        val merged = Merged(ranges)
        var from = 0
        for (to in 1..cloud.count) {
            if (!startsRange[to]) continue
            merged.add(from, to, shown)
            from = to
        }
        return merged.toCloud()
    }

    /**
     * Z-order keys: the bits of the three coordinates, interleaved, over the index of the splat.
     * The index makes every key different, so the tree below is defined even for splats at the same
     * place. One step for the three axes, or a flat cloud would be cut across its thickness.
     */
    private fun fillCurveKeys(keys: LongArray) {
        val count = cloud.count
        val positions = cloud.positions
        val low = FloatArray(3) { Float.POSITIVE_INFINITY }
        val high = FloatArray(3) { Float.NEGATIVE_INFINITY }
        for (i in 0 until count * 3) {
            val value = positions[i]
            if (!value.isFinite()) continue
            low[i % 3] = min(low[i % 3], value)
            high[i % 3] = max(high[i % 3], value)
        }
        val side = max(high[0] - low[0], max(high[1] - low[1], high[2] - low[2]))
        val indexBits = indexBits(count)
        val axisBits = min(MAX_AXIS_BITS, (Long.SIZE_BITS - 1 - indexBits) / 3)
        val last = (1 shl axisBits) - 1
        val steps = if (side > 0f) last / side else 0f
        for (i in 0 until count) {
            var key = 0L
            for (axis in 0 until 3) {
                // A NaN position becomes cell 0: it draws nothing, and must only not break the sort.
                val cell = ((positions[i * 3 + axis] - low[axis]) * steps).toInt().coerceIn(0, last)
                key = key or (spread(cell) shl axis)
            }
            keys[i] = (key shl indexBits) or i.toLong()
        }
    }

    /** The first position of `[from, to)` past the highest bit in which its keys differ. */
    private fun splitOf(keys: LongArray, from: Int, to: Int): Int {
        val bit = java.lang.Long.highestOneBit(keys[from] xor keys[to - 1])
        var below = from
        var above = to - 1
        while (above - below > 1) {
            val middle = (below + above) ushr 1
            if (keys[middle] and bit != 0L) above = middle else below = middle
        }
        return above
    }

    /**
     * The error of every split, written at its position. The sums of a node are those of its two
     * halves, so the whole tree costs one pass; the recursion is as deep as a key has bits.
     */
    private inner class Errors(private val keys: LongArray, private val errors: FloatArray) {
        // weight, weight·position (3), weight·|position|² with the splat's own spread,
        // weight·colour (3), weight·|colour|²: one row per depth and side.
        private val sums = Array(2 * (Long.SIZE_BITS + 1)) { DoubleArray(9) }

        /** @return the error of `[from, to)`, whose sums are left in the row of [depth] and [side]. */
        fun of(from: Int, to: Int, depth: Int, side: Int = 0): Float {
            val sum = sums[2 * depth + side]
            if (to - from == 1) {
                read(order[from], sum)
                return 0f
            }
            val split = splitOf(keys, from, to)
            val left = of(from, split, depth + 1, side = 0)
            val right = of(split, to, depth + 1, side = 1)
            val a = sums[2 * depth + 2]
            val b = sums[2 * depth + 3]
            for (i in sum.indices) sum[i] = a[i] + b[i]
            val weight = sum[0]
            val x = sum[1] / weight
            val y = sum[2] / weight
            val z = sum[3] / weight
            val size = sqrt(max(sum[4] / weight - x * x - y * y - z * z, 0.0))
            val red = sum[5] / weight
            val green = sum[6] / weight
            val blue = sum[7] / weight
            val contrast = sqrt(max(sum[8] / weight - red * red - green * green - blue * blue, 0.0))
            val own = (size * (CONTRAST_FLOOR + contrast)).toFloat().let { if (it >= 0f) it else 0f }
            // Never under the errors inside it, so that a node is always split before its halves.
            val error = max(own, Math.nextUp(max(left, right)))
            errors[split] = error
            return error
        }

        private fun read(splat: Int, sum: DoubleArray) {
            sum.fill(0.0)
            sum[0] = MIN_WEIGHT
            if (!isDrawable(splat)) return
            val weight = weightOf(splat)
            val p = splat * 3
            val positions = cloud.positions
            val scales = cloud.scales
            val colors = cloud.colors
            val x = positions[p].toDouble()
            val y = positions[p + 1].toDouble()
            val z = positions[p + 2].toDouble()
            val a = scales[p].toDouble()
            val b = scales[p + 1].toDouble()
            val c = scales[p + 2].toDouble()
            val red = colors[p].toDouble()
            val green = colors[p + 1].toDouble()
            val blue = colors[p + 2].toDouble()
            sum[0] = weight
            sum[1] = weight * x
            sum[2] = weight * y
            sum[3] = weight * z
            sum[4] = weight * (x * x + y * y + z * z + a * a + b * b + c * c)
            sum[5] = weight * red
            sum[6] = weight * green
            sum[7] = weight * blue
            sum[8] = weight * (red * red + green * green + blue * blue)
        }
    }

    /**
     * The splits with a splat that [shown] keeps on both sides, by position.
     *
     * A node is always split before its halves, so its range runs from the nearest split of lower
     * rank on its left to the nearest one on its right: one pass with a stack finds them all.
     */
    private fun usefulSplits(shown: BooleanArray): BooleanArray {
        val count = cloud.count
        val rank = IntArray(count)
        splits.forEachIndexed { i, position -> rank[position] = i }
        val shownBefore = IntArray(count + 1)
        for (i in 0 until count) shownBefore[i + 1] = shownBefore[i] + if (shown[order[i]]) 1 else 0
        val useful = BooleanArray(count)
        val open = IntArray(count)
        var top = 0
        for (position in 1..count) {
            while (top > 0 && (position == count || rank[open[top - 1]] > rank[position])) {
                val split = open[--top]
                val from = if (top == 0) 0 else open[top - 1]
                useful[split] = shownBefore[split] > shownBefore[from] && shownBefore[position] > shownBefore[split]
            }
            if (position < count) open[top++] = position
        }
        return useful
    }

    /**
     * A splat with a coordinate, a size or a rotation that is not a number draws nothing, and has no
     * place in a mean.
     */
    private fun isDrawable(splat: Int): Boolean {
        val i = splat * 3
        val q = splat * 4
        val positions = cloud.positions
        val scales = cloud.scales
        val rotations = cloud.rotations
        return (
            positions[i] + positions[i + 1] + positions[i + 2] + scales[i] + scales[i + 1] + scales[i + 2] +
                rotations[q] + rotations[q + 1] + rotations[q + 2] + rotations[q + 3]
            ).isFinite()
    }

    /** What a splat counts for: the light it hides, its opacity over the face it shows. */
    private fun weightOf(splat: Int): Double {
        val weight = cloud.opacities[splat].toDouble() * faceOf(cloud.scales, splat * 3)
        // Never zero, or a range of invisible splats has no mean.
        return if (weight > MIN_WEIGHT) weight else MIN_WEIGHT
    }

    /** The merged splats, written one range at a time. */
    private inner class Merged(private val capacity: Int) {
        private var size = 0
        private val positions = FloatArray(capacity * 3)
        private val scales = FloatArray(capacity * 3)
        private val rotations = FloatArray(capacity * 4)
        private val colors = FloatArray(capacity * 3)
        private val opacities = FloatArray(capacity)

        private val mean = DoubleArray(3)
        private val light = DoubleArray(3)
        private val axes = DoubleArray(9)
        private val spread = SymmetricMatrix()

        fun toCloud(): SplatCloud {
            check(size == capacity) { "$size ranges hold a shown splat, expected $capacity" }
            return SplatCloud(capacity, positions, scales, rotations, colors, opacities)
        }

        /** Adds the splat that stands for the [shown] ones of `order[from until to]`, if any. */
        fun add(from: Int, to: Int, shown: BooleanArray?) {
            var count = 0
            var last = -1
            var weight = 0.0
            mean.fill(0.0)
            light.fill(0.0)
            for (i in from until to) {
                val splat = order[i]
                if (shown != null && !shown[splat]) continue
                if (isDrawable(splat)) count++ else if (last >= 0) continue
                last = splat
                if (count == 0) continue
                val w = weightOf(splat)
                weight += w
                for (axis in 0 until 3) {
                    mean[axis] += w * cloud.positions[splat * 3 + axis]
                    // Splats blend as light and are stored as displayed: their mean is taken on
                    // the squares, close to the display's curve. A plain mean comes out darker.
                    val color = cloud.colors[splat * 3 + axis].toDouble()
                    light[axis] += w * color * color
                }
            }
            if (last < 0) return
            if (count > 1) merge(from, to, shown, weight) else copy(last)
            size++
        }

        private fun copy(splat: Int) {
            cloud.positions.copyInto(positions, size * 3, splat * 3, splat * 3 + 3)
            cloud.scales.copyInto(scales, size * 3, splat * 3, splat * 3 + 3)
            cloud.rotations.copyInto(rotations, size * 4, splat * 4, splat * 4 + 4)
            cloud.colors.copyInto(colors, size * 3, splat * 3, splat * 3 + 3)
            opacities[size] = cloud.opacities[splat]
        }

        private fun merge(from: Int, to: Int, shown: BooleanArray?, weight: Double) {
            for (axis in 0 until 3) mean[axis] /= weight
            spread.clear()
            for (i in from until to) {
                val splat = order[i]
                if (shown != null && !shown[splat] || !isDrawable(splat)) continue
                addSpread(splat, weightOf(splat) / weight)
            }
            spread.toAxes(axes)
            val s = size * 3
            for (axis in 0 until 3) scales[s + axis] = sqrt(max(spread.values[axis], 0.0)).toFloat()
            // The light the range hides, spread over the face of the merged splat. Over 1 it does
            // not fit under it: the splat grows instead, and closes the gap to its neighbours.
            val coverage = weight / max(faceOf(scales, s), MIN_WEIGHT)
            if (coverage > 1.0) {
                val growth = sqrt(min(coverage, MAX_GROWTH)).toFloat()
                for (axis in 0 until 3) scales[s + axis] *= growth
            }
            opacities[size] = min(coverage, 1.0).toFloat()
            for (axis in 0 until 3) {
                positions[s + axis] = mean[axis].toFloat()
                colors[s + axis] = sqrt(light[axis] / weight).toFloat()
            }
            writeRotation(axes, rotations, size * 4)
        }

        /** Adds `share · (R·S²·Rᵀ + d·dᵀ)` to [spread], `d` from the mean to the splat's centre. */
        private fun addSpread(splat: Int, share: Double) {
            val q = splat * 4
            val x = cloud.rotations[q].toDouble()
            val y = cloud.rotations[q + 1].toDouble()
            val z = cloud.rotations[q + 2].toDouble()
            val w = cloud.rotations[q + 3].toDouble()
            val p = splat * 3
            val a = cloud.scales[p].toDouble()
            val b = cloud.scales[p + 1].toDouble()
            val c = cloud.scales[p + 2].toDouble()
            spread.add(share, (1 - 2 * (y * y + z * z)) * a, 2 * (x * y + w * z) * a, 2 * (x * z - w * y) * a)
            spread.add(share, 2 * (x * y - w * z) * b, (1 - 2 * (x * x + z * z)) * b, 2 * (y * z + w * x) * b)
            spread.add(share, 2 * (x * z + w * y) * c, 2 * (y * z - w * x) * c, (1 - 2 * (x * x + y * y)) * c)
            spread.add(
                share,
                cloud.positions[p] - mean[0],
                cloud.positions[p + 1] - mean[1],
                cloud.positions[p + 2] - mean[2],
            )
        }
    }

    internal companion object {
        /** Under this no display shows a difference: keeps a mean defined where nothing is drawn. */
        private const val MIN_WEIGHT = 1e-20

        /** 2^21 cells per axis fill a key; [indexBits] leaves room for fewer in a large cloud. */
        private const val MAX_AXIS_BITS = 21

        /**
         * What a range of one colour still loses, next to one whose colours differ by 1: without it
         * a plain wall would come down to a handful of splats and lose its outline.
         */
        private const val CONTRAST_FLOOR = 0.15

        /**
         * How much the face of a merged splat may grow past the spread of what it stands for. Three
         * times closes the surfaces of a scan from 2 048 splats up; more only blurs its edges and
         * blends more pixels.
         */
        internal const val MAX_GROWTH = 3.0

        private fun indexBits(count: Int): Int = Int.SIZE_BITS - Integer.numberOfLeadingZeros(max(count - 1, 1))

        /** The bits of [value] with two zeros between each. */
        private fun spread(value: Int): Long {
            var x = value.toLong() and 0x1FFFFF
            x = (x or (x shl 32)) and 0x1F00000000FFFFL
            x = (x or (x shl 16)) and 0x1F0000FF0000FFL
            x = (x or (x shl 8)) and 0x100F00F00F00F00FL
            x = (x or (x shl 4)) and 0x10C30C30C30C30C3L
            return (x or (x shl 2)) and 0x1249249249249249L
        }

        /** The face a flat splat shows: its two largest axes, also when the third is zero. */
        private fun faceOf(scales: FloatArray, at: Int): Double {
            val a = abs(scales[at]).toDouble()
            val b = abs(scales[at + 1]).toDouble()
            val c = abs(scales[at + 2]).toDouble()
            return max(a * b, max(b * c, a * c))
        }

        /** The unit quaternion (xyzw) of the rotation whose columns are [axes], in [out] from [at]. */
        internal fun writeRotation(axes: DoubleArray, out: FloatArray, at: Int) {
            // Eigenvectors come in either handedness, and an axis of an ellipse has no sign.
            val determinant = axes[0] * (axes[4] * axes[8] - axes[5] * axes[7]) -
                axes[3] * (axes[1] * axes[8] - axes[2] * axes[7]) +
                axes[6] * (axes[1] * axes[5] - axes[2] * axes[4])
            val sign = if (determinant < 0) -1.0 else 1.0
            val m00 = axes[0]; val m10 = axes[1]; val m20 = axes[2]
            val m01 = axes[3]; val m11 = axes[4]; val m21 = axes[5]
            val m02 = axes[6] * sign; val m12 = axes[7] * sign; val m22 = axes[8] * sign
            // The largest of the four components first: the others divide by it.
            val x: Double
            val y: Double
            val z: Double
            val w: Double
            if (m00 + m11 + m22 > 0) {
                val s = 2 * sqrt(1 + m00 + m11 + m22)
                w = s / 4; x = (m21 - m12) / s; y = (m02 - m20) / s; z = (m10 - m01) / s
            } else if (m00 > m11 && m00 > m22) {
                val s = 2 * sqrt(1 + m00 - m11 - m22)
                w = (m21 - m12) / s; x = s / 4; y = (m01 + m10) / s; z = (m02 + m20) / s
            } else if (m11 > m22) {
                val s = 2 * sqrt(1 + m11 - m00 - m22)
                w = (m02 - m20) / s; x = (m01 + m10) / s; y = s / 4; z = (m12 + m21) / s
            } else {
                val s = 2 * sqrt(1 + m22 - m00 - m11)
                w = (m10 - m01) / s; x = (m02 + m20) / s; y = (m12 + m21) / s; z = s / 4
            }
            val length = sqrt(x * x + y * y + z * z + w * w)
            out[at] = (x / length).toFloat()
            out[at + 1] = (y / length).toFloat()
            out[at + 2] = (z / length).toFloat()
            out[at + 3] = (w / length).toFloat()
        }
    }
}

/** A 3×3 symmetric matrix built as a sum of `v·vᵀ`, and its axes. */
internal class SymmetricMatrix {
    private val m = DoubleArray(9)

    /** The eigenvalues, once [toAxes] ran, in the order of its columns. */
    val values = DoubleArray(3)

    fun clear() = m.fill(0.0)

    fun add(share: Double, x: Double, y: Double, z: Double) {
        m[0] += share * x * x
        m[4] += share * y * y
        m[8] += share * z * z
        m[1] += share * x * y
        m[2] += share * x * z
        m[5] += share * y * z
    }

    /** Writes the unit eigenvectors in the columns of [axes] (column-major), by Jacobi rotations. */
    fun toAxes(axes: DoubleArray) {
        m[3] = m[1]; m[6] = m[2]; m[7] = m[5]
        axes.fill(0.0)
        axes[0] = 1.0; axes[4] = 1.0; axes[8] = 1.0
        val enough = (m[0] + m[4] + m[8]) * PRECISION
        for (rotation in 0 until MAX_ROTATIONS) {
            var p = 0
            var q = 1
            if (abs(m[2]) > abs(m[1])) q = 2
            if (abs(m[5]) > abs(m[p * 3 + q])) { p = 1; q = 2 }
            val off = m[p * 3 + q]
            if (abs(off) <= enough) break
            val theta = (m[q * 4] - m[p * 4]) / (2 * off)
            val t = (if (theta >= 0) 1.0 else -1.0) / (abs(theta) + sqrt(theta * theta + 1))
            val c = 1 / sqrt(t * t + 1)
            val s = t * c
            for (k in 0 until 3) {
                val a = m[k * 3 + p]
                val b = m[k * 3 + q]
                m[k * 3 + p] = c * a - s * b
                m[k * 3 + q] = s * a + c * b
            }
            for (k in 0 until 3) {
                val a = m[p * 3 + k]
                val b = m[q * 3 + k]
                m[p * 3 + k] = c * a - s * b
                m[q * 3 + k] = s * a + c * b
            }
            for (k in 0 until 3) {
                val a = axes[p * 3 + k]
                val b = axes[q * 3 + k]
                axes[p * 3 + k] = c * a - s * b
                axes[q * 3 + k] = s * a + c * b
            }
        }
        for (axis in 0 until 3) values[axis] = m[axis * 4]
    }

    private companion object {
        /** Off the diagonal, this much of the trace is under what a half float holds. */
        const val PRECISION = 1e-9

        /** A 3×3 matrix needs six to ten rotations to get there. */
        const val MAX_ROTATIONS = 16
    }
}
