package io.github.sceneview.splat

import io.github.sceneview.core.splat.SplatCloud
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.pow

/**
 * Pure-JVM pins for the [SplatBuffers] contracts consumed by `SplatNode` (#2646): the per-splat
 * texel layout (splat → texel round-trip), the 32767-instances/draw batch splitting, the
 * painter's (back-to-front) sort order, and the culling AABB.
 *
 * The GPU side (texture upload, instanced renderables, the actual pixels) needs a device — it is
 * covered by the #2646 demo-integration follow-up; this suite locks the maths that decides *what*
 * is uploaded and *in which order*.
 */
class SplatBuffersTest {

    /** A tiny cloud with distinct per-splat values so any index mix-up changes the output. */
    private fun cloud(count: Int) = SplatCloud(
        count = count,
        positions = FloatArray(3 * count) { i -> 100f * (i / 3) + (i % 3).toFloat() },
        scales = FloatArray(3 * count) { i -> 0.01f * (i / 3 + 1) * (i % 3 + 1) },
        rotations = FloatArray(4 * count) { i -> if (i % 4 == 3) 1f else 0f },
        colors = FloatArray(3 * count) { i -> (i % 255) / 255f },
        opacities = FloatArray(count) { i -> (i + 1f) / (count + 1f) }
    )

    // ── textureSize ───────────────────────────────────────────────────────────────────────────

    @Test
    fun textureSizeIsSmallestSquareSideHoldingCount() {
        assertEquals(1, SplatBuffers.textureSize(0))
        assertEquals(1, SplatBuffers.textureSize(1))
        assertEquals(2, SplatBuffers.textureSize(2))
        assertEquals(2, SplatBuffers.textureSize(4))
        assertEquals(3, SplatBuffers.textureSize(5))
        assertEquals(3, SplatBuffers.textureSize(9))
        assertEquals(4, SplatBuffers.textureSize(10))
        assertEquals(71, SplatBuffers.textureSize(5000))
        assertEquals(256, SplatBuffers.textureSize(65535))
        assertEquals(256, SplatBuffers.textureSize(65536))
        assertEquals(257, SplatBuffers.textureSize(65537))
    }

    @Test
    fun textureSizeAlwaysHoldsCount() {
        // Sweep across perfect-square boundaries where float sqrt rounding could under-size.
        for (count in 0..20_000) {
            val w = SplatBuffers.textureSize(count)
            assertTrue("textureSize($count) = $w too small", w * w >= count)
            if (count > 1) assertTrue("textureSize($count) = $w not minimal", (w - 1) * (w - 1) < count)
        }
    }

    // ── batchRanges ───────────────────────────────────────────────────────────────────────────

    @Test
    fun batchRangesSplitsAtMaxInstancesPerDraw() {
        assertEquals(emptyList<IntRange>(), SplatBuffers.batchRanges(0))
        assertEquals(listOf(0..0), SplatBuffers.batchRanges(1))
        assertEquals(listOf(0..32766), SplatBuffers.batchRanges(32767))
        assertEquals(listOf(0..32766, 32767..32767), SplatBuffers.batchRanges(32768))
        assertEquals(
            listOf(0..32766, 32767..65533, 65534..98300, 98301..99999),
            SplatBuffers.batchRanges(100_000)
        )
    }

    /**
     * #4896: `RenderableManager.Builder.instances(n)` clamps `n` to 32767 without a word, so a
     * batch asking for more draws only its first 32767 slots. With 65535-slot batches every
     * batch lost its back half — a slice of view depth — which showed as gaps along the seams
     * of any cloud over one batch. Every slot must be drawn once Filament has clamped.
     */
    @Test
    fun everySlotIsDrawnUnderFilamentsInstanceClamp() {
        assertTrue(SplatBuffers.MAX_INSTANCES_PER_BATCH <= SplatBuffers.FILAMENT_INSTANCE_CLAMP)
        for (count in intArrayOf(1, 32767, 32768, 65535, 65536, 262_672, 500_000)) {
            val drawn = BooleanArray(count)
            SplatBuffers.batchRanges(count).forEach { batch ->
                // What Filament actually draws for this renderable: instances(batch.count()), clamped.
                val instances = minOf(batch.count(), SplatBuffers.FILAMENT_INSTANCE_CLAMP)
                for (i in 0 until instances) drawn[batch.first + i] = true
            }
            val missing = drawn.count { !it }
            assertEquals("slots never drawn for a $count-splat cloud", 0, missing)
        }
    }

