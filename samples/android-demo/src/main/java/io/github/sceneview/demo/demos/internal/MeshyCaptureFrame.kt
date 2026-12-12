package io.github.sceneview.demo.demos.internal

import kotlin.math.ceil
import kotlin.math.floor

internal data class MeshyCaptureFrame(val width: Int, val safeTop: Int, val safeBottom: Int)

/** Fits a centred 9:16 frame in the window and rounds its caption bounds inward. */
internal fun meshyCaptureFrame(windowWidth: Int, windowHeight: Int): MeshyCaptureFrame {
    val width = minOf(windowWidth.toDouble(), windowHeight * (9.0 / 16.0))
    val height = width * (16.0 / 9.0)
    val top = (windowHeight - height) / 2.0
    return MeshyCaptureFrame(
        width = floor(width).toInt(),
        safeTop = ceil(top + height * 0.12).toInt(),
        safeBottom = floor(top + height * 0.82).toInt(),
    )
}
