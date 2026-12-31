package io.github.sceneview.ar.collaborative

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Integration tests for [CollaborativeSession] driven over two
 * [LoopbackCollaborativeTransport]s on a shared hub — no ARCore, no Android.
 *
 * ### Determinism (#2091)
 *
 * The session merges inbound messages on a background supervisor scope. These
 * tests inject a single [StandardTestDispatcher] into every session so that
 * scope, the writer loop, and the merge coroutines all run on **virtual time**
 * driven by the test's [TestScope]. After every action that triggers I/O the
 * test calls [advanceUntilIdle], which deterministically runs the whole
 * propagation chain (enqueue → writer loop → transport delivery → merge →
 * publish) to completion. No `Dispatchers.Default`, no wall-clock `withTimeout`
 * — so there is no scheduler race to flake on a loaded CI runner.
 *
 * The pose throttle waits on that same virtual clock, and the wall clock that
 * seeds node counters and stamps poses is [wallClockMs], which only moves when
 * a test moves it — no test sleeps.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CollaborativeSessionTest {

    private val sessions = mutableListOf<CollaborativeSession>()

    /** What every session reads as "now", unless a test hands it its own clock. */
    private var wallClockMs = 1_000L

    private val identity = floatArrayOf(0f, 0f, 0f, 1f)
    private val unit = floatArrayOf(1f, 1f, 1f)

    private fun at(x: Float) = floatArrayOf(x, 0f, 0f)

    @After
    fun tearDown() {
        sessions.forEach { runCatching { it.stop() } }
        sessions.clear()
    }

    /**
     * Builds a [CollaborativeSession] whose message-I/O scope runs on the
     * supplied test [dispatcher], so its coroutines are advanced by the
     * enclosing [runTest]'s virtual clock rather than a real thread pool.
     */
    private fun TestScope.session(
        transport: CollaborativeTransport,
        displayName: String,
        poseRateHz: Int = CollaborativeSession.DEFAULT_POSE_RATE_HZ,
        now: () -> Long = { wallClockMs },
    ): CollaborativeSession =
        CollaborativeSession(
            transport = transport,
            displayName = displayName,
            poseRateHz = poseRateHz,
            tag = "CollaborativeSessionTest",
            ioDispatcher = StandardTestDispatcher(testScheduler),
        ).also {
            it.epochMillis = now
            sessions.add(it)
        }

    /** A hub member that only records the lines the others send, in order. */
    private class WireProbe(hub: LoopbackCollaborativeTransport.LoopbackHub) {
        val lines = mutableListOf<String>()

        init {
            hub.join("probe").incoming { _, bytes -> lines += bytes.toString(Charsets.UTF_8) }
        }

        fun poses(): List<CollaborativeMessage.ParticipantPose> =
            lines.mapNotNull { CollaborativeWireFormat.parse(it) as? CollaborativeMessage.ParticipantPose }

        fun poseXs(): List<Float> = poses().map { it.translation[0] }

        /** Lines about placed nodes: `node` and `remove`. */
        fun nodeLines(): List<String> =
            lines.filter { "\"type\":\"node\"" in it || "\"type\":\"remove\"" in it }
    }

    @Test
    fun `hello propagates a participant to the other session`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")

        alice.start()
        bob.start()

        // Drain the full propagation chain on virtual time: each start()
        // enqueued a hello; the writer loop, transport delivery and merge
        // coroutines all run to completion here — deterministically.
        advanceUntilIdle()

        // Each side announced itself with a hello on start().
        assertTrue(bob.participants.any { it.id == "alice" })
        assertTrue(alice.participants.any { it.id == "bob" })

        assertEquals("Alice", bob.participants.first { it.id == "alice" }.displayName)
        assertEquals("Bob", alice.participants.first { it.id == "bob" }.displayName)
    }

    @Test
    fun `a new connection receives a hello without sending one`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        advanceUntilIdle() // No endpoints yet, as during Nearby discovery.

        val probe = WireProbe(hub)
        advanceUntilIdle()
        assertEquals(
            CollaborativeMessage.Hello("alice", "Alice"),
            PreClockWireFormat.parse(probe.lines.single()),
        )
    }

    @Test
    fun `a session starting after its transport connected gets the name with the first pose`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        advanceUntilIdle()

        val bob = session(hub.join("bob"), "Bob")
        advanceUntilIdle() // Alice's connection hello arrives before Bob subscribes.
        bob.start()
        alice.broadcastLocalPose(at(1f), identity)
        advanceUntilIdle()

        assertEquals("Alice", bob.participants.single().displayName)
        assertTrue(bob.participants.single().hasPose)
        assertEquals("Bob", alice.participants.single().displayName)
    }

    @Test
    fun `a session never lists itself as a participant`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        // Run any I/O the hello might trigger — it must not round-trip to self.
        advanceUntilIdle()
        assertTrue(alice.participants.none { it.id == "alice" })
    }

    @Test
    fun `pose broadcast updates the peer's participant transform`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start()
        bob.start()
        advanceUntilIdle()
        assertTrue(bob.participants.any { it.id == "alice" })

        // Feed Bob a pose as if it came from Alice (bypasses ARCore Pose).
        bob.testOnlyReceive(
            "alice",
            CollaborativeWireFormat.pose(
                peerId = "alice",
                epochMs = 500L,
                translation = floatArrayOf(1.5f, 0f, -2f),
                quaternion = floatArrayOf(0f, 0f, 0f, 1f),
            ),
        )
        advanceUntilIdle()
        assertTrue(bob.participants.firstOrNull { it.id == "alice" }?.hasPose == true)
        val alicePose = bob.participants.first { it.id == "alice" }
        assertEquals(1.5f, alicePose.translation!![0], 1e-5f)
        assertEquals(-2f, alicePose.translation!![2], 1e-5f)
    }

    @Test
    fun `placeNode broadcasts to peers and reflects locally`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start()
        bob.start()
        advanceUntilIdle()

        alice.placeNode(
            nodeKey = "robot-1",
            modelKey = "robot",
            translation = floatArrayOf(0f, 0f, -1f),
            quaternion = floatArrayOf(0f, 0f, 0f, 1f),
        )

        // The placing session reflects its own placement immediately.
        assertTrue(alice.placedNodes.any { it.nodeKey == "robot-1" })
        // The peer receives it over the transport.
        advanceUntilIdle()
        assertTrue(bob.placedNodes.any { it.nodeKey == "robot-1" })
        val node = bob.placedNodes.first { it.nodeKey == "robot-1" }
        assertEquals("robot", node.modelKey)
        assertEquals("alice", node.ownerPeerId)
    }

    @Test
    fun `shared anchor id propagates from a received anchor message`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val bob = session(hub.join("bob"), "Bob")
        bob.start()
        advanceUntilIdle()
        assertNull(bob.sharedCloudAnchorId)

        bob.testOnlyReceive(
            "alice",
            CollaborativeWireFormat.anchor("alice", "cloud-id-42", "room"),
        )
        advanceUntilIdle()
        assertEquals("cloud-id-42", bob.sharedCloudAnchorId)
    }

    @Test
    fun `bye removes the peer from participants`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start()
        bob.start()
        advanceUntilIdle()
        assertTrue(bob.participants.any { it.id == "alice" })

        alice.stop()
        advanceUntilIdle()
        assertTrue(bob.participants.none { it.id == "alice" })
    }

    @Test
    fun `start is idempotent`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        assertTrue(alice.isStarted)
        alice.start() // second call is a harmless no-op
        assertTrue(alice.isStarted)
        advanceUntilIdle()
    }

    @Test
    fun `stop flips isStarted false`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        alice.stop()
        assertFalse(alice.isStarted)
    }

    @Test
    fun `start after stop creates fresh state and reconnects`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()
        alice.placeNode("old", "chair", at(1f), identity)
        alice.testOnlyReceive(
            "bob",
            CollaborativeWireFormat.anchor("bob", "old-anchor", "room"),
        )
        advanceUntilIdle()
        assertEquals(listOf("old"), alice.placedNodes.map { it.nodeKey })
        assertEquals("old-anchor", alice.sharedCloudAnchorId)

        alice.stop()
        advanceUntilIdle()
        assertTrue(bob.participants.none { it.id == "alice" })

        alice.start()
        assertTrue(alice.isStarted)
        assertTrue(alice.placedNodes.isEmpty())
        assertTrue(alice.sharedCloudAnchorId == null)
        advanceUntilIdle()
        // Bob still holds Alice's own write. Only Alice knew the old anchor.
        assertEquals(bob.placedNodes, alice.placedNodes)
        assertEquals("alice", alice.placedNodes.single().ownerPeerId)
        assertNull(alice.sharedCloudAnchorId)
        assertEquals("Alice", bob.participants.single().displayName)
        assertEquals("Bob", alice.participants.single().displayName)
    }

    @Test
    fun `restart destroys the previous shared anchor on the lifecycle thread`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        val lifecycleThread = Thread.currentThread()
        var destroyCount = 0
        var destroyedOn: Thread? = null
        alice.testOnlySetSharedAnchorDestroyer {
            destroyCount++
            destroyedOn = Thread.currentThread()
        }

        alice.stop()
        alice.start()

        assertEquals(1, destroyCount)
        assertEquals(lifecycleThread, destroyedOn)
    }

    @Test
    fun `re-hosting the same caller anchor keeps it attached`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        val anchor = Any()
        var releaseCount = 0
        var destroyCount = 0

        assertTrue(
            alice.testOnlyHostSharedAnchor(
                anchorIdentity = anchor,
                onRelease = { releaseCount++ },
                onDestroy = { destroyCount++ },
            ),
        )
        assertFalse(
            alice.testOnlyHostSharedAnchor(
                anchorIdentity = anchor,
                onRelease = { releaseCount++ },
                onDestroy = { destroyCount++ },
            ),
        )

        assertEquals(0, releaseCount)
        assertEquals(0, destroyCount)
    }

    @Test
    fun `a failed retry keeps the shared frame on the same anchor`() = runTest {
        val alice = session(LoopbackCollaborativeTransport.LoopbackHub().join("alice"), "Alice")
        alice.start()
        val anchor = Any()
        alice.testOnlyHostSharedAnchor(anchor)
        alice.testOnlyCaptureHostedCompletion()("room")
        alice.testOnlyHostSharedAnchor(anchor)
        assertTrue(alice.testOnlyCaptureHostedCompletion()(null))
        assertTrue(alice.testOnlyHasSharedFrame)
        assertEquals("room", alice.sharedCloudAnchorId)
    }

    @Test
    fun `a failed host on another anchor does not inherit the shared frame`() = runTest {
        val alice = session(LoopbackCollaborativeTransport.LoopbackHub().join("alice"), "Alice")
        alice.start()
        alice.testOnlyHostSharedAnchor(Any())
        alice.testOnlyCaptureHostedCompletion()("room")
        val stale = alice.testOnlyCaptureHostedCompletion()
        alice.testOnlyHostSharedAnchor(Any())
        val replacement = alice.testOnlyCaptureHostedCompletion()
        assertFalse(stale("late"))
        assertTrue(replacement(null))
        assertFalse(alice.testOnlyHasSharedFrame)
        assertEquals("room", alice.sharedCloudAnchorId)
    }

    @Test
    fun `a second host on the same anchor silences the first callback`() = runTest {
        val alice = session(LoopbackCollaborativeTransport.LoopbackHub().join("alice"), "Alice")
        alice.start()
        alice.testOnlyHostSharedAnchor(Any())
        val stale = alice.testOnlyCaptureHostedCompletion()
        val current = alice.testOnlyCaptureHostedCompletion()
        assertFalse(stale("old"))
        assertNull(alice.sharedCloudAnchorId)
        assertTrue(current("new"))
        assertEquals("new", alice.sharedCloudAnchorId)
    }

    @Test
    fun `resolve silences the pending host callback`() = runTest {
        val alice = session(LoopbackCollaborativeTransport.LoopbackHub().join("alice"), "Alice")
        alice.start()
        val stale = alice.testOnlyCaptureHostedCompletion()
        val resolve = alice.testOnlyCaptureResolvedCompletion()
        assertFalse(stale("old"))
        assertNull(alice.sharedCloudAnchorId)
        resolve("new")
        assertEquals("new", alice.sharedCloudAnchorId)
    }

    @Test
    fun `resolve replacement destroys the previous session-owned node`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        var oldDestroyCount = 0

        alice.testOnlyResolveSharedAnchor(
            anchorIdentity = Any(),
            onDestroy = { oldDestroyCount++ },
        )
        alice.testOnlyResolveSharedAnchor(
            anchorIdentity = Any(),
        )

        assertEquals(1, oldDestroyCount)
    }

    @Test
    fun `restart preserves observed counters per node key`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice", now = { 1_000L })
        alice.start()

        alice.testOnlyReceive(
            "bob",
            CollaborativeWireFormat.node(
                "bob", "kept", "lamp", at(2f), identity, unit, logicalClock = 61_000L,
            ),
        )
        alice.testOnlyReceive(
            "bob",
            CollaborativeWireFormat.node(
                "bob", "unrelated", "lamp", at(4f), identity, unit, logicalClock = 81_000L,
            ),
        )
        advanceUntilIdle()
        alice.placeNode("kept", "chair", at(1f), identity)
        advanceUntilIdle()

        alice.stop()
        alice.start()
        alice.placeNode("kept", "sofa", at(3f), identity)
        alice.placeNode("fresh", "table", at(5f), identity)
        advanceUntilIdle()

        val counters = probe.nodeLines().associate {
            val node = CollaborativeWireFormat.parse(it) as CollaborativeMessage.NodeState
            node.nodeKey to node.logicalClock
        }
        assertEquals(61_002L, counters["kept"])
        assertEquals(1_000L, counters["fresh"])
    }

    @Test
    fun `restart clock high-water cache is capped`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()

        repeat(CollaborativeState.MAX_NODES + 1) { index ->
            alice.testOnlyReceive(
                "bob",
                CollaborativeWireFormat.remove(
                    "bob",
                    "unknown-$index",
                    logicalClock = 1_000L + index,
                ),
            )
        }
        advanceUntilIdle()

        assertEquals(CollaborativeState.MAX_NODES, alice.testOnlyNodeClockHighWaterSize)
    }

    @Test
    fun `node mutations captured before restart cannot change the new runtime`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        advanceUntilIdle()

        val placementCaptured = CountDownLatch(1)
        val resumePlacement = CountDownLatch(1)
        val stalePlacement = Thread {
            alice.testOnlyPlaceNode("stale", "chair", at(1f), identity) {
                placementCaptured.countDown()
                check(resumePlacement.await(5, TimeUnit.SECONDS))
            }
        }
        stalePlacement.start()
        assertTrue(placementCaptured.await(5, TimeUnit.SECONDS))
        alice.stop()
        alice.start()
        resumePlacement.countDown()
        stalePlacement.join(5_000L)
        assertFalse(stalePlacement.isAlive)
        assertTrue(alice.placedNodes.isEmpty())

        alice.placeNode("fresh", "lamp", at(2f), identity)
        val removalCaptured = CountDownLatch(1)
        val resumeRemoval = CountDownLatch(1)
        val staleRemoval = Thread {
            alice.testOnlyRemoveNode("fresh") {
                removalCaptured.countDown()
                check(resumeRemoval.await(5, TimeUnit.SECONDS))
            }
        }
        staleRemoval.start()
        assertTrue(removalCaptured.await(5, TimeUnit.SECONDS))
        alice.stop()
        alice.start()
        alice.placeNode("fresh", "sofa", at(3f), identity)
        resumeRemoval.countDown()
        staleRemoval.join(5_000L)
        assertFalse(staleRemoval.isAlive)
        advanceUntilIdle()

        assertEquals("sofa", alice.placedNodes.single().modelKey)
        assertTrue(probe.nodeLines().none { "\"node\":\"stale\"" in it })
        assertTrue(probe.nodeLines().none { "\"type\":\"remove\"" in it })
    }

    @Test
    fun `a writer from a stopped runtime cannot send an anchor after restart`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        advanceUntilIdle()

        alice.testOnlyCaptureHostedCompletion()("anchor-a")
        val staleSend = checkNotNull(alice.testOnlyTakeNextOutboundSend())

        alice.stop()
        alice.start()
        alice.testOnlyCaptureHostedCompletion()("anchor-b")
        assertFalse(staleSend())
        advanceUntilIdle()

        val anchors = probe.lines.mapNotNull {
            CollaborativeWireFormat.parse(it) as? CollaborativeMessage.SharedAnchor
        }
        assertEquals(listOf("anchor-b"), anchors.map { it.cloudAnchorId })
    }

    @Test
    fun `a roster update from a stopped runtime cannot clear restarted participants`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        alice.testOnlyReceive("bob", CollaborativeWireFormat.hello("bob", "Bob"))
        advanceUntilIdle()
        assertTrue(alice.participants.any { it.id == "bob" })

        val staleEmptyRoster = alice.testOnlyCapturePeerRosterUpdate(emptySet())
        alice.stop()
        alice.start()
        alice.testOnlyReceive("carol", CollaborativeWireFormat.hello("carol", "Carol"))
        advanceUntilIdle()
        assertTrue(alice.participants.any { it.id == "carol" })

        staleEmptyRoster()
        assertTrue(alice.participants.any { it.id == "carol" })
    }

    @Test
    fun `a host completion captured before restart cannot change the new runtime`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        advanceUntilIdle()
        val staleCompletion = alice.testOnlyCaptureHostedCompletion()

        alice.stop()
        alice.start()
        staleCompletion("old-generation-anchor")
        advanceUntilIdle()

        assertNull(alice.sharedCloudAnchorId)
        assertTrue(probe.lines.none { "\"type\":\"anchor\"" in it })
    }

    @Test
    fun `a resolve completion captured before restart cannot change the new runtime`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        var destroyed = false
        val staleCompletion = alice.testOnlyCaptureResolvedCompletion { destroyed = true }

        alice.stop()
        alice.start()
        staleCompletion("old-generation-anchor")

        assertNull(alice.sharedCloudAnchorId)
        assertNull(alice.testOnlyStateAnchorId)
        assertTrue(destroyed)
    }

    @Test
    fun `a successful resolve records the anchor in collaborative state`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()

        alice.testOnlyCaptureResolvedCompletion()("resolved-anchor")

        assertEquals("resolved-anchor", alice.sharedCloudAnchorId)
        assertEquals("resolved-anchor", alice.testOnlyStateAnchorId)
    }

    @Test
    fun `a stale pose publisher cannot latch the restarted runtime`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice", poseRateHz = 10)
        alice.start()
        advanceUntilIdle()

        val capturedOldRuntime = CountDownLatch(1)
        val resumeOldPublisher = CountDownLatch(1)
        val stalePublisher = Thread {
            alice.testOnlyBroadcastLocalPose(at(1f), identity) {
                capturedOldRuntime.countDown()
                check(resumeOldPublisher.await(5, TimeUnit.SECONDS))
            }
        }
        stalePublisher.start()
        assertTrue(capturedOldRuntime.await(5, TimeUnit.SECONDS))

        alice.stop()
        alice.start()
        resumeOldPublisher.countDown()
        stalePublisher.join(5_000L)
        assertFalse(stalePublisher.isAlive)

        alice.broadcastLocalPose(at(2f), identity)
        runCurrent()

        assertTrue(probe.poseXs().contains(2f))
    }

    @Test
    fun `last-writer-wins across two peers for the same node key`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()

        carol.testOnlyReceive(
            "alice",
            CollaborativeWireFormat.node(
                "alice", "shared-cube", "cube",
                floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(1f, 1f, 1f),
            ),
        )
        advanceUntilIdle()
        assertTrue(carol.placedNodes.any { it.nodeKey == "shared-cube" })

        carol.testOnlyReceive(
            "bob",
            CollaborativeWireFormat.node(
                "bob", "shared-cube", "cube",
                floatArrayOf(9f, 9f, 9f), floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(3f, 3f, 3f),
            ),
        )
        advanceUntilIdle()
        assertEquals(
            "bob",
            carol.placedNodes.firstOrNull { it.nodeKey == "shared-cube" }?.ownerPeerId,
        )
        val node = carol.placedNodes.first { it.nodeKey == "shared-cube" }
        assertEquals(9f, node.translation[0], 1e-5f)
        assertEquals(3f, node.scale[0], 1e-5f)
    }

    // ── Delivery and local re-placement ───────────────────────────────────

    @Test
    fun `two placements made back to back both reach the peer`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        // No advance between the two: the writer has not drained the first
        // line yet. A single conflated outbox dropped it.
        alice.placeNode("a", "chair", floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f))
        alice.placeNode("b", "lamp", floatArrayOf(2f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f))
        advanceUntilIdle()

        assertEquals(setOf("a", "b"), bob.placedNodes.map { it.nodeKey }.toSet())
    }

    @Test
    fun `a placement made right after start does not drop the hello`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        bob.start()
        alice.start()
        alice.placeNode("a", "chair", floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f))
        advanceUntilIdle()

        assertEquals("Alice", bob.participants.first { it.id == "alice" }.displayName)
        assertEquals(listOf("a"), bob.placedNodes.map { it.nodeKey })
    }

    @Test
    fun `re-placing a key a peer placed first shows locally and reaches the peer`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        alice.placeNode("k", "chair", floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f))
        advanceUntilIdle()
        assertEquals("alice", bob.placedNodes.single().ownerPeerId)

        // Bob moves the node Alice placed. His own view must show his write at
        // once — the copy received from Alice used to keep shadowing it.
        bob.placeNode("k", "lamp", floatArrayOf(5f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f))
        val bobView = bob.placedNodes.single()
        assertEquals("bob", bobView.ownerPeerId)
        assertEquals("lamp", bobView.modelKey)
        assertEquals(5f, bobView.translation[0], 1e-6f)

        advanceUntilIdle()
        val aliceView = alice.placedNodes.single()
        assertEquals("bob", aliceView.ownerPeerId)
        assertEquals(5f, aliceView.translation[0], 1e-6f)
        // Both devices converge, and Bob's view was not rolled back.
        assertEquals("bob", bob.placedNodes.single().ownerPeerId)
    }

    // ── Order of writes to one key (#4384) ────────────────────────────────

    @Test
    fun `simultaneous writes to one key converge on both sessions`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        // Same instant, and neither has heard of the other's write: each
        // applies its own first and the peer's second — opposite orders.
        alice.placeNode("shared", "chair", at(1f), identity)
        bob.placeNode("shared", "lamp", at(2f), identity)
        assertEquals("alice", alice.placedNodes.single().ownerPeerId)
        assertEquals("bob", bob.placedNodes.single().ownerPeerId)
        advanceUntilIdle()

        // Equal counters: the greater peer id wins, on both.
        assertEquals("bob", alice.placedNodes.single().ownerPeerId)
        assertEquals("lamp", alice.placedNodes.single().modelKey)
        assertEquals(alice.placedNodes, bob.placedNodes)
    }

    @Test
    fun `three simultaneous writes and a bystander end on the same node`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        val carol = session(hub.join("carol"), "Carol")
        val dave = session(hub.join("dave"), "Dave")
        listOf(alice, bob, carol, dave).forEach { it.start() }
        advanceUntilIdle()

        carol.placeNode("shared", "sofa", at(3f), identity)
        alice.placeNode("shared", "chair", at(1f), identity)
        bob.placeNode("shared", "lamp", at(2f), identity)
        advanceUntilIdle()

        assertEquals("carol", dave.placedNodes.single().ownerPeerId)
        assertEquals(dave.placedNodes, alice.placedNodes)
        assertEquals(dave.placedNodes, bob.placedNodes)
        assertEquals(dave.placedNodes, carol.placedNodes)
    }

    @Test
    fun `the same lines delivered in opposite orders leave two sessions in the same state`() = runTest {
        val first = session(LoopbackCollaborativeTransport.LoopbackHub().join("carol"), "Carol")
        val second = session(LoopbackCollaborativeTransport.LoopbackHub().join("carol"), "Carol")
        first.start(); second.start()

        val lines = listOf(
            "alice" to CollaborativeWireFormat.node("alice", "k", "chair", at(1f), identity, unit, 7L),
            "bob" to CollaborativeWireFormat.node("bob", "k", "lamp", at(2f), identity, unit, 7L),
            "alice" to CollaborativeWireFormat.remove("alice", "k", 8L),
            "bob" to CollaborativeWireFormat.node("bob", "k", "lamp", at(4f), identity, unit, 9L),
            "alice" to CollaborativeWireFormat.node("alice", "gone", "chair", at(5f), identity, unit, 3L),
            "bob" to CollaborativeWireFormat.remove("bob", "gone", 4L),
        )
        lines.forEach { (peer, line) -> first.testOnlyReceive(peer, line) }
        lines.asReversed().forEach { (peer, line) -> second.testOnlyReceive(peer, line) }
        advanceUntilIdle()

        val node = first.placedNodes.single()
        assertEquals("k", node.nodeKey)
        assertEquals("bob", node.ownerPeerId)
        assertEquals(4f, node.translation[0], 0f)
        assertEquals(first.placedNodes, second.placedNodes)
    }

    @Test
    fun `a write made after receiving one wins, even from a device whose clock is behind`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        // Alice's wall clock is four seconds behind Bob's.
        val alice = session(hub.join("alice"), "Alice", now = { 1_000L })
        val bob = session(hub.join("bob"), "Bob", now = { 5_000L })
        alice.start(); bob.start()
        advanceUntilIdle()

        bob.placeNode("k", "lamp", at(2f), identity)
        advanceUntilIdle()
        assertEquals("bob", alice.placedNodes.single().ownerPeerId)

        // Alice has seen Bob's write: hers follows it, whatever her clock says.
        alice.placeNode("k", "chair", at(1f), identity)
        assertEquals("alice", alice.placedNodes.single().ownerPeerId)
        advanceUntilIdle()

        assertEquals("alice", bob.placedNodes.single().ownerPeerId)
        assertEquals(1f, bob.placedNodes.single().translation[0], 0f)
        assertEquals(alice.placedNodes, bob.placedNodes)
    }

    @Test
    fun `a device that joins late still moves a node written many times before it joined`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()
        repeat(50) { i ->
            alice.placeNode("k", "chair", at(i.toFloat()), identity)
            advanceUntilIdle()
        }

        // Even with a slow clock Dave must learn the last counter, not just the transform.
        val dave = session(hub.join("dave"), "Dave", now = { 1L })
        dave.start()
        advanceUntilIdle()
        assertEquals(alice.placedNodes, dave.placedNodes)

        dave.placeNode("k", "lamp", at(99f), identity)
        advanceUntilIdle()

        assertEquals("dave", alice.placedNodes.single().ownerPeerId)
        assertEquals(99f, alice.placedNodes.single().translation[0], 0f)
        assertEquals(alice.placedNodes, bob.placedNodes)
        assertEquals(alice.placedNodes, dave.placedNodes)
    }

    // Hold only the history on this link. Real hellos, drags and removals keep flowing.
    private class DelayedReplay(
        private val link: CollaborativeTransport,
        private val from: String? = null,
    ) : CollaborativeTransport by link {
        val held = mutableListOf<Pair<String, String>>()

        override fun incoming(handler: (String, ByteArray) -> Unit): AutoCloseable =
            link.incoming { peer, bytes ->
                val line = bytes.toString(Charsets.UTF_8)
                if ((from == null || from == peer) && "\"type\":\"replay\"" in line) {
                    held += peer to line
                } else {
                    handler(peer, bytes)
                }
            }

        fun deliverTo(session: CollaborativeSession, include: (CollaborativeMessage) -> Boolean) {
            for ((peer, line) in held) {
                val request = checkNotNull(CollaborativeWireFormat.syncId(line))
                val write = checkNotNull(CollaborativeWireFormat.parseReplay(line, peer, request))
                if (include(write)) session.testOnlyReceive(peer, line)
            }
        }
    }

    @Test
    fun `two joiners converge even when duplicate history arrives after a drag and removal`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()
        alice.testOnlyCaptureHostedCompletion()("first")
        alice.placeNode("drag", "chair", at(1f), identity)
        bob.placeNode("gone", "lamp", at(2f), identity)
        val position = at(3f)
        bob.placeNode("kept", "table", position, identity, floatArrayOf(2f, 3f, 4f))
        position[0] = 4f // Reusing a pose buffer must not change a past write.
        advanceUntilIdle()

        val delayed = DelayedReplay(hub.join("carol"))
        val carol = session(delayed, "Carol")
        val dave = session(hub.join("dave"), "Dave")
        carol.start(); dave.start()
        advanceUntilIdle()
        assertEquals("first", dave.sharedCloudAnchorId)
        assertNull(dave.sharedAnchorNode) // Learning an id does not resolve it.
        assertEquals(3, dave.placedNodes.size)
        assertTrue(carol.placedNodes.isEmpty())

        bob.placeNode("drag", "chair", at(9f), identity)
        alice.removeNode("gone")
        alice.testOnlyCaptureHostedCompletion()("second")
        advanceUntilIdle()
        assertEquals(9f, carol.placedNodes.single().translation[0], 0f)
        repeat(2) {
            delayed.held.asReversed().forEach { (peer, line) -> carol.testOnlyReceive(peer, line) }
        }
        advanceUntilIdle()
        val expected = alice.placedNodes.associateBy { it.nodeKey }
        assertEquals(setOf("drag", "kept"), expected.keys)
        assertEquals(3f, expected.getValue("kept").translation[0], 0f)
        for (peer in listOf(bob, carol, dave)) {
            assertEquals(expected, peer.placedNodes.associateBy { it.nodeKey })
            assertEquals("second", peer.sharedCloudAnchorId)
        }
    }

    @Test
    fun `a remaining peer supplies the original writes when the host disconnects mid replay`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val host = hub.join("alice")
        val alice = session(host, "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()
        alice.testOnlyCaptureHostedCompletion()("room")
        repeat(5) { alice.placeNode("k$it", "chair", at(it.toFloat()), identity) }
        advanceUntilIdle()

        val link = hub.join("carol")
        var received = 0
        link.incoming { peer, bytes ->
            if (peer == "alice" && "\"type\":\"replay\"" in bytes.toString(Charsets.UTF_8)) {
                received++
                if (received == 3) host.close()
            }
        }
        val carol = session(link, "Carol")
        advanceUntilIdle() // Connection hellos predate Carol's subscription.
        carol.start()
        advanceUntilIdle()
        assertEquals(3, received)
        assertEquals("room", carol.sharedCloudAnchorId)
        assertEquals(5, carol.placedNodes.size)
        assertEquals(bob.placedNodes.associateBy { it.nodeKey }, carol.placedNodes.associateBy { it.nodeKey })
        assertTrue(carol.placedNodes.all { it.ownerPeerId == "alice" })
    }

    @Test
    fun `simultaneous joiners fill each other's gaps even after the only holder disconnects`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val host = hub.join("alice")
        val alice = session(host, "Alice")
        alice.start()
        alice.testOnlyCaptureHostedCompletion()("room")
        alice.placeNode("left", "chair", at(1f), identity)
        alice.placeNode("right", "lamp", at(2f), identity)
        alice.placeNode("gone", "sofa", at(3f), identity)
        alice.removeNode("gone")
        advanceUntilIdle()

        val first = DelayedReplay(hub.join("bob"), from = "alice")
        val second = DelayedReplay(hub.join("carol"), from = "alice")
        val bob = session(first, "Bob")
        val carol = session(second, "Carol")
        bob.start()
        carol.start()
        advanceUntilIdle() // Both answered the other's hello while still empty.
        assertTrue(bob.placedNodes.isEmpty() && carol.placedNodes.isEmpty())

        // Only Bob received the anchor, removal and left object. Only Carol
        // received the right object. The disconnect overtakes the last payload.
        first.deliverTo(bob) { it !is CollaborativeMessage.NodeState || it.nodeKey == "left" }
        advanceUntilIdle()
        assertEquals("left", bob.placedNodes.single().nodeKey)
        assertTrue(carol.placedNodes.isEmpty())
        host.close()
        advanceUntilIdle()
        second.deliverTo(carol) { it is CollaborativeMessage.NodeState && it.nodeKey == "right" }
        advanceUntilIdle()
        val expected = alice.placedNodes.associateBy { it.nodeKey }
        for (peer in listOf(bob, carol)) {
            assertEquals(expected, peer.placedNodes.associateBy { it.nodeKey })
            assertEquals("room", peer.sharedCloudAnchorId)
            assertNull(peer.sharedAnchorNode)
        }

        // A removal learned before the object itself changed no visible list.
        carol.testOnlyReceive(
            "alice", CollaborativeWireFormat.node("alice", "gone", "sofa", at(3f), identity, unit, wallClockMs),
        )
        advanceUntilIdle()
        assertEquals(expected, carol.placedNodes.associateBy { it.nodeKey })
    }

    @Test
    fun `a departing writer's last edits reach a joiner even if only one link got them`() = runTest {
        for (disconnect in listOf(false, true)) {
            val hub = LoopbackCollaborativeTransport.LoopbackHub()
            val host = hub.join("alice")
            val alice = session(host, "Alice")
            val bob = session(hub.join("bob"), "Bob")
            alice.start()
            bob.start()
            alice.placeNode("lamp", "lamp", at(1f), identity)
            alice.placeNode("chair", "chair", at(2f), identity)
            advanceUntilIdle()
            val link = DelayedReplay(hub.join("carol"))
            val carol = session(link, "Carol")
            carol.start()
            advanceUntilIdle()
            assertTrue(link.held.isNotEmpty())

            // Alice's last live broadcasts reached Bob only. Her departure
            // races the move through Bob's inbox.
            bob.testOnlyReceive("alice", CollaborativeWireFormat.remove("alice", "lamp", 1_001L))
            advanceUntilIdle()
            if (disconnect) host.close() else alice.stop()
            advanceUntilIdle()
            if (disconnect) {
                // Even a hello still queued on this link must not make Bob
                // wait for a second disconnect before forwarding the move.
                bob.testOnlyReceive("alice", CollaborativeWireFormat.hello("alice", "Alice", "a".repeat(36)))
            }
            bob.testOnlyReceive(
                "alice", CollaborativeWireFormat.node("alice", "chair", "chair", at(4f), identity, unit, 1_001L),
            )
            advanceUntilIdle()
            link.held.asReversed().forEach { (peer, line) -> carol.testOnlyReceive(peer, line) }
            advanceUntilIdle()
            assertTrue(bob.participants.none { it.id == "alice" })
            assertEquals("chair", bob.placedNodes.single().nodeKey)
            assertEquals(4f, bob.placedNodes.single().translation[0], 0f)
            assertEquals(bob.placedNodes, carol.placedNodes)
        }
    }

    @Test
    fun `a bye followed by link loss repeats only the departing sender's winning writes once`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val source = hub.join("alice")
        val waiting = hub.join("carol")
        val old = hub.join("old")
        val bob = session(hub.join("bob"), "Bob")
        bob.start()
        advanceUntilIdle()
        val bobId = checkNotNull(CollaborativeWireFormat.syncId(probe.lines.single()))
        val carolId = "c".repeat(36)
        val hello = CollaborativeWireFormat.hello("carol", "Carol", carolId).toByteArray()
        waiting.send(hello)
        waiting.send(hello)
        source.send(CollaborativeWireFormat.hello("alice", "Alice", "a".repeat(36)).toByteArray())
        old.send(PreClockWireFormat.hello("old", "Old").toByteArray())
        advanceUntilIdle()
        bob.placeNode("local", "lamp", at(0f), identity)
        old.send(PreClockWireFormat.node("old", "legacy", "chair", at(1f), identity, unit).toByteArray())
        advanceUntilIdle()
        probe.lines.clear()

        // Same clock, stronger original writer. Neither removal changes Bob's list.
        bob.testOnlyReceive("alice", CollaborativeWireFormat.remove("alice", "gone", 7L))
        val winner = CollaborativeMessage.NodeRemoval("zoe", "gone", 7L)
        val replay = CollaborativeWireFormat.replay("alice", bobId, winner)
        bob.testOnlyReceive("mallory", replay)
        repeat(3) { bob.testOnlyReceive("alice", replay) }
        bob.testOnlyReceive("alice", CollaborativeWireFormat.replay("alice", bobId, winner.copy(logicalClock = 6L)))
        advanceUntilIdle()
        assertTrue(probe.lines.isEmpty()) // No echoes while the link is up.
        bob.testOnlyReceive("alice", CollaborativeWireFormat.bye("alice"))
        advanceUntilIdle()
        source.close()
        advanceUntilIdle()
        val reply = probe.lines.single()
        assertEquals(winner, CollaborativeWireFormat.parseReplay(reply, "bob", carolId))
        assertNull(PreClockWireFormat.parse(reply))

        waiting.send(CollaborativeWireFormat.bye("carol").toByteArray())
        advanceUntilIdle()
        probe.lines.clear()
        bob.testOnlyReceive("alice", CollaborativeWireFormat.replay("alice", bobId, winner.copy(logicalClock = 8L)))
        advanceUntilIdle()
        assertTrue(probe.lines.isEmpty())
    }

    @Test
    fun `Carol reconnects with the same sync ID while Alice replays Dave's writes`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val dave = hub.join("dave")
        val carol = hub.join("carol")
        val observer = hub.join("observer")
        val id = "c".repeat(36)
        val hello = CollaborativeWireFormat.hello("carol", "Carol", id).toByteArray()
        alice.start()
        carol.send(hello)
        dave.send(CollaborativeWireFormat.hello("dave", "Dave", "d".repeat(36)).toByteArray())
        repeat(10) {
            dave.send(CollaborativeWireFormat.node("dave", "k$it", "lamp", at(1f), identity, unit, 1L).toByteArray())
        }
        advanceUntilIdle()

        var lines = 0
        val received = mutableListOf<String>()
        observer.incoming { peer, bytes ->
            if (peer == "alice" && "\"type\":\"replay\"" in bytes.decodeToString()) {
                when (++lines) {
                    1 -> {
                        carol.close()
                        alice.placeNode("missed", "chair", at(2f), identity)
                    }
                    5 -> {
                        val back = hub.join("carol")
                        back.incoming { _, line -> received += line.decodeToString() }
                        back.send(hello)
                    }
                }
            }
        }
        dave.close()
        advanceUntilIdle()
        val history = received.mapNotNull { CollaborativeWireFormat.parseReplay(it, "alice", id) }
        assertEquals(1, history.filterIsInstance<CollaborativeMessage.NodeState>().count { it.nodeKey == "missed" })
    }

    @Test
    fun `a stale roster or a bye alone lets the same request catch up again`() = runTest {
        for (bye in listOf(false, true)) {
            val hub = LoopbackCollaborativeTransport.LoopbackHub()
            val alice = session(hub.join("alice"), "Alice")
            val carol = hub.join("carol")
            val id = "c".repeat(36)
            val hello = CollaborativeWireFormat.hello("carol", "Carol", id).toByteArray()
            alice.start()
            carol.send(hello)
            advanceUntilIdle()
            if (bye) {
                carol.send(CollaborativeWireFormat.bye("carol").toByteArray())
            } else {
                alice.testOnlyCapturePeerRosterUpdate(emptySet())()
                assertEquals("carol", alice.participants.single().id)
            }
            alice.placeNode("missed", "lamp", at(1f), identity)
            advanceUntilIdle()
            val replies = mutableListOf<CollaborativeMessage>()
            carol.incoming { peer, line ->
                CollaborativeWireFormat.parseReplay(line.decodeToString(), peer, id)?.let { replies.add(it) }
            }
            carol.send(hello)
            carol.send(hello)
            advanceUntilIdle()
            assertEquals("missed", (replies.single() as CollaborativeMessage.NodeState).nodeKey)
        }
    }

    @Test
    fun `a returning hello merged before the stale roster still gets the missed write`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val carol = hub.join("carol")
        val id = "c".repeat(36)
        val hello = CollaborativeWireFormat.hello("carol", "Carol", id).toByteArray()
        alice.start()
        carol.send(hello)
        advanceUntilIdle()
        val gap = alice.testOnlyCapturePeerRosterUpdate(emptySet())
        alice.placeNode("missed", "lamp", at(1f), identity)
        advanceUntilIdle()
        val replies = mutableListOf<String>()
        carol.incoming { _, line -> replies += line.decodeToString() }
        carol.send(hello)
        advanceUntilIdle()
        gap()
        advanceUntilIdle()
        val write = CollaborativeWireFormat.parseReplay(replies.single(), "alice", id)
        assertEquals("missed", (write as CollaborativeMessage.NodeState).nodeKey)
    }

    @Test
    fun `an overflowing replay queue catches up the newest request`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val carol = hub.join("carol")
        alice.start()
        alice.placeNode("lamp", "lamp", at(1f), identity)
        advanceUntilIdle()
        val replies = mutableListOf<String>()
        carol.incoming { _, line -> replies += line.decodeToString() }
        val last = CollaborativeState.MAX_PARTICIPANTS + 5
        for (i in 0..last) {
            val request = i.toString().padStart(36, '0')
            carol.send(CollaborativeWireFormat.hello("carol", "Carol", request).toByteArray())
        }
        advanceUntilIdle()
        val latest = last.toString().padStart(36, '0')
        val writes = replies.mapNotNull { CollaborativeWireFormat.parseReplay(it, "alice", latest) }
        assertEquals("lamp", (writes.single() as CollaborativeMessage.NodeState).nodeKey)
    }

    @Test
    fun `stop cuts off a replay and discards queued replies before restart`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val carol = hub.join("carol")
        alice.start()
        repeat(3) { alice.placeNode("k$it", "lamp", at(1f), identity) }
        advanceUntilIdle()
        var lines = 0
        carol.incoming { _, line ->
            if ("\"type\":\"replay\"" in line.decodeToString() && ++lines == 1) {
                alice.stop()
                alice.start()
            }
        }
        for (id in listOf("c".repeat(36), "d".repeat(36))) {
            carol.send(CollaborativeWireFormat.hello("carol", "Carol", id).toByteArray())
        }
        advanceUntilIdle()
        assertEquals(1, lines)
    }

    @Test
    fun `four up-to-date survivors send twelve lines per host write on departure`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val link = hub.join("host")
        val host = session(link, "Host")
        val links = List(4) { hub.join("peer$it") }
        val remaining = links.map { session(it, it.localPeerId) }
        host.start()
        remaining.forEach { it.start() }
        advanceUntilIdle()
        host.testOnlyCaptureHostedCompletion()("room")
        host.placeNode("lamp", "lamp", at(1f), identity)
        advanceUntilIdle()
        for (peer in remaining) {
            assertEquals("room", peer.sharedCloudAnchorId)
            assertEquals("lamp", peer.placedNodes.single().nodeKey)
        }

        // Count each broadcast once at the next phone around the ring.
        val sent = IntArray(4)
        links.forEachIndexed { index, sender ->
            links[(index + 1) % links.size].incoming { from, _ ->
                if (from == sender.localPeerId) sent[index]++
            }
        }
        link.close()
        advanceUntilIdle()
        // No acknowledgements. Each phone sends both writes to three requesters.
        assertEquals(listOf(6, 6, 6, 6), sent.toList())
        assertEquals(24, sent.sum())
    }

    @Test
    fun `resolving a replayed anchor cannot roll back a newer live anchor`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        alice.testOnlyCaptureHostedCompletion()("first")
        advanceUntilIdle()
        val bob = session(hub.join("bob"), "Bob")
        bob.start()
        advanceUntilIdle()
        assertEquals("first", bob.sharedCloudAnchorId)
        var destroyed = 0
        val finish = bob.testOnlyCaptureResolvedCompletion { destroyed++ }
        alice.testOnlyCaptureHostedCompletion()("second")
        advanceUntilIdle()
        finish("first")
        assertEquals("second", bob.sharedCloudAnchorId)
        assertEquals("second", bob.testOnlyStateAnchorId)
        assertEquals(1, destroyed)
    }

    @Test
    fun `a relayed removal beats a delayed placement even after the remover left`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        alice.placeNode("k", "lamp", at(1f), identity)
        advanceUntilIdle()
        bob.testOnlyCaptureHostedCompletion()("room")
        bob.removeNode("k")
        advanceUntilIdle()
        bob.stop()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        advanceUntilIdle()
        assertEquals("room", carol.sharedCloudAnchorId)
        assertNull(carol.sharedAnchorNode)

        // The original remover (bob) beats ann on a tie. The relay (alice) would lose.
        carol.testOnlyReceive(
            "ann", CollaborativeWireFormat.node("ann", "k", "lamp", at(2f), identity, unit, 1_001L),
        )
        advanceUntilIdle()
        assertTrue(carol.placedNodes.isEmpty())
        carol.placeNode("k", "lamp", at(3f), identity)
        advanceUntilIdle()
        assertEquals(carol.placedNodes, alice.placedNodes)
    }

    @Test
    fun `only the requesting session accepts a reply from its actual sender`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        alice.testOnlyCaptureHostedCompletion()("room")
        alice.placeNode("k", "lamp", at(1f), identity)
        advanceUntilIdle()
        val link = DelayedReplay(hub.join("bob"))
        val bob = session(link, "Bob")
        bob.start()
        advanceUntilIdle()
        assertEquals(2, link.held.size)
        link.held.forEach { (_, line) -> bob.testOnlyReceive("mallory", line) }
        advanceUntilIdle()
        assertNull(bob.sharedCloudAnchorId)
        assertTrue(bob.placedNodes.isEmpty())

        alice.stop()
        bob.stop(); bob.start()
        link.held.forEach { (peer, line) -> bob.testOnlyReceive(peer, line) }
        advanceUntilIdle()
        assertNull(bob.sharedCloudAnchorId)
        assertTrue(bob.placedNodes.isEmpty())
    }

    @Test
    fun `old readers ignore history and still receive live writes`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val old = hub.join("old")
        val previous = hub.join("previous")
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        old.send(PreClockWireFormat.hello("old", "Old").toByteArray())
        old.send(PreClockWireFormat.node("old", "legacy", "chair", at(2f), identity, unit).toByteArray())
        previous.send(CollaborativeWireFormat.hello("previous", "Previous").toByteArray())
        previous.send(
            CollaborativeWireFormat.node("previous", "k", "lamp", at(1f), identity, unit, 1_000L).toByteArray(),
        )
        advanceUntilIdle()
        assertEquals(2, alice.placedNodes.size)
        assertTrue(probe.lines.none { "\"type\":\"replay\"" in it })
        probe.lines.clear()
        val bob = session(hub.join("bob"), "Bob")
        bob.start()
        advanceUntilIdle()
        assertEquals("k", bob.placedNodes.single().nodeKey)
        assertEquals("previous", bob.placedNodes.single().ownerPeerId)
        // The public decoder understands the same types as 4.85. The frozen one is 4.53.0.
        val history = probe.lines.filter { "\"type\":\"replay\"" in it }
        assertTrue(history.isNotEmpty())
        assertTrue(history.all { PreClockWireFormat.parse(it) == null })
        assertTrue(history.all { CollaborativeWireFormat.parse(it) == null })
        alice.placeNode("k", "lamp", at(3f), identity)
        advanceUntilIdle()
        val live = probe.nodeLines().single()
        assertTrue(PreClockWireFormat.parse(live) is CollaborativeMessage.NodeState)
        assertTrue(CollaborativeWireFormat.parse(live) is CollaborativeMessage.NodeState)
        assertEquals(3f, bob.placedNodes.single().translation[0], 0f)
    }

    @Test
    fun `a scene larger than one payload travels one key per line`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        val model = "chair".repeat(800)
        repeat(300) { alice.placeNode("k$it", model, at(it.toFloat()), identity) }
        advanceUntilIdle()
        val link = hub.join("bob")
        val sizes = mutableListOf<Int>()
        link.incoming { _, bytes ->
            if ("\"type\":\"replay\"" in bytes.toString(Charsets.UTF_8)) sizes += bytes.size
        }
        val bob = session(link, "Bob")
        bob.start()
        advanceUntilIdle()
        assertEquals(300, sizes.size)
        assertTrue(sizes.sum() > 1_048_576)
        assertTrue(sizes.all { it < 8_192 })
        assertEquals(alice.placedNodes, bob.placedNodes)
    }

    @Test
    fun `a hostile maximum counter does not prevent the next local write`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        // The receiver rejects a counter far beyond its wall clock.
        alice.testOnlyReceive(
            "bob",
            CollaborativeWireFormat.node("bob", "k", "lamp", at(2f), identity, unit, Long.MAX_VALUE),
        )
        advanceUntilIdle()

        alice.placeNode("k", "chair", at(1f), identity)
        advanceUntilIdle()

        assertEquals("alice", alice.placedNodes.single().ownerPeerId)
        assertEquals("chair", alice.placedNodes.single().modelKey)
        assertEquals(1, probe.nodeLines().size)
    }

    @Test
    fun `remote counter jumps on one key do not poison a local write to another`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        val oneDayMs = 24L * 60L * 60L * 1_000L
        val jumps = listOf(wallClockMs + oneDayMs, wallClockMs + 2L * oneDayMs)
        for (clock in jumps) {
            val line = CollaborativeWireFormat.node(
                "zed", "jumped", "lamp", at(9f), identity, unit, clock,
            )
            alice.testOnlyReceive("zed", line)
            bob.testOnlyReceive("zed", line)
        }
        advanceUntilIdle()
        assertTrue(alice.placedNodes.any { it.nodeKey == "jumped" })
        assertTrue(bob.placedNodes.any { it.nodeKey == "jumped" })

        alice.placeNode("fresh", "chair", at(1f), identity)
        advanceUntilIdle()

        assertEquals("alice", alice.placedNodes.first { it.nodeKey == "fresh" }.ownerPeerId)
        assertEquals("alice", bob.placedNodes.first { it.nodeKey == "fresh" }.ownerPeerId)
    }

    @Test
    fun `inbound writes that carry a counter apply in counter order, not arrival order`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()

        // Newest first: every later line is older than what is already there.
        for (i in 20 downTo 1) {
            carol.testOnlyReceive(
                "alice",
                CollaborativeWireFormat.node(
                    "alice", "k", "chair", at(i.toFloat()), identity, unit, i.toLong(),
                ),
            )
        }
        advanceUntilIdle()

        assertEquals(20f, carol.placedNodes.single().translation[0], 1e-6f)
    }

    // ── Removal (#4384) ───────────────────────────────────────────────────

    @Test
    fun `removeNode removes the node on every peer, whoever placed it`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        val carol = session(hub.join("carol"), "Carol")
        alice.start(); bob.start(); carol.start()
        advanceUntilIdle()

        alice.placeNode("shared", "chair", at(1f), identity)
        alice.placeNode("kept", "lamp", at(2f), identity)
        advanceUntilIdle()
        assertEquals(2, carol.placedNodes.size)

        bob.removeNode("shared")
        // Gone from the remover's own view at once.
        assertEquals(listOf("kept"), bob.placedNodes.map { it.nodeKey })
        advanceUntilIdle()

        assertEquals(listOf("kept"), alice.placedNodes.map { it.nodeKey })
        assertEquals(listOf("kept"), carol.placedNodes.map { it.nodeKey })
    }

    @Test
    fun `a placement written before a removal cannot bring the node back`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        alice.placeNode("shared", "chair", at(1f), identity) // counter 1000
        advanceUntilIdle()
        bob.removeNode("shared") // counter 1001
        advanceUntilIdle()
        assertTrue(alice.placedNodes.isEmpty())
        assertTrue(bob.placedNodes.isEmpty())

        // A third device wrote this before the removal; it arrives after.
        val stale = CollaborativeWireFormat.node(
            "zed", "shared", "sofa", at(7f), identity, unit, 1_000L,
        )
        alice.testOnlyReceive("zed", stale)
        bob.testOnlyReceive("zed", stale)
        advanceUntilIdle()

        assertTrue(alice.placedNodes.isEmpty())
        assertTrue(bob.placedNodes.isEmpty())
    }

    @Test
    fun `a placement made after a removal places the node again`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        alice.placeNode("shared", "chair", at(1f), identity)
        advanceUntilIdle()
        bob.removeNode("shared")
        advanceUntilIdle()

        // The wall clock has not moved: only the counter says this is newer.
        alice.placeNode("shared", "chair", at(3f), identity)
        advanceUntilIdle()

        assertEquals(3f, bob.placedNodes.single().translation[0], 0f)
        assertEquals(alice.placedNodes, bob.placedNodes)
    }

    @Test
    fun `a placement and its removal made back to back leave nothing on the peer`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        // No advance in between: the placement is still waiting to be sent.
        alice.placeNode("k", "chair", at(1f), identity)
        alice.removeNode("k")
        advanceUntilIdle()

        assertTrue(alice.placedNodes.isEmpty())
        assertTrue(bob.placedNodes.isEmpty())
        // The removal took the placement's place in the queue…
        assertEquals(
            listOf(CollaborativeWireFormat.remove("alice", "k", 1_001L).trim()),
            probe.nodeLines().map { it.trim() },
        )
        // …and Bob remembers it, though he never saw the node.
        bob.testOnlyReceive(
            "alice",
            CollaborativeWireFormat.node("alice", "k", "chair", at(1f), identity, unit, 1_000L),
        )
        advanceUntilIdle()
        assertTrue(bob.placedNodes.isEmpty())
    }

    @Test
    fun `a removal and a new placement made back to back leave the node on the peer`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()
        alice.placeNode("k", "chair", at(1f), identity)
        advanceUntilIdle()

        alice.removeNode("k")
        alice.placeNode("k", "lamp", at(2f), identity)
        advanceUntilIdle()

        assertEquals("lamp", bob.placedNodes.single().modelKey)
        assertEquals(alice.placedNodes, bob.placedNodes)
    }

    @Test
    fun `removeNode sends nothing for a key that is not placed, or before start`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")

        alice.removeNode("never-placed")
        alice.start()
        alice.removeNode("never-placed")
        advanceUntilIdle()

        assertTrue(probe.nodeLines().isEmpty())
        assertTrue(alice.placedNodes.isEmpty())
    }

    // ── Peers that predate the counter and `remove` (#4384) ───────────────
    //
    // The older peer is played by PreClockWireFormat, the wire format as
    // released up to 4.53.0: its encoders for what it sends, its parser for
    // what it makes of the lines it receives.

    @Test
    fun `inbound writes to one key apply in arrival order`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()

        repeat(20) { i ->
            carol.testOnlyReceive(
                "alice",
                PreClockWireFormat.node(
                    "alice", "k", "chair", at(i.toFloat()), identity, unit,
                ),
            )
        }
        advanceUntilIdle()

        assertEquals(19f, carol.placedNodes.single().translation[0], 1e-6f)
    }

    @Test
    fun `an older peer and this session keep moving the same node`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        advanceUntilIdle()
        fun oldPeerMoves(x: Float) {
            carol.testOnlyReceive(
                "old", PreClockWireFormat.node("old", "k", "chair", at(x), identity, unit),
            )
        }

        oldPeerMoves(1f)
        advanceUntilIdle()
        assertEquals("old", carol.placedNodes.single().ownerPeerId)

        carol.placeNode("k", "chair", at(2f), identity)
        advanceUntilIdle()
        assertEquals("carol", carol.placedNodes.single().ownerPeerId)
        // What Carol sent is a line the older peer reads, counter and all.
        val seenByOldPeer =
            PreClockWireFormat.parse(probe.nodeLines().last()) as CollaborativeMessage.NodeState
        assertEquals("carol", seenByOldPeer.peerId)
        assertEquals(2f, seenByOldPeer.translation[0], 0f)

        // The older peer moves the node again, and again: its lines carry no
        // counter, and must not lose to Carol's write for ever.
        oldPeerMoves(3f)
        advanceUntilIdle()
        assertEquals(3f, carol.placedNodes.single().translation[0], 0f)
        oldPeerMoves(4f)
        advanceUntilIdle()
        assertEquals(4f, carol.placedNodes.single().translation[0], 0f)

        carol.placeNode("k", "chair", at(5f), identity)
        advanceUntilIdle()
        assertEquals("carol", carol.placedNodes.single().ownerPeerId)
        assertEquals(5f, carol.placedNodes.single().translation[0], 0f)
    }

    @Test
    fun `an older peer ignores a removal and its next move brings the node back`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        carol.testOnlyReceive(
            "old", PreClockWireFormat.node("old", "k", "chair", at(1f), identity, unit),
        )
        advanceUntilIdle()

        carol.removeNode("k")
        advanceUntilIdle()
        assertTrue(carol.placedNodes.isEmpty())
        // The line is dropped by the older peer's parser — it does not crash
        // it, and it does not remove the node there.
        val removal = probe.nodeLines().single()
        assertTrue(CollaborativeWireFormat.parse(removal) is CollaborativeMessage.NodeRemoval)
        assertNull(PreClockWireFormat.parse(removal))

        // The documented limit of a mixed session.
        carol.testOnlyReceive(
            "old", PreClockWireFormat.node("old", "k", "chair", at(6f), identity, unit),
        )
        advanceUntilIdle()
        assertEquals(6f, carol.placedNodes.single().translation[0], 0f)
    }

    // ── Pose rate limit (#4384) ───────────────────────────────────────────
    //
    // DEFAULT_POSE_RATE_HZ is 10: one pose per 100 ms of virtual time.

    @Test
    fun `the first pose goes out at once and the next one waits for the interval`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        runCurrent()

        alice.broadcastLocalPose(at(1f), identity)
        runCurrent()
        assertEquals(listOf(1f), probe.poseXs())

        advanceTimeBy(50)
        wallClockMs = 1_050L
        alice.broadcastLocalPose(at(2f), identity)
        runCurrent()
        assertEquals(listOf(1f), probe.poseXs())

        advanceTimeBy(49) // 99 ms after the first pose
        runCurrent()
        assertEquals(listOf(1f), probe.poseXs())

        wallClockMs = 1_100L
        advanceTimeBy(1) // 100 ms
        runCurrent()
        assertEquals(listOf(1f, 2f), probe.poseXs())
        // Stamped when the device was there, not when the line went out.
        assertEquals(listOf(1_000L, 1_050L), probe.poses().map { it.epochMs })
    }

    @Test
    fun `the pose a device stops on is sent when the interval ends`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        val bob = session(hub.join("bob"), "Bob")
        alice.start(); bob.start()
        advanceUntilIdle()

        // A burst inside one interval, then the device stops moving and
        // nothing calls broadcastLocalPose again.
        for (x in 1..4) {
            alice.broadcastLocalPose(at(x.toFloat()), identity)
            advanceTimeBy(10)
        }
        advanceUntilIdle()

        assertEquals(listOf(1f, 4f), probe.poseXs())
        assertEquals(4f, bob.participants.first { it.id == "alice" }.translation!![0], 0f)
    }

    @Test
    fun `a steady stream of poses is sent at the configured rate, in order`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        runCurrent()

        // 60 frames, 16 ms apart: 960 ms of movement at ~60 fps.
        repeat(60) { frame ->
            alice.broadcastLocalPose(at(frame.toFloat()), identity)
            advanceTimeBy(16)
        }
        advanceUntilIdle()

        // One at once, then one per 100 ms up to the interval that carries
        // the last frame: 11 lines instead of 60.
        val sent = probe.poseXs()
        assertEquals(11, sent.size)
        assertEquals(0f, sent.first(), 0f)
        assertEquals(59f, sent.last(), 0f)
        assertEquals(sent.sorted(), sent)
    }

    @Test
    fun `a pose after a quiet interval goes out at once`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")
        alice.start()
        runCurrent()

        alice.broadcastLocalPose(at(1f), identity)
        advanceUntilIdle()
        advanceTimeBy(500)
        runCurrent()

        alice.broadcastLocalPose(at(2f), identity)
        runCurrent()
        assertEquals(listOf(1f, 2f), probe.poseXs())
    }

    @Test
    fun `a pose rate of zero sends every pose`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice", poseRateHz = 0)
        alice.start()
        runCurrent()

        for (x in 1..5) {
            alice.broadcastLocalPose(at(x.toFloat()), identity)
            runCurrent()
        }

        assertEquals(listOf(1f, 2f, 3f, 4f, 5f), probe.poseXs())
    }

    @Test
    fun `broadcastLocalPose before start and after stop sends nothing`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val probe = WireProbe(hub)
        val alice = session(hub.join("alice"), "Alice")

        alice.broadcastLocalPose(at(1f), identity)
        alice.start()
        runCurrent()
        alice.broadcastLocalPose(at(2f), identity)
        alice.broadcastLocalPose(at(3f), identity)
        runCurrent()
        // Stopped while a pose is still held back: it is not sent late.
        alice.stop()
        alice.broadcastLocalPose(at(4f), identity)
        advanceUntilIdle()

        assertEquals(listOf(2f), probe.poseXs())
    }

    // ── Authenticated peer-id binding (#2569) ─────────────────────────────

    @Test
    fun `message claiming another peer id is rejected as spoofed`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        advanceUntilIdle()

        // Arrives on mallory's authenticated connection but claims to be alice.
        carol.testOnlyReceive("mallory", CollaborativeWireFormat.hello("alice", "Fake Alice"))
        advanceUntilIdle()
        assertTrue(carol.participants.none { it.id == "alice" })
        // The forged sender is not admitted either — the message is dropped whole.
        assertTrue(carol.participants.none { it.id == "mallory" })
    }

    @Test
    fun `spoofed bye cannot evict another participant`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        carol.testOnlyReceive("alice", CollaborativeWireFormat.hello("alice", "Alice"))
        advanceUntilIdle()
        assertTrue(carol.participants.any { it.id == "alice" })

        // Mallory forges a bye on alice's behalf — must be dropped.
        carol.testOnlyReceive("mallory", CollaborativeWireFormat.bye("alice"))
        advanceUntilIdle()
        assertTrue(carol.participants.any { it.id == "alice" })
    }

    @Test
    fun `spoofed pose cannot move another participant`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        carol.testOnlyReceive(
            "alice",
            CollaborativeWireFormat.pose(
                "alice", 100L, floatArrayOf(1f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f),
            ),
        )
        advanceUntilIdle()

        // Mallory forges a newer pose claiming to be alice — must be dropped.
        carol.testOnlyReceive(
            "mallory",
            CollaborativeWireFormat.pose(
                "alice", 200L, floatArrayOf(9f, 9f, 9f), floatArrayOf(0f, 0f, 0f, 1f),
            ),
        )
        advanceUntilIdle()
        val alice = carol.participants.first { it.id == "alice" }
        assertEquals(1f, alice.translation!![0], 1e-6f)
        assertEquals(100L, alice.lastSeenEpochMs)
    }

    @Test
    fun `matching transport and body peer id still applies`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        carol.testOnlyReceive("alice", CollaborativeWireFormat.hello("alice", "Alice"))
        advanceUntilIdle()
        assertTrue(carol.participants.any { it.id == "alice" })
    }

    // ── A bad inbound line is dropped, the session keeps reading ──────────

    @Test
    fun `a malformed unicode escape from a peer is dropped and the next line still applies`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        advanceUntilIdle()

        carol.testOnlyReceive("mallory", "{\"type\":\"hello\",\"peer\":\"mallory\",\"name\":\"\\uZZZZ\"}\n")
        carol.testOnlyReceive("mallory", "{\"type\":\"hello\",\"peer\":\"mallory\",\"name\":\"\\u00")
        advanceUntilIdle()
        assertTrue(carol.participants.isEmpty())

        carol.testOnlyReceive("alice", CollaborativeWireFormat.hello("alice", "Alice"))
        advanceUntilIdle()
        assertTrue(carol.participants.any { it.id == "alice" })
    }

    @Test
    fun `a non-finite pose from a peer never reaches the participant`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val carol = session(hub.join("carol"), "Carol")
        carol.start()
        carol.testOnlyReceive(
            "alice",
            CollaborativeWireFormat.pose("alice", 100L, at(1f), identity),
        )
        advanceUntilIdle()

        carol.testOnlyReceive(
            "alice",
            "{\"type\":\"pose\",\"peer\":\"alice\",\"t\":200," +
                "\"translation\":[NaN,Infinity,0.0],\"quaternion\":[0.0,0.0,0.0,1.0]}\n",
        )
        advanceUntilIdle()
        val alice = carol.participants.first { it.id == "alice" }
        assertEquals(1f, alice.translation!![0], 1e-6f)
        assertEquals(100L, alice.lastSeenEpochMs)
    }

    @Test
    fun `a message that throws while merging does not stop the reader loop`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        var failNextMerge = false
        val carol = session(hub.join("carol"), "Carol", now = {
            if (failNextMerge) {
                failNextMerge = false
                throw IllegalStateException("merge failed")
            }
            wallClockMs
        })
        carol.start()
        advanceUntilIdle()

        failNextMerge = true
        carol.testOnlyReceive("mallory", CollaborativeWireFormat.hello("mallory", "Mallory"))
        advanceUntilIdle()
        assertFalse(failNextMerge)
        assertTrue(carol.isStarted)

        carol.testOnlyReceive("alice", CollaborativeWireFormat.hello("alice", "Alice"))
        advanceUntilIdle()
        assertTrue(carol.participants.any { it.id == "alice" })
    }

    @Test
    fun `enqueue before start does not crash and onFrame is a no-op without anchor`() = runTest {
        val hub = LoopbackCollaborativeTransport.LoopbackHub()
        val alice = session(hub.join("alice"), "Alice")
        // broadcastLocalPose / placeNode before start() are silently ignored.
        alice.placeNode(
            "n", "m", floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 0f, 0f, 1f),
        )
        assertTrue(alice.placedNodes.isEmpty())
    }
}
