package io.github.sceneview.demo.demos.internal

import java.nio.ByteBuffer
import java.nio.ShortBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * ARCore's depth image as a false-color picture: `Y_16` samples, unsigned millimetres in
 * little-endian byte order, `0` for "unknown", turned into the `ARGB_8888` pixels of a
 * [android.graphics.Bitmap] overlay.
 *
 * It takes plain buffers, not ARCore's [com.google.ar.core.Image], which cannot be built on the
 * JVM: `DepthVisualizationTest` feeds it by hand.
 */
internal object DepthVisualization {

    /** The nearest depth told apart (millimetres): ARCore's depth starts at ~0.3 m, nearer is noise. */
    const val NEAR_MM_DEFAULT: Int = 300

    /**
     * The furthest depth told apart (millimetres). [com.google.ar.core.Config.DepthMode.AUTOMATIC]
     * reaches ~5 m on most phones; the ramp ends there so that a single far outlier does not
     * squash it.
     */
    const val FAR_MM_DEFAULT: Int = 5_000

    private const val TRANSPARENT: Int = 0x00000000

    /**
     * Clockwise rotation, in degrees, that makes an ARCore depth image upright on screen
     * for a given `android.view.Surface.ROTATION_*` display rotation.
     *
     * ARCore hands the depth image out in the **camera sensor** frame, which is landscape
     * and does not follow the display: in portrait the image arrives 90° off, which is
     * [#3184](https://github.com/sceneview/sceneview/issues/3184). The back-camera sensor
     * orientation is 90° on every Android phone this demo targets — the same assumption
     * `ARMLObjectLabelDemo` makes when it hands a CPU image to ML Kit, and the same table.
     *
     * @param surfaceRotation One of the `Surface.ROTATION_*` **ordinals** (0, 1, 2, 3) — not
     *                        degrees. An unknown value falls back to the portrait mapping.
     */
    fun displayRotationToDegrees(surfaceRotation: Int): Int = when (surfaceRotation) {
        0 -> 90 // Surface.ROTATION_0   — portrait
        1 -> 0 // Surface.ROTATION_90  — landscape, sensor already upright
        2 -> 270 // Surface.ROTATION_180 — reverse portrait
        3 -> 180 // Surface.ROTATION_270 — reverse landscape
        else -> 90
    }

    /** Width of a `width` × `height` image after [rotationDegrees] of clockwise rotation. */
    fun rotatedWidth(width: Int, height: Int, rotationDegrees: Int): Int =
        if (quarterTurns(rotationDegrees) % 2 == 0) width else height

    /** Height of a `width` × `height` image after [rotationDegrees] of clockwise rotation. */
    fun rotatedHeight(width: Int, height: Int, rotationDegrees: Int): Int =
        if (quarterTurns(rotationDegrees) % 2 == 0) height else width

    /** [rotationDegrees] as 0 to 3 clockwise quarter turns: samples are re-indexed, never resampled. */
    private fun quarterTurns(rotationDegrees: Int): Int {
        require(rotationDegrees % 90 == 0) { "rotationDegrees ($rotationDegrees) must be a multiple of 90" }
        return (rotationDegrees / 90).mod(4)
    }

    /**
     * Turbo-inspired false-color ramp: t=0 → red (near), t=1 → blue (far), clamped outside. Three
     * linear segments, red→yellow→cyan→blue, instead of the full 7-knot Turbo: it runs on the UI
     * thread once per frame at 240×180.
     *
     * @return 0xAARRGGBB, always opaque.
     */
    fun falseColorArgb(t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        return when {
            clamped < 1f / 3f -> rgb(1f, clamped * 3f, 0f)
            clamped < 2f / 3f -> ((clamped - 1f / 3f) * 3f).let { k -> rgb(1f - k, 1f, k) }
            else -> rgb(0f, 1f - (clamped - 2f / 3f) * 3f, 1f)
        }
    }

    /** The opaque color of [r], [g] and [b], each in `[0, 1]`. */
    private fun rgb(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or ((r * 0xFF).toInt() shl 16) or ((g * 0xFF).toInt() shl 8) or (b * 0xFF).toInt()

    /**
     * The ARGB pixels of a raw depth image: [depthBytes] holds [height] rows of [width]
     * little-endian samples, [rowStrideBytes] apart (ARCore pads them, so `>= width * 2`). It is
     * read by index, never consumed.
     *
     * The picture is turned [rotationDegrees] clockwise, a multiple of 90
     * ([displayRotationToDegrees], #3184), so the caller's bitmap is [rotatedWidth] ×
     * [rotatedHeight]: the *swapped* dimensions on a quarter turn. A sample of 0 ("no data")
     * comes out transparent, the camera showing through it.
     */
    fun depthBufferToArgb(
        depthBytes: ByteBuffer,
        width: Int,
        height: Int,
        rowStrideBytes: Int,
        rotationDegrees: Int = 0,
    ): IntArray {
        require(width > 0 && height > 0) { "depth image must be non-empty (got $width x $height)" }
        require(rowStrideBytes >= width * 2) {
            "rowStrideBytes ($rowStrideBytes) must be >= width*2 (${width * 2})"
        }
        return colorize(width, height, rotationDegrees) { x, y ->
            val at = y * rowStrideBytes + x * 2
            ((depthBytes.get(at + 1).toInt() and 0xFF) shl 8) or (depthBytes.get(at).toInt() and 0xFF)
        }
    }

    /**
     * The same picture from a packed `width × height` map, the layout of
     * `ArDepthFrame.millimetres`: an ML depth estimate fills it in the same landscape sensor
     * frame as ARCore's depth image, so the same [rotationDegrees] makes it upright.
     */
    fun millimetresToArgb(millimetres: ShortBuffer, width: Int, height: Int, rotationDegrees: Int = 0): IntArray {
        require(width > 0 && height > 0) { "depth map must be non-empty (got $width x $height)" }
        require(millimetres.limit() >= width * height) {
            "map holds ${millimetres.limit()} samples, needs ${width * height}"
        }
        return colorize(width, height, rotationDegrees) { x, y -> millimetres.get(y * width + x).toInt() and 0xFFFF }
    }

    /**
     * The picture of the samples [millimetresAt] gives, each written straight where the rotation
     * puts it: no second pass, no second buffer. On a quarter turn the axes swap, so the row
     * written comes from x and is [height] wide.
     */
    private inline fun colorize(width: Int, height: Int, rotationDegrees: Int, millimetresAt: (x: Int, y: Int) -> Int): IntArray {
        val turns = quarterTurns(rotationDegrees)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val mm = millimetresAt(x, y)
                val at = when (turns) {
                    1 -> x * height + (height - 1 - y)
                    2 -> (height - 1 - y) * width + (width - 1 - x)
                    3 -> (width - 1 - x) * height + y
                    else -> y * width + x
                }
                out[at] = if (mm == 0) {
                    TRANSPARENT
                } else {
                    falseColorArgb((mm - NEAR_MM_DEFAULT).toFloat() / (FAR_MM_DEFAULT - NEAR_MM_DEFAULT))
                }
            }
        }
        return out
    }

    /** A UI slider's value within the `[0, 1]` Compose holds it to. */
    fun clampUnit(value: Float): Float = max(0f, min(1f, value))
}
