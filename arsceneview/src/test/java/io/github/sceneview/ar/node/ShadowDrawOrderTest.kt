package io.github.sceneview.ar.node

import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Overlapping shadow receivers darken a pixel once (#6001): the receiver in front draws first and
 * leaves its depth, the others fail the depth test. The order is all the geometry there is; the
 * test itself runs in Filament, so its settings are pinned from the source.
 */
class ShadowDrawOrderTest {
    private val up = Direction(y = 1f)
    private val down = Direction(y = -1f)

    private fun floor(height: Float, x: Float = 0f, z: Float = 0f) =
        shadowDrawOrder(up, Position(x, height, z))

    @Test
    fun `the higher of two readings of a floor draws first`() {
        // A phone held 1.4 m above the floor it tracks as planes 5 and 10 cm apart.
        assertTrue(floor(-1.35f) < floor(-1.40f))
        assertTrue(floor(-1.30f) < floor(-1.35f))
        assertTrue(floor(-1.398f) < floor(-1.40f))
    }

    @Test
    fun `where a plane lies on the floor does not change its order`() {
        assertEquals(floor(-1.4f), floor(-1.4f, x = 3f, z = -2f))
    }

    @Test
    fun `a table draws before the floor below it`() {
        assertTrue(floor(-0.7f) < floor(-1.4f))
    }

    @Test
    fun `the lower of two ceilings draws first`() {
        assertTrue(shadowDrawOrder(down, Position(y = 1.05f)) < shadowDrawOrder(down, Position(y = 1.10f)))
    }

    @Test
    fun `the wall that stands further into the room draws first`() {
        // Both face +Z, towards the room.
        val facingRoom = Direction(z = 1f)
        val wall = shadowDrawOrder(facingRoom, Position(x = 1f, y = 0.3f, z = -2.00f))
        val closerReading = shadowDrawOrder(facingRoom, Position(x = -1f, y = 1.2f, z = -1.95f))
        assertTrue(closerReading < wall)
    }

    @Test
    fun `half a millimeter is told apart`() {
        assertEquals(1, floor(-1.4f) - floor(-1.4f + SHADOW_ORDER_STEP_METERS))
    }

    @Test
    fun `every order fits the 15 bits Filament keeps`() {
        val heights = listOf(0f, -1.4f, 2.6f, 8.19f, -8.19f, 8.2f, -8.2f, 40f, -40f, 1e9f, -1e9f)
        for (height in heights) {
            assertTrue("height $height", floor(height) in 0 until SHADOW_ORDER_COUNT)
        }
        assertTrue(shadowDrawOrder(Direction(Float.NaN), Position(y = 1f)) in 0 until SHADOW_ORDER_COUNT)
    }

    @Test
    fun `floors keep their order 8 m above and below the origin`() {
        for (height in listOf(-8.1f, -4f, 0f, 4f, 8.1f)) {
            assertTrue("height $height", floor(height + 0.05f) < floor(height))
        }
    }

    // ── What Filament is asked to do ──────────────────────────────────────────────────────────

    private val source = File("src/main/java/io/github/sceneview/ar/node/ShadowReceiverPlaneNode.kt")
        .readText()
        .replace(Regex("""/\*[\s\S]*?\*/|//[^\n]*"""), "")
        .replace(Regex("""\s+"""), "")

    @Test
    fun `a receiver writes its depth and draws only strictly in front of it`() {
        assertTrue(source.contains("setDepthWrite(true)"))
        // G, not GE: the second receiver of one plane has the same depth and must fail.
        assertTrue(source.contains("setDepthFunc(CompareFunc.G)"))
    }

    @Test
    fun `receivers draw after default priority objects and in their own order`() {
        assertTrue(source.contains("priority(DRAW_PRIORITY)"))
        assertTrue(source.contains("privateconstvalDRAW_PRIORITY=7"))
        assertTrue(source.contains("globalBlendOrderEnabled(0,true)"))
    }

    @Test
    fun `the order follows the plane at construction and at every update`() {
        assertEquals(3, Regex("""applyDrawOrder\(\)""").findAll(source).count())
        assertTrue(source.contains("meshNode.setBlendOrderAt(0,order)"))
    }
}
