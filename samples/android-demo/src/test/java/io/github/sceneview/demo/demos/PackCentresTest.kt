package io.github.sceneview.demo.demos

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure-JVM tests for [packCentres] — the slot-skipping helper that translates the demo's
 * `Array<SphereNode?>` slot store into the flat `(x, y, z)*` payload expected by
 * `DepthCollider.setBodiesRegion`.
 *
 * Pins three properties that together close the #1842 regression:
 *  - empty / all-null slots return `null` so `setBodiesRegion` sees the "no bodies" sentinel
 *    rather than an empty array;
 *  - populated slots produce a flat `FloatArray` sized exactly `populated * 3` — no stale-ref
 *    bloat across recompositions (the array length cannot exceed the actual ball count);
 *  - the helper preserves position ordering across slot indices.
 */
class PackCentresTest {

    @Test
    fun `empty slot store returns null sentinel`() {
        val out = packCentres(slotCount = 0, slotAt = { error("not called") })
        assertNull(out)
    }

    @Test
    fun `all-null slots return null sentinel`() {
        val out = packCentres(slotCount = 5, slotAt = { null })
        assertNull(out)
    }

    @Test
    fun `populated slots flatten in order to a FloatArray sized populated × 3 (#1842)`() {
        // Two populated, four null — output length must be 2 × 3 = 6, NOT 6 × 3 = 18.
        val slots: Array<FloatArray?> = arrayOf(
            null,
            floatArrayOf(1f, 2f, 3f),
            null,
            null,
            floatArrayOf(4f, 5f, 6f),
            null,
        )
        val out = packCentres(slotCount = slots.size, slotAt = { slots[it] })
        assertNotNull(out)
        assertEquals(6, out!!.size)
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f), out, 0f)
    }

    @Test
    fun `a single populated slot returns a 3-float array`() {
        val out = packCentres(
            slotCount = 1,
            slotAt = { i -> if (i == 0) floatArrayOf(-0.05f, 0.5f, -0.3f) else null },
        )
        assertNotNull(out)
        assertEquals(3, out!!.size)
        assertArrayEquals(floatArrayOf(-0.05f, 0.5f, -0.3f), out, 0f)
    }
}
