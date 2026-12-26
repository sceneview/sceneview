package io.github.sceneview.demo.demos.internal

import java.nio.ByteBuffer
import kotlin.math.ln
import kotlin.math.min

/**
 * Pure-Kotlin helpers for ARCore raw-depth point cloud generation.
 *
 * `Config.DepthMode.RAW_DEPTH_ONLY` exposes raw per-pixel depth alongside a companion
 * **confidence image** ([com.google.ar.core.Frame.acquireRawDepthConfidenceImage]).
 * Confidence is a single-channel image where each byte (0..255) encodes the confidence
 * for the corresponding raw-depth pixel — 0 = "unreliable", 255 = "high confidence".
 *
 * [buildCloud] sub-samples and filters the (raw-depth, confidence) image pair into an
 * [IntArray] of `[x, y, depthMm]` triplets. [canvasPoints] projects those depth pixels
 * into a [FloatArray] of screen-space `[x, y]` pairs, preserving the order so the batched
 * outlines and colour bands use the same centers on the Compose `Canvas` overlay.
 */
internal object RawDepthCloud {

    /** Default sub-sample stride in depth-image pixels. Smaller → denser cloud. */
    const val DEFAULT_STRIDE: Int = 2

    /** Maximum points emitted per frame — caps the Compose Canvas draw cost. */
    const val DEFAULT_MAX_POINTS: Int = 4_000

    /** Default minimum confidence (0..255) to keep a point. */
    const val DEFAULT_CONFIDENCE_THRESHOLD: Int = 64

    // Keep a fixed 0.3–5 m range so a surface retains its color between frames.
    // Logarithmic spacing gives nearby surfaces more of the ramp than linear depth.
    private val logDepthRange = ln(
        DepthVisualization.FAR_MM_DEFAULT.toFloat() / DepthVisualization.NEAR_MM_DEFAULT
    )

    /**
     * Ints per point of a packed cloud, `[x, y, depthMm]`: the depth-image pixel (drawn at
     * fractional `x/width`, `y/height`) and its raw depth in millimetres. One flat [IntArray]
     * is one allocation per frame rather than thousands.
     */
    const val STRIDE_INTS: Int = 3

    /**
     * Build a packed `IntArray` of `[x, y, depthMm]` triplets from a raw-depth +
     * confidence image pair.
     *
     * @param depthBytes            Raw-depth `Y_16` (little-endian, row-strided) buffer.
     * @param depthRowStrideBytes   Number of bytes between consecutive depth rows.
     * @param confidenceBytes       Raw-depth confidence single-channel buffer (1 byte per pixel).
     * @param confidenceRowStrideBytes Number of bytes between consecutive confidence rows.
     * @param width                 Depth-image pixel width.
     * @param height                Depth-image pixel height.
     * @param stride                Sub-sample stride (>=1). Defaults to [DEFAULT_STRIDE].
     * @param confidenceThreshold   Minimum confidence (0..255) to keep a point.
     * @param maxPoints             Cap on emitted points so the Compose draw stays cheap.
     * @param rotationDegrees       Clockwise rotation, a multiple of 90, applied to every emitted
     *                              `(x, y)` so the cloud is upright on screen: ARCore hands the
     *                              image out in the camera-sensor frame, 90° off in portrait.
     *                              [DepthVisualization.displayRotationToDegrees] gives it.
     *
     * @return Packed array length = `nPoints * STRIDE_INTS`. `x`/`y` are already rotated — the
     *         caller must size its overlay to [DepthVisualization.rotatedWidth] /
     *         [DepthVisualization.rotatedHeight] of ([width], [height], [rotationDegrees]), not to
     *         the raw `width` / `height`, on a quarter turn.
     */
    fun buildCloud(
        depthBytes: ByteBuffer,
        depthRowStrideBytes: Int,
        confidenceBytes: ByteBuffer,
        confidenceRowStrideBytes: Int,
        width: Int,
        height: Int,
        stride: Int = DEFAULT_STRIDE,
        confidenceThreshold: Int = DEFAULT_CONFIDENCE_THRESHOLD,
        maxPoints: Int = DEFAULT_MAX_POINTS,
        rotationDegrees: Int = 0,
    ): IntArray {
        require(width > 0 && height > 0) { "raw-depth image must be non-empty (got $width x $height)" }
        require(stride >= 1) { "stride must be >= 1, was $stride" }
        require(depthRowStrideBytes >= width * 2) {
            "depthRowStrideBytes ($depthRowStrideBytes) must be >= width*2 (${width * 2})"
        }
        require(confidenceRowStrideBytes >= width) {
            "confidenceRowStrideBytes ($confidenceRowStrideBytes) must be >= width ($width)"
        }
        require(maxPoints >= 0) { "maxPoints must be >= 0, was $maxPoints" }
        val rotation = ((rotationDegrees % 360) + 360) % 360
        require(rotation % 90 == 0) {
            "rotationDegrees ($rotationDegrees) must be a multiple of 90"
        }
        // Upper bound = number of sampled pixels at this stride.
        val sampledPerRow = (width + stride - 1) / stride
        val sampledRows = (height + stride - 1) / stride
        val capacityPoints = min(sampledPerRow * sampledRows, maxPoints)
        val out = IntArray(capacityPoints * STRIDE_INTS)
        var n = 0

        var y = 0
        while (y < height && n < capacityPoints) {
            val depthRow = y * depthRowStrideBytes
            val confRow = y * confidenceRowStrideBytes
            var x = 0
            while (x < width && n < capacityPoints) {
                val confidence = confidenceBytes.get(confRow + x).toInt() and 0xFF
                if (confidence >= confidenceThreshold) {
                    val depthIdx = depthRow + x * 2
                    val lo = depthBytes.get(depthIdx).toInt() and 0xFF
                    val hi = depthBytes.get(depthIdx + 1).toInt() and 0xFF
                    val mm = (hi shl 8) or lo
                    if (mm > 0) {
                        // The pixel's place once the image is turned, as DepthVisualization turns it.
                        val base = n++ * STRIDE_INTS
                        out[base] = when (rotation) { 90 -> height - 1 - y; 180 -> width - 1 - x; 270 -> y; else -> x }
                        out[base + 1] = when (rotation) { 90 -> x; 180 -> height - 1 - y; 270 -> width - 1 - x; else -> y }
                        out[base + 2] = mm
                    }
                }
                x += stride
            }
            y += stride
        }
        // Compact: if we filtered out many points, return the tightly-sized array so
        // callers don't iterate over zero padding.
        return if (n == capacityPoints) out else out.copyOf(n * STRIDE_INTS)
    }

