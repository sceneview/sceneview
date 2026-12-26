package io.github.sceneview.core.splat

import io.github.sceneview.core.model.modelExtension

/**
 * Thrown when a splat file cannot be parsed: bad magic, unsupported variant, or truncated/corrupt
 * data. Parsers translate low-level failures (e.g. out-of-bounds reads on a truncated buffer) into
 * this exception, so callers never have to catch [IndexOutOfBoundsException] or similar.
 */
class SplatParseException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Raise a [SplatParseException]; returns `Nothing`, so it can end an elvis chain. */
internal fun splatError(message: String, cause: Throwable? = null): Nothing =
    throw SplatParseException(message, cause)

/**
 * Portable parsers for 3D Gaussian Splatting files, shared across all SceneView renderer backends.
 *
 * Three formats are supported:
 * - **PLY** — the INRIA 3DGS reference output (`binary_little_endian`), the universal trainer format.
 * - **SPZ** — Niantic's compressed interchange format (~10× smaller than PLY): the gzip container
 *   (versions 2 and 3) and the ZSTD "NGSP" container (version 4).
 * - **SPLAT** — headerless, little-endian records of 32 bytes each. Pass the file name to [parse]
 *   or call [fromSplat] directly.
 *
 * All entry points return a fully-decoded [SplatCloud] with activations already applied; see that
 * class for the exact per-attribute semantics.
 */
object SplatParser {
    // Default for SPLAT and SPZ when the caller does not know the heap limit.
    private const val DEFAULT_MAX_DECODED_BYTES = 1L shl 30

    /**
     * Parse an INRIA-style 3D Gaussian Splatting **PLY** file.
     *
     * Only `format binary_little_endian 1.0` is supported; the ASCII and big-endian variants are
     * rejected with a [SplatParseException]. Property offsets are read from the header, so property
     * reordering and extra properties (normals, higher-order `f_rest_*` SH bands) are tolerated.
     *
     * @throws SplatParseException on a malformed header, a missing required property, or truncation.
     */
    fun fromPly(bytes: ByteArray): SplatCloud = wrap("PLY") { PlyParser.parse(bytes) }

    /**
     * Parse a headerless `.splat` capture. Each record holds float32 xyz and linear scales,
     * unsigned RGBA and a byte-encoded wxyz quaternion. Axes match [fromPly].
     *
     * The default limit on the decoded arrays is 1 GiB. Use the overload with an explicit
     * budget on a constrained device.
     *
     * @throws SplatParseException for empty, incomplete, invalid or over-budget data.
     */
    fun fromSplat(bytes: ByteArray): SplatCloud = fromSplat(bytes, DEFAULT_MAX_DECODED_BYTES)

    /** [fromSplat] with a limit on the decoded arrays (56 bytes per point, excluding [bytes]). */
    fun fromSplat(bytes: ByteArray, maxDecodedBytes: Long): SplatCloud =
        wrap("SPLAT") { RawSplatParser.parse(bytes, maxDecodedBytes) }

    /**
     * Parse a Niantic **SPZ** file. Supports the gzip container — version 2 (`first-three`
     * quaternion encoding) and version 3 (`smallest-three`) — and the version-4 NGSP container
     * (per-attribute ZSTD streams, the reference library's current default). The never-released
     * version-1 float16 layout is rejected with a clear [SplatParseException].
     *
     * @throws SplatParseException on a non-SPZ input, an unsupported version, or truncation.
     */
    fun fromSpz(bytes: ByteArray): SplatCloud = fromSpz(bytes, DEFAULT_MAX_DECODED_BYTES)

    /**
     * [fromSpz] with an explicit memory budget. SPZ is compressed, so a small file can declare a
     * huge cloud: a file whose decode would allocate more than [maxDecodedBytes] (decompressed
     * streams plus the decoded arrays, on top of [bytes] itself) is refused with a
     * [SplatParseException] *before* the allocation, instead of exhausting the heap. The
     * one-argument overload uses 1 GiB; pass a budget sized to your heap on constrained targets.
     *
     * @throws SplatParseException as [fromSpz], and when the decode would exceed [maxDecodedBytes].
     */
    fun fromSpz(bytes: ByteArray, maxDecodedBytes: Long): SplatCloud =
        wrap("SPZ") { SpzParser.parse(bytes, maxDecodedBytes) }

    /**
     * Parse a splat file of unknown type, sniffing the format from its leading bytes:
     * - `"ply\n"` / `"ply\r\n"` → [fromPly]
     * - gzip magic `0x1F 0x8B` → [fromSpz]
     * - NGSP magic `"NGSP"` (SPZ version 4) → [fromSpz]
     *
     * @throws SplatParseException if the format is not recognized, or parsing fails.
     */
    fun parse(bytes: ByteArray): SplatCloud = parse(bytes, DEFAULT_MAX_DECODED_BYTES)

    /**
     * [parse] with an explicit memory budget for the compressed SPZ formats: see the two-argument
     * [fromSpz]. PLY is not compressed, so its decode is proportional to the size of [bytes] and
     * the budget does not apply to it.
     *
     * @throws SplatParseException as [parse], and when an SPZ decode would exceed [maxDecodedBytes].
     */
    fun parse(bytes: ByteArray, maxDecodedBytes: Long): SplatCloud =
        parse(bytes, fileName = null, maxDecodedBytes = maxDecodedBytes)

    /**
     * Detect PLY and SPZ by content. Only try headerless SPLAT if [fileName] ends in `.splat`
     * (case insensitive). Pass a decoded name, an absolute URL or the path of a relative URL.
     * An absolute URL's query and fragment are ignored. Length alone is ambiguous.
     */
    fun parse(bytes: ByteArray, fileName: String?): SplatCloud =
        parse(bytes, fileName, DEFAULT_MAX_DECODED_BYTES)

    /** [parse] with a file name and a decode budget for SPZ and SPLAT. */
    fun parse(bytes: ByteArray, fileName: String?, maxDecodedBytes: Long): SplatCloud = when {
        bytes.hasPrefix("ply\n") || bytes.hasPrefix("ply\r") -> fromPly(bytes)
        bytes.hasPrefix(NGSP_MAGIC) -> fromSpz(bytes, maxDecodedBytes)
        // The low two bytes of a float can also be 1f 8b. Check inside gzip before overriding .splat.
        modelExtension(fileName) == "splat" && !bytes.isGzipSpz() -> fromSplat(bytes, maxDecodedBytes)
        bytes.hasPrefix(GZIP_MAGIC) -> fromSpz(bytes, maxDecodedBytes)
        else -> splatError(
            "Unrecognized splat format: expected PLY or SPZ data, or a .splat file name for headerless records"
        )
    }

    /** Run [block], normalizing any non-[SplatParseException] failure into a [SplatParseException]. */
    private inline fun wrap(kind: String, block: () -> SplatCloud): SplatCloud =
        try {
            block()
        } catch (e: SplatParseException) {
            throw e
        } catch (e: Exception) {
            splatError("$kind parse failed: ${e::class.simpleName}", e)
        }
}
