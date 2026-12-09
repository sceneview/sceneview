package io.github.sceneview.demo.sponsors

import android.graphics.Bitmap
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SponsorLogoTest {
    @Test fun `undecodable bytes at an image URL yield no logo`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""<svg xmlns="http://www.w3.org/2000/svg"/>""").build())
            assertNull(fetchSponsorLogo(server.url("/mark.png").toString(), sizePx = 80))
        }
    }

    @Test fun `extensionless wordmarks fit the row in either orientation`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/logo").toString()
            for ((width, height) in listOf(2048 to 128, 128 to 2048)) {
                server.enqueue(MockResponse.Builder().body(Buffer().write(png(width, height))).build())
                val bitmap = requireNotNull(fetchSponsorLogo(url, sizePx = 80))
                assertEquals(if (width > height) 80 to 5 else 5 to 80, bitmap.width to bitmap.height)
            }
        }
    }

    @Test fun `the 512 KiB limit also applies to bodies without a content length`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/mark").toString()
            val limit = 512 * 1024
            // Pad a decodable logo so only its length distinguishes the responses.
            val bytes = png(12, 3).copyOf(limit + 1)
            server.enqueue(MockResponse.Builder().chunkedBody(Buffer().write(bytes, 0, limit), 8192).build())
            val atLimit = requireNotNull(fetchSponsorLogo(url, sizePx = 80))
            assertEquals(12 to 3, atLimit.width to atLimit.height)

            server.enqueue(MockResponse.Builder().chunkedBody(Buffer().write(bytes), 8192).build())
            assertNull(fetchSponsorLogo(url, sizePx = 80))
            server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())
            assertNull(fetchSponsorLogo(url, sizePx = 80))
        }
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        bitmap.recycle()
        return out.toByteArray()
    }
}
