package io.github.sceneview.loaders

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A model created on the main thread for a caller cancelled meanwhile is destroyed (#3051):
 * `withContext` drops what its block returned once the caller is cancelled.
 *
 * A single-thread dispatcher stands in for `Dispatchers.Main`.
 */
class ModelLoaderCancellationTest {

    private val executor = Executors.newSingleThreadExecutor()
    private val main = executor.asCoroutineDispatcher()

    @After
    fun tearDown() {
        executor.shutdownNow()
    }

    @Test
    fun `createOrDestroyOnCancel destroys the value the cancelled caller never received`() =
        runBlocking {
            val destroyed = mutableListOf<String>()
            val blockEntered = CountDownLatch(1)
            val release = CountDownLatch(1)
            var returned: String? = null
            var cancelled = false

            val job = launch(Dispatchers.Default) {
                try {
                    returned = createOrDestroyOnCancel(destroy = { destroyed += it }, dispatcher = main) {
                        blockEntered.countDown()
                        release.await(5, TimeUnit.SECONDS)
                        "model"
                    }
                } catch (e: CancellationException) {
                    cancelled = true
                    throw e
                }
            }
            assertTrue(blockEntered.await(5, TimeUnit.SECONDS))
            job.cancel()
            release.countDown()
            job.join()

            assertTrue("CancellationException must still propagate", cancelled)
            assertNull(returned)
            assertEquals(listOf("model"), destroyed)
        }

    @Test
    fun `createOrDestroyOnCancel returns the value and destroys nothing when not cancelled`() =
        runBlocking {
            val destroyed = mutableListOf<String>()
            val returned = createOrDestroyOnCancel(destroy = { destroyed += it }, dispatcher = main) {
                "model"
            }
            assertEquals("model", returned)
            assertTrue(destroyed.isEmpty())
        }

    @Test
    fun `createOrDestroyOnCancel passes a null result through untouched`() = runBlocking {
        val destroyed = mutableListOf<String>()
        val returned = createOrDestroyOnCancel<String>(destroy = { destroyed += it }, dispatcher = main) {
            null
        }
        assertNull(returned)
        assertTrue(destroyed.isEmpty())
    }

    @Test
    fun `createOrDestroyOnCancel destroys nothing when cancelled before the block ran`() =
        runBlocking {
            val destroyed = mutableListOf<String>()
            var blockRan = false
            val mainBusy = CountDownLatch(1)
            executor.execute { mainBusy.await(5, TimeUnit.SECONDS) }
            // Undispatched: the creation is already queued on the main thread when the cancel comes.
            val job = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                createOrDestroyOnCancel(destroy = { destroyed += it }, dispatcher = main) {
                    blockRan = true
                    "model"
                }
            }
            job.cancel()
            mainBusy.countDown()
            job.join()
            withContext(main) {} // Whatever was queued on the main thread has run.
            assertFalse(blockRan)
            assertTrue(destroyed.isEmpty())
        }

    @Test
    fun `destroyOnFailure frees a created model when resource loading is cancelled`() =
        runBlocking {
            val destroyed = mutableListOf<String>()
            val entered = CountDownLatch(1)
            val job = launch(Dispatchers.Default) {
                destroyOnFailure("model", destroy = { destroyed += it }, dispatcher = main) {
                    entered.countDown()
                    delay(10_000)
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            job.cancel()
            job.join()
            assertEquals(listOf("model"), destroyed)
        }

    @Test
    fun `destroyOnFailure frees a created model when resource loading fails`() = runBlocking {
        // A `.bin` or texture that cannot be read, after the model was created and registered:
        // no caller will ever hold the model, so nothing but this cleanup can free it.
        val destroyed = mutableListOf<String>()
        val failure = FileNotFoundException("missing.bin")
        val thrown = runCatching {
            destroyOnFailure<String, Unit>("model", destroy = { destroyed += it }, dispatcher = main) {
                throw failure
            }
        }.exceptionOrNull()
        assertSame("The failure still reaches the caller", failure, thrown)
        assertEquals(listOf("model"), destroyed)
    }

    @Test
    fun `destroyOnFailure leaves a model alone when resource loading completes`() = runBlocking {
        val destroyed = mutableListOf<String>()
        destroyOnFailure("model", destroy = { destroyed += it }, dispatcher = main) { }
        assertTrue(destroyed.isEmpty())
    }
}
