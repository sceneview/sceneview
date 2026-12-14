package io.github.sceneview.demo

import androidx.compose.animation.core.VectorConverter
import io.github.sceneview.demo.theme.SceneViewTokens
import org.junit.Assert.assertEquals
import org.junit.Test

class CosmosNavigationMotionTest {
    @Test
    fun `Samples and Cosmos never have nonzero opacity together`() {
        val enter = cosmosEnterMotion(true).vectorize(Float.VectorConverter)
        val exit = cosmosExitMotion(true).vectorize(Float.VectorConverter)
        val zero = Float.VectorConverter.convertToVector(0f)
        val one = Float.VectorConverter.convertToVector(1f)
        val handover = SceneViewTokens.Motion.fadeThroughOutMillis
        for (millis in 0..handover + SceneViewTokens.Duration.shortMillis) {
            val nanos = millis * 1_000_000L
            val incoming = enter.getValueFromNanos(nanos, zero, one, zero).value
            val outgoing = exit.getValueFromNanos(nanos, one, zero, zero).value
            assertEquals("overlap at $millis ms", 0f, incoming * outgoing, 0.00001f)
        }
    }

    @Test
    fun `reduced motion changes screens immediately`() {
        assertEquals(0, cosmosEnterMotion(false).vectorize(Float.VectorConverter).let {
            val zero = Float.VectorConverter.convertToVector(0f)
            val one = Float.VectorConverter.convertToVector(1f)
            it.getDurationNanos(zero, one, zero).toInt()
        })
    }
}
