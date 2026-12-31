package io.github.sceneview.ar.collaborative

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.Engine
import com.google.ar.core.Anchor
import com.google.ar.core.Frame
import com.google.ar.core.Pose
import com.google.ar.core.ResolveCloudAnchorFuture
import com.google.ar.core.Session
import io.github.sceneview.ar.arcore.ARSession
import io.github.sceneview.ar.node.CloudAnchorNode
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * Orchestrates a collaborative (multi-user) AR session: two or more devices
 * see the **same** anchored content and each other's live camera poses.
 *
 * ### What it is — and is not
 *
 * ARCore has **no** `collaborationData` / `ParticipantManager` (unlike ARKit).
 * Its entire shared-AR story is Cloud Anchors. `CollaborativeSession` is
 * therefore built on the two pieces that *do* exist:
 *
 * 1. **A shared coordinate frame** via the existing [CloudAnchorNode] — one
 *    device [host]s a Cloud Anchor, every other device [resolve]s the same id.
 *    All content and pose data is then expressed relative to that one anchor.
 * 2. **A pluggable [CollaborativeTransport]** that relays app state (the
 *    shared anchor id, participant camera poses, placed-node transforms) as
 *    JSON-lines [CollaborativeWireFormat] messages between peers.
 *
 * The merge / conflict logic lives in the pure-Kotlin [CollaborativeState];
 * this class is the Android/ARCore/Compose wrapper around it.
 *
 * ### Architecture — mirrors `RerunBridge`
 *
 * Like [io.github.sceneview.ar.rerun.RerunBridge] this is a pluggable bridge:
 *
 * - A dedicated **supervisor [CoroutineScope]** owns all message I/O, so one
 *   failing job never tears the session down. [stop] disposes that runtime;
 *   a later [start] creates a fresh scope, queues, and collaborative state.
 * - The outbound queue never blocks the caller — [onFrame] may be called
 *   from the AR render loop. It keeps **one pending line per thing a peer
 *   must end up knowing**: the newest camera pose replaces the pose still
 *   waiting (a pose is only worth its latest value), while each node key's
 *   latest placement or removal, the shared anchor id and the `hello` keep
 *   their own slot and are never dropped by a line enqueued behind them.
 * - A lifecycle-bound [rememberCollaborativeSession] helper wires `start` /
 *   `stop` to the composition.
 *
 * ### Threading (⚠️ Filament JNI = main thread)
 *
 * - [host] / [resolve] / [stop] call into ARCore or create/destroy
 *   [CloudAnchorNode]s and **must run on the main thread** — the composable
 *   host already satisfies this.
 * - [onFrame] is designed to be called from the AR render callback (main
 *   thread). It only *reads* the camera pose and does a non-blocking
 *   `trySend` — no Filament/JNI mutation, no blocking I/O.
 * - Inbound messages are merged on the supervisor scope, one at a time and
 *   in arrival order; observers read the results via the Compose-observable
 *   [participants] / [placedNodes].
 *
 * ### Conflict policy
 *
 * Placements ([placeNode]) and removals ([removeNode]) of one node key are
 * ordered by a per-key counter carried on the wire, with the peer id breaking
 * a tie: last-writer-wins, the same on every device whatever order the lines
 * arrive in. A removed node stays removed when a placement written earlier
 * arrives late. [CollaborativeState] documents the order and its two limits:
 * peers that predate the counter are merged in arrival order. Tombstones stay
 * memory-bounded, with an evicted-removal high-water mark preventing delayed
 * placements from resurrecting keys whose tombstone was evicted. A remote
 * counter jump more than 24 hours ahead is rejected, so `Long.MAX_VALUE`
 * cannot lock a key against local writes.
 *
 * ### Joining a session
 *
 * On [start] and when a peer connects, the session requests state in its
 * `hello`. Each peer running 4.86 or later answers once per request with its
 * shared anchor ID, numbered placements and remembered removals, one write
 * per line. [placedNodes] updates as they arrive. A live drag or removal
 * competes with history by the same counter and original writer ID.
 *
 * After 4.89, when a peer leaves, each remaining device resends the current
 * writes it received from that peer to the others that requested state.
 * This lets two phones that joined together fill gaps in each other's replies.
 * Even if everyone is up to date, four remaining phones each send three
 * lines per write they all learned from the departing phone. An anchor ID
 * and one placement therefore cost 24 lines.
 * The session merges each write independently. Within the limits above,
 * peers agree on objects once each has received every winning write.
 * There is no completion event. A write that no remaining peer received cannot be recovered.
 *
 * History only fills a missing [sharedCloudAnchorId]. Call [resolve] on the
 * main thread. Show shared content only while [sharedAnchorNode] is
 * available. A pending or failed resolve leaves the ID and nodes available
 * for another attempt and does not block replies to other peers.
 *
 * Peers through 4.85 exchange live updates only. Peers through 4.53.0 also
 * ignore removals and send placements without counters. Those placements
 * apply in arrival order and cannot be safely replayed.
 *
 * ### Security & trust model (#2569)
 *
 * Everything a peer sends is **untrusted input**:
 *
 * - **Identity is bound to the transport connection.** Inbound messages are
 *   attributed to the *connection-bound* transport peer id (the connection
 *   they arrived on) — a message whose body claims a different `peer` is
 *   spoofed and dropped. Note this is per-connection integrity, **not**
 *   authentication: the Nearby peer id is the remote's self-advertised name
 *   (cleartext during discovery), so absent a `shouldAcceptConnection`
 *   out-of-band check a new connection can still *advertise* another peer's
 *   id. Only the authentication-digits comparison authenticates a peer.
 *   A replay identifies its sender the same way. The original writer
 *   ([PlacedNode.ownerPeerId]) is reported by that sender for conflict
 *   resolution. Never use it to authorize an action.
 * - **Rosters are bounded.** [CollaborativeState] caps participants and placed
 *   nodes ([CollaborativeState.MAX_PARTICIPANTS] / [CollaborativeState.MAX_NODES])
 *   so a malicious peer cannot grow memory without limit via forged keys.
 * - **[PlacedNode.modelKey] is peer-supplied.** Validate it against an
 *   app-side allow-list before mapping it to an asset — never interpolate it
 *   into a file/asset path directly (path-traversal risk in the consuming app).
 *
 * ### Usage
 *
 * Prefer [rememberCollaborativeSession]; this class is public so non-Compose
 * hosts and unit tests can drive it directly.
 *
 * ```kotlin
 * val transport = LoopbackCollaborativeTransport.LoopbackHub().join("me")
 * val session = CollaborativeSession(transport, displayName = "Alice")
 * session.start()
 * // On the first device
 * session.host(arSession, anchor, engine)
 * // On a joining device, once per announced ID or explicit retry
 * session.sharedCloudAnchorId?.let { id ->
 *     session.resolve(engine, arSession, id) { node ->
 *         if (node == null && session.sharedCloudAnchorId == id) { /* offer retry */ }
 *     }
 * }
 * // On both devices
 * ARSceneView(
 *     engine = engine,
 *     cloudAnchorMode = Config.CloudAnchorMode.ENABLED,
 *     onSessionUpdated = { _, frame -> session.onFrame(frame) },
 * ) { /* ... */ }
 * ```
 *
 * @param transport   the [CollaborativeTransport] relaying messages between peers.
 * @param displayName a human-readable name broadcast to other peers.
 * @param poseRateHz  maximum number of camera-pose broadcasts per second, for
 *   [onFrame] and [broadcastLocalPose] alike. Default 10 Hz; `0` or less sends
 *   every pose.
 * @param tag         Logcat tag for non-fatal warnings.
 * @param ioDispatcher coroutine dispatcher for the message I/O supervisor scope.
 *   Defaults to [Dispatchers.Default]. Inject a [kotlinx.coroutines.test.TestCoroutineDispatcher]
 *   (or [kotlinx.coroutines.test.StandardTestDispatcher]) in unit tests to drive the session
 *   on virtual time via [kotlinx.coroutines.test.advanceUntilIdle].
 */
