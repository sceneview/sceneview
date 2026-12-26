package io.github.sceneview.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.net.URL
import kotlin.concurrent.thread

class FileLoaderHttpTest {
    private val bytes = ByteArray(150_000) { it.toByte() }
    private val server = LoopbackServer { path ->
        when {
            path == "/model" -> respond("200 OK", bytes)
            path == "/chunked" -> respond("200 OK", bytes, length = null)
            path == "/oversized" -> respond("200 OK", length = Int.MAX_VALUE.toLong() + 1)
            path == "/short" -> respond("200 OK", byteArrayOf(1, 2), length = 4)
            path == "/redirect" -> respond("302 Found", location = "/model")
            path.startsWith("/hops/") -> {
                val statuses = listOf(
                    "301 Moved Permanently", "302 Found", "303 See Other",
                    "307 Temporary Redirect", "308 Permanent Redirect", "302 Found"
                )
                val hops = path.substringAfterLast('/').toInt()
                respond(statuses[hops - 1], location = if (hops == 1) "/model" else "${hops - 1}")
            }
            else -> respond("404 Not Found")
        }
    }
    private val baseUrl = server.baseUrl

    @After
    fun stopServer() = server.close()

    @Test
    fun successfulResponseReturnsBytesAndReportsProgress() {
        val progress = mutableListOf<Float>()
        val result = runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/model", progress::add) }
        assertArrayEquals(bytes, result)
        assertTrue(progress.first() in 0f..<1f)
        assertEquals(1f, progress.last(), 0f)
    }

    @Test
    fun missingFileThrowsWithStatus() {
        val error = assertThrows(IOException::class.java) {
            runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/missing", null) }
        }
        assertTrue(error.message.orEmpty().contains("HTTP 404"))
    }

    @Test
    fun followsRelativeRedirect() {
        val result = runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/redirect", null) }
        assertArrayEquals(bytes, result)
    }

    @Test
    fun followsRedirectToAnotherPortThenResolvesRelativeLocationThere() {
        val origin = LoopbackServer { path ->
            if (path == "/start") respond("308 Permanent Redirect", location = "$baseUrl/redirect")
            else respond("404 Not Found")
        }
        origin.use {
            val url = "${origin.baseUrl}/start"
            assertArrayEquals(bytes, runBlocking { FileLoader.httpFetcher.fetch(url, null) })
        }
    }

    @Test
    fun followsFiveRedirectsButRejectsASixth() {
        assertArrayEquals(bytes, runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/hops/5", null) })
        val error = assertThrows(IOException::class.java) {
            runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/hops/6", null) }
        }
        assertTrue(error.message.orEmpty().contains("Too many redirects"))
        assertEquals(error.message, error.readFailureReason())
    }

    @Test
    fun allowsHttpToHttpsButRejectsDowngradesAndNonHttpTargets() {
        val http = URL("$baseUrl/model")
        val https = FileLoader.resolveRedirect(http, "https://cdn.example.com/model")
        assertEquals("https://cdn.example.com/model", https.toString())
        assertThrows(IOException::class.java) { FileLoader.resolveRedirect(https, http.toString()) }
        assertThrows(IOException::class.java) { FileLoader.resolveRedirect(http, "file:///model") }
    }

    @Test
    fun chunkedResponseHasNoProgressWithoutALength() {
        val result = runBlocking {
            FileLoader.httpFetcher.fetch("$baseUrl/chunked") { error("Unknown length") }
        }
        assertArrayEquals(bytes, result)
    }

    @Test
    fun rejectsLengthsThatCannotFitInAByteArray() {
        val error = assertThrows(IOException::class.java) {
            runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/oversized", null) }
        }
        assertTrue(error.message.orEmpty().contains("too large"))
    }

    @Test
    fun truncatedDownloadReportsBothByteCounts() {
        val error = assertThrows(IOException::class.java) {
            runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/short", null) }
        }
        assertEquals("Expected 4 bytes but received 2", error.readFailureReason())
    }

    @Test
    fun cancellationStopsTheDownloadBetweenChunks() {
        var chunks = 0
        assertThrows(CancellationException::class.java) {
            runBlocking {
                FileLoader.httpFetcher.fetch("$baseUrl/model") {
                    chunks++
                    cancel()
                }
            }
        }
        assertEquals(1, chunks)
    }
}

internal class LoopbackServer(handle: OutputStream.(String) -> Unit) : Closeable {
    private val listener = ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"))
    val baseUrl = "http://127.0.0.1:${listener.localPort}"

    private val worker = thread(isDaemon = true) {
        while (!listener.isClosed) {
            val client = try {
                listener.accept()
            } catch (e: SocketException) {
                if (listener.isClosed) break else throw e
            }
            client.use {
                it.soTimeout = 5_000
                val reader = it.getInputStream().bufferedReader(Charsets.US_ASCII)
                val request = reader.readLine() ?: return@use
                while (!reader.readLine().isNullOrEmpty()) {
                    // Consume headers through the blank line.
                }
                try {
                    it.getOutputStream().handle(request.substringAfter(' ').substringBefore(' '))
                } catch (_: SocketException) {
                    // Cancellation can close the client while the body is still being written.
                }
            }
        }
    }

    override fun close() {
        listener.close()
        worker.join()
    }
}

internal fun OutputStream.respond(
    status: String,
    body: ByteArray = ByteArray(0),
    length: Long? = body.size.toLong(),
    location: String? = null
) {
    val headers = buildString {
        append("HTTP/1.1 $status\r\nConnection: close\r\n")
        if (location != null) append("Location: $location\r\n")
        if (length != null) append("Content-Length: $length\r\n")
        else append("Transfer-Encoding: chunked\r\n")
        append("\r\n")
    }
    write(headers.toByteArray(Charsets.US_ASCII))
    if (length == null) write("${body.size.toString(16)}\r\n".toByteArray(Charsets.US_ASCII))
    write(body)
    if (length == null) write("\r\n0\r\n\r\n".toByteArray(Charsets.US_ASCII))
}
