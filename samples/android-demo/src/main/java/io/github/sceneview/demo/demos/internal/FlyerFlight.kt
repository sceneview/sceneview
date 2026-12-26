package io.github.sceneview.demo.demos.internal

import kotlin.math.sin

/** Metres in the launch camera's frame. All four paths fit inside a portrait camera. */
internal data class FlyerPoint(val x: Float, val y: Float, val z: Float)

internal const val FLYER_COUNT = 4

internal fun flyerPoint(index: Int, seconds: Float): FlyerPoint {
    require(index in 0 until FLYER_COUNT)
    val phase = seconds * 0.65f + index * 1.7f
    return FlyerPoint(
        x = (if (index % 2 == 0) -0.12f else 0.12f) + sin(phase) * 0.025f,
        y = (if (index < 2) 0.25f else -0.02f) + sin(phase * 1.3f) * 0.035f,
        z = -1.15f + sin(phase * 0.7f) * 0.055f,
    )
}

/** 100 a flyer; catching them all adds 10 for each second under 30, and 100 less 10 a miss. */
internal fun flyerScore(caught: Int, misses: Int, seconds: Float): Int =
    caught * 100 + if (caught == FLYER_COUNT) {
        ((30f - seconds).coerceAtLeast(0f) * 10f).toInt() + (100 - misses * 10).coerceAtLeast(0)
    } else 0