    /**
     * Map already-rotated depth pixels to canvas coordinates, preserving packed order so
     * the batched outlines and colour bands share the same centers.
     * Returns packed `[x, y]` pairs for the native Canvas without per-point allocations.
     * [depthWidth] and [depthHeight] must be the positive, post-rotation image dimensions.
     */
    fun canvasPoints(
        packed: IntArray,
        depthWidth: Int,
        depthHeight: Int,
        canvasWidth: Float,
        canvasHeight: Float,
    ): FloatArray {
        val widthF = depthWidth.toFloat()
        val heightF = depthHeight.toFloat()
        val points = FloatArray(pointCount(packed) * 2)
        for (i in 0 until pointCount(packed)) {
            points[i * 2] = x(packed, i) / widthF * canvasWidth
            points[i * 2 + 1] = y(packed, i) / heightF * canvasHeight
        }
        return points
    }

    /** Colour steps of the batched dots: the turbo ramp in [COLOR_BUCKETS] bands. */
    const val COLOR_BUCKETS: Int = 24

    /** The colour band of a depth, in `0 until COLOR_BUCKETS`: even steps of [logDepthRange]. */
    fun colorBucket(depthMm: Int): Int {
        val position = (ln(depthMm.toFloat() / DepthVisualization.NEAR_MM_DEFAULT) / logDepthRange).coerceIn(0f, 1f)
        return (position * COLOR_BUCKETS).toInt().coerceAtMost(COLOR_BUCKETS - 1)
    }

    /** The ARGB of a band: the ramp at the band's centre. */
    fun bucketArgb(bucket: Int): Int = DepthVisualization.falseColorArgb((bucket + .5f) / COLOR_BUCKETS)

    /**
     * Canvas centers grouped by colour band, so each band is one native `drawPoints` call
     * instead of one `drawCircle` per point. Index `b` holds band `b`'s packed `[x, y]` pairs.
     */
    fun bucketedCenters(packed: IntArray, centers: FloatArray): Array<FloatArray> {
        val count = pointCount(packed)
        val sizes = IntArray(COLOR_BUCKETS)
        val band = IntArray(count)
        for (i in 0 until count) {
            band[i] = colorBucket(depthMm(packed, i))
            sizes[band[i]]++
        }
        val out = Array(COLOR_BUCKETS) { FloatArray(sizes[it] * 2) }
        val fill = IntArray(COLOR_BUCKETS)
        for (i in 0 until count) {
            val b = band[i]
            out[b][fill[b]++] = centers[i * 2]
            out[b][fill[b]++] = centers[i * 2 + 1]
        }
        return out
    }

    /** Number of points encoded in a packed cloud array. */
    fun pointCount(packed: IntArray): Int = packed.size / STRIDE_INTS

    /** X pixel coordinate of the [index]-th point in a packed cloud. */
    fun x(packed: IntArray, index: Int): Int = packed[index * STRIDE_INTS]

    /** Y pixel coordinate of the [index]-th point in a packed cloud. */
    fun y(packed: IntArray, index: Int): Int = packed[index * STRIDE_INTS + 1]

    /** Depth (mm) of the [index]-th point in a packed cloud. */
    fun depthMm(packed: IntArray, index: Int): Int = packed[index * STRIDE_INTS + 2]
}
