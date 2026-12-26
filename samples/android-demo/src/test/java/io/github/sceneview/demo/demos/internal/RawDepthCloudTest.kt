package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * JVM unit tests for [RawDepthCloud]. ARCore's `Image` is not mockable on the JVM, so
 * the cloud builder is fed a plain [ByteBuffer] shaped like ARCore's raw-depth +
 * confidence image pair.
 */
class RawDepthCloudTest {

    @Test
    fun `canvasPoints scales each axis and preserves packed order and data`() {
        val packed = intArrayOf(
            0, 0, 300,
            3, 1, 5_000,
            1, 0, 1_000,
        )
        val original = packed.copyOf()

        val points = RawDepthCloud.canvasPoints(packed, 4, 2, 200f, 600f)

        assertArrayEquals(floatArrayOf(0f, 0f, 150f, 300f, 50f, 0f), points, 0f)
        assertArrayEquals(original, packed)
    }

    @Test
    fun `canvasPoints uses post-rotation dimensions for a portrait cloud`() {
        val packed = cloudOf(*IntArray(6) { 1_000 }, width = 3, rotationDegrees = 90)

        val points = RawDepthCloud.canvasPoints(packed, 2, 3, 200f, 600f)

        assertArrayEquals(
            floatArrayOf(
                100f, 0f, 100f, 200f, 100f, 400f,
                0f, 0f, 0f, 200f, 0f, 400f,
            ),
            points,
            0f,
        )
    }

    @Test
    fun `canvasPoints returns no centers for an empty cloud`() {
        assertTrue(RawDepthCloud.canvasPoints(intArrayOf(), 4, 2, 200f, 600f).isEmpty())
    }

