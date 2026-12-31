package io.github.sceneview.loaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * However many callers destroy the same model, on whatever threads, [claimAndDestroy] runs the
 * native destroy once: a JNI double free is a `SIGSEGV` that no `try` catches (#3523).
 */
class ModelDestroyIdempotenceTest {

    @Test
    fun `first claim destroys and removes the item from the registry`() {
        val registry = Collections.synchronizedList(mutableListOf("model"))
        val destroyed = mutableListOf<String>()

        claimAndDestroy(registry, "model") { destroyed += it }

        assertEquals(listOf("model"), destroyed)
        assertTrue("the claimed item must leave the registry", registry.isEmpty())
    }

    @Test
    fun `a second claim on the same item is a no-op`() {
        val registry = Collections.synchronizedList(mutableListOf("model"))
        val destroyed = mutableListOf<String>()

        claimAndDestroy(registry, "model") { destroyed += it }
        // `clear()` and the cleanup of a cancelled load both reach the same model, in either order.
        claimAndDestroy(registry, "model") { destroyed += it }

        assertEquals(
            "the native call must run exactly once for this asset",
            listOf("model"),
            destroyed
        )
    }

    @Test
    fun `claiming an item never registered does not destroy it`() {
        val registry = Collections.synchronizedList(mutableListOf<String>())
        val destroyed = mutableListOf<String>()

        claimAndDestroy(registry, "never-registered") { destroyed += it }

        assertTrue(destroyed.isEmpty())
    }

    @Test
    fun `claiming one item leaves an unrelated registered item alone`() {
        val registry = Collections.synchronizedList(mutableListOf("model-a", "model-b"))
        val destroyed = mutableListOf<String>()

        claimAndDestroy(registry, "model-a") { destroyed += it }

        assertEquals(listOf("model-a"), destroyed)
        assertEquals(listOf("model-b"), registry)
    }

    // Many trials: whether the two threads meet is a matter of timing.
    @Test
    fun `two threads racing to destroy the same model destroy it exactly once`() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            repeat(2_000) {
                val registry = Collections.synchronizedList(mutableListOf("model"))
                val destroyCount = AtomicInteger(0)
                val barrier = CyclicBarrier(2)

                val destroy: (String) -> Unit = { destroyCount.incrementAndGet() }
                val racer = Runnable {
                    barrier.await(5, TimeUnit.SECONDS)
                    claimAndDestroy(registry, "model", destroy)
                }

                val f1 = executor.submit(racer)
                val f2 = executor.submit(racer)
                f1.get(5, TimeUnit.SECONDS)
                f2.get(5, TimeUnit.SECONDS)

                assertEquals(
                    "exactly one of the two concurrent callers must destroy the model",
                    1,
                    destroyCount.get()
                )
                assertTrue("the model must not remain claimable afterwards", registry.isEmpty())
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
