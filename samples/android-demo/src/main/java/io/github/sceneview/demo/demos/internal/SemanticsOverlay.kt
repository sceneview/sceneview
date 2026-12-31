package io.github.sceneview.demo.demos.internal

import java.nio.ByteBuffer

/**
 * Pure helpers of the Scene Semantics demo, testable without ARCore: its `Image` cannot be mocked
 * on the JVM, a plain [ByteBuffer] can.
 *
 * [com.google.ar.core.Frame.acquireSemanticImage] returns an `R8` image, one byte a pixel: the
 * ordinal (`0..11`) of a [com.google.ar.core.SemanticLabel]. [labelBufferToArgb] colours it with
 * [PALETTE_ARGB], turned upright, for a Compose `Image` drawn **above** the `ARSceneView`, as
 * [DepthVisualization] does — not for a quad in the scene: `ARCameraStream` draws its flat material
 * last and skips only the pixels already in the depth buffer, and an overlay whose `UNLABELED`
 * pixels are see-through cannot write depth, so the camera image would paint over it.
 */
internal object SemanticsOverlay {

    /** Number of ARCore Scene Semantics outdoor classes (`SemanticLabel` enum size). */
    const val LABEL_COUNT: Int = 12

    /**
     * Ordinal of the `UNLABELED` class — rendered fully transparent by the overlay. ARCore
     * numbers it **first** (`SemanticLabel.UNLABELED.ordinal == 0`), ahead of the 11 real classes.
     */
    const val UNLABELED_ORDINAL: Int = 0

    /**
     * Colour of each class, `0xFFRRGGBB`, indexed by the byte ARCore writes: the `SemanticLabel`
     * ordinal, `UNLABELED` first. `SemanticsOverlayTest` pins the order to ARCore's live enum.
     *
     * Mirrors `SEMANTIC_PALETTE` in `sceneview/src/main/materials/semantics_overlay.mat`: keep the
     * two in sync.
     */
    val PALETTE_ARGB: IntArray = intArrayOf(
        0xFF000000.toInt(), // UNLABELED  — black, never drawn (transparent)
        0xFF66B0F5.toInt(), // SKY        — light blue
        0xFFD95F57.toInt(), // BUILDING   — terracotta
        0xFF4CB050.toInt(), // TREE       — green
        0xFF757575.toInt(), // ROAD       — grey
        0xFFBDBD8C.toInt(), // SIDEWALK   — khaki
        0xFFCC9E6B.toInt(), // TERRAIN    — tan
        0xFF9E75BD.toInt(), // STRUCTURE  — purple
        0xFFFFC207.toInt(), // OBJECT     — amber
        0xFF2196F2.toInt(), // VEHICLE    — strong blue
        0xFFF5428C.toInt(), // PERSON     — pink
        0xFF00BDD4.toInt()  // WATER      — cyan
    )

    /** Human-readable label names indexed by ordinal — matches `SemanticLabel.values()`. */
    val LABEL_NAMES: Array<String> = arrayOf(
        "Unlabeled", "Sky", "Building", "Tree", "Road", "Sidewalk", "Terrain",
        "Structure", "Object", "Vehicle", "Person", "Water"
    )

    /** Sentinel written for [UNLABELED_ORDINAL] pixels — fully transparent. */
    private const val ARGB_TRANSPARENT: Int = 0x00000000

    /**
     * See [DepthVisualization.displayRotationToDegrees]: ARCore hands the semantic image out in the
     * same landscape sensor frame as depth. [surfaceRotation] is a `Surface.ROTATION_*` ordinal, not
     * degrees.
     */
    fun displayRotationToDegrees(surfaceRotation: Int): Int =
        DepthVisualization.displayRotationToDegrees(surfaceRotation)

    /** Width of a `width` × `height` image after [rotationDegrees] of clockwise rotation. */
    fun rotatedWidth(width: Int, height: Int, rotationDegrees: Int): Int =
        DepthVisualization.rotatedWidth(width, height, rotationDegrees)

