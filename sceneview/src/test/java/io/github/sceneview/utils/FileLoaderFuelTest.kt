package io.github.sceneview.utils

import com.github.kittinunf.fuel.core.Client
import com.github.kittinunf.fuel.core.FuelError
import com.github.kittinunf.fuel.core.FuelManager
import com.github.kittinunf.fuel.core.Request
import com.github.kittinunf.fuel.core.Response
import com.github.kittinunf.fuel.core.requests.DefaultBody
import com.github.kittinunf.fuel.coroutines.awaitByteArray
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Exercise both the loader's coroutine path and Fuel's binary calls into Result (#5815). */
class FileLoaderFuelTest {
    private val url = "https://example.invalid/model.glb"
    private val bytes = byteArrayOf(1, 2, 3)

    private fun manager(status: Int) = FuelManager().apply {
        client = object : Client {
            override fun executeRequest(request: Request) = Response(
                url = request.url,
                statusCode = status,
                body = DefaultBody(openStream = { bytes.inputStream() })
            )
        }
    }

    @Test
    fun successfulResponseReturnsBytes() {
        val manager = manager(200)
        assertArrayEquals(bytes, runBlocking { manager.get(url).awaitByteArray() })
        assertArrayEquals(bytes, manager.get(url).response().third.get())
    }

    @Test
    fun failedResponseThrowsFuelError() {
        val manager = manager(404)
        assertThrows(FuelError::class.java) { runBlocking { manager.get(url).awaitByteArray() } }
        assertThrows(FuelError::class.java) { manager.get(url).response().third.get() }
    }
}