    /** The cloud of an image with these depths, in rows of [width]; every pixel is confident by default. */
    private fun cloudOf(
        vararg depthMm: Int,
        width: Int = depthMm.size,
        confidence: IntArray = IntArray(depthMm.size) { 200 },
        stride: Int = 1,
        confidenceThreshold: Int = 0,
        maxPoints: Int = RawDepthCloud.DEFAULT_MAX_POINTS,
        rotationDegrees: Int = 0,
    ): IntArray {
        val depth = ByteBuffer.allocate(depthMm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        depthMm.forEach { depth.putShort(it.toShort()) }
        return RawDepthCloud.buildCloud(
            depthBytes = depth,
            depthRowStrideBytes = width * 2,
            confidenceBytes = ByteBuffer.wrap(ByteArray(confidence.size) { confidence[it].toByte() }),
            confidenceRowStrideBytes = width,
            width = width,
            height = depthMm.size / width,
            stride = stride,
            confidenceThreshold = confidenceThreshold,
            maxPoints = maxPoints,
            rotationDegrees = rotationDegrees,
        )
    }

    @Test
    fun `buildCloud at stride 1 packs the place and depth of every pixel`() {
        assertArrayEquals(
            intArrayOf(
                0, 0, 300,
                1, 0, 1_000,
                0, 1, 5_000,
                1, 1, 65_535,
            ),
            cloudOf(300, 1_000, 5_000, 65_535, width = 2),
        )
    }

    @Test
    fun `nearby surfaces fall in warm, green and cool bands`() {
        val (near, middle, far) = listOf(500, 1_000, 2_000).map { RawDepthCloud.bucketArgb(RawDepthCloud.colorBucket(it)) }

        fun red(argb: Int) = (argb ushr 16) and 0xFF
        fun green(argb: Int) = (argb ushr 8) and 0xFF
        fun blue(argb: Int) = argb and 0xFF

        assertTrue("0.5 m should be warm", red(near) > green(near))
        assertTrue("1 m should be green rather than another red", green(middle) > red(middle))
        assertTrue(green(middle) > blue(middle))
        assertTrue("2 m should be cool", blue(far) > red(far))
        for (argb in listOf(near, middle, far)) {
            assertEquals("Points stay opaque regardless of distance", 255, argb ushr 24)
        }
    }

    @Test
    fun `buildCloud drops pixels below confidence threshold`() {
        val packed = cloudOf(
            1_000, 1_100, 1_200, 1_300,
            confidence = intArrayOf(50, 127, 128, 200),
            confidenceThreshold = 128,
        )
        assertArrayEquals(intArrayOf(2, 0, 1_200, 3, 0, 1_300), packed)
    }

    @Test
    fun `buildCloud drops zero-depth (no-data) pixels`() {
        assertArrayEquals(intArrayOf(0, 0, 1_000, 2, 0, 2_000), cloudOf(1_000, 0, 2_000, 0))
    }

    @Test
    fun `buildCloud at stride 2 sub-samples the image`() {
        // 4x2 image, stride 2 → 2x1 = 2 sampled positions: (0,0), (2,0).
        val packed = cloudOf(300, 400, 500, 600, 700, 800, 900, 1_000, width = 4, stride = 2)
        assertArrayEquals(intArrayOf(0, 0, 300, 2, 0, 500), packed)
    }

    @Test
    fun `buildCloud respects maxPoints cap`() {
        val packed = cloudOf(1_000, 1_100, 1_200, 1_300, maxPoints = 2)
        assertArrayEquals(intArrayOf(0, 0, 1_000, 1, 0, 1_100), packed)
    }

    @Test
    fun `buildCloud returns empty when threshold filters every pixel`() {
        val packed = cloudOf(1_000, 1_000, confidence = intArrayOf(10, 254), confidenceThreshold = 255)
        assertEquals(0, packed.size)
        assertEquals(0, RawDepthCloud.pointCount(packed))
    }

    @Test
    fun `buildCloud respects row-stride padding for depth and confidence independently`() {
        // 1×2 image. Depth rowStride = 4 (pixel + 2 bytes padding). Confidence rowStride = 3
        // (pixel + 2 bytes padding). The reader must read at byte offsets {0, 4} for depth
        // and {0, 3} for confidence, not interpret the padding as valid data.
        val width = 1
        val height = 2
        val depthRowStride = 4
        val confRowStride = 3
        val depthBuf = ByteBuffer.allocate(depthRowStride * height).order(ByteOrder.LITTLE_ENDIAN)
        depthBuf.putShort(0, 300.toShort())   // row 0
        depthBuf.putShort(4, 5_000.toShort()) // row 1
        val confBuf = ByteBuffer.allocate(confRowStride * height)
        confBuf.put(0, 200.toByte()) // row 0
        confBuf.put(3, 200.toByte()) // row 1
        // Bytes at 1,2,4,5 (conf) and 2,3,6,7 (depth) are padding 0x00.

        val packed = RawDepthCloud.buildCloud(
            depthBytes = depthBuf,
            depthRowStrideBytes = depthRowStride,
            confidenceBytes = confBuf,
            confidenceRowStrideBytes = confRowStride,
            width = width,
            height = height,
            stride = 1,
            confidenceThreshold = 0,
        )

        assertEquals(2, RawDepthCloud.pointCount(packed))
        assertEquals(300, RawDepthCloud.depthMm(packed, 0))
        assertEquals(5_000, RawDepthCloud.depthMm(packed, 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `buildCloud rejects zero-sized image`() {
        val empty = ByteBuffer.allocate(0)
        RawDepthCloud.buildCloud(empty, 0, empty, 0, 0, 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `buildCloud rejects stride less than 1`() {
        val empty = ByteBuffer.allocate(8)
        RawDepthCloud.buildCloud(empty, 8, empty, 4, 4, 1, stride = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `buildCloud rejects negative maxPoints`() {
        val empty = ByteBuffer.allocate(8)
        RawDepthCloud.buildCloud(empty, 8, empty, 4, 4, 1, maxPoints = -1)
    }

    @Test
    fun `buildCloud turns every point clockwise with the image`() {
        // 4x2 image with one pixel that has a depth: where each turn takes it.
        fun turned(x: Int, y: Int, degrees: Int): List<Int> {
            val depthMm = IntArray(8).also { it[y * 4 + x] = 1_000 }
            return cloudOf(*depthMm, width = 4, rotationDegrees = degrees).toList()
        }
        assertEquals(listOf(1, 3, 1_000), turned(x = 3, y = 0, degrees = 90))
        assertEquals(listOf(3, 1, 1_000), turned(x = 0, y = 0, degrees = 180))
        assertEquals(listOf(1, 3, 1_000), turned(x = 0, y = 1, degrees = 270))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `buildCloud rejects a rotation that is not a multiple of 90`() {
        val empty = ByteBuffer.allocate(8)
        RawDepthCloud.buildCloud(empty, 8, empty, 4, 4, 1, rotationDegrees = 45)
    }

    @Test
    fun `bucketedCenters groups every center by its depth band, in order`() {
        val near = DepthVisualization.NEAR_MM_DEFAULT
        val far = DepthVisualization.FAR_MM_DEFAULT
        val packed = intArrayOf(0, 0, near, 1, 0, far, 2, 0, near)
        val centers = floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f)
        val bands = RawDepthCloud.bucketedCenters(packed, centers)
        assertEquals(RawDepthCloud.COLOR_BUCKETS, bands.size)
        assertArrayEquals(floatArrayOf(1f, 2f, 5f, 6f), bands.first(), 0f)
        assertArrayEquals(floatArrayOf(3f, 4f), bands.last(), 0f)
        assertEquals("no other band holds any", 6, bands.sumOf { it.size })
    }

    @Test
    fun `colorBucket stays in range beyond the ramp ends`() {
        assertEquals(0, RawDepthCloud.colorBucket(1))
        assertEquals(RawDepthCloud.COLOR_BUCKETS - 1, RawDepthCloud.colorBucket(1_000_000))
    }
}
