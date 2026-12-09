package io.github.sceneview.compose

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ThreadContextElement
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.CookieHandler
import java.net.CookieManager
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelDownloadTest {

    @Test
    fun downloadPermitsRespectTheIoLimitAndTheDesktopCeiling() {
        assertEquals(4, downloadPermits("4").availablePermits)
        assertEquals(64, downloadPermits("128").availablePermits)
        assertEquals(64, downloadPermits(null).availablePermits)
    }

    @Test
    fun aThirdDownloadWaitsForAnActiveBodyToFinish() = runBlocking {
        val permits = downloadPermits("2")
        val requests = Channel<HttpExchange>(Channel.UNLIMITED)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/model.glb") { exchange ->
            exchange.sendResponseHeaders(200, 1)
            requests.trySend(exchange)
        }
        server.start()
        try {
            withTimeout(5_000) {
                val downloads = List(3) {
                    async(start = CoroutineStart.UNDISPATCHED) {
                        fetchDesktopModelBytes("http://127.0.0.1:${server.address.port}/model.glb", permits)
                    }
                }
                val first = requests.receive()
                val second = requests.receive()
                assertEquals(0, permits.availablePermits)
                assertNull(withTimeoutOrNull(250) { requests.receive() }, "a third connection opened at capacity")

                first.use { it.responseBody.write(1) }
                val third = requests.receive()
                second.use { it.responseBody.write(1) }
                third.use { it.responseBody.write(1) }
                for (download in downloads) assertContentEquals(byteArrayOf(1), download.await())
                assertEquals(2, permits.availablePermits)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun cancellingAStalledHttpBodyClosesTheConnection() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5_000
            val threads = DownloadThreads()
            val download = async(Dispatchers.IO + threads) {
                fetchDesktopModelBytes("http://127.0.0.1:${server.localPort}/stalled.glb")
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
                withTimeout(5_000) {
                    while (!threads.isReadingBody()) delay(10)
                    download.cancelAndJoin()
                }
                assertTrue(download.isCancelled)
                assertEquals(-1, request.read(), "the server should see the client close the socket")
            }
        }
    }

    /** Track the threads running this download across dispatcher switches, including virtual threads. */
    private class DownloadThreads : AbstractCoroutineContextElement(Key), ThreadContextElement<Boolean> {
        companion object Key : CoroutineContext.Key<DownloadThreads>

        private val threads = CopyOnWriteArraySet<Thread>()

        override fun updateThreadContext(context: CoroutineContext): Boolean = threads.add(Thread.currentThread())

        override fun restoreThreadContext(context: CoroutineContext, oldState: Boolean) {
            if (oldState) threads.remove(Thread.currentThread())
        }

        fun isReadingBody(): Boolean = threads.any { thread ->
            val stack = thread.stackTrace
            stack.any { it.methodName == "readModelBytes" } && stack.any { it.methodName == "read" }
        }
    }

    @Test
    fun sendsTheSessionCookieForTheModelUrl() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val url = URI("http://127.0.0.1:${server.address.port}/models/chair.glb")
        val body = byteArrayOf(1, 2, 3)
        server.createContext(url.path) { exchange ->
            exchange.use {
                if (it.requestHeaders.getFirst("Cookie") == "session=signed-in") {
                    it.sendResponseHeaders(200, body.size.toLong())
                    it.responseBody.write(body)
                } else {
                    it.sendResponseHeaders(401, -1)
                }
            }
        }
        val previous = CookieHandler.getDefault()
        try {
            server.start()
            val cookies = CookieManager()
            cookies.put(url, mapOf("Set-Cookie" to listOf("session=signed-in; Path=/models/")))
            CookieHandler.setDefault(cookies)
            assertContentEquals(body, fetchDesktopModelBytes(url.toString()))
        } finally {
            CookieHandler.setDefault(previous)
            server.stop(0)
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
