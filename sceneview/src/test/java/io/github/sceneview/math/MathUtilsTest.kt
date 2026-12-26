package io.github.sceneview.math

import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.normalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sceneview-core math helpers that core's own `MathTest` does not cover. */
class MathUtilsTest {

    @Test
    fun `almostEquals tells different values and opposite signs apart`() {
        assertTrue((-1f) almostEquals (-1f))
        assertFalse(1f almostEquals 2f)
        assertFalse((-1f) almostEquals 1f)
    }

    @Test
    fun `colorOf without arguments is opaque black`() {
        assertEquals(Color(0f, 0f, 0f, 1f), colorOf())
    }

    @Test
    fun `toColor reads the alpha when there is one, and is opaque otherwise`() {
        assertEquals(Color(1f, 0.5f, 0.25f, 0.75f), floatArrayOf(1f, 0.5f, 0.25f, 0.75f).toColor())
        assertEquals(Color(0.2f, 0.4f, 0.6f, 1f), floatArrayOf(0.2f, 0.4f, 0.6f).toColor())
    }

    @Test
    fun `getCenter is the mean of the positions`() {
        val square = listOf(Position(0f, 0f, 1f), Position(4f, 0f, 1f), Position(4f, 6f, 1f), Position(0f, 6f, 1f))
        assertEquals(Position(2f, 3f, 1f), square.getCenter())
        assertEquals(Position(5f, 10f, 15f), listOf(Position(5f, 10f, 15f)).getCenter())
        assertEquals(Float2(2f, 3f), listOf(Float2(0f, 0f), Float2(4f, 6f)).getCenter())
    }

    @Test
    fun `a FloatArray converts to each vector type, component by component`() {
        assertEquals(Float4(1f, 2f, 3f, 4f), floatArrayOf(1f, 2f, 3f, 4f).toFloat4())
        assertEquals(Position(5f, 6f, 7f), floatArrayOf(5f, 6f, 7f).toPosition())
        assertEquals(Scale(2f, 3f, 4f), floatArrayOf(2f, 3f, 4f).toScale())
        assertEquals(Direction(1f, 2f, 3f), floatArrayOf(1f, 2f, 3f).toDirection())
    }

    @Test
    fun `normalToTangent turns +Z onto the normal, whatever its length (#3738)`() {
        for (normal in listOf(Float3(x = 1f), Float3(y = 1f), Float3(z = 1f), Float3(3f, 4f, 0f), Float3(-2f, 1f, 5f))) {
            val forward = normalToTangent(normal) * Float3(z = 1f)
            assertTrue("$normal -> $forward", forward.equals(normalize(normal), 1e-5f))
        }
    }
}
