package io.github.sceneview.core.splat

import io.github.sceneview.core.model.ModelFormat
import kotlin.math.abs

/**
 * Headerless .splat records as written by https://github.com/antimatter15/splat/blob/main/convert.py.
 * The exporter preserves the trainer's axes and applies exp, SH0 and sigmoid before writing.
 */
internal object RawSplatParser {
    private const val STRIDE = 32
    private const val SNIFF_BYTES = 4097

    // Both renderers upload xyz and the 3-sigma radius to an RGBA16F texture.
    private const val HALF_MAX = 65504f

    fun parse(bytes: ByteArray, maxDecodedBytes: Long): SplatCloud {
        if (bytes.isEmpty()) splatError("SPLAT: empty file, expected at least one 32-byte record")
        if (bytes.size % STRIDE != 0) {
            splatError("SPLAT: truncated record (file size ${bytes.size} is not a multiple of 32 bytes)")
        }
        // Even a complete ASCII OBJ can satisfy every numeric check below. Keep the text
        // detectors bounded regardless of the capture size, before allocating the cloud.
        val head = if (bytes.size <= SNIFF_BYTES) bytes else bytes.copyOf(SNIFF_BYTES)
        ModelFormat.sniffContent(head)?.let { splatError("SPLAT: found $it data instead of raw splats") }
        val count = bytes.size / STRIDE
        val needed = count.toLong() * DECODED_BYTES_PER_POINT
        if (needed > maxDecodedBytes) {
            splatError("SPLAT: decoding $count points needs $needed bytes, over the memory budget of $maxDecodedBytes bytes")
        }

        val positions = FloatArray(count * 3)
        val scales = FloatArray(count * 3)
        val rotations = FloatArray(count * 4)
        val colors = FloatArray(count * 3)
        val opacities = FloatArray(count)
        for (i in 0 until count) {
            val base = i * STRIDE
            for (axis in 0 until 3) {
                val p = readLeFloat(bytes, base + axis * 4)
                val s = readLeFloat(bytes, base + 12 + axis * 4)
                if (!p.isFinite() || abs(p) > HALF_MAX) splatError("SPLAT: invalid position $p at point $i")
                if (!s.isFinite() || s <= 0f || s * 3f > HALF_MAX) splatError("SPLAT: invalid scale $s at point $i")
                positions[i * 3 + axis] = p
                scales[i * 3 + axis] = s
                colors[i * 3 + axis] = bytes.unsigned(base + 24 + axis) / 255f
            }
            opacities[i] = bytes.unsigned(base + 27) / 255f

            // Unsigned wxyz stores 128 + 128*q. The /128 factor cancels on normalization.
            // A unit quaternion has length 128 here. Allow four codes for rounding, clipping
            // and writers using 127.5. Arbitrary aligned bytes (including zeroes) are not a pose.
            val w = bytes.unsigned(base + 28) - 128
            val x = bytes.unsigned(base + 29) - 128
            val y = bytes.unsigned(base + 30) - 128
            val z = bytes.unsigned(base + 31) - 128
            val lengthSquared = w * w + x * x + y * y + z * z
            if (lengthSquared !in 124 * 124..132 * 132) splatError("SPLAT: invalid quaternion at point $i")
            rotations[i * 4] = x.toFloat()
            rotations[i * 4 + 1] = y.toFloat()
            rotations[i * 4 + 2] = z.toFloat()
            rotations[i * 4 + 3] = w.toFloat()
            SplatMath.normalizeQuaternion(rotations, i * 4)
        }
        return SplatCloud(count, positions, scales, rotations, colors, opacities)
    }

    private fun ByteArray.unsigned(at: Int): Int = this[at].toInt() and 0xff
}
