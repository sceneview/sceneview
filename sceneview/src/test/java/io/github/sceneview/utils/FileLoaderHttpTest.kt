package io.github.sceneview.utils

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URL

class FileLoaderHttpTest {
    private val bytes = ByteArray(150_000) { it.toByte() }
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val baseUrl = "http://127.0.0.1:${server.address.port}"

    @Before
    fun startServer() {
        server.createContext("/model") { exchange ->
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/missing") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext("/chunked") { exchange ->
            exchange.sendResponseHeaders(200, 0)
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/oversized") { exchange ->
            exchange.sendResponseHeaders(200, Int.MAX_VALUE.toLong() + 1)
            exchange.close()
        }
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "/model")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
    }

    @After
    fun stopServer() = server.stop(0)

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
        val origin = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        origin.createContext("/start") { exchange ->
            exchange.responseHeaders.add("Location", "$baseUrl/redirect")
            exchange.sendResponseHeaders(308, -1)
            exchange.close()
        }
        origin.start()
        try {
            val url = "http://127.0.0.1:${origin.address.port}/start"
            assertArrayEquals(bytes, runBlocking { FileLoader.httpFetcher.fetch(url, null) })
        } finally {
            origin.stop(0)
        }
    }

    @Test
    fun followsFiveRedirectsButRejectsASixth() {
        val statuses = listOf(301, 302, 303, 307, 308, 302)
        server.createContext("/hops/") { exchange ->
            val hops = exchange.requestURI.path.substringAfterLast('/').toInt()
            exchange.responseHeaders.add("Location", if (hops == 1) "/model" else "${hops - 1}")
            exchange.sendResponseHeaders(statuses[hops - 1], -1)
            exchange.close()
        }
        assertArrayEquals(bytes, runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/hops/5", null) })
        val error = assertThrows(IOException::class.java) {
            runBlocking { FileLoader.httpFetcher.fetch("$baseUrl/hops/6", null) }
        }
        assertTrue(error.message.orEmpty().contains("Too many redirects"))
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