    @Test
    fun batchRangesAreContiguousCompleteAndCapped() {
        for (count in intArrayOf(1, 42, 65534, 65535, 65536, 131070, 131071, 500_000)) {
            val ranges = SplatBuffers.batchRanges(count)
            assertEquals("first batch starts at 0", 0, ranges.first().first)
            assertEquals("last batch ends at count-1", count - 1, ranges.last().last)
            ranges.forEach {
                assertTrue("batch $it exceeds cap", it.count() <= SplatBuffers.MAX_INSTANCES_PER_BATCH)
            }
            ranges.zipWithNext { a, b ->
                assertEquals("batches not contiguous: $a -> $b", a.last + 1, b.first)
            }
            assertEquals("batches cover every splat", count, ranges.sumOf { it.count() })
        }
    }

    @Test
    fun sortIntoReusedScratchMatchesAFreshSort() {
        val positions = FloatArray(3 * 500) { i -> ((i * 7919) % 1000) / 100f - 5f }
        val keys = LongArray(600)
        val order = IntArray(600) { -1 }
        for (cam in listOf(floatArrayOf(0f, 0f, 0f), floatArrayOf(9f, -2f, 4f), floatArrayOf(-7f, 3f, -1f))) {
            val fresh = SplatBuffers.sortBackToFront(positions, 500, cam[0], cam[1], cam[2])
            val reused = SplatBuffers.sortBackToFront(positions, 500, cam[0], cam[1], cam[2], keys, order)
            assertArrayEquals(fresh, reused.copyOf(500))
        }
    }

    @Test
    fun sortOfTheShownSplatsKeepsTheirBackToFrontOrder() {
        val positions = FloatArray(3 * 500) { i -> ((i * 7919) % 1000) / 100f - 5f }
        val shown = BooleanArray(500) { it % 3 != 0 }
        val keys = LongArray(500)
        val order = IntArray(500) { -1 }
        val all = SplatBuffers.sortBackToFront(positions, 500, 9f, -2f, 4f)
        val n = SplatBuffers.sortBackToFront(positions, 500, 9f, -2f, 4f, keys, order, shown)
        assertEquals(shown.count { it }, n)
        // The full order with the hidden splats taken out, nothing else moved.
        assertArrayEquals(all.filter { shown[it] }.toIntArray(), order.copyOf(n))
        assertEquals(0, SplatBuffers.sortBackToFront(positions, 500, 0f, 0f, 0f, keys, order, BooleanArray(500)))
        assertThrows(IllegalArgumentException::class.java) {
            SplatBuffers.sortBackToFront(positions, 500, 0f, 0f, 0f, keys, order, BooleanArray(10))
        }
    }

    // ── detailOrder (which splats a weak GPU gives up first, #6058) ─────────────────────────────

    /** [count] splats, every other one a hundred times wider than its neighbour. */
    private fun mixedSizes(count: Int) = SplatCloud(
        count = count,
        positions = FloatArray(3 * count) { i -> ((i * 7919) % 1000) / 100f - 5f },
        scales = FloatArray(3 * count) { i -> if ((i / 3) % 2 == 0) 0.5f else 0.005f },
        rotations = FloatArray(4 * count) { i -> if (i % 4 == 3) 1f else 0f },
        colors = FloatArray(3 * count),
        opacities = FloatArray(count) { 0.8f },
    )

    @Test
    fun detailOrderHoldsEverySplatOnceAndIsTheSameEveryTime() {
        val cloud = mixedSizes(4_000)
        val detail = SplatBuffers.detailOrder(cloud)

        assertArrayEquals(IntArray(4_000) { it }, detail.sortedArray())
        assertArrayEquals("A budget must keep the same splats from one sort to the next", detail, SplatBuffers.detailOrder(cloud))
    }

