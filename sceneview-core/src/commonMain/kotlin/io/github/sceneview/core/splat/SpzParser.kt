package io.github.sceneview.core.splat

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Parser for Niantic **SPZ** files, the compressed 3D Gaussian Splatting interchange format
 * (https://github.com/nianticlabs/spz, MIT). Decode formulas follow the reference `load-spz.cc`.
 *
 * Supported:
 * - the legacy gzip container, version **2** (`first-three` quaternion, 3 bytes) and version
 *   **3** (`smallest-three` quaternion, 4 bytes) — the formats exported by Scaniverse, Marble,
 *   Polycam, KIRI et al.;
 * - the version **4** "NGSP" container (the reference library's default since v4): a 32-byte
 *   plaintext header, optional extension records, a table of contents, then one independent
 *   ZSTD frame per attribute, decoded by the pure-Kotlin [Zstd].
 *
 * Not supported: the never-released version 1 (float16 positions). Extension records (for
 * example `SPZ_ADOBE_coordinate_system`) are skipped, so a v4 file is read in the default RUB
 * frame like every legacy file.
 *
 * Every version stores the same per-attribute encodings, structure-of-arrays, little-endian:
 * ```
 * positions : numPoints * 9 bytes  (3 axes * 24-bit fixed point)
 * alphas    : numPoints * 1 byte
 * colors    : numPoints * 3 bytes
 * scales    : numPoints * 3 bytes  (uint8 log-encoded)
 * rotations : numPoints * (3 | 4) bytes
 * sh        : numPoints * shDim * 3 bytes  (ignored: SH degree 0 colour only)
 * ```
 * Legacy (after gzip): a 16-byte header `magic u32 | version u32 | numPoints u32 | shDegree u8 |
 * fractionalBits u8 | flags u8 | reserved u8`, then the arrays back to back.
 *
 * Version 4 (not compressed as a whole):
 * ```
 * header (32 bytes): magic u32 | version u32 | numPoints u32 | shDegree u8 | fractionalBits u8 |
 *                    flags u8 | numStreams u8 | tocByteOffset u32 | reserved[12]
 * extensions       : bytes 32 until tocByteOffset (when flags & 0x2)
 * TOC at tocByteOffset: numStreams * (compressedSize u64, uncompressedSize u64)
 * streams          : numStreams ZSTD frames, back to back, one per non-empty array above, in order
 * ```
 *
 * **Memory budget.** A compressed file says little about what decoding it costs: a few kilobytes
 * can declare hundreds of millions of points. `maxDecodedBytes` is the most memory the decode may
 * allocate on top of the file itself; every stream and array size is computed in `Long` and checked
 * against it *before* the allocation, and a file over budget is refused with a
 * [SplatParseException] instead of exhausting the heap.
 */
internal object SpzParser {

    fun parse(bytes: ByteArray, maxDecodedBytes: Long = DEFAULT_MAX_DECODED_BYTES): SplatCloud {
        if (bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0x1F && (bytes[1].toInt() and 0xFF) == 0x8B) {
            // Inflating may hold two copies of the payload while its buffer grows, so the payload
            // gets half the budget. The trailer's declared size is checked before inflating.
            val inflateLimit = (maxDecodedBytes / 2).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            return parseLegacy(Inflate.gunzip(bytes, maxOutput = inflateLimit), maxDecodedBytes)
        }
        if (bytes.size >= 4 && readLe32(bytes, 0) == NGSP_MAGIC) {
            return parseNgsp(bytes, maxDecodedBytes)
        }
        splatError("not a valid SPZ file (expected gzip magic 0x1F8B or NGSP)")
    }

    /** Refuses a decode that needs more than the caller's budget, before it allocates. */
    private fun checkBudget(numPoints: Int, neededBytes: Long, maxDecodedBytes: Long) {
        if (neededBytes > maxDecodedBytes) {
            splatError(
                "SPZ: decoding $numPoints points needs $neededBytes bytes, over the memory budget " +
                    "of $maxDecodedBytes bytes"
            )
        }
    }

    private fun parseLegacy(d: ByteArray, maxDecodedBytes: Long): SplatCloud {
        if (d.size < HEADER_SIZE) splatError("SPZ: header truncated (${d.size} bytes)")
        if (readLe32(d, 0) != NGSP_MAGIC) splatError("SPZ: bad magic in decompressed stream")

        val version = readLe32(d, 4)
        val numPoints = readLe32(d, 8)
        val shDegree = d[12].toInt() and 0xFF
        val fractionalBits = d[13].toInt() and 0xFF

        if (numPoints <= 0) splatError("SPZ: invalid point count $numPoints")
        when {
            version == 1 -> splatError("SPZ: version 1 (float16) is not supported")
            version < 2 || version > 3 ->
                splatError("SPZ: unsupported gzip-container version $version (supported: 2, 3)")
        }
        if (shDegree > MAX_SH_DEGREE) splatError("SPZ: unsupported SH degree $shDegree")

        val smallestThree = version >= 3
        val shDim = dimForDegree(shDegree)
        val rotStride = if (smallestThree) 4 else 3

        // Structure-of-arrays offsets, in serialization order. Long arithmetic:
        // a lying header (numPoints ~2^31/9) must trip THIS check, not wrap Int
        // and sneak past it (same defense PLY's `needed` uses).
        var offset = HEADER_SIZE.toLong()
        val positionsOffset = offset.toInt(); offset += numPoints.toLong() * 9
        val alphasOffset = offset.toInt(); offset += numPoints.toLong()
        val colorsOffset = offset.toInt(); offset += numPoints.toLong() * 3
        val scalesOffset = offset.toInt(); offset += numPoints.toLong() * 3
        val rotationsOffset = offset.toInt(); offset += numPoints.toLong() * rotStride
        offset += numPoints.toLong() * shDim * 3 // sh (ignored, but must be present)
        if (offset > d.size) {
            splatError("SPZ: data truncated (need $offset bytes, have ${d.size})")
        }
        // The inflated payload stays alive while the decoded arrays are filled.
        checkBudget(numPoints, d.size + numPoints.toLong() * DECODED_BYTES_PER_POINT, maxDecodedBytes)
        return decodeAttributes(
            numPoints, fractionalBits, smallestThree,
            d, positionsOffset, d, alphasOffset, d, colorsOffset, d, scalesOffset, d, rotationsOffset,
        )
    }

    /** Version 4: plaintext header + TOC, one ZSTD frame per attribute array. */
    private fun parseNgsp(b: ByteArray, maxDecodedBytes: Long): SplatCloud {
        if (b.size < NGSP_HEADER_SIZE) splatError("SPZ v4: header truncated (${b.size} bytes)")
        val version = readLe32(b, 4)
        val numPoints = readLe32(b, 8)
        val shDegree = b[12].toInt() and 0xFF
        val fractionalBits = b[13].toInt() and 0xFF
        val numStreams = b[15].toInt() and 0xFF
        val tocOffset = readLe32(b, 16)

        if (version != 4) splatError("SPZ: unsupported NGSP-container version $version (supported: 4)")
        if (numPoints <= 0) splatError("SPZ: invalid point count $numPoints")
        if (shDegree > MAX_SH_DEGREE) splatError("SPZ: unsupported SH degree $shDegree")
        // Every stream holds at least one byte per point, so the point count is bounded by the
        // file size before anything is allocated (a lying header must not trigger a huge buffer).
        if (numPoints.toLong() > b.size.toLong() * MAX_ZSTD_RATIO) {
            splatError("SPZ v4: point count $numPoints is implausible for a ${b.size}-byte file")
        }
        if (numPoints.toLong() * 9 > Int.MAX_VALUE) splatError("SPZ v4: point count $numPoints is too large")
        // The ratio above still lets a few kilobytes announce hundreds of millions of points:
        // the budget is what keeps the decode within the heap.
        checkBudget(numPoints, numPoints.toLong() * NGSP_BYTES_PER_POINT, maxDecodedBytes)
        val shDim = dimForDegree(shDegree)
        // Uncompressed size of each attribute array, in serialization order; empty arrays (SH at
        // degree 0) have no stream.
        val sizes = longArrayOf(
            numPoints.toLong() * 9, numPoints.toLong(), numPoints.toLong() * 3,
            numPoints.toLong() * 3, numPoints.toLong() * 4, numPoints.toLong() * shDim * 3,
        )
        val expectedStreams = sizes.count { it > 0 }
        if (numStreams != expectedStreams) {
            splatError("SPZ v4: $numStreams streams, expected $expectedStreams for SH degree $shDegree")
        }
        if (tocOffset < NGSP_HEADER_SIZE || tocOffset.toLong() + numStreams * 16L > b.size) {
            splatError("SPZ v4: table of contents out of bounds (offset $tocOffset)")
        }

        var streamStart = tocOffset.toLong() + numStreams * 16L
        val arrays = arrayOfNulls<ByteArray>(5)
        for (i in 0 until numStreams) {
            val compressed = readLe64(b, tocOffset + i * 16)
            val uncompressed = readLe64(b, tocOffset + i * 16 + 8)
            if (compressed < 0 || streamStart + compressed > b.size) {
                splatError("SPZ v4: stream $i overruns the file")
            }
            if (uncompressed != sizes[i]) {
                splatError("SPZ v4: stream $i holds $uncompressed bytes, expected ${sizes[i]}")
            }
            // SH (stream 5) is not rendered: skip it without decompressing.
            if (i < 5) {
                arrays[i] = Zstd.decompress(b, streamStart.toInt(), compressed.toInt(), uncompressed.toInt())
            }
            streamStart += compressed
        }
        return decodeAttributes(
            numPoints, fractionalBits, smallestThree = true,
            arrays[0]!!, 0, arrays[1]!!, 0, arrays[2]!!, 0, arrays[3]!!, 0, arrays[4]!!, 0,
        )
    }

    /** Decodes the five rendered attribute arrays, wherever each one lives. */
    private fun decodeAttributes(
        numPoints: Int,
        fractionalBits: Int,
        smallestThree: Boolean,
        positionsData: ByteArray, positionsOffset: Int,
        alphasData: ByteArray, alphasOffset: Int,
        colorsData: ByteArray, colorsOffset: Int,
        scalesData: ByteArray, scalesOffset: Int,
        rotationsData: ByteArray, rotationsOffset: Int,
    ): SplatCloud {
        val positions = FloatArray(numPoints * 3)
        val scales = FloatArray(numPoints * 3)
        val rotations = FloatArray(numPoints * 4)
        val colors = FloatArray(numPoints * 3)
        val opacities = FloatArray(numPoints)

        val positionScale = 1f / (1 shl fractionalBits)
        for (i in 0 until numPoints) {
            decodePosition(positionsData, positionsOffset + i * 9, positions, i * 3, positionScale)
            decodeScale(scalesData, scalesOffset + i * 3, scales, i * 3)
            decodeColor(colorsData, colorsOffset + i * 3, colors, i * 3)
            opacities[i] = (alphasData[alphasOffset + i].toInt() and 0xFF) / 255f
            if (smallestThree) {
                decodeQuaternionSmallestThree(rotationsData, rotationsOffset + i * 4, rotations, i * 4)
            } else {
                decodeQuaternionFirstThree(rotationsData, rotationsOffset + i * 3, rotations, i * 4)
            }
            SplatMath.normalizeQuaternion(rotations, i * 4)
        }
        return SplatCloud(numPoints, positions, scales, rotations, colors, opacities)
    }

    /** 24-bit little-endian signed fixed point → float, scaled by `1 / 2^fractionalBits`. */
    private fun decodePosition(d: ByteArray, src: Int, out: FloatArray, dst: Int, scale: Float) {
        for (axis in 0 until 3) {
            val b = src + axis * 3
            var fixed = (d[b].toInt() and 0xFF) or
                ((d[b + 1].toInt() and 0xFF) shl 8) or
                ((d[b + 2].toInt() and 0xFF) shl 16)
            if (fixed and 0x800000 != 0) fixed = fixed or 0xFF000000.toInt() // sign-extend bit 23
            out[dst + axis] = fixed.toFloat() * scale
        }
    }

    /** uint8 log-encoded scale → linear scale: `exp(byte / 16 - 10)`. */
    private fun decodeScale(d: ByteArray, src: Int, out: FloatArray, dst: Int) {
        for (axis in 0 until 3) {
            val logScale = (d[src + axis].toInt() and 0xFF) / 16f - 10f
            out[dst + axis] = exp(logScale)
        }
    }

    /** uint8 → SH DC coefficient `(b/255 - 0.5) / colorScale`, then to linear RGB clamped `[0,1]`. */
    private fun decodeColor(d: ByteArray, src: Int, out: FloatArray, dst: Int) {
        for (channel in 0 until 3) {
            val dc = ((d[src + channel].toInt() and 0xFF) / 255f - 0.5f) / COLOR_SCALE
            out[dst + channel] = SplatMath.dcToLinearColor(dc)
        }
    }

    /** Version 2: store `x, y, z` in 8-bit fixed point; reconstruct `w >= 0` from unit length. */
    private fun decodeQuaternionFirstThree(d: ByteArray, src: Int, out: FloatArray, dst: Int) {
        val x = (d[src].toInt() and 0xFF) / 127.5f - 1f
        val y = (d[src + 1].toInt() and 0xFF) / 127.5f - 1f
        val z = (d[src + 2].toInt() and 0xFF) / 127.5f - 1f
        out[dst] = x
        out[dst + 1] = y
        out[dst + 2] = z
        out[dst + 3] = sqrt(max(0f, 1f - (x * x + y * y + z * z)))
    }

    /** Version 3+: 2-bit largest-component index + three 10-bit signed magnitudes scaled by 1/sqrt(2). */
    private fun decodeQuaternionSmallestThree(d: ByteArray, src: Int, out: FloatArray, dst: Int) {
        var comp = (d[src].toInt() and 0xFF) or
            ((d[src + 1].toInt() and 0xFF) shl 8) or
            ((d[src + 2].toInt() and 0xFF) shl 16) or
            ((d[src + 3].toInt() and 0xFF) shl 24)
        val largest = (comp ushr 30) and 0x3
        var sumSquares = 0f
        for (i in 3 downTo 0) {
            if (i != largest) {
                val magnitude = comp and MASK_9_BIT
                val negative = (comp ushr 9) and 0x1
                comp = comp ushr 10
                var value = SQRT_1_2 * magnitude.toFloat() / MASK_9_BIT.toFloat()
                if (negative == 1) value = -value
                out[dst + i] = value
                sumSquares += value * value
            }
        }
        out[dst + largest] = sqrt(max(0f, 1f - sumSquares))
    }

    /** Number of SH coefficients (per channel) for a given degree, per the SPZ reference. */
    private fun dimForDegree(degree: Int): Int = when (degree) {
        0 -> 0
        1 -> 3
        2 -> 8
        3 -> 15
        4 -> 24
        else -> splatError("SPZ: unsupported SH degree $degree")
    }

    private const val NGSP_MAGIC = 0x5053474E // "NGSP" little-endian
    private const val HEADER_SIZE = 16
    private const val NGSP_HEADER_SIZE = 32

    /**
     * Default memory budget of a decode, for callers that do not know their heap: 1 GiB, about
     * 12 million version-4 splats. Android passes a budget derived from its own heap limit.
     */
    const val DEFAULT_MAX_DECODED_BYTES = 1L shl 30

    /** The decoded [SplatCloud]: 14 floats per point (position 3, scale 3, rotation 4, colour 3, opacity 1). */
    private const val DECODED_BYTES_PER_POINT = 14 * 4

    /**
     * Peak cost of a version-4 point: the five rendered streams once decompressed (9 + 1 + 3 + 3
     * + 4 bytes, alive until the arrays are filled), the largest of them a second time while its
     * buffer grows (9), and the decoded arrays.
     */
    private const val NGSP_BYTES_PER_POINT = 20 + 9 + DECODED_BYTES_PER_POINT

    /** ZSTD's best case is ~1:32 000 (RLE blocks); it bounds numPoints against the file size. */
    private const val MAX_ZSTD_RATIO = 32_768L
    private const val MAX_SH_DEGREE = 4
    private const val COLOR_SCALE = 0.15f
    private const val SQRT_1_2 = 0.70710678f
    private const val MASK_9_BIT = (1 shl 9) - 1
}
