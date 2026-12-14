package io.github.sceneview.core.splat

/**
 * Thrown when a splat file cannot be parsed: bad magic, unsupported variant, or truncated/corrupt
 * data. Parsers translate low-level failures (e.g. out-of-bounds reads on a truncated buffer) into
 * this exception, so callers never have to catch [IndexOutOfBoundsException] or similar.
 */
class SplatParseException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Raise a [SplatParseException]. A single-throw helper (in the spirit of the stdlib `error()`) so the
 * parsers can reject malformed input from many guard clauses while keeping each function's literal
 * `throw` count within detekt's `ThrowsCount` budget, and so error construction stays in one place.
 */
internal fun splatError(message: String, cause: Throwable? = null): Nothing =
    throw SplatParseException(message, cause)

/**
 * Portable parsers for 3D Gaussian Splatting files, shared across all SceneView renderer backends.
 *
 * Two formats are supported in this P1 layer (see issue #2646):
 * - **PLY** — the INRIA 3DGS reference output (`binary_little_endian`), the universal trainer format.
 * - **SPZ** — Niantic's compressed interchange format (~10× smaller than PLY): the gzip container
 *   (versions 2 and 3) and the ZSTD "NGSP" container (version 4).
 *
 * All entry points return a fully-decoded [SplatCloud] with activations already applied; see that
 * class for the exact per-attribute semantics.
 */
object SplatParser {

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
     * Parse a Niantic **SPZ** file. Supports the gzip container — version 2 (`first-three`
     * quaternion encoding) and version 3 (`smallest-three`) — and the version-4 NGSP container
     * (per-attribute ZSTD streams, the reference library's current default). The never-released
     * version-1 float16 layout is rejected with a clear [SplatParseException].
     *
     * @throws SplatParseException on a non-SPZ input, an unsupported version, or truncation.
     */
    fun fromSpz(bytes: ByteArray): SplatCloud = fromSpz(bytes, SpzParser.DEFAULT_MAX_DECODED_BYTES)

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
    fun parse(bytes: ByteArray): SplatCloud = parse(bytes, SpzParser.DEFAULT_MAX_DECODED_BYTES)

    /**
     * [parse] with an explicit memory budget for the compressed SPZ formats: see the two-argument
     * [fromSpz]. PLY is not compressed, so its decode is proportional to the size of [bytes] and
     * the budget does not apply to it.
     *
     * @throws SplatParseException as [parse], and when an SPZ decode would exceed [maxDecodedBytes].
     */
    fun parse(bytes: ByteArray, maxDecodedBytes: Long): SplatCloud = when {
        looksLikePly(bytes) -> fromPly(bytes)
        looksLikeGzip(bytes) -> fromSpz(bytes, maxDecodedBytes)
        looksLikeNgsp(bytes) -> fromSpz(bytes, maxDecodedBytes)
        else -> splatError(
            "Unrecognized splat format: not PLY (\"ply\") and not SPZ (gzip magic 0x1F8B or \"NGSP\")"
        )
    }

    /** A PLY file starts with the ASCII token `ply` followed by a newline (`\n` or `\r\n`). */
    private fun looksLikePly(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0].toInt() == 'p'.code &&
            bytes[1].toInt() == 'l'.code &&
            bytes[2].toInt() == 'y'.code &&
            (bytes[3].toInt() == '\n'.code || bytes[3].toInt() == '\r'.code)

    /** A gzip stream (legacy SPZ container) starts with `0x1F 0x8B`. */
    private fun looksLikeGzip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && (bytes[0].toInt() and 0xFF) == 0x1F && (bytes[1].toInt() and 0xFF) == 0x8B

    /** An uncompressed NGSP (SPZ v4) file starts with the little-endian magic `"NGSP"` (0x5053474E). */
    private fun looksLikeNgsp(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0].toInt() == 'N'.code &&
            bytes[1].toInt() == 'G'.code &&
            bytes[2].toInt() == 'S'.code &&
            bytes[3].toInt() == 'P'.code

    /** Run [block], normalizing any non-[SplatParseException] failure into a [SplatParseException]. */
    private inline fun wrap(kind: String, block: () -> SplatCloud): SplatCloud =
        try {
            block()
        } catch (e: SplatParseException) {
            throw e
        } catch (e: Exception) {
            splatError("$kind parse failed: ${e.message}", e)
        }
}