    @Test
    fun aBudgetedSortKeepsExactlyTheBudgetAndABiggerBudgetOnlyAddsSplats() {
        val cloud = mixedSizes(4_000)
        val detail = SplatBuffers.detailOrder(cloud)
        val keys = LongArray(4_000)
        val order = IntArray(4_000)
        val all = SplatBuffers.sortBackToFront(cloud.positions, 4_000, 9f, -2f, 4f)
        var smaller = emptySet<Int>()

        for (budget in listOf(0, 1, 500, 1_000, 3_999, 4_000, 10_000)) {
            val n = SplatBuffers.sortBackToFront(cloud.positions, 4_000, 9f, -2f, 4f, keys, order, null, detail, budget)
            val kept = order.copyOf(n)
            val expected = detail.take(budget).toSet()

            assertEquals(minOf(budget, 4_000), n)
            // The full back-to-front order with the splats over budget taken out, nothing moved.
            assertArrayEquals(all.filter { it in expected }.toIntArray(), kept)
            assertTrue("budget $budget lost splats of a smaller one", kept.toSet().containsAll(smaller))
            smaller = kept.toSet()
        }
    }

    @Test
    fun aBudgetCountsTheShownSplatsOnly() {
        val cloud = mixedSizes(4_000)
        val detail = SplatBuffers.detailOrder(cloud)
        val shown = BooleanArray(4_000) { it % 4 != 0 }
        val order = IntArray(4_000)

        // Hiding a quarter of the cloud must not thin what is left: 1 000 splats are drawn.
        val n = SplatBuffers.sortBackToFront(cloud.positions, 4_000, 0f, 0f, 0f, LongArray(4_000), order, shown, detail, 1_000)

        assertEquals(1_000, n)
        assertEquals(detail.filter { shown[it] }.take(1_000).toSet(), order.copyOf(n).toSet())
        // Fewer shown splats than the budget: all of them, and no more.
        val few = BooleanArray(4_000) { it < 300 }
        assertEquals(300, SplatBuffers.sortBackToFront(cloud.positions, 4_000, 0f, 0f, 0f, LongArray(4_000), order, few, detail, 1_000))
        assertThrows(IllegalArgumentException::class.java) {
            SplatBuffers.sortBackToFront(cloud.positions, 4_000, 0f, 0f, 0f, LongArray(4_000), order, null, IntArray(10), 5)
        }
    }

    @Test
    fun largeSplatsAreFavouredButSmallOnesAreNotLeftForLast() {
        val detail = SplatBuffers.detailOrder(mixedSizes(4_000))

        // Even indices are the wide splats: ten times the weight (fourth root of the area).
        val wideInFirstTenth = detail.take(400).count { it % 2 == 0 }
        val wideInFirstHalf = detail.take(2_000).count { it % 2 == 0 }

        assertTrue("wide splats in the first tenth: $wideInFirstTenth of 400", wideInFirstTenth in 320..399)
        // Ranked by size alone, the first half would be the 2 000 wide splats and nothing else.
        assertTrue("wide splats in the first half: $wideInFirstHalf of 2000", wideInFirstHalf in 1_500..1_990)
    }

    @Test
    fun aSplatThatWeighsNothingGoesLast() {
        val base = mixedSizes(100)
        val cloud = SplatCloud(
            100, base.positions, base.scales, base.rotations, base.colors,
            FloatArray(100) { if (it == 7) 0f else if (it == 42) Float.NaN else 0.8f },
        )

        assertEquals(setOf(7, 42), SplatBuffers.detailOrder(cloud).takeLast(2).toSet())
    }

    @Test
    fun aFlatSplatWeighsItsFaceNotNothing() {
        val base = mixedSizes(1_000)
        // Every splat perfectly flat: one axis is zero, as some trainers export surfaces.
        val flat = FloatArray(3 * 1_000) { i -> if (i % 3 == 2) 0f else base.scales[i] }
        val cloud = SplatCloud(1_000, base.positions, flat, base.rotations, base.colors, base.opacities)

        val detail = SplatBuffers.detailOrder(cloud)

        // Weightless splats would come out in file order; these are shuffled, wide ones first.
        assertFalse(detail.contentEquals(IntArray(1_000) { it }))
        assertTrue(detail.take(100).count { it % 2 == 0 } > 80)
    }

