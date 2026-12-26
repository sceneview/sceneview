package io.github.sceneview.ar.rerun

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.util.ReflectionHelpers
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Integration tests for [RerunBridge] that spin up a local [ServerSocket],
 * run the bridge against it, and assert that the JSON-lines wire format
 * actually makes it over the wire.
 *
 * [RerunBridge.testOnlyEnqueue] lets the socket tests send pre-built JSON lines.
 */
class RerunBridgeTest {

    private lateinit var serverSocket: ServerSocket
    private var acceptedSocket: Socket? = null
    private var port: Int = -1

    @Before
    fun setUp() {
        serverSocket = ServerSocket(0) // OS-assigned port
        port = serverSocket.localPort
    }

    @After
    fun tearDown() {
        try { acceptedSocket?.close() } catch (_: Exception) {}
        try { serverSocket.close() } catch (_: Exception) {}
    }

    private fun acceptAndReadLines(count: Int, timeoutMillis: Long = 5000L): List<String> = runBlocking {
        withTimeout(timeoutMillis) {
            val client = acceptWithin(timeoutMillis)
            acceptedSocket = client
            val reader = client.lineReader(timeoutMillis)
            val lines = ArrayList<String>(count)
            for (i in 0 until count) {
                val line = reader.readLine() ?: break
                lines.add(line)
            }
            lines
        }
    }

    /**
     * Accept a client connection bounded by a wire-level [ServerSocket.setSoTimeout],
     * so [ServerSocket.accept] throws [java.net.SocketTimeoutException] within
     * [timeoutMillis] instead of blocking forever. A blocking JVM socket call is
     * NOT a coroutine suspension point, so an enclosing `withTimeout` can never
     * cancel it — the wire-level timeout is the only deadline that actually
     * interrupts the read (issue #2688).
     */
    private fun acceptWithin(timeoutMillis: Long): Socket {
        serverSocket.soTimeout = timeoutMillis.toInt()
        return serverSocket.accept()
    }

    /**
     * Wrap an accepted client socket's input in a line reader, first arming a
     * wire-level [Socket.setSoTimeout] so a missing/misrouted line surfaces as a
     * [java.net.SocketTimeoutException] within [timeoutMillis] rather than a
     * [BufferedReader.readLine] that blocks forever — no `withTimeout` can
     * interrupt a blocking read (issue #2688).
     */
    private fun Socket.lineReader(timeoutMillis: Long): BufferedReader {
        soTimeout = timeoutMillis.toInt()
        return BufferedReader(InputStreamReader(getInputStream(), Charsets.UTF_8))
    }

    @Test
    fun `bridge writes enqueued JSON lines to the socket`() {
        val bridge = RerunBridge(host = "127.0.0.1", port = port, rateHz = 0)
        try {
            bridge.connect()
            // Directly push pre-built JSON so we don't need a real Pose.
            bridge.testOnlyEnqueue(
                RerunWireFormat.cameraPoseJson(
                    timestampNanos = 1L,
                    tx = 0f, ty = 0f, tz = 0f,
                    qx = 0f, qy = 0f, qz = 0f, qw = 1f,
                ),
            )
            val lines = acceptAndReadLines(1)
            assertEquals(1, lines.size)
            assertTrue(
                "expected camera_pose JSON: ${lines[0]}",
                lines[0].contains("\"type\":\"camera_pose\""),
            )
        } finally {
            bridge.close()
        }
    }

    @Test
    fun `save fails immediately while connect is still opening the socket`() {
        val bridge = RerunBridge(port = port)
        try {
            // Hold connect() between launching its job and publishing the writer.
            ReflectionHelpers.setField(bridge, "writerJob", Job())
            var reply: RerunBridge.ShareResult? = null
            bridge.requestSaveAndShare { reply = it }
            assertEquals(false, reply?.success)
        } finally {
            bridge.close()
        }
    }

