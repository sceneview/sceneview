package io.github.sceneview.demo.demos.internal

import io.github.sceneview.demo.demos.BUNDLED_VIEWER_MODELS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SurprisePoolTest {

    @Test fun `Surprise draws eleven offline subjects without the car`() {
        assertEquals(DemoSubjects.surprise.map { it.assetPath }, SURPRISE_POOL)
        assertTrue(SURPRISE_POOL.none { it.contains("car_concept") })
        assertTrue("every roll must resolve to a selectable model",
            BUNDLED_VIEWER_MODELS.map { it.assetPath }.containsAll(SURPRISE_POOL))
        assertEquals("no duplicates", 11, SURPRISE_POOL.toSet().size)
        val module = listOf(java.io.File("."), java.io.File("samples/android-demo"))
            .first { java.io.File(it, "src/main/assets/models").isDirectory }
        SURPRISE_POOL.forEach { path ->
            assertTrue("$path must open offline", java.io.File(module, "src/main/assets/$path").isFile)
        }
        val bag = SurpriseBag(SURPRISE_POOL, Random(7))
        repeat(3) {
            assertEquals(SURPRISE_POOL.toSet(), List(SURPRISE_POOL.size) { bag.next() }.toSet())
        }
    }

    @Test fun `a showcase roll changes the current model even after a manual selection`() {
        repeat(30) {
            for (current in SURPRISE_POOL) {
                val pick = SurpriseRolls.next(current)
                assertTrue(pick in SURPRISE_POOL)
                assertNotEquals(current, pick)
            }
        }
    }

    @Test fun `the bag shows every model once before any repeats`() {
        val bag = SurpriseBag((1..13).toList(), Random(7))
        repeat(4) {
            val pass = List(13) { bag.next()!! }
            assertEquals((1..13).toSet(), pass.toSet())
        }
    }

    @Test fun `two rolls in a row never show the same model`() {
        for (seed in 0 until 200) {
            val bag = SurpriseBag(listOf("a", "b", "c"), Random(seed))
            var previous: String? = null
            repeat(30) {
                val item = bag.next()
                assertNotEquals("seed $seed", previous, item)
                previous = item
            }
        }
    }

    @Test fun `peek announces the next roll`() {
        val bag = SurpriseBag((1..5).toList(), Random(3))
        repeat(12) {
            val announced = bag.peek()
            assertEquals(announced, bag.next())
        }
    }

    @Test fun `a retry takes a preferred entry from the pass when there is one`() {
        val bag = SurpriseBag((1..6).toList(), Random(1))
        val cached = setOf(4)
        val first = bag.next { it in cached }
        assertEquals(4, first)
        // Nothing left in the pass matches: falls back to the plain next entry.
        val second = bag.next { it in cached }
        assertTrue(second != null && second != 4)
    }

    @Test fun `an empty bag yields nothing`() {
        val bag = SurpriseBag(emptyList<String>())
        assertNull(bag.peek())
        assertNull(bag.next())
    }
}