public class CollaborativeSession
@JvmOverloads
public constructor(
    private val transport: CollaborativeTransport,
    private val displayName: String = transport.localPeerId,
    private val poseRateHz: Int = DEFAULT_POSE_RATE_HZ,
    private val tag: String = "CollaborativeSession",
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    public companion object {
        /** Default camera-pose broadcast rate, in Hz. */
        public const val DEFAULT_POSE_RATE_HZ: Int = 10

        // Outbox slots. A node key is appended to the node prefix, so no node
        // key can collide with the three fixed slots.
        private const val OUTBOX_HELLO = "hello"
        private const val OUTBOX_ANCHOR = "anchor"
        private const val OUTBOX_POSE = "pose"
        private const val OUTBOX_NODE_PREFIX = "node:"
        private const val MILLIS_PER_SECOND = 1000L
    }

    private val localPeerId: String = transport.localPeerId
    private var state = CollaborativeState(localPeerId)

    // Guards the merged state and the publishes that follow a change.
    // placeNode / removeNode mutate it on the caller's thread while inbound
    // merges run on the session scope, which may be a thread pool.
    private val stateLock = Any()

    // Outbound lines waiting for the writer loop, one slot per thing a peer
    // must end up knowing (see the OUTBOX_* slots). A newer line replaces only
    // the line in its own slot: the latest pose wins under backpressure, and a
    // placement, the anchor id or the hello is never dropped by a later line.
    private val lifecycleLock = Any()
    private val outboxLock = Any()

    // Canceling the ARCore future can race a completion already on its way.
    private class ResolveAttempt(val announcedId: String?, val session: ARSession?) {
        var task: ResolveCloudAnchorFuture? = null
    }

    /** One disposable I/O generation. Recreated by every successful start(). */
    private inner class Runtime {
        val scope = CoroutineScope(ioDispatcher + SupervisorJob())
        val syncId = UUID.randomUUID().toString()
        val hello = CollaborativeWireFormat.hello(localPeerId, displayName, syncId)
        // One entry per participant under stateLock. Older peers have no request ID.
        val requests = mutableMapOf<String, String?>()
        val unconfirmed = mutableSetOf<String>()
        val replays = Channel<Replay>(CollaborativeState.MAX_PARTICIPANTS)
        var refreshPending = false // Under stateLock, behind all queued replies.
        val outbox = LinkedHashMap<String, ByteArray>()
        val outboxSignal = Channel<Unit>(capacity = Channel.CONFLATED)
        val inbox = Channel<Inbound>(capacity = Channel.UNLIMITED)
        val poseLock = Any()
        var poseWindowOpen = false
        var pendingPose: PendingPose? = null
        var incomingHandle: AutoCloseable? = null
        var hostNode: CloudAnchorNode? = null
        var hosting: Any? = null
        var resolving: ResolveAttempt? = null

        fun cancelHost() {
            hosting = null
            val previous = hostNode
            hostNode = null
            previous?.cancelHost()
        }

        fun beginHost(): Any {
            cancelHost()
            cancelResolve()
            return Any().also { hosting = it }
        }

        fun cancelResolve() {
            val previous = resolving ?: return
            resolving = null
            if (previous.session?.isClosed != true) previous.task?.cancel()
        }

        fun beginResolve(session: Session? = null): ResolveAttempt {
            cancelHost()
            cancelResolve()
            val announcedId = synchronized(stateLock) { state.sharedAnchor?.cloudAnchorId }
            return ResolveAttempt(announcedId, session as? ARSession).also { resolving = it }
        }
    }

    @Volatile private var runtime: Runtime? = null

    @Volatile private var started = false

    // Pose throttle. The first pose goes out at once and opens a window of
    // poseIntervalMillis; while it is open the newest pose waits in
    // pendingPose and goes out when the window closes, which opens the next
    // one. A window that closes with nothing waiting ends the cycle.
    private val poseIntervalMillis: Long =
        if (poseRateHz <= 0) 0L else (MILLIS_PER_SECOND + poseRateHz - 1) / poseRateHz

    // The wall clock behind node counters and pose timestamps. A test
    // replaces it to place two writes at the same instant.
    internal var epochMillis: () -> Long = { System.currentTimeMillis() }

    // Kept per key across runtime generations so a restart cannot make this
    // peer emit a counter below a write it already observed for that key.
    // This must not become a session-wide floor: one key's remote clock must
    // never affect a local write to another key. Access-order eviction keeps
    // the restart-persistent cache at the same cap as CollaborativeState.
    private val nodeClockHighWaterByKey =
        LinkedHashMap<String, Long>(16, 0.75f, true)

    private var sharedAnchorDestroyer: (() -> Unit)? = null
    private var sharedAnchorReleaser: (() -> Unit)? = null
    private var sharedAnchorIdentity: Any? = null
    private var ownsSharedAnchor = false

    // Keep ownership until main-thread replacement or stop, even if a new
    // anchor ID arrives on the I/O dispatcher in the meantime.
    // A failed retry clears the node's latest result, but the previous ID still works.
    private var managedAnchorId by mutableStateOf<String?>(null)
    private var managedAnchorNode by mutableStateOf<CloudAnchorNode?>(null)

    /**
     * The last working frame, observable by Compose. A new [sharedCloudAnchorId]
     * leaves it in place until [resolve] succeeds. Hosting a different local
     * anchor or calling [stop] destroys the previous node and its children.
     * A new local anchor stays hidden until hosting succeeds.
     */
    public val sharedAnchorNode: CloudAnchorNode?
        get() = managedAnchorNode?.takeIf { hasSharedFrame }

    private val hasSharedFrame: Boolean
        get() = managedAnchorId != null

    // ── Compose-observable state ──────────────────────────────────────────

    private var _participants by mutableStateOf<List<Participant>>(emptyList())
    /** Remote participants currently in the session. Excludes the local user. */
    public val participants: List<Participant> get() = _participants

    private var _placedNodes by mutableStateOf<List<PlacedNode>>(emptyList())
    /**
     * Every node placed by any peer, in shared-anchor local space. Reconcile
     * your scene graph against this each frame: instantiate new keys, move
     * existing ones, remove vanished ones. One entry per key, resolved by the
     * deterministic last-writer-wins policy described above.
     */
    public val placedNodes: List<PlacedNode> get() = _placedNodes

    private var _sharedCloudAnchorId by mutableStateOf<String?>(null)
    /**
     * The ARCore Cloud Anchor ID for the session's shared frame, once a host
     * has announced it. A joining device passes this to [resolve].
     */
    public val sharedCloudAnchorId: String? get() = _sharedCloudAnchorId

    /** `true` between [start] and [stop]. */
    public val isStarted: Boolean get() = started

    // ── Lifecycle ─────────────────────────────────────────────────────────

    /**
     * Starts the session: subscribes to the transport, launches the writer
     * loop, and broadcasts a `hello`. Idempotent — a second call is a no-op.
     */
    public fun start() {
        val run = synchronized(lifecycleLock) {
            if (started) return
            synchronized(stateLock) {
                state = CollaborativeState(localPeerId)
                publishParticipants()
                publishNodes()
                _sharedCloudAnchorId = null
            }
            Runtime().also {
                runtime = it
                started = true
            }
        }

        run.incomingHandle = transport.incoming { peerId, bytes ->
            onTransportMessage(run, peerId, bytes)
        }

        // Nearby drops broadcasts while discovery is still looking for a peer.
        var knownPeers = transport.peers.value
        transport.peers
            .onEach { live ->
                retainParticipants(run, live)
                if (live.any { it !in knownPeers }) enqueue(run, OUTBOX_HELLO, run.hello)
                knownPeers = live
            }
            .launchIn(run.scope)

        // Keep both the roster collector and the inbox free during long replies.
        run.scope.launch {
            for (reply in run.replays) {
                sendReplay(run, reply)
                synchronized(stateLock) {
                    if (runtime === run && run.refreshPending) {
                        run.refreshPending = false
                        queueReplay(run, Replay(run.requests.values.filterNotNull(), state.replayWrites()))
                    }
                }
            }
        }

        // Reader loop — merges inbound lines one at a time, in arrival order.
        run.scope.launch {
            for (inbound in run.inbox) {
                // One bad line must not end the loop: this scope has no
                // exception handler, so a throw here would reach the thread's
                // uncaught handler and take the app down with the session.
                try {
                    merge(run, inbound.peerId, inbound.bytes)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logWarning(
                        "dropped a message from ${inbound.peerId} that failed to merge: $e",
                    )
                }
            }
        }

        // Writer loop — one wake-up drains every pending outbound line, so the
        // conflated signal never costs a line.
        run.scope.launch {
            while (run.outboxSignal.receiveCatching().isSuccess) {
                while (true) {
                    val line = nextOutboundLine(run) ?: break
                    if (!sendOutboundLine(run, line)) break
                }
            }
        }

        enqueue(run, OUTBOX_HELLO, run.hello)
    }

    /**
     * Stops the session: broadcasts a `bye`, unsubscribes from the transport,
     * and cancels the I/O scope. Does **not** close the [transport] itself —
     * the transport's owner is responsible for that (the composable helper
     * does it on dispose). Safe to call multiple times.
     *
     * **Main thread only** — destroys [sharedAnchorNode] and its children, then
     * resets it to `null`. A resolved anchor is detached; an anchor supplied to
     * [host] remains caller-owned and is not detached.
     */
    public fun stop() {
        val run = synchronized(lifecycleLock) {
            if (!started) return
            started = false
            val stoppedRun = runtime ?: return
            synchronized(stateLock) { runtime = null }
            // Serialized with generation-checked writer sends: every line
            // from this runtime is either sent before its bye or discarded.
            try {
                transport.send(CollaborativeWireFormat.bye(localPeerId).toByteArray())
            } catch (e: Exception) {
                logWarning("bye failed: ${e.message}")
            }
            stoppedRun
        }
        try {
            try {
                run.incomingHandle?.close()
            } catch (e: Exception) {
                logWarning("unsubscribe failed: ${e.message}")
            }
            run.incomingHandle = null
            try {
                run.cancelHost()
            } finally {
                try {
                    run.cancelResolve()
                } finally {
                    run.scope.cancel()
                    run.outboxSignal.close()
                    run.replays.cancel()
                    run.inbox.close()
                    synchronized(outboxLock) { run.outbox.clear() }
                }
            }
        } finally {
            // Destroy last so a renderer/JNI failure cannot skip I/O teardown.
            clearSharedAnchorNode()
        }
    }

    // ── Shared anchor — host / resolve ────────────────────────────────────

    /**
     * Hosts [anchor] as the session's shared coordinate-frame Cloud Anchor and
     * broadcasts the resulting id to every peer. Only one phone should call
     * [host]. Anchor announcements have no version. Concurrent hosts can keep
     * different frames, and replay cannot reconcile them.
     *
     * **Main thread only** — creates a [CloudAnchorNode] and calls into ARCore.
     * The supplied [anchor] remains caller-owned: retrying with the same anchor
     * reuses the node, and replacing or stopping the session never detaches it.
     *
     * **Privacy.** Cloud Anchor hosting uploads visual features of the user's
     * surroundings to Google. Surface a clear disclosure — see
     * [CloudAnchorNode.host].
     *
     * @param session   the active ARCore [Session] (needs `CloudAnchorMode.ENABLED`).
     * @param anchor    the local [Anchor] to promote to the shared frame.
     * @param engine    the Filament [Engine] for the created node.
     * @param ttlDays   Cloud Anchor lifetime, `1..365`. Default `1`.
     * @param name      an app-meaningful name for the anchor (registry key).
     * @param onHosted  called on completion with the cloud anchor id (or `null`
     *   on failure) and a success flag. Calling [host] again, [resolve] or
     *   [stop] cancels a pending attempt without calling its callback.
     */
    @JvmOverloads
    public fun host(
        session: Session,
        anchor: Anchor,
        engine: Engine,
        ttlDays: Int = 1,
        name: String = "session",
        onHosted: ((cloudAnchorId: String?, success: Boolean) -> Unit)? = null,
    ) {
        val run = runtime
        if (run == null) {
            onHosted?.invoke(null, false)
            return
        }
        val attempt = run.beginHost()
        val node = managedAnchorNode?.takeIf { isCurrentSharedAnchor(anchor) }
            ?: CloudAnchorNode(engine, anchor).also {
                replaceSharedAnchorNode(it, ownsAnchor = false)
            }
        registerSessionClosing(session, node, ownsAnchor = false)
        run.hostNode = node
        node.host(session, ttlDays) completion@{ cloudAnchorId, hostState ->
            val hostedId = cloudAnchorId?.takeUnless { hostState.isError }
            if (!completeHostedAnchor(run, attempt, hostedId, name)) return@completion
            if (hostedId == null) logWarning("host failed: $hostState")
            onHosted?.invoke(cloudAnchorId, hostedId != null)
        }
    }

    /**
     * Resolves the session's shared coordinate-frame Cloud Anchor by id — the
     * id a host broadcast (see [sharedCloudAnchorId]) or one shared out of band.
     *
     * **Main thread only** — creates a [CloudAnchorNode] and calls into ARCore.
     * A successfully resolved anchor is owned by this session and is detached
     * when its node is replaced or [stop] is called.
     *
     * @param engine        the Filament [Engine] for the created node.
     * @param session       the active ARCore [Session].
     * @param cloudAnchorId the Cloud Anchor ID to resolve.
     * @param onResolved called with the resolved [CloudAnchorNode], or `null`
     *   on failure or if a new ID was announced during resolution. Calling
     *   [resolve] again, [host] or [stop] cancels a pending attempt without
     *   calling its callback.
     */
    @JvmOverloads
    public fun resolve(
        engine: Engine,
        session: Session,
        cloudAnchorId: String,
        onResolved: ((node: CloudAnchorNode?) -> Unit)? = null,
    ) {
        val run = runtime ?: return
        val attempt = run.beginResolve(session)
        if (attempt.session?.isClosed == true) {
            run.resolving = null
            onResolved?.invoke(null)
            return
        }
        attempt.task = session.resolveCloudAnchorAsync(cloudAnchorId) { anchor, resolveState ->
            // Check the request before constructing a Filament node. A stale
            // completion only needs to release the ARCore anchor it received.
            val open = attempt.session?.isClosed != true
            val resolved = open && anchor != null && !resolveState.isError
            completeResolvedAnchor(
                run, attempt, cloudAnchorId.takeIf { resolved },
                onRejected = { if (open) anchor?.detach() },
            ) { accepted ->
                if (accepted) {
                    val node = CloudAnchorNode(engine, checkNotNull(anchor), cloudAnchorId)
                    registerSessionClosing(session, node, ownsAnchor = true)
                    replaceSharedAnchorNode(node, ownsAnchor = true)
                } else if (!resolved) {
                    logWarning("resolve failed: $resolveState")
                }
                onResolved?.invoke(if (accepted) sharedAnchorNode else null)
            }
        }
    }

    // ── Per-frame pose broadcast ──────────────────────────────────────────

    /**
     * Broadcasts the local camera pose for this AR [frame], expressed in the
     * shared anchor's local space so every peer can place the "other phone"
     * marker consistently.
     *
     * Call from the AR render callback (`onSessionUpdated`). Non-blocking and
     * rate-limited like [broadcastLocalPose]: it only reads the camera pose
     * and queues a line, so it is safe on the main render thread. A no-op
     * until a shared anchor exists ([sharedAnchorNode] non-null) — without a
     * shared frame, a pose is not comparable across devices.
     */
    public fun onFrame(frame: Frame) {
        if (!started) return
        val anchorPose = sharedAnchorNode?.anchor?.pose ?: return
        // Express the camera pose RELATIVE to the shared anchor:
        //   relative = anchorPose⁻¹ ∘ cameraPose
        // so the numbers mean the same thing on every device regardless of
        // where each device started its own world origin.
        val relative = anchorPose.inverse().compose(frame.camera.pose)
        broadcastLocalPose(relative)
    }

    /**
     * Lower-level overload that broadcasts an already-shared-anchor-relative
     * [relativePose]. Useful for non-ARCore hosts or tests. [onFrame] is the
     * convenient path for a real AR session.
     *
     * Rate-limited to `poseRateHz`, so it can be called every frame. The
     * first pose is sent at once. Of the poses that follow within one
     * interval (`1 / poseRateHz` seconds) only the newest is kept, and it is
     * sent when the interval ends — the pose a device stops on always reaches
     * the peers. `poseRateHz = 0` sends every pose.
     */
    public fun broadcastLocalPose(relativePose: Pose) {
        broadcastLocalPose(
            floatArrayOf(relativePose.tx(), relativePose.ty(), relativePose.tz()),
            floatArrayOf(
                relativePose.qx(), relativePose.qy(), relativePose.qz(), relativePose.qw(),
            ),
        )
    }

    /** [broadcastLocalPose] without the ARCore type, for JVM tests. */
    internal fun broadcastLocalPose(translation: FloatArray, quaternion: FloatArray) {
        broadcastLocalPose(translation, quaternion, afterRuntimeCaptured = null)
    }

    private fun broadcastLocalPose(
        translation: FloatArray,
        quaternion: FloatArray,
        afterRuntimeCaptured: (() -> Unit)?,
    ) {
        val run = runtime ?: return
        afterRuntimeCaptured?.invoke()
        // Checked here, where the caller can see it: a pose that waits is
        // serialized later, on the session scope.
        require(translation.size == 3) { "translation must have 3 components" }
        require(quaternion.size == 4) { "quaternion must have 4 components" }
        // Stamped now, not when the throttle lets it out: the timestamp says
        // when the device was there.
        val pose = PendingPose(epochMillis(), translation, quaternion)
        if (poseIntervalMillis <= 0L) {
            enqueue(run, OUTBOX_POSE, pose.toLine())
            return
        }
        synchronized(run.poseLock) {
            if (run.poseWindowOpen) {
                // Kept as numbers: called every frame, and a pose that a newer
                // one replaces is never serialized.
                run.pendingPose = pose
                return
            }
            run.poseWindowOpen = true
            // Queued under the lock, like the trailing pose below, so two
            // poses never reach the outbox in the wrong order.
            enqueue(run, OUTBOX_POSE, pose.toLine())
        }
        run.scope.launch {
            while (true) {
                delay(poseIntervalMillis)
                synchronized(run.poseLock) {
                    val trailing = run.pendingPose
                    run.pendingPose = null
                    if (trailing == null) {
                        run.poseWindowOpen = false
                        return@launch
                    }
                    enqueue(run, OUTBOX_POSE, trailing.toLine())
                }
            }
        }
    }

    private inner class PendingPose(
        private val epochMs: Long,
        private val translation: FloatArray,
        private val quaternion: FloatArray,
    ) {
        fun toLine(): String =
            CollaborativeWireFormat.pose(localPeerId, epochMs, translation, quaternion)
    }

    // ── Placed-node broadcast ─────────────────────────────────────────────

    /**
     * Broadcasts that the local user placed (or moved) a node, so every peer
     * can mirror it. Calling it again with a [nodeKey] that already exists
     * moves that node — including one a peer placed, which then becomes this
     * user's (see the class-level *Conflict policy*).
     *
     * Coordinates are in the **shared anchor's local space** — compute them as
     * `sharedAnchorNode.anchor.pose.inverse().compose(worldPose)` before
     * calling, or simply parent your content to [sharedAnchorNode] and read
     * the child node's local transform.
     *
     * @param nodeKey     a unique app-defined key for the placed node.
     * @param modelKey    an app-defined key telling peers which asset to load.
     *   ⚠️ On the receiving side this arrives from an **untrusted peer** —
     *   receivers must validate it against an allow-list of known model keys
     *   and never use it directly in an asset/file path (see the class-level
     *   *Security & trust model* section).
     * @param translation `[x,y,z]` in shared-anchor space.
     * @param quaternion  `[x,y,z,w]` in shared-anchor space.
     * @param scale       `[x,y,z]`. Defaults to unit scale.
     */
    @JvmOverloads
    public fun placeNode(
        nodeKey: String,
        modelKey: String,
        translation: FloatArray,
        quaternion: FloatArray,
        scale: FloatArray = floatArrayOf(1f, 1f, 1f),
    ) {
        placeNode(nodeKey, modelKey, translation, quaternion, scale, afterRuntimeCaptured = null)
    }

    private fun placeNode(
        nodeKey: String,
        modelKey: String,
        translation: FloatArray,
        quaternion: FloatArray,
        scale: FloatArray,
        afterRuntimeCaptured: (() -> Unit)?,
    ) {
        val run = runtime ?: return
        afterRuntimeCaptured?.invoke()
        synchronized(stateLock) {
            if (runtime !== run) return
            val logicalClock = nextNodeClock(nodeKey)
            // Serialized first: it validates the arrays, so a call it rejects
            // changes nothing on this device either.
            val line = CollaborativeWireFormat.node(
                localPeerId, nodeKey, modelKey, translation, quaternion, scale, logicalClock,
            )
            // The caller may reuse these arrays for the next frame. The same
            // counter must always replay the transform that went on the wire.
            val placement = CollaborativeMessage.NodeState(
                localPeerId, nodeKey, modelKey, translation.copyOf(), quaternion.copyOf(),
                scale.copyOf(), logicalClock,
            )
            // Reflected at once, through the same merge as an inbound line.
            if (!state.applyLocal(placement)) {
                logWarning("placeNode($nodeKey) not applied: the key's counter is exhausted")
                return
            }
            preserveNodeClock(nodeKey, logicalClock)
            publishNodes()
            // Queued under the state lock: two threads writing one key must
            // queue their lines in counter order, or the older line would be
            // the one left in the key's outbox slot.
            enqueue(run, OUTBOX_NODE_PREFIX + nodeKey, line)
        }
    }

    /**
     * Removes the node [nodeKey] from the shared scene, on this device and on
     * every peer — whoever placed it. It leaves [placedNodes] at once.
     *
     * The removal is ordered like a placement (see the class-level *Conflict
     * policy*): a placement written before it and delivered after it does not
     * bring the node back, and a later [placeNode] with the same key places
     * the node again.
     *
     * A no-op when [nodeKey] is not in [placedNodes].
     *
     * @param nodeKey the key the node was placed with.
     */
    public fun removeNode(nodeKey: String) {
        removeNode(nodeKey, afterRuntimeCaptured = null)
    }

    private fun removeNode(nodeKey: String, afterRuntimeCaptured: (() -> Unit)?) {
        val run = runtime ?: return
        afterRuntimeCaptured?.invoke()
        synchronized(stateLock) {
            if (runtime !== run) return
            if (!state.isPlaced(nodeKey)) return
            val logicalClock = nextNodeClock(nodeKey)
            val removal = CollaborativeMessage.NodeRemoval(localPeerId, nodeKey, logicalClock)
            if (!state.applyLocal(removal)) {
                logWarning("removeNode($nodeKey) not applied: the key's counter is exhausted")
                return
            }
            preserveNodeClock(nodeKey, logicalClock)
            publishNodes()
            // Same slot as the key's placements: a removal replaces a
            // placement of that key still waiting to be sent, and the reverse.
            enqueue(
                run,
                OUTBOX_NODE_PREFIX + nodeKey,
                CollaborativeWireFormat.remove(localPeerId, nodeKey, logicalClock),
            )
        }
    }

    // ── Internals ─────────────────────────────────────────────────────────

    private class Inbound(val peerId: String, val bytes: ByteArray)

    private class Replay(val requests: List<String>, val writes: List<CollaborativeMessage>)

    private fun onTransportMessage(run: Runtime, peerId: String, bytes: ByteArray) {
        // Queued, never merged on the transport's thread: the reader loop is
        // the only place inbound state changes, so two lines cannot race or
        // swap. A no-op once stop() has closed the inbox.
        run.inbox.trySend(Inbound(peerId, bytes))
    }

    private fun merge(run: Runtime, peerId: String, bytes: ByteArray) {
        if (runtime !== run) return
        val line = bytes.toString(Charsets.UTF_8)
        val direct = CollaborativeWireFormat.parse(line)
        // Bind both ordinary messages and replay envelopes to the connection (#2569).
        if (direct != null && direct.peerId != peerId) {
            logWarning(
                "dropped spoofed message: transport peer '$peerId' " +
                    "claimed to be '${direct.peerId}'",
            )
            return
        }
        val message = direct ?: CollaborativeWireFormat.parseReplay(line, peerId, run.syncId) ?: return
        val request = if (message is CollaborativeMessage.Hello) CollaborativeWireFormat.syncId(line) else null
        synchronized(stateLock) {
            if (runtime !== run) return
            // A queued sync request can outlive its link. It must not restore
            // a departed participant or make us wait for a second disconnect.
            if (request != null && peerId !in transport.peers.value) return
            val visible = message !is CollaborativeMessage.NodeRemoval || state.isPlaced(message.nodeKey)
            val changed = state.applyRemote(
                message, epochMillis(), replayFrom = if (direct == null) peerId else null,
            )
            if (changed) {
                val key = message.nodeKeyOrNull()
                when {
                    key != null -> {
                        preserveNodeClock(key, state.nodeClock(key))
                        if (visible) publishNodes()
                    }
                    message is CollaborativeMessage.SharedAnchor -> _sharedCloudAnchorId = message.cloudAnchorId
                    else -> publishParticipants()
                }
            }
            val reply = when {
                message is CollaborativeMessage.Hello && state.hasParticipant(peerId) -> {
                    // A pose can precede the hello. A restart can reuse the same name.
                    val previous = run.requests.put(peerId, request)
                    val gap = run.unconfirmed.remove(peerId)
                    val fresh = request != null && (gap || request != previous)
                    if (changed || fresh) enqueue(run, OUTBOX_HELLO, run.hello)
                    if (fresh) Replay(listOf(request), state.replayWrites()) else null
                }
                message is CollaborativeMessage.Bye -> onDeparture(run, setOf(peerId))
                // A bye or link loss can overtake a final payload. A write
                // that precedes its sender's hello has no known departure either.
                changed && peerId !in run.requests && CollaborativeWireFormat.canReplay(message) ->
                    Replay(run.requests.values.filterNotNull(), listOf(message))
                else -> null
            }
            queueReplay(run, reply)
        }
    }

    // Two joiners can answer each other while both are empty. If a third
    // peer then leaves halfway through its replies, each survivor can supply
    // what it learned from that connection. A bye and a link loss count once.
    // Called under stateLock together with the roster change.
    private fun onDeparture(run: Runtime, departed: Set<String>): Replay? {
        if (!run.requests.keys.removeAll(departed)) return null
        run.unconfirmed.removeAll(departed)
        val requests = run.requests.values.filterNotNull()
        if (requests.isEmpty()) return null
        return Replay(requests, state.replayWrites(from = departed))
    }

    // Called under stateLock in merge order. If the FIFO fills, one snapshot
    // for all current requesters covers the overflow as soon as a slot opens.
    private fun queueReplay(run: Runtime, replay: Replay?) {
        if (replay == null || replay.requests.isEmpty() || replay.writes.isEmpty()) return
        if (!run.refreshPending && run.replays.trySend(replay).isFailure) run.refreshPending = true
    }

    // Stream outside stateLock without replacing live writes in the outbox.
    private suspend fun sendReplay(run: Runtime, replay: Replay) {
        for (request in replay.requests) {
            for (write in replay.writes) {
                val line = CollaborativeWireFormat.replay(localPeerId, request, write)
                if (!sendOutboundLine(run, line.toByteArray())) return
                yield() // Let roster changes run even on a single-thread dispatcher.
            }
        }
    }

    private fun retainParticipants(run: Runtime, livePeerIds: Set<String>) {
        synchronized(stateLock) {
            // The generation check and mutation must share the lock. An old
            // observer may already be waiting here while stop/start replaces
            // the state object with the next runtime's fresh roster.
            if (runtime !== run) return
            // A newer roster may already include a returning peer. Keep it
            // visible, but remember the gap even if it reuses its sync ID.
            val current = transport.peers.value
            if (state.retainParticipants(current)) publishParticipants()
            val departed = run.requests.keys - (livePeerIds intersect current)
            val returned = run.requests.filterKeys { it in departed && it in current }
            queueReplay(run, onDeparture(run, departed))
            if (returned.isNotEmpty()) {
                // The returning hello may already have been merged as a
                // duplicate. Cover it now, and accept it if still in flight.
                run.requests.putAll(returned)
                run.unconfirmed.addAll(returned.keys)
                queueReplay(run, Replay(returned.values.filterNotNull(), state.replayWrites()))
            }
        }
    }

    private fun publishParticipants() {
        _participants = state.participants
    }

    private fun publishNodes() {
        _placedNodes = state.placedNodes
    }

    private fun nextNodeClock(nodeKey: String): Long {
        val highWater = nodeClockHighWaterByKey[nodeKey] ?: 0L
        val aboveHighWater = if (highWater == Long.MAX_VALUE) highWater else highWater + 1L
        return maxOf(state.nextNodeClock(nodeKey, epochMillis()), aboveHighWater)
    }

    private fun CollaborativeMessage.nodeKeyOrNull(): String? =
        when (this) {
            is CollaborativeMessage.NodeState -> nodeKey
            is CollaborativeMessage.NodeRemoval -> nodeKey
            else -> null
        }

    private fun preserveNodeClock(nodeKey: String, logicalClock: Long) {
        if (nodeKey !in nodeClockHighWaterByKey &&
            nodeClockHighWaterByKey.size >= CollaborativeState.MAX_NODES
        ) {
            nodeClockHighWaterByKey.entries.iterator().let { entries ->
                if (entries.hasNext()) {
                    entries.next()
                    entries.remove()
                }
            }
        }
        nodeClockHighWaterByKey[nodeKey] = maxOf(
            nodeClockHighWaterByKey[nodeKey] ?: 0L,
            logicalClock,
        )
    }

    private fun isCurrentSharedAnchor(anchorIdentity: Any): Boolean =
        sharedAnchorIdentity == anchorIdentity

    /** Called only by main-thread lifecycle and ARCore completion paths. */
    private fun replaceSharedAnchorNode(node: CloudAnchorNode, ownsAnchor: Boolean) {
        replaceSharedAnchor(
            anchorIdentity = node.anchor,
            node = node,
            ownsAnchor = ownsAnchor,
            releaseAnchor = {},
            destroyNode = { node.destroy() },
        )
    }

    /** The single replacement path used by production nodes and JNI-free tests. */
    private fun replaceSharedAnchor(
        anchorIdentity: Any,
        node: CloudAnchorNode?,
        ownsAnchor: Boolean,
        releaseAnchor: () -> Unit,
        destroyNode: () -> Unit,
    ) {
        clearSharedAnchorNode()
        managedAnchorId = node?.cloudAnchorId
        managedAnchorNode = node
        sharedAnchorIdentity = anchorIdentity
        ownsSharedAnchor = ownsAnchor
        sharedAnchorReleaser = releaseAnchor
        sharedAnchorDestroyer = destroyNode
    }

    /** Called only by main-thread lifecycle and ARCore completion paths. */
    private fun clearSharedAnchorNode() {
        val node = managedAnchorNode
        val releaseAnchor = sharedAnchorReleaser
        val destroyNode = sharedAnchorDestroyer
        val detachOwnedAnchor = ownsSharedAnchor
        sharedAnchorDestroyer = null
        sharedAnchorReleaser = null
        sharedAnchorIdentity = null
        ownsSharedAnchor = false
        managedAnchorId = null
        managedAnchorNode = null
        try {
            if (node != null) {
                if (detachOwnedAnchor) {
                    node.releaseSessionAnchor()
                } else {
                    node.forgetSessionAnchor()
                }
            } else {
                releaseAnchor?.invoke()
            }
        } finally {
            destroyNode?.invoke()
        }
    }

    /** Prevents later node disposal from touching handles after [ARSession.close]. */
    private fun registerSessionClosing(
        session: Session,
        node: CloudAnchorNode,
        ownsAnchor: Boolean,
    ) {
        val arSession = session as? ARSession ?: return
        val release = {
            node.cancelHost()
            if (ownsAnchor) node.releaseSessionAnchor() else node.forgetSessionAnchor()
        }
        if (arSession.isClosed) {
            // The native handle is already invalid, so only neutralise later disposal.
            node.cancelHost()
            node.forgetSessionAnchor()
        } else {
            arSession.onClosing(release)
        }
    }

    /**
     * Queues a serialized line for the writer loop, in [slot]. Non-blocking, so
     * a render-loop caller is never held up. A line still waiting in the same
     * slot is replaced — that is what conflates poses — and moved to the back,
     * so the newest write of a slot is also the last one sent.
     */
    private fun enqueue(slot: String, line: String) {
        val run = runtime ?: return
        enqueue(run, slot, line)
    }

    private fun enqueue(run: Runtime, slot: String, line: String) {
        val bytes = line.toByteArray(Charsets.UTF_8)
        synchronized(outboxLock) {
            run.outbox.remove(slot)
            run.outbox[slot] = bytes
        }
        run.outboxSignal.trySend(Unit)
    }

    private fun nextOutboundLine(run: Runtime): ByteArray? = synchronized(outboxLock) {
        val pending = run.outbox.values.iterator()
        if (pending.hasNext()) pending.next().also { pending.remove() } else null
    }

    /** Sends [line] only while [run] is still the active generation. */
    private fun sendOutboundLine(run: Runtime, line: ByteArray): Boolean =
        synchronized(lifecycleLock) {
            if (runtime !== run) return@synchronized false
            try {
                transport.send(line)
            } catch (e: Exception) {
                logWarning("send failed: ${e.message}")
            }
            true
        }

    private fun completeHostedAnchor(run: Runtime, attempt: Any, cloudAnchorId: String?, name: String): Boolean =
        synchronized(lifecycleLock) {
            if (runtime !== run || run.hosting !== attempt) return@synchronized false
            run.hosting = null
            run.hostNode = null
            if (cloudAnchorId == null) return@synchronized true
            managedAnchorId = cloudAnchorId
            synchronized(stateLock) {
                state.applyLocal(
                    CollaborativeMessage.SharedAnchor(localPeerId, cloudAnchorId, name),
                )
                _sharedCloudAnchorId = cloudAnchorId
            }
            enqueue(
                run,
                OUTBOX_ANCHOR,
                CollaborativeWireFormat.anchor(localPeerId, cloudAnchorId, name),
            )
            true
        }

    private fun completeResolvedAnchor(
        run: Runtime,
        attempt: ResolveAttempt,
        resolvedId: String?,
        onRejected: () -> Unit,
        onCompleted: (Boolean) -> Unit,
    ) {
        synchronized(lifecycleLock) {
            if (runtime !== run || run.resolving !== attempt) {
                onRejected()
                return
            }
            run.resolving = null
            val accepted = resolvedId != null && synchronized(stateLock) {
                // An explicit out-of-band ID is valid too, unless a newer
                // announcement superseded it while ARCore was resolving.
                when (state.sharedAnchor?.cloudAnchorId) {
                    resolvedId -> true
                    attempt.announcedId -> {
                        state.applyLocal(CollaborativeMessage.SharedAnchor(localPeerId, resolvedId, "session"))
                        _sharedCloudAnchorId = resolvedId
                        true
                    }
                    else -> false
                }
            }
            // Node disposal and replacement stay on the main thread, outside stateLock.
            if (!accepted) onRejected()
            onCompleted(accepted)
        }
    }

    private fun logWarning(msg: String) {
        try { Log.w(tag, msg) } catch (_: RuntimeException) { /* unit test stub */ }
    }

    /**
     * Test-only hook: feed a raw wire line as if it arrived from [peerId],
     * bypassing the transport. Lets `CollaborativeSessionTest` exercise the
     * merge path without a real ARCore session.
     */
    internal fun testOnlyReceive(peerId: String, line: String) {
        val run = runtime ?: return
        onTransportMessage(run, peerId, line.toByteArray(Charsets.UTF_8))
    }

    internal val testOnlyHasSharedFrame: Boolean get() = hasSharedFrame

    /** Captures the current attempt like an ARCore host completion callback. */
    internal fun testOnlyCaptureHostedCompletion(name: String = "test"): (String?) -> Boolean {
        val run = runtime ?: return { false }
        val attempt = run.beginHost()
        return { cloudAnchorId -> completeHostedAnchor(run, attempt, cloudAnchorId, name) }
    }

    /** Captures the current attempt like an ARCore resolve completion callback. */
    internal fun testOnlyCaptureResolvedCompletion(onRejected: () -> Unit = {}): (String) -> Unit {
        val run = runtime ?: return {}
        val attempt = run.beginResolve()
        return { cloudAnchorId ->
            completeResolvedAnchor(run, attempt, cloudAnchorId, onRejected) {}
        }
    }

    /** Captures one dequeued line like a writer paused immediately before send. */
    internal fun testOnlyTakeNextOutboundSend(): (() -> Boolean)? {
        val run = runtime ?: return null
        val line = nextOutboundLine(run) ?: return null
        return { sendOutboundLine(run, line) }
    }

    /** Captures a transport-roster update from the current runtime generation. */
    internal fun testOnlyCapturePeerRosterUpdate(livePeerIds: Set<String>): () -> Unit {
        val run = runtime
        return { if (run != null) retainParticipants(run, livePeerIds) }
    }

    /** Pauses a pose publisher after it captures its runtime generation. */
    internal fun testOnlyBroadcastLocalPose(
        translation: FloatArray,
        quaternion: FloatArray,
        afterRuntimeCaptured: () -> Unit,
    ) {
        broadcastLocalPose(translation, quaternion, afterRuntimeCaptured)
    }

    /** Pauses a placement after it captures its runtime generation. */
    internal fun testOnlyPlaceNode(
        nodeKey: String,
        modelKey: String,
        translation: FloatArray,
        quaternion: FloatArray,
        afterRuntimeCaptured: () -> Unit,
    ) {
        placeNode(
            nodeKey,
            modelKey,
            translation,
            quaternion,
            floatArrayOf(1f, 1f, 1f),
            afterRuntimeCaptured,
        )
    }

    /** Pauses a removal after it captures its runtime generation. */
    internal fun testOnlyRemoveNode(nodeKey: String, afterRuntimeCaptured: () -> Unit) {
        removeNode(nodeKey, afterRuntimeCaptured)
    }

    /** Installs a JNI-free stand-in for a shared anchor's destruction in tests. */
    internal fun testOnlySetSharedAnchorDestroyer(onDestroy: () -> Unit) {
        replaceSharedAnchor(
            anchorIdentity = Any(),
            node = null,
            ownsAnchor = false,
            releaseAnchor = {},
            destroyNode = onDestroy,
        )
    }

    /** Exercises the production replacement/ownership path without ARCore JNI objects. */
    internal fun testOnlyHostSharedAnchor(
        anchorIdentity: Any,
        onRelease: () -> Unit = {},
        onDestroy: () -> Unit = {},
    ): Boolean {
        if (isCurrentSharedAnchor(anchorIdentity)) return false
        replaceSharedAnchor(
            anchorIdentity = anchorIdentity,
            node = null,
            ownsAnchor = false,
            releaseAnchor = onRelease,
            destroyNode = onDestroy,
        )
        return true
    }

    /** Exercises resolve's session-owned replacement path without ARCore JNI objects. */
    internal fun testOnlyResolveSharedAnchor(
        anchorIdentity: Any,
        onDestroy: () -> Unit = {},
    ) {
        replaceSharedAnchor(
            anchorIdentity = anchorIdentity,
            node = null,
            ownsAnchor = true,
            releaseAnchor = {},
            destroyNode = onDestroy,
        )
    }

    /** Number of restart-persistent per-key clocks retained by the bounded LRU. */
    internal val testOnlyNodeClockHighWaterSize: Int
        get() = synchronized(stateLock) { nodeClockHighWaterByKey.size }

    /** The internal anchor record shared by successful host and resolve callbacks. */
    internal val testOnlyStateAnchorId: String?
        get() = synchronized(stateLock) { state.sharedAnchor?.cloudAnchorId }
}