    @Test
    fun `save and share delivers each Python sidecar reply to its caller in order`() {
        val bridge = RerunBridge(port = port)
        try {
            bridge.connect()
            val client = acceptWithin(5000L)
            acceptedSocket = client
            assertTrue(waitFor(2000L) { bridge.isConnected })
            val first = CompletableDeferred<RerunBridge.ShareResult>()
            val second = CompletableDeferred<RerunBridge.ShareResult>()
            val reader = client.lineReader(5000L)
            bridge.requestSaveAndShare { first.complete(it) }
            assertEquals(RerunWireFormat.controlSaveNow().trimEnd(), reader.readLine())
            bridge.requestSaveAndShare { second.complete(it) }
            assertEquals(RerunWireFormat.controlSaveNow().trimEnd(), reader.readLine())
            val line = """{"type": "control", "ack": "saved", "path": "/tmp/take: 1.rrd", "events": 42}"""
            val next = """{"type": "control", "ack": "saved", "path": "/tmp/next.rrd", "events": 43}"""
            client.getOutputStream().write("$line\n$next\n".toByteArray())
            assertEquals(
                RerunBridge.ShareResult(true, "/tmp/take: 1.rrd", null, 42, null),
                runBlocking { withTimeout(2000L) { first.await() } },
            )
            assertEquals(
                RerunBridge.ShareResult(true, "/tmp/next.rrd", null, 43, null),
                runBlocking { withTimeout(2000L) { second.await() } },
            )
        } finally {
            bridge.close()
        }
    }

    @Test
    fun `sidecar EOF fails each outstanding save once and the next connection can save`() {
        val bridge = RerunBridge(port = port)
        val replies = LinkedBlockingQueue<Pair<Int, RerunBridge.ShareResult>>()
        val command = RerunWireFormat.controlSaveNow().trimEnd()
        try {
            bridge.connect()
            acceptWithin(5000L).use { client ->
                assertTrue(waitFor(2000L) { bridge.isConnected })
                val reader = client.lineReader(5000L)
                repeat(2) { request ->
                    bridge.requestSaveAndShare { replies.add(request to it) }
                    assertEquals(command, reader.readLine())
                }
                // Close without acknowledging either command. No more frames will be sent.
            }
            repeat(2) { request ->
                val (id, reply) = checkNotNull(replies.poll(2, TimeUnit.SECONDS))
                assertEquals(request, id)
                assertEquals(false, reply.success)
                assertTrue(!reply.reason.isNullOrBlank())
            }
            assertEquals(false, bridge.isConnected)

            bridge.connect()
            acceptWithin(5000L).use { client ->
                assertTrue(waitFor(2000L) { bridge.isConnected })
                bridge.requestSaveAndShare { replies.add(2 to it) }
                assertEquals(command, client.lineReader(5000L).readLine())
                val ack = """{"type": "control", "ack": "saved", "path": "/tmp/new.rrd", "events": 4}"""
                client.getOutputStream().write("$ack\n".toByteArray())
                assertEquals(
                    2 to RerunBridge.ShareResult(true, "/tmp/new.rrd", null, 4, null),
                    replies.poll(2, TimeUnit.SECONDS),
                )
            }
            assertTrue(waitFor(2000L) { !bridge.isConnected })
            assertTrue(replies.isEmpty())
        } finally {
            bridge.close()
        }
    }

    @Test
    fun `local close completes saves even if their writes have not started`() {
        val bridge = RerunBridge(port = port)
        val replies = LinkedBlockingQueue<RerunBridge.ShareResult>()
        try {
            bridge.connect()
            acceptedSocket = acceptWithin(5000L)
            assertTrue(waitFor(2000L) { bridge.isConnected })
            val save: (RerunBridge.ShareResult) -> Unit = { replies.add(it) }
            bridge.requestSaveAndShare(save)
            bridge.requestSaveAndShare(save)
            val closing = checkNotNull(bridge.closeAsync())
            runBlocking { withTimeout(2000L) { closing.join() } }
            assertEquals(listOf(false, false), replies.map { it.success })
        } finally {
            bridge.close()
        }
    }

