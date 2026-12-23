package io.github.sceneview.node

import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Detached, lowest-surface heights in the placed model's unpinched floor frame. */
internal class ContactShadowHeightMap(
    val width: Float,
    val depth: Float,
    val heights: FloatArray,
) {
    data class Mask(val width: Float, val depth: Float, val pixels: ByteArray)

    /**
     * Bake a small opacity map at the current physical scale. A separable maximum filter keeps
     * thin feet dark while smoothly extending each sample into the surrounding floor. The
     * softer contribution of elevated geometry leaves a light pool under a seat or cabinet.
     * The outside texels are clear, including for very small and very large models.
     */
    fun mask(scale: Float): Mask? {
        if (!(scale > 0f && scale.isFinite())) return null
        val fade = minOf(0.12f / scale, maxOf(width, depth) * 0.25f)
        val padding = fade + 0.02f
        val outWidth = width + 2f * padding
        val outDepth = depth + 2f * padding
        val values = FloatArray(MASK_SIZE * MASK_SIZE)
        // First fill the output at its own pixel centers, so solid surfaces stay solid even
        // when the output grid has more texels than the captured grid.
        for (z in 1 until MASK_SIZE - 1) for (x in 1 until MASK_SIZE - 1) {
            val u = ((x + 0.5f) / MASK_SIZE - 0.5f) * outWidth / width + 0.5f
            val v = ((z + 0.5f) / MASK_SIZE - 0.5f) * outDepth / depth + 0.5f
            if (u in 0f..<1f && v in 0f..<1f) {
                val height = heights[(v * SIZE).toInt() * SIZE + (u * SIZE).toInt()]
                if (height.isFinite()) values[z * MASK_SIZE + x] = opacity(height, scale)
            }
        }
        // Splat source texels into the padded map. Taking the maximum when downsampling
        // preserves a foot narrower than an output pixel.
        for (z in 0 until SIZE) for (x in 0 until SIZE) {
            val height = heights[z * SIZE + x]
            if (!height.isFinite()) continue
            val opacity = opacity(height, scale)
            val u = ((x + 0.5f) / SIZE - 0.5f) * width / outWidth + 0.5f
            val v = ((z + 0.5f) / SIZE - 0.5f) * depth / outDepth + 0.5f
            val px = (u * MASK_SIZE).toInt().coerceIn(1, MASK_SIZE - 2)
            val pz = (v * MASK_SIZE).toInt().coerceIn(1, MASK_SIZE - 2)
            val index = pz * MASK_SIZE + px
            values[index] = maxOf(values[index], opacity)
        }
        val horizontal = spread(values, fade * MASK_SIZE / outWidth, horizontal = true)
        val softened = spread(horizontal, fade * MASK_SIZE / outDepth, horizontal = false)
        val pixels = ByteArray(softened.size) { i ->
            val x = i % MASK_SIZE
            val z = i / MASK_SIZE
            if (x == 0 || z == 0 || x == MASK_SIZE - 1 || z == MASK_SIZE - 1) 0
            else (softened[i] * 255f).roundToInt().toByte()
        }
        return Mask(outWidth, outDepth, pixels)
    }

    private fun opacity(height: Float, scale: Float) = 0.16f + 0.84f * (1f - smooth(height * scale / 0.30f))

    private fun spread(input: FloatArray, radius: Float, horizontal: Boolean): FloatArray {
        // At least one neighboring pixel bridges raster sampling gaps and feathers tiny feet.
        val extent = maxOf(radius, 1.5f)
        val reach = ceil(extent).toInt().coerceAtMost(MASK_SIZE - 1)
        val weights = FloatArray(reach + 1) { 1f - smooth(it / extent) }
        val output = FloatArray(input.size)
        for (z in 0 until MASK_SIZE) for (x in 0 until MASK_SIZE) {
            val coordinate = if (horizontal) x else z
            val stride = if (horizontal) 1 else MASK_SIZE
            val index = z * MASK_SIZE + x
            var max = 0f
            for (offset in -minOf(reach, coordinate)..minOf(reach, MASK_SIZE - 1 - coordinate)) {
                max = maxOf(max, input[index + offset * stride] * weights[kotlin.math.abs(offset)])
            }
            output[index] = max
        }
        return output
    }

    companion object {
        const val SIZE = 96
        const val MASK_SIZE = 128

        private fun smooth(value: Float): Float {
            val t = value.coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /** Decode RG bytes from a reversed orthographic depth buffer. Zero is the clear depth. */
        fun decode(
            rgba: ByteBuffer,
            width: Float,
            depth: Float,
            nearHeight: Float,
            farHeight: Float,
        ): ContactShadowHeightMap? {
            if (rgba.capacity() < SIZE * SIZE * 4 || !(width > 0f && depth > 0f) ||
                !width.isFinite() || !depth.isFinite() || !nearHeight.isFinite() ||
                !farHeight.isFinite() || farHeight <= nearHeight) return null
            val heights = FloatArray(SIZE * SIZE) { i ->
                // The decoder always writes this marker, even for empty depth. It catches
                // incomplete readback or a color transform before replacing the fallback.
                if ((rgba.get(i * 4 + 2).toInt() and 255) !in 63..65 ||
                    (rgba.get(i * 4 + 3).toInt() and 255) != 255) return null
                val hi = rgba.get(i * 4).toInt() and 255
                val lo = rgba.get(i * 4 + 1).toInt() and 255
                val encoded = hi * 256 + lo
                if (encoded == 0) Float.POSITIVE_INFINITY
                else (farHeight - encoded / 65535f * (farHeight - nearHeight)).coerceAtLeast(0f)
            }
            // A missing or clipped depth pass must never replace a visible procedural shadow.
            if (heights.count { it.isFinite() } < 4 || heights.none { it < 0.05f }) return null
            return ContactShadowHeightMap(width, depth, heights)
        }
    }
}