    // ── visibleInBatch (splatCount LOD cut) ───────────────────────────────────────────────────

    @Test
    fun visibleInBatchCutsTheGlobalOrderPerBatch() {
        val first = 0..32766
        val second = 32767..49999
        // Cut inside the first batch: second batch fully hidden.
        assertEquals(1000, SplatBuffers.visibleInBatch(1000, first))
        assertEquals(0, SplatBuffers.visibleInBatch(1000, second))
        // Cut inside the second batch: first batch fully visible.
        assertEquals(32767, SplatBuffers.visibleInBatch(40_000, first))
        assertEquals(7233, SplatBuffers.visibleInBatch(40_000, second))
        // Extremes.
        assertEquals(0, SplatBuffers.visibleInBatch(0, first))
        assertEquals(32767, SplatBuffers.visibleInBatch(50_000, first))
        assertEquals(17233, SplatBuffers.visibleInBatch(50_000, second))
    }

    // ── texel packing round-trip ──────────────────────────────────────────────────────────────

    @Test
    fun packPositionScaleRoundTripsSplatToTexel() {
        val cloud = cloud(5)
        val order = IntArray(5) { it }
        val textureSize = SplatBuffers.textureSize(5) // 3x3 = 9 texels
        val buffer = SplatBuffers.packPositionScale(cloud, order, textureSize)

        assertEquals(textureSize * textureSize * 4, buffer.remaining())
        for (i in 0 until 5) {
            assertEquals("texel $i x", cloud.positions[i * 3], buffer.get(i * 4), 0f)
            assertEquals("texel $i y", cloud.positions[i * 3 + 1], buffer.get(i * 4 + 1), 0f)
            assertEquals("texel $i z", cloud.positions[i * 3 + 2], buffer.get(i * 4 + 2), 0f)
            val expectedHalfExtent = SplatBuffers.HALF_EXTENT_SIGMA * maxOf(
                cloud.scales[i * 3], cloud.scales[i * 3 + 1], cloud.scales[i * 3 + 2]
            )
            assertEquals("texel $i half-extent", expectedHalfExtent, buffer.get(i * 4 + 3), 1e-7f)
        }
    }

    @Test
    fun packFollowsTheDrawOrderPermutation() {
        val cloud = cloud(4)
        val order = intArrayOf(2, 0, 3, 1) // texel i holds splat order[i]
        val textureSize = SplatBuffers.textureSize(4)
        val positionScale = SplatBuffers.packPositionScale(cloud, order, textureSize)
        val colorOpacity = SplatBuffers.packColorOpacity(cloud, order, textureSize)

        order.forEachIndexed { texel, splat ->
            assertEquals(cloud.positions[splat * 3], positionScale.get(texel * 4), 0f)
            assertEquals(cloud.positions[splat * 3 + 2], positionScale.get(texel * 4 + 2), 0f)
            assertEquals(cloud.colors[splat * 3], colorOpacity.get(texel * 4), 0f)
            assertEquals(cloud.colors[splat * 3 + 1], colorOpacity.get(texel * 4 + 1), 0f)
            assertEquals(cloud.opacities[splat], colorOpacity.get(texel * 4 + 3), 0f)
        }
    }

    @Test
    fun packLeavesUnusedTailTexelsZero() {
        val cloud = cloud(5)
        val textureSize = SplatBuffers.textureSize(5) // 9 texels, 4 unused
        val order = IntArray(5) { it }
        val positionScale = SplatBuffers.packPositionScale(cloud, order, textureSize)
        val colorOpacity = SplatBuffers.packColorOpacity(cloud, order, textureSize)
        for (i in 5 until textureSize * textureSize) {
            for (c in 0 until 4) {
                // A zero half-extent collapses the instanced quad — garbage texels never paint.
                assertEquals("positionScale tail texel $i.$c", 0f, positionScale.get(i * 4 + c), 0f)
                assertEquals("colorOpacity tail texel $i.$c", 0f, colorOpacity.get(i * 4 + c), 0f)
            }
        }
    }