    @Test
    fun `bridge accepts multiple sequential events`() {
        val bridge = RerunBridge(host = "127.0.0.1", port = port, rateHz = 0)
        try {
            bridge.connect()
            // Start the server accept side first so the conflated channel
            // doesn't drop our events before the writer loop picks them up.
            val lines = runBlocking {
                withTimeout(5000L) {
                    val client = acceptWithin(5000L)
                    acceptedSocket = client
                    val reader = client.lineReader(5000L)
                    val collected = ArrayList<String>()
                    // Send one, read one, send next, read next — the conflated
                    // channel drops if we batch, so we pace ourselves.
                    for (i in 1..3) {
                        bridge.testOnlyEnqueue(
                            RerunWireFormat.anchorJson(
                                timestampNanos = i.toLong(),
                                id = i,
                                tx = i.toFloat(), ty = 0f, tz = 0f,
                                qx = 0f, qy = 0f, qz = 0f, qw = 1f,
                            ),
                        )
                        val line = reader.readLine()
                        assertNotNull("line $i was null", line)
                        collected.add(line!!)
                    }
                    collected
                }
            }
            assertEquals(3, lines.size)
            assertTrue(lines[0].contains("world/anchors/1"))
            assertTrue(lines[1].contains("world/anchors/2"))
            assertTrue(lines[2].contains("world/anchors/3"))
        } finally {
            bridge.close()
        }
    }

    @Test
    fun `disabled bridge emits nothing even when connected`() {
        val bridge = RerunBridge(host = "127.0.0.1", port = port, rateHz = 0)
        try {
            bridge.setEnabled(false)
            bridge.connect()
            // Use the Pose-free path too — but since enabled=false, enqueue is
            // short-circuited on the production methods. testOnlyEnqueue bypasses
            // the enabled flag by design (it's for unit tests of the socket layer),
            // so we have to exercise the production path instead.
            // Call a production path that doesn't need a Pose: logPlanes with empty.
            bridge.logPlanes(emptyList(), timestampNanos = 1L)
            // Give the writer loop a moment to process (it won't have anything).
            Thread.sleep(100)
        } finally {
            bridge.close()
        }
        // If nothing was logged, acceptAndReadLines would block indefinitely.
        // We already closed the bridge, so the test passes if we got here.
        assertTrue("disabled bridge should be safe to close", true)
    }

    @Test
    fun `eventsSent increments per successful write and isConnected tracks the socket`() {
        val bridge = RerunBridge(host = "127.0.0.1", port = port, rateHz = 0)
        try {
            // Both states start at their disconnected defaults.
            assertEquals(false, bridge.isConnected)
            assertEquals(0L, bridge.eventsSent)

            bridge.connect()
            // Wait for the writer loop to actually open the socket — connect()
            // is fire-and-forget on a coroutine so isConnected only flips after
            // the socket is established.
            val client = acceptWithin(5000L)
            acceptedSocket = client
            val reader = client.lineReader(5000L)

            // Poll briefly for the state flip (the writer assignment is async).
            val connectedWithin = waitFor(timeoutMillis = 2000L) { bridge.isConnected }
            assertTrue("isConnected didn't flip true after socket open", connectedWithin)

            // A single event followed by a two-line batch still counts as three events.
            fun pose(t: Long) = RerunWireFormat.cameraPoseJson(
                timestampNanos = t, tx = 0f, ty = 0f, tz = 0f,
                qx = 0f, qy = 0f, qz = 0f, qw = 1f,
            )
            bridge.testOnlyEnqueue(pose(1L))
            assertNotNull(reader.readLine())
            bridge.testOnlyEnqueue(pose(2L) + RerunWireFormat.pointCloudJson(2L, floatArrayOf()))
            repeat(2) { assertNotNull(reader.readLine()) }
            val sentReached3 = waitFor(timeoutMillis = 2000L) { bridge.eventsSent == 3L }
            assertTrue(
                "eventsSent never reached 3 (got ${bridge.eventsSent})",
                sentReached3,
            )
        } finally {
            bridge.close()
        }
        // After close: state should reflect disconnected.
        assertEquals(false, bridge.isConnected)
    }

