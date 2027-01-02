package io.github.sceneview.demo.demos

import io.github.sceneview.math.Position
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** [packCentres] writes the balls' centres the way `DepthCollider.setBodiesRegion` reads them. */
class PackCentresTest {

    @Test
    fun `no ball is null, which clears the region`() {
        assertNull(packCentres(emptyList()))
    }

    @Test
    fun `every ball is in, in order (#1842)`() {
        val centres = listOf(Position(1f, 2f, 3f), Position(-0.05f, 0.5f, -0.3f))
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, -0.05f, 0.5f, -0.3f), packCentres(centres), 0f)
    }
}