    /** Height of a `width` × `height` image after [rotationDegrees] of clockwise rotation. */
    fun rotatedHeight(width: Int, height: Int, rotationDegrees: Int): Int =
        DepthVisualization.rotatedHeight(width, height, rotationDegrees)

    /**
     * Colours ARCore's row-strided `R8` label image into packed `ARGB_8888` pixels for
     * `Bitmap.setPixels`, turned [rotationDegrees] clockwise ([displayRotationToDegrees]) as they
     * are written. [UNLABELED_ORDINAL] and any byte past the last class come out transparent.
     *
     * @param labelBytes direct buffer, not consumed.
     * @param rowStrideBytes bytes between consecutive rows (`>= width`).
     * @param rotationDegrees a multiple of 90.
     * @return [rotatedWidth] × [rotatedHeight] pixels: the source's sides swapped on a quarter turn,
     *   and so must the caller's bitmap be.
     */
    fun labelBufferToArgb(
        labelBytes: ByteBuffer,
        width: Int,
        height: Int,
        rowStrideBytes: Int,
        rotationDegrees: Int = 0,
    ): IntArray {
        require(width > 0 && height > 0) {
            "semantic image must be non-empty (got $width x $height)"
        }
        require(rowStrideBytes >= width) {
            "rowStrideBytes ($rowStrideBytes) must be >= width ($width)"
        }
        val rotation = normalizeRotation(rotationDegrees)
        val outWidth = rotatedWidth(width, height, rotation)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val rowStart = y * rowStrideBytes
            for (x in 0 until width) {
                val ordinal = labelBytes.get(rowStart + x).toInt() and 0xFF
                val argb = if (ordinal == UNLABELED_ORDINAL || ordinal >= LABEL_COUNT) {
                    ARGB_TRANSPARENT
                } else {
                    PALETTE_ARGB[ordinal]
                }
                // Where this sample lands once the image is turned clockwise — mirrors
                // DepthVisualization.depthBufferToArgb's indexing exactly.
                val outIndex = when (rotation) {
                    90 -> (x * outWidth) + (height - 1 - y)
                    180 -> ((height - 1 - y) * outWidth) + (width - 1 - x)
                    270 -> ((width - 1 - x) * outWidth) + y
                    else -> (y * outWidth) + x
                }
                out[outIndex] = argb
            }
        }
        return out
    }

    /**
     * Fold an arbitrary degree value into the `{0, 90, 180, 270}` quarter-turn set, rejecting
     * anything that is not a multiple of 90 — this pipeline rotates by whole quarter turns only
     * (it re-indexes pixels, it does not resample).
     */
    private fun normalizeRotation(rotationDegrees: Int): Int {
        require(rotationDegrees % 90 == 0) {
            "rotationDegrees ($rotationDegrees) must be a multiple of 90"
        }
        return ((rotationDegrees % 360) + 360) % 360
    }

    /** Clamp a UI slider value to the `[0, 1]` Compose / shader-opacity contract. */
    fun clampUnit(value: Float): Float = value.coerceIn(0f, 1f)

    /**
     * Default fraction above which an [UNLABELED_ORDINAL]-dominant frame counts as "the scene
     * has nothing classified", not just ordinary edge noise.
     */
    const val DEFAULT_UNCLASSIFIED_THRESHOLD: Float = 0.9f

    /**
     * `true` when the frame's most common label ([topOrdinal]) is [UNLABELED_ORDINAL] and covers
     * [threshold] of it or more ([topFraction], in `[0, 1]`): nothing was classified. The model has
     * no indoor training data, so indoors the overlay is wholly transparent and the screen must say
     * why, or it looks broken.
     */
    fun isOutdoorSceneUnclassified(
        topOrdinal: Int,
        topFraction: Float,
        threshold: Float = DEFAULT_UNCLASSIFIED_THRESHOLD,
    ): Boolean = topOrdinal == UNLABELED_ORDINAL && topFraction >= threshold
}
