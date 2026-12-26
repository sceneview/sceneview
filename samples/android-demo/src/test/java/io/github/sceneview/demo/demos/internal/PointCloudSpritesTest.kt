package io.github.sceneview.demo.demos.internal

import org.junit.Assert.assertEquals
import org.junit.Test

/** JVM unit tests for [PointCloudSprites] (#4624). */
class PointCloudSpritesTest {

    private val palette = PointCloudSprites.Palette(
        low = floatArrayOf(0f, 0f, 1f),
        high = floatArrayOf(0f, 1f, 0f),
        fresh = floatArrayOf(1f, 0f, 0f),
    )
    private val stridePerPoint = PointCloudSprites.VERTICES_PER_POINT * PointCloudSprites.STRIDE

    /** [xyzc] seen at [seenMs], drawn at [nowMs] by a camera at the origin looking down -Z. */
    private fun sprites(seenMs: Long, nowMs: Long, minConfidence: Float, vararg xyzc: Float): Pair<Int, FloatArray> {
        val count = xyzc.size / 4
        val cloud = FeaturePointAccumulator(capacity = count)
        cloud.ingest(IntArray(count) { it }, xyzc, count, seenMs)
        val out = FloatArray(count * stridePerPoint)
        val written = PointCloudSprites.write(
            cloud, minConfidence, nowMs, camX = 0f, camY = 0f, camZ = 0f,
            camForwardX = 0f, camForwardY = 0f, camForwardZ = -1f,
            focalPx = 1000f, radiusPx = 10f, palette = palette, out = out,
        )
        return written to out
    }

    @Test
    fun `sprites keep a constant on-screen radius and skip filtered points`() {
        val (written, out) = sprites(0L, 10_000L, 0.1f, 0f, 0f, -1f, 1f, 0f, 0f, -2f, 1f, 0f, 0f, -1f, 0.05f)
        assertEquals(2, written)
        val radiusNear = out[9]
        val radiusFar = out[stridePerPoint + 9]
        // Twice as far → twice the world radius → same size on screen (10 px × 1 m / 1000 px).
        assertEquals(0.01f, radiusNear, 1e-6f)
        assertEquals(2f * radiusNear, radiusFar, 1e-6f)
        // Long settled, fully confident: the "high" colour at the history opacity.
        assertEquals(1f, out[4], 1e-6f)
        assertEquals(PointCloudSprites.HISTORY_ALPHA, out[6], 1e-6f)
    }

    @Test
    fun `points at equal view depth have the same world radius off axis`() {
        val (_, out) = sprites(0L, 10_000L, 0f, 0f, 0f, -1f, 1f, 1f, 0f, -1f, 1f)
        assertEquals(out[9], out[stridePerPoint + 9], 1e-6f)
    }

    @Test
    fun `a point seen now takes the fresh colour at full opacity`() {
        val (_, out) = sprites(1_000L, 1_100L, 0f, 0f, 0f, -1f, 0f)
        assertEquals(1f, out[3], 1e-6f)
        assertEquals(0f, out[5], 1e-6f)
        assertEquals(1f, out[6], 1e-6f)
    }

    @Test
    fun `settle ramps from fresh to history`() {
        assertEquals(0f, PointCloudSprites.settle(0L))
        assertEquals(0f, PointCloudSprites.settle(PointCloudSprites.FRESH_MS))
        val halfway = PointCloudSprites.FRESH_MS + PointCloudSprites.SETTLE_MS / 2
        assertEquals(0.5f, PointCloudSprites.settle(halfway), 1e-6f)
        assertEquals(1f, PointCloudSprites.settle(60_000L))
    }

    @Test
    fun `indices draw two triangles per quad`() {
        val idx = PointCloudSprites.indices(2)
        assertEquals(listOf(0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7), idx.toList())
    }
}
