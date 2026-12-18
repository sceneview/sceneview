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
