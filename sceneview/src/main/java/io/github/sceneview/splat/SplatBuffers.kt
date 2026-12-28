package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure CPU-side math for [io.github.sceneview.node.SplatNode]: per-splat data-texture packing,
 * draw batching, and the painter's (back-to-front) sort.
 *
 * Everything here is plain JVM Kotlin (no Filament / Android calls) so the texel layout,
 * batch-splitting, and sort-order contracts are unit-testable without a device — the GPU
 * upload itself lives in `SplatNode`.
 *
 * ### Texel layout contract (mirrors `splat.mat`)
 *
 * Per-splat attributes live in three square `texWidth x texWidth` data textures, uploaded
 * **once**, in the [SplatCloud]'s own order: splat `s` is texel `(s % texWidth, s / texWidth)`.
 * A fourth texture, `splatOrder`, maps each draw slot to a splat index; it carries the
 * painter's sort and is the only one re-uploaded when the camera moves (4 bytes per splat).
 * The instance `i` of a batch with base offset `o` draws slot `o + i`.
 *
 * | Texture              | Format    | Content |
 * |----------------------|-----------|---------|
 * | `splatOrder`         | `R32UI`   | splat index drawn at this slot (back-to-front) |
 * | `splatPositionScale` | `RGBA16F` | centre `xyz` (model space), `a` = [HALF_EXTENT_SIGMA]·max(scaleX, scaleY, scaleZ) |
 * | `splatColorOpacity`  | `RGBA16F` | SH0 colour `rgb`, opacity `0..1` in `a` (straight — the fragment premultiplies) |
 * | `splatRotationScale` | `RGBA32UI`| two IEEE half floats per channel, low half first: `(qx,qy) (qz,qw) (sx,sy) (sz,0)` |
 *
 * The three data textures accept any `order` (texel `i` holds splat `order[i]`) — pass the
 * identity to get the static layout above.
 */
object SplatBuffers {

    /**
     * Filament hardware-instancing cap per renderable: `RenderableManager.Builder.instances(n)`
     * **silently clamps** `n` to 32767 (`RenderableManager.h`, Filament 1.71+). Clouds above
     * this are split into multiple renderables ("batches") sharing the same data textures,
     * each shifted by its `instanceOffset` material parameter.
     *
     * Must never exceed [FILAMENT_INSTANCE_CLAMP]: Filament draws no slot past it (#4896).
     */
    const val MAX_INSTANCES_PER_BATCH = 32767

    /** The most instances Filament draws for one renderable, whatever `instances(n)` asks for. */
    internal const val FILAMENT_INSTANCE_CLAMP = 32767

    /**
     * Furthest reach of a splat quad in gaussian standard deviations: `splat.mat` never draws
     * past 3σ along either ellipse axis (beyond it a gaussian contributes < 1.1%), and shrinks
     * the quad further for faint splats. The culling box uses this radius on the largest axis,
     * so it always contains every quad. Keep in sync with the `min(3.0, …)` in `splat.mat`.
     */
    const val HALF_EXTENT_SIGMA = 3f

    /** Floats per texel in both data textures (RGBA). */
    private const val FLOATS_PER_TEXEL = 4

    /** Below this count [subjectBox] keeps every splat: a share of so few means nothing. */
    internal const val MIN_TRIMMED_SPLATS = 1_000

    /** Splats [subjectBox] reads at most, so that a scan of a million does not hold the main thread. */
    internal const val SUBJECT_SAMPLES = 16_384

    /** Share of the splats [subjectBox] leaves out at each end of each axis. */
    internal const val LOST_SHARE = 0.005f

    /**
     * Side of the square data texture needed to hold [count] texels:
     * the smallest `w` with `w * w >= count` (minimum 1 — Filament rejects 0-sized textures).
     *
     * Square because `splat.mat` derives both texel coordinates from the single `texWidth`
     * parameter.
     */
    fun textureSize(count: Int): Int {
        require(count >= 0) { "count must be >= 0, was $count" }
        if (count <= 1) return 1
        var w = ceil(sqrt(count.toDouble())).toInt()
        // Guard the double→int boundary (e.g. counts just above a perfect square).
        while (w * w < count) w++
        return w
    }

    /**
     * Splits [count] splats into contiguous draw batches of at most [MAX_INSTANCES_PER_BATCH].
     *
     * Batch `b` renders texels `[first..last]`; its material gets `instanceOffset = first` so
     * `getInstanceIndex() + instanceOffset` indexes the shared textures globally. An empty
     * cloud yields no batches.
     */
    fun batchRanges(count: Int): List<IntRange> {
        require(count >= 0) { "count must be >= 0, was $count" }
        if (count == 0) return emptyList()
        return (0 until count step MAX_INSTANCES_PER_BATCH).map { start ->
            start until min(start + MAX_INSTANCES_PER_BATCH, count)
        }
    }

