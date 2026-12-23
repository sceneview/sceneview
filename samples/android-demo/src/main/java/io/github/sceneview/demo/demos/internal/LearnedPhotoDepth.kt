package io.github.sceneview.demo.demos.internal

import io.github.sceneview.ar.depth.MonocularDepthEstimator
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * An upright photo laid whole in a network's input, bars either side: turned on its side to fill the
 * input, a portrait photo gives visibly worse depth.
 */
internal class Letterbox(photoW: Int, photoH: Int, val inputW: Int, val inputH: Int) {
    private val scale = min(inputW.toFloat() / photoW, inputH.toFloat() / photoH)
    val width = (photoW * scale).roundToInt().coerceIn(1, inputW)
    val height = (photoH * scale).roundToInt().coerceIn(1, inputH)
    val left = (inputW - width) / 2
    val top = (inputH - height) / 2

    /** [photo] averaged down into the input's `R, G, B` bytes, the bars the network's mean colour. */
    fun rgb(photo: BakePhoto): ByteArray {
        val out = ByteArray(inputW * inputH * CHANNELS) { BAR[it % CHANNELS] }
        for (y in 0 until height) {
            val y0 = y * photo.height / height
            val y1 = max(y0 + 1, (y + 1) * photo.height / height)
            for (x in 0 until width) {
                val x0 = x * photo.width / width
                val x1 = max(x0 + 1, (x + 1) * photo.width / width)
                var r = 0
                var g = 0
                var b = 0
                for (py in y0 until y1) {
                    for (px in x0 until x1) {
                        val c = photo.argb[py * photo.width + px]
                        r += c shr 16 and 0xFF
                        g += c shr 8 and 0xFF
                        b += c and 0xFF
                    }
                }
                val n = (y1 - y0) * (x1 - x0)
                val o = ((top + y) * inputW + left + x) * CHANNELS
                out[o] = (r / n).toByte()
                out[o + 1] = (g / n).toByte()
                out[o + 2] = (b / n).toByte()
            }
        }
        return out
    }

    /** The photo's part of the network's [map], [mapW] × [mapH] over the input, read at [w] × [h] cells. */
    fun cells(map: FloatArray, mapW: Int, mapH: Int, w: Int, h: Int): FloatArray = FloatArray(w * h) { i ->
        val u = (left + (i % w + HALF) * width / w) * mapW / inputW - HALF
        val v = (top + (i / w + HALF) * height / h) * mapH / inputH - HALF
        val x0 = u.toInt().coerceIn(0, mapW - 1)
        val y0 = v.toInt().coerceIn(0, mapH - 1)
        val x1 = min(x0 + 1, mapW - 1)
        val y1 = min(y0 + 1, mapH - 1)
        val fx = (u - x0).coerceIn(0f, 1f)
        val fy = (v - y0).coerceIn(0f, 1f)
        val above = map[y0 * mapW + x0] * (1 - fx) + map[y0 * mapW + x1] * fx
        val below = map[y1 * mapW + x0] * (1 - fx) + map[y1 * mapW + x1] * fx
        above * (1 - fy) + below * fy
    }

    private companion object {
        const val CHANNELS = 3
        const val HALF = 0.5f

        /** The mean the network's input is centred on: a bar is nothing to it. */
        val BAR = byteArrayOf(124, 116, 104)
    }
}

/** [PhotoDepth] by [estimator], warmed up; both used on one thread, as the estimator asks. */
internal class LearnedPhotoDepth(private val estimator: MonocularDepthEstimator) : PhotoDepth {
    private val map = FloatArray(estimator.outputWidth * estimator.outputHeight)

    override fun inverseDepth(photo: BakePhoto): FloatArray {
        val box = Letterbox(photo.width, photo.height, estimator.inputWidth, estimator.inputHeight)
        estimator.estimate(box.rgb(photo), map)
        return box.cells(map, estimator.outputWidth, estimator.outputHeight, LearnedFill.GRID_W, LearnedFill.GRID_H)
    }
}
