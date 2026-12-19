package io.github.sceneview.demo.demos.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

@OptIn(ExperimentalCoroutinesApi::class)
class AskLiveUploadTest {
    private val fallback = StreamingAnswerProvider { _, _ -> flow {
        emit(AnswerChunk.Text("Script"))
        emit(AnswerChunk.Done(Doodle.None, ""))
    } }

    private fun slowUpload(response: Flow<AnswerChunk>) = object : StreamingAnswerProvider {
        override fun stream(question: String, context: AskContext): Flow<AnswerChunk> = error("Use upload path")
        override fun streamAfterUpload(question: String, context: AskLiveContext, onBodyWritten: () -> Unit) = flow {
            delay(4_000)
            onBodyWritten()
            emitAll(response)
        }
    }

    @Test fun `first text just inside the startup window after a slow upload stays live`() = runTest {
        val live = listOf(AnswerChunk.Text("Live "), AnswerChunk.Done(Doodle.None, ""))
        val primary = slowUpload(flow {
            delay(2_499)
            live.forEach { emit(it) }
        })
        val chunks = FallbackStreamingAnswerProvider(primary, fallback, nowMillis = { testScheduler.currentTime })
            .stream("Hello", AskLiveContext()).toList()
        assertEquals(live, chunks)
    }

    @Test fun `2500 ms fallback starts only after a slow upload finishes`() = runTest {
        val primary = slowUpload(flow { awaitCancellation() })
        val chunks = mutableListOf<AnswerChunk>()
        val job = launch {
            FallbackStreamingAnswerProvider(primary, fallback, nowMillis = { testScheduler.currentTime })
                .stream("Hello", AskLiveContext()).toList(chunks)
        }
        advanceTimeBy(6_499)
        assertTrue(chunks.isEmpty())
        advanceTimeBy(1)
        runCurrent()
        job.join()
        assertEquals(6_500L, testScheduler.currentTime)
        assertEquals(AnswerChunk.Text("Script"), chunks[1])
    }

    @Test fun `real transport posts the full snapshot and signals only after body write`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream")
                .body("data: {\"t\":\"Live \"}\n\ndata: {\"done\":true,\"doodle\":\"none\",\"emphasis\":\"\"}\n\n").build())
            // Observe the upload directly so SSE scheduling cannot trip a wall-clock fallback.
            val bytesWritten = AtomicLong()
            val bytesAtSignal = CopyOnWriteArrayList<Long>()
            val client = OkHttpClient.Builder().addNetworkInterceptor { chain ->
                val original = chain.request()
                val body = original.body!!
                chain.proceed(original.newBuilder().post(object : RequestBody() {
                    override fun contentType() = body.contentType()
                    override fun contentLength() = body.contentLength()
                    override fun writeTo(sink: BufferedSink) {
                        val countingSink = object : ForwardingSink(sink) {
                            override fun write(source: Buffer, byteCount: Long) {
                                super.write(source, byteCount)
                                bytesWritten.addAndGet(byteCount)
                            }
                        }
                        body.writeTo(countingSink.buffer())
                    }
                }).build())
            }.build()
            val context = AskLiveContext(
                distanceAheadMeters = 0.7f, surface = AskLiveSurface("wall", 2f, 3f),
                cameraHeightMeters = 1.6f, localTime = "2026-11-25T12:34:56+01:00", locale = "fr-FR",
                image = AskLiveImage("/9j/2Q=="),
            )
            val proxy = ProxyStreamingAnswerProvider(server.url("/").toString(), "test-client", client)
            val chunks = proxy.streamAfterUpload("What is visible?", context) {
                bytesAtSignal.add(bytesWritten.get())
            }.toList()
            assertEquals(listOf(AnswerChunk.Text("Live "), AnswerChunk.Done(Doodle.None, "")), chunks)
            val body = server.takeRequest(2, TimeUnit.SECONDS)!!.body!!
            assertEquals("Expected one signal after the full body write", listOf(body.size.toLong()), bytesAtSignal)
            val json = Json.parseToJsonElement(body.utf8()).jsonObject
            assertEquals(context.toJson(), json["context"])
            assertEquals("What is visible?", json["question"]!!.jsonPrimitive.content)
        }
    }
}