    /**
     * How many of [batch]'s instances are rendered when only the first [splatCount] texels of
     * the global draw order are visible: `0` (batch entirely past the cut — hide it) up to the
     * full batch size. Drives `SplatNode.splatCount`'s per-batch rebuild/hide decision.
     */
    fun visibleInBatch(splatCount: Int, batch: IntRange): Int =
        (splatCount - batch.first).coerceIn(0, batch.count())

    /**
     * Allocates a direct, native-ordered buffer for one `texWidth²` texture of [channels] 32-bit
     * values per texel, which must hold [count] texels.
     */
    private fun allocateTexels(textureSize: Int, count: Int, channels: Int = FLOATS_PER_TEXEL): ByteBuffer {
        require(textureSize * textureSize >= count) {
            "textureSize $textureSize (${textureSize * textureSize} texels) < count $count"
        }
        return ByteBuffer.allocateDirect(textureSize * textureSize * channels * Int.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
    }

    private fun requireOrderOf(cloud: SplatCloud, order: IntArray) =
        require(order.size == cloud.count) {
            "order must have one entry per splat: expected ${cloud.count}, was ${order.size}"
        }

    /**
     * Packs the `splatPositionScale` texture: texel `i` = centre `xyz` of splat [order]`[i]`
     * plus its bounding half-extent in `a` (see the texel layout contract above):
     * [HALF_EXTENT_SIGMA] times the *largest* of the three per-axis standard deviations. The
     * shader shapes each splat from `splatRotationScale` ([packRotationScale]); `a` is the
     * conservative radius the culling box ([boundingBox]) is built from.
     *
     * Unused tail texels (`i >= count`) stay zero: a zero half-extent collapses the quad to a
     * degenerate point which rasterizes nothing, so garbage texels can never paint.
     *
     * @param order draw order: `order[i]` = cloud index of the splat stored at texel `i`.
     *              Must be a permutation of `0 until cloud.count` (only size is validated).
     * @return a direct, native-ordered buffer of `textureSize² * 4` floats, positioned at 0.
     */
    fun packPositionScale(cloud: SplatCloud, order: IntArray, textureSize: Int): FloatBuffer {
        requireOrderOf(cloud, order)
        val buffer = allocateTexels(textureSize, cloud.count).asFloatBuffer()
        for (i in 0 until cloud.count) {
            val s = order[i]
            val p = s * 3
            buffer.put(i * FLOATS_PER_TEXEL, cloud.positions[p])
            buffer.put(i * FLOATS_PER_TEXEL + 1, cloud.positions[p + 1])
            buffer.put(i * FLOATS_PER_TEXEL + 2, cloud.positions[p + 2])
            buffer.put(i * FLOATS_PER_TEXEL + 3, HALF_EXTENT_SIGMA * maxScale(cloud.scales, s))
        }
        return buffer
    }

    /**
     * Packs the `splatColorOpacity` texture: texel `i` = linear `rgb` colour of splat
     * [order]`[i]` plus its straight opacity in `a`. Same ordering/tail semantics as
     * [packPositionScale].
     */
    fun packColorOpacity(cloud: SplatCloud, order: IntArray, textureSize: Int): FloatBuffer {
        requireOrderOf(cloud, order)
        val buffer = allocateTexels(textureSize, cloud.count).asFloatBuffer()
        for (i in 0 until cloud.count) {
            val s = order[i]
            val c = s * 3
            buffer.put(i * FLOATS_PER_TEXEL, cloud.colors[c])
            buffer.put(i * FLOATS_PER_TEXEL + 1, cloud.colors[c + 1])
            buffer.put(i * FLOATS_PER_TEXEL + 2, cloud.colors[c + 2])
            buffer.put(i * FLOATS_PER_TEXEL + 3, cloud.opacities[s])
        }
        return buffer
    }

    /**
     * Packs the `splatRotationScale` texture (`RGBA32UI`): texel `i` holds splat [order]`[i]`'s
     * unit rotation quaternion and three per-axis standard deviations as IEEE half floats, two
     * per 32-bit channel with the first value in the low 16 bits — the layout GLSL's
     * `unpackHalf2x16` reads: `(qx,qy) (qz,qw) (sx,sy) (sz,0)`.
     *
     * This is what turns each splat from a round disc into its real oriented ellipse. Unused
     * tail texels stay zero (a zero scale rasterizes nothing).
     *
     * @return a direct, native-ordered buffer of `textureSize² * 4` ints, positioned at 0.
     */
    fun packRotationScale(cloud: SplatCloud, order: IntArray, textureSize: Int): IntBuffer {
        requireOrderOf(cloud, order)
        val buffer = allocateTexels(textureSize, cloud.count).asIntBuffer()
        for (i in 0 until cloud.count) {
            val s = order[i]
            val q = s * 4
            val k = s * 3
            val base = i * FLOATS_PER_TEXEL
            buffer.put(base, packHalf2x16(cloud.rotations[q], cloud.rotations[q + 1]))
            buffer.put(base + 1, packHalf2x16(cloud.rotations[q + 2], cloud.rotations[q + 3]))
            buffer.put(base + 2, packHalf2x16(cloud.scales[k], cloud.scales[k + 1]))
            buffer.put(base + 3, packHalf2x16(cloud.scales[k + 2], 0f))
        }
        return buffer
    }

    /**
     * Packs the `splatOrder` texture (`R32UI`): slot `i` holds [order]`[i]`, the index of the
     * splat drawn there. This is the whole per-sort upload — 4 bytes per splat, versus
     * re-packing every attribute in draw order.
     *
     * @return a direct, native-ordered buffer of `textureSize²` ints, positioned at 0.
     */
    fun packOrder(order: IntArray, textureSize: Int): IntBuffer = packOrder(order, order.size, textureSize)

    /** [packOrder] of the first [count] entries of [order]; the texels past them stay 0. */
    internal fun packOrder(order: IntArray, count: Int, textureSize: Int): IntBuffer {
        require(count in 0..order.size) { "count $count outside 0..${order.size}" }
        val buffer = allocateTexels(textureSize, count, channels = 1).asIntBuffer()
        buffer.put(order, 0, count)
        buffer.rewind()
        return buffer
    }

    /**
     * Two floats as IEEE-754 half floats in one 32-bit word, [low] in bits 0–15 and [high] in
     * bits 16–31 — the inverse of GLSL `unpackHalf2x16`.
     */
    fun packHalf2x16(low: Float, high: Float): Int =
        (floatToHalf(high) shl 16) or floatToHalf(low)

    /**
     * Rounds [value] to the nearest IEEE-754 binary16 and returns its 16 bits (in the low half
     * of the int). Overflow saturates to ±infinity, NaN stays NaN, and values under the
     * smallest subnormal flush to a signed zero — `android.util.Half` behaviour, reimplemented
     * so the packing stays plain-JVM testable.
     */
    fun floatToHalf(value: Float): Int {
        val bits = java.lang.Float.floatToRawIntBits(value)
        val sign = (bits ushr 16) and 0x8000
        val exponent = (bits ushr 23) and 0xFF
        val mantissa = bits and 0x7FFFFF
        if (exponent == 0xFF) {
            // Infinity or NaN (keep a quiet-NaN payload bit so it stays a NaN).
            return sign or 0x7C00 or (if (mantissa != 0) 0x200 else 0)
        }
        val halfExponent = exponent - 127 + 15
        if (halfExponent >= 0x1F) return sign or 0x7C00 // overflow → infinity
        if (halfExponent <= 0) {
            // Subnormal half (or zero): shift the implicit-1 mantissa into place, round to nearest even.
            if (halfExponent < -10) return sign
            val m = mantissa or 0x800000
            val shift = 14 - halfExponent
            var half = m ushr shift
            val remainder = m and ((1 shl shift) - 1)
            val halfway = 1 shl (shift - 1)
            if (remainder > halfway || (remainder == halfway && (half and 1) == 1)) half++
            return sign or half
        }
        // Normal half: round the 23-bit mantissa to 10 bits, nearest even; a carry bumps the exponent.
        var half = (halfExponent shl 10) or (mantissa ushr 13)
        val remainder = mantissa and 0x1FFF
        if (remainder > 0x1000 || (remainder == 0x1000 && (half and 1) == 1)) half++
        return sign or half
    }

    /**
     * Painter's sort: returns the splat indices ordered **back-to-front** (farthest first)
     * relative to the camera at (model-space) position ([camX], [camY], [camZ]).
     *
     * The depth key is the squared euclidean distance to the camera — the standard splat-viewer
     * approximation of view-space z (identical ordering along the view axis; may differ from a
     * true z-sort for extreme off-axis pairs, which is visually negligible for alpha
     * compositing). Squared distances are non-negative, so their raw float bits are
     * monotonically ordered — each `(distanceBits << 32) | index` key is sorted as a primitive
     * `long` (no boxing) and read out in reverse.
     *
     * The camera position must be in the **cloud's model space** (i.e. the camera world
     * position transformed by the inverse of the node's world transform) whenever the node is
     * transformed; for an untransformed node, world space is model space.
     */
    fun sortBackToFront(positions: FloatArray, count: Int, camX: Float, camY: Float, camZ: Float): IntArray =
        sortBackToFront(positions, count, camX, camY, camZ, LongArray(count), IntArray(count))

    /**
     * [sortBackToFront] into caller-owned scratch: [keys] and [order] (each at least [count]
     * long) are overwritten and [order] is returned. `SplatNode` re-sorts on almost every frame of
     * an orbit; reusing the two arrays spares it 12 bytes of garbage per splat per sort.
     */
    internal fun sortBackToFront(
        positions: FloatArray,
        count: Int,
        camX: Float,
        camY: Float,
        camZ: Float,
        keys: LongArray,
        order: IntArray,
    ): IntArray {
        sortBackToFront(positions, count, camX, camY, camZ, keys, order, null)
        return order
    }

    /**
     * [sortBackToFront] of the splats [shown] keeps (`shown[i] == false` leaves splat `i` out;
     * `null` keeps them all) into [order]'s first entries, whose number it returns.
     */
    internal fun sortBackToFront(
        positions: FloatArray,
        count: Int,
        camX: Float,
        camY: Float,
        camZ: Float,
        keys: LongArray,
        order: IntArray,
        shown: BooleanArray?,
    ): Int = sortBackToFront(positions, count, camX, camY, camZ, keys, order, shown, null, count)

    /**
     * [sortBackToFront] of at most [budget] of the splats that [shown] keeps — the first ones of
     * [detailOrder] (`null` takes them all, whatever the budget) — into [order]'s first entries,
     * whose number it returns: `min(budget, number of shown splats)`.
     */
    internal fun sortBackToFront(
        positions: FloatArray,
        count: Int,
        camX: Float,
        camY: Float,
        camZ: Float,
        keys: LongArray,
        order: IntArray,
        shown: BooleanArray?,
        detailOrder: IntArray?,
        budget: Int,
    ): Int {
        require(detailOrder == null || detailOrder.size >= count) {
            "detailOrder must hold $count splats, was ${detailOrder?.size}"
        }
        require(positions.size >= 3 * count) {
            "positions must hold 3 floats per splat: expected >= ${3 * count}, was ${positions.size}"
        }
        require(keys.size >= count && order.size >= count) { "scratch must hold $count splats" }
        require(shown == null || shown.size >= count) { "shown must hold $count splats, was ${shown?.size}" }
        var n = 0
        for (candidate in 0 until count) {
            if (detailOrder != null && n >= budget) break
            val i = detailOrder?.get(candidate) ?: candidate
            if (shown != null && !shown[i]) continue
            val dx = positions[i * 3] - camX
            val dy = positions[i * 3 + 1] - camY
            val dz = positions[i * 3 + 2] - camZ
            val d2 = dx * dx + dy * dy + dz * dz
            // d2 >= 0 ⇒ raw IEEE-754 bits sort in numeric order as a (positive) int.
            keys[n++] = (java.lang.Float.floatToRawIntBits(d2).toLong() shl 32) or i.toLong()
        }
        keys.sort(0, n) // ascending distance = front-to-back
        for (i in 0 until n) {
            order[i] = (keys[n - 1 - i] and 0xFFFFFFFFL).toInt() // reversed = back-to-front
        }
        return n
    }

    /**
     * The order in which a cloud gives up its splats when the GPU cannot draw them all: every
     * splat index once, the ones to keep longest first. A budget of N draws the first N (shown)
     * entries, so the splats of a budget are always among those of a larger one, and growing the
     * budget only adds points.
     *
     * The order is a weighted shuffle. A plain shuffle keeps every part of the picture equally
     * thinned, and a quarter of the splats then cost a quarter of the pixels — but an eighth of
     * them is confetti, because the few large splats that close the surfaces are as likely to go
     * as the many small ones. Ranking by size alone keeps a solid picture from very few splats,
     * and nearly all of its pixels: on a GPU limited by blending it would save nothing. So the
     * shuffle is tilted, not replaced: a splat's odds follow the fourth root of its opacity times
     * the area of its two largest axes (Efraimidis–Spirakis keys, `-ln(u) / weight`). On the scan
     * of the Photographic 3D demo, the first 12 % of the splats cover 26 % of the pixels of the
     * whole, and the first quarter 46 %.
     *
     * The same cloud always gives the same order: `u` is a hash of the splat's index.
     */
    internal fun detailOrder(cloud: SplatCloud): IntArray {
        val count = cloud.count
        val keys = LongArray(count)
        for (i in 0 until count) {
            val s = i * 3
            val a = abs(cloud.scales[s])
            val b = abs(cloud.scales[s + 1])
            val c = abs(cloud.scales[s + 2])
            // The face a flat splat shows: its two largest axes, also when the third is zero.
            val area = max(a * b, max(b * c, a * c))
            val weight = sqrt(sqrt(cloud.opacities[i] * area))
            // A weightless (or NaN) splat gets the largest key there is, and goes last.
            val key = if (weight > 0f) -ln(unitHash(i)) / weight else Float.POSITIVE_INFINITY
            // key >= 0 ⇒ its raw IEEE-754 bits sort in numeric order, as in sortBackToFront.
            keys[i] = (java.lang.Float.floatToRawIntBits(key).toLong() shl 32) or i.toLong()
        }
        keys.sort()
        return IntArray(count) { (keys[it] and 0xFFFFFFFFL).toInt() }
    }

    /** A fixed pseudo-random number in `(0, 1)` for [index] (the 32-bit finaliser of MurmurHash3). */
    private fun unitHash(index: Int): Float {
        var h = index * -0x61c88647
        h = (h xor (h ushr 16)) * -0x7a143595
        h = (h xor (h ushr 13)) * -0x3d4d51cb
        h = h xor (h ushr 16)
        return ((h ushr 9) + 0.5f) / (1 shl 23)
    }

    /**
     * Model-space axis-aligned bounding box of the rendered cloud — every splat centre grown
     * by its billboard half-extent, so camera-facing quads never poke outside the culling box.
     *
     * @return `[centerX, centerY, centerZ, halfX, halfY, halfZ]` (the `Filament.Box` shape),
     *         or a unit-half-extent box at the origin for an empty cloud (Filament rejects
     *         fully degenerate boxes on renderables).
     */
    fun boundingBox(cloud: SplatCloud): FloatArray {
        if (cloud.count == 0) return floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (i in 0 until cloud.count) {
            val r = HALF_EXTENT_SIGMA * maxScale(cloud.scales, i)
            val x = cloud.positions[i * 3]
            val y = cloud.positions[i * 3 + 1]
            val z = cloud.positions[i * 3 + 2]
            minX = min(minX, x - r); maxX = max(maxX, x + r)
            minY = min(minY, y - r); maxY = max(maxY, y + r)
            minZ = min(minZ, z - r); maxZ = max(maxZ, z + r)
        }
        return floatArrayOf(
            (minX + maxX) / 2f, (minY + maxY) / 2f, (minZ + maxZ) / 2f,
            // Never fully degenerate — a flat (planar) cloud still needs a valid box.
            max((maxX - minX) / 2f, 1e-4f),
            max((maxY - minY) / 2f, 1e-4f),
            max((maxZ - minZ) / 2f, 1e-4f)
        )
    }

    /**
     * Model-space box of the **subject** of [cloud], in the shape of [boundingBox]: what
     * `scaleToUnits` and `centerOrigin` measure.
     *
     * A scan holds a few splats lost far from what was filmed or under its floor. A box around
     * them too would shrink the subject and leave it floating, so this one spans the splat centres
     * without the outermost [LOST_SHARE] at each end of each axis. It holds up to that share lost on
     * one side, about twice as much when they are lost all around; past it the box grows to them.
     *
     * Read on [SUBJECT_SAMPLES] splats at a regular step, so the same cloud always gives the same
     * box. A cloud under [MIN_TRIMMED_SPLATS] keeps its whole [boundingBox]. Culling needs that one
     * too, whatever the count: a box that leaves splats out would make them vanish at the edges.
     */
    internal fun subjectBox(cloud: SplatCloud): FloatArray {
        if (cloud.count < MIN_TRIMMED_SPLATS) return boundingBox(cloud)
        val samples = min(cloud.count, SUBJECT_SAMPLES)
        val lost = (samples * LOST_SHARE).toInt()
        val values = FloatArray(samples)
        val box = FloatArray(6)
        for (axis in 0 until 3) {
            for (i in 0 until samples) {
                val splat = (i.toLong() * cloud.count / samples).toInt()
                values[i] = cloud.positions[splat * 3 + axis]
            }
            values.sort()
            val low = values[lost]
            val high = values[samples - 1 - lost]
            box[axis] = (low + high) / 2f
            box[axis + 3] = (high - low) / 2f
        }
        return box
    }

    private fun maxScale(scales: FloatArray, splat: Int): Float {
        val s = splat * 3
        return max(scales[s], max(scales[s + 1], scales[s + 2]))
    }
}
