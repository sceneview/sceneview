package io.github.sceneview.collision

import kotlin.math.abs
import kotlin.test.assertTrue

internal fun assertClose(expected: Float, actual: Float, epsilon: Float = 0.001f) {
    assertTrue(abs(expected - actual) < epsilon, "Expected $expected but got $actual")
}
