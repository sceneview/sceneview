package io.github.sceneview.demo.sponsors

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class SponsorsRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    private val published = """{"version":1,"sponsors":[{"name":"North","tier":"gold"}]}"""
    private val cached = requireNotNull(parseSponsorsFeed(published))
    private val empty = """{"version":1,"sponsors":[]}"""
    private val confirmedEmpty = SponsorsFeed.Loaded(emptyList())

    private suspend fun load(url: String) = SponsorsRepository({ folder.root }, url).load().toList()

    @Test fun `a fresh disk cache survives reopening and a valid empty refresh removes sponsors`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/sponsors.json").toString()
            server.enqueue(MockResponse.Builder().body(published).build())
            server.enqueue(MockResponse.Builder().body(empty).build())
            assertEquals(listOf(cached), load(url))
            assertEquals(listOf(cached), load(url))
            assertEquals(1, server.requestCount)

            assertTrue(folder.root.listFiles()!!.single().setLastModified(1_000L))
            assertEquals(listOf(cached, confirmedEmpty), load(url))
            assertEquals(listOf(confirmedEmpty), load(url))
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun `a nonempty refresh with no valid rows preserves cached credits`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/sponsors.json").toString()
            server.enqueue(MockResponse.Builder().body(published).build())
            assertEquals(listOf(cached), load(url))
            val file = folder.root.listFiles()!!.single()
            assertTrue(file.setLastModified(1_000L))

            server.enqueue(MockResponse.Builder().body("""{"version":1,"sponsors":[null,{}]}""").build())
            assertEquals(listOf(cached), load(url))
            assertEquals(2, server.requestCount)
            assertEquals(published, file.readText())
            assertEquals(1_000L, file.lastModified())
        }
    }

    @Test fun `a stale cache survives a 404 malformed JSON and an offline request`() = runBlocking {
        val offlineUrl = MockWebServer().use { server ->
            server.start()
            val url = server.url("/sponsors.json").toString()
            server.enqueue(MockResponse.Builder().body(published).build())
            load(url)
            val file = folder.root.listFiles()!!.single()
            assertTrue(file.setLastModified(1_000L))

            server.enqueue(MockResponse.Builder().code(404).body(empty).build())
            assertEquals(listOf(cached), load(url))
            server.enqueue(MockResponse.Builder().body("{").build())
            assertEquals(listOf(cached), load(url))
            assertEquals(3, server.requestCount)
            assertEquals(published, file.readText())
            assertEquals(1_000L, file.lastModified())
            url
        }
        assertEquals(listOf(cached), load(offlineUrl))
    }

    @Test fun `an expired empty cache waits for refresh before deciding whether there are sponsors`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/sponsors.json").toString()
            server.enqueue(MockResponse.Builder().body(empty).build())
            assertEquals(listOf(confirmedEmpty), load(url))
            assertTrue(folder.root.listFiles()!!.single().setLastModified(1_000L))

            server.enqueue(MockResponse.Builder().code(404).build())
            assertEquals(listOf(SponsorsFeed.Unavailable), load(url))
            server.enqueue(MockResponse.Builder().body(published).build())
            assertEquals(listOf(cached), load(url))
        }
    }

    @Test fun `a first visit without a valid response yields unavailable`() = runBlocking {
        val offlineUrl = MockWebServer().use { server ->
            server.start()
            val url = server.url("/sponsors.json").toString()
            server.enqueue(MockResponse.Builder().code(404).body(published).build())
            assertEquals(listOf(SponsorsFeed.Unavailable), load(url))
            server.enqueue(MockResponse.Builder().body("{").build())
            assertEquals(listOf(SponsorsFeed.Unavailable), load(url))
            url
        }
        assertEquals(listOf(SponsorsFeed.Unavailable), load(offlineUrl))
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }
}