    @Test
    fun packColorOpacityRoundTripsColorAndOpacity() {
        val cloud = cloud(3)
        val buffer = SplatBuffers.packColorOpacity(cloud, IntArray(3) { it }, SplatBuffers.textureSize(3))
        for (i in 0 until 3) {
            assertEquals(cloud.colors[i * 3], buffer.get(i * 4), 0f)
            assertEquals(cloud.colors[i * 3 + 1], buffer.get(i * 4 + 1), 0f)
            assertEquals(cloud.colors[i * 3 + 2], buffer.get(i * 4 + 2), 0f)
            assertEquals(cloud.opacities[i], buffer.get(i * 4 + 3), 0f)
        }
    }

    @Test
    fun packValidatesOrderAndTextureSize() {
        val cloud = cloud(4)
        assertThrows(IllegalArgumentException::class.java) {
            SplatBuffers.packPositionScale(cloud, IntArray(3), 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SplatBuffers.packPositionScale(cloud, IntArray(4), 1) // 1 texel < 4 splats
        }
    }

    // ── painter's sort ────────────────────────────────────────────────────────────────────────

    @Test
    fun sortBackToFrontOrdersFarthestFirst() {
        // Splats along -z; camera at the origin looking anywhere: distance decides.
        val positions = floatArrayOf(
            0f, 0f, -1f, // splat 0 — nearest
            0f, 0f, -5f, // splat 1 — farthest
            0f, 0f, -3f  // splat 2 — middle
        )
        assertArrayEquals(
            intArrayOf(1, 2, 0),
            SplatBuffers.sortBackToFront(positions, 3, 0f, 0f, 0f)
        )
    }

    @Test
    fun sortIsViewDependent() {
        // Same cloud, camera moved beyond the far end: the order flips.
        val positions = floatArrayOf(
            0f, 0f, -1f,
            0f, 0f, -5f,
            0f, 0f, -3f
        )
        assertArrayEquals(
            intArrayOf(0, 2, 1),
            SplatBuffers.sortBackToFront(positions, 3, 0f, 0f, -10f)
        )
    }

    @Test
    fun sortReturnsAPermutationOnLargeClouds() {
        val count = 10_000
        val cloud = cloud(count)
        val order = SplatBuffers.sortBackToFront(cloud.positions, count, 5f, -3f, 2f)
        assertEquals(count, order.size)
        assertEquals("order must be a permutation", count, order.toSortedSet().size)
        // Verify global monotonicity: each texel is at least as close as the previous one.
        fun d2(s: Int): Float {
            val dx = cloud.positions[s * 3] - 5f
            val dy = cloud.positions[s * 3 + 1] + 3f
            val dz = cloud.positions[s * 3 + 2] - 2f
            return dx * dx + dy * dy + dz * dz
        }
        order.toList().zipWithNext { far, near ->
            assertTrue("not back-to-front at $far -> $near", d2(far) >= d2(near))
        }
    }

    // ── bounding box ──────────────────────────────────────────────────────────────────────────

    @Test
    fun boundingBoxGrowsCentersByBillboardHalfExtent() {
        val cloud = SplatCloud(
            count = 2,
            positions = floatArrayOf(-1f, 0f, 0f, 1f, 0f, 0f),
            scales = FloatArray(6) { 0.1f }, // half-extent = 3σ = 0.3
            rotations = floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
            colors = FloatArray(6),
            opacities = floatArrayOf(1f, 1f)
        )
        val box = SplatBuffers.boundingBox(cloud)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f), box.copyOfRange(0, 3), 1e-6f)
        assertEquals(1.3f, box[3], 1e-6f) // x: centers ±1 grown by 0.3
        assertEquals(0.3f, box[4], 1e-6f) // y: grown only
        assertEquals(0.3f, box[5], 1e-6f)
    }

    // ── subject box (scaleToUnits, centerOrigin) ──────────────────────────────────────────────

    /** Splats spread over a cube of 1 m, but for the first [lost] of every thousand, 9 m under it. */
    private fun cubeWithLostSplats(count: Int, lost: Int): SplatCloud {
        val random = Random(1)
        return SplatCloud(
            count = count,
            positions = FloatArray(count * 3) { i ->
                if (i % 3 == 1 && i / 3 % 1000 < lost) -9f else random.nextFloat()
            },
            scales = FloatArray(count * 3) { 0.01f },
            rotations = FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            colors = FloatArray(count * 3),
            opacities = FloatArray(count) { 1f },
        )
    }

    @Test
    fun subjectBoxLeavesLostSplatsOutAndTheCullingBoxKeepsThem() {
        val scan = cubeWithLostSplats(count = 200_000, lost = 4)
        val subject = SplatBuffers.subjectBox(scan)
        subject.forEach { assertEquals(0.5f, it, 0.01f) }

        val culling = SplatBuffers.boundingBox(scan)
        assertEquals("the lowest splat is still drawn", -9.03f, culling[1] - culling[4], 1e-3f)
    }

    @Test
    fun subjectBoxMeasuresASampleAsItWouldEverySplat() {
        val scan = cubeWithLostSplats(count = 200_000, lost = 2)
        val measured = SplatBuffers.subjectBox(scan)
        for (axis in 0 until 3) {
            val all = FloatArray(scan.count) { scan.positions[it * 3 + axis] }.apply { sort() }
            val lost = (scan.count * SplatBuffers.LOST_SHARE).toInt()
            assertEquals(all[lost], measured[axis] - measured[axis + 3], 0.005f)
            assertEquals(all[scan.count - 1 - lost], measured[axis] + measured[axis + 3], 0.005f)
        }
        assertArrayEquals("the same cloud, the same box", measured, SplatBuffers.subjectBox(scan), 0f)
    }

    @Test
    fun subjectBoxOfASmallCloudIsItsWholeBox() {
        val few = cubeWithLostSplats(count = SplatBuffers.MIN_TRIMMED_SPLATS - 1, lost = 1)
        assertArrayEquals(SplatBuffers.boundingBox(few), SplatBuffers.subjectBox(few), 0f)
    }

    // ── rotation/scale texture (anisotropic projection input) ────────────────────────────────

    /** Decodes an IEEE-754 binary16 bit pattern — the GLSL `unpackHalf2x16` side of the contract. */
    private fun halfToFloat(half: Int): Float {
        val sign = if (half and 0x8000 != 0) -1f else 1f
        val exponent = (half ushr 10) and 0x1F
        val mantissa = half and 0x3FF
        return when (exponent) {
            0 -> sign * mantissa * 2f.pow(-24)
            0x1F -> if (mantissa == 0) sign * Float.POSITIVE_INFINITY else Float.NaN
            else -> sign * (1f + mantissa / 1024f) * 2f.pow(exponent - 15)
        }
    }

    @Test
    fun floatToHalfMatchesKnownBitPatterns() {
        assertEquals(0x0000, SplatBuffers.floatToHalf(0f))
        assertEquals(0x8000, SplatBuffers.floatToHalf(-0f))
        assertEquals(0x3C00, SplatBuffers.floatToHalf(1f))
        assertEquals(0xBC00, SplatBuffers.floatToHalf(-1f))
        assertEquals(0x3800, SplatBuffers.floatToHalf(0.5f))
        assertEquals(0x7BFF, SplatBuffers.floatToHalf(65504f)) // largest finite half
        assertEquals(0x7C00, SplatBuffers.floatToHalf(1e6f)) // overflow → +inf
        assertEquals(0x0400, SplatBuffers.floatToHalf(6.1035156e-5f)) // smallest normal
        assertEquals(0x0001, SplatBuffers.floatToHalf(5.9604645e-8f)) // smallest subnormal
        assertEquals(0x0000, SplatBuffers.floatToHalf(1e-9f)) // underflow → 0
        assertEquals(0x3555, SplatBuffers.floatToHalf(1f / 3f)) // round to nearest
        assertTrue(halfToFloat(SplatBuffers.floatToHalf(Float.NaN)).isNaN())
    }

    @Test
    fun floatToHalfRoundTripsWithinHalfPrecision() {
        // Quaternion components and gaussian scales from 0.05 mm to 10 m: relative error must stay
        // within binary16's half-ulp (2^-11) for normals.
        val values = (-1000..1000).map { it / 1000f } +
            (0..200).map { 5e-5f * 1.07f.pow(it) }.filter { it < 10f }
        for (v in values) {
            val back = halfToFloat(SplatBuffers.floatToHalf(v))
            if (abs(v) >= 6.1035156e-5f) {
                assertTrue("$v -> $back", abs(back - v) <= abs(v) * 2f.pow(-11) * 1.0001f)
            } else {
                assertTrue("$v -> $back", abs(back - v) <= 2f.pow(-25))
            }
        }
    }

    @Test
    fun packHalf2x16PutsTheFirstValueInTheLowBits() {
        assertEquals((0xBC00 shl 16) or 0x3C00, SplatBuffers.packHalf2x16(1f, -1f))
    }

    @Test
    fun packRotationScaleWritesQuaternionThenScalesPerTexel() {
        val cloud = SplatCloud(
            count = 2,
            positions = FloatArray(6),
            scales = floatArrayOf(0.01f, 0.02f, 0.03f, 0.5f, 0.25f, 0.125f),
            rotations = floatArrayOf(0f, 0f, 0f, 1f, 0.5f, -0.5f, 0.5f, -0.5f),
            colors = FloatArray(6),
            opacities = floatArrayOf(1f, 1f)
        )
        val order = intArrayOf(1, 0)
        val packed = SplatBuffers.packRotationScale(cloud, order, SplatBuffers.textureSize(2))
        assertEquals(2 * 2 * 4, packed.capacity())
        fun unpack(word: Int) = floatArrayOf(halfToFloat(word and 0xFFFF), halfToFloat(word ushr 16))
        // Texel 0 = splat 1.
        assertArrayEquals(floatArrayOf(0.5f, -0.5f), unpack(packed.get(0)), 0f)
        assertArrayEquals(floatArrayOf(0.5f, -0.5f), unpack(packed.get(1)), 0f)
        assertArrayEquals(floatArrayOf(0.5f, 0.25f), unpack(packed.get(2)), 0f)
        assertArrayEquals(floatArrayOf(0.125f, 0f), unpack(packed.get(3)), 0f)
        // Texel 1 = splat 0.
        assertArrayEquals(floatArrayOf(0f, 0f), unpack(packed.get(4)), 0f)
        assertArrayEquals(floatArrayOf(0f, 1f), unpack(packed.get(5)), 0f)
        assertArrayEquals(floatArrayOf(0.01f, 0.02f), unpack(packed.get(6)), 1e-5f)
        assertArrayEquals(floatArrayOf(0.03f, 0f), unpack(packed.get(7)), 2e-5f)
        // Tail texels stay zero: zero scale draws nothing.
        for (i in 8 until 16) assertEquals(0, packed.get(i))
    }

    @Test
    fun packOrderWritesOneSplatIndexPerSlot() {
        val packed = SplatBuffers.packOrder(intArrayOf(2, 0, 1), SplatBuffers.textureSize(3))
        assertEquals(4, packed.capacity())
        assertEquals(0, packed.position())
        assertEquals(listOf(2, 0, 1, 0), (0 until 4).map { packed.get(it) })
        assertThrows(IllegalArgumentException::class.java) {
            SplatBuffers.packOrder(IntArray(5), 2)
        }
    }

    @Test
    fun packOrderOfTheFirstSlotsLeavesTheRestZero() {
        val packed = SplatBuffers.packOrder(intArrayOf(2, 0, 1, 3), 2, SplatBuffers.textureSize(4))
        assertEquals(listOf(2, 0, 0, 0), (0 until 4).map { packed.get(it) })
        assertThrows(IllegalArgumentException::class.java) {
            SplatBuffers.packOrder(IntArray(2), 3, 2)
        }
    }

    // ── SplatCloud stand-in validation (interface contract, #2646 P1a) ───────────────────────

    @Test
    fun splatCloudValidatesArraySizes() {
        assertThrows(IllegalArgumentException::class.java) {
            SplatCloud(2, FloatArray(5), FloatArray(6), FloatArray(8), FloatArray(6), FloatArray(2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SplatCloud(2, FloatArray(6), FloatArray(6), FloatArray(7), FloatArray(6), FloatArray(2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SplatCloud(2, FloatArray(6), FloatArray(6), FloatArray(8), FloatArray(6), FloatArray(3))
        }
        // Well-formed: does not throw.
        SplatCloud(2, FloatArray(6), FloatArray(6), FloatArray(8), FloatArray(6), FloatArray(2))
    }
}