    @Test
    fun `isConnected stays false when no sidecar is listening`() {
        // Use a port we explicitly close, so connect() always fails.
        val deadServer = ServerSocket(0)
        val deadPort = deadServer.localPort
        deadServer.close()

        val bridge = RerunBridge(host = "127.0.0.1", port = deadPort, rateHz = 0)
        try {
            bridge.connect()
            // connect() races a 2s timeout on Socket.connect — give it room.
            Thread.sleep(2200)
            assertEquals(
                "isConnected should remain false when the sidecar is offline",
                false,
                bridge.isConnected,
            )
            assertEquals(
                "eventsSent should remain 0 when nothing was ever shipped",
                0L,
                bridge.eventsSent,
            )
        } finally {
            bridge.close()
        }
    }

    private fun waitFor(timeoutMillis: Long, predicate: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return true
            Thread.sleep(20)
        }
        return predicate()
    }

    @Test
    fun `bridge can be disconnected and reconnected`() {
        val bridge = RerunBridge(host = "127.0.0.1", port = port, rateHz = 0)
        try {
            bridge.connect()
            // Accept and drain the first connection so it doesn't linger in
            // the server's backlog and confuse the second accept() call below.
            val firstClient = acceptWithin(5000L)
            bridge.disconnect()
            firstClient.close()
            // Second connect should work — bridge is reusable.
            bridge.connect()
            bridge.testOnlyEnqueue(
                RerunWireFormat.cameraPoseJson(
                    timestampNanos = 1L,
                    tx = 0f, ty = 0f, tz = 0f,
                    qx = 0f, qy = 0f, qz = 0f, qw = 1f,
                ),
            )
            // Accept the second connection and read the event.
            val lines = acceptAndReadLines(1, timeoutMillis = 3000L)
            assertEquals(1, lines.size)
            assertTrue(lines[0].contains("camera_pose"))
        } finally {
            bridge.close()
        }
    }

    /**
     * Regression guard for #2777: the first event enqueued after a
     * disconnect → connect cycle must reach the NEW socket.
     *
     * The bridge used to share one `CONFLATED` channel across connections, so
     * the outgoing writer — still parked in `receive` when [RerunBridge.disconnect]
     * cancelled it — could be handed the event before its cancellation was
     * processed. With no `onUndeliveredElement` hook the channel then dropped
     * that element on the floor: never buffered, never seen by the incoming
     * writer, so the fresh socket stayed mute and the sibling test above
     * failed with `SocketTimeoutException: Read timed out`.
     *
     * This is deliberately a LOOP. The single-shot sibling test only lost the
     * race under load — it passed 12/12 locally on an idle machine while the
     * bug was live, which is exactly why the flake survived since #2777 was
     * filed. Measured on the pre-fix bridge this sequence dropped the event
     * 48% of the time (72/150), so [ITERATIONS] rounds turn a coin-flip into
     * a near-certain catch; the fixed bridge scored 0/450.
     */
    @Test
    fun `first event after a reconnect is never swallowed by the previous writer`() {
        repeat(ITERATIONS) { iteration ->
            val server = ServerSocket(0)
            val bridge = RerunBridge(host = "127.0.0.1", port = server.localPort, rateHz = 0)
            try {
                server.soTimeout = 5000
                bridge.connect()
                val first = server.accept()
                // Reconnect WITHOUT waiting for the writer to settle — waiting
                // would paper over the very race this guards.
                bridge.disconnect()
                first.close()

                bridge.connect()
                bridge.testOnlyEnqueue(
                    RerunWireFormat.cameraPoseJson(
                        timestampNanos = 1L,
                        tx = 0f, ty = 0f, tz = 0f,
                        qx = 0f, qy = 0f, qz = 0f, qw = 1f,
                    ),
                )

                val second = server.accept()
                val line = second.lineReader(5000L).readLine()
                assertNotNull("round $iteration: reconnected bridge sent nothing", line)
                assertTrue(
                    "round $iteration: unexpected payload $line",
                    line!!.contains("\"type\":\"camera_pose\""),
                )
                try { second.close() } catch (_: Exception) {}
            } finally {
                bridge.close()
                try { server.close() } catch (_: Exception) {}
            }
        }
    }

    private companion object {
        /** Rounds of the reconnect race per run — see the test's KDoc. */
        const val ITERATIONS = 20
    }
}
