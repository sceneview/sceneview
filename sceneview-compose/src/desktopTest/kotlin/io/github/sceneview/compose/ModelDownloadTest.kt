package io.github.sceneview.compose

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModelDownloadTest {

    @Test
    fun cancellingAStalledHttpBodyClosesTheConnection() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            val reader = CompletableDeferred<Thread>()
            val download = async(Dispatchers.IO) {
                reader.complete(Thread.currentThread())
                fetchModelBytes("http://127.0.0.1:${server.localPort}/stalled.glb")
            }
            server.accept().use { socket ->
                socket.soTimeout = 5_000
                val request = socket.getInputStream().bufferedReader()
                while (!request.readLine().isNullOrEmpty()) { /* consume request headers */ }
                socket.getOutputStream().write(
                    "HTTP/1.1 200 OK\r\nContent-Length: 10000\r\n\r\nx".encodeToByteArray(),
                )
                // Wait for the body read. Cancelling during connect or header parsing would
                // also close the old JDK connection and give this regression a false pass.
                val worker = reader.await()
                withTimeout(5_000) {
                    while (worker.stackTrace.none { it.methodName == "readModelBytes" }) delay(10)
                    download.cancelAndJoin()
                }
                assertTrue(download.isCancelled)
                assertEquals(-1, request.read(), "the server should see the client close the socket")
            }
        }
    }

    @Test
    fun readsTheWholeStream() = runBlocking {
        val body = ByteArray(DOWNLOAD_CHUNK_BYTES * 2 + 17) { it.toByte() }
        assertContentEquals(body, readModelBytes(ByteArrayInputStream(body), "https://example.test/a.glb"))
    }

    /** A server that never stops sending: only the cancellation check can end the loop. */
    @Test
    fun aCancelledDownloadReadsNoFurtherChunk() = runBlocking {
        val reads = AtomicInteger()
        val endless = object : InputStream() {
            var onThirdRead: () -> Unit = {}
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (reads.incrementAndGet() == 3) onThirdRead()
                return length
            }
        }
        val download = launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            readModelBytes(endless, "https://example.test/endless.glb")
        }
        // The model is replaced while the third chunk is being read.
        endless.onThirdRead = { download.cancel() }
        download.join()

        assertTrue(download.isCancelled)
        assertEquals(3, reads.get())
    }

    /** A slow server: the read is blocked, waiting for bytes, when the model is replaced. */
    @Test
    fun cancellingClosesTheStreamOfABlockedRead() = runBlocking {
        val slow = SlowStream()
        val download = async(Dispatchers.IO) {
            closingOnCancellation(close = slow::close) {
                readModelBytes(slow, "https://example.test/slow.glb")
            }
        }
        assertTrue(slow.reading.await(10, TimeUnit.SECONDS), "the download never started reading")

        download.cancel()

        // Reported as the cancellation it is, not as the IOException the close provoked.
        assertFailsWith<CancellationException> { download.await() }
        assertTrue(slow.closed.get(), "the stream was left open")
        assertFalse(slow.timedOut.get(), "the read was not unblocked by the cancellation")
    }

    @Test
    fun aDownloadThatEndsByItselfIsNotClosedByTheWatcher() = runBlocking {
        val closed = AtomicBoolean(false)
        val body = byteArrayOf(1, 2, 3)

        val bytes = closingOnCancellation(close = { closed.set(true) }) {
            readModelBytes(ByteArrayInputStream(body), "https://example.test/a.glb")
        }

        assertContentEquals(body, bytes)
        assertFalse(closed.get())
    }

    @Test
    fun aNetworkErrorWithoutCancellationStaysANetworkError() {
        val failing = object : InputStream() {
            override fun read(): Int = throw IOException("connection reset")
        }
        assertFailsWith<IOException> {
            runBlocking {
                closingOnCancellation(close = {}) {
                    readModelBytes(failing, "https://example.test/reset.glb")
                }
            }
        }
    }

    /** Blocks in `read` until closed, as a socket does; gives up after a while so a regression fails rather than hangs. */
    private class SlowStream : InputStream() {
        val reading = CountDownLatch(1)
        val closed = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        private val closing = CountDownLatch(1)

        override fun read(): Int = throw UnsupportedOperationException()

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            reading.countDown()
            if (!closing.await(20, TimeUnit.SECONDS)) timedOut.set(true)
            throw IOException("Socket closed")
        }

        override fun close() {
            closed.set(true)
            closing.countDown()
        }
    }
}
