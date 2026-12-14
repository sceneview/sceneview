package io.github.sceneview.demo.ar

import io.github.sceneview.ar.replay.ARReplayMetrics
import io.github.sceneview.ar.replay.ScreenRect
import kotlin.math.ceil
import kotlin.math.sqrt

/** Pixel evidence that the scene has a camera background. Uses no Android APIs. */
internal object ReplayBackgroundTexture {
    // Run 48913110279's startup cover and black capture score 0.000 and ~0.001.
    // The depth visualization starts at ~0.014 with its color overlay. Cropped frames of
    // the bundled room clip are above 0.03.
    const val MIN_LUMA_STD_DEV = 0.01f
    private const val GRID_SIZE = 3
    private const val STRIDE = 2
    private const val MODEL_MARGIN_PX = 2
    private val region = ScreenRect(0.05f, 0.21f, 0.95f, 0.69f)

    fun passes(standardDeviation: Float?): Boolean =
        standardDeviation != null && standardDeviation >= MIN_LUMA_STD_DEV

    /**
     * Median of the per-tile luma standard deviations in the middle of the scene, clear of the
     * top and bottom bars. A median keeps a few textured controls from passing a blank screen.
     * Tiles with fewer than a quarter of their samples outside the model bounds are dropped.
     */
    fun measure(pixels: IntArray, width: Int, height: Int, model: ScreenRect?): Float? {
        require(width > 0 && height > 0 && pixels.size / width >= height) { "pixels too small" }
        val modelLeft = model?.let { (it.left * width).toInt() - MODEL_MARGIN_PX } ?: 0
        val modelTop = model?.let { (it.top * height).toInt() - MODEL_MARGIN_PX } ?: 0
        val modelRight = model?.let { ceil(it.right * width).toInt() + MODEL_MARGIN_PX } ?: 0
        val modelBottom = model?.let { ceil(it.bottom * height).toInt() + MODEL_MARGIN_PX } ?: 0
        val deviations = ArrayList<Float>(GRID_SIZE * GRID_SIZE)
        for (row in 0 until GRID_SIZE) {
            val top = ((region.top + region.height * row / GRID_SIZE) * height).toInt()
            val bottom = ((region.top + region.height * (row + 1) / GRID_SIZE) * height).toInt()
            for (column in 0 until GRID_SIZE) {
                val left = ((region.left + region.width * column / GRID_SIZE) * width).toInt()
                val right = ((region.left + region.width * (column + 1) / GRID_SIZE) * width).toInt()
                var samples = 0
                var backgroundSamples = 0
                var sum = 0.0
                var sumSquared = 0.0
                for (y in top until bottom step STRIDE) {
                    for (x in left until right step STRIDE) {
                        samples++
                        if (y in modelTop until modelBottom && x in modelLeft until modelRight) continue
                        val luma = ARReplayMetrics.luma(pixels[y * width + x]).toDouble()
                        backgroundSamples++
                        sum += luma
                        sumSquared += luma * luma
                    }
                }
                if (backgroundSamples >= 2 && backgroundSamples * 4 >= samples) {
                    val mean = sum / backgroundSamples
                    val variance = sumSquared / backgroundSamples - mean * mean
                    deviations += sqrt(variance.coerceAtLeast(0.0)).toFloat()
                }
            }
        }
        if (deviations.isEmpty()) return null
        deviations.sort()
        return deviations[(deviations.size - 1) / 2]
    }
}
