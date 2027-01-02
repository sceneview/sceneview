package io.github.sceneview.demo.sketchfab

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis

/**
 * Pure-JVM tests for [SketchfabService] — Robolectric is the cheapest path
 * to a real [android.content.Context] without spinning up a device.
 *
 * Offline-only: URL construction, proxy requests, retry and cooperative cancellation
 * use MockWebServer. No client credentials or real Sketchfab calls are needed.
 */
@RunWith(RobolectricTestRunner::class)
class SketchfabServiceTest {

    private val service: SketchfabService by lazy {
        SketchfabService.getInstance(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun `buildUrl produces the documented download endpoint`() {
        val url = service.buildUrl("models/0123456789abcdef0123456789abcdef/download") {}
        assertEquals(
            "${SketchfabConfig.SKETCHFAB_PROXY_BASE_URL}models/0123456789abcdef0123456789abcdef/download",
            url.toString(),
        )
    }

    @Test
    fun `buildUrl assembles search query parameters`() {
        val url = service.buildUrl("search") {
            addQueryParameter("type", "models")
            addQueryParameter("q", "car")
            addQueryParameter("downloadable", "true")
            addQueryParameter("count", "24")
        }
        val str = url.toString()
        assertTrue("expected scheme/host prefix, got $str",
            str.startsWith("${SketchfabConfig.SKETCHFAB_PROXY_BASE_URL}search?"))
        assertTrue("missing type param: $str", str.contains("type=models"))
        assertTrue("missing q param: $str", str.contains("q=car"))
        assertTrue("missing downloadable param: $str", str.contains("downloadable=true"))
        assertTrue("missing count param: $str", str.contains("count=24"))
    }

    /**
     * Regression for #1181 — Polish model names with `ś` were rendering as
     * `My�linice` (U+FFFD REPLACEMENT CHARACTER) because OkHttp's
     * `body.string()` falls back to ISO-8859-1 when the response
     * `Content-Type` header lacks an explicit `charset=` parameter.
     *
     * Verifies that the Json parser the service uses round-trips a payload
     * containing Polish / Czech / Greek / CJK names without substitution.
     * This guards the schema layer; the wire-level UTF-8 enforcement is the
     * `readString(Charsets.UTF_8)` call in `proxyGet` itself.
     */
    @Test
    fun `decodes non-ascii model names without substitution`() {
        val payload = """
            {
              "results": [
                {
                  "uid": "abc",
                  "name": "Myślinice — Polish",
                  "thumbnails": { "images": [] },
                  "viewerUrl": "https://sketchfab.com/abc",
                  "isDownloadable": true
                },
                {
                  "uid": "def",
                  "name": "Olomoucký hrad",
                  "thumbnails": { "images": [] },
                  "viewerUrl": "https://sketchfab.com/def",
                  "isDownloadable": true
                },
                {
                  "uid": "ghi",
                  "name": "Παρθενών — Acropolis",
                  "thumbnails": { "images": [] },
                  "viewerUrl": "https://sketchfab.com/ghi",
                  "isDownloadable": true
                },
                {
                  "uid": "jkl",
                  "name": "東京タワー",
                  "thumbnails": { "images": [] },
                  "viewerUrl": "https://sketchfab.com/jkl",
                  "isDownloadable": true
                }
              ]
            }
        """.trimIndent()
        val response = service.json.decodeFromString(
            SketchfabSearchResponse.serializer(),
            payload,
        )
        val names = response.results.map { it.name }
        assertEquals(
            listOf(
                "Myślinice — Polish",
                "Olomoucký hrad",
                "Παρθενών — Acropolis",
                "東京タワー",
            ),
            names,
        )
        for (name in names) {
            assertTrue(
                "name '$name' must not contain U+FFFD REPLACEMENT CHARACTER",
                !name.contains('�'),
            )
        }
    }

    /** Explore shows both: the models are Creative Commons, most of them CC BY. */
    @Test
    fun `decodes the author and the licence, and accepts a model without them`() {
        val payload = """
            {
              "results": [
                {
                  "uid": "abc",
                  "name": "Robot",
                  "thumbnails": { "images": [] },
                  "viewerUrl": "https://sketchfab.com/abc",
                  "user": { "uid": "u1", "username": "ada", "displayName": "Ada Lovelace", "avatar": { "images": [] } },
                  "license": { "uid": "l1", "label": "CC Attribution" }
                },
                {
                  "uid": "def",
                  "name": "Vase",
                  "thumbnails": { "images": [] },
                  "viewerUrl": "https://sketchfab.com/def",
                  "license": null
                }
              ]
            }
        """.trimIndent()
        val (robot, vase) = service.json.decodeFromString(SketchfabSearchResponse.serializer(), payload).results
        assertEquals("Ada Lovelace", robot.user?.displayName)
        assertEquals("CC Attribution", robot.license?.label)
        assertNull(vase.user)
        assertNull(vase.license)
    }

    /**
     * The load-bearing guarantee of the #2644 fix: cancelling the coroutine
     * that runs [SketchfabService.search] must abort the in-flight HTTP call
     * (socket included) instead of letting it run to completion behind the
     * caller's back.
     *
     * Differential by construction — the mock server delays the response body
     * by 10 s. With the pre-fix blocking `Call.execute()`, `cancelAndJoin()`
     * cannot return until the IO thread unblocks, so it stalls for the full
     * delay and the 3 s assertion fails. With `executeAsync()` the cancel
     * propagates to `Call.cancel()` and join returns in milliseconds.
     *
     * This is the mechanism that stops fast typing in the Explore search from
     * stacking zombie requests — the burst that used to trip Sketchfab's
     * CloudFront WAF and latch the "Sketchfab unavailable" banner.
     */
    @Test
    fun `in-flight search is cooperatively cancelled instead of running to completion`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""{"results":[]}""")
                    .bodyDelay(10, TimeUnit.SECONDS)
                    .build(),
            )
            // Direct construction (not getInstance) so the test instance points
            // at a local proxy double — no global state touched.
            val cancellableService = SketchfabService(
                ApplicationProvider.getApplicationContext(),
                baseUrl = server.url("/v3/").toString(),
            )
            runBlocking {
                var outcome: Throwable? = null
                val job = launch {
                    outcome = runCatching { cancellableService.search("chair") }.exceptionOrNull()
                }
                // Deterministic sync point: only cancel once the request has
                // genuinely reached the server, so the call is provably in
                // flight (no sleep-and-hope racing).
                val received = withContext(Dispatchers.IO) {
                    server.takeRequest(5, TimeUnit.SECONDS)
                }
                assertNotNull("search request never reached the mock server", received)
                assertNull("proxy calls must never carry a token", received!!.headers["Authorization"])
                // 5 s bound: generous CI headroom (Robolectric under runner
                // contention), still an order of magnitude under the 10 s the
                // pre-fix blocking execute() stalled for.
                val elapsedMs = measureTimeMillis { job.cancelAndJoin() }
                assertTrue(
                    "cancellation must abort the in-flight call promptly instead of " +
                        "blocking behind the mock server's 10 s body delay " +
                        "(took $elapsedMs ms) — regression guard for the blocking " +
                        "execute() this fix replaced (#2644)",
                    elapsedMs < 5_000,
                )
                // Canonicalisation guard: the abort must surface as the
                // caller's CancellationException — never as the socket-abort
                // IOException dressed up as a network failure (the property
                // executeCancellably's coroutineScope provides).
                assertTrue(
                    "expected CancellationException from a cancelled search, got $outcome",
                    outcome is kotlinx.coroutines.CancellationException,
                )
            }
        }
    }

    /**
     * The JSON endpoints carry an overall call ceiling so a degraded mobile
     * link can't pin IO threads indefinitely (#2644). The GLB download path
     * intentionally lifts it (large models legitimately stream for minutes) —
     * that derived client is private, so this guards the half that's visible.
     */
    @Test
    fun `client enforces an overall call timeout on the JSON endpoints`() {
        assertEquals(20_000, service.client.callTimeoutMillis)
    }

    /**
     * Live probing (2026-07-10, #2644) showed Sketchfab's degraded search
     * backend failing a majority of burst queries with HTTP 408 — and the
     * identical query re-sent moments later succeeding. The service owes the
     * user that one retry: a transient 408 must NOT surface as "0 results".
     */
    @Test
    fun `transient 408 is retried once and the retry's results are returned`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(408).body("{}").build())
            server.enqueue(
                MockResponse.Builder().code(200).body("""{"results":[]}""").build(),
            )
            val retryingService = SketchfabService(
                ApplicationProvider.getApplicationContext(),
                baseUrl = server.url("/v3/").toString(),
            )
            val results = runBlocking { retryingService.search("chair") }
            assertEquals(emptyList<SketchfabModel>(), results)
            assertEquals("expected the 408 to be retried exactly once", 2, server.requestCount)
        }
    }

    /**
     * The AR Placement picker's streamed rows show their own Sketchfab picture (#3987): one
     * `GET models/{uid}`, and the smallest render that is still wide enough for a tile.
     */
    @Test
    fun `model fetches one uid and thumbnailUrl picks the smallest wide-enough render`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder().code(200).body(
                    """
                    {"uid":"abcdef0123456789abcdef0123456789","name":"Coffee Mug","viewerUrl":"https://sketchfab.com/m/abcdef0123456789abcdef0123456789",
                     "thumbnails":{"images":[
                       {"url":"https://cdn/1920.jpg","width":1920,"height":1080},
                       {"url":"https://cdn/100.jpg","width":100,"height":56},
                       {"url":"https://cdn/256.jpg","width":256,"height":144},
                       {"url":"https://cdn/640.jpg","width":640,"height":360}
                     ]}}
                    """.trimIndent(),
                ).build(),
            )
            val modelService = SketchfabService(
                ApplicationProvider.getApplicationContext(),
                baseUrl = server.url("/v3/").toString(),
            )
            val model = runBlocking { modelService.model("abcdef0123456789abcdef0123456789") }
            assertEquals("/v3/models/abcdef0123456789abcdef0123456789", server.takeRequest().url.encodedPath)
            assertEquals("https://cdn/256.jpg", model.thumbnailUrl(minWidth = 256))
            // Nothing wide enough: the largest render rather than none.
            assertEquals("https://cdn/1920.jpg", model.thumbnailUrl(minWidth = 4096))
        }
    }

    /** Non-transient client errors must fail fast — retrying a 404 is noise. */
    @Test
    fun `non-transient status is not retried`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(404).body("{}").build())
            val failingService = SketchfabService(
                ApplicationProvider.getApplicationContext(),
                baseUrl = server.url("/v3/").toString(),
            )
            @Suppress("SwallowedException") // expected exception in a negative test
            try {
                runBlocking { failingService.search("chair") }
                fail("expected RequestFailed(404), got success")
            } catch (e: SketchfabService.SketchfabError.RequestFailed) {
                assertEquals(404, e.statusCode)
            }
            assertEquals("a 404 must not be retried", 1, server.requestCount)
        }
    }

    @Test
    fun `search works without a client key and sends only public proxy headers`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(200).body("""{"results":[]}""").build())
            val proxyService = SketchfabService(
                ApplicationProvider.getApplicationContext(),
                baseUrl = server.url("/v3/").toString(),
            )
            assertEquals(emptyList<SketchfabModel>(), runBlocking { proxyService.search("car", limit = 5) })
            val request = server.takeRequest()
            assertEquals("/v3/search", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
            assertEquals("application/json", request.headers["Accept"])
            assertEquals(SketchfabConfig.USER_AGENT, request.headers["User-Agent"])
        }
    }

    @Test
    fun `download resolution returns the signed CDN URL without client credentials`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(200).body(
                """{"glb":{"url":"https://cdn.invalid/model.glb?signed=fixture","size":100,"expires":60}}""",
            ).build())
            val proxyService = SketchfabService(
                ApplicationProvider.getApplicationContext(),
                baseUrl = server.url("/v3/").toString(),
            )
            assertEquals(
                "https://cdn.invalid/model.glb?signed=fixture",
                runBlocking { proxyService.downloadUrl("0123456789abcdef0123456789abcdef") },
            )
            val request = server.takeRequest()
            assertEquals("/v3/models/0123456789abcdef0123456789abcdef/download", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
        }
    }
}
