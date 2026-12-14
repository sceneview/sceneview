package io.github.sceneview.demo.demos.internal

import kotlin.math.roundToInt

internal const val MESHY_CAPTURE_ASPECT = 9f / 16f

internal data class MeshyCaptureBand(val top: Double, val bottom: Double) {
    companion object {
        fun parse(value: String?): MeshyCaptureBand? {
            val (top, bottom) = value?.split('-', limit = 2)?.takeIf { it.size == 2 } ?: return null
            val start = top.toDoubleOrNull() ?: return null
            val end = bottom.toDoubleOrNull() ?: return null
            return if (start >= 0.0 && end <= 1.0 && start < end) MeshyCaptureBand(start, end) else null
        }
    }
}

internal data class MeshyCaptureFrame(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right get() = left + width
    val bottom get() = top + height

    fun x(fraction: Float) = left + width * fraction
    fun y(fraction: Float) = top + height * fraction
    fun fractionX(pixel: Float) = (pixel - left) / width
    fun fractionY(pixel: Float) = (pixel - top) / height

    fun contains(pixelX: Float, pixelY: Float, margin: Float): Boolean =
        pixelX in x(margin)..x(1f - margin) && pixelY in y(margin)..y(1f - margin)
}

/** The bounds are screen pixels, with an exclusive right and bottom edge. */
internal fun meshyCaptureFrame(
    windowWidth: Int,
    windowHeight: Int,
    band: MeshyCaptureBand? = null,
): MeshyCaptureFrame {
    if (band != null) {
        val top = (windowHeight * band.top).toInt()
        val bottom = (windowHeight * band.bottom).toInt()
        val height = bottom - top
        val width = (height * MESHY_CAPTURE_ASPECT).roundToInt()
        if (height > 0 && width in 1..windowWidth) {
            return MeshyCaptureFrame((windowWidth - width) / 2, top, width, height)
        }
    }
    val height = minOf(windowHeight, (windowWidth / MESHY_CAPTURE_ASPECT).roundToInt())
    val width = minOf(windowWidth, (height * MESHY_CAPTURE_ASPECT).roundToInt())
    return MeshyCaptureFrame((windowWidth - width) / 2, (windowHeight - height) / 2, width, height)
}
