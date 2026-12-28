package io.github.sceneview.snapshot

import io.github.sceneview.ExperimentalSceneViewApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalSceneViewApi::class)
class ModelThumbnailTest {
    @Test
    fun `a fling and a quick rotation keep one renderer until the last cell leaves`() = runTest {
        val destroyed = mutableListOf<Any>()
        val pool = ThumbnailPool<Any>(this) { destroyed += it }
        repeat(30) { pool.retain() }
        assertNull("Composing cells alone must not start Filament", pool.current)
        val first = pool.getOrCreate { Any() }
        repeat(29) {
            assertSame(first, pool.getOrCreate { error("second renderer") })
            pool.release()
        }
        advanceTimeBy(10_000)
        assertSame(first, pool.current)
        pool.release()
        advanceTimeBy(20_000) // a detail screen and back
        pool.retain()
        advanceTimeBy(10_000)
        assertSame(first, pool.getOrCreate { error("lost the cache on rotation") })
        assertEquals(0, destroyed.size)
        pool.release()
        advanceUntilIdle()
        assertNull(pool.current)
        assertEquals(listOf(first), destroyed)

        pool.retain()
        val second = pool.getOrCreate { Any() }
        assertNotSame(first, second)
        pool.release()
        advanceUntilIdle()
        assertEquals(listOf(first, second), destroyed)
    }

    @Test
    fun `the cache key fits a measured rectangle and bounds large or empty targets`() {
        val angle = ModelSnapshotOptions(yawDegrees = 210f)
        fun key(w: Int, h: Int) = thumbnailKey("a.glb", w, h, angle)
        assertNull(key(0, 100))
        assertNull(key(50, 0))
        assertEquals(SnapshotKey("a.glb", 77, 165, angle), key(77, 165))
        assertEquals(SnapshotKey("a.glb", 1024, 512, angle), key(3072, 1536))
        assertEquals(SnapshotKey("a.glb", 1, 1024, angle), key(1, 5000))
    }
}
